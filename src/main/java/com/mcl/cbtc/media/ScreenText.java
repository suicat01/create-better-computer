package com.mcl.cbtc.media;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/**
 * 屏幕组上的一段文本。
 * <p>
 * 位置 / 旋转 / 缩放与视频共用同一套 transform 字符串，所以可以直接复用视频的位置编辑器；
 * 颜色、描边与字号单独保存。
 */
public final class ScreenText {
    /** 同一块屏幕上同编号的文本会被覆盖；编号是文字标识，分身使用 UUID。 */
    public String number = "1";
    public String text = "";
    public double centerX = 0.5D;
    public double centerY = 0.5D;
    public double rotation;
    public double scale = 1.0D;
    public int layer;
    public double pivotX = 0.5D;
    public double pivotY = 0.5D;
    /** 文字颜色，ARGB。 */
    public int color = 0xFFFFFFFF;
    public boolean outline;
    /** 描边颜色，ARGB。 */
    public int outlineColor = 0xFF000000;
    /** 字号：一行文字的高度（屏幕像素）。 */
    public double fontSize = 16.0D;
    /** 被「暂停」时隐藏（不删除），「播放」时重新显示。 */
    public boolean hidden;
    /** 分身的本体编号；空串表示普通文本，不是分身。 */
    public String sourceNumber = "";

    public ScreenText copy() {
        ScreenText copy = new ScreenText();
        copy.number = number;
        copy.text = text;
        copy.centerX = centerX;
        copy.centerY = centerY;
        copy.rotation = rotation;
        copy.scale = scale;
        copy.layer = layer;
        copy.pivotX = pivotX;
        copy.pivotY = pivotY;
        copy.color = color;
        copy.outline = outline;
        copy.outlineColor = outlineColor;
        copy.fontSize = fontSize;
        copy.hidden = hidden;
        copy.sourceNumber = sourceNumber;
        return copy;
    }

    /** 内容完全相同：重复执行同一个文本积木时不必反复同步、反复标脏区块。 */
    public boolean sameContent(ScreenText other) {
        return other != null
                && number.equals(other.number)
                && text.equals(other.text)
                && Double.compare(centerX, other.centerX) == 0
                && Double.compare(centerY, other.centerY) == 0
                && Double.compare(rotation, other.rotation) == 0
                && Double.compare(scale, other.scale) == 0
                && layer == other.layer
                && color == other.color
                && outline == other.outline
                && outlineColor == other.outlineColor
                && Double.compare(fontSize, other.fontSize) == 0;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("Number", number == null ? "" : number);
        tag.putString("Text", text == null ? "" : text);
        tag.putDouble("Cx", centerX);
        tag.putDouble("Cy", centerY);
        tag.putDouble("Rot", rotation);
        tag.putDouble("Scale", scale);
        tag.putInt("Layer", layer);
        tag.putDouble("Px", pivotX);
        tag.putDouble("Py", pivotY);
        tag.putInt("Color", color);
        tag.putBoolean("Outline", outline);
        tag.putInt("OutlineColor", outlineColor);
        tag.putDouble("Size", fontSize);
        tag.putBoolean("Hidden", hidden);
        tag.putString("Source", sourceNumber == null ? "" : sourceNumber);
        return tag;
    }

    public static ScreenText load(CompoundTag tag) {
        ScreenText entry = new ScreenText();
        // 旧存档的编号是整数，读出来转成文字标识
        entry.number = tag.contains("Number", Tag.TAG_STRING)
                ? tag.getString("Number") : Integer.toString(tag.getInt("Number"));
        entry.text = tag.getString("Text");
        entry.centerX = tag.contains("Cx") ? tag.getDouble("Cx") : 0.5D;
        entry.centerY = tag.contains("Cy") ? tag.getDouble("Cy") : 0.5D;
        entry.rotation = tag.getDouble("Rot");
        entry.scale = tag.contains("Scale") ? tag.getDouble("Scale") : 1.0D;
        entry.layer = tag.getInt("Layer");
        entry.pivotX = tag.contains("Px") ? tag.getDouble("Px") : 0.5D;
        entry.pivotY = tag.contains("Py") ? tag.getDouble("Py") : 0.5D;
        entry.color = tag.contains("Color") ? tag.getInt("Color") : 0xFFFFFFFF;
        entry.outline = tag.getBoolean("Outline");
        entry.outlineColor = tag.contains("OutlineColor") ? tag.getInt("OutlineColor") : 0xFF000000;
        entry.fontSize = tag.contains("Size") ? tag.getDouble("Size") : 16.0D;
        entry.hidden = tag.getBoolean("Hidden");
        entry.sourceNumber = tag.contains("Source", Tag.TAG_STRING)
                ? tag.getString("Source") : Integer.toString(tag.getInt("Source"));
        if ("0".equals(entry.sourceNumber)) {
            entry.sourceNumber = "";
        }
        return entry;
    }

    /**
     * 解析 {@code #RRGGBB} / {@code RRGGBB} / {@code #AARRGGBB} 颜色，失败时返回 fallback。
     * 六位颜色自动补成不透明。
     */
    public static int parseColor(String raw, int fallback) {
        if (raw == null) {
            return fallback;
        }
        String value = raw.trim();
        if (value.startsWith("#")) {
            value = value.substring(1);
        }
        if (value.length() != 6 && value.length() != 8) {
            return fallback;
        }
        try {
            long parsed = Long.parseLong(value, 16);
            if (value.length() == 6) {
                parsed |= 0xFF000000L;
            }
            return (int) parsed;
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    /** 颜色的可读写法 {@code #AARRGGBB}。 */
    public static String formatColor(int color) {
        return String.format(java.util.Locale.ROOT, "#%08X", color);
    }
}
