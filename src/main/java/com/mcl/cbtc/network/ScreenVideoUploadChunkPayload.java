package com.mcl.cbtc.network;

import com.mcl.cbtc.CreateBetterComputer;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** 上传分片；单包体建议 24 KiB，index 必须严格递增。 */
public record ScreenVideoUploadChunkPayload(UUID uploadId, int index, byte[] data)
        implements CustomPacketPayload {
    public static final int MAX_CHUNK = 24 * 1024;
    public static final Type<ScreenVideoUploadChunkPayload> TYPE =
            new Type<>(CreateBetterComputer.asResource("screen_video_upload_chunk"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ScreenVideoUploadChunkPayload> STREAM_CODEC =
            StreamCodec.of((buf, payload) -> {
                buf.writeUUID(payload.uploadId());
                buf.writeVarInt(payload.index());
                buf.writeByteArray(payload.data());
            }, buf -> new ScreenVideoUploadChunkPayload(buf.readUUID(), buf.readVarInt(),
                    buf.readByteArray(MAX_CHUNK)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
