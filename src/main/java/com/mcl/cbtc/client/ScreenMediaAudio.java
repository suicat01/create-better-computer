package com.mcl.cbtc.client;

import com.mcl.cbtc.client.media.RemoteVideoCache;
import com.mcl.cbtc.client.media.ScreenAudioCache;
import com.mcl.cbtc.client.media.ScreenAudioSound;
import com.mcl.cbtc.media.ScreenMediaView;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/**
 * 客户端屏幕视频音轨调度。
 * <p>
 * 根据服务端同步的播放状态，在播放时启动一个 {@link ScreenAudioSound}；
 * 暂停、跳转或播放结束时停掉并按新进度重新开始，保证声音和画面大致同步。
 */
public final class ScreenMediaAudio {
    /** 与画面允许的最大偏差（秒）；超过就重新对齐。 */
    private static final double DRIFT_TOLERANCE = 0.75D;

    private static final Map<String, Active> ACTIVE = new HashMap<>();

    private ScreenMediaAudio() {
    }

    private record Active(ScreenAudioSound sound, double startSeconds, long startTick, Path pcm,
                          double speed) {
    }

    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            clear();
            return;
        }
        long now = minecraft.level.getGameTime();
        Set<String> seen = new HashSet<>();
        for (ScreenMediaClient.Group group : ScreenMediaClient.groups()) {
            for (ScreenMediaView media : group.media()) {
                String key = key(group, media);
                seen.add(key);
                if (!media.playing() || media.audioRange() <= 0) {
                    stop(key);
                    continue;
                }
                if (RemoteVideoCache.file(media.sha1(), media.videoId(), media.format()) == null) {
                    RemoteVideoCache.ensure(group.master(), media.diskId(), media.videoId(),
                            media.format(), media.sha1(), media.name());
                    continue;
                }
                Path pcm = ScreenAudioCache.ready(media);
                if (pcm == null) {
                    ScreenAudioCache.ensure(media);
                    continue;
                }
                double target = ScreenMediaClient.currentSeconds(group, media);
                Active active = ACTIVE.get(key);
                if (active != null) {
                    double speed = Math.max(0.05D, Math.min(4.0D, media.playbackSpeed()));
                    double expected = active.startSeconds()
                            + (now - active.startTick()) / 20.0D * active.speed();
                    if (!active.pcm().equals(pcm)
                            || Math.abs(active.speed() - speed) > 0.001D
                            || Math.abs(expected - target) > DRIFT_TOLERANCE) {
                        stop(key);
                        active = null;
                    }
                }
                if (active == null) {
                    Vec3 position = audioPosition(group.master(), media);
                    float volume = (float) Math.max(0.0D, Math.min(2.0D, media.audioVolume()));
                    float speed = (float) Math.max(0.05D, Math.min(4.0D, media.playbackSpeed()));
                    ScreenAudioSound sound = new ScreenAudioSound(pcm, target,
                            position.x, position.y, position.z, media.audioRange(), volume, speed);
                    minecraft.getSoundManager().play(sound);
                    ACTIVE.put(key, new Active(sound, target, now, pcm, speed));
                }
            }
        }
        ACTIVE.entrySet().removeIf(entry -> {
            if (seen.contains(entry.getKey())) {
                return false;
            }
            entry.getValue().sound().stopNow();
            return true;
        });
    }

    /** 音频设备坐标；旧存档没有写坐标时退回屏幕组中心。 */
    private static Vec3 audioPosition(BlockPos master, ScreenMediaView media) {
        if (media.audioX() == 0.0D && media.audioY() == 0.0D && media.audioZ() == 0.0D) {
            return Vec3.atCenterOf(master);
        }
        return new Vec3(media.audioX(), media.audioY(), media.audioZ());
    }

    private static String key(ScreenMediaClient.Group group, ScreenMediaView media) {
        return group.master().asLong() + ":" + media.number();
    }

    private static void stop(String key) {
        Active active = ACTIVE.remove(key);
        if (active != null) {
            active.sound().stopNow();
        }
    }

    public static void clear() {
        for (Active active : ACTIVE.values()) {
            active.sound().stopNow();
        }
        ACTIVE.clear();
    }
}
