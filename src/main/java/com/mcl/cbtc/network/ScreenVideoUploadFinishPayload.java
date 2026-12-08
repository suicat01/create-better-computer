package com.mcl.cbtc.network;

import com.mcl.cbtc.CreateBetterComputer;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** 分片发完后请求校验并落盘。 */
public record ScreenVideoUploadFinishPayload(UUID uploadId) implements CustomPacketPayload {
    public static final Type<ScreenVideoUploadFinishPayload> TYPE =
            new Type<>(CreateBetterComputer.asResource("screen_video_upload_finish"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ScreenVideoUploadFinishPayload> STREAM_CODEC =
            StreamCodec.of((buf, payload) -> buf.writeUUID(payload.uploadId()),
                    buf -> new ScreenVideoUploadFinishPayload(buf.readUUID()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
