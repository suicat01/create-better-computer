package com.mcl.cbtc.network;

import com.mcl.cbtc.CreateBetterComputer;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * 客户端请求一段硬盘视频的原始文件，用于屏幕播放或在编辑器里预览。
 * <p>
 * anchor 是电脑或屏幕的坐标；服务端据此确认玩家确实在这台设备旁、且该视频能播放。
 */
public record ScreenVideoRequestPayload(UUID requestId, BlockPos anchor, String diskId,
                                       String videoId, String format) implements CustomPacketPayload {
    public static final Type<ScreenVideoRequestPayload> TYPE =
            new Type<>(CreateBetterComputer.asResource("screen_video_request"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ScreenVideoRequestPayload> STREAM_CODEC =
            StreamCodec.of((buf, payload) -> {
                buf.writeUUID(payload.requestId());
                BlockPos.STREAM_CODEC.encode(buf, payload.anchor());
                buf.writeUtf(payload.diskId() == null ? "" : payload.diskId(), 64);
                buf.writeUtf(payload.videoId() == null ? "" : payload.videoId(), 64);
                buf.writeUtf(payload.format() == null ? "" : payload.format(), 8);
            }, buf -> new ScreenVideoRequestPayload(buf.readUUID(), BlockPos.STREAM_CODEC.decode(buf),
                    buf.readUtf(64), buf.readUtf(64), buf.readUtf(8)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
