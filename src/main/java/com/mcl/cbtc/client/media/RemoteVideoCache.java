package com.mcl.cbtc.client.media;

import com.mcl.cbtc.CreateBetterComputer;
import com.mcl.cbtc.network.ScreenVideoChunkPayload;
import com.mcl.cbtc.network.ScreenVideoNoticePayload;
import com.mcl.cbtc.network.ScreenVideoRequestPayload;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 客户端视频文件缓存。
 * <p>
 * 服务端只保存原始视频，客户端第一次看到某段视频时按需下载到
 * {@code cbtc_screen_cache/remote/<sha1>.<format>}，之后播放与预览都直接读本地缓存。
 */
public final class RemoteVideoCache {
    private static final java.util.Set<String> FORMATS = java.util.Set.of(
            "cbs", "mp4", "m4v", "mov", "gif", "png", "jpg", "jpeg");
    private static final Map<UUID, Download> DOWNLOADS = new ConcurrentHashMap<>();
    private static final Map<String, Long> LAST_REQUEST = new ConcurrentHashMap<>();
    /** 已经请求过的文件：再次请求时算"重新下载"。 */
    private static final java.util.Set<String> ATTEMPTED = ConcurrentHashMap.newKeySet();
    /** 失败 / 重试提示的节流：同一文件 30 秒内只播报一次，避免聊天栏刷屏。 */
    private static final Map<String, Long> LAST_NOTICE = new ConcurrentHashMap<>();

    private RemoteVideoCache() {
    }

    public static Path file(String sha1, String videoId, String format) {
        String safeFormat = normalizeFormat(format);
        if (safeFormat.isEmpty()) {
            return null;
        }
        Path file = directory().resolve(key(sha1, videoId) + "." + safeFormat);
        return Files.isRegularFile(file) ? file : null;
    }

    /** 请求下载；文件已存在或正在下载时什么也不做。name 用于全服聊天栏提示。 */
    public static void ensure(BlockPos anchor, String diskId, String videoId, String format, String sha1,
                              String name) {
        String safeFormat = normalizeFormat(format);
        if (anchor == null || safeFormat.isEmpty() || videoId == null || videoId.isBlank()) {
            return;
        }
        Path target = directory().resolve(key(sha1, videoId) + "." + safeFormat);
        if (Files.isRegularFile(target)) {
            return;
        }
        String cacheKey = key(sha1, videoId) + "." + safeFormat;
        for (Download download : DOWNLOADS.values()) {
            if (download.cacheKey.equals(cacheKey)) {
                return;
            }
        }
        long now = System.currentTimeMillis();
        Long last = LAST_REQUEST.get(cacheKey);
        if (last != null && now - last < 4000L) {
            return;
        }
        LAST_REQUEST.put(cacheKey, now);
        String displayName = name == null || name.isBlank() ? videoId : name;
        if (displayName.length() > 128) {
            displayName = displayName.substring(0, 128);
        }
        try {
            Files.createDirectories(directory());
            UUID requestId = UUID.randomUUID();
            Path temp = directory().resolve(cacheKey + "." + requestId + ".part");
            OutputStream out = new BufferedOutputStream(Files.newOutputStream(temp), 64 * 1024);
            DOWNLOADS.put(requestId, new Download(requestId, cacheKey, displayName, target, temp, out));
            PacketDistributor.sendToServer(new ScreenVideoRequestPayload(requestId, anchor,
                    diskId == null ? "" : diskId, videoId, safeFormat));
            boolean retry = !ATTEMPTED.add(cacheKey);
            if (!retry || allowNotice(cacheKey)) {
                notifyServer(retry ? ScreenVideoNoticePayload.RETRY : ScreenVideoNoticePayload.START,
                        displayName);
            }
        } catch (IOException exception) {
            CreateBetterComputer.LOGGER.warn("[CB屏幕] 无法创建视频缓存：{}", exception.getMessage());
        }
    }

    private static void notifyServer(int state, String fileName) {
        PacketDistributor.sendToServer(new ScreenVideoNoticePayload(fileName, state));
    }

    private static boolean allowNotice(String cacheKey) {
        long now = System.currentTimeMillis();
        Long last = LAST_NOTICE.get(cacheKey);
        if (last != null && now - last < 30000L) {
            return false;
        }
        LAST_NOTICE.put(cacheKey, now);
        return true;
    }

    public static void acceptChunk(ScreenVideoChunkPayload payload) {
        Download download = DOWNLOADS.get(payload.requestId());
        if (download == null) {
            return;
        }
        if (payload.failed()) {
            abort(download);
            return;
        }
        if (payload.index() != download.nextIndex) {
            abort(download);
            return;
        }
        try {
            if (payload.data() != null && payload.data().length > 0) {
                download.out.write(payload.data());
                download.received += payload.data().length;
            }
            download.nextIndex++;
            if (payload.last()) {
                download.out.close();
                DOWNLOADS.remove(download.requestId);
                Files.move(download.temp, download.target, StandardCopyOption.REPLACE_EXISTING);
                ATTEMPTED.remove(download.cacheKey);
                notifyServer(ScreenVideoNoticePayload.SUCCESS, download.displayName);
            }
        } catch (IOException exception) {
            abort(download);
        }
    }

    private static void abort(Download download) {
        DOWNLOADS.remove(download.requestId);
        if (allowNotice(download.cacheKey)) {
            notifyServer(ScreenVideoNoticePayload.FAIL, download.displayName);
        }
        try {
            download.out.close();
        } catch (IOException ignored) {
        }
        try {
            Files.deleteIfExists(download.temp);
        } catch (IOException ignored) {
        }
    }

    private static String key(String sha1, String videoId) {
        String value = sha1 == null ? "" : sha1.trim().toLowerCase(java.util.Locale.ROOT);
        if (value.isEmpty()) {
            value = videoId == null ? "video" : videoId;
        }
        return value.replaceAll("[^0-9a-zA-Z_-]", "_");
    }

    private static String normalizeFormat(String format) {
        String value = format == null ? "" : format.trim().toLowerCase(java.util.Locale.ROOT);
        if (value.startsWith(".")) {
            value = value.substring(1);
        }
        return FORMATS.contains(value) ? value : "";
    }

    private static Path directory() {
        return Minecraft.getInstance().gameDirectory.toPath()
                .resolve("cbtc_screen_cache").resolve("remote");
    }

    private static final class Download {
        final UUID requestId;
        final String cacheKey;
        final String displayName;
        final Path target;
        final Path temp;
        final OutputStream out;
        long received;
        int nextIndex;

        Download(UUID requestId, String cacheKey, String displayName, Path target, Path temp, OutputStream out) {
            this.requestId = requestId;
            this.cacheKey = cacheKey;
            this.displayName = displayName;
            this.target = target;
            this.temp = temp;
            this.out = out;
        }
    }
}
