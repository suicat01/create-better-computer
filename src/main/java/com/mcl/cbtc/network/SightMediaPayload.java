package com.mcl.cbtc.network;

import com.mcl.cbtc.CreateBetterComputer;
import com.mcl.cbtc.media.ScreenMediaView;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * 服务端 → 客户端：把一段 CB 屏幕媒体同步到瞄准组件的取景器 HUD。
 * <p>
 * anchor 是电脑坐标，客户端缺视频文件时用它向服务端请求下载。
 */
public record SightMediaPayload(String sightId, BlockPos anchor, boolean remove, ScreenMediaView media)
        implements CustomPacketPayload {
    public static final Type<SightMediaPayload> TYPE =
            new Type<>(CreateBetterComputer.asResource("sight_media"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SightMediaPayload> STREAM_CODEC =
            StreamCodec.of((buf, payload) -> {
                buf.writeUtf(payload.sightId() == null ? "" : payload.sightId(), 128);
                BlockPos.STREAM_CODEC.encode(buf, payload.anchor());
                buf.writeBoolean(payload.remove());
                if (payload.remove() || payload.media() == null) {
                    return;
                }
                ScreenMediaView media = payload.media();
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
                buf.writeDouble(media.playbackSpeed());
                buf.writeBoolean(media.playing());
                buf.writeDouble(media.position());
            }, buf -> {
                String sightId = buf.readUtf(128);
                BlockPos anchor = BlockPos.STREAM_CODEC.decode(buf);
                boolean remove = buf.readBoolean();
                if (remove) {
                    return new SightMediaPayload(sightId, anchor, true, null);
                }
                String number = buf.readUtf(64);
                String videoId = buf.readUtf(64);
                String diskId = buf.readUtf(64);
                String name = buf.readUtf(128);
                String format = buf.readUtf(8);
                String sha1 = buf.readUtf(64);
                int width = buf.readVarInt();
                int height = buf.readVarInt();
                int fps = buf.readVarInt();
                int frames = buf.readVarInt();
                double centerX = buf.readDouble();
                double centerY = buf.readDouble();
                double rotation = buf.readDouble();
                double scale = buf.readDouble();
                int layer = buf.readVarInt();
                boolean forceFill = buf.readBoolean();
                double playbackSpeed = buf.readDouble();
                boolean playing = buf.readBoolean();
                double position = buf.readDouble();
                ScreenMediaView media = new ScreenMediaView(number, videoId, diskId, name, format, sha1,
                        width, height, fps, frames, centerX, centerY, rotation, scale, layer, forceFill,
                        "", 0.0D, 0.0D, 0.0D, 0, 1.0D, playbackSpeed,
                        playing, position, false, false, "");
                return new SightMediaPayload(sightId, anchor, false, media);
            });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
