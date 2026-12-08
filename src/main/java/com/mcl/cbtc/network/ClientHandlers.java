package com.mcl.cbtc.network;

import com.mcl.cbtc.blockentity.CBComputerBlockEntity;
import net.minecraft.client.Minecraft;

/**
 * 客户端网络包处理。放在这里是为了让 {@link CbcNetwork} 不直接引用客户端类，
 * 避免服务端加载时触发客户端类缺失。
 */
public final class ClientHandlers {
    private ClientHandlers() {
    }

    public static void onProgramSync(ProgramSyncPayload payload) {
        var level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        if (level.getBlockEntity(payload.pos()) instanceof CBComputerBlockEntity computer) {
            computer.applyProgram(payload.program());
            computer.setComputerName(payload.computerName());
        }
        if (Minecraft.getInstance().screen instanceof com.mcl.cbtc.client.ComputerScreen screen) {
            screen.acceptProgram(payload.program(), payload.computerName());
        }
    }

    /** 更新电脑界面底部的"外设链接"状态行。 */
    public static void onDeviceStatus(DeviceStatusPayload payload) {
        if (Minecraft.getInstance().screen instanceof com.mcl.cbtc.client.ComputerScreen screen) {
            screen.acceptDeviceStatus(payload.lines(), payload.storageModule(), payload.wirelessRedstoneModule(),
                    payload.cableModule(), payload.lanNetworks(), payload.internetModule(), payload.speakerModule(),
                    payload.hardDrive(), payload.songs(), payload.playlists());
        }
    }

    public static void onWarehouseItems(WarehouseItemsPayload payload) {
        if (Minecraft.getInstance().screen instanceof com.mcl.cbtc.client.ComputerScreen screen) {
            screen.acceptWarehouseItems(payload.stacks());
        }
    }

    public static void onDisplayDevices(DisplayDevicesPayload payload) {
        if (Minecraft.getInstance().screen instanceof com.mcl.cbtc.client.ComputerScreen screen) {
            screen.acceptDisplayDevices(payload.devices());
        }
    }

    /** 旅行者摄像头的世界位姿：物理结构内的镜头也跟着结构动。 */
    public static void onCameraPose(CameraPosePayload payload) {
        com.mcl.cbtc.client.ScreenCameraTextures.acceptPose(payload);
    }

    /** 外设清单：供"读取外设""当打字机按下"两类积木的下拉使用。 */
    public static void onDeviceList(DeviceListPayload payload) {
        if (Minecraft.getInstance().screen instanceof com.mcl.cbtc.client.ComputerScreen screen) {
            screen.acceptPeripherals(payload.devices());
        }
    }

    /** 外设选中状态：描边高亮、打开命名框或清除。 */
    public static void onDeviceSelect(DeviceSelectPayload payload) {
        switch (payload.kind()) {
            case DeviceSelectPayload.SELECTED -> {
                var player = Minecraft.getInstance().player;
                if (player != null) {
                    com.mcl.cbtc.client.DeviceSelection.set(payload.pos(),
                            player.level().dimension().location());
                }
            }
            case DeviceSelectPayload.OPEN_NAME -> {
                com.mcl.cbtc.client.DeviceSelection.clear();
                com.mcl.cbtc.client.DeviceNameScreen.open(net.minecraft.world.InteractionHand.MAIN_HAND,
                        payload.pos(), payload.deviceName(), payload.kindName(), payload.currentName());
            }
            default -> com.mcl.cbtc.client.DeviceSelection.clear();
        }
    }

    /** 雷达映射：更新戴着瞄准组件的玩家屏幕上要圈住的实体。 */
    public static void onSightTargets(SightTargetsPayload payload) {
        com.mcl.cbtc.client.GunnerSightTargets.accept(payload.dimension(), payload.targets());
    }

    /** 预测炮弹落点：收到最新的发射参数，客户端自行模拟并渲染落点。 */
    public static void onImpactPoint(ImpactPointPayload payload) {
        com.mcl.cbtc.client.GunnerSightImpact.accept(payload.dimension(),
                payload.muzzle(), payload.direction(), payload.inheritedVelocity(),
                payload.speed(), payload.gravity(), payload.drag(),
                payload.quadratic(), payload.dragDensity());
    }

    /** 锁定表：更新戴着瞄准组件的玩家屏幕上要标绿并显示序号的实体。 */
    public static void onSightLocks(GunnerSightLocksPayload payload) {
        com.mcl.cbtc.client.GunnerSightLocksClient.accept(payload);
    }

    /** 瞄准组件 HUD 文本：收到电脑「CB屏幕显示文本」写入的一段文字。 */
    public static void onSightDisplay(SightDisplayPayload payload) {
        com.mcl.cbtc.client.GunnerSightDisplay.accept(payload);
    }

    /** 瞄准组件 HUD 媒体：收到电脑「CB屏幕播放媒体」写入的一段视频 / 图片。 */
    public static void onSightMedia(SightMediaPayload payload) {
        com.mcl.cbtc.client.GunnerSightMedia.accept(payload);
    }

    /** 关机 / 重启时清空瞄准组件 HUD 上的媒体、文字与音轨。 */
    public static void onSightClear(SightClearPayload payload) {
        com.mcl.cbtc.client.GunnerSightMedia.clear(payload.sightId());
        com.mcl.cbtc.client.GunnerSightDisplay.clear(payload.sightId());
    }

    /** 局域网加入结果：在聊天栏下方提示成功或失败原因。 */
    public static void onLanJoinResult(LanJoinResultPayload payload) {
        var player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        player.displayClientMessage(net.minecraft.network.chat.Component
                .translatable(payload.message()).withStyle(payload.ok()
                        ? net.minecraft.ChatFormatting.GREEN
                        : net.minecraft.ChatFormatting.RED), true);
    }

    /** 播放一首网络歌曲：交给客户端播放器，并开始定期回传进度与歌词。 */
    public static void onMusicPlay(MusicPlayPayload payload) {
        if (!com.mcl.cbtc.integration.netmusic.NetMusic.loaded()) {
            return;
        }
        // 空链接表示服务端要求停止
        if (payload.url().isEmpty()) {
            com.mcl.cbtc.integration.netmusic.MusicPlayer.stop();
            com.mcl.cbtc.integration.netmusic.MusicReporter.stop();
            return;
        }
        // 服务端只给范围内的玩家下发，这里直接播放即可
        com.mcl.cbtc.integration.netmusic.MusicPlayer.play(
                payload.source(), payload.url(), payload.name(), payload.seconds(), payload.artists(),
                payload.volume(), payload.range(), java.util.Set.of());
        com.mcl.cbtc.integration.netmusic.MusicReporter.start();
    }

    /** 默念：不发声，只在方块上方浮现一行小字。 */
    public static void onMurmur(MurmurPayload payload) {
        com.mcl.cbtc.client.MurmurTexts.add(payload.key(), payload.pos(), payload.text());
    }

    /** 硬盘视频清单：更新视频库界面的列表。 */
    public static void onHardDriveVideoList(HardDriveVideoListPayload payload) {
        com.mcl.cbtc.client.ScreenVideoLibrary.accept(payload.pos(), payload.diskId(), payload.entries());
        if (Minecraft.getInstance().screen instanceof com.mcl.cbtc.client.HardDriveVideoScreen screen
                && screen.matches(payload.pos())) {
            screen.acceptVideoList(payload.entries(), payload.error());
        }
    }

    /** 屏幕媒体状态：缓存下来供方块实体渲染器读取。 */
    public static void onScreenMediaSync(ScreenMediaSyncPayload payload) {
        com.mcl.cbtc.client.ScreenMediaClient.accept(payload);
    }

    /** 屏幕视频文件分片：写入本地缓存。 */
    public static void onScreenVideoChunk(ScreenVideoChunkPayload payload) {
        com.mcl.cbtc.client.media.RemoteVideoCache.acceptChunk(payload);
    }

    /** 服务端允许开始上传：交给上传器读取本地文件并分片发送。 */
    public static void onScreenVideoUploadReady(ScreenVideoUploadReadyPayload payload) {
        com.mcl.cbtc.client.media.VideoUploader.acceptReady(payload.uploadId(), payload.error());
    }

    /** 上传最终结果：成功或失败都回到视频库界面。 */
    public static void onScreenVideoUploadResult(ScreenVideoUploadResultPayload payload) {
        com.mcl.cbtc.client.media.VideoUploader.acceptResult(payload.ok(), payload.message());
    }

    /** 播放音效。范围 0 表示不限距离。 */
    public static void onSoundPlay(SoundPlayPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        var player = mc.player;
        var level = mc.level;
        if (player == null || level == null) {
            return;
        }
        double sx = payload.pos().getX() + 0.5;
        double sy = payload.pos().getY() + 0.5;
        double sz = payload.pos().getZ() + 0.5;
        double distance = Math.sqrt(player.distanceToSqr(sx, sy, sz));
        if (SoundPlayPayload.STOP_SOUND.equals(payload.sound())) {
            // 停止：只停掉本模组播放的声音
            com.mcl.cbtc.client.PlayingSounds.stopAll();
            return;
        }
        if (payload.range() > 0 && distance > payload.range()) {
            return;
        }
        if (!payload.sound().isEmpty()) {
            var id = net.minecraft.resources.ResourceLocation.tryParse(payload.sound());
            if (id == null || !level.registryAccess()
                    .registryOrThrow(net.minecraft.core.registries.Registries.SOUND_EVENT).containsKey(id)) {
                return;
            }
            // 用 SimpleSoundInstance 播放并留一份引用，停止时可以直接停掉它
            var instance = new net.minecraft.client.resources.sounds.SimpleSoundInstance(
                    id,
                    net.minecraft.sounds.SoundSource.BLOCKS,
                    payload.volume(), 1.0F,
                    net.minecraft.util.RandomSource.create(),
                    false, 0,
                    net.minecraft.client.resources.sounds.SoundInstance.Attenuation.NONE,
                    sx, sy, sz, true);
            mc.getSoundManager().play(instance);
            com.mcl.cbtc.client.PlayingSounds.track(instance);
        }
    }
}
