package com.mcl.cbtc.network;

import com.mcl.cbtc.CreateBetterComputer;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** 服务端分片下发视频文件。失败时 last=true 且 failed=true。 */
public record ScreenVideoChunkPayload(UUID requestId, String sha1, String format, long totalBytes,
                                      int index, boolean last, boolean failed, String message,
                                      byte[] data) implements CustomPacketPayload {
    public static final int MAX_CHUNK = 64 * 1024;

    public static final Type<ScreenVideoChunkPayload> TYPE =
            new Type<>(CreateBetterComputer.asResource("screen_video_chunk"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ScreenVideoChunkPayload> STREAM_CODEC =
            StreamCodec.of((buf, payload) -> {
                buf.writeUUID(payload.requestId());
                buf.writeUtf(payload.sha1() == null ? "" : payload.sha1(), 64);
                buf.writeUtf(payload.format() == null ? "" : payload.format(), 8);
                buf.writeVarLong(payload.totalBytes());
                buf.writeVarInt(payload.index());
                buf.writeBoolean(payload.last());
                buf.writeBoolean(payload.failed());
                buf.writeUtf(payload.message() == null ? "" : payload.message(), 128);
                buf.writeByteArray(payload.data() == null ? new byte[0] : payload.data());
            }, buf -> new ScreenVideoChunkPayload(buf.readUUID(), buf.readUtf(64), buf.readUtf(8),
                    buf.readVarLong(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean(),
                    buf.readUtf(128), buf.readByteArray(MAX_CHUNK)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
