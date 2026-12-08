package com.mcl.cbtc.network;

import com.mcl.cbtc.CreateBetterComputer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * 客户端 → 服务端：位置编辑器点"完成"时，把这次修改直接套到屏幕上已经显示的元素。
 * <p>
 * 正常流程要等程序再次执行对应积木才会更新画面；但玩家在编辑器里调位置 / 图层 /
 * 颜色时希望立刻看到效果，所以这里单独补一次更新（元素不存在时什么也不做）。
 */
public record ScreenPreviewPayload(BlockPos computerPos, boolean text, String number, String screenId,
                                   String transform, String color, boolean outline,
                                   String outlineColor, int size) implements CustomPacketPayload {
    public static final Type<ScreenPreviewPayload> TYPE =
            new Type<>(CreateBetterComputer.asResource("screen_preview"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ScreenPreviewPayload> STREAM_CODEC =
            StreamCodec.of((buf, payload) -> {
                BlockPos.STREAM_CODEC.encode(buf, payload.computerPos());
                buf.writeBoolean(payload.text());
                String number = payload.number() == null ? "" : payload.number();
                buf.writeUtf(number.length() > 64 ? number.substring(0, 64) : number, 64);
                buf.writeUtf(payload.screenId() == null ? "" : payload.screenId(), 64);
                buf.writeUtf(payload.transform() == null ? "" : payload.transform(), 256);
                buf.writeUtf(payload.color() == null ? "" : payload.color(), 16);
                buf.writeBoolean(payload.outline());
                buf.writeUtf(payload.outlineColor() == null ? "" : payload.outlineColor(), 16);
                buf.writeVarInt(payload.size());
            }, buf -> new ScreenPreviewPayload(BlockPos.STREAM_CODEC.decode(buf), buf.readBoolean(),
                    buf.readUtf(64), buf.readUtf(64), buf.readUtf(256), buf.readUtf(16),
                    buf.readBoolean(), buf.readUtf(16), buf.readVarInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
