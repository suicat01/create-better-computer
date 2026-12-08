package com.mcl.cbtc.network;

import com.mcl.cbtc.CreateBetterComputer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** 服务端 → 客户端：清空某件瞄准组件 HUD 上的全部媒体与文字（关机 / 重启 / 拆除时发送）。 */
public record SightClearPayload(String sightId) implements CustomPacketPayload {
    public static final Type<SightClearPayload> TYPE =
            new Type<>(CreateBetterComputer.asResource("sight_clear"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SightClearPayload> STREAM_CODEC =
            StreamCodec.of((buf, payload) -> buf.writeUtf(payload.sightId() == null ? "" : payload.sightId(), 128),
                    buf -> new SightClearPayload(buf.readUtf(128)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
