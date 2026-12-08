package com.mcl.cbtc.network;

import com.mcl.cbtc.CreateBetterComputer;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * 显示设备清单。screenWidth/screenHeight 是 CB 屏幕组的方块格数，其它显示设备为 0。
 */
public record DisplayDevicesPayload(BlockPos pos, List<Entry> devices) implements CustomPacketPayload {
    public record Entry(String id, String name, int maxLines, int screenWidth, int screenHeight) {
        public boolean isScreen() {
            return screenWidth > 0 && screenHeight > 0;
        }
    }

    public static final Type<DisplayDevicesPayload> TYPE = new Type<>(CreateBetterComputer.asResource("display_devices"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DisplayDevicesPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                BlockPos.STREAM_CODEC.encode(buf, payload.pos());
                buf.writeVarInt(payload.devices().size());
                for (Entry entry : payload.devices()) {
                    buf.writeUtf(entry.id(), 64);
                    buf.writeUtf(entry.name(), 64);
                    buf.writeVarInt(entry.maxLines());
                    buf.writeVarInt(entry.screenWidth());
                    buf.writeVarInt(entry.screenHeight());
                }
            },
            buf -> {
                BlockPos pos = BlockPos.STREAM_CODEC.decode(buf);
                int size = buf.readVarInt();
                java.util.List<Entry> entries = new java.util.ArrayList<>(size);
                for (int i = 0; i < size; i++) {
                    entries.add(new Entry(buf.readUtf(64), buf.readUtf(64), buf.readVarInt(),
                            buf.readVarInt(), buf.readVarInt()));
                }
                return new DisplayDevicesPayload(pos, entries);
            });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
