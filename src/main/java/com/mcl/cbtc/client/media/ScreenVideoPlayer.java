package com.mcl.cbtc.client.media;

import com.mcl.cbtc.CreateBetterComputer;
import com.mojang.blaze3d.platform.NativeImage;
import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.jcodec.api.awt.AWTFrameGrab;
import org.jcodec.common.io.NIOUtils;
import org.jcodec.common.io.SeekableByteChannel;

/**
 * 客户端视频播放器。
 * <p>
 * 解码线程会提前解码播放位置之后的若干帧并放进内存帧队列，渲染线程请求某一帧时
 * 通常能直接从队列里取到，不用等解码；这样解码抖动、GC、主线程卡顿都不会直接
 * 变成画面停顿。
 * <p>
 * 帧队列同时保留最近一小段历史帧，用来吸收播放进度同步时几帧范围内的回跳。
 * 跳转、暂停后恢复等大跨度变化仍然通过关键帧重新定位。
 */
public final class ScreenVideoPlayer implements AutoCloseable {
    private static int NEXT_ID = 1;
    /** 顺序解码能接受的最大跨度，超过后直接跳到最近关键帧。 */
    private static final int MAX_DECODE_GAP = 90;
    /** 提前解码的帧数，约 0.2 秒，用来吸收解码和主线程抖动。 */
    private static final int LOOKAHEAD = 6;
    /** 保留的历史帧数量，约 0.3~0.4 秒，用来吸收同步校正造成的轻微回跳。 */
    private static final int FRAME_HISTORY = 12;
    private static final int MAX_CACHED_FRAMES = LOOKAHEAD + FRAME_HISTORY + 8;
    /** 帧队列内存上限；屏幕纹理通常每帧不到 1MB，这里给足余量。 */
    private static final long MAX_CACHE_BYTES = 48L * 1024L * 1024L;

    private final Path file;
    private final String format;
    private final Thread worker;
    /** 只保护解码器本身，解码一帧期间会一直持有。 */
    private final Object decoderLock = new Object();
    /** 保护帧队列，只做很短的读写，绝不在持锁时解码。 */
    private final Object cacheLock = new Object();
    /** 解码线程的等待/唤醒信号。 */
    private final Object signal = new Object();

    private volatile boolean closed;
    private volatile int maxWidth = 512;
    private volatile int maxHeight = 512;
    /** 请求显示的帧号；解码线程据此决定预解码到哪一帧。 */
    private volatile int wantedIndex = -1;
    /** 缩放尺寸变化时递增，让正在进行的预解码作废。 */
    private volatile long cacheVersion;

    private DynamicTexture texture;
    private ResourceLocation textureId;
    private int textureWidth;
    private int textureHeight;

    private BufferedImage staticImage;
    private ImageReader gifReader;
    private javax.imageio.stream.ImageInputStream gifInput;
    private AWTFrameGrab grab;
    private SeekableByteChannel channel;
    /** 原生 FFmpeg 解码源；加载失败时回退到 jcodec。 */
    private FfmpegVideoSource ffmpeg;
    private boolean ffmpegBroken;
    /** 解码器下一帧会产出的帧号（只在 decoderLock 内修改）。 */
    private int decodedIndex;

    private final LinkedHashMap<Integer, BufferedImage> frames = new LinkedHashMap<>(32, 0.75F, false);
    private long frameBytes;
    /** 已展示的帧（含插值步进），避免同一画面重复上传。 */
    private long lastPresentKey = Long.MIN_VALUE;
    private long lastPresentNanos;
    /** 帧混合复用的画布，避免每帧分配大图片。 */
    private BufferedImage blendImage;
    private boolean failedOnce;
    /** 是否已经打印过首帧日志，用来确认屏幕确实解码出了画面。 */
    private boolean firstFrameLogged;

    public ScreenVideoPlayer(Path file, String format) {
        this.file = file;
        this.format = format == null ? "" : format.toLowerCase(Locale.ROOT);
        this.worker = new Thread(this::run, "cbtc-screen-video-" + NEXT_ID++);
        this.worker.setDaemon(true);
        this.worker.start();
    }

    /** 请求显示第 index 帧（整数帧，不做插值）。 */
    public void requestFrame(int index, int maxWidth, int maxHeight) {
        requestFrame((double) Math.max(0, index), maxWidth, maxHeight, false);
    }

    /**
     * 请求显示 framePosition（可带小数）。
     * <p>
     * interpolate 为 true 时会在相邻两帧之间做线性混合：24/30fps 源视频在 60fps
     * 以上的屏幕上按更高频率更新，快速运动的观感更接近 WebDisplay 的浏览器播放。
     * 暂停时传 false，仍然显示原始单帧，不会出现半透明重影。
     */
    public void requestFrame(double framePosition, int maxWidth, int maxHeight, boolean interpolate) {
        if (closed) {
            return;
        }
        int width = Math.max(16, maxWidth);
        int height = Math.max(16, maxHeight);
        if (width != this.maxWidth || height != this.maxHeight) {
            this.maxWidth = width;
            this.maxHeight = height;
            synchronized (cacheLock) {
                frames.clear();
                frameBytes = 0L;
            }
            cacheVersion++;
            lastPresentKey = Long.MIN_VALUE;
            lastPresentNanos = 0L;
        }

        int base = Math.max(0, (int) Math.floor(framePosition));
        double fraction = framePosition - Math.floor(framePosition);
        int step = interpolate ? (int) Math.round(fraction * 4.0D) : 0;
        if (step >= 4) {
            base++;
            step = 0;
        }
        // 继续驱动解码线程预解码，即使本帧已经在队列里
        wantedIndex = base;
        synchronized (signal) {
            signal.notifyAll();
        }

        BufferedImage first;
        BufferedImage second;
        synchronized (cacheLock) {
            first = frames.get(base);
            second = step > 0 ? frames.get(base + 1) : null;
        }
        // 下一帧还没解出来时先显示当前帧，等它到了再补上插值
        long key = ((long) base << 3) | (second == null ? 0 : step);
        if (key == lastPresentKey) {
            return;
        }
        // 高刷新率下限制插值上传频率，避免 144fps 时每帧都做一次混合和上传
        if (interpolate && lastPresentNanos != 0L
                && System.nanoTime() - lastPresentNanos < 14_000_000L) {
            return;
        }
        if (first == null) {
            return;
        }
        BufferedImage image = second != null && step > 0
                ? blend(first, second, step / 4.0F)
                : first;
        if (image == null) {
            return;
        }
        lastPresentKey = key;
        lastPresentNanos = System.nanoTime();
        // requestFrame 只会在渲染线程被调用；当帧直接上传，避免任务队列把更新推迟到下一帧
        upload(image);
    }

    private BufferedImage blend(BufferedImage first, BufferedImage second, float alpha) {
        int width = first.getWidth();
        int height = first.getHeight();
        if (second.getWidth() != width || second.getHeight() != height) {
            return first;
        }
        if (blendImage == null || blendImage.getWidth() != width || blendImage.getHeight() != height) {
            blendImage = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        }
        Graphics2D graphics = blendImage.createGraphics();
        graphics.setComposite(AlphaComposite.Src);
        graphics.drawImage(first, 0, 0, null);
        graphics.setComposite(AlphaComposite.SrcOver.derive(Math.max(0.0F, Math.min(1.0F, alpha))));
        graphics.drawImage(second, 0, 0, null);
        graphics.dispose();
        return blendImage;
    }

    public boolean hasFrame() {
        return textureId != null;
    }

    /** 当前贴图的实际像素宽高，GUI 里按完整贴图绘制时需要。 */
    public int textureWidth() {
        return textureWidth;
    }

    public int textureHeight() {
        return textureHeight;
    }

    public ResourceLocation textureId() {
        return textureId;
    }

    private void run() {
        try {
            while (!closed) {
                int target = wantedIndex;
                if (target >= 0) {
                    try {
                        fill(target);
                    } catch (Throwable throwable) {
                        CreateBetterComputer.LOGGER.warn("[CB屏幕] 视频解码失败：{}", throwable.toString());
                        synchronized (decoderLock) {
                            closeFfmpeg();
                            ffmpegBroken = true;
                            closeGrab();
                        }
                    }
                }
                synchronized (signal) {
                    // 目标没变就等下一帧请求；超时兜底，避免丢失唤醒后永久休眠
                    if (!closed && wantedIndex == target) {
                        signal.wait(50L);
                    }
                }
            }
        } catch (InterruptedException ignored) {
        } catch (Throwable throwable) {
            CreateBetterComputer.LOGGER.error("[CB屏幕] 视频解码线程异常", throwable);
        } finally {
            // 由解码线程自己释放原生解码器，避免退出世界时主线程等 FFmpeg 关闭
            synchronized (decoderLock) {
                closeFfmpeg();
                closeGrab();
            }
            if (gifInput != null) {
                try {
                    gifInput.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    /** 把 target 以及它后面的 LOOKAHEAD 帧解码进队列。 */
    private void fill(int target) throws Exception {
        if (!isVideo()) {
            if (frameAt(target) == null) {
                BufferedImage image = decodeStill(target);
                if (image != null) {
                    remember(target, image);
                }
            }
            return;
        }
        synchronized (decoderLock) {
            if (!ffmpegBroken && ffmpeg == null) {
                try {
                    ffmpeg = new FfmpegVideoSource(file);
                } catch (Throwable throwable) {
                    ffmpegBroken = true;
                    CreateBetterComputer.LOGGER.warn("[CB屏幕] 原生 FFmpeg 不可用，回退到 jcodec：{}",
                            throwable.toString());
                }
            }
            if (ffmpeg != null) {
                fillFfmpeg(target);
                return;
            }

            long version = cacheVersion;
            // 顺序解码适合小跨度；暂停后跳回 20 秒或向前跳过太久时必须重新定位
            if (grab == null || (target < decodedIndex && frameAt(target) == null)
                    || target - decodedIndex > MAX_DECODE_GAP) {
                closeGrab();
                openGrab();
                if (grab == null) {
                    return;
                }
                if (target > 0) {
                    try {
                        // sloppy 只到前一个关键帧，随后按真实帧号顺序解到目标
                        grab.seekToFrameSloppy(target);
                        decodedIndex = (int) grab.getVideoTrack().getCurFrame();
                    } catch (Exception seekError) {
                        closeGrab();
                        openGrab();
                        if (grab == null) {
                            return;
                        }
                    }
                }
            }
            int end = target + LOOKAHEAD;
            while (!closed && decodedIndex < end) {
                if (cacheVersion != version) {
                    return;
                }
                int wanted = wantedIndex;
                if (wanted >= 0 && Math.abs(wanted - target) > MAX_DECODE_GAP) {
                    // 播放位置已经跳到很远处，停止这段无用预解码
                    return;
                }
                BufferedImage frame = grab.getFrame();
                if (frame == null) {
                    return;
                }
                remember(decodedIndex, scale(frame));
                decodedIndex++;
            }
        }
    }

    /** 原生 FFmpeg 的预解码循环，逻辑与 jcodec 路径一致。 */
    private void fillFfmpeg(int target) throws Exception {
        long version = cacheVersion;
        if ((target < decodedIndex && frameAt(target) == null)
                || target - decodedIndex > MAX_DECODE_GAP) {
            ffmpeg.seek(target);
            decodedIndex = target;
        }
        int end = target + LOOKAHEAD;
        while (!closed && decodedIndex < end) {
            if (cacheVersion != version) {
                return;
            }
            int wanted = wantedIndex;
            if (wanted >= 0 && Math.abs(wanted - target) > MAX_DECODE_GAP) {
                return;
            }
            BufferedImage frame = ffmpeg.next();
            if (frame == null) {
                return;
            }
            remember(decodedIndex, scale(frame));
            decodedIndex++;
        }
    }

    private void closeFfmpeg() {
        if (ffmpeg != null) {
            ffmpeg.close();
            ffmpeg = null;
        }
    }

    private boolean isVideo() {
        return "mp4".equals(format) || "m4v".equals(format) || "mov".equals(format);
    }

    private BufferedImage decodeStill(int index) {
        if ("png".equals(format) || "jpg".equals(format) || "jpeg".equals(format)) {
            return decodeImage();
        }
        if ("gif".equals(format)) {
            return decodeGif(index);
        }
        if (!failedOnce) {
            failedOnce = true;
            CreateBetterComputer.LOGGER.warn("[CB屏幕] 暂不支持播放旧格式：{}", format);
        }
        return null;
    }

    private BufferedImage decodeImage() {
        try {
            if (staticImage == null) {
                staticImage = ImageIO.read(file.toFile());
            }
            return staticImage == null ? null : scale(staticImage);
        } catch (IOException exception) {
            return null;
        }
    }

    private BufferedImage decodeGif(int index) {
        try {
            if (gifReader == null) {
                gifInput = ImageIO.createImageInputStream(file.toFile());
                Iterator<ImageReader> readers = ImageIO.getImageReaders(gifInput);
                if (!readers.hasNext()) {
                    return null;
                }
                gifReader = readers.next();
                gifReader.setInput(gifInput, false, false);
            }
            int count = Math.max(1, gifReader.getNumImages(true));
            int safe = Math.max(0, Math.min(index, count - 1));
            BufferedImage image = gifReader.read(safe);
            return image == null ? null : scale(image);
        } catch (Exception exception) {
            return null;
        }
    }

    private BufferedImage frameAt(int index) {
        synchronized (cacheLock) {
            return frames.get(index);
        }
    }

    private void remember(int index, BufferedImage image) {
        if (image == null) {
            return;
        }
        synchronized (cacheLock) {
            BufferedImage previous = frames.put(index, image);
            if (previous != null) {
                frameBytes -= bytes(previous);
            }
            frameBytes += bytes(image);
            while ((frames.size() > MAX_CACHED_FRAMES || frameBytes > MAX_CACHE_BYTES) && !frames.isEmpty()) {
                Iterator<Map.Entry<Integer, BufferedImage>> oldest = frames.entrySet().iterator();
                Map.Entry<Integer, BufferedImage> entry = oldest.next();
                frameBytes -= bytes(entry.getValue());
                oldest.remove();
            }
        }
    }

    private static long bytes(BufferedImage image) {
        return (long) image.getWidth() * image.getHeight() * 4L;
    }

    private void openGrab() throws Exception {
        if (!Files.isRegularFile(file)) {
            return;
        }
        channel = NIOUtils.readableChannel(file.toFile());
        grab = AWTFrameGrab.createAWTFrameGrab(channel);
        decodedIndex = 0;
    }

    private void closeGrab() {
        grab = null;
        if (channel != null) {
            try {
                channel.close();
            } catch (IOException ignored) {
            }
            channel = null;
        }
        decodedIndex = 0;
    }

    private BufferedImage scale(BufferedImage source) {
        int width = source.getWidth();
        int height = source.getHeight();
        if (width <= 0 || height <= 0) {
            return null;
        }
        double ratio = Math.min(1.0D, Math.min(maxWidth / (double) width, maxHeight / (double) height));
        int outWidth = Math.max(1, (int) Math.round(width * ratio));
        int outHeight = Math.max(1, (int) Math.round(height * ratio));
        if (outWidth == width && outHeight == height) {
            return source;
        }
        BufferedImage result = new BufferedImage(outWidth, outHeight, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = result.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        graphics.drawImage(source, 0, 0, outWidth, outHeight, null);
        graphics.dispose();
        return result;
    }

    private void upload(BufferedImage image) {
        if (closed) {
            return;
        }
        int width = image.getWidth();
        int height = image.getHeight();
        if (texture == null || width != textureWidth || height != textureHeight) {
            releaseTexture();
            DynamicTexture created = new DynamicTexture(width, height, false);
            created.setFilter(true, false);
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("cbtc",
                    "dynamic/screen_video_" + NEXT_ID++);
            Minecraft.getInstance().getTextureManager().register(id, created);
            texture = created;
            textureId = id;
            textureWidth = width;
            textureHeight = height;
        }
        NativeImage pixels = new NativeImage(NativeImage.Format.RGBA, width, height, false);
        try {
            writePixels(image, pixels, width, height);
            texture.setPixels(pixels);
            texture.upload();
            if (!firstFrameLogged) {
                firstFrameLogged = true;
                CreateBetterComputer.LOGGER.info("[CB屏幕] 首帧已解码 {}x{}：{}", width, height,
                        file.getFileName());
            }
        } finally {
            pixels.close();
        }
    }

    /**
     * BufferedImage → NativeImage。
     * <p>
     * getRGB 会逐像素做颜色模型转换，1080p 一帧就要几十毫秒；这里对 jcodec 常见的
     * 3BYTE_BGR 与缩放后产生的 INT_RGB 直接读底层数组，上传开销小很多。
     */
    private static void writePixels(BufferedImage image, NativeImage pixels, int width, int height) {
        if (image.getType() == BufferedImage.TYPE_3BYTE_BGR) {
            DataBufferByte buffer = (DataBufferByte) image.getRaster().getDataBuffer();
            byte[] data = buffer.getData();
            int offset = buffer.getOffset();
            int stride = width * 3;
            for (int y = 0; y < height; y++) {
                int row = offset + y * stride;
                for (int x = 0; x < width; x++) {
                    int index = row + x * 3;
                    int b = data[index] & 0xFF;
                    int g = data[index + 1] & 0xFF;
                    int r = data[index + 2] & 0xFF;
                    pixels.setPixelRGBA(x, y, 0xFF000000 | (b << 16) | (g << 8) | r);
                }
            }
            return;
        }
        if (image.getType() == BufferedImage.TYPE_INT_RGB || image.getType() == BufferedImage.TYPE_INT_ARGB
                || image.getType() == BufferedImage.TYPE_INT_ARGB_PRE) {
            DataBufferInt buffer = (DataBufferInt) image.getRaster().getDataBuffer();
            int[] data = buffer.getData();
            int offset = buffer.getOffset();
            int stride = width;
            for (int y = 0; y < height; y++) {
                int row = offset + y * stride;
                for (int x = 0; x < width; x++) {
                    int rgb = data[row + x];
                    int r = (rgb >>> 16) & 0xFF;
                    int g = (rgb >>> 8) & 0xFF;
                    int b = rgb & 0xFF;
                    pixels.setPixelRGBA(x, y, 0xFF000000 | (b << 16) | (g << 8) | r);
                }
            }
            return;
        }
        int[] rgb = new int[width * height];
        image.getRGB(0, 0, width, height, rgb, 0, width);
        int index = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int argb = rgb[index++];
                int a = (argb >>> 24) & 0xFF;
                int r = (argb >>> 16) & 0xFF;
                int g = (argb >>> 8) & 0xFF;
                int b = argb & 0xFF;
                pixels.setPixelRGBA(x, y, (a << 24) | (b << 16) | (g << 8) | r);
            }
        }
    }

    private void releaseTexture() {
        if (textureId != null) {
            Minecraft.getInstance().getTextureManager().release(textureId);
            textureId = null;
            texture = null;
        }
    }

    @Override
    public void close() {
        closed = true;
        synchronized (signal) {
            signal.notifyAll();
        }
        worker.interrupt();
        // 不在主线程等待解码线程：原生 FFmpeg 的关闭可能较慢，交给解码线程退出时释放
        releaseTexture();
    }
}
