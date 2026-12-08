package com.mcl.cbtc.network;

import com.mcl.cbtc.CreateBetterComputer;
import com.mcl.cbtc.media.ScreenVideoEntry;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** 服务端下发当前硬盘的视频清单；error 非空时表示硬盘缺失或不可用。 */
public record HardDriveVideoListPayload(BlockPos pos, String diskId, List<ScreenVideoEntry> entries,
                                        String error) implements CustomPacketPayload {
    public static final Type<HardDriveVideoListPayload> TYPE =
            new Type<>(CreateBetterComputer.asResource("hard_drive_video_list"));

    public static final StreamCodec<RegistryFriendlyByteBuf, HardDriveVideoListPayload> STREAM_CODEC =
            StreamCodec.of((buf, payload) -> {
                BlockPos.STREAM_CODEC.encode(buf, payload.pos());
                buf.writeUtf(payload.diskId() == null ? "" : payload.diskId(), 64);
                buf.writeUtf(payload.error() == null ? "" : payload.error(), 128);
                buf.writeVarInt(payload.entries().size());
                for (ScreenVideoEntry entry : payload.entries()) {
                    ScreenVideoEntryCodec.write(buf, entry);
                }
            }, buf -> {
                BlockPos pos = BlockPos.STREAM_CODEC.decode(buf);
                String diskId = buf.readUtf(64);
                String error = buf.readUtf(128);
                int count = buf.readVarInt();
                List<ScreenVideoEntry> entries = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    entries.add(ScreenVideoEntryCodec.read(buf));
                }
                return new HardDriveVideoListPayload(pos, diskId, entries, error);
            });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
