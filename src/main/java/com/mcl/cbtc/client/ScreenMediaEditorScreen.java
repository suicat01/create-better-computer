package com.mcl.cbtc.client;

import com.mcl.cbtc.client.media.ScreenVideoPlayer;
import com.mcl.cbtc.core.Node;
import com.mcl.cbtc.core.Program;
import com.mcl.cbtc.media.ScreenMedia;
import com.mcl.cbtc.media.ScreenText;
import com.mcl.cbtc.media.ScreenVideoEntry;
import com.mojang.math.Axis;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

/**
 * 视频位置可视化编辑器。
 * <p>
 * 画布相当于整块 CB 大屏：拖动视频移动，拖顶部圆点旋转，拖右下角圆点等比缩放，
 * 十字线是视频的坐标系原点（中心点）。保存时写回积木的位置参数。
 */
public class ScreenMediaEditorScreen extends Screen {
    // 和电脑编程界面一致的黄铜 / 黑屏配色
    private static final int BRASS_LIGHT = 0xFFF0C86A;
    private static final int BRASS = 0xFFB08D3C;
    private static final int BRASS_DARK = 0xFF6B4E1E;
    private static final int PANEL_BG = 0xFF15120F;
    private static final int SCREEN_BG = 0xFF0B0907;
    private static final int GRID = 0xFF1B1712;
    private static final int TEXT = 0xFFE8DCC0;
    private static final int TEXT_DIM = 0xFF9A9285;
    private static final int INPUT_FILL = 0xFFF3EAD6;
    private static final int INPUT_TEXT = 0xFF241F16;

    private static final int BUTTON_WIDTH = 80;
    private static final int BUTTON_HEIGHT = 22;
    private static final int BUTTON_GAP = 12;
    private static final Component[] BUTTON_LABELS = {
            Component.translatable("cbtc.gui.screen_editor_reset"),
            Component.translatable("cbtc.gui.screen_editor_cancel"),
            Component.translatable("cbtc.gui.screen_editor_confirm")
    };

    private final ComputerScreen parent;
    private final Node node;
    private final int paramIndex;
    private final BlockPos anchor;
    private final String diskId;
    @Nullable
    private final ScreenVideoEntry entry;
    private final int screenWidth;
    private final int screenHeight;

    private double centerX = 0.5D;
    private double centerY = 0.5D;
    private double rotation;
    private double scale = 1.0D;
    private int layer;
    /** 媒体内部的金色锚点，归一化坐标；拖动它不会移动媒体本身。 */
    private double pivotX = 0.5D;
    private double pivotY = 0.5D;
    private boolean forceFill;

    private int canvasX;
    private int canvasY;
    private int canvasWidth;
    private int canvasHeight;
    private int buttonX;
    private int buttonY;

    private int dragMode;
    private double dragStartScale = 1.0D;
    private double dragStartDistance = 1.0D;

    private ScreenVideoPlayer previewPlayer;
    private EditBox layerBox;
    /** 位置输入：以屏幕中心为 0,0 的屏幕像素坐标。 */
    private EditBox posXBox;
    private EditBox posYBox;
    /** 上一次已经应用的输入框文本，避免每帧重复把锚点挪回去。 */
    private String appliedPosX = "";
    private String appliedPosY = "";
    private static final int POS_LABEL_X = 150;
    private static final int POS_X_BOX = 160;
    private static final int POS_Y_LABEL_X = 212;
    private static final int POS_Y_BOX = 222;
    private static final int FILL_CHECK_X = 290;

    /** 是否是「CB屏幕显示文本」：需要额外的颜色 / 描边 / 字号控件。 */
    private final boolean textMode;
    private int textColor = 0xFFFFFFFF;
    private int outlineColor = 0xFF000000;
    private boolean outline;
    private int fontSize = 16;
    /** 文本预览：参数为空时从嵌入的常量 / 拼接积木里解析出来。 */
    private String previewText = "";
    private EditBox colorBox;
    private EditBox outlineColorBox;
    private EditBox sizeBox;
    private int optionRowY1;
    private int optionRowY2;

    /** 与电脑界面里的颜色候选保持一致。 */
    private static final int[] PRESET_COLORS = {
            0xFFFFFFFF, 0xFF000000, 0xFFFF5555, 0xFFFFAA00, 0xFFFFFF55,
            0xFF55FF55, 0xFF55FFFF, 0xFF5555FF, 0xFFFF55FF, 0xFFAAAAAA};
    private static final int SWATCH_SIZE = 11;
    private static final int SWATCH_GAP = 3;
    private static final int COLOR_SWATCH_X = 66;
    private static final int OUTLINE_SWATCH_X = 96;
    private static final int COLOR_INPUT_X = 212;
    private static final int OUTLINE_INPUT_X = 242;
    private static final int OUTLINE_CHECK_X = 362;
    private static final int SIZE_INPUT_X = 424;

    public ScreenMediaEditorScreen(ComputerScreen parent, Node node, int paramIndex, BlockPos anchor,
                                   String diskId, @Nullable ScreenVideoEntry entry,
                                   int screenWidth, int screenHeight) {
        super(Component.translatable("screen_text".equals(node.typeId())
                ? "cbtc.gui.screen_text_editor_title" : "cbtc.gui.screen_editor_title"));
        this.parent = parent;
        this.node = node;
        this.paramIndex = paramIndex;
        this.anchor = anchor;
        this.diskId = diskId == null ? "" : diskId;
        this.entry = entry;
        this.screenWidth = screenWidth;
        this.screenHeight = screenHeight;
        this.textMode = "screen_text".equals(node.typeId());
        double[] values = ScreenMedia.parseTransform(node.param(paramIndex));
        centerX = values[0];
        centerY = values[1];
        rotation = values[2];
        scale = values[3];
        layer = (int) values[4];
        String[] parts = node.param(paramIndex) == null ? new String[0]
                : node.param(paramIndex).split(",");
        pivotX = parsePart(parts, 5, 0.5D);
        pivotY = parsePart(parts, 6, 0.5D);
        forceFill = parts.length > 7 && parsePart(parts, 7, 0.0D) >= 0.5D;
        if (textMode) {
            textColor = ScreenText.parseColor(node.param("color"), 0xFFFFFFFF);
            outlineColor = ScreenText.parseColor(node.param("outlineColor"), 0xFF000000);
            outline = "是".equals(node.param("outline").trim());
            try {
                fontSize = (int) Math.round(Double.parseDouble(node.param("size").trim()));
            } catch (NumberFormatException ignored) {
                fontSize = 16;
            }
            fontSize = Mth.clamp(fontSize, 1, 256);
            previewText = resolvePreviewText(node);
        }
    }

    /** 文本积木的 text 槽可能接着拼接 / 常量积木：预览时尽量解析出可读文本。 */
    private String resolvePreviewText(Node target) {
        String direct = target.param("text");
        if (direct != null && !direct.isBlank()) {
            return direct;
        }
        Program program = parent.programView();
        if (program == null) {
            return "";
        }
        var wires = program.wiresTo(target.id(), "text");
        if (wires.isEmpty()) {
            return "";
        }
        return resolveTextNode(program, program.node(wires.get(0).fromNode()).orElse(null), 0);
    }

    private String resolveTextNode(Program program, Node source, int depth) {
        if (source == null || source.type() == null || depth > 6) {
            return "";
        }
        return switch (source.typeId()) {
            case "const_text" -> source.param("value");
            case "text_join" -> {
                StringBuilder builder = new StringBuilder();
                builder.append(resolveSlotText(program, source, "a", depth));
                builder.append(resolveSlotText(program, source, "b", depth));
                int extra = parseExtraSlots(source);
                for (int i = 1; i <= extra; i++) {
                    builder.append(resolveSlotText(program, source, "t" + i, depth));
                }
                yield builder.toString();
            }
            // 变量、数字等客户端拿不到运行值，用占位符让预览框有大小
            default -> "…";
        };
    }

    private String resolveSlotText(Program program, Node owner, String port, int depth) {
        var wires = program.wiresTo(owner.id(), port);
        if (!wires.isEmpty()) {
            return resolveTextNode(program, program.node(wires.get(0).fromNode()).orElse(null), depth + 1);
        }
        return owner.param(port);
    }

    private static int parseExtraSlots(Node node) {
        try {
            return Math.max(0, Integer.parseInt(node.param("extra").trim()));
        } catch (NumberFormatException exception) {
            return 0;
        }
    }

    private static double parsePart(String[] parts, int index, double fallback) {
        if (index >= parts.length) {
            return fallback;
        }
        try {
            return Mth.clamp(Double.parseDouble(parts[index].trim()), 0.0D, 1.0D);
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    @Override
    protected void init() {
        int maxWidth = Math.max(80, width - 80);
        // 文本编辑器要多留两行颜色/字号控件的位置
        int maxHeight = Math.max(60, height - (textMode ? 300 : 210));
        double aspect = screenWidth > 0 && screenHeight > 0
                ? screenWidth / (double) screenHeight : 16.0D / 9.0D;
        canvasWidth = Math.min(maxWidth, (int) Math.round(maxHeight * aspect));
        canvasHeight = (int) Math.round(canvasWidth / aspect);
        if (canvasHeight > maxHeight) {
            canvasHeight = maxHeight;
            canvasWidth = (int) Math.round(canvasHeight * aspect);
        }
        canvasX = (width - canvasWidth) / 2;
        canvasY = 86;
        buttonY = canvasY + canvasHeight + (textMode ? 96 : 30);
        buttonX = (width - (BUTTON_WIDTH * 3 + BUTTON_GAP * 2)) / 2;
        layerBox = new EditBox(font, width - 64, 56, 48, 16,
                Component.translatable("cbtc.gui.screen_editor_layer"));
        layerBox.setBordered(false);
        layerBox.setTextColor(INPUT_TEXT);
        layerBox.setValue(Integer.toString(layer));
        layerBox.setFilter(value -> value.matches("-?\\d{0,3}"));
        addRenderableWidget(layerBox);
        // 位置输入：屏幕中心为 0,0，单位是屏幕像素
        posXBox = textOptionBox(POS_X_BOX, 56, 46, Integer.toString(screenOffsetX()),
                value -> value.matches("-?\\d{0,4}"));
        posYBox = textOptionBox(POS_Y_BOX, 56, 46, Integer.toString(screenOffsetY()),
                value -> value.matches("-?\\d{0,4}"));
        appliedPosX = posXBox.getValue();
        appliedPosY = posYBox.getValue();
        if (textMode) {
            optionRowY1 = canvasY + canvasHeight + 22;
            optionRowY2 = optionRowY1 + 22;
            colorBox = textOptionBox(COLOR_INPUT_X, optionRowY1, 76, hex(textColor),
                    value -> value.matches("#?[0-9a-fA-F]{0,8}"));
            outlineColorBox = textOptionBox(OUTLINE_INPUT_X, optionRowY2, 76, hex(outlineColor),
                    value -> value.matches("#?[0-9a-fA-F]{0,8}"));
            sizeBox = textOptionBox(SIZE_INPUT_X, optionRowY2, 40, Integer.toString(fontSize),
                    value -> value.matches("\\d{0,3}"));
        }
    }

    private EditBox textOptionBox(int x, int y, int boxWidth, String value,
                                  java.util.function.Predicate<String> filter) {
        EditBox box = new EditBox(font, x, y, boxWidth, 14,
                Component.translatable("cbtc.gui.screen_text_color"));
        box.setBordered(false);
        box.setTextColor(INPUT_TEXT);
        box.setValue(value);
        box.setFilter(filter);
        addRenderableWidget(box);
        return box;
    }

    private static String hex(int color) {
        return String.format(java.util.Locale.ROOT, "#%06X", color & 0xFFFFFF);
    }

    /** 屏幕宽度（像素）：screenWidth 是格数。 */
    private int screenPixelWidth() {
        return Math.max(16, screenWidth > 0 ? screenWidth * 16 : 256);
    }

    private int screenPixelHeight() {
        return Math.max(16, screenHeight > 0 ? screenHeight * 16 : 256);
    }

    /** 金色锚点在画布上的位置。坐标框显示的就是这个点。 */
    private double[] goldCanvasPoint() {
        double centerCanvasX = canvasX + centerX * canvasWidth;
        double centerCanvasY = canvasY + centerY * canvasHeight;
        return pivotScreen(Math.max(1.0D, mediaWidth()), Math.max(1.0D, mediaHeight()),
                centerCanvasX, centerCanvasY);
    }

    /** 金色锚点相对屏幕中心的像素坐标。 */
    private int screenOffsetX() {
        double[] point = goldCanvasPoint();
        return (int) Math.round((point[0] - canvasX) / Math.max(1, canvasWidth) * screenPixelWidth()
                - screenPixelWidth() / 2.0D);
    }

    private int screenOffsetY() {
        double[] point = goldCanvasPoint();
        return (int) Math.round((point[1] - canvasY) / Math.max(1, canvasHeight) * screenPixelHeight()
                - screenPixelHeight() / 2.0D);
    }

    /** 把金色锚点移到指定的屏幕坐标（不移动媒体本身）。 */
    private void applyGoldOffset(int offsetX, int offsetY) {
        if (canvasWidth <= 0 || canvasHeight <= 0) {
            return;
        }
        double targetCanvasX = canvasX + (offsetX + screenPixelWidth() / 2.0D)
                / screenPixelWidth() * canvasWidth;
        double targetCanvasY = canvasY + (offsetY + screenPixelHeight() / 2.0D)
                / screenPixelHeight() * canvasHeight;
        double centerCanvasX = canvasX + centerX * canvasWidth;
        double centerCanvasY = canvasY + centerY * canvasHeight;
        double dx = targetCanvasX - centerCanvasX;
        double dy = targetCanvasY - centerCanvasY;
        double radians = Math.toRadians(rotation);
        double cos = Math.cos(radians);
        double sin = Math.sin(radians);
        double localX = dx * cos + dy * sin;
        double localY = -dx * sin + dy * cos;
        double width = Math.max(1.0D, mediaWidth());
        double height = Math.max(1.0D, mediaHeight());
        pivotX = Mth.clamp(0.5D + localX / width, 0.0D, 1.0D);
        pivotY = Mth.clamp(0.5D + localY / height, 0.0D, 1.0D);
    }

    private static int parseOffset(String raw, int fallback) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    /** 把金色锚点的实时坐标写回输入框（正在输入的框不覆盖）。 */
    private void syncPosBoxes() {
        if (posXBox != null && !posXBox.isFocused()) {
            String value = Integer.toString(screenOffsetX());
            posXBox.setValue(value);
            appliedPosX = value;
        }
        if (posYBox != null && !posYBox.isFocused()) {
            String value = Integer.toString(screenOffsetY());
            posYBox.setValue(value);
            appliedPosY = value;
        }
    }

    private void reset() {
        centerX = 0.5D;
        centerY = 0.5D;
        rotation = 0.0D;
        scale = 1.0D;
        // 金色锚点也一起回到画面中心
        pivotX = 0.5D;
        pivotY = 0.5D;
    }

    private void close(boolean save) {
        long start = System.nanoTime();
        if (save) {
            if (layerBox != null) {
                try {
                    layer = Math.max(-64, Math.min(64, Integer.parseInt(layerBox.getValue().trim())));
                } catch (NumberFormatException ignored) {
                }
            }
            // 位置输入改的是金色锚点的坐标（媒体本身不动）
            if (posXBox != null || posYBox != null) {
                int targetX = posXBox == null ? screenOffsetX()
                        : parseOffset(posXBox.getValue(), screenOffsetX());
                int targetY = posYBox == null ? screenOffsetY()
                        : parseOffset(posYBox.getValue(), screenOffsetY());
                applyGoldOffset(targetX, targetY);
            }
            if (textMode) {
                if (colorBox != null) {
                    textColor = ScreenText.parseColor(colorBox.getValue(), textColor);
                }
                if (outlineColorBox != null) {
                    outlineColor = ScreenText.parseColor(outlineColorBox.getValue(), outlineColor);
                }
                if (sizeBox != null) {
                    try {
                        fontSize = Mth.clamp(Integer.parseInt(sizeBox.getValue().trim()), 1, 256);
                    } catch (NumberFormatException ignored) {
                    }
                }
                node.setParam("color", hex(textColor));
                node.setParam("outline", outline ? "是" : "否");
                node.setParam("outlineColor", hex(outlineColor));
                node.setParam("size", Integer.toString(fontSize));
            }
            node.setParam(paramIndex, ScreenMedia.formatTransform(centerX, centerY, rotation, scale, layer,
                    pivotX, pivotY, forceFill));
            sendPreview();
        }
        long saved = System.nanoTime();
        if (previewPlayer != null) {
            previewPlayer.close();
            previewPlayer = null;
        }
        long previewDone = System.nanoTime();
        parent.reopenFromHelp();
        long end = System.nanoTime();
        com.mcl.cbtc.CreateBetterComputer.LOGGER.info(
                "[CBEDIT] save={}ms preview={}ms reopen={}ms",
                (saved - start) / 1_000_000L,
                (previewDone - saved) / 1_000_000L,
                (end - previewDone) / 1_000_000L);
    }

    /** 把这次的修改直接发给服务端，让屏幕上已显示的元素立刻更新。 */
    private void sendPreview() {
        if (anchor == null) {
            return;
        }
        String number = node.param("number").trim();
        if (number.isEmpty()) {
            number = "1";
        }
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                new com.mcl.cbtc.network.ScreenPreviewPayload(anchor, textMode, number,
                        node.param("screen").trim(), node.param(paramIndex),
                        hex(textColor), outline, hex(outlineColor), fontSize));
    }

    /** 编辑器用独立的解码器，避免和屏幕上正在播放的那一路互相抢帧。 */
    private ScreenVideoPlayer ensurePreview() {
        if (previewPlayer != null || entry == null) {
            return previewPlayer;
        }
        java.nio.file.Path file = com.mcl.cbtc.client.media.RemoteVideoCache.file(
                entry.sha1(), entry.id(), entry.normalizedFormat());
        if (file != null) {
            previewPlayer = new ScreenVideoPlayer(file, entry.normalizedFormat());
        } else {
            com.mcl.cbtc.client.media.RemoteVideoCache.ensure(anchor, diskId, entry.id(),
                    entry.normalizedFormat(), entry.sha1(), entry.name());
        }
        return previewPlayer;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // 全屏自定义背景：不使用原版 renderBackground，避免世界被压暗/模糊得像一层蒙版
        graphics.fill(0, 0, width, height, PANEL_BG);
        graphics.fill(0, 0, width, 2, BRASS);
        graphics.fill(0, height - 2, width, height, BRASS_DARK);
        graphics.drawCenteredString(font, title, width / 2, 16, TEXT);
        graphics.drawCenteredString(font, Component.translatable("cbtc.gui.screen_editor_hint"),
                width / 2, 38, TEXT_DIM);

        // 位置输入实时反映到画布：改的是金色锚点的坐标，媒体本身不动
        boolean posXChanged = posXBox != null && !posXBox.getValue().equals(appliedPosX);
        boolean posYChanged = posYBox != null && !posYBox.getValue().equals(appliedPosY);
        if (posXChanged || posYChanged) {
            int targetX = screenOffsetX();
            int targetY = screenOffsetY();
            if (posXChanged) {
                appliedPosX = posXBox.getValue();
                targetX = parseOffset(appliedPosX, targetX);
            }
            if (posYChanged) {
                appliedPosY = posYBox.getValue();
                targetY = parseOffset(appliedPosY, targetY);
            }
            applyGoldOffset(targetX, targetY);
        }
        syncPosBoxes();

        // 颜色/字号实时反映到画布预览
        if (textMode) {
            if (colorBox != null) {
                textColor = ScreenText.parseColor(colorBox.getValue(), textColor);
            }
            if (outlineColorBox != null) {
                outlineColor = ScreenText.parseColor(outlineColorBox.getValue(), outlineColor);
            }
            if (sizeBox != null) {
                try {
                    fontSize = Mth.clamp(Integer.parseInt(sizeBox.getValue().trim()), 1, 256);
                } catch (NumberFormatException ignored) {
                }
            }
        }

        // 画布就是整块屏幕：深色屏幕底 + 像素网格，取代原来的棋盘格
        graphics.fill(canvasX - 3, canvasY - 3, canvasX + canvasWidth + 3, canvasY + canvasHeight + 3,
                BRASS_DARK);
        graphics.fill(canvasX, canvasY, canvasX + canvasWidth, canvasY + canvasHeight, SCREEN_BG);
        drawGrid(graphics);

        // 图层输入框的自定义外观（EditBox 只负责文字和输入，不画原版边框）
        int layerX = layerBox.getX();
        int layerY = layerBox.getY();
        graphics.drawString(font, Component.translatable("cbtc.gui.screen_editor_layer"),
                layerX - 38, layerY + 5, TEXT_DIM, false);
        graphics.fill(layerX - 1, layerY - 1, layerX + layerBox.getWidth() + 1,
                layerY + layerBox.getHeight() + 1, BRASS_DARK);
        graphics.fill(layerX, layerY, layerX + layerBox.getWidth(),
                layerY + layerBox.getHeight(), INPUT_FILL);

        ScreenVideoPlayer player = ensurePreview();
        ResourceLocation texture = player == null ? null : player.textureId();
        if (texture == null && player != null) {
            // 预览取视频 1/4 处的一帧，避免刚好卡在全黑的开头帧上
            int previewFrame = entry == null ? 0 : Math.max(0, entry.frames() / 4);
            player.requestFrame(previewFrame, 640, 360);
        }
        double videoWidth = mediaWidth();
        double videoHeight = mediaHeight();
        double centerScreenX = canvasX + centerX * canvasWidth;
        double centerScreenY = canvasY + centerY * canvasHeight;
        double[] pivot = pivotScreen(videoWidth, videoHeight, centerScreenX, centerScreenY);

        graphics.enableScissor(canvasX, canvasY, canvasX + canvasWidth, canvasY + canvasHeight);
        if (texture != null && entry != null) {
            graphics.pose().pushPose();
            graphics.pose().translate(centerScreenX, centerScreenY, 0.0D);
            graphics.pose().mulPose(Axis.ZP.rotationDegrees((float) rotation));
            int drawWidth = Math.max(1, (int) Math.round(videoWidth));
            int drawHeight = Math.max(1, (int) Math.round(videoHeight));
            graphics.blit(texture, -drawWidth / 2, -drawHeight / 2, drawWidth, drawHeight,
                    0.0F, 0.0F, drawWidth, drawHeight, drawWidth, drawHeight);
            graphics.pose().popPose();
        } else {
            String preview = textMode ? previewText : null;
            if (preview != null && !preview.isBlank()) {
                // 字号 = 一行文字的高度（屏幕像素）；screenWidth 是格数，1 格 = 16 屏幕像素
                float pixelsPerScreenPixel = (float) (canvasWidth
                        / (double) Math.max(16, screenWidth * 16));
                float unit = Math.max(0.05F, (float) (fontSize / 9.0D) * pixelsPerScreenPixel
                        * (float) scale);
                graphics.pose().pushPose();
                graphics.pose().translate(centerScreenX, centerScreenY, 0.0D);
                graphics.pose().mulPose(Axis.ZP.rotationDegrees((float) rotation));
                graphics.pose().scale(unit, unit, 1.0F);
                String[] lines = preview.split("\n", -1);
                for (int i = 0; i < lines.length; i++) {
                    int lineY = (int) Math.round((i - lines.length / 2.0D) * font.lineHeight);
                    if (outline) {
                        for (int dx = -1; dx <= 1; dx++) {
                            for (int dy = -1; dy <= 1; dy++) {
                                if (dx != 0 || dy != 0) {
                                    drawCentered(graphics, lines[i], dx, lineY + dy, outlineColor);
                                }
                            }
                        }
                    }
                    drawCentered(graphics, lines[i], 0, lineY, textColor);
                }
                graphics.pose().popPose();
            } else if (textMode) {
                graphics.drawCenteredString(font,
                        Component.translatable("cbtc.gui.screen_editor_text_from_block"),
                        (int) centerScreenX, (int) centerScreenY - 4, 0xFF8D8577);
            } else {
                graphics.drawCenteredString(font,
                        Component.translatable(entry == null ? "cbtc.gui.screen_editor_no_video"
                                : "cbtc.gui.screen_editor_loading"),
                        (int) centerScreenX, (int) centerScreenY - 4, 0xFF8D8577);
            }
        }
        graphics.disableScissor();

        // 画面边框与选中框
        graphics.renderOutline(canvasX, canvasY, canvasWidth, canvasHeight, 0xFF8A6A3F);
        double[] corners = rotatedCorners(videoWidth, videoHeight, centerScreenX, centerScreenY);
        drawPolygonOutline(graphics, corners);
        // 金色锚点：在媒体画面内自由拖动，不移动媒体本身
        drawCenterDot(graphics, pivot[0], pivot[1]);
        // 橙色 = 顶部中点旋转；蓝色 = 右下角缩放
        drawHandle(graphics, (int) corners[8], (int) corners[9], 0xFFFFB86B);
        drawHandle(graphics, (int) corners[4], (int) corners[5], 0xFF7FC4FF);

        graphics.drawString(font, Component.translatable("cbtc.gui.screen_editor_values",
                screenOffsetX(), screenOffsetY(), Math.round(rotation),
                Math.round(scale * 100)), canvasX, canvasY + canvasHeight + 8, TEXT_DIM, false);
        if (screenWidth > 0 && screenHeight > 0) {
            graphics.drawString(font, Component.translatable("cbtc.gui.screen_editor_size",
                            screenWidth, screenHeight), 16, 60, TEXT_DIM, false);
        }
        // 位置输入：X / Y 以屏幕中心为 0,0（屏幕像素）
        graphics.drawString(font, "X", POS_LABEL_X, 61, TEXT_DIM, false);
        drawTextBoxBackground(graphics, posXBox);
        graphics.drawString(font, "Y", POS_Y_LABEL_X, 61, TEXT_DIM, false);
        drawTextBoxBackground(graphics, posYBox);
        // 强制铺满复选框（文本没有"铺满"概念，不显示）
        if (!textMode) {
            int fillX = FILL_CHECK_X;
            int fillY = 56;
            graphics.fill(fillX, fillY, fillX + 10, fillY + 10, BRASS_DARK);
            graphics.fill(fillX + 1, fillY + 1, fillX + 9, fillY + 9,
                    forceFill ? BRASS_LIGHT : INPUT_FILL);
            graphics.drawString(font, Component.translatable("cbtc.gui.screen_editor_fill"),
                    fillX + 14, fillY + 2, TEXT_DIM, false);
        } else {
            drawTextOptions(graphics);
        }
        drawButtons(graphics, mouseX, mouseY);
        // 不能调用 super.render：Screen.render 会先画 renderBackground 的模糊/压暗蒙版，
        // 把上面所有自定义 UI 再盖一层。这里只渲染自定义输入框。
        if (layerBox != null) {
            layerBox.render(graphics, mouseX, mouseY, partialTick);
        }
        if (posXBox != null) {
            posXBox.render(graphics, mouseX, mouseY, partialTick);
        }
        if (posYBox != null) {
            posYBox.render(graphics, mouseX, mouseY, partialTick);
        }
        if (colorBox != null) {
            colorBox.render(graphics, mouseX, mouseY, partialTick);
        }
        if (outlineColorBox != null) {
            outlineColorBox.render(graphics, mouseX, mouseY, partialTick);
        }
        if (sizeBox != null) {
            sizeBox.render(graphics, mouseX, mouseY, partialTick);
        }
        drawHoverCoordinates(graphics, mouseX, mouseY);
    }

    /** 跟随鼠标显示当前悬浮点在"屏幕中心为 0,0"坐标系里的位置。 */
    private void drawHoverCoordinates(GuiGraphics graphics, double mouseX, double mouseY) {
        if (canvasWidth <= 0 || canvasHeight <= 0) {
            return;
        }
        int screenX = (int) Math.round((mouseX - canvasX) / (double) canvasWidth * screenPixelWidth());
        int screenY = (int) Math.round((mouseY - canvasY) / (double) canvasHeight * screenPixelHeight());
        String coords = (screenX - screenPixelWidth() / 2) + ", " + (screenY - screenPixelHeight() / 2);
        int tx = (int) mouseX + 12;
        int ty = (int) mouseY + 10;
        int boxWidth = font.width(coords) + 8;
        if (tx + boxWidth > width - 4) {
            tx = width - 4 - boxWidth;
        }
        if (ty + 13 > height - 4) {
            ty = height - 4 - 13;
        }
        graphics.fill(tx - 2, ty - 2, tx + boxWidth, ty + 11, 0xD0000000);
        graphics.drawString(font, coords, tx + 2, ty, 0xFFF0E6CC, false);
    }

    /** 画一行居中的文字（不画阴影，颜色由调用方决定）。 */
    private void drawCentered(GuiGraphics graphics, String line, int offsetX, int y, int color) {
        int x = offsetX - font.width(line) / 2;
        graphics.drawString(font, line, x, y, color, false);
    }

    /** 文本编辑器的第二块：颜色 / 描边 / 字号。 */
    private void drawTextOptions(GuiGraphics graphics) {
        graphics.drawString(font, Component.translatable("cbtc.gui.screen_text_color"),
                16, optionRowY1 + 3, TEXT_DIM, false);
        drawSwatches(graphics, COLOR_SWATCH_X, optionRowY1, textColor);
        drawTextBoxBackground(graphics, colorBox);
        graphics.drawString(font, Component.translatable("cbtc.gui.screen_text_outline_color"),
                16, optionRowY2 + 3, TEXT_DIM, false);
        drawSwatches(graphics, OUTLINE_SWATCH_X, optionRowY2, outlineColor);
        drawTextBoxBackground(graphics, outlineColorBox);
        graphics.drawString(font, Component.translatable("cbtc.gui.screen_text_outline"),
                OUTLINE_CHECK_X - 36, optionRowY2 + 3, TEXT_DIM, false);
        int boxY = optionRowY2 + 1;
        graphics.fill(OUTLINE_CHECK_X, boxY, OUTLINE_CHECK_X + 11, boxY + 11, BRASS_DARK);
        graphics.fill(OUTLINE_CHECK_X + 1, boxY + 1, OUTLINE_CHECK_X + 10, boxY + 10,
                outline ? BRASS_LIGHT : INPUT_FILL);
        graphics.drawString(font, Component.translatable("cbtc.gui.screen_text_size"),
                SIZE_INPUT_X - 30, optionRowY2 + 3, TEXT_DIM, false);
        drawTextBoxBackground(graphics, sizeBox);
    }

    private void drawSwatches(GuiGraphics graphics, int startX, int y, int selected) {
        for (int i = 0; i < PRESET_COLORS.length; i++) {
            int x = startX + i * (SWATCH_SIZE + SWATCH_GAP);
            graphics.fill(x - 1, y - 1, x + SWATCH_SIZE + 1, y + SWATCH_SIZE + 1, BRASS_DARK);
            graphics.fill(x, y, x + SWATCH_SIZE, y + SWATCH_SIZE, PRESET_COLORS[i]);
            if (PRESET_COLORS[i] == selected) {
                graphics.renderOutline(x - 1, y - 1, SWATCH_SIZE + 2, SWATCH_SIZE + 2, BRASS_LIGHT);
            }
        }
    }

    private static void drawTextBoxBackground(GuiGraphics graphics, EditBox box) {
        if (box == null) {
            return;
        }
        graphics.fill(box.getX() - 1, box.getY() - 1, box.getX() + box.getWidth() + 1,
                box.getY() + box.getHeight() + 1, BRASS_DARK);
        graphics.fill(box.getX(), box.getY(), box.getX() + box.getWidth(),
                box.getY() + box.getHeight(), INPUT_FILL);
    }

    private void drawButtons(GuiGraphics graphics, int mouseX, int mouseY) {
        for (int i = 0; i < BUTTON_LABELS.length; i++) {
            int x = buttonX + i * (BUTTON_WIDTH + BUTTON_GAP);
            boolean hover = isOverButton(i, mouseX, mouseY);
            graphics.fill(x, buttonY, x + BUTTON_WIDTH, buttonY + BUTTON_HEIGHT, BRASS_DARK);
            graphics.fill(x + 1, buttonY + 1, x + BUTTON_WIDTH - 1, buttonY + BUTTON_HEIGHT - 1,
                    hover ? BRASS_LIGHT : BRASS);
            graphics.fill(x + 1, buttonY + BUTTON_HEIGHT - 4, x + BUTTON_WIDTH - 1,
                    buttonY + BUTTON_HEIGHT - 1, BRASS_DARK);
            graphics.drawCenteredString(font, BUTTON_LABELS[i], x + BUTTON_WIDTH / 2,
                    buttonY + 7, hover ? PANEL_BG : TEXT);
        }
    }

    private boolean isOverButton(int index, double mouseX, double mouseY) {
        int x = buttonX + index * (BUTTON_WIDTH + BUTTON_GAP);
        return mouseX >= x && mouseX < x + BUTTON_WIDTH
                && mouseY >= buttonY && mouseY < buttonY + BUTTON_HEIGHT;
    }

    private void drawCenterDot(GuiGraphics graphics, double centerX, double centerY) {
        int x = (int) Math.round(centerX);
        int y = (int) Math.round(centerY);
        graphics.fill(x - 5, y - 5, x + 5, y + 5, 0xFF201B14);
        graphics.fill(x - 4, y - 4, x + 4, y + 4, 0xFFFFD27A);
        graphics.fill(x - 1, y - 1, x + 2, y + 2, 0xFFFFFFFF);
    }

    private void drawHandle(GuiGraphics graphics, int x, int y, int color) {
        graphics.fill(x - 4, y - 4, x + 4, y + 4, color);
        graphics.fill(x - 3, y - 3, x + 3, y + 3, 0xFF201B14);
        graphics.fill(x - 2, y - 2, x + 2, y + 2, color);
    }

    /** 屏幕画布上的像素网格，比棋盘格更像一块关闭状态的屏幕。 */
    private void drawGrid(GuiGraphics graphics) {
        int step = 16;
        for (int x = canvasX + step; x < canvasX + canvasWidth; x += step) {
            graphics.fill(x, canvasY, x + 1, canvasY + canvasHeight, GRID);
        }
        for (int y = canvasY + step; y < canvasY + canvasHeight; y += step) {
            graphics.fill(canvasX, y, canvasX + canvasWidth, y + 1, GRID);
        }
    }

    private void drawPolygonOutline(GuiGraphics graphics, double[] corners) {
        for (int i = 0; i < 4; i++) {
            int next = (i + 1) % 4;
            drawLine(graphics, (int) corners[i * 2], (int) corners[i * 2 + 1],
                    (int) corners[next * 2], (int) corners[next * 2 + 1], 0xCCFFFFFF);
        }
    }

    private void drawLine(GuiGraphics graphics, int x1, int y1, int x2, int y2, int color) {
        int steps = Math.max(Math.abs(x2 - x1), Math.abs(y2 - y1));
        if (steps == 0) {
            return;
        }
        for (int i = 0; i <= steps; i++) {
            int x = x1 + (x2 - x1) * i / steps;
            int y = y1 + (y2 - y1) * i / steps;
            graphics.fill(x, y, x + 1, y + 1, color);
        }
    }

    /** 返回 4 个角 + 顶部中点（旋转手柄），顺序：左上、右上、右下、左下、顶部中点。 */
    private double[] rotatedCorners(double width, double height, double centerScreenX, double centerScreenY) {
        double halfWidth = width / 2.0D;
        double halfHeight = height / 2.0D;
        double radians = Math.toRadians(rotation);
        double cos = Math.cos(radians);
        double sin = Math.sin(radians);
        double[] result = new double[10];
        setPoint(result, 0, -halfWidth, -halfHeight, centerScreenX, centerScreenY, cos, sin);
        setPoint(result, 1, halfWidth, -halfHeight, centerScreenX, centerScreenY, cos, sin);
        setPoint(result, 2, halfWidth, halfHeight, centerScreenX, centerScreenY, cos, sin);
        setPoint(result, 3, -halfWidth, halfHeight, centerScreenX, centerScreenY, cos, sin);
        setPoint(result, 4, 0.0D, -halfHeight, centerScreenX, centerScreenY, cos, sin);
        return result;
    }

    private static void setPoint(double[] out, int index, double x, double y, double centerX, double centerY,
                                 double cos, double sin) {
        out[index * 2] = centerX + x * cos - y * sin;
        out[index * 2 + 1] = centerY + x * sin + y * cos;
    }

    private double[] pivotScreen(double width, double height, double centerX, double centerY) {
        double radians = Math.toRadians(rotation);
        double cos = Math.cos(radians);
        double sin = Math.sin(radians);
        double dx = (pivotX - 0.5D) * width;
        double dy = (pivotY - 0.5D) * height;
        return new double[]{centerX + dx * cos - dy * sin, centerY + dx * sin + dy * cos};
    }

    private double baseScale() {
        if (entry == null || entry.width() <= 0 || entry.height() <= 0) {
            return 1.0D;
        }
        double sx = canvasWidth / (double) entry.width();
        double sy = canvasHeight / (double) entry.height();
        return forceFill ? Math.max(sx, sy) : Math.min(sx, sy);
    }

    private double mediaWidth() {
        if (entry == null) {
            double textWidth = textBaseWidth();
            if (textWidth > 0) {
                // 太小的文字保留一个最小选中框，否则旋转/缩放点会叠在一起点不中
                return Math.max(30.0D, textWidth * scale);
            }
            return canvasWidth * 0.6D;
        }
        return forceFill ? canvasWidth * scale : entry.width() * baseScale() * scale;
    }

    private double mediaHeight() {
        if (entry == null) {
            double textHeight = textBaseHeight();
            if (textHeight > 0) {
                return Math.max(18.0D, textHeight * scale);
            }
            return canvasHeight * 0.6D;
        }
        return forceFill ? canvasHeight * scale : entry.height() * baseScale() * scale;
    }

    /** 文本在画布里的自然宽度（不含位置缩放），让选中框贴合文字。 */
    private double textBaseWidth() {
        if (!textMode) {
            return 0;
        }
        String text = previewText == null || previewText.isBlank() ? "文本" : previewText;
        int maxWidth = 0;
        for (String line : text.split("\n", -1)) {
            maxWidth = Math.max(maxWidth, font.width(line));
        }
        if (maxWidth <= 0) {
            return 0;
        }
        return maxWidth * (fontSize / 9.0D) * canvasPerScreenPixel();
    }

    /** 文本在画布里的自然高度（不含位置缩放）。 */
    private double textBaseHeight() {
        if (!textMode) {
            return 0;
        }
        String text = previewText == null || previewText.isBlank() ? "文本" : previewText;
        int lines = text.split("\n", -1).length;
        return lines * fontSize * canvasPerScreenPixel();
    }

    private double canvasPerScreenPixel() {
        return canvasWidth / (double) Math.max(16, screenWidth * 16);
    }

    private boolean inCanvas(double mouseX, double mouseY) {
        return mouseX >= canvasX && mouseX < canvasX + canvasWidth
                && mouseY >= canvasY && mouseY < canvasY + canvasHeight;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && textMode) {
            if (handleTextOptionClick(mouseX, mouseY)) {
                return true;
            }
        }
        if (button == 0) {
            if (!textMode && mouseX >= FILL_CHECK_X && mouseX <= FILL_CHECK_X + 120
                    && mouseY >= 56 && mouseY <= 72) {
                forceFill = !forceFill;
                return true;
            }
            for (int i = 0; i < BUTTON_LABELS.length; i++) {
                if (isOverButton(i, mouseX, mouseY)) {
                    if (layerBox != null) {
                        layerBox.setFocused(false);
                    }
                    if (i == 0) {
                        reset();
                    } else if (i == 1) {
                        close(false);
                    } else {
                        close(true);
                    }
                    return true;
                }
            }
            double width = mediaWidth();
            double height = mediaHeight();
            double centerScreenX = canvasX + centerX * canvasWidth;
            double centerScreenY = canvasY + centerY * canvasHeight;
            double[] corners = rotatedCorners(width, height, centerScreenX, centerScreenY);
            double rotateDistance = Math.hypot(mouseX - corners[8], mouseY - corners[9]);
            double scaleDistance = Math.hypot(mouseX - corners[4], mouseY - corners[5]);
            if (rotateDistance <= 10.0D) {
                dragMode = 2;
                return true;
            }
            if (scaleDistance <= 10.0D) {
                dragMode = 3;
                dragStartScale = scale;
                dragStartDistance = Math.max(1.0D, Math.hypot(mouseX - centerScreenX, mouseY - centerScreenY));
                return true;
            }
            // 金色锚点：只在媒体画面内移动，不拖动媒体
            double[] pivot = pivotScreen(width, height, centerScreenX, centerScreenY);
            if (Math.hypot(mouseX - pivot[0], mouseY - pivot[1]) <= 9.0D) {
                dragMode = 4;
                return true;
            }
            if (inCanvas(mouseX, mouseY)) {
                dragMode = 1;
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    /** 颜色色块与描边开关。返回 true 表示这次点击已被文本控件消费。 */
    private boolean handleTextOptionClick(double mouseX, double mouseY) {
        for (int i = 0; i < PRESET_COLORS.length; i++) {
            int x = COLOR_SWATCH_X + i * (SWATCH_SIZE + SWATCH_GAP);
            if (mouseX >= x && mouseX < x + SWATCH_SIZE
                    && mouseY >= optionRowY1 && mouseY < optionRowY1 + SWATCH_SIZE) {
                textColor = PRESET_COLORS[i];
                if (colorBox != null) {
                    colorBox.setValue(hex(textColor));
                }
                return true;
            }
            int outlineX = OUTLINE_SWATCH_X + i * (SWATCH_SIZE + SWATCH_GAP);
            if (mouseX >= outlineX && mouseX < outlineX + SWATCH_SIZE
                    && mouseY >= optionRowY2 && mouseY < optionRowY2 + SWATCH_SIZE) {
                outlineColor = PRESET_COLORS[i];
                if (outlineColorBox != null) {
                    outlineColorBox.setValue(hex(outlineColor));
                }
                return true;
            }
        }
        if (mouseX >= OUTLINE_CHECK_X && mouseX <= OUTLINE_CHECK_X + 11
                && mouseY >= optionRowY2 + 1 && mouseY <= optionRowY2 + 12) {
            outline = !outline;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (dragMode == 1) {
            centerX = Mth.clamp((mouseX - canvasX) / canvasWidth, -8.0D, 9.0D);
            centerY = Mth.clamp((mouseY - canvasY) / canvasHeight, -8.0D, 9.0D);
            // 坐标框由 render 里的 syncPosBoxes 跟着金色锚点刷新
            return true;
        }
        double centerScreenX = canvasX + centerX * canvasWidth;
        double centerScreenY = canvasY + centerY * canvasHeight;
        if (dragMode == 4) {
            double width = mediaWidth();
            double height = mediaHeight();
            double radians = Math.toRadians(rotation);
            double cos = Math.cos(radians);
            double sin = Math.sin(radians);
            double dx = mouseX - centerScreenX;
            double dy = mouseY - centerScreenY;
            double localX = dx * cos + dy * sin;
            double localY = -dx * sin + dy * cos;
            pivotX = Mth.clamp(0.5D + localX / Math.max(1.0D, width), 0.0D, 1.0D);
            pivotY = Mth.clamp(0.5D + localY / Math.max(1.0D, height), 0.0D, 1.0D);
            return true;
        }
        if (dragMode == 2) {
            rotation = Math.toDegrees(Math.atan2(mouseY - centerScreenY, mouseX - centerScreenX)) + 90.0D;
            return true;
        }
        if (dragMode == 3) {
            double distance = Math.hypot(mouseX - centerScreenX, mouseY - centerScreenY);
            scale = Mth.clamp(dragStartScale * distance / dragStartDistance, 0.05D, 8.0D);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (dragMode != 0) {
            dragMode = 0;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public void onClose() {
        close(false);
    }

    @Override
    public void removed() {
        // 退出世界/被其它界面替换时也要释放编辑器自己的预览解码器
        if (previewPlayer != null) {
            previewPlayer.close();
            previewPlayer = null;
        }
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
