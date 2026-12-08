package com.mcl.cbtc.client.media;

import com.mcl.cbtc.network.ScreenVideoUploadChunkPayload;
import com.mcl.cbtc.network.ScreenVideoUploadFinishPayload;
import com.mcl.cbtc.network.ScreenVideoUploadStartPayload;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

/**
 * 客户端视频上传器。
 * <p>
 * 界面转码出 .cbs 后调用 {@link #begin}，服务端回 uploadId 后由 tick 驱动读取分片；
 * 每刻只发两片，避免一次灌满连接把游戏卡住。上传结束时发送完成包，
 * 由服务端校验 SHA-1 并落盘。
 */
@EventBusSubscriber(modid = "cbtc", value = Dist.CLIENT)
public final class VideoUploader {
    /** 每刻发送的分片数。 */
    private static final int CHUNKS_PER_TICK = 2;

    public interface Listener {
        void onUploadStarted(int totalChunks);

        void onUploadProgress(int sentChunks, int totalChunks);

        void onUploadResult(boolean ok, String message);
    }

    @Nullable
    private static Session session;

    private VideoUploader() {
    }

    /** 开始上传一个已经转码好的文件。 */
    public static void begin(BlockPos pos, VideoTranscoder.Result result, Listener listener) {
        cancel();
        session = new Session(pos, result, listener);
        // 文件名会写进 UTF 字段，先截短，避免超长名字让发包失败
        String name = result.name() == null ? "video" : result.name();
        if (name.length() > 64) {
            name = name.substring(0, 64);
        }
        PacketDistributor.sendToServer(new ScreenVideoUploadStartPayload(pos, name,
                result.width(), result.height(), result.fps(), result.frames(),
                result.bytes(), result.sha1(), result.format()));
    }

    /** 服务端同意上传（uploadId 非空）或拒绝（error 非空）。 */
    public static void acceptReady(@Nullable UUID uploadId, String error) {
        Session current = session;
        if (current == null) {
            return;
        }
        if (uploadId == null) {
            finish(current, false, error == null || error.isEmpty() ? "cbtc.video.error.io" : error);
            return;
        }
        try {
            current.input = new BufferedInputStream(Files.newInputStream(current.result.file()), 64 * 1024);
            current.uploadId = uploadId;
            current.totalChunks = (int) ((current.result.bytes() + ScreenVideoUploadChunkPayload.MAX_CHUNK - 1)
                    / ScreenVideoUploadChunkPayload.MAX_CHUNK);
            current.listener.onUploadStarted(current.totalChunks);
        } catch (IOException exception) {
            finish(current, false, "cbtc.video.error.io");
        }
    }

    /** 服务端返回的最终结果。 */
    public static void acceptResult(boolean ok, String message) {
        Session current = session;
        if (current == null) {
            return;
        }
        finish(current, ok, message);
    }

    /** 取消当前上传；服务端会因数据不完整丢弃半截文件。 */
    public static void cancel() {
        Session current = session;
        if (current == null) {
            return;
        }
        session = null;
        closeQuietly(current);
        if (current.uploadId != null) {
            PacketDistributor.sendToServer(new ScreenVideoUploadFinishPayload(current.uploadId));
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Session current = session;
        if (current == null) {
            return;
        }
        // 界面被关掉后立即停手，避免继续占着连接
        if (Minecraft.getInstance().screen == null) {
            cancel();
            return;
        }
        if (current.uploadId == null || current.input == null) {
            return;
        }
        for (int i = 0; i < CHUNKS_PER_TICK && current.sentChunks < current.totalChunks; i++) {
            byte[] chunk = readChunk(current.input, ScreenVideoUploadChunkPayload.MAX_CHUNK);
            if (chunk == null) {
                finish(current, false, "cbtc.video.error.io");
                return;
            }
            PacketDistributor.sendToServer(new ScreenVideoUploadChunkPayload(current.uploadId,
                    current.sentChunks, chunk));
            current.sentChunks++;
            current.sentBytes += chunk.length;
        }
        current.listener.onUploadProgress(current.sentChunks, current.totalChunks);
        if (current.sentChunks >= current.totalChunks) {
            PacketDistributor.sendToServer(new ScreenVideoUploadFinishPayload(current.uploadId));
            closeQuietly(current);
        }
    }

    /** 读满一个分片；文件提前结束时返回剩余部分，读不到内容返回 null。 */
    @Nullable
    private static byte[] readChunk(InputStream input, int size) {
        byte[] buffer = new byte[size];
        int read = 0;
        try {
            while (read < size) {
                int count = input.read(buffer, read, size - read);
                if (count < 0) {
                    break;
                }
                read += count;
            }
        } catch (IOException exception) {
            return null;
        }
        if (read <= 0) {
            return null;
        }
        if (read == size) {
            return buffer;
        }
        byte[] exact = new byte[read];
        System.arraycopy(buffer, 0, exact, 0, read);
        return exact;
    }

    private static void finish(Session current, boolean ok, String message) {
        if (session != current) {
            return;
        }
        session = null;
        closeQuietly(current);
        current.listener.onUploadResult(ok, message == null ? "" : message);
    }

    private static void closeQuietly(Session current) {
        if (current.input != null) {
            try {
                current.input.close();
            } catch (IOException ignored) {
            }
            current.input = null;
        }
    }

    private static final class Session {
        final BlockPos pos;
        final VideoTranscoder.Result result;
        final Listener listener;
        @Nullable
        UUID uploadId;
        @Nullable
        InputStream input;
        int totalChunks;
        int sentChunks;
        long sentBytes;

        Session(BlockPos pos, VideoTranscoder.Result result, Listener listener) {
            this.pos = pos;
            this.result = result;
            this.listener = listener;
        }
    }
}
