package com.mcl.cbtc.media;

import com.mcl.cbtc.blockentity.CBComputerBlockEntity;
import com.mcl.cbtc.item.HardDriveItem;
import com.mcl.cbtc.menu.ComputerMenu;
import com.mcl.cbtc.network.HardDriveVideoListPayload;
import com.mcl.cbtc.network.ScreenVideoUploadChunkPayload;
import com.mcl.cbtc.network.ScreenVideoUploadReadyPayload;
import com.mcl.cbtc.network.ScreenVideoUploadResultPayload;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 硬盘视频库的服务端存储。
 * <p>
 * 视频文件写在 {@code world/cbtc_screen/<硬盘ID>/<视频ID>.cbs}，
 * 硬盘物品的 NBT 只保存元数据。视频与硬盘 ID 绑定，只有插着这块硬盘的电脑
 * 才能列出/播放（播放时调用 {@link #canPlay}）。
 */
public final class HardDriveVideoStore {
    /** 单个视频包上限；原画直传与转码帧包共用。 */
    public static final long MAX_BYTES = 100L * 1024L * 1024L;
    /** 原画直传可能带 4K/8K，只要元数据合理就允许存；转码帧包由客户端预设限制。 */
    public static final int MAX_DIMENSION = 7680;
    public static final int MAX_FPS = 240;
    public static final int MAX_FRAMES = 1_000_000;

    private static final String ROOT_DIR = "cbtc_screen";
    private static final java.util.Set<String> FORMATS = java.util.Set.of(
            "cbs", "mp4", "m4v", "mov", "gif", "png", "jpg", "jpeg");
    private static final Map<UUID, Upload> UPLOADS = new ConcurrentHashMap<>();

    private HardDriveVideoStore() {
    }

    /** 客户端打开界面时请求清单。 */
    public static void requestList(ServerPlayer player, BlockPos pos) {
        List<ScreenVideoEntry> entries = List.of();
        String diskId = "";
        String error = "";
        CBComputerBlockEntity computer = computer(player, pos);
        if (computer == null) {
            error = "cbtc.video.error.no_computer";
        } else {
            ItemStack disk = computer.hardDriveStack();
            if (disk == null || !(disk.getItem() instanceof HardDriveItem)) {
                error = "cbtc.video.error.no_disk";
            } else {
                diskId = HardDriveItem.diskId(disk);
                Path dir = root((ServerLevel) player.level()).resolve(diskId);
                List<ScreenVideoEntry> found = new ArrayList<>();
                for (ScreenVideoEntry entry : HardDriveItem.videos(disk)) {
                    if (Files.isRegularFile(dir.resolve(entry.fileName()))) {
                        found.add(entry);
                    }
                }
                entries = found;
            }
        }
        PacketDistributor.sendToPlayer(player,
                new HardDriveVideoListPayload(pos, diskId, entries, error));
    }

    /** 开始一次上传：服务端自己解析硬盘身份，客户端只能提供文件元数据。 */
    public static void start(ServerPlayer player, BlockPos pos, String name, int width, int height,
                             int fps, int frames, long bytes, String sha1, String format) {
        CBComputerBlockEntity computer = computer(player, pos);
        if (computer == null || !sameMenu(player, computer)) {
            reply(player, pos, false, "cbtc.video.error.no_computer");
            return;
        }
        ItemStack disk = computer.hardDriveStack();
        if (disk == null || !(disk.getItem() instanceof HardDriveItem)) {
            reply(player, pos, false, "cbtc.video.error.no_disk");
            return;
        }
        String safeFormat = normalizeFormat(format);
        if (safeFormat.isEmpty()) {
            reply(player, pos, false, "cbtc.video.error.bad_format");
            return;
        }
        if (bytes <= 0L || bytes > MAX_BYTES) {
            reply(player, pos, false, "cbtc.video.error.too_large");
            return;
        }
        if (width < 2 || width > MAX_DIMENSION || height < 2 || height > MAX_DIMENSION
                || fps < 1 || fps > MAX_FPS || frames < 1 || frames > MAX_FRAMES) {
            reply(player, pos, false, "cbtc.video.error.bad_meta");
            return;
        }
        abortPlayer(player.getUUID());
        String diskId = HardDriveItem.ensureDiskId(disk);
        computer.setChanged();
        try {
            Path root = root((ServerLevel) player.level());
            Path tempDir = root.resolve("tmp");
            Files.createDirectories(tempDir);
            UUID uploadId = UUID.randomUUID();
            Path temp = tempDir.resolve(uploadId + ".part");
            OutputStream out = new BufferedOutputStream(Files.newOutputStream(temp), 64 * 1024);
            Upload upload = new Upload(uploadId, player.getUUID(), pos, diskId,
                    safeName(name), width, height, fps, frames, bytes,
                    sha1 == null ? "" : sha1.trim().toLowerCase(java.util.Locale.ROOT),
                    safeFormat, temp, out, digest());
            UPLOADS.put(uploadId, upload);
            PacketDistributor.sendToPlayer(player,
                    new ScreenVideoUploadReadyPayload(pos, uploadId, ""));
        } catch (IOException exception) {
            reply(player, pos, false, "cbtc.video.error.io");
        }
    }

    /** 接收一个分片。 */
    public static void chunk(ServerPlayer player, UUID uploadId, int index, byte[] data) {
        Upload upload = uploadId == null ? null : UPLOADS.get(uploadId);
        if (upload == null || !upload.playerId.equals(player.getUUID())) {
            return;
        }
        if (index != upload.nextIndex) {
            fail(player, upload, "cbtc.video.error.bad_chunk");
            return;
        }
        if (data == null || data.length == 0 || data.length > ScreenVideoUploadChunkPayload.MAX_CHUNK
                || upload.received + data.length > upload.expectedBytes) {
            fail(player, upload, "cbtc.video.error.bad_chunk");
            return;
        }
        try {
            upload.out.write(data);
            upload.digest.update(data);
            upload.received += data.length;
            upload.nextIndex++;
        } catch (IOException exception) {
            fail(player, upload, "cbtc.video.error.io");
        }
    }

    /** 校验并落盘。 */
    public static void finish(ServerPlayer player, UUID uploadId) {
        Upload upload = uploadId == null ? null : UPLOADS.get(uploadId);
        if (upload == null || !upload.playerId.equals(player.getUUID())) {
            return;
        }
        if (upload.received != upload.expectedBytes) {
            fail(player, upload, "cbtc.video.error.incomplete");
            return;
        }
        String hash = hex(upload.digest.digest());
        if (!upload.sha1.isEmpty() && !upload.sha1.equals(hash)) {
            fail(player, upload, "cbtc.video.error.hash");
            return;
        }
        CBComputerBlockEntity computer = computer(player, upload.pos);
        if (computer == null || !sameMenu(player, computer)) {
            fail(player, upload, "cbtc.video.error.no_computer");
            return;
        }
        ItemStack disk = computer.hardDriveStack();
        if (disk == null || !(disk.getItem() instanceof HardDriveItem)
                || !upload.diskId.equals(HardDriveItem.diskId(disk))) {
            fail(player, upload, "cbtc.video.error.disk_changed");
            return;
        }
        UPLOADS.remove(upload.id);
        try {
            upload.out.close();
            Path dir = root((ServerLevel) player.level()).resolve(upload.diskId);
            Files.createDirectories(dir);
            Path target = dir.resolve(upload.id + "." + upload.format);
            Files.move(upload.temp, target, StandardCopyOption.REPLACE_EXISTING);
            ScreenVideoEntry entry = new ScreenVideoEntry(upload.id.toString(), upload.name,
                    upload.width, upload.height, upload.fps, upload.frames, upload.bytes, hash,
                    upload.format);
            HardDriveItem.addVideo(disk, entry);
            computer.setChanged();
            PacketDistributor.sendToPlayer(player,
                    new ScreenVideoUploadResultPayload(upload.pos, true, "cbtc.video.success"));
            requestList(player, upload.pos);
        } catch (IOException exception) {
            deleteQuietly(upload.temp);
            PacketDistributor.sendToPlayer(player,
                    new ScreenVideoUploadResultPayload(upload.pos, false, "cbtc.video.error.io"));
        }
    }

    /** 当前电脑硬盘里该视频的元数据；找不到时返回 null。 */
    public static ScreenVideoEntry entry(ServerLevel level, BlockPos pos, String videoId) {
        if (!(level.getBlockEntity(pos) instanceof CBComputerBlockEntity computer)) {
            return null;
        }
        ItemStack disk = computer.hardDriveStack();
        if (disk == null || !(disk.getItem() instanceof HardDriveItem) || videoId == null) {
            return null;
        }
        for (ScreenVideoEntry entry : HardDriveItem.videos(disk)) {
            if (entry.id().equals(videoId)) {
                return entry;
            }
        }
        return null;
    }

    /** 视频文件在服务端的实际路径。 */
    public static Path file(ServerLevel level, String diskId, ScreenVideoEntry entry) {
        return root(level).resolve(diskId).resolve(entry.fileName());
    }

    /** 当前电脑是否插着包含该视频的硬盘，且文件存在。仅供后续播放逻辑调用。 */
    public static boolean canPlay(ServerLevel level, BlockPos pos, String videoId) {
        if (!(level.getBlockEntity(pos) instanceof CBComputerBlockEntity computer)) {
            return false;
        }
        ItemStack disk = computer.hardDriveStack();
        if (disk == null || !(disk.getItem() instanceof HardDriveItem)) {
            return false;
        }
        String diskId = HardDriveItem.diskId(disk);
        if (diskId.isEmpty() || videoId == null) {
            return false;
        }
        for (ScreenVideoEntry entry : HardDriveItem.videos(disk)) {
            if (entry.id().equals(videoId)) {
                return Files.isRegularFile(root(level).resolve(diskId).resolve(entry.fileName()));
            }
        }
        return false;
    }

    /** 玩家退出时取消仍在上传的会话。 */
    public static void onLogout(UUID playerId) {
        abortPlayer(playerId);
    }

    private static void abortPlayer(UUID playerId) {
        for (Upload upload : new ArrayList<>(UPLOADS.values())) {
            if (upload.playerId.equals(playerId)) {
                UPLOADS.remove(upload.id);
                try {
                    upload.out.close();
                } catch (IOException ignored) {
                }
                deleteQuietly(upload.temp);
            }
        }
    }

    private static void fail(ServerPlayer player, Upload upload, String message) {
        UPLOADS.remove(upload.id);
        try {
            upload.out.close();
        } catch (IOException ignored) {
        }
        deleteQuietly(upload.temp);
        reply(player, upload.pos, false, message);
    }

    private static void reply(ServerPlayer player, BlockPos pos, boolean ok, String message) {
        PacketDistributor.sendToPlayer(player, new ScreenVideoUploadResultPayload(pos, ok, message));
    }

    private static CBComputerBlockEntity computer(ServerPlayer player, BlockPos pos) {
        if (player.distanceToSqr(pos.getCenter()) > 64.0D) {
            return null;
        }
        return player.level().getBlockEntity(pos) instanceof CBComputerBlockEntity computer
                ? computer : null;
    }

    private static boolean sameMenu(ServerPlayer player, CBComputerBlockEntity computer) {
        return player.containerMenu instanceof ComputerMenu menu && menu.computer() == computer;
    }

    private static Path root(ServerLevel level) {
        return level.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                .resolve(ROOT_DIR);
    }

    private static String safeName(String name) {
        String value = name == null ? "" : name.replaceAll("[\\p{Cntrl}]", "").trim();
        if (value.isEmpty()) {
            value = "video";
        }
        return value.length() > 64 ? value.substring(0, 64) : value;
    }

    /** 只接受白名单扩展名，避免客户端写任意文件。 */
    private static String normalizeFormat(String format) {
        String value = format == null ? "" : format.trim().toLowerCase(java.util.Locale.ROOT);
        if (value.startsWith(".")) {
            value = value.substring(1);
        }
        return FORMATS.contains(value) ? value : "";
    }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-1");
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder builder = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            builder.append(Character.forDigit((value >> 4) & 0xF, 16));
            builder.append(Character.forDigit(value & 0xF, 16));
        }
        return builder.toString();
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
        }
    }

    private static final class Upload {
        final UUID id;
        final UUID playerId;
        final BlockPos pos;
        final String diskId;
        final String name;
        final int width;
        final int height;
        final int fps;
        final int frames;
        final long bytes;
        final long expectedBytes;
        final String sha1;
        final String format;
        final Path temp;
        final OutputStream out;
        final MessageDigest digest;
        long received;
        int nextIndex;

        Upload(UUID id, UUID playerId, BlockPos pos, String diskId, String name, int width, int height,
               int fps, int frames, long expectedBytes, String sha1, String format, Path temp,
               OutputStream out, MessageDigest digest) {
            this.id = id;
            this.playerId = playerId;
            this.pos = pos;
            this.diskId = diskId;
            this.name = name;
            this.width = width;
            this.height = height;
            this.fps = fps;
            this.frames = frames;
            this.bytes = expectedBytes;
            this.expectedBytes = expectedBytes;
            this.sha1 = sha1;
            this.format = format;
            this.temp = temp;
            this.out = out;
            this.digest = digest;
        }
    }
}
