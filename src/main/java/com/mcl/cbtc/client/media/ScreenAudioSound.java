package com.mcl.cbtc.client.media;

import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * 屏幕视频的音轨实例。
 * <p>
 * 与网络音乐一样关掉引擎自带的 16 格线性衰减，由 tick 按音频设备范围自己淡出；
 * 真正的音频数据由 {@link PcmAudioStream} 从当前播放秒数开始提供。
 */
public final class ScreenAudioSound extends AbstractTickableSoundInstance {
    private final Path pcm;
    private final double startSeconds;
    private final int range;
    private final float baseVolume;
    /** HUD 音轨：不按距离衰减，只给佩戴者本人听。 */
    private final boolean hud;

    public ScreenAudioSound(Path pcm, double startSeconds, double x, double y, double z, int range,
                            float volume, float speed) {
        this(pcm, startSeconds, x, y, z, range, volume, speed, false);
    }

    public ScreenAudioSound(Path pcm, double startSeconds, double x, double y, double z, int range,
                            float volume, float speed, boolean hud) {
        super(SoundEvents.MUSIC_DISC_13.value(), SoundSource.RECORDS, SoundInstance.createUnseededRandom());
        this.hud = hud;
        this.pcm = pcm;
        this.startSeconds = startSeconds;
        this.attenuation = SoundInstance.Attenuation.NONE;
        this.looping = false;
        this.delay = 0;
        this.relative = false;
        this.pitch = Math.max(0.05F, Math.min(4.0F, speed));
        this.x = x;
        this.y = y;
        this.z = z;
        this.range = Math.max(1, range);
        this.baseVolume = volume <= 0 ? 1.0F : Math.min(1.0F, volume);
        this.volume = this.baseVolume;
    }

    @Override
    public void tick() {
        var player = Minecraft.getInstance().player;
        if (player == null) {
            stop();
            return;
        }
        if (hud) {
            // 瞄准组件 HUD 音轨只属于佩戴者，不做距离衰减
            this.volume = baseVolume;
            return;
        }
        double distance = Math.sqrt(player.distanceToSqr(x, y, z));
        if (distance > range) {
            this.volume = 0.0F;
            return;
        }
        this.volume = baseVolume * (float) Math.max(0.0, 1.0 - distance / range);
    }

    public void stopNow() {
        stop();
    }

    @Override
    public CompletableFuture<AudioStream> getStream(SoundBufferLibrary soundBuffers, Sound sound,
                                                    boolean looping) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return new PcmAudioStream(pcm, startSeconds);
            } catch (Exception exception) {
                return null;
            }
        }, Util.backgroundExecutor());
    }
}
