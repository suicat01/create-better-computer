package com.mcl.cbtc.network;

import com.mcl.cbtc.CreateBetterComputer;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** 服务端允许开始上传时返回 uploadId；error 非空表示拒绝。 */
public record ScreenVideoUploadReadyPayload(BlockPos pos, UUID uploadId, String error)
        implements CustomPacketPayload {
    public static final Type<ScreenVideoUploadReadyPayload> TYPE =
            new Type<>(CreateBetterComputer.asResource("screen_video_upload_ready"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ScreenVideoUploadReadyPayload> STREAM_CODEC =
            StreamCodec.of((buf, payload) -> {
                BlockPos.STREAM_CODEC.encode(buf, payload.pos());
                boolean ok = payload.uploadId() != null;
                buf.writeBoolean(ok);
                if (ok) {
                    buf.writeUUID(payload.uploadId());
                }
                buf.writeUtf(payload.error() == null ? "" : payload.error(), 128);
            }, buf -> {
                BlockPos pos = BlockPos.STREAM_CODEC.decode(buf);
                UUID id = buf.readBoolean() ? buf.readUUID() : null;
                return new ScreenVideoUploadReadyPayload(pos, id, buf.readUtf(128));
            });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
