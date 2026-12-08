package com.mcl.cbtc.media;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/**
 * 一块 CB 屏幕（屏幕组）上正在展示的一段媒体。
 * <p>
 * 编号由积木指定，同一块屏幕上同编号的媒体会被覆盖。编号本质是文字标识，可以写数字，
 * 也可以写文字；分身使用随机 UUID 作为编号。位置参数用屏幕组内的比例坐标保存：
 * 0.5 / 0.5 表示屏幕正中，旋转以中心点为轴，缩放 1 表示视频刚好完整放进屏幕。
 */
public final class ScreenMedia {
    public String number = "1";
    public String videoId = "";
    public String diskId = "";
    public String name = "";
    public String format = "mp4";
    public String sha1 = "";
    public int width;
    public int height;
    public int fps;
    public int frames;
    /** 中心点在屏幕组里的比例坐标。 */
    public double centerX = 0.5D;
    public double centerY = 0.5D;
    /** 旋转角度（度，顺时针）。 */
    public double rotation;
    /** 等比缩放倍数；1 表示完整放进屏幕。 */
    public double scale = 1.0D;
    /** 图层：数值越大越靠前，渲染时后画。 */
    public int layer;
    /** 强制铺满屏幕：忽略媒体比例，直接拉伸到整块屏幕。 */
    public boolean forceFill;
    public String audioDevice = "";
    /** 音频播放位置（主世界坐标）与可听范围；范围 0 表示不播放音频。 */
    public double audioX;
    public double audioY;
    public double audioZ;
    public int audioRange;
    /** 播放音量与倍速；倍速作用于进度推进和画面/音频。 */
    public double audioVolume = 1.0D;
    public double playbackSpeed = 1.0D;
    public boolean playing;
    /** 当前播放到的秒数。 */
    public double position;
    /** 播放完成标记：播放到末尾后置位，重新播放 / 跳转时清除。 */
    public boolean finished;
    /** 被「隐藏」时不渲染画面，但声音照常播放；「显示」时恢复画面。 */
    public boolean hidden;
    /** 分身的本体编号；空串表示这是普通媒体，不是分身。 */
    public String sourceNumber = "";

    public double duration() {
        return fps <= 0 ? 0.0D : frames / (double) fps;
    }

    public ScreenMedia copy() {
        ScreenMedia copy = new ScreenMedia();
        copy.number = number;
        copy.videoId = videoId;
        copy.diskId = diskId;
        copy.name = name;
        copy.format = format;
        copy.sha1 = sha1;
        copy.width = width;
        copy.height = height;
        copy.fps = fps;
        copy.frames = frames;
        copy.centerX = centerX;
        copy.centerY = centerY;
        copy.rotation = rotation;
        copy.scale = scale;
        copy.layer = layer;
        copy.forceFill = forceFill;
        copy.audioDevice = audioDevice;
        copy.audioX = audioX;
        copy.audioY = audioY;
        copy.audioZ = audioZ;
        copy.audioRange = audioRange;
        copy.audioVolume = audioVolume;
        copy.playbackSpeed = playbackSpeed;
        copy.playing = playing;
        copy.position = position;
        copy.finished = finished;
        copy.hidden = hidden;
        copy.sourceNumber = sourceNumber;
        return copy;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("Number", number == null ? "" : number);
        tag.putString("Video", videoId == null ? "" : videoId);
        tag.putString("Disk", diskId == null ? "" : diskId);
        tag.putString("Name", name == null ? "" : name);
        tag.putString("Format", format == null ? "" : format);
        tag.putString("Sha1", sha1 == null ? "" : sha1);
        tag.putInt("W", width);
        tag.putInt("H", height);
        tag.putInt("Fps", fps);
        tag.putInt("Frames", frames);
        tag.putDouble("Cx", centerX);
        tag.putDouble("Cy", centerY);
        tag.putDouble("Rot", rotation);
        tag.putDouble("Scale", scale);
        tag.putInt("Layer", layer);
        tag.putBoolean("Fill", forceFill);
        tag.putString("Audio", audioDevice == null ? "" : audioDevice);
        tag.putDouble("AudioX", audioX);
        tag.putDouble("AudioY", audioY);
        tag.putDouble("AudioZ", audioZ);
        tag.putInt("AudioRange", audioRange);
        tag.putDouble("AudioVolume", audioVolume);
        tag.putDouble("Speed", playbackSpeed);
        tag.putBoolean("Playing", playing);
        tag.putDouble("Pos", position);
        tag.putBoolean("Finished", finished);
        tag.putBoolean("Hidden", hidden);
        tag.putString("Source", sourceNumber == null ? "" : sourceNumber);
        return tag;
    }

    public static ScreenMedia load(CompoundTag tag) {
        ScreenMedia media = new ScreenMedia();
        // 旧存档的编号是整数，读出来转成文字标识
        media.number = tag.contains("Number", Tag.TAG_STRING)
                ? tag.getString("Number") : Integer.toString(tag.getInt("Number"));
        media.videoId = tag.getString("Video");
        media.diskId = tag.getString("Disk");
        media.name = tag.getString("Name");
        media.format = tag.getString("Format");
        if (media.format.isBlank()) {
            media.format = "mp4";
        }
        media.sha1 = tag.getString("Sha1");
        media.width = tag.getInt("W");
        media.height = tag.getInt("H");
        media.fps = tag.getInt("Fps");
        media.frames = tag.getInt("Frames");
        media.centerX = tag.contains("Cx") ? tag.getDouble("Cx") : 0.5D;
        media.centerY = tag.contains("Cy") ? tag.getDouble("Cy") : 0.5D;
        media.rotation = tag.getDouble("Rot");
        media.scale = tag.contains("Scale") ? tag.getDouble("Scale") : 1.0D;
        media.layer = tag.getInt("Layer");
        media.forceFill = tag.getBoolean("Fill");
        media.audioDevice = tag.getString("Audio");
        media.audioX = tag.getDouble("AudioX");
        media.audioY = tag.getDouble("AudioY");
        media.audioZ = tag.getDouble("AudioZ");
        media.audioRange = tag.getInt("AudioRange");
        media.audioVolume = tag.contains("AudioVolume") ? tag.getDouble("AudioVolume") : 1.0D;
        media.playbackSpeed = tag.contains("Speed") ? tag.getDouble("Speed") : 1.0D;
        media.playing = tag.getBoolean("Playing");
        media.position = tag.getDouble("Pos");
        media.finished = tag.getBoolean("Finished");
        media.hidden = tag.getBoolean("Hidden");
        media.sourceNumber = tag.contains("Source", Tag.TAG_STRING)
                ? tag.getString("Source") : Integer.toString(tag.getInt("Source"));
        if ("0".equals(media.sourceNumber)) {
            media.sourceNumber = "";
        }
        return media;
    }

    /** 解析界面里保存的 "cx,cy,rot,scale,layer"，格式不合法时回落到默认值。 */
    public static double[] parseTransform(String raw) {
        double[] values = {0.5D, 0.5D, 0.0D, 1.0D, 0.0D, 0.5D, 0.5D, 0.0D};
        if (raw == null || raw.isBlank()) {
            return values;
        }
        String[] parts = raw.split(",");
        for (int i = 0; i < values.length && i < parts.length; i++) {
            try {
                values[i] = Double.parseDouble(parts[i].trim());
            } catch (NumberFormatException ignored) {
            }
        }
        // 位置允许超出屏幕：中心完全离开屏幕时元素自然不再显示，不再强行夹到边缘
        values[0] = Math.max(-8.0D, Math.min(9.0D, values[0]));
        values[1] = Math.max(-8.0D, Math.min(9.0D, values[1]));
        values[3] = Math.max(0.05D, Math.min(8.0D, values[3]));
        values[4] = Math.max(-64.0D, Math.min(64.0D, Math.round(values[4])));
        values[5] = Math.max(0.0D, Math.min(1.0D, values[5]));
        values[6] = Math.max(0.0D, Math.min(1.0D, values[6]));
        values[7] = values[7] >= 0.5D ? 1.0D : 0.0D;
        return values;
    }

    public static String formatTransform(double centerX, double centerY, double rotation, double scale,
                                         int layer) {
        return String.format(java.util.Locale.ROOT, "%.4f,%.4f,%.2f,%.3f,%d",
                centerX, centerY, rotation, scale, layer);
    }

    /** 额外携带编辑器的锚点与强制铺满开关；渲染端只读前 5 个值 + fill。 */
    public static String formatTransform(double centerX, double centerY, double rotation, double scale,
                                         int layer, double pivotX, double pivotY, boolean forceFill) {
        return String.format(java.util.Locale.ROOT, "%.4f,%.4f,%.2f,%.3f,%d,%.4f,%.4f,%d",
                centerX, centerY, rotation, scale, layer, pivotX, pivotY, forceFill ? 1 : 0);
    }
}
