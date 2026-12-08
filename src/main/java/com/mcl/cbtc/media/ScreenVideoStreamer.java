package com.mcl.cbtc.media;

import com.mcl.cbtc.blockentity.CBComputerBlockEntity;
import com.mcl.cbtc.blockentity.CBScreenBlockEntity;
import com.mcl.cbtc.network.ScreenVideoChunkPayload;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 服务端视频文件流式下发。
 * <p>
 * 屏幕渲染和编辑器预览都需要原始视频文件，但文件只存在服务端。客户端按需请求，
 * 服务端校验「玩家确实在这台设备旁边、视频确实能播」后分片发送；每个 tick 发少量分片，
 * 避免一次性读入大文件卡住主线程。
 */
public final class ScreenVideoStreamer {
    private static final int CHUNKS_PER_TICK = 8;
    private static final java.util.Set<String> FORMATS = java.util.Set.of(
            "cbs", "mp4", "m4v", "mov", "gif", "png", "jpg", "jpeg");
    private static final Map<UUID, Session> SESSIONS = new ConcurrentHashMap<>();

    private ScreenVideoStreamer() {
    }

    public static void request(ServerPlayer player, UUID requestId, BlockPos anchor, String diskId,
                               String videoId, String format) {
        if (player == null || requestId == null || anchor == null) {
            return;
        }
        String safeFormat = normalizeFormat(format);
        if (safeFormat.isEmpty() || !looksLikeId(diskId) || !looksLikeId(videoId)) {
            return;
        }
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        boolean screenAnchor = level.getBlockEntity(anchor) instanceof CBScreenBlockEntity;
        // 屏幕可能装在 Sable 物理结构上，坐标是世界存储区，不能按主世界距离判断。
        // 瞄准组件是物品外设，佩戴者可能离电脑很远，但视频仍然要能下载。
        if (!screenAnchor && player.distanceToSqr(anchor.getCenter()) > 256.0D * 256.0D) {
            boolean sightWearer = level.getBlockEntity(anchor) instanceof CBComputerBlockEntity computer
                    && computer.wearsBoundSight(player);
            if (!sightWearer) {
                return;
            }
        }
        ScreenVideoEntry entry = null;
        if (level.getBlockEntity(anchor) instanceof CBComputerBlockEntity) {
            entry = HardDriveVideoStore.entry(level, anchor, videoId);
        } else if (level.getBlockEntity(anchor) instanceof CBScreenBlockEntity screen) {
            for (ScreenMedia media : screen.media()) {
                if (videoId.equals(media.videoId) && diskId.equals(media.diskId)
                        && safeFormat.equals(media.format)) {
                    entry = new ScreenVideoEntry(media.videoId, media.name, media.width, media.height,
                            media.fps, media.frames, 0L, media.sha1, media.format);
                    break;
                }
            }
        }
        if (entry == null) {
            return;
        }
        Path file = HardDriveVideoStore.file(level, diskId, entry);
        if (!Files.isRegularFile(file)) {
            return;
        }
        try {
            long total = Files.size(file);
            if (total <= 0 || total > HardDriveVideoStore.MAX_BYTES) {
                return;
            }
            abort(requestId);
            InputStream input = new BufferedInputStream(Files.newInputStream(file), 64 * 1024);
            SESSIONS.put(requestId, new Session(requestId, player, input, entry.sha1(), safeFormat,
                    total));
        } catch (IOException ignored) {
        }
    }

    /** 每个服务端 tick 推进所有下载；由主类在 ServerTickEvent 中调用。 */
    public static void tick(MinecraftServer server) {
        if (SESSIONS.isEmpty()) {
            return;
        }
        for (Session session : new ArrayList<>(SESSIONS.values())) {
            ServerPlayer player = session.player;
            if (player == null || player.isRemoved() || player.hasDisconnected()) {
                abort(session.id);
                continue;
            }
            if (!(player.level() instanceof ServerLevel)) {
                abort(session.id);
                continue;
            }
            for (int i = 0; i < CHUNKS_PER_TICK; i++) {
                byte[] data;
                try {
                    data = session.input.readNBytes(ScreenVideoChunkPayload.MAX_CHUNK);
                } catch (IOException exception) {
                    fail(session, "cbtc.video.error.io");
                    break;
                }
                boolean last = data.length == 0 || session.sent + data.length >= session.total;
                PacketDistributor.sendToPlayer(player, new ScreenVideoChunkPayload(session.id,
                        session.sha1, session.format, session.total, session.index++, last,
                        false, "", data));
                session.sent += data.length;
                if (last) {
                    abort(session.id);
                    break;
                }
            }
        }
    }

    public static void abort(UUID requestId) {
        Session session = requestId == null ? null : SESSIONS.remove(requestId);
        if (session != null) {
            try {
                session.input.close();
            } catch (IOException ignored) {
            }
        }
    }

    public static void onLogout(UUID playerId) {
        for (Session session : new ArrayList<>(SESSIONS.values())) {
            if (session.player != null && session.player.getUUID().equals(playerId)) {
                abort(session.id);
            }
        }
    }

    public static void reset() {
        for (UUID id : new ArrayList<>(SESSIONS.keySet())) {
            abort(id);
        }
    }

    private static void fail(Session session, String message) {
        PacketDistributor.sendToPlayer(session.player, new ScreenVideoChunkPayload(session.id,
                session.sha1, session.format, session.total, session.index, true, true, message,
                new byte[0]));
        abort(session.id);
    }

    private static boolean looksLikeId(String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        try {
            UUID.fromString(value);
            return true;
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private static String normalizeFormat(String format) {
        String value = format == null ? "" : format.trim().toLowerCase(java.util.Locale.ROOT);
        if (value.startsWith(".")) {
            value = value.substring(1);
        }
        return FORMATS.contains(value) ? value : "";
    }

    private static final class Session {
        final UUID id;
        final ServerPlayer player;
        final InputStream input;
        final String sha1;
        final String format;
        final long total;
        long sent;
        int index;

        Session(UUID id, ServerPlayer player, InputStream input, String sha1, String format,
                long total) {
            this.id = id;
            this.player = player;
            this.input = input;
            this.sha1 = sha1;
            this.format = format;
            this.total = total;
        }
    }
}
