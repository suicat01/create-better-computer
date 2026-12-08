package com.mcl.cbtc.client.media;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.sounds.AudioStream;

/**
 * 从 PCM 缓存文件的指定秒数开始，向 Minecraft 音效引擎提供音频数据。
 */
public final class PcmAudioStream implements AudioStream {
    private final RandomAccessFile file;
    private final AudioFormat format;
    private final long dataLength;
    private boolean closed;

    public PcmAudioStream(Path path, double startSeconds) throws IOException {
        this.file = new RandomAccessFile(path.toFile(), "r");
        int magic = file.readInt();
        int version = file.readInt();
        if (magic != ScreenAudioCache.MAGIC || version != ScreenAudioCache.VERSION) {
            file.close();
            throw new IOException("bad audio cache");
        }
        int sampleRate = file.readInt();
        int channels = Math.max(1, Math.min(8, file.readInt()));
        int bits = Math.max(8, Math.min(32, file.readInt()));
        boolean bigEndian = file.readInt() != 0;
        boolean signed = file.readInt() != 0;
        dataLength = file.readLong();
        // 文件头固定 40 字节，读取位置对齐到头部之后
        long frameSize = Math.max(1, channels * ((bits + 7) / 8));
        long startFrame = Math.max(0, Math.round(Math.max(0.0D, startSeconds) * sampleRate));
        long offset = ScreenAudioCache.HEADER_SIZE + startFrame * frameSize;
        if (offset >= ScreenAudioCache.HEADER_SIZE + dataLength) {
            offset = ScreenAudioCache.HEADER_SIZE + dataLength;
        }
        file.seek(offset);
        format = new AudioFormat(sampleRate, bits, channels, signed, bigEndian);
    }

    @Override
    public AudioFormat getFormat() {
        return format;
    }

    @Override
    public ByteBuffer read(int size) throws IOException {
        if (closed) {
            return ByteBuffer.allocateDirect(0);
        }
        int want = Math.max(1, size);
        byte[] data = new byte[want];
        int read = file.read(data);
        if (read <= 0) {
            return ByteBuffer.allocateDirect(0);
        }
        ByteBuffer buffer = ByteBuffer.allocateDirect(read);
        buffer.put(data, 0, read);
        buffer.flip();
        return buffer;
    }

    @Override
    public void close() throws IOException {
        closed = true;
        file.close();
    }
}
