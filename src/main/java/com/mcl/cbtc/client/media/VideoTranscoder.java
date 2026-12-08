package com.mcl.cbtc.client.media;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Iterator;
import java.util.Locale;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import net.minecraft.client.Minecraft;
import org.jcodec.api.awt.AWTFrameGrab;
import org.jcodec.api.awt.AWTSequenceEncoder;
import org.jcodec.common.DemuxerTrackMeta;
import org.jcodec.common.io.NIOUtils;
import org.jcodec.common.io.SeekableByteChannel;
import org.jcodec.common.model.Size;

/**
 * 客户端视频转码器。
 * <p>
 * 转码输出是 H.264 MP4：帧间压缩，体积远小于“每帧一张 JPEG”的帧包，
 * 也不会出现降了分辨率反而更大的情况。原画直传则完全不重新编码。
 */
public final class VideoTranscoder {
    public static final int MAX_SECONDS = 180;
    /** H.264 每像素每帧的大致字节数，用于界面预估；实际值以转码结果为准。 */
    private static final double ESTIMATE_BYTES_PER_PIXEL = 0.042D;

    private VideoTranscoder() {
    }

    public record SourceInfo(String name, int width, int height, int frames, int fps,
                             double seconds, boolean video) {
    }

    public record Result(Path file, String name, int width, int height, int fps,
                         int frames, long bytes, String sha1, String format, boolean temporary) {
    }

    public interface Progress {
        void update(double fraction, String stageKey);
    }

    /** 只读元数据，用于界面预估大小；不逐帧解码。 */
    public static SourceInfo probe(Path file) throws IOException {
        String name = file.getFileName().toString();
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".mp4") || lower.endsWith(".m4v") || lower.endsWith(".mov")) {
            SeekableByteChannel channel = NIOUtils.readableChannel(file.toFile());
            try {
                AWTFrameGrab grab = AWTFrameGrab.createAWTFrameGrab(channel);
                DemuxerTrackMeta meta = grab.getVideoTrack() == null
                        ? null : grab.getVideoTrack().getMeta();
                Size dim = grab.getMediaInfo() == null ? null : grab.getMediaInfo().getDim();
                int width = dim == null ? 0 : dim.getWidth();
                int height = dim == null ? 0 : dim.getHeight();
                int frames = meta == null ? 0 : meta.getTotalFrames();
                double seconds = meta == null ? 0.0D : meta.getTotalDuration();
                int fps = frames > 0 && seconds > 0.05D
                        ? Math.max(1, (int) Math.round(frames / seconds)) : 30;
                if (width <= 0 || height <= 0) {
                    BufferedImage first = grab.getFrame();
                    if (first != null) {
                        width = first.getWidth();
                        height = first.getHeight();
                    }
                }
                if (width <= 0 || height <= 0) {
                    throw new IOException("no video track");
                }
                // 某些容器不写时长，用帧数/帧率补一个近似值，预估大小才不会显示成 0
                if (seconds <= 0.05D && frames > 0) {
                    seconds = frames / (double) fps;
                }
                return new SourceInfo(stripExtension(name), width, height,
                        Math.max(0, frames), fps, Math.max(0.0D, seconds), true);
            } catch (Exception exception) {
                throw new IOException("unsupported mp4", exception);
            } finally {
                channel.close();
            }
        }
        if (lower.endsWith(".gif")) {
            try (var input = ImageIO.createImageInputStream(file.toFile())) {
                Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
                if (!readers.hasNext()) {
                    throw new IOException("no gif reader");
                }
                ImageReader reader = readers.next();
                try {
                    reader.setInput(input, false, false);
                    int width = reader.getWidth(0);
                    int height = reader.getHeight(0);
                    int frames = Math.max(1, reader.getNumImages(true));
                    // GIF 帧延迟解析成本高，按 10 fps 估算；真正转码仍按时间轴抽样
                    int fps = 10;
                    return new SourceInfo(stripExtension(name), width, height, frames, fps,
                            frames / (double) fps, true);
                } finally {
                    reader.dispose();
                }
            }
        }
        if (lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg")) {
            BufferedImage image = ImageIO.read(file.toFile());
            if (image == null) {
                throw new IOException("bad image");
            }
            return new SourceInfo(stripExtension(name), image.getWidth(), image.getHeight(),
                    1, 1, 1.0D, false);
        }
        throw new IOException("unsupported file");
    }

    /** 按目标高度/帧率转码为 H.264 MP4，返回实际大小与 SHA-1。 */
    public static Result transcode(Path file, int targetHeight, int targetFps,
                                   Progress progress, BooleanSupplier cancelled) throws Exception {
        return transcode(file, targetHeight, targetFps, progress, cancelled, MAX_SECONDS);
    }

    /**
     * 为屏幕播放生成低分辨率缓存：不截断到 180 秒，方便长视频在屏幕上流畅播放。
     * 生成的 MP4 没有音轨，音频仍由原视频提供。
     */
    public static Result transcodeForScreen(Path file, int targetHeight, int targetFps,
                                            Progress progress, BooleanSupplier cancelled) throws Exception {
        return transcode(file, targetHeight, targetFps, progress, cancelled, 600);
    }

    private static Result transcode(Path file, int targetHeight, int targetFps,
                                    Progress progress, BooleanSupplier cancelled,
                                    int maxSeconds) throws Exception {
        SourceInfo info = probe(file);
        int outH = effectiveHeight(info, targetHeight);
        int outW = effectiveWidth(info, targetHeight);
        Path cache = Minecraft.getInstance().gameDirectory.toPath().resolve("cbtc_screen_cache");
        Files.createDirectories(cache);
        Path output = cache.resolve(UUID.randomUUID() + ".mp4");
        AWTSequenceEncoder encoder = AWTSequenceEncoder.createSequenceEncoder(output.toFile(), targetFps);
        int frameCount = 0;
        try {
            if (!info.video()) {
                BufferedImage image = ImageIO.read(file.toFile());
                if (image == null) {
                    throw new IOException("bad image");
                }
                encoder.encodeImage(scale(image, outW, outH));
                frameCount = 1;
                update(progress, 0.95D, "cbtc.video.stage.encode");
            } else if (file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".gif")) {
                frameCount = transcodeGif(file, encoder, outW, outH, targetFps, progress, cancelled);
            } else {
                frameCount = transcodeMp4(file, encoder, videoSourceFps(info), outW, outH,
                        targetFps, maxSeconds, progress, cancelled);
            }
            encoder.finish();
            if (frameCount <= 0) {
                throw new IOException("no frames");
            }
        } catch (Throwable throwable) {
            try {
                encoder.finish();
            } catch (Throwable ignored) {
            }
            try {
                Files.deleteIfExists(output);
            } catch (IOException ignored) {
            }
            throw throwable;
        }
        long bytes = Files.size(output);
        String sha1 = sha1(output);
        return new Result(output, info.name(), outW, outH, targetFps,
                Math.max(1, frameCount), bytes, sha1, "mp4", true);
    }

    private static int transcodeMp4(Path file, AWTSequenceEncoder out, int sourceFps, int width, int height,
                                    int targetFps, int maxSeconds, Progress progress,
                                    BooleanSupplier cancelled) throws Exception {
        SeekableByteChannel channel = NIOUtils.readableChannel(file.toFile());
        try {
            AWTFrameGrab grab = AWTFrameGrab.createAWTFrameGrab(channel);
            DemuxerTrackMeta meta = grab.getVideoTrack() == null ? null : grab.getVideoTrack().getMeta();
            int totalFrames = meta == null ? 0 : meta.getTotalFrames();
            double totalSeconds = meta == null ? 0.0D : meta.getTotalDuration();
            int expected = totalFrames > 0 && totalSeconds > 0.05D
                    ? Math.max(1, (int) Math.min(maxSeconds, totalSeconds) * targetFps)
                    : 0;
            int count = 0;
            int index = 0;
            int lastTarget = -1;
            BufferedImage frame;
            while ((frame = grab.getFrame()) != null) {
                if (cancelled.getAsBoolean()) {
                    throw new IOException("cancelled");
                }
                double seconds = index / (double) sourceFps;
                if (seconds > maxSeconds) {
                    break;
                }
                int targetIndex = (int) Math.floor(seconds * targetFps);
                if (targetIndex > lastTarget) {
                    out.encodeImage(scale(frame, width, height));
                    count++;
                    lastTarget = targetIndex;
                    if (progress != null && count % 5 == 0) {
                        progress.update(expected > 0 ? Math.min(0.98D, count / (double) expected) : 0.5D,
                                "cbtc.video.stage.encode");
                    }
                }
                index++;
            }
            return count;
        } finally {
            channel.close();
        }
    }

    private static int transcodeGif(Path file, AWTSequenceEncoder out, int width, int height,
                                    int targetFps, Progress progress, BooleanSupplier cancelled)
            throws Exception {
        try (var input = ImageIO.createImageInputStream(file.toFile())) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new IOException("no gif reader");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, false, false);
                int total = Math.max(1, reader.getNumImages(true));
                int count = 0;
                int lastTarget = -1;
                for (int i = 0; i < total; i++) {
                    if (cancelled.getAsBoolean()) {
                        throw new IOException("cancelled");
                    }
                    BufferedImage frame = reader.read(i);
                    // 没有逐帧延迟时按 10 fps 估算时间轴
                    double seconds = i / 10.0D;
                    if (seconds > MAX_SECONDS) {
                        break;
                    }
                    int targetIndex = (int) Math.floor(seconds * targetFps);
                    if (targetIndex > lastTarget) {
                        out.encodeImage(scale(frame, width, height));
                        count++;
                        lastTarget = targetIndex;
                    }
                    if (progress != null && i % 10 == 0) {
                        progress.update(total > 0 ? Math.min(0.98D, i / (double) total) : 0.5D,
                                "cbtc.video.stage.encode");
                    }
                }
                return count;
            } finally {
                reader.dispose();
            }
        }
    }

    /** 原画直传：不重新编码，直接用原始文件，大小与原视频完全一致。 */
    public static Result original(Path file, SourceInfo info) throws Exception {
        long bytes = Files.size(file);
        String name = file.getFileName().toString();
        return new Result(file, info.name(), info.width(), info.height(), info.fps(),
                Math.max(1, info.frames()), bytes, sha1(file), extension(name), false);
    }

    private static String extension(String name) {
        int dot = name.lastIndexOf('.');
        if (dot <= 0 || dot + 1 >= name.length()) {
            return "mp4";
        }
        return name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static int videoSourceFps(SourceInfo info) {
        return Math.max(1, info.fps());
    }

    private static BufferedImage scale(BufferedImage source, int width, int height) {
        BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = result.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        graphics.drawImage(source, 0, 0, width, height, null);
        graphics.dispose();
        return result;
    }

    private static void update(Progress progress, double fraction, String stageKey) {
        if (progress != null) {
            progress.update(fraction, stageKey);
        }
    }

    public static long estimateBytes(SourceInfo info, int targetHeight, int targetFps) {
        int height = effectiveHeight(info, targetHeight);
        int width = effectiveWidth(info, targetHeight);
        double seconds = Math.min(info.seconds(), MAX_SECONDS);
        int frames = info.video() ? Math.max(1, (int) Math.floor(seconds * targetFps)) : 1;
        long perFrame = Math.max(1024L, (long) (width * (long) height * ESTIMATE_BYTES_PER_PIXEL));
        return perFrame * frames;
    }

    /** 实际输出宽度：按目标高度等比缩放，且不超过源尺寸。 */
    public static int effectiveWidth(SourceInfo info, int targetHeight) {
        return Math.max(8, (int) Math.round(effectiveHeight(info, targetHeight)
                * (info.width() / (double) info.height())));
    }

    /** 实际输出高度：不超过源高度（不做无用放大）。 */
    public static int effectiveHeight(SourceInfo info, int targetHeight) {
        return Math.max(2, Math.min(targetHeight, info.height()));
    }

    private static String sha1(Path file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-1");
        try (var input = Files.newInputStream(file)) {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = input.read(buffer)) >= 0) {
                digest.update(buffer, 0, read);
            }
        }
        StringBuilder builder = new StringBuilder();
        for (byte value : digest.digest()) {
            builder.append(Character.forDigit((value >> 4) & 0xF, 16));
            builder.append(Character.forDigit(value & 0xF, 16));
        }
        return builder.toString();
    }

    private static String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot <= 0 ? name : name.substring(0, dot);
    }
}
