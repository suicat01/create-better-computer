package com.mcl.cbtc.client.media;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import org.bytedeco.ffmpeg.global.avutil;
import org.bytedeco.javacv.FFmpegFrameGrabber;
import org.bytedeco.javacv.Frame;
import org.bytedeco.javacv.Java2DFrameConverter;

/**
 * 原生 FFmpeg 解码源（JavaCV 绑定）。
 * <p>
 * jcodec 是纯 Java 软解，720p 一帧要十几毫秒；FFmpeg 原生解码通常不到 1ms，
 * 1080p/4K 也能轻松跟上播放帧率。解码结果仍然转成 BufferedImage，
 * 交给现有的缩放 / 帧混合 / 纹理上传链路，行为与 jcodec 路径一致。
 * <p>
 * 原生库只打包了 Windows x64；其他平台加载失败时由调用方回退到 jcodec。
 */
final class FfmpegVideoSource implements AutoCloseable {
    static {
        // JavaCPP 会把 dll 解压到缓存目录；默认系统 Temp 在部分环境不可写
        if (System.getProperty("org.bytedeco.javacpp.cachedir") == null) {
            try {
                System.setProperty("org.bytedeco.javacpp.cachedir",
                        Minecraft.getInstance().gameDirectory.toPath().resolve("cbtc_native").toString());
            } catch (Throwable ignored) {
            }
        }
        try {
            // 默认 FFmpeg 会把输入信息打到 stderr，游戏日志里没必要保留
            avutil.av_log_set_level(avutil.AV_LOG_ERROR);
        } catch (Throwable ignored) {
        }
    }

    private final Path file;
    private FFmpegFrameGrabber grabber;
    private Java2DFrameConverter converter;
    /** seek 时已经解到目标帧，先存下来给下一次 next() 返回。 */
    private BufferedImage pending;

    FfmpegVideoSource(Path file) throws Exception {
        this.file = file;
        open();
    }

    private void open() throws Exception {
        grabber = new FFmpegFrameGrabber(file.toFile());
        grabber.setVideoOption("threads", "0");
        grabber.setPixelFormat(avutil.AV_PIX_FMT_BGR24);
        grabber.start();
        converter = new Java2DFrameConverter();
    }

    /**
     * 跳到指定帧；下一次 {@link #next()} 返回该帧。
     * <p>
     * FFmpeg 的关键帧定位只会跳到目标之前的关键帧（实测 6000 会落在 5989），
     * 必须继续解到目标帧，否则缓存里的帧号和实际画面会错位。
     */
    void seek(int frame) throws Exception {
        pending = null;
        int target = Math.max(0, frame);
        grabber.setFrameNumber(target);
        Frame decoded;
        do {
            decoded = grabber.grabImage();
            if (decoded == null) {
                return;
            }
        } while (grabber.getFrameNumber() < target);
        pending = converter.convert(decoded);
    }

    /** 顺序读取下一帧；文件结束时返回 null。 */
    BufferedImage next() throws Exception {
        if (pending != null) {
            BufferedImage image = pending;
            pending = null;
            return image;
        }
        Frame frame = grabber.grabImage();
        if (frame == null) {
            return null;
        }
        return converter.convert(frame);
    }

    @Override
    public void close() {
        try {
            if (grabber != null) {
                grabber.close();
            }
        } catch (Throwable ignored) {
        }
        try {
            if (converter != null) {
                converter.close();
            }
        } catch (Throwable ignored) {
        }
        grabber = null;
        converter = null;
    }
}
