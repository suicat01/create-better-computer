package com.mcl.cbtc.network;

import com.mcl.cbtc.CreateBetterComputer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** 上传最终结果；message 是语言键，成功时用固定成功键。 */
public record ScreenVideoUploadResultPayload(BlockPos pos, boolean ok, String message)
        implements CustomPacketPayload {
    public static final Type<ScreenVideoUploadResultPayload> TYPE =
            new Type<>(CreateBetterComputer.asResource("screen_video_upload_result"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ScreenVideoUploadResultPayload> STREAM_CODEC =
            StreamCodec.of((buf, payload) -> {
                BlockPos.STREAM_CODEC.encode(buf, payload.pos());
                buf.writeBoolean(payload.ok());
                buf.writeUtf(payload.message() == null ? "" : payload.message(), 128);
            }, buf -> new ScreenVideoUploadResultPayload(BlockPos.STREAM_CODEC.decode(buf),
                    buf.readBoolean(), buf.readUtf(128)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
