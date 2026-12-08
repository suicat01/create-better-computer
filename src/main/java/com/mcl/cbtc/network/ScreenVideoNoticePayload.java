package com.mcl.cbtc.network;

import com.mcl.cbtc.CreateBetterComputer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * 客户端把视频缓存的下载进度告知服务端，由服务端广播给全服玩家。
 * <p>
 * 只用于聊天栏提示，服务端不保存任何状态。
 */
public record ScreenVideoNoticePayload(String fileName, int state) implements CustomPacketPayload {
    /** 开始下载。 */
    public static final int START = 0;
    /** 下载成功。 */
    public static final int SUCCESS = 1;
    /** 下载失败。 */
    public static final int FAIL = 2;
    /** 失败后重新下载。 */
    public static final int RETRY = 3;

    public static final Type<ScreenVideoNoticePayload> TYPE =
            new Type<>(CreateBetterComputer.asResource("screen_video_notice"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ScreenVideoNoticePayload> STREAM_CODEC =
            StreamCodec.of((buf, payload) -> {
                buf.writeUtf(payload.fileName() == null ? "" : payload.fileName(), 128);
                buf.writeVarInt(payload.state());
            }, buf -> new ScreenVideoNoticePayload(buf.readUtf(128), buf.readVarInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
