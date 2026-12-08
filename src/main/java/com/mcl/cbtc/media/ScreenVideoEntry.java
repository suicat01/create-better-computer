package com.mcl.cbtc.media;

import net.minecraft.nbt.CompoundTag;

/**
 * 硬盘视频库中的一条记录。
 * <p>
 * 真正的数据在服务端 {@code world/cbtc_screen/<硬盘ID>/<视频ID>.<format>}。
 * format 为 cbs 时是转码后的 JPEG 帧包，为 mp4/gif/png/... 时是原画直传的原始文件。
 * 硬盘物品的 NBT 里只保存这份元数据，视频和硬盘 ID 绑定。
 */
public record ScreenVideoEntry(String id, String name, int width, int height, int fps,
                               int frames, long bytes, String sha1, String format) {

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", id == null ? "" : id);
        tag.putString("name", name == null ? "" : name);
        tag.putInt("width", width);
        tag.putInt("height", height);
        tag.putInt("fps", fps);
        tag.putInt("frames", frames);
        tag.putLong("bytes", bytes);
        tag.putString("sha1", sha1 == null ? "" : sha1);
        tag.putString("format", normalizedFormat());
        return tag;
    }

    public static ScreenVideoEntry load(CompoundTag tag) {
        return new ScreenVideoEntry(tag.getString("id"), tag.getString("name"),
                tag.getInt("width"), tag.getInt("height"), tag.getInt("fps"),
                tag.getInt("frames"), tag.getLong("bytes"), tag.getString("sha1"),
                tag.getString("format"));
    }

    /** 实际文件名；旧存档没有 format 时按 cbs 处理。 */
    public String fileName() {
        return id + "." + normalizedFormat();
    }

    public String normalizedFormat() {
        return format == null || format.isBlank() ? "cbs" : format;
    }

    /** 时长（秒），仅用于界面展示。 */
    public double seconds() {
        return fps <= 0 ? 0.0D : frames / (double) fps;
    }
}
