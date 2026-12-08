package com.mcl.cbtc.client.media;

import com.mcl.cbtc.media.ScreenMediaView;
import com.mcl.cbtc.media.ScreenVideoEntry;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;

/** 客户端按视频文件缓存解码器，同一段视频只解码一份。 */
public final class ScreenVideoPlayers {
    private ScreenVideoPlayers() {
    }

    private static final Map<String, ScreenVideoPlayer> PLAYERS = new ConcurrentHashMap<>();
    /** 每个解码器最后一次被渲染用到的时间，用来回收已经消失的分身 / 媒体。 */
    private static final Map<String, Long> LAST_USED = new ConcurrentHashMap<>();

    public static ScreenVideoPlayer playerFor(ScreenMediaView media, BlockPos anchor) {
        if (media == null) {
            return null;
        }
        Path file = RemoteVideoCache.file(media.sha1(), media.videoId(), media.format());
        if (file == null) {
            RemoteVideoCache.ensure(anchor, media.diskId(), media.videoId(), media.format(), media.sha1(),
                    media.name());
            return null;
        }
        String mediaKey = media.sha1() == null || media.sha1().isBlank()
                ? media.videoId() + "." + media.format()
                : media.sha1() + "." + media.format();
        // 同一视频可能在不同屏幕组上以不同进度播放，解码器必须按屏幕组分开；
        // 静态图片没有进度概念，同屏所有分身共用一张贴图，避免子弹越多贴图越多。
        // 分身子弹也共用同一个解码器：它们来自同一本体，播放进度基本一致，
        // 否则每颗子弹一个解码线程，发射多了会把 CPU 和显存吃光。
        boolean shared = isStillImage(media.format()) || !media.sourceNumber().isEmpty();
        String key = shared
                ? "shared|" + anchor.asLong() + "|" + mediaKey
                : anchor.asLong() + "|" + media.number() + "|" + mediaKey;
        ScreenVideoPlayer created = PLAYERS.get(key);
        if (created == null) {
            created = new ScreenVideoPlayer(file, media.format());
            PLAYERS.put(key, created);
        }
        LAST_USED.put(key, System.currentTimeMillis());
        return created;
    }

    private static boolean isStillImage(String format) {
        String value = format == null ? "" : format.toLowerCase(java.util.Locale.ROOT);
        return "png".equals(value) || "jpg".equals(value) || "jpeg".equals(value);
    }

    public static ScreenVideoPlayer playerFor(ScreenVideoEntry entry, String diskId, BlockPos anchor) {
        if (entry == null) {
            return null;
        }
        Path file = RemoteVideoCache.file(entry.sha1(), entry.id(), entry.normalizedFormat());
        if (file == null) {
            RemoteVideoCache.ensure(anchor, diskId, entry.id(), entry.normalizedFormat(), entry.sha1(),
                    entry.name());
            return null;
        }
        String key = entry.sha1() == null || entry.sha1().isBlank()
                ? entry.id() + "." + entry.normalizedFormat()
                : entry.sha1() + "." + entry.normalizedFormat();
        ScreenVideoPlayer player = PLAYERS.computeIfAbsent(key,
                ignored -> new ScreenVideoPlayer(file, entry.normalizedFormat()));
        LAST_USED.put(key, System.currentTimeMillis());
        return player;
    }

    /**
     * 回收一段时间内没有被渲染用到的解码器与贴图。
     * <p>
     * 分身子弹这类媒体会不断创建新编号，如果不清理，每个子弹都会留下一个解码线程和一张贴图，
     * 数量多了之后新的贴图创建失败，画面上的子弹就越来越看不见。
     */
    public static void prune(long maxIdleMillis) {
        long now = System.currentTimeMillis();
        java.util.Iterator<Map.Entry<String, ScreenVideoPlayer>> iterator = PLAYERS.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, ScreenVideoPlayer> entry = iterator.next();
            long last = LAST_USED.getOrDefault(entry.getKey(), 0L);
            if (now - last > maxIdleMillis) {
                entry.getValue().close();
                iterator.remove();
                LAST_USED.remove(entry.getKey());
            }
        }
    }

    public static void clear() {
        for (ScreenVideoPlayer player : PLAYERS.values()) {
            player.close();
        }
        PLAYERS.clear();
        LAST_USED.clear();
    }
}
