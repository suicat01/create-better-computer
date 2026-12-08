package com.mcl.cbtc.network;

import com.mcl.cbtc.CreateBetterComputer;
import com.mcl.cbtc.media.ScreenMediaView;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * 屏幕组当前的媒体列表。服务端在媒体变化时、以及播放期间定期下发，
 * 客户端据此渲染视频并把播放进度外推到当前刻。
 */
public record ScreenMediaSyncPayload(String dimension, BlockPos master, List<BlockPos> members, int width,
                                     int height, Direction facing, long gameTime,
                                     List<ScreenMediaView> media,
                                     List<com.mcl.cbtc.media.ScreenTextView> texts)
        implements CustomPacketPayload {
    public static final Type<ScreenMediaSyncPayload> TYPE =
            new Type<>(CreateBetterComputer.asResource("screen_media_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ScreenMediaSyncPayload> STREAM_CODEC =
            StreamCodec.of((buf, payload) -> {
                buf.writeUtf(payload.dimension() == null ? "" : payload.dimension(), 128);
                BlockPos.STREAM_CODEC.encode(buf, payload.master());
                buf.writeVarInt(payload.members().size());
                for (BlockPos pos : payload.members()) {
                    BlockPos.STREAM_CODEC.encode(buf, pos);
                }
                buf.writeVarInt(payload.width());
                buf.writeVarInt(payload.height());
                buf.writeEnum(payload.facing());
                buf.writeVarLong(payload.gameTime());
                buf.writeVarInt(payload.media().size());
                for (ScreenMediaView media : payload.media()) {
                    buf.writeUtf(media.number() == null ? "" : media.number(), 64);
                    buf.writeUtf(media.videoId() == null ? "" : media.videoId(), 64);
                    buf.writeUtf(media.diskId() == null ? "" : media.diskId(), 64);
                    buf.writeUtf(media.name() == null ? "" : media.name(), 128);
                    buf.writeUtf(media.format() == null ? "" : media.format(), 8);
                    buf.writeUtf(media.sha1() == null ? "" : media.sha1(), 64);
                    buf.writeVarInt(media.width());
                    buf.writeVarInt(media.height());
                    buf.writeVarInt(media.fps());
                    buf.writeVarInt(media.frames());
                    buf.writeDouble(media.centerX());
                    buf.writeDouble(media.centerY());
                    buf.writeDouble(media.rotation());
                    buf.writeDouble(media.scale());
                    buf.writeVarInt(media.layer());
                    buf.writeBoolean(media.forceFill());
                    buf.writeUtf(media.audioDevice() == null ? "" : media.audioDevice(), 64);
                    buf.writeDouble(media.audioX());
                    buf.writeDouble(media.audioY());
                    buf.writeDouble(media.audioZ());
                    buf.writeVarInt(media.audioRange());
                    buf.writeDouble(media.audioVolume());
                    buf.writeDouble(media.playbackSpeed());
                    buf.writeBoolean(media.playing());
                    buf.writeDouble(media.position());
                    buf.writeBoolean(media.finished());
                    buf.writeBoolean(media.hidden());
                    buf.writeUtf(media.sourceNumber() == null ? "" : media.sourceNumber(), 64);
                }
                buf.writeVarInt(payload.texts().size());
                for (com.mcl.cbtc.media.ScreenTextView text : payload.texts()) {
                    buf.writeUtf(text.number() == null ? "" : text.number(), 64);
                    buf.writeUtf(text.text() == null ? "" : text.text(), 4096);
                    buf.writeDouble(text.centerX());
                    buf.writeDouble(text.centerY());
                    buf.writeDouble(text.rotation());
                    buf.writeDouble(text.scale());
                    buf.writeVarInt(text.layer());
                    buf.writeDouble(text.pivotX());
                    buf.writeDouble(text.pivotY());
                    buf.writeInt(text.color());
                    buf.writeBoolean(text.outline());
                    buf.writeInt(text.outlineColor());
                    buf.writeDouble(text.fontSize());
                    buf.writeBoolean(text.hidden());
                }
            }, buf -> {
                String dimension = buf.readUtf(128);
                BlockPos master = BlockPos.STREAM_CODEC.decode(buf);
                int memberCount = buf.readVarInt();
                List<BlockPos> members = new ArrayList<>(memberCount);
                for (int i = 0; i < memberCount; i++) {
                    members.add(BlockPos.STREAM_CODEC.decode(buf));
                }
                int width = buf.readVarInt();
                int height = buf.readVarInt();
                Direction facing = buf.readEnum(Direction.class);
                long gameTime = buf.readVarLong();
                int count = buf.readVarInt();
                List<ScreenMediaView> media = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    media.add(new ScreenMediaView(buf.readUtf(64), buf.readUtf(64), buf.readUtf(64),
                            buf.readUtf(128), buf.readUtf(8), buf.readUtf(64),
                            buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                            buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                            buf.readVarInt(), buf.readBoolean(),
                            buf.readUtf(64), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                            buf.readVarInt(), buf.readDouble(), buf.readDouble(),
                            buf.readBoolean(), buf.readDouble(), buf.readBoolean(), buf.readBoolean(),
                            buf.readUtf(64)));
                }
                int textCount = buf.readVarInt();
                List<com.mcl.cbtc.media.ScreenTextView> texts = new ArrayList<>(textCount);
                for (int i = 0; i < textCount; i++) {
                    texts.add(new com.mcl.cbtc.media.ScreenTextView(buf.readUtf(64), buf.readUtf(4096),
                            buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                            buf.readVarInt(), buf.readDouble(), buf.readDouble(),
                            buf.readInt(), buf.readBoolean(), buf.readInt(), buf.readDouble(),
                            buf.readBoolean()));
                }
                return new ScreenMediaSyncPayload(dimension, master, List.copyOf(members), width, height,
                        facing, gameTime, List.copyOf(media), List.copyOf(texts));
            });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
