package com.mcl.cbtc.client.media;

import com.mcl.cbtc.CreateBetterComputer;
import com.mcl.cbtc.media.ScreenMediaView;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import org.jcodec.codecs.aac.AACDecoder;
import org.jcodec.common.AudioFormat;
import org.jcodec.common.DemuxerTrack;
import org.jcodec.common.io.NIOUtils;
import org.jcodec.common.io.SeekableByteChannel;
import org.jcodec.common.model.AudioBuffer;
import org.jcodec.common.model.Packet;
import org.jcodec.containers.mp4.demuxer.MP4Demuxer;

/**
 * 视频音轨缓存。
 * <p>
 * 原画直传的 MP4 通常带 AAC 音轨；这里用 jcodec 把音轨解码成原始 PCM，
 * 存成带文件头的 {@code .pcm} 交给客户端音效引擎按播放进度读取。
 * 转码生成的 MP4 没有音轨，会留下一个 {@code .none} 标记，避免反复尝试。
 */
public final class ScreenAudioCache {
    public static final int HEADER_SIZE = 40;
    public static final int MAGIC = 0x43425441;
    public static final int VERSION = 1;
    /** 单个视频最多缓存 64MB PCM，避免超长视频把客户端磁盘占满。 */
    private static final long MAX_PCM_BYTES = 64L * 1024L * 1024L;

    private static final Set<String> RUNNING = ConcurrentHashMap.newKeySet();
    private static final Set<String> NO_AUDIO = ConcurrentHashMap.newKeySet();
    private static final Map<String, Long> LAST_TRY = new ConcurrentHashMap<>();

    private ScreenAudioCache() {
    }

    public static Path ready(ScreenMediaView media) {
        Path file = pcmPath(media);
        return Files.isRegularFile(file) ? file : null;
    }

    public static void ensure(ScreenMediaView media) {
        if (media == null || "cbs".equalsIgnoreCase(media.format())
                || "gif".equalsIgnoreCase(media.format())
                || "png".equalsIgnoreCase(media.format())
                || "jpg".equalsIgnoreCase(media.format())
                || "jpeg".equalsIgnoreCase(media.format())) {
            return;
        }
        Path video = RemoteVideoCache.file(media.sha1(), media.videoId(), media.format());
        if (video == null) {
            return;
        }
        String key = key(media);
        if (NO_AUDIO.contains(key) || Files.isRegularFile(pcmPath(media))
                || Files.isRegularFile(noAudioPath(media))) {
            return;
        }
        if (RUNNING.contains(key)) {
            return;
        }
        long now = System.currentTimeMillis();
        Long last = LAST_TRY.get(key);
        if (last != null && now - last < 5000L) {
            return;
        }
        LAST_TRY.put(key, now);
        RUNNING.add(key);
        Thread worker = new Thread(() -> {
            try {
                boolean ok = decode(media, video, pcmPath(media), noAudioPath(media));
                if (!ok) {
                    NO_AUDIO.add(key);
                }
            } catch (Throwable throwable) {
                NO_AUDIO.add(key);
                CreateBetterComputer.LOGGER.debug("[CB屏幕] 音轨解码失败：{}", throwable.toString());
            } finally {
                RUNNING.remove(key);
            }
        }, "cbtc-screen-audio-" + Integer.toHexString(key.hashCode()));
        worker.setDaemon(true);
        worker.start();
    }

    private static boolean decode(ScreenMediaView media, Path video, Path target, Path none) {
        SeekableByteChannel channel = null;
        RandomAccessFile out = null;
        try {
            channel = NIOUtils.readableChannel(video.toFile());
            MP4Demuxer demuxer = MP4Demuxer.createMP4Demuxer(channel);
            List<DemuxerTrack> audioTracks = demuxer.getAudioTracks();
            if (audioTracks.isEmpty()) {
                markNone(none);
                return false;
            }
            DemuxerTrack track = audioTracks.get(0);
            ByteBuffer codecPrivate = track.getMeta().getCodecPrivate();
            if (codecPrivate == null) {
                markNone(none);
                return false;
            }
            AACDecoder decoder = new AACDecoder(codecPrivate);
            ByteBuffer scratch = ByteBuffer.allocate(1024 * 1024);
            Files.createDirectories(target.getParent());
            Path temp = target.resolveSibling(target.getFileName() + ".part");
            out = new RandomAccessFile(temp.toFile(), "rw");
            out.write(new byte[HEADER_SIZE]);
            out.seek(HEADER_SIZE);
            AudioFormat format = null;
            long written = 0;
            Packet packet;
            while ((packet = track.nextFrame()) != null) {
                AudioBuffer buffer;
                try {
                    buffer = decoder.decodeFrame(packet.getData(), scratch);
                } catch (Exception exception) {
                    break;
                }
                if (buffer == null || buffer.getData() == null) {
                    continue;
                }
                if (format == null) {
                    format = buffer.getFormat();
                }
                ByteBuffer data = buffer.getData();
                int limit = data.remaining();
                if (limit <= 0 && data.limit() > 0) {
                    data = data.duplicate();
                    data.position(0);
                    limit = data.limit();
                }
                if (limit <= 0) {
                    continue;
                }
                byte[] bytes = new byte[limit];
                data.duplicate().get(bytes);
                out.write(bytes);
                written += limit;
                if (written >= MAX_PCM_BYTES) {
                    break;
                }
            }
            if (format == null || written <= 0) {
                markNone(none);
                closeQuietly(out);
                out = null;
                Files.deleteIfExists(temp);
                return false;
            }
            out.seek(0);
            out.writeInt(MAGIC);
            out.writeInt(VERSION);
            out.writeInt(format.getSampleRate());
            out.writeInt(format.getChannels());
            out.writeInt(format.getSampleSizeInBits());
            out.writeInt(format.isBigEndian() ? 1 : 0);
            out.writeInt(format.isSigned() ? 1 : 0);
            out.writeLong(written);
            out.setLength(HEADER_SIZE + written);
            out.close();
            out = null;
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (Throwable throwable) {
            markNone(none);
            return false;
        } finally {
            closeQuietly(out);
            if (channel != null) {
                try {
                    channel.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    private static void markNone(Path none) {
        try {
            Files.createDirectories(none.getParent());
            Files.write(none, new byte[0]);
        } catch (IOException ignored) {
        }
    }

    private static void closeQuietly(RandomAccessFile file) {
        if (file != null) {
            try {
                file.close();
            } catch (IOException ignored) {
            }
        }
    }

    private static String key(ScreenMediaView media) {
        String base = media.sha1() == null || media.sha1().isBlank()
                ? media.videoId() : media.sha1();
        return base.replaceAll("[^0-9a-zA-Z_-]", "_") + "." + media.format();
    }

    private static Path pcmPath(ScreenMediaView media) {
        return directory().resolve(key(media) + ".pcm");
    }

    private static Path noAudioPath(ScreenMediaView media) {
        return directory().resolve(key(media) + ".none");
    }

    private static Path directory() {
        return Minecraft.getInstance().gameDirectory.toPath()
                .resolve("cbtc_screen_cache").resolve("audio");
    }
}
