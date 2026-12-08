package com.mcl.cbtc.network;

import com.mcl.cbtc.CreateBetterComputer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * 服务端 → 客户端：旅行者摄像头的世界位姿。
 * <p>
 * 物理结构里的镜头位置由服务端的结构姿态决定，客户端自己推算不一定可靠，
 * 所以直接下发投影后的世界眼位、朝向和视场角，客户端按这份数据渲染实时画面。
 */
public record CameraPosePayload(String dimension, BlockPos pos, double x, double y, double z,
                                float yaw, float pitch, int fov) implements CustomPacketPayload {
    public static final Type<CameraPosePayload> TYPE =
            new Type<>(CreateBetterComputer.asResource("camera_pose"));

    public static final StreamCodec<RegistryFriendlyByteBuf, CameraPosePayload> STREAM_CODEC =
            StreamCodec.of((buf, payload) -> {
                        buf.writeUtf(payload.dimension() == null ? "" : payload.dimension(), 128);
                        BlockPos.STREAM_CODEC.encode(buf, payload.pos());
                        buf.writeDouble(payload.x());
                        buf.writeDouble(payload.y());
                        buf.writeDouble(payload.z());
                        buf.writeFloat(payload.yaw());
                        buf.writeFloat(payload.pitch());
                        buf.writeVarInt(payload.fov());
                    },
                    buf -> new CameraPosePayload(buf.readUtf(128), BlockPos.STREAM_CODEC.decode(buf),
                            buf.readDouble(), buf.readDouble(), buf.readDouble(),
                            buf.readFloat(), buf.readFloat(), buf.readVarInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
