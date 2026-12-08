package com.mcl.cbtc.network;

import com.mcl.cbtc.CreateBetterComputer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** 客户端打开硬盘视频界面时，请求当前电脑硬盘里的视频清单。 */
public record HardDriveVideoListRequestPayload(BlockPos pos) implements CustomPacketPayload {
    public static final Type<HardDriveVideoListRequestPayload> TYPE =
            new Type<>(CreateBetterComputer.asResource("hard_drive_video_list_request"));

    public static final StreamCodec<RegistryFriendlyByteBuf, HardDriveVideoListRequestPayload> STREAM_CODEC =
            StreamCodec.of((buf, payload) -> BlockPos.STREAM_CODEC.encode(buf, payload.pos()),
                    buf -> new HardDriveVideoListRequestPayload(BlockPos.STREAM_CODEC.decode(buf)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
