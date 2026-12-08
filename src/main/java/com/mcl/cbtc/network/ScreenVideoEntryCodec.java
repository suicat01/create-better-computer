package com.mcl.cbtc.network;

import com.mcl.cbtc.media.ScreenVideoEntry;
import net.minecraft.network.FriendlyByteBuf;

/** 视频元数据的网络编解码，列表与上传完成包共用。 */
final class ScreenVideoEntryCodec {
    private ScreenVideoEntryCodec() {
    }

    static void write(FriendlyByteBuf buf, ScreenVideoEntry entry) {
        buf.writeUtf(entry.id(), 64);
        buf.writeUtf(entry.name(), 128);
        buf.writeVarInt(entry.width());
        buf.writeVarInt(entry.height());
        buf.writeVarInt(entry.fps());
        buf.writeVarInt(entry.frames());
        buf.writeVarLong(entry.bytes());
        buf.writeUtf(entry.sha1(), 40);
        buf.writeUtf(entry.normalizedFormat(), 8);
    }

    static ScreenVideoEntry read(FriendlyByteBuf buf) {
        return new ScreenVideoEntry(buf.readUtf(64), buf.readUtf(128),
                buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                buf.readVarLong(), buf.readUtf(40), buf.readUtf(8));
    }
}
