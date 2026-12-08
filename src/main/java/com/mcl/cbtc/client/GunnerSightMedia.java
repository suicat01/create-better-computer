package com.mcl.cbtc.client;

import com.mcl.cbtc.client.media.RemoteVideoCache;
import com.mcl.cbtc.client.media.ScreenAudioCache;
import com.mcl.cbtc.client.media.ScreenAudioSound;
import com.mcl.cbtc.client.media.ScreenVideoPlayer;
import com.mcl.cbtc.client.media.ScreenVideoPlayers;
import com.mcl.cbtc.media.ScreenMediaView;
import com.mcl.cbtc.network.SightMediaPayload;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * 瞄准组件取景器 HUD 上由「CB屏幕播放媒体」写入的视频 / 图片。
 * <p>
 * 位置、旋转、缩放、图层、铺满等参数与方块屏幕一致；玩家视口就是屏幕平面。
 */
public final class GunnerSightMedia {
    private static final Map<String, Map<String, Entry>> MEDIA = new HashMap<>();
    /** 正在播放的 HUD 视频音轨：瞄准组件 id + 媒体编号 → 音轨。 */
    private static final Map<String, Active> ACTIVE = new HashMap<>();

    private GunnerSightMedia() {
    }

    private record Active(ScreenAudioSound sound, double startSeconds, long startTick, Path pcm,
                          double speed) {
    }

    private static final class Entry {
        final ScreenMediaView media;
        final BlockPos anchor;
        final long receivedMillis;
        final double basePosition;

        Entry(ScreenMediaView media, BlockPos anchor, long receivedMillis, double basePosition) {
            this.media = media;
            this.anchor = anchor;
            this.receivedMillis = receivedMillis;
            this.basePosition = basePosition;
        }
    }

    public static void accept(SightMediaPayload payload) {
        String sightId = payload.sightId();
        if (sightId == null || sightId.isBlank()) {
            return;
        }
        Map<String, Entry> media = MEDIA.computeIfAbsent(sightId, ignored -> new HashMap<>());
        if (payload.remove() || payload.media() == null) {
            if (payload.media() != null && payload.media().number() != null) {
                media.remove(payload.media().number());
            } else {
                media.clear();
            }
            if (media.isEmpty()) {
                MEDIA.remove(sightId);
            }
            return;
        }
        ScreenMediaView incoming = payload.media();
        String number = incoming.number() == null ? "" : incoming.number();
        long now = System.currentTimeMillis();
        Entry old = media.get(number);
        boolean sameVideo = old != null
                && java.util.Objects.equals(old.media.videoId(), incoming.videoId())
                && java.util.Objects.equals(old.media.sha1(), incoming.sha1());
        // 重复执行放置积木时不要在每一刻把进度重置回 0
        double base = sameVideo ? currentSeconds(old, now) : incoming.position();
        media.put(number, new Entry(incoming, payload.anchor(), now, base));
    }

    /**
     * 每个客户端 tick 推进 HUD 视频音轨。
     * <p>
     * 只有戴着瞄准组件时才播放；音轨不做距离衰减，所以只有佩戴者本人能听到。
     */
    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        Player player = minecraft.player;
        if (player == null || minecraft.level == null || !GunnerSightOverlay.isWearing(player)) {
            stopAll();
            return;
        }
        ItemStack sight = GunnerSightOverlay.wornSight(player);
        String sightId = sight.isEmpty() ? "" : com.mcl.cbtc.item.GunnerSightItem.id(sight);
        Map<String, Entry> mediaMap = sightId.isBlank() ? null : MEDIA.get(sightId);
        if (mediaMap == null) {
            stopAll();
            return;
        }
        long now = minecraft.level.getGameTime();
        Set<String> seen = new HashSet<>();
        for (Entry entry : mediaMap.values()) {
            ScreenMediaView media = entry.media;
            String key = sightId + ":" + media.number();
            seen.add(key);
            if (!media.playing() || media.fps() <= 0) {
                stop(key);
                continue;
            }
            if (RemoteVideoCache.file(media.sha1(), media.videoId(), media.format()) == null) {
                RemoteVideoCache.ensure(entry.anchor, media.diskId(), media.videoId(), media.format(),
                        media.sha1(), media.name());
                continue;
            }
            Path pcm = ScreenAudioCache.ready(media);
            if (pcm == null) {
                ScreenAudioCache.ensure(media);
                continue;
            }
            double target = currentSeconds(entry, System.currentTimeMillis());
            Active active = ACTIVE.get(key);
            if (active != null) {
                double speed = Math.max(0.05D, Math.min(4.0D, media.playbackSpeed()));
                double expected = active.startSeconds()
                        + (now - active.startTick()) / 20.0D * active.speed();
                if (!active.pcm().equals(pcm)
                        || Math.abs(active.speed() - speed) > 0.001D
                        || Math.abs(expected - target) > 0.75D) {
                    stop(key);
                    active = null;
                }
            }
            if (active == null) {
                float volume = (float) Math.max(0.0D, Math.min(2.0D, media.audioVolume()));
                float speed = (float) Math.max(0.05D, Math.min(4.0D, media.playbackSpeed()));
                ScreenAudioSound sound = new ScreenAudioSound(pcm, target, 0, 0, 0, 1, volume, speed, true);
                minecraft.getSoundManager().play(sound);
                ACTIVE.put(key, new Active(sound, target, now, pcm, speed));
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

    /** 清空某件瞄准组件的 HUD 媒体与音轨；关机 / 重启时由服务端通知。 */
    public static void clear(String sightId) {
        if (sightId == null || sightId.isBlank()) {
            stopAll();
            MEDIA.clear();
            return;
        }
        MEDIA.remove(sightId);
        String prefix = sightId + ":";
        ACTIVE.entrySet().removeIf(entry -> {
            if (!entry.getKey().startsWith(prefix)) {
                return false;
            }
            entry.getValue().sound().stopNow();
            return true;
        });
    }

    private static void stop(String key) {
        Active active = ACTIVE.remove(key);
        if (active != null) {
            active.sound().stopNow();
        }
    }

    private static void stopAll() {
        for (Active active : ACTIVE.values()) {
            active.sound().stopNow();
        }
        ACTIVE.clear();
    }

    public static void render(GuiGraphics graphics, Minecraft minecraft, String sightId,
                              int width, int height) {
        Map<String, Entry> media = sightId == null || sightId.isBlank() ? null : MEDIA.get(sightId);
        if (media == null || media.isEmpty()) {
            return;
        }
        List<Entry> entries = new ArrayList<>(media.values());
        entries.sort(java.util.Comparator.comparingInt((Entry entry) -> entry.media.layer())
                .thenComparing(entry -> entry.media.number()));
        graphics.enableScissor(0, 0, width, height);
        long now = System.currentTimeMillis();
        for (Entry entry : entries) {
            draw(graphics, entry, now, width, height);
        }
        graphics.flush();
        graphics.disableScissor();
    }

    private static double currentSeconds(Entry entry, long now) {
        ScreenMediaView media = entry.media;
        double seconds = entry.basePosition;
        if (media.playing()) {
            seconds += (now - entry.receivedMillis) / 1000.0D
                    * Math.max(0.05D, media.playbackSpeed());
        }
        double duration = media.duration();
        if (duration > 0) {
            seconds = Math.min(duration, seconds);
        }
        return Math.max(0, seconds);
    }

    private static void draw(GuiGraphics graphics, Entry entry, long now, int width, int height) {
        ScreenMediaView media = entry.media;
        if (media.width() <= 0 || media.height() <= 0 || media.frames() <= 0) {
            return;
        }
        ScreenVideoPlayer player = ScreenVideoPlayers.playerFor(media, entry.anchor);
        if (player == null) {
            return;
        }
        double seconds = currentSeconds(entry, now);
        double framePosition = seconds * Math.max(1, media.fps());
        framePosition = Math.max(0.0D, Math.min(Math.max(0, media.frames() - 1), framePosition));
        player.requestFrame(framePosition, Math.min(1280, Math.max(256, width * 2)),
                Math.min(1280, Math.max(256, height * 2)), media.playing() && media.fps() < 48);
        ResourceLocation texture = player.textureId();
        if (texture == null) {
            return;
        }
        double scale = Math.max(0.01D, media.scale());
        double drawWidth;
        double drawHeight;
        if (media.forceFill()) {
            drawWidth = width * scale;
            drawHeight = height * scale;
        } else {
            double fit = Math.min(width / (double) Math.max(1, media.width()),
                    height / (double) Math.max(1, media.height()));
            drawWidth = media.width() * fit * scale;
            drawHeight = media.height() * fit * scale;
        }
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(media.centerX() * width, media.centerY() * height, 0.0D);
        pose.mulPose(Axis.ZP.rotationDegrees((float) media.rotation()));
        int w = Math.max(1, (int) Math.round(drawWidth));
        int h = Math.max(1, (int) Math.round(drawHeight));
        graphics.blit(texture, -w / 2, -h / 2, w, h, 0.0F, 0.0F,
                player.textureWidth(), player.textureHeight(),
                player.textureWidth(), player.textureHeight());
        pose.popPose();
    }
}
