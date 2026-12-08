package com.mcl.cbtc.client;

import com.mcl.cbtc.media.ScreenMedia;
import com.mcl.cbtc.media.ScreenText;
import com.mcl.cbtc.network.SightDisplayPayload;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/**
 * 瞄准组件取景器 HUD 上的 CB 屏幕文本。
 * <p>
 * 与方块屏幕共用同一套位置参数：中心点、旋转、缩放、图层、颜色、描边与字号。
 * 玩家视口本身相当于一块屏幕，所以直接把玩家摄像机看到的画面当作屏幕平面来画。
 */
public final class GunnerSightDisplay {
    /** 一件瞄准组件 ID →（文本编号 → 文本）。 */
    private static final Map<String, Map<String, Entry>> TEXTS = new HashMap<>();

    private GunnerSightDisplay() {
    }

    private record Entry(String number, double centerX, double centerY, double rotation,
                         double scale, int layer, int color, boolean outline, int outlineColor,
                         int size, String text) {
    }

    public static void accept(SightDisplayPayload payload) {
        String id = payload.sightId();
        String number = payload.number() == null ? "" : payload.number().trim();
        if (id == null || id.isBlank() || number.isEmpty()) {
            return;
        }
        Map<String, Entry> texts = TEXTS.computeIfAbsent(id, ignored -> new HashMap<>());
        if (payload.text() == null || payload.text().isEmpty()) {
            texts.remove(number);
            if (texts.isEmpty()) {
                TEXTS.remove(id);
            }
            return;
        }
        double[] values = ScreenMedia.parseTransform(payload.transform());
        texts.put(number, new Entry(number, values[0], values[1], values[2], values[3],
                (int) values[4], ScreenText.parseColor(payload.color(), 0xFFFFFFFF),
                payload.outline(), ScreenText.parseColor(payload.outlineColor(), 0xFF000000),
                Math.max(1, payload.size()), payload.text()));
    }

    /** 清空某件瞄准组件 HUD 上的全部文本；关机 / 重启时由服务端通知。 */
    public static void clear(String sightId) {
        if (sightId == null || sightId.isBlank()) {
            TEXTS.clear();
        } else {
            TEXTS.remove(sightId);
        }
    }

    /** 在玩家视口上绘制该瞄准组件的全部文本。 */
    public static void render(GuiGraphics graphics, Minecraft minecraft, String sightId,
                              int width, int height) {
        Map<String, Entry> texts = sightId == null || sightId.isBlank() ? null : TEXTS.get(sightId);
        if (texts == null || texts.isEmpty()) {
            return;
        }
        List<Entry> entries = new ArrayList<>(texts.values());
        entries.sort(java.util.Comparator.comparingInt(Entry::layer)
                .thenComparing(Entry::number));
        graphics.enableScissor(0, 0, width, height);
        for (Entry entry : entries) {
            draw(graphics, minecraft, entry, width, height);
        }
        graphics.flush();
        graphics.disableScissor();
    }

    private static void draw(GuiGraphics graphics, Minecraft minecraft, Entry entry,
                             int width, int height) {
        double centerX = entry.centerX() * width;
        double centerY = entry.centerY() * height;
        // CB 屏幕：字号是一行文字的高度（屏幕像素），字体 1 行 = 9 个单位
        float fontScale = (float) (Math.max(1, entry.size()) / 9.0D * Math.max(0.05D, entry.scale()));
        String[] lines = entry.text().split("\n", -1);
        double totalHeight = lines.length * 9.0D;
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(centerX, centerY, 0.0D);
        pose.mulPose(Axis.ZP.rotationDegrees((float) entry.rotation()));
        pose.scale(fontScale, fontScale, 1.0F);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (line.isEmpty()) {
                continue;
            }
            // 与 CB 屏幕完全相同的字体批渲染与描边算法
            net.minecraft.util.FormattedCharSequence sequence =
                    net.minecraft.network.chat.Component.literal(line).getVisualOrderText();
            float x = -minecraft.font.width(sequence) / 2.0F;
            float y = (float) (-totalHeight / 2.0D + i * 9.0D);
            if (entry.outline()) {
                minecraft.font.drawInBatch8xOutline(sequence, x, y, entry.color(),
                        entry.outlineColor(), pose.last().pose(), graphics.bufferSource(),
                        net.minecraft.client.renderer.LightTexture.FULL_BRIGHT);
            } else {
                minecraft.font.drawInBatch(sequence, x, y, entry.color(), false,
                        pose.last().pose(), graphics.bufferSource(),
                        net.minecraft.client.gui.Font.DisplayMode.NORMAL, 0,
                        net.minecraft.client.renderer.LightTexture.FULL_BRIGHT);
            }
        }
        pose.popPose();
    }
}
