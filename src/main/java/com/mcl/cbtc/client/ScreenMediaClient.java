package com.mcl.cbtc.client;

import com.mcl.cbtc.media.ScreenMediaView;
import com.mcl.cbtc.network.ScreenMediaSyncPayload;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * 客户端保存的屏幕媒体状态。屏幕组里每一格都映射到同一份数据，
 * 渲染时只有 master 那格负责画整块大屏。
 */
public final class ScreenMediaClient {
    private ScreenMediaClient() {
    }

    public record Group(String dimension, BlockPos master, List<BlockPos> members, int width, int height,
                        Direction facing, long receivedTick, List<ScreenMediaView> media,
                        List<com.mcl.cbtc.media.ScreenTextView> texts) {
        /**
         * 收到同步后过了多少秒，用于把播放进度外推到当前帧。
         * <p>
         * 不能只用 gameTime：它每 tick（20 Hz）才变一次，视频会变成每秒只更新 20 次，
         * 30/60fps 的视频看起来就是严重抽帧。渲染时把 partialTick 也加上，
         * 帧号才能随渲染帧率平滑前进。
         */
        public double elapsedSeconds(float partialTick) {
            var level = Minecraft.getInstance().level;
            if (level == null) {
                return 0.0D;
            }
            double ticks = Math.max(0, level.getGameTime() - receivedTick)
                    + Math.max(0.0F, Math.min(1.0F, partialTick));
            return ticks / 20.0D;
        }

        public double elapsedSeconds() {
            return elapsedSeconds(0.0F);
        }
    }

    private static final Map<BlockPos, Group> BY_MEMBER = new ConcurrentHashMap<>();

    public static void accept(ScreenMediaSyncPayload payload) {
        var level = Minecraft.getInstance().level;
        long now = level == null ? 0L : level.getGameTime();
        Group previous = previous(payload.dimension(), payload.master());
        List<ScreenMediaView> media = new java.util.ArrayList<>(payload.media().size());
        for (ScreenMediaView view : payload.media()) {
            media.add(smooth(previous, view));
        }
        Group group = new Group(payload.dimension(), payload.master(), payload.members(), payload.width(),
                payload.height(), payload.facing(), now, List.copyOf(media),
                payload.texts() == null ? List.of() : payload.texts());
        BY_MEMBER.entrySet().removeIf(entry -> entry.getValue().master().equals(payload.master())
                && entry.getValue().dimension().equals(payload.dimension()));
        for (BlockPos member : payload.members()) {
            BY_MEMBER.put(member.immutable(), group);
        }
    }

    private static Group previous(String dimension, BlockPos master) {
        for (Group group : BY_MEMBER.values()) {
            if (group.master().equals(master) && group.dimension().equals(dimension)) {
                return group;
            }
        }
        return null;
    }

    /**
     * 播放中的定期同步只用来校正进度，但网络/线程延迟会让服务端位置比客户端外推值晚一两刻。
     * 直接采用会让帧号倒退几帧，触发解码器重新定位；小幅落后时保留客户端进度即可。
     */
    private static ScreenMediaView smooth(Group previous, ScreenMediaView incoming) {
        if (previous == null || !incoming.playing()) {
            return incoming;
        }
        ScreenMediaView old = null;
        for (ScreenMediaView candidate : previous.media()) {
            if (candidate.number().equals(incoming.number())
                    && java.util.Objects.equals(candidate.videoId(), incoming.videoId())) {
                old = candidate;
                break;
            }
        }
        if (old == null || !old.playing()) {
            return incoming;
        }
        double expected = old.position() + previous.elapsedSeconds();
        double delta = incoming.position() - expected;
        if (delta < 0.0D && delta > -0.25D) {
            return incoming.withPosition(expected);
        }
        return incoming;
    }

    public static Group at(BlockPos pos) {
        Group group = BY_MEMBER.get(pos);
        var level = Minecraft.getInstance().level;
        if (group == null || level == null) {
            return null;
        }
        // 不同维度可能有相同坐标的屏幕，按维度过滤，避免切换维度后残留画面
        return group.dimension().equals(level.dimension().location().toString()) ? group : null;
    }

    /** 当前客户端收到过的全部屏幕组（同一组的多个成员只返回一次，且只含当前维度）。 */
    public static java.util.Collection<Group> groups() {
        var level = Minecraft.getInstance().level;
        if (level == null) {
            return List.of();
        }
        String dimension = level.dimension().location().toString();
        java.util.LinkedHashSet<Group> unique = new java.util.LinkedHashSet<>(BY_MEMBER.values());
        return unique.stream().filter(group -> group.dimension().equals(dimension)).toList();
    }

    /** 客户端退出世界时清空，避免跨存档残留。 */
    /** 屏幕方块被拆掉时，客户端立即移除整组，停止渲染和声音。 */
    public static void removeBlock(BlockPos pos) {
        Group group = BY_MEMBER.get(pos);
        if (group == null) {
            return;
        }
        BY_MEMBER.entrySet().removeIf(entry -> entry.getValue().master().equals(group.master())
                && entry.getValue().dimension().equals(group.dimension()));
    }

    public static void clear() {
        BY_MEMBER.clear();
    }

    public static double currentSeconds(Group group, ScreenMediaView media, float partialTick) {
        double seconds = media.position();
        if (media.playing()) {
            seconds += group.elapsedSeconds(partialTick) * Math.max(0.05D, media.playbackSpeed());
        }
        double duration = media.duration();
        if (duration > 0) {
            seconds = Math.min(duration, seconds);
        }
        return Math.max(0.0D, seconds);
    }

    public static double currentSeconds(Group group, ScreenMediaView media) {
        return currentSeconds(group, media, 0.0F);
    }
}
