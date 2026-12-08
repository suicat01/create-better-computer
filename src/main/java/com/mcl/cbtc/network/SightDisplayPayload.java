package com.mcl.cbtc.network;

import com.mcl.cbtc.CreateBetterComputer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * 服务端 → 客户端：把一条 CB 屏幕文本同步到瞄准组件的取景器 HUD。
 * <p>
 * 字段与 CB 屏幕的文本完全一致（编号、位置、颜色、描边、字号），
 * 客户端按同样的位置 / 旋转 / 缩放规则画在玩家视口上。
 */
public record SightDisplayPayload(String sightId, String number, String transform,
                                  String color, boolean outline, String outlineColor,
                                  int size, String text) implements CustomPacketPayload {
    public static final Type<SightDisplayPayload> TYPE =
            new Type<>(CreateBetterComputer.asResource("sight_display"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SightDisplayPayload> STREAM_CODEC =
            StreamCodec.of((buf, payload) -> {
                buf.writeUtf(payload.sightId() == null ? "" : payload.sightId(), 128);
                buf.writeUtf(payload.number() == null ? "" : payload.number(), 64);
                buf.writeUtf(payload.transform() == null ? "" : payload.transform(), 256);
                buf.writeUtf(payload.color() == null ? "" : payload.color(), 32);
                buf.writeBoolean(payload.outline());
                buf.writeUtf(payload.outlineColor() == null ? "" : payload.outlineColor(), 32);
                buf.writeVarInt(payload.size());
                buf.writeUtf(payload.text() == null ? "" : payload.text(), 256);
            }, buf -> new SightDisplayPayload(buf.readUtf(128), buf.readUtf(64), buf.readUtf(256),
                    buf.readUtf(32), buf.readBoolean(), buf.readUtf(32), buf.readVarInt(),
                    buf.readUtf(256)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
