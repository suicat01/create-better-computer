package com.mcl.cbtc.network;

import com.mcl.cbtc.CreateBetterComputer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * 开始上传一个视频文件。
 * <p>
 * format 为 cbs 表示转码后的帧包，为 mp4/gif/png/... 表示原画直传。
 * 服务端不信任这里的大小/哈希，只把它们当作本次传输的预期值，完成时重新校验。
 * 硬盘身份由服务端从电脑拓展器里读取，不从包内接收。
 */
public record ScreenVideoUploadStartPayload(BlockPos pos, String name, int width, int height,
                                            int fps, int frames, long bytes, String sha1,
                                            String format) implements CustomPacketPayload {
    public static final Type<ScreenVideoUploadStartPayload> TYPE =
            new Type<>(CreateBetterComputer.asResource("screen_video_upload_start"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ScreenVideoUploadStartPayload> STREAM_CODEC =
            StreamCodec.of((buf, payload) -> {
                BlockPos.STREAM_CODEC.encode(buf, payload.pos());
                buf.writeUtf(payload.name(), 128);
                buf.writeVarInt(payload.width());
                buf.writeVarInt(payload.height());
                buf.writeVarInt(payload.fps());
                buf.writeVarInt(payload.frames());
                buf.writeVarLong(payload.bytes());
                buf.writeUtf(payload.sha1() == null ? "" : payload.sha1(), 40);
                buf.writeUtf(payload.format() == null ? "cbs" : payload.format(), 8);
            }, buf -> new ScreenVideoUploadStartPayload(BlockPos.STREAM_CODEC.decode(buf),
                    buf.readUtf(128), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                    buf.readVarInt(), buf.readVarLong(), buf.readUtf(40), buf.readUtf(8)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
