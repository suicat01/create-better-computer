package com.mcl.cbtc.media;

/** 同步给客户端的文本快照。 */
public record ScreenTextView(String number, String text,
                             double centerX, double centerY, double rotation, double scale, int layer,
                             double pivotX, double pivotY,
                             int color, boolean outline, int outlineColor, double fontSize,
                             boolean hidden) {

    public static ScreenTextView of(ScreenText entry) {
        return new ScreenTextView(entry.number, entry.text, entry.centerX, entry.centerY,
                entry.rotation, entry.scale, entry.layer, entry.pivotX, entry.pivotY,
                entry.color, entry.outline, entry.outlineColor, entry.fontSize, entry.hidden);
    }
}
