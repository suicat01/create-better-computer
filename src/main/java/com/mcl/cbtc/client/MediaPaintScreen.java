package com.mcl.cbtc.client;

import com.mcl.cbtc.CreateBetterComputer;
import com.mcl.cbtc.client.media.RemoteVideoCache;
import com.mcl.cbtc.media.ScreenVideoEntry;
import com.mojang.blaze3d.platform.NativeImage;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * 绘制媒体界面：像素画布 + 画笔 / 取色器 / 油漆桶 / 橡皮擦。
 * <p>
 * 画布以屏幕像素为单位，默认 16×16，宽高可独立修改（1~256，支持长方形）。
 * Ctrl + 滚轮缩放画布，Ctrl + 按住左键拖动平移，Tab 切换工具。
 * 完成并保存时写出一张 PNG，然后回到硬盘界面走正常的上传流程。
 */
public class MediaPaintScreen extends Screen {
    private static final int TOP_BAR = 24;
    private static final int PANEL = 8;
    private static final int TOOL_W = 150;
    private static final int MAX_CANVAS = 256;
    private static final int WHEEL_SIZE = 56;
    private static final int PRESET_SIZE = 10;
    private static final int PRESET_GAP = 3;
    private static final int HISTORY_SIZE = 16;

    private static final int BAR_BG = 0xFF2A241C;
    private static final int PANEL_BG = 0xFF1F1B15;
    private static final int CANVAS_BG = 0xFF15120F;
    private static final int BRASS = 0xFFB08D3C;
    private static final int BRASS_DARK = 0xFF6B4E1E;
    private static final int BRASS_LIGHT = 0xFFF0C86A;
    private static final int TEXT = 0xFFE8DCC0;
    private static final int TEXT_DIM = 0xFF9A9285;
    private static final int ERROR = 0xFFD06A5A;

    private static final int[] PRESET_COLORS = {
            0xFFFFFFFF, 0xFF000000, 0xFFD03A3A, 0xFFE07A2A,
            0xFFE0C23A, 0xFF4CAF50, 0xFF35C4C4, 0xFF3A6FD0,
            0xFF8A4FD0, 0xFFD04FA0, 0xFF9A9285, 0xFF6B4E1E};

    private enum Tool {
        BRUSH, EYEDROPPER, BUCKET, ERASER
    }

    private enum Stage {
        PAINT, REFERENCE
    }

    private final HardDriveVideoScreen parent;
    private final BlockPos pos;

    private Stage stage = Stage.PAINT;
    private Tool tool = Tool.BRUSH;
    private int canvasWidth = 16;
    private int canvasHeight = 16;
    private int[] pixels = new int[16 * 16];

    /** 当前颜色与最近两次用过的颜色。 */
    private int currentColor = 0xFFFFFFFF;
    private int previousColor = 0xFFFFFFFF;
    private int olderColor = 0xFFFFFFFF;

    private EditBox widthBox;
    private EditBox heightBox;

    private String message = "";
    private boolean messageOk = true;

    /** 对比用的虚影：缓冲图里的原始像素（ARGB）。 */
    private int[] ghostPixels;
    private int ghostWidth;
    private int ghostHeight;
    private String ghostName = "";

    private final List<ScreenVideoEntry> referenceEntries = new ArrayList<>();
    private int referenceScroll;

    /** 撤回 / 恢复：最多保留 30 步画布快照。 */
    private static final int MAX_HISTORY = 30;
    private final ArrayDeque<Snapshot> undoStack = new ArrayDeque<>();
    private final ArrayDeque<Snapshot> redoStack = new ArrayDeque<>();

    private record Snapshot(int[] pixels, int width, int height) {
    }

    private ResourceLocation wheelId;
    private DynamicTexture wheelTexture;

    // 每帧布局结果
    private int canvasLeft;
    private int canvasTop;
    private int cellSize = 8;
    private double baseCell = 8.0D;
    private double zoom = 1.0D;
    private double panX;
    private double panY;

    // 命中区域（每帧重建，避免布局与点击计算不一致）
    private final List<int[]> toolHits = new ArrayList<>();
    private final List<int[]> presetHits = new ArrayList<>();
    private final List<int[]> historyHits = new ArrayList<>();
    private int[] wheelHit;

    // 拖拽状态
    private boolean painting;
    private boolean panning;
    private int lastCellX = -1;
    private int lastCellY = -1;

    public MediaPaintScreen(HardDriveVideoScreen parent, BlockPos pos) {
        super(Component.translatable("cbtc.paint.title"));
        this.parent = parent;
        this.pos = pos;
    }

    @Override
    protected void init() {
        widthBox = new EditBox(font, wBoxX(), barY() + 1, 30, 16, Component.literal("W"));
        widthBox.setMaxLength(3);
        widthBox.setValue(Integer.toString(canvasWidth));
        heightBox = new EditBox(font, hBoxX(), barY() + 1, 30, 16, Component.literal("H"));
        heightBox.setMaxLength(3);
        heightBox.setValue(Integer.toString(canvasHeight));
        addRenderableWidget(widthBox);
        addRenderableWidget(heightBox);
        buildColorWheel();
    }

    /** 生成一张圆盘色轮贴图：角度 = 色相，半径 = 饱和度。 */
    private void buildColorWheel() {
        int size = WHEEL_SIZE;
        NativeImage image = new NativeImage(size, size, true);
        double radius = size / 2.0D;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                double dx = x - radius + 0.5D;
                double dy = y - radius + 0.5D;
                double distance = Math.sqrt(dx * dx + dy * dy);
                if (distance > radius) {
                    image.setPixelRGBA(x, y, toNative(0x00000000));
                    continue;
                }
                float hue = (float) ((Math.toDegrees(Math.atan2(dy, dx)) + 360.0D) % 360.0D / 360.0D);
                float saturation = (float) Math.min(1.0D, distance / radius);
                int rgb = hsvToRgb(hue, saturation, 1.0F);
                image.setPixelRGBA(x, y, toNative(0xFF000000 | rgb));
            }
        }
        wheelTexture = new DynamicTexture(image);
        wheelId = CreateBetterComputer.asResource("paint_color_wheel");
        minecraft.getTextureManager().register(wheelId, wheelTexture);
    }

    /** Java 的 ARGB 整数转 NativeImage 期望的 RGBA 字节序。 */
    private static int toNative(int argb) {
        return (argb & 0xFF00FF00) | ((argb >>> 16) & 0xFF) | ((argb & 0xFF) << 16);
    }

    private static int hsvToRgb(float hue, float saturation, float value) {
        float h = (hue - (float) Math.floor(hue)) * 6.0F;
        int index = (int) h;
        float f = h - index;
        float p = value * (1.0F - saturation);
        float q = value * (1.0F - f * saturation);
        float t = value * (1.0F - (1.0F - f) * saturation);
        float r;
        float g;
        float b;
        switch (index % 6) {
            case 0 -> { r = value; g = t; b = p; }
            case 1 -> { r = q; g = value; b = p; }
            case 2 -> { r = p; g = value; b = t; }
            case 3 -> { r = p; g = q; b = value; }
            case 4 -> { r = t; g = p; b = value; }
            default -> { r = value; g = p; b = q; }
        }
        return ((int) (r * 255.0F) << 16) | ((int) (g * 255.0F) << 8) | (int) (b * 255.0F);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // 背景必须在所有自定义控件之前画；renderBackground 留空，避免 super.render 再盖一层蒙版
        g.fill(0, 0, width, height, 0xF0100E0C);
        drawTopBar(g, mouseX, mouseY);
        int panelLeft = PANEL;
        int panelTop = TOP_BAR + PANEL;
        int panelHeight = height - panelTop - PANEL;
        g.fill(panelLeft, panelTop, panelLeft + TOOL_W, panelTop + panelHeight, PANEL_BG);
        g.renderOutline(panelLeft, panelTop, TOOL_W, panelHeight, BRASS_DARK);

        drawTools(g, mouseX, mouseY, panelLeft, panelTop);

        int canvasLeftArea = barLeft();
        int canvasTopArea = TOP_BAR + PANEL;
        int canvasRight = width - PANEL;
        int canvasBottom = barY() - 6;
        g.fill(canvasLeftArea, canvasTopArea, canvasRight, canvasBottom, CANVAS_BG);
        g.renderOutline(canvasLeftArea, canvasTopArea, canvasRight - canvasLeftArea,
                canvasBottom - canvasTopArea, BRASS_DARK);

        if (stage == Stage.REFERENCE) {
            drawReferenceList(g, mouseX, mouseY, canvasLeftArea, canvasTopArea, canvasRight, canvasBottom);
        } else {
            drawCanvas(g);
            drawBottomBar(g, mouseX, mouseY);
        }

        if (!message.isEmpty()) {
            g.drawString(font, message, barLeft(), barY() - 10,
                    messageOk ? TEXT_DIM : ERROR, false);
        }
        super.render(g, mouseX, mouseY, partialTick);
    }

    private void drawTopBar(GuiGraphics g, int mouseX, int mouseY) {
        g.fill(0, 0, width, TOP_BAR, BAR_BG);
        g.fill(0, TOP_BAR - 2, width, TOP_BAR, BRASS_DARK);
        g.fill(0, 0, width, 2, BRASS);
        String brand = Component.translatable("block.cbtc.computer").getString();
        g.drawString(font, brand, 8, 8, TEXT, false);
        g.drawString(font, tr("cbtc.paint.title"), 8 + font.width(brand) + 12, 8, BRASS_LIGHT, false);
        drawButton(g, width - 142, 3, 34, 18, tr("cbtc.paint.undo"), mouseX, mouseY,
                !undoStack.isEmpty());
        drawButton(g, width - 104, 3, 34, 18, tr("cbtc.paint.redo"), mouseX, mouseY,
                !redoStack.isEmpty());
        drawButton(g, width - 60, 3, 52, 18, tr("cbtc.video.back"), mouseX, mouseY, true);
    }

    private void drawTools(GuiGraphics g, int mouseX, int mouseY, int left, int top) {
        toolHits.clear();
        presetHits.clear();
        historyHits.clear();
        int x = left + 8;
        int y = top + 8;
        Tool[] tools = {Tool.BRUSH, Tool.EYEDROPPER, Tool.BUCKET, Tool.ERASER};
        for (Tool value : tools) {
            boolean selected = tool == value;
            drawOption(g, x, y, TOOL_W - 16, 17, tr("cbtc.paint.tool." + value.name().toLowerCase(Locale.ROOT)),
                    selected, mouseX, mouseY, true);
            toolHits.add(new int[]{x, y, TOOL_W - 16, 17, value.ordinal()});
            y += 19;
        }
        y += 2;
        g.drawString(font, tr("cbtc.paint.colors"), x, y, TEXT_DIM, false);
        y += 11;
        for (int i = 0; i < PRESET_COLORS.length; i++) {
            int sx = x + (i % 6) * (PRESET_SIZE + PRESET_GAP);
            int sy = y + (i / 6) * (PRESET_SIZE + PRESET_GAP);
            g.fill(sx - 1, sy - 1, sx + PRESET_SIZE + 1, sy + PRESET_SIZE + 1, BRASS_DARK);
            g.fill(sx, sy, sx + PRESET_SIZE, sy + PRESET_SIZE, PRESET_COLORS[i]);
            if (PRESET_COLORS[i] == currentColor) {
                g.renderOutline(sx - 2, sy - 2, PRESET_SIZE + 4, PRESET_SIZE + 4, BRASS_LIGHT);
            }
            presetHits.add(new int[]{sx, sy, PRESET_SIZE, PRESET_SIZE, PRESET_COLORS[i]});
        }
        y += 2 * (PRESET_SIZE + PRESET_GAP) + 4;
        g.drawString(font, tr("cbtc.paint.history"), x, y, TEXT_DIM, false);
        y += 11;
        int[] history = {currentColor, previousColor, olderColor};
        for (int i = 0; i < history.length; i++) {
            int sx = x + i * (HISTORY_SIZE + 4);
            g.fill(sx - 1, y - 1, sx + HISTORY_SIZE + 1, y + HISTORY_SIZE + 1, BRASS_DARK);
            g.fill(sx, y, sx + HISTORY_SIZE, y + HISTORY_SIZE, 0xFF000000 | (history[i] & 0xFFFFFF));
            if (i == 0) {
                g.renderOutline(sx - 2, y - 2, HISTORY_SIZE + 4, HISTORY_SIZE + 4, BRASS_LIGHT);
            }
            historyHits.add(new int[]{sx, y, HISTORY_SIZE, HISTORY_SIZE, history[i]});
        }
        g.drawString(font, String.format(Locale.ROOT, "#%06X", currentColor & 0xFFFFFF),
                x + 3 * (HISTORY_SIZE + 4) + 2, y + 4, TEXT, false);
        y += HISTORY_SIZE + 4;
        wheelHit = new int[]{x, y, WHEEL_SIZE, WHEEL_SIZE};
        if (wheelId != null) {
            g.blit(wheelId, x, y, 0, 0, WHEEL_SIZE, WHEEL_SIZE, WHEEL_SIZE, WHEEL_SIZE);
            g.renderOutline(x - 1, y - 1, WHEEL_SIZE + 2, WHEEL_SIZE + 2, BRASS_DARK);
        }
    }

    private void drawCanvas(GuiGraphics g) {
        int areaLeft = areaLeft();
        int areaTop = areaTop();
        int areaRight = areaRight();
        int areaBottom = areaBottom();
        int areaW = Math.max(1, areaRight - areaLeft);
        int areaH = Math.max(1, areaBottom - areaTop);
        baseCell = Math.min(areaW / (double) canvasWidth, areaH / (double) canvasHeight);
        cellSize = Math.max(1, (int) Math.round(baseCell * zoom));
        int drawW = cellSize * canvasWidth;
        int drawH = cellSize * canvasHeight;
        canvasLeft = areaLeft + (areaW - drawW) / 2 + (int) Math.round(panX);
        canvasTop = areaTop + (areaH - drawH) / 2 + (int) Math.round(panY);

        for (int y = 0; y < canvasHeight; y++) {
            for (int x = 0; x < canvasWidth; x++) {
                int px = canvasLeft + x * cellSize;
                int py = canvasTop + y * cellSize;
                int checker = ((x + y) & 1) == 0 ? 0xFF262320 : 0xFF332F2A;
                g.fill(px, py, px + cellSize, py + cellSize, checker);
                int ghost = ghostColorAt(x, y);
                if ((ghost >>> 24) != 0) {
                    g.fill(px, py, px + cellSize, py + cellSize,
                            (ghost & 0xFFFFFF) | 0x66000000);
                }
                int color = pixels[y * canvasWidth + x];
                if ((color >>> 24) != 0) {
                    g.fill(px, py, px + cellSize, py + cellSize, color);
                }
            }
        }
        if (cellSize >= 5) {
            for (int x = 0; x <= canvasWidth; x++) {
                int px = canvasLeft + x * cellSize;
                g.fill(px, canvasTop, px + 1, canvasTop + drawH, 0x30FFFFFF);
            }
            for (int y = 0; y <= canvasHeight; y++) {
                int py = canvasTop + y * cellSize;
                g.fill(canvasLeft, py, canvasLeft + drawW, py + 1, 0x30FFFFFF);
            }
        }
        g.renderOutline(canvasLeft - 1, canvasTop - 1, drawW + 2, drawH + 2, BRASS);
    }

    private void drawBottomBar(GuiGraphics g, int mouseX, int mouseY) {
        int y = barY();
        boolean hasGhost = ghostPixels != null;
        drawButton(g, barLeft(), y, 76, 18, hasGhost ? tr("cbtc.paint.reference_clear")
                : tr("cbtc.paint.reference"), mouseX, mouseY, true);
        drawButton(g, applyX(), y, 40, 18, tr("cbtc.paint.apply"), mouseX, mouseY, true);
        drawButton(g, clearX(), y, 40, 18, tr("cbtc.paint.clear"), mouseX, mouseY, true);
        drawButton(g, saveX(), y, 84, 18, tr("cbtc.paint.save"), mouseX, mouseY, true);
        if (hasGhost) {
            g.drawString(font, fit(tr("cbtc.paint.reference_current", ghostName),
                            saveX() - wBoxX() - 8), wBoxX(), y - 10, TEXT_DIM, false);
        }
    }

    private void drawReferenceList(GuiGraphics g, int mouseX, int mouseY,
                                   int left, int top, int right, int bottom) {
        int x = left + 10;
        int listTop = top + 30;
        int listBottom = bottom - 30;
        g.drawString(font, tr("cbtc.paint.reference_title"), x, top + 8, BRASS_LIGHT, false);
        if (referenceEntries.isEmpty()) {
            g.drawString(font, tr("cbtc.paint.reference_empty"), x, listTop + 2, TEXT_DIM, false);
        } else {
            int contentH = referenceEntries.size() * 20;
            referenceScroll = Math.max(0, Math.min(referenceScroll,
                    Math.max(0, contentH - (listBottom - listTop))));
            g.enableScissor(left + 1, listTop, right - 1, listBottom);
            for (int i = 0; i < referenceEntries.size(); i++) {
                int rowY = listTop - referenceScroll + i * 20;
                if (rowY + 20 < listTop || rowY > listBottom) {
                    continue;
                }
                ScreenVideoEntry entry = referenceEntries.get(i);
                boolean hover = mouseX >= left + 6 && mouseX < right - 6
                        && mouseY >= rowY && mouseY < rowY + 18;
                if (hover) {
                    g.fill(left + 6, rowY, right - 6, rowY + 18, 0x20F0C86A);
                }
                String label = tr("cbtc.video.entry", entry.name(), entry.width(), entry.height(),
                        String.format(Locale.ROOT, "%.1f", entry.seconds()), size(entry.bytes()));
                g.drawString(font, fit(label, right - left - 30), x, rowY + 5, TEXT, false);
            }
            g.disableScissor();
        }
        drawButton(g, left + 10, bottom - 24, 64, 18, tr("cbtc.video.cancel"), mouseX, mouseY, true);
    }

    // ---------------------------------------------------------------- 布局

    private int barY() {
        return height - PANEL - 22;
    }

    private int barLeft() {
        return PANEL + TOOL_W + 8;
    }

    private int wBoxX() {
        return barLeft() + 82;
    }

    private int hBoxX() {
        return barLeft() + 114;
    }

    private int applyX() {
        return barLeft() + 148;
    }

    private int clearX() {
        return barLeft() + 192;
    }

    private int saveX() {
        return width - PANEL - 84;
    }

    private int areaLeft() {
        return barLeft();
    }

    private int areaTop() {
        return TOP_BAR + PANEL;
    }

    private int areaRight() {
        return width - PANEL;
    }

    private int areaBottom() {
        return barY() - 6;
    }

    // ---------------------------------------------------------------- 交互

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) {
            return true;
        }
        if (button != 0) {
            return false;
        }
        if (inside(mx, my, width - 60, 3, 52, 18)) {
            onClose();
            return true;
        }
        if (inside(mx, my, width - 142, 3, 34, 18)) {
            undo();
            return true;
        }
        if (inside(mx, my, width - 104, 3, 34, 18)) {
            redo();
            return true;
        }
        if (stage == Stage.REFERENCE) {
            if (inside(mx, my, areaLeft() + 10, areaBottom() - 24, 64, 18)) {
                stage = Stage.PAINT;
                return true;
            }
            int listTop = areaTop() + 30;
            int listBottom = areaBottom() - 30;
            for (int i = 0; i < referenceEntries.size(); i++) {
                int rowY = listTop - referenceScroll + i * 20;
                if (rowY + 20 < listTop || rowY > listBottom) {
                    continue;
                }
                if (mx >= areaLeft() + 6 && mx < areaRight() - 6
                        && my >= rowY && my < rowY + 18) {
                    selectReference(referenceEntries.get(i));
                    return true;
                }
            }
            return true;
        }
        for (int[] hit : toolHits) {
            if (inside(mx, my, hit[0], hit[1], hit[2], hit[3])) {
                tool = Tool.values()[hit[4]];
                return true;
            }
        }
        for (int[] hit : presetHits) {
            if (inside(mx, my, hit[0], hit[1], hit[2], hit[3])) {
                setColor(hit[4]);
                return true;
            }
        }
        for (int[] hit : historyHits) {
            if (inside(mx, my, hit[0], hit[1], hit[2], hit[3])) {
                setColor(hit[4]);
                return true;
            }
        }
        if (wheelHit != null && inside(mx, my, wheelHit[0], wheelHit[1], wheelHit[2], wheelHit[3])) {
            pickWheel(mx, my);
            return true;
        }
        int y = barY();
        if (inside(mx, my, barLeft(), y, 76, 18)) {
            if (ghostPixels != null) {
                ghostPixels = null;
                ghostName = "";
            } else {
                openReferenceList();
            }
            return true;
        }
        if (inside(mx, my, applyX(), y, 40, 18)) {
            applySize();
            return true;
        }
        if (inside(mx, my, clearX(), y, 40, 18)) {
            pushUndo();
            java.util.Arrays.fill(pixels, 0);
            return true;
        }
        if (inside(mx, my, saveX(), y, 84, 18)) {
            finishAndSave();
            return true;
        }
        if (inside(mx, my, areaLeft(), areaTop(), areaRight() - areaLeft(), areaBottom() - areaTop())) {
            if (hasControlDown()) {
                panning = true;
                return true;
            }
            if (tool == Tool.BUCKET) {
                pushUndo();
                paintAt(mx, my, true);
                return true;
            }
            if (tool == Tool.EYEDROPPER) {
                paintAt(mx, my, true);
                return true;
            }
            // 画笔 / 橡皮擦：一次按下到松开算一步撤回
            pushUndo();
            painting = true;
            paintAt(mx, my, true);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dragX, double dragY) {
        if (panning) {
            panX += dragX;
            panY += dragY;
            return true;
        }
        if (painting && (tool == Tool.BRUSH || tool == Tool.ERASER)) {
            paintAt(mx, my, false);
            return true;
        }
        return super.mouseDragged(mx, my, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (painting || panning) {
            painting = false;
            panning = false;
            lastCellX = -1;
            lastCellY = -1;
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        if (stage == Stage.REFERENCE) {
            referenceScroll = Math.max(0, referenceScroll - (int) (scrollY * 18));
            return true;
        }
        if (hasControlDown()) {
            zoomCanvas(mx, my, scrollY);
            return true;
        }
        return super.mouseScrolled(mx, my, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        boolean editing = (widthBox != null && widthBox.isFocused())
                || (heightBox != null && heightBox.isFocused());
        if (editing && (keyCode == 257 || keyCode == 335)) {
            applySize();
            return true;
        }
        // Tab 切换工具（输入框聚焦时保留原生的焦点切换）
        if (keyCode == 258 && !editing) {
            tool = Tool.values()[(tool.ordinal() + 1) % Tool.values().length];
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }

    @Override
    public void removed() {
        super.removed();
        if (wheelId != null) {
            minecraft.getTextureManager().release(wheelId);
            wheelId = null;
        }
        wheelTexture = null;
    }

    /** Ctrl + 滚轮：以鼠标位置为中心缩放画布。 */
    private void zoomCanvas(double mx, double my, double scrollY) {
        if (baseCell <= 0.0D) {
            return;
        }
        double oldCell = Math.max(1, cellSize);
        zoom = Math.max(0.25D, Math.min(8.0D, zoom * Math.pow(1.15D, scrollY)));
        int newCell = Math.max(1, (int) Math.round(baseCell * zoom));
        double cellX = (mx - canvasLeft) / oldCell;
        double cellY = (my - canvasTop) / oldCell;
        int areaW = Math.max(1, areaRight() - areaLeft());
        int areaH = Math.max(1, areaBottom() - areaTop());
        double centerX = areaLeft() + (areaW - newCell * canvasWidth) / 2.0D;
        double centerY = areaTop() + (areaH - newCell * canvasHeight) / 2.0D;
        panX = mx - cellX * newCell - centerX;
        panY = my - cellY * newCell - centerY;
    }

    // ---------------------------------------------------------------- 绘制逻辑

    private void paintAt(double mx, double my, boolean first) {
        if (cellSize <= 0) {
            return;
        }
        int cellX = (int) ((mx - canvasLeft) / cellSize);
        int cellY = (int) ((my - canvasTop) / cellSize);
        if (cellX < 0 || cellY < 0 || cellX >= canvasWidth || cellY >= canvasHeight) {
            return;
        }
        if (!first && tool == Tool.BRUSH && lastCellX >= 0 && lastCellY >= 0
                && (Math.abs(cellX - lastCellX) > 1 || Math.abs(cellY - lastCellY) > 1)) {
            // 快速拖动时把中间格子补上，避免断线
            int steps = Math.max(Math.abs(cellX - lastCellX), Math.abs(cellY - lastCellY));
            for (int i = 1; i <= steps; i++) {
                int x = lastCellX + Math.round((cellX - lastCellX) * i / (float) steps);
                int y = lastCellY + Math.round((cellY - lastCellY) * i / (float) steps);
                applyTool(x, y);
            }
        } else {
            applyTool(cellX, cellY);
        }
        lastCellX = cellX;
        lastCellY = cellY;
    }

    private void applyTool(int x, int y) {
        switch (tool) {
            case BRUSH -> pixels[y * canvasWidth + x] = 0xFF000000 | (currentColor & 0xFFFFFF);
            case ERASER -> pixels[y * canvasWidth + x] = 0;
            case BUCKET -> floodFill(x, y);
            case EYEDROPPER -> pickColor(x, y);
        }
    }

    private void floodFill(int x, int y) {
        int target = pixels[y * canvasWidth + x];
        int replacement = 0xFF000000 | (currentColor & 0xFFFFFF);
        if (target == replacement) {
            return;
        }
        ArrayDeque<int[]> stack = new ArrayDeque<>();
        stack.push(new int[]{x, y});
        while (!stack.isEmpty()) {
            int[] point = stack.pop();
            int px = point[0];
            int py = point[1];
            if (px < 0 || py < 0 || px >= canvasWidth || py >= canvasHeight) {
                continue;
            }
            if (pixels[py * canvasWidth + px] != target) {
                continue;
            }
            pixels[py * canvasWidth + px] = replacement;
            stack.push(new int[]{px + 1, py});
            stack.push(new int[]{px - 1, py});
            stack.push(new int[]{px, py + 1});
            stack.push(new int[]{px, py - 1});
        }
    }

    private void pickColor(int x, int y) {
        int color = pixels[y * canvasWidth + x];
        if ((color >>> 24) == 0) {
            color = ghostColorAt(x, y);
        }
        if ((color >>> 24) == 0) {
            return;
        }
        setColor(color);
        tool = Tool.BRUSH;
    }

    /** 虚影在某个画布格子上的颜色（最近邻采样）。 */
    private int ghostColorAt(int x, int y) {
        if (ghostPixels == null || ghostWidth <= 0 || ghostHeight <= 0) {
            return 0;
        }
        int gx = Math.min(ghostWidth - 1, Math.max(0, x * ghostWidth / canvasWidth));
        int gy = Math.min(ghostHeight - 1, Math.max(0, y * ghostHeight / canvasHeight));
        return ghostPixels[gy * ghostWidth + gx];
    }

    /** 记录颜色历史：当前 → 上一个 → 前一个。 */
    private void setColor(int color) {
        int value = 0xFF000000 | (color & 0xFFFFFF);
        if (value == currentColor) {
            return;
        }
        olderColor = previousColor;
        previousColor = currentColor;
        currentColor = value;
    }

    private void pickWheel(double mx, double my) {
        double radius = WHEEL_SIZE / 2.0D;
        double dx = mx - wheelHit[0] - radius;
        double dy = my - wheelHit[1] - radius;
        double distance = Math.sqrt(dx * dx + dy * dy);
        if (distance > radius) {
            return;
        }
        float hue = (float) ((Math.toDegrees(Math.atan2(dy, dx)) + 360.0D) % 360.0D / 360.0D);
        float saturation = (float) Math.min(1.0D, distance / radius);
        setColor(0xFF000000 | hsvToRgb(hue, saturation, 1.0F));
    }

    private void applySize() {
        int w = clamp(parseSize(widthBox == null ? "16" : widthBox.getValue()), 1, MAX_CANVAS);
        int h = clamp(parseSize(heightBox == null ? "16" : heightBox.getValue()), 1, MAX_CANVAS);
        if (w == canvasWidth && h == canvasHeight) {
            return;
        }
        pushUndo();
        int[] next = new int[w * h];
        int copyW = Math.min(w, canvasWidth);
        int copyH = Math.min(h, canvasHeight);
        for (int y = 0; y < copyH; y++) {
            System.arraycopy(pixels, y * canvasWidth, next, y * w, copyW);
        }
        canvasWidth = w;
        canvasHeight = h;
        pixels = next;
        if (widthBox != null) {
            widthBox.setValue(Integer.toString(w));
        }
        if (heightBox != null) {
            heightBox.setValue(Integer.toString(h));
        }
        panX = 0;
        panY = 0;
        zoom = 1.0D;
    }

    /** 记录一步撤回快照；新的操作会清空恢复栈。 */
    private void pushUndo() {
        undoStack.addLast(new Snapshot(pixels.clone(), canvasWidth, canvasHeight));
        while (undoStack.size() > MAX_HISTORY) {
            undoStack.removeFirst();
        }
        redoStack.clear();
    }

    private void undo() {
        if (undoStack.isEmpty()) {
            return;
        }
        redoStack.addLast(new Snapshot(pixels.clone(), canvasWidth, canvasHeight));
        restore(undoStack.removeLast());
    }

    private void redo() {
        if (redoStack.isEmpty()) {
            return;
        }
        undoStack.addLast(new Snapshot(pixels.clone(), canvasWidth, canvasHeight));
        restore(redoStack.removeLast());
    }

    private void restore(Snapshot snapshot) {
        canvasWidth = snapshot.width();
        canvasHeight = snapshot.height();
        pixels = snapshot.pixels().clone();
        if (widthBox != null) {
            widthBox.setValue(Integer.toString(canvasWidth));
        }
        if (heightBox != null) {
            heightBox.setValue(Integer.toString(canvasHeight));
        }
    }

    private static int parseSize(String raw) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException exception) {
            return 16;
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    // ---------------------------------------------------------------- 对比素材

    private void openReferenceList() {
        referenceEntries.clear();
        var library = ScreenVideoLibrary.get(pos);
        if (library != null) {
            for (ScreenVideoEntry entry : library.entries()) {
                String format = entry.normalizedFormat();
                boolean image = format.equals("png") || format.equals("jpg")
                        || format.equals("jpeg") || format.equals("gif");
                if (image && entry.width() > 0 && entry.height() > 0
                        && entry.width() <= 256 && entry.height() <= 256) {
                    referenceEntries.add(entry);
                }
            }
        }
        referenceScroll = 0;
        stage = Stage.REFERENCE;
    }

    private void selectReference(ScreenVideoEntry entry) {
        var library = ScreenVideoLibrary.get(pos);
        String diskId = library == null ? "" : library.diskId();
        Path file = RemoteVideoCache.file(entry.sha1(), entry.id(), entry.normalizedFormat());
        if (file == null) {
            RemoteVideoCache.ensure(pos, diskId, entry.id(), entry.normalizedFormat(),
                    entry.sha1(), entry.name());
            message = tr("cbtc.paint.reference_downloading");
            messageOk = false;
            return;
        }
        try {
            BufferedImage image = ImageIO.read(file.toFile());
            if (image == null) {
                message = tr("cbtc.paint.reference_error");
                messageOk = false;
                return;
            }
            ghostWidth = image.getWidth();
            ghostHeight = image.getHeight();
            ghostPixels = image.getRGB(0, 0, ghostWidth, ghostHeight, null, 0, ghostWidth);
            ghostName = entry.name();
            stage = Stage.PAINT;
            message = "";
        } catch (IOException exception) {
            message = tr("cbtc.paint.reference_error");
            messageOk = false;
        }
    }

    // ---------------------------------------------------------------- 保存

    private void finishAndSave() {
        boolean empty = true;
        for (int color : pixels) {
            if ((color >>> 24) != 0) {
                empty = false;
                break;
            }
        }
        if (empty) {
            message = tr("cbtc.paint.empty");
            messageOk = false;
            return;
        }
        try {
            BufferedImage image = new BufferedImage(canvasWidth, canvasHeight, BufferedImage.TYPE_INT_ARGB);
            image.setRGB(0, 0, canvasWidth, canvasHeight, pixels, 0, canvasWidth);
            Path directory = minecraft.gameDirectory.toPath().resolve("cbtc_paint_cache");
            Files.createDirectories(directory);
            String name = "paint_" + new SimpleDateFormat("yyyyMMdd_HHmmss").format(new Date()) + ".png";
            Path file = directory.resolve(name);
            ImageIO.write(image, "png", file.toFile());
            minecraft.setScreen(parent);
            parent.openGeneratedImage(file);
        } catch (IOException exception) {
            message = tr("cbtc.paint.save_error");
            messageOk = false;
        }
    }

    // ---------------------------------------------------------------- 小工具

    private String tr(String key, Object... args) {
        return Component.translatable(key, args).getString();
    }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private void drawButton(GuiGraphics g, int x, int y, int w, int h, String label,
                            int mouseX, int mouseY, boolean enabled) {
        boolean hover = enabled && inside(mouseX, mouseY, x, y, w, h);
        int border = !enabled ? 0xFF4A3A1E : hover ? BRASS_LIGHT : BRASS;
        BlockShapes.roundedRect(g, x, y, w, h, 4, border);
        BlockShapes.roundedRect(g, x + 1, y + 1, w - 2, h - 2, 3,
                enabled ? BRASS_DARK : 0xFF2A241C);
        g.drawString(font, label, x + (w - font.width(label)) / 2, y + (h - 8) / 2,
                enabled ? TEXT : TEXT_DIM, false);
    }

    private void drawOption(GuiGraphics g, int x, int y, int w, int h, String label,
                            boolean selected, int mouseX, int mouseY, boolean enabled) {
        boolean hover = enabled && inside(mouseX, mouseY, x, y, w, h);
        int border = !enabled ? 0xFF4A3A1E : selected ? BRASS_LIGHT : hover ? BRASS : BRASS_DARK;
        BlockShapes.roundedRect(g, x, y, w, h, 4, border);
        BlockShapes.roundedRect(g, x + 1, y + 1, w - 2, h - 2, 3,
                selected ? 0xFF4A3A1E : 0xFF2A241C);
        g.drawString(font, label, x + (w - font.width(label)) / 2, y + (h - 8) / 2,
                enabled ? TEXT : TEXT_DIM, false);
    }

    private String fit(String text, int maxWidth) {
        if (font.width(text) <= maxWidth) {
            return text;
        }
        StringBuilder builder = new StringBuilder();
        for (char c : text.toCharArray()) {
            if (font.width(builder.toString() + c + "…") > maxWidth) {
                break;
            }
            builder.append(c);
        }
        return builder.append("…").toString();
    }

    private static String size(long bytes) {
        if (bytes >= 1024L * 1024L) {
            return String.format(Locale.ROOT, "%.1f MB", bytes / 1024.0D / 1024.0D);
        }
        if (bytes >= 1024L) {
            return String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0D);
        }
        return bytes + " B";
    }
}
