package com.mcl.cbtc.client;

import com.mcl.cbtc.CreateBetterComputer;
import com.mcl.cbtc.client.media.VideoTranscoder;
import com.mcl.cbtc.client.media.VideoUploader;
import com.mcl.cbtc.media.ScreenVideoEntry;
import com.mcl.cbtc.network.HardDriveVideoListRequestPayload;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 硬盘视频库界面：游戏内文件浏览器选片 → 降分辨率/降帧率 → 预估大小 → 上传。
 * <p>
 * 视频与硬盘 ID 绑定，只有插着这块硬盘的电脑才能看到并播放。
 * 文件浏览器完全在游戏内绘制，不依赖系统对话框；也支持直接把文件拖进窗口。
 * 转码在后台线程完成，界面只读取进度；上传由 {@link VideoUploader} 每刻分片发送。
 */
public class HardDriveVideoScreen extends Screen {
    private static final int BAR_BG = 0xFF2A241C;
    private static final int SCREEN_BG = 0xFF15120F;
    private static final int PANEL_BG = 0xFF1F1B15;
    private static final int BRASS = 0xFFB08D3C;
    private static final int BRASS_DARK = 0xFF6B4E1E;
    private static final int BRASS_LIGHT = 0xFFF0C86A;
    private static final int TEXT = 0xFFE8DCC0;
    private static final int TEXT_DIM = 0xFF9A9285;
    private static final int ERROR = 0xFFD06A5A;
    private static final int TOP_BAR = 24;
    private static final int ROW_H = 22;
    private static final int BROWSE_ROW_H = 20;
    private static final int[] HEIGHT_OPTIONS = {1080, 720, 480, 240};
    private static final int[] FPS_OPTIONS = {15, 30, 60};
    /** 与服务端一致的单文件上限，用于界面提前提示。 */
    private static final long MAX_UPLOAD_BYTES = 100L * 1024L * 1024L;

    private enum Stage {
        LIBRARY, FILE_BROWSER, PROBING, SETUP, PROCESSING, READY, UPLOADING, DONE
    }

    private final Screen parent;
    private final BlockPos pos;
    private Stage stage = Stage.LIBRARY;
    private List<ScreenVideoEntry> entries = List.of();
    private boolean listLoaded;
    private int scroll;

    private Path sourceFile;
    private VideoTranscoder.SourceInfo sourceInfo;
    private int targetHeight = 720;
    private int targetFps = 30;
    /** true = 原画直传，不重新编码；false = 降分辨率/帧率转码。 */
    private boolean directUpload = true;

    private volatile double progress;
    private volatile String progressStage = "cbtc.video.stage.decode";
    private volatile boolean cancelRequested;
    private VideoTranscoder.Result result;
    private int probeToken;
    private long probeSince;

    private String message = "";
    private boolean messageOk;
    private int sentChunks;
    private int totalChunks;

    // 游戏内文件浏览器
    private static Path lastBrowseDir;
    private Path browseDir;
    private List<BrowseEntry> browseItems = List.of();
    private boolean browseLoading;
    private String browseError = "";
    private int browseScroll;
    private int browseToken;
    private long browseSince;
    private Stage browseReturn = Stage.LIBRARY;

    private record BrowseEntry(Path path, String name, boolean directory) {
    }

    public HardDriveVideoScreen(Screen parent, BlockPos pos) {
        super(Component.translatable("cbtc.video.title"));
        this.parent = parent;
        this.pos = pos;
    }

    /** 服务端下发的包是否属于这台电脑。 */
    public boolean matches(BlockPos other) {
        return pos.equals(other);
    }

    @Override
    protected void init() {
        listLoaded = false;
        PacketDistributor.sendToServer(new HardDriveVideoListRequestPayload(pos));
    }

    @Override
    public void onClose() {
        back();
    }

    private void back() {
        if (parent instanceof ComputerScreen computer) {
            computer.reopenFromHelp();
        } else {
            minecraft.setScreen(parent);
        }
    }

    @Override
    public void removed() {
        super.removed();
        cancelRequested = true;
        probeToken++;
        browseToken++;
        VideoUploader.cancel();
        cleanupResult();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
    }

    /** 拖拽上传：直接把文件拖进窗口。 */
    @Override
    public void onFilesDrop(List<Path> paths) {
        Minecraft.getInstance().execute(() -> handleDrop(paths));
    }

    private void handleDrop(List<Path> paths) {
        if (paths == null || paths.isEmpty()) {
            return;
        }
        // 转码/上传进行中不接受新文件，避免打断当前任务
        if (stage == Stage.PROCESSING || stage == Stage.UPLOADING) {
            return;
        }
        for (Path path : paths) {
            if (path != null && Files.isRegularFile(path)
                    && isSupportedName(path.getFileName() == null ? "" : path.getFileName().toString())) {
                loadSource(path);
                return;
            }
        }
        for (Path path : paths) {
            if (path != null && Files.isDirectory(path)) {
                openBrowser(path);
                return;
            }
        }
        message = tr("cbtc.video.drop_unsupported");
        messageOk = false;
    }

    /** 打开绘制界面；保存后会回到这里继续走正常上传流程。 */
    private void openPaint() {
        if (minecraft != null) {
            minecraft.setScreen(new MediaPaintScreen(this, pos));
        }
    }

    /** 绘制界面保存的 PNG：直接当作本地素材进入探测 / 上传页面。 */
    public void openGeneratedImage(Path path) {
        if (path != null && Files.isRegularFile(path)) {
            loadSource(path);
        }
    }

    // ---------------------------------------------------------------- 网络回调

    public void acceptVideoList(List<ScreenVideoEntry> list, String error) {
        entries = list == null ? List.of() : List.copyOf(list);
        listLoaded = true;
        if (error != null && !error.isEmpty()) {
            message = tr(error);
            messageOk = false;
            if (stage == Stage.LIBRARY) {
                listLoaded = false;
            }
        }
        int maxScroll = Math.max(0, entries.size() * ROW_H - listHeight());
        scroll = Math.max(0, Math.min(scroll, maxScroll));
    }

    private void onUploadDone(boolean ok, String messageKey) {
        if (ok) {
            stage = Stage.DONE;
            message = tr("cbtc.video.success");
            messageOk = true;
            cleanupResult();
        } else {
            stage = Stage.READY;
            message = messageKey == null || messageKey.isEmpty() ? tr("cbtc.video.error.io") : tr(messageKey);
            messageOk = false;
        }
    }

    // ---------------------------------------------------------------- 文件浏览器

    /** 从视频库/设置页打开文件浏览器。 */
    private void openBrowser() {
        browseReturn = stage;
        Path dir = lastBrowseDir;
        if (dir == null || !Files.isDirectory(dir)) {
            dir = Minecraft.getInstance().gameDirectory.toPath();
            if (!Files.isDirectory(dir)) {
                dir = homePath();
            }
        }
        openBrowser(dir);
    }

    /** 打开浏览器并定位到指定目录；目录为 null 时显示盘符。 */
    private void openBrowser(Path dir) {
        browseReturn = stage == Stage.FILE_BROWSER || stage == Stage.PROBING
                ? browseReturn : stage;
        stage = Stage.FILE_BROWSER;
        loadBrowse(dir);
    }

    private void loadBrowse(Path dir) {
        browseDir = dir;
        browseItems = List.of();
        browseLoading = true;
        browseError = "";
        browseScroll = 0;
        browseSince = System.currentTimeMillis();
        int token = ++browseToken;
        Thread thread = new Thread(() -> {
            List<BrowseEntry> items = new ArrayList<>();
            String error = "";
            try {
                if (dir == null) {
                    for (File root : File.listRoots()) {
                        String name = root.getPath();
                        items.add(new BrowseEntry(root.toPath(), name, true));
                    }
                } else {
                    try (var stream = Files.list(dir)) {
                        stream.forEach(path -> {
                            String name = path.getFileName() == null ? path.toString()
                                    : path.getFileName().toString();
                            if (Files.isDirectory(path) || isSupportedName(name)) {
                                items.add(new BrowseEntry(path, name, Files.isDirectory(path)));
                            }
                        });
                    }
                }
                items.sort((a, b) -> {
                    if (a.directory() != b.directory()) {
                        return a.directory() ? -1 : 1;
                    }
                    return a.name().compareToIgnoreCase(b.name());
                });
            } catch (Throwable throwable) {
                CreateBetterComputer.LOGGER.error("[CB视频] 读取文件夹失败: {}", dir, throwable);
                error = "cbtc.video.browse_denied";
            }
            List<BrowseEntry> resultItems = items;
            String resultError = error;
            Minecraft.getInstance().execute(() -> {
                if (token != browseToken) {
                    return;
                }
                browseItems = resultItems;
                browseError = resultError;
                browseLoading = false;
            });
        }, "cbtc-video-browse");
        thread.setDaemon(true);
        thread.start();
    }

    private void loadSource(Path path) {
        if (path == null || !Files.isRegularFile(path)) {
            return;
        }
        Path parent = path.getParent();
        if (parent != null) {
            lastBrowseDir = parent;
        }
        cleanupResult();
        stage = Stage.PROBING;
        message = "";
        probeSince = System.currentTimeMillis();
        int token = ++probeToken;
        CreateBetterComputer.LOGGER.info("[CB视频] 开始读取文件: {}", path);
        Thread thread = new Thread(() -> {
            try {
                VideoTranscoder.SourceInfo info = VideoTranscoder.probe(path);
                CreateBetterComputer.LOGGER.info("[CB视频] 读取完成: {}", info);
                Minecraft.getInstance().execute(() -> {
                    if (stage != Stage.PROBING || token != probeToken) {
                        return;
                    }
                    sourceFile = path;
                    sourceInfo = info;
                    targetHeight = defaultHeight(info.height());
                    targetFps = defaultFps(info);
                    directUpload = true;
                    stage = Stage.SETUP;
                });
            } catch (Throwable throwable) {
                CreateBetterComputer.LOGGER.error("[CB视频] 读取文件失败: {}", path, throwable);
                Minecraft.getInstance().execute(() -> {
                    if (stage != Stage.PROBING || token != probeToken) {
                        return;
                    }
                    stage = Stage.LIBRARY;
                    message = tr("cbtc.video.error.unsupported");
                    messageOk = false;
                });
            }
        }, "cbtc-video-probe");
        thread.setDaemon(true);
        thread.start();
    }

    private static boolean isSupportedName(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".mp4") || lower.endsWith(".m4v") || lower.endsWith(".mov")
                || lower.endsWith(".gif") || lower.endsWith(".png")
                || lower.endsWith(".jpg") || lower.endsWith(".jpeg");
    }

    private static Path homePath() {
        return Paths.get(System.getProperty("user.home", "."));
    }

    /** 默认选不超过源高度的最大预设，避免做无用放大。 */
    private static int defaultHeight(int sourceHeight) {
        for (int option : HEIGHT_OPTIONS) {
            if (option <= sourceHeight) {
                return option;
            }
        }
        return HEIGHT_OPTIONS[HEIGHT_OPTIONS.length - 1];
    }

    /** 默认选不超过源帧率的最大预设；图片固定 1 帧。 */
    private static int defaultFps(VideoTranscoder.SourceInfo info) {
        if (!info.video()) {
            return 1;
        }
        for (int option : FPS_OPTIONS) {
            if (option <= info.fps()) {
                return option;
            }
        }
        return Math.max(1, info.fps());
    }

    // ---------------------------------------------------------------- 转码与上传

    private void startTranscode() {
        if (sourceFile == null || sourceInfo == null) {
            return;
        }
        cleanupResult();
        stage = Stage.PROCESSING;
        progress = 0.0D;
        progressStage = "cbtc.video.stage.decode";
        cancelRequested = false;
        message = "";
        Path file = sourceFile;
        int height = targetHeight;
        int fps = sourceInfo.video() ? targetFps : 1;
        Thread thread = new Thread(() -> {
            try {
                VideoTranscoder.Result transcoded = VideoTranscoder.transcode(file, height, fps,
                        (fraction, stageKey) -> {
                            progress = fraction;
                            if (stageKey != null) {
                                progressStage = stageKey;
                            }
                        }, () -> cancelRequested);
                Minecraft.getInstance().execute(() -> {
                    if (stage != Stage.PROCESSING) {
                        return;
                    }
                    result = transcoded;
                    stage = Stage.READY;
                });
            } catch (Throwable throwable) {
                CreateBetterComputer.LOGGER.error("[CB视频] 转码失败: {}", file, throwable);
                Minecraft.getInstance().execute(() -> {
                    if (stage != Stage.PROCESSING) {
                        return;
                    }
                    stage = Stage.SETUP;
                    message = tr("cbtc.video.error.unsupported");
                    messageOk = false;
                });
            }
        }, "cbtc-video-transcode");
        thread.setDaemon(true);
        thread.start();
    }

    /** 原画直传：只计算原文件大小与 SHA-1，不重新编码。 */
    private void startDirectUpload() {
        if (sourceFile == null || sourceInfo == null) {
            return;
        }
        cleanupResult();
        stage = Stage.PROCESSING;
        progress = 0.5D;
        progressStage = "cbtc.video.stage.hash";
        cancelRequested = false;
        message = "";
        Path file = sourceFile;
        VideoTranscoder.SourceInfo info = sourceInfo;
        Thread thread = new Thread(() -> {
            try {
                VideoTranscoder.Result original = VideoTranscoder.original(file, info);
                Minecraft.getInstance().execute(() -> {
                    if (stage != Stage.PROCESSING) {
                        return;
                    }
                    result = original;
                    stage = Stage.READY;
                });
            } catch (Throwable throwable) {
                CreateBetterComputer.LOGGER.error("[CB视频] 原画直传准备失败: {}", file, throwable);
                Minecraft.getInstance().execute(() -> {
                    if (stage != Stage.PROCESSING) {
                        return;
                    }
                    stage = Stage.SETUP;
                    message = tr("cbtc.video.error.unsupported");
                    messageOk = false;
                });
            }
        }, "cbtc-video-original");
        thread.setDaemon(true);
        thread.start();
    }

    private void startUpload() {
        if (result == null) {
            return;
        }
        stage = Stage.UPLOADING;
        sentChunks = 0;
        totalChunks = 0;
        message = "";
        VideoUploader.begin(pos, result, new VideoUploader.Listener() {
            @Override
            public void onUploadStarted(int total) {
                totalChunks = total;
            }

            @Override
            public void onUploadProgress(int sent, int total) {
                sentChunks = sent;
                totalChunks = total;
            }

            @Override
            public void onUploadResult(boolean ok, String messageKey) {
                onUploadDone(ok, messageKey);
            }
        });
    }

    private void cleanupResult() {
        if (result == null) {
            return;
        }
        if (result.temporary() && result.file() != null) {
            try {
                Files.deleteIfExists(result.file());
            } catch (IOException ignored) {
            }
        }
        result = null;
    }

    // ---------------------------------------------------------------- 绘制

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, SCREEN_BG);
        drawTopBar(g, mouseX, mouseY);
        int px = 8;
        int py = TOP_BAR + 8;
        int pw = width - 16;
        int ph = height - py - 8;
        g.fill(px, py, px + pw, py + ph, PANEL_BG);
        g.renderOutline(px, py, pw, ph, BRASS_DARK);
        switch (stage) {
            case LIBRARY -> renderLibrary(g, mouseX, mouseY, px, py, pw, ph);
            case FILE_BROWSER -> renderBrowser(g, mouseX, mouseY, px, py, pw, ph);
            case PROBING -> renderProbing(g, mouseX, mouseY, px, py, pw, ph);
            case SETUP -> renderSetup(g, mouseX, mouseY, px, py, pw, ph);
            case PROCESSING -> renderProcessing(g, mouseX, mouseY, px, py, pw, ph);
            case READY -> renderReady(g, mouseX, mouseY, px, py, pw, ph);
            case UPLOADING -> renderUploading(g, mouseX, mouseY, px, py, pw, ph);
            case DONE -> renderDone(g, mouseX, mouseY, px, py, pw, ph);
        }
        super.render(g, mouseX, mouseY, partialTick);
    }

    private void drawTopBar(GuiGraphics g, int mouseX, int mouseY) {
        g.fill(0, 0, width, TOP_BAR, BAR_BG);
        g.fill(0, TOP_BAR - 2, width, TOP_BAR, BRASS_DARK);
        g.fill(0, 0, width, 2, BRASS);
        String brand = Component.translatable("block.cbtc.computer").getString();
        g.drawString(font, brand, 8, 8, TEXT, false);
        g.drawString(font, tr("cbtc.video.title"), 8 + font.width(brand) + 12, 8, BRASS_LIGHT, false);
        drawButton(g, closeX(), closeY(), 52, 18, tr("cbtc.video.back"), mouseX, mouseY, true);
    }

    private void renderLibrary(GuiGraphics g, int mouseX, int mouseY, int px, int py, int pw, int ph) {
        int listTop = py + 8;
        int listBottom = py + ph - 34;
        int maxScroll = Math.max(0, entries.size() * ROW_H - (listBottom - listTop));
        scroll = Math.max(0, Math.min(scroll, maxScroll));
        if (!listLoaded) {
            g.drawString(font, tr("cbtc.video.loading"), px + 10, listTop + 2, TEXT_DIM, false);
        } else if (entries.isEmpty()) {
            g.drawString(font, tr("cbtc.video.empty"), px + 10, listTop + 2, TEXT_DIM, false);
        } else {
            g.enableScissor(px + 1, listTop, px + pw - 1, listBottom);
            for (int i = 0; i < entries.size(); i++) {
                int rowY = listTop - scroll + i * ROW_H;
                if (rowY + ROW_H < listTop || rowY > listBottom) {
                    continue;
                }
                ScreenVideoEntry entry = entries.get(i);
                boolean hover = mouseX >= px + 6 && mouseX < px + pw - 6
                        && mouseY >= rowY && mouseY < rowY + ROW_H - 2;
                if (hover) {
                    g.fill(px + 6, rowY, px + pw - 6, rowY + ROW_H - 2, 0x20F0C86A);
                }
                String row = tr("cbtc.video.entry", entry.name(), entry.width(), entry.height(),
                        seconds(entry.seconds()), size(entry.bytes()));
                g.drawString(font, fit(row, pw - 30), px + 12, rowY + 7, TEXT, false);
            }
            g.disableScissor();
            drawScrollBar(g, px + pw - 6, listTop, listBottom, entries.size() * ROW_H, scroll);
        }
        if (!message.isEmpty()) {
            g.drawString(font, message, px + 102, py + ph - 21, ERROR, false);
        }
        drawButton(g, px + 10, py + ph - 26, 84, 18, tr("cbtc.video.upload"),
                mouseX, mouseY, true);
        drawButton(g, px + 100, py + ph - 26, 84, 18, tr("cbtc.video.paint"),
                mouseX, mouseY, true);
    }

    private void renderBrowser(GuiGraphics g, int mouseX, int mouseY, int px, int py, int pw, int ph) {
        int x = px + 10;
        g.drawString(font, tr("cbtc.video.browse_title"), x, py + 8, BRASS_LIGHT, false);
        String path = browseDir == null ? tr("cbtc.video.browse_roots") : browseDir.toString();
        g.drawString(font, fit(path, pw - 20), x, py + 20, TEXT_DIM, false);

        int by = py + 34;
        drawButton(g, x, by, 58, 16, tr("cbtc.video.browse_up"), mouseX, mouseY,
                browseDir != null && browseDir.getParent() != null);
        drawButton(g, x + 66, by, 58, 16, tr("cbtc.video.browse_home"), mouseX, mouseY, true);
        drawButton(g, x + 132, by, 72, 16, tr("cbtc.video.browse_game"), mouseX, mouseY, true);
        drawButton(g, x + 212, by, 64, 16, tr("cbtc.video.browse_roots"), mouseX, mouseY, true);

        int listTop = py + 56;
        int listBottom = py + ph - 34;
        int contentH = browseItems.size() * BROWSE_ROW_H;
        int maxScroll = Math.max(0, contentH - (listBottom - listTop));
        browseScroll = Math.max(0, Math.min(browseScroll, maxScroll));
        if (browseLoading) {
            long waited = System.currentTimeMillis() - browseSince;
            if (waited > 15000L) {
                // 网络盘/特殊目录可能一直卡住：超时后放弃，并让旧线程的回调失效
                browseToken++;
                browseLoading = false;
                browseError = "cbtc.video.error.timeout";
            } else {
                g.drawString(font, tr("cbtc.video.browse_loading"), x, listTop + 2, TEXT_DIM, false);
                drawIndeterminate(g, px + pw / 2, listTop + 26,
                        tr("cbtc.video.waiting", waited / 1000L));
            }
        } else if (!browseError.isEmpty()) {
            g.drawString(font, tr(browseError), x, listTop + 2, ERROR, false);
        } else if (browseItems.isEmpty()) {
            g.drawString(font, tr("cbtc.video.browse_empty"), x, listTop + 2, TEXT_DIM, false);
        } else {
            g.enableScissor(px + 1, listTop, px + pw - 1, listBottom);
            for (int i = 0; i < browseItems.size(); i++) {
                int rowY = listTop - browseScroll + i * BROWSE_ROW_H;
                if (rowY + BROWSE_ROW_H < listTop || rowY > listBottom) {
                    continue;
                }
                BrowseEntry entry = browseItems.get(i);
                boolean hover = mouseX >= px + 6 && mouseX < px + pw - 6
                        && mouseY >= rowY && mouseY < rowY + BROWSE_ROW_H;
                if (hover) {
                    g.fill(px + 6, rowY, px + pw - 6, rowY + BROWSE_ROW_H, 0x20F0C86A);
                }
                String label = entry.directory()
                        ? (entry.name().endsWith("/") || entry.name().endsWith("\\")
                                ? entry.name() : entry.name() + "/")
                        : entry.name();
                g.drawString(font, fit(label, pw - 30), px + 12, rowY + 6,
                        entry.directory() ? BRASS_LIGHT : TEXT, false);
            }
            g.disableScissor();
            drawScrollBar(g, px + pw - 6, listTop, listBottom, contentH, browseScroll);
        }
        drawButton(g, x, py + ph - 26, 64, 18, tr("cbtc.video.cancel"), mouseX, mouseY, true);
        String hint = message.isEmpty() ? tr("cbtc.video.browse_hint") : message;
        g.drawString(font, hint, x + 76, py + ph - 21, message.isEmpty() ? TEXT_DIM : ERROR, false);
    }

    private void renderSetup(GuiGraphics g, int mouseX, int mouseY, int px, int py, int pw, int ph) {
        int x = px + 12;
        g.drawString(font, tr("cbtc.video.file", sourceFile.getFileName().toString()), x, py + 12, TEXT, false);
        g.drawString(font, tr("cbtc.video.source", sourceInfo.width(), sourceInfo.height(),
                sourceInfo.frames(), sourceInfo.fps()), x, py + 26, TEXT_DIM, false);

        drawOption(g, x, py + 42, 88, 16, tr("cbtc.video.mode.direct"),
                directUpload, mouseX, mouseY, true);
        drawOption(g, x + 96, py + 42, 88, 16, tr("cbtc.video.mode.transcode"),
                !directUpload, mouseX, mouseY, true);

        if (directUpload) {
            long bytes = sourceBytes();
            g.drawString(font, tr("cbtc.video.original_size", size(bytes)), x, py + 72,
                    bytes > MAX_UPLOAD_BYTES ? ERROR : BRASS_LIGHT, false);
            g.drawString(font, tr("cbtc.video.direct_hint"), x, py + 86, TEXT_DIM, false);
            g.drawString(font, tr("cbtc.video.output", sourceInfo.width(), sourceInfo.height(),
                    sourceInfo.fps()), x, py + 100, TEXT_DIM, false);
            if (!message.isEmpty()) {
                g.drawString(font, message, x, py + 116, messageOk ? BRASS_LIGHT : ERROR, false);
            }
            int by = py + ph - 28;
            drawButton(g, x, by, 84, 18, tr("cbtc.video.start_upload"), mouseX, mouseY,
                    bytes > 0 && bytes <= MAX_UPLOAD_BYTES);
            drawButton(g, x + 92, by, 84, 18, tr("cbtc.video.reselect"), mouseX, mouseY, true);
            drawButton(g, x + 184, by, 64, 18, tr("cbtc.video.cancel"), mouseX, mouseY, true);
            return;
        }

        g.drawString(font, tr("cbtc.video.resolution"), x, py + 68, TEXT, false);
        for (int i = 0; i < HEIGHT_OPTIONS.length; i++) {
            int[] rect = heightOptionRect(i, px, py);
            boolean enabled = HEIGHT_OPTIONS[i] <= sourceInfo.height();
            drawOption(g, rect[0], rect[1], rect[2], rect[3], HEIGHT_OPTIONS[i] + "p",
                    targetHeight == HEIGHT_OPTIONS[i], mouseX, mouseY, enabled);
        }
        if (sourceInfo.video()) {
            g.drawString(font, tr("cbtc.video.target_fps"), x, py + 94, TEXT, false);
            for (int i = 0; i < FPS_OPTIONS.length; i++) {
                int[] rect = fpsOptionRect(i, px, py);
                boolean enabled = FPS_OPTIONS[i] <= sourceInfo.fps();
                drawOption(g, rect[0], rect[1], rect[2], rect[3], String.valueOf(FPS_OPTIONS[i]),
                        targetFps == FPS_OPTIONS[i], mouseX, mouseY, enabled);
            }
        }
        int outH = VideoTranscoder.effectiveHeight(sourceInfo, targetHeight);
        int outW = VideoTranscoder.effectiveWidth(sourceInfo, targetHeight);
        int outFps = sourceInfo.video() ? Math.min(targetFps, sourceInfo.fps()) : 1;
        g.drawString(font, tr("cbtc.video.output", outW, outH, outFps), x, py + 116, TEXT_DIM, false);
        long estimate = VideoTranscoder.estimateBytes(sourceInfo, targetHeight, targetFps);
        g.drawString(font, tr(estimate > MAX_UPLOAD_BYTES ? "cbtc.video.estimate_over" : "cbtc.video.estimate",
                size(estimate)), x, py + 130, estimate > MAX_UPLOAD_BYTES ? ERROR : BRASS_LIGHT, false);
        g.drawString(font, tr("cbtc.video.transcode_note"), x, py + 146, TEXT_DIM, false);
        if (sourceInfo.video() && sourceInfo.seconds() > VideoTranscoder.MAX_SECONDS) {
            g.drawString(font, tr("cbtc.video.truncated"), x, py + 160, TEXT_DIM, false);
        }
        if (!message.isEmpty()) {
            g.drawString(font, message, x, py + 174, ERROR, false);
        }
        int by = py + ph - 28;
        drawButton(g, x, by, 84, 18, tr("cbtc.video.start"), mouseX, mouseY, true);
        drawButton(g, x + 92, by, 84, 18, tr("cbtc.video.reselect"), mouseX, mouseY, true);
        drawButton(g, x + 184, by, 64, 18, tr("cbtc.video.cancel"), mouseX, mouseY, true);
    }

    private long sourceBytes() {
        try {
            return sourceFile == null ? 0L : Files.size(sourceFile);
        } catch (IOException exception) {
            return 0L;
        }
    }

    private void renderProcessing(GuiGraphics g, int mouseX, int mouseY, int px, int py, int pw, int ph) {
        int cx = px + pw / 2;
        int y = py + ph / 2 - 20;
        g.drawCenteredString(font, tr("cbtc.video.processing"), cx, y, BRASS_LIGHT);
        drawProgress(g, cx, y + 28, tr(progressStage), progress);
        drawButton(g, cx - 32, y + 62, 64, 18, tr("cbtc.video.cancel"), mouseX, mouseY, true);
    }

    /** 读取元数据没有可测进度，用往返游走的进度条表示“正在忙”，并显示已等待秒数。 */
    private void renderProbing(GuiGraphics g, int mouseX, int mouseY, int px, int py, int pw, int ph) {
        long waited = System.currentTimeMillis() - probeSince;
        if (waited > 20000L) {
            probeToken++;
            stage = sourceInfo != null ? Stage.SETUP : Stage.LIBRARY;
            message = tr("cbtc.video.error.timeout");
            messageOk = false;
            return;
        }
        int cx = px + pw / 2;
        int y = py + ph / 2 - 16;
        g.drawCenteredString(font, tr("cbtc.video.probing"), cx, y, BRASS_LIGHT);
        drawIndeterminate(g, cx, y + 26, tr("cbtc.video.waiting", waited / 1000L));
        drawButton(g, cx - 32, y + 58, 64, 18, tr("cbtc.video.cancel"), mouseX, mouseY, true);
    }

    private void drawIndeterminate(GuiGraphics g, int cx, int y, String label) {
        int barW = Math.min(360, width - 80);
        int barX = cx - barW / 2;
        g.drawCenteredString(font, label, cx, y - 12, TEXT_DIM);
        g.fill(barX, y, barX + barW, y + 8, BAR_BG);
        int segment = Math.max(40, barW / 4);
        double phase = (System.currentTimeMillis() % 1400L) / 1400.0D;
        double t = phase < 0.5D ? phase * 2.0D : (1.0D - phase) * 2.0D;
        int start = barX + (int) ((barW - segment) * t);
        g.fill(start, y + 1, start + segment, y + 7, BRASS_LIGHT);
        g.renderOutline(barX, y, barW, 8, BRASS_DARK);
    }

    private void renderReady(GuiGraphics g, int mouseX, int mouseY, int px, int py, int pw, int ph) {
        if (result == null) {
            stage = Stage.LIBRARY;
            return;
        }
        int x = px + 12;
        int y = py + 16;
        g.drawString(font, tr("cbtc.video.ready"), x, y, BRASS_LIGHT, false);
        y += 18;
        g.drawString(font, tr("cbtc.video.source", result.width(), result.height(),
                result.frames(), result.fps()), x, y, TEXT_DIM, false);
        y += 16;
        g.drawString(font, tr("cbtc.video.actual", size(result.bytes())), x, y, TEXT, false);
        boolean tooLarge = result.bytes() > MAX_UPLOAD_BYTES;
        if (tooLarge) {
            g.drawString(font, tr("cbtc.video.error.too_large"), x, y + 18, ERROR, false);
        } else if (!message.isEmpty()) {
            g.drawString(font, message, x, y + 18, messageOk ? BRASS_LIGHT : ERROR, false);
        }
        int by = py + ph - 28;
        drawButton(g, x, by, 84, 18, tr("cbtc.video.upload_action"), mouseX, mouseY, !tooLarge);
        drawButton(g, x + 92, by, 84, 18, tr("cbtc.video.reselect"), mouseX, mouseY, true);
        drawButton(g, x + 184, by, 64, 18, tr("cbtc.video.cancel"), mouseX, mouseY, true);
    }

    private void renderUploading(GuiGraphics g, int mouseX, int mouseY, int px, int py, int pw, int ph) {
        int cx = px + pw / 2;
        int y = py + ph / 2 - 20;
        g.drawCenteredString(font, tr("cbtc.video.uploading", sentChunks, Math.max(totalChunks, sentChunks)),
                cx, y, BRASS_LIGHT);
        double fraction = totalChunks <= 0 ? 0.0D : sentChunks / (double) totalChunks;
        drawProgress(g, cx, y + 28, tr("cbtc.video.stage.upload"), fraction);
        drawButton(g, cx - 32, y + 62, 64, 18, tr("cbtc.video.cancel"), mouseX, mouseY, true);
    }

    private void renderDone(GuiGraphics g, int mouseX, int mouseY, int px, int py, int pw, int ph) {
        int cx = px + pw / 2;
        g.drawCenteredString(font, message, cx, py + ph / 2 - 10, messageOk ? BRASS_LIGHT : ERROR);
        drawButton(g, cx - 50, py + ph / 2 + 14, 100, 18, tr("cbtc.video.back_library"), mouseX, mouseY, true);
    }

    private void drawProgress(GuiGraphics g, int cx, int y, String label, double fraction) {
        int barW = Math.min(360, width - 80);
        int barX = cx - barW / 2;
        int pct = (int) Math.round(Math.max(0.0D, Math.min(1.0D, fraction)) * 100);
        String text = tr("cbtc.video.progress", label, pct);
        g.drawCenteredString(font, text, cx, y - 12, TEXT_DIM);
        g.fill(barX, y, barX + barW, y + 8, BAR_BG);
        g.fill(barX + 1, y + 1, barX + 1 + (int) ((barW - 2) * Math.max(0.0D, Math.min(1.0D, fraction))),
                y + 7, BRASS_LIGHT);
        g.renderOutline(barX, y, barW, 8, BRASS_DARK);
    }

    private void drawScrollBar(GuiGraphics g, int x, int top, int bottom, int contentH, int scroll) {
        int trackH = bottom - top;
        if (contentH <= trackH) {
            return;
        }
        int barH = Math.max(16, trackH * trackH / contentH);
        int maxScroll = contentH - trackH;
        int barY = top + (trackH - barH) * Math.min(scroll, maxScroll) / Math.max(1, maxScroll);
        g.fill(x, top, x + 2, bottom, 0xFF2A241C);
        g.fill(x - 1, barY, x + 3, barY + barH, BRASS);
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
                enabled ? (selected ? BRASS_DARK : 0xFF2A241C) : 0xFF2A241C);
        g.drawString(font, label, x + (w - font.width(label)) / 2, y + (h - 8) / 2,
                enabled ? (selected ? BRASS_LIGHT : TEXT) : TEXT_DIM, false);
    }

    // ---------------------------------------------------------------- 布局与命中

    private int listHeight() {
        return (height - (TOP_BAR + 8) - 8) - 34;
    }

    private int closeX() {
        return width - 8 - 52;
    }

    private int closeY() {
        return 3;
    }

    private int[] heightOptionRect(int index, int px, int py) {
        return new int[]{px + 12 + 84 + index * 64, py + 62, 58, 16};
    }

    private int[] fpsOptionRect(int index, int px, int py) {
        return new int[]{px + 12 + 84 + index * 52, py + 88, 46, 16};
    }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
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

    // ---------------------------------------------------------------- 交互

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) {
            return super.mouseClicked(mx, my, button);
        }
        if (inside(mx, my, closeX(), closeY(), 52, 18)) {
            back();
            return true;
        }
        int px = 8;
        int py = TOP_BAR + 8;
        int pw = width - 16;
        int ph = height - py - 8;
        switch (stage) {
            case LIBRARY -> {
                if (inside(mx, my, px + 10, py + ph - 26, 84, 18)) {
                    openBrowser();
                    return true;
                }
                if (inside(mx, my, px + 100, py + ph - 26, 84, 18)) {
                    openPaint();
                    return true;
                }
            }
            case FILE_BROWSER -> {
                int x = px + 10;
                int by = py + 34;
                if (inside(mx, my, x, by, 58, 16)) {
                    if (browseDir != null && browseDir.getParent() != null) {
                        loadBrowse(browseDir.getParent());
                    } else {
                        loadBrowse(null);
                    }
                    return true;
                }
                if (inside(mx, my, x + 66, by, 58, 16)) {
                    loadBrowse(homePath());
                    return true;
                }
                if (inside(mx, my, x + 132, by, 72, 16)) {
                    loadBrowse(Minecraft.getInstance().gameDirectory.toPath());
                    return true;
                }
                if (inside(mx, my, x + 212, by, 64, 16)) {
                    loadBrowse(null);
                    return true;
                }
                if (inside(mx, my, x, py + ph - 26, 64, 18)) {
                    stage = browseReturn;
                    message = "";
                    return true;
                }
                int listTop = py + 56;
                int listBottom = py + ph - 34;
                for (int i = 0; i < browseItems.size(); i++) {
                    int rowY = listTop - browseScroll + i * BROWSE_ROW_H;
                    if (rowY + BROWSE_ROW_H < listTop || rowY > listBottom) {
                        continue;
                    }
                    if (mx >= px + 6 && mx < px + pw - 6
                            && my >= rowY && my < rowY + BROWSE_ROW_H) {
                        BrowseEntry entry = browseItems.get(i);
                        if (entry.directory()) {
                            loadBrowse(entry.path());
                        } else {
                            loadSource(entry.path());
                        }
                        return true;
                    }
                }
            }
            case SETUP -> {
                int x = px + 12;
                if (inside(mx, my, x, py + 42, 88, 16)) {
                    directUpload = true;
                    message = "";
                    return true;
                }
                if (inside(mx, my, x + 96, py + 42, 88, 16)) {
                    directUpload = false;
                    message = "";
                    return true;
                }
                int by = py + ph - 28;
                if (directUpload) {
                    if (inside(mx, my, x, by, 84, 18)) {
                        long bytes = sourceBytes();
                        if (bytes > 0 && bytes <= MAX_UPLOAD_BYTES) {
                            startDirectUpload();
                        }
                        return true;
                    }
                } else {
                    for (int i = 0; i < HEIGHT_OPTIONS.length; i++) {
                        int[] rect = heightOptionRect(i, px, py);
                        if (HEIGHT_OPTIONS[i] <= sourceInfo.height()
                                && inside(mx, my, rect[0], rect[1], rect[2], rect[3])) {
                            targetHeight = HEIGHT_OPTIONS[i];
                            return true;
                        }
                    }
                    if (sourceInfo.video()) {
                        for (int i = 0; i < FPS_OPTIONS.length; i++) {
                            int[] rect = fpsOptionRect(i, px, py);
                            if (FPS_OPTIONS[i] <= sourceInfo.fps()
                                    && inside(mx, my, rect[0], rect[1], rect[2], rect[3])) {
                                targetFps = FPS_OPTIONS[i];
                                return true;
                            }
                        }
                    }
                    if (inside(mx, my, x, by, 84, 18)) {
                        startTranscode();
                        return true;
                    }
                }
                if (inside(mx, my, x + 92, by, 84, 18)) {
                    openBrowser();
                    return true;
                }
                if (inside(mx, my, x + 184, by, 64, 18)) {
                    stage = Stage.LIBRARY;
                    message = "";
                    return true;
                }
            }
            case PROBING -> {
                int cx = px + pw / 2;
                if (inside(mx, my, cx - 32, py + ph / 2 - 16 + 58, 64, 18)) {
                    probeToken++;
                    stage = sourceInfo != null ? Stage.SETUP : Stage.LIBRARY;
                    message = "";
                    return true;
                }
            }
            case PROCESSING -> {
                int cx = px + pw / 2;
                if (inside(mx, my, cx - 32, py + ph / 2 - 20 + 62, 64, 18)) {
                    cancelRequested = true;
                    stage = Stage.SETUP;
                    return true;
                }
            }
            case READY -> {
                int by = py + ph - 28;
                if (result != null && result.bytes() <= MAX_UPLOAD_BYTES
                        && inside(mx, my, px + 12, by, 84, 18)) {
                    startUpload();
                    return true;
                }
                if (inside(mx, my, px + 104, by, 84, 18)) {
                    openBrowser();
                    return true;
                }
                if (inside(mx, my, px + 196, by, 64, 18)) {
                    cleanupResult();
                    stage = Stage.LIBRARY;
                    message = "";
                    return true;
                }
            }
            case UPLOADING -> {
                int cx = px + pw / 2;
                if (inside(mx, my, cx - 32, py + ph / 2 - 20 + 62, 64, 18)) {
                    VideoUploader.cancel();
                    cleanupResult();
                    stage = Stage.LIBRARY;
                    message = "";
                    return true;
                }
            }
            case DONE -> {
                int cx = px + pw / 2;
                if (inside(mx, my, cx - 50, py + ph / 2 + 14, 100, 18)) {
                    stage = Stage.LIBRARY;
                    message = "";
                    return true;
                }
            }
            default -> {
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        if (stage == Stage.LIBRARY) {
            int contentH = entries.size() * ROW_H;
            int maxScroll = Math.max(0, contentH - listHeight());
            scroll = Math.max(0, Math.min((int) (scroll - scrollY * 18), maxScroll));
            return true;
        }
        if (stage == Stage.FILE_BROWSER) {
            int py = TOP_BAR + 8;
            int ph = height - py - 8;
            int listTop = py + 56;
            int listBottom = py + ph - 34;
            int contentH = browseItems.size() * BROWSE_ROW_H;
            int maxScroll = Math.max(0, contentH - (listBottom - listTop));
            browseScroll = Math.max(0, Math.min((int) (browseScroll - scrollY * 18), maxScroll));
            return true;
        }
        return super.mouseScrolled(mx, my, scrollX, scrollY);
    }

    // ---------------------------------------------------------------- 格式化

    private static String tr(String key, Object... args) {
        return Component.translatable(key, args).getString();
    }

    private static String seconds(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    private static String size(long bytes) {
        return String.format(Locale.ROOT, "%.1f", bytes / 1048576.0D);
    }
}
