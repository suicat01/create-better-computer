package com.mcl.cbtc.network;

import com.mcl.cbtc.CreateBetterComputer;
import com.mcl.cbtc.blockentity.CBComputerBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * 网络包注册。
 * <ul>
 *   <li>{@link ProgramSyncPayload}：服务端 → 客户端，打开界面时下发程序；</li>
 *   <li>{@link ProgramSavePayload}：客户端 → 服务端，点"保存并返回"时回写程序。</li>
 * </ul>
 */
@EventBusSubscriber(modid = CreateBetterComputer.MODID)
public final class CbcNetwork {
    private CbcNetwork() {
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(ProgramSyncPayload.TYPE, ProgramSyncPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientHandlers.onProgramSync(payload)));
        registrar.playToServer(ProgramSavePayload.TYPE, ProgramSavePayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (context.player().level().getBlockEntity(payload.pos())
                            instanceof CBComputerBlockEntity computer) {
                        computer.applyProgram(payload.program());
                        computer.setComputerName(payload.computerName());
                    }
                }));
        // 瓦列里中士：关闭界面时保存五行装填指令
        registrar.playToServer(SergeantProgramSavePayload.TYPE, SergeantProgramSavePayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (context.player().level().getBlockEntity(payload.pos())
                            instanceof com.mcl.cbtc.blockentity.SergeantValeryBlockEntity sergeant
                            && context.player().distanceToSqr(payload.pos().getCenter()) <= 64.0) {
                        sergeant.applyProgram(payload.rows());
                    }
                }));
        // 位置编辑器"完成"：让屏幕上的元素立刻套用新的位置 / 图层 / 颜色
        registrar.playToServer(ScreenPreviewPayload.TYPE, ScreenPreviewPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (context.player().level().getBlockEntity(payload.computerPos())
                            instanceof CBComputerBlockEntity computer) {
                        computer.previewScreenElement(payload);
                    }
                }));
        registrar.playToClient(SoundPlayPayload.TYPE, SoundPlayPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientHandlers.onSoundPlay(payload)));
        // 瓦列里中士：让客户端那侧的速射炮闩也播开合动画
        registrar.playToClient(SergeantBreechTogglePayload.TYPE, SergeantBreechTogglePayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (context.player().level().isClientSide
                            && com.mcl.cbtc.compat.cbc.CbcCannons.loaded()) {
                        com.mcl.cbtc.client.sergeant.SergeantClientBreech.toggle(payload.mountPos());
                    }
                }));
        registrar.playToClient(MurmurPayload.TYPE, MurmurPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientHandlers.onMurmur(payload)));
        registrar.playToClient(MusicPlayPayload.TYPE, MusicPlayPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientHandlers.onMusicPlay(payload)));
        registrar.playToServer(MusicStatePayload.TYPE, MusicStatePayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> MusicStateStore.accept(context.player().getUUID(), payload)));
        registrar.playToClient(DeviceStatusPayload.TYPE, DeviceStatusPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientHandlers.onDeviceStatus(payload)));
        registrar.playToClient(WarehouseItemsPayload.TYPE, WarehouseItemsPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientHandlers.onWarehouseItems(payload)));
        registrar.playToClient(DisplayDevicesPayload.TYPE, DisplayDevicesPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientHandlers.onDisplayDevices(payload)));
        registrar.playToClient(DeviceListPayload.TYPE, DeviceListPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientHandlers.onDeviceList(payload)));
        // 旅行者摄像头：服务端下发结构投影后的世界位姿
        registrar.playToClient(CameraPosePayload.TYPE, CameraPosePayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientHandlers.onCameraPose(payload)));
        registrar.playToClient(DeviceSelectPayload.TYPE, DeviceSelectPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientHandlers.onDeviceSelect(payload)));
        registrar.playToClient(SightTargetsPayload.TYPE, SightTargetsPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientHandlers.onSightTargets(payload)));
        registrar.playToClient(ImpactPointPayload.TYPE, ImpactPointPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientHandlers.onImpactPoint(payload)));
        registrar.playToServer(GunnerSightLockPayload.TYPE, GunnerSightLockPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (!(context.player() instanceof net.minecraft.server.level.ServerPlayer player)
                            || !(player.level() instanceof net.minecraft.server.level.ServerLevel level)) {
                        return;
                    }
                    String sightId = payload.sightId();
                    if (!com.mcl.cbtc.device.GunnerSightLocks.wears(player, sightId)) {
                        return;
                    }
                    net.minecraft.world.entity.Entity entity = level.getEntity(payload.entityId());
                    // 锁定只看距离与佩戴状态，不做视线/方块检测：隔墙同样可以锁定
                    if (entity == null || entity == player || entity.distanceToSqr(player) > 128.0D * 128.0D) {
                        return;
                    }
                    int seq = com.mcl.cbtc.device.GunnerSightLocks.lock(sightId, level, entity);
                    com.mcl.cbtc.device.GunnerSightLocks.sync(level, sightId);
                    // 锁定成功后在动作栏回一个序号，玩家不用等雷达投影也能确认
                    player.displayClientMessage(net.minecraft.network.chat.Component.translatable(
                            "cbtc.msg.sight_locked", seq, entity.getDisplayName()), true);
                }));
        registrar.playToClient(GunnerSightLocksPayload.TYPE, GunnerSightLocksPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientHandlers.onSightLocks(payload)));
        registrar.playToClient(SightDisplayPayload.TYPE, SightDisplayPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientHandlers.onSightDisplay(payload)));
        registrar.playToClient(SightMediaPayload.TYPE, SightMediaPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientHandlers.onSightMedia(payload)));
        registrar.playToClient(SightClearPayload.TYPE, SightClearPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientHandlers.onSightClear(payload)));
        registrar.playToServer(DeviceBindPayload.TYPE, DeviceBindPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    var stack = context.player().getItemInHand(payload.hand());
                    if (stack.getItem() instanceof com.mcl.cbtc.item.DeviceModuleItem
                            && context.player().distanceToSqr(payload.pos().getCenter()) <= 64) {
                        com.mcl.cbtc.item.DeviceModuleItem.bind(stack, context.player().level(), payload.pos(),
                                payload.name());
                    }
                }));
        registrar.playToServer(TypewriterKeyPayload.TYPE, TypewriterKeyPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (context.player().level().getBlockEntity(payload.pos())
                            instanceof com.mcl.cbtc.blockentity.CBTypewriterBlockEntity typewriter) {
                        typewriter.onKeyInteraction(context.player().getUUID(), null,
                                payload.keyCode(), payload.down());
                    }
                }));
        registrar.playToServer(TypewriterReleasePayload.TYPE, TypewriterReleasePayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (context.player().level().getBlockEntity(payload.pos())
                            instanceof com.mcl.cbtc.blockentity.CBTypewriterBlockEntity typewriter
                            && typewriter.checkUser(context.player().getUUID())) {
                        typewriter.disconnectUser();
                    }
                }));
        registrar.playToServer(GunRemoteStatePayload.TYPE, GunRemoteStatePayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (context.player() instanceof net.minecraft.server.level.ServerPlayer player) {
                        if (payload.active()) {
                            com.mcl.cbtc.device.GunRemoteState.start(player, payload.remoteId());
                        } else {
                            com.mcl.cbtc.device.GunRemoteState.stop(player, payload.remoteId());
                        }
                    }
                }));
        registrar.playToServer(GunRemoteInputPayload.TYPE, GunRemoteInputPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.mcl.cbtc.device.GunRemoteState.setPressed(
                        context.player(), payload.remoteId(), payload.key(), payload.down())));
        registrar.playToClient(LanJoinResultPayload.TYPE, LanJoinResultPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientHandlers.onLanJoinResult(payload)));
        registrar.playToServer(LanJoinPayload.TYPE, LanJoinPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (!(context.player() instanceof net.minecraft.server.level.ServerPlayer player)) {
                        return;
                    }
                    var stack = player.getItemInHand(payload.hand());
                    if (!(stack.getItem() instanceof com.mcl.cbtc.item.LanModuleItem)) {
                        return;
                    }
                    String id = payload.lanId() == null ? "" : payload.lanId().trim();
                    String password = payload.password() == null ? "" : payload.password();
                    if (id.isEmpty() || password.isEmpty()) {
                        PacketDistributor.sendToPlayer(player,
                                new LanJoinResultPayload(false, "cbtc.lan.error.empty"));
                        return;
                    }
                    var result = com.mcl.cbtc.lan.LanRegistry.get(player.server).join(id, password);
                    if (result == com.mcl.cbtc.lan.LanRegistry.Result.WRONG_PASSWORD) {
                        PacketDistributor.sendToPlayer(player,
                                new LanJoinResultPayload(false, "cbtc.lan.error.wrong_password"));
                        return;
                    }
                    com.mcl.cbtc.item.LanModuleItem.setNetwork(stack, id, password);
                    PacketDistributor.sendToPlayer(player, new LanJoinResultPayload(true,
                            result == com.mcl.cbtc.lan.LanRegistry.Result.CREATED
                                    ? "cbtc.lan.created"
                                    : "cbtc.lan.joined"));
                }));
        registrar.playToServer(DisplayBindPayload.TYPE, DisplayBindPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    var stack = context.player().getItemInHand(payload.hand());
                    if (stack.getItem() instanceof com.mcl.cbtc.item.DisplayLinkModuleItem
                            && context.player().distanceToSqr(payload.pos().getCenter()) <= 64) {
                        com.mcl.cbtc.item.DisplayLinkModuleItem.bind(stack, context.player().level(), payload.pos(),
                                payload.name());
                    }
                }));
        registrar.playToServer(TargetLocatorSetPayload.TYPE, TargetLocatorSetPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    var stack = context.player().getItemInHand(payload.hand());
                    if (stack.getItem() instanceof com.mcl.cbtc.item.TargetLocatorItem) {
                        com.mcl.cbtc.item.TargetLocatorItem.setPosition(stack, payload.x(), payload.z());
                    }
                }));
        // 硬盘视频：清单请求、上传开始/分片/完成
        registrar.playToServer(HardDriveVideoListRequestPayload.TYPE,
                HardDriveVideoListRequestPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (context.player() instanceof net.minecraft.server.level.ServerPlayer player) {
                        com.mcl.cbtc.media.HardDriveVideoStore.requestList(player, payload.pos());
                    }
                }));
        registrar.playToClient(HardDriveVideoListPayload.TYPE, HardDriveVideoListPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientHandlers.onHardDriveVideoList(payload)));
        registrar.playToServer(ScreenVideoUploadStartPayload.TYPE, ScreenVideoUploadStartPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (context.player() instanceof net.minecraft.server.level.ServerPlayer player) {
                        com.mcl.cbtc.media.HardDriveVideoStore.start(player, payload.pos(), payload.name(),
                                payload.width(), payload.height(), payload.fps(), payload.frames(),
                                payload.bytes(), payload.sha1(), payload.format());
                    }
                }));
        registrar.playToClient(ScreenVideoUploadReadyPayload.TYPE, ScreenVideoUploadReadyPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientHandlers.onScreenVideoUploadReady(payload)));
        registrar.playToServer(ScreenVideoUploadChunkPayload.TYPE, ScreenVideoUploadChunkPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (context.player() instanceof net.minecraft.server.level.ServerPlayer player) {
                        com.mcl.cbtc.media.HardDriveVideoStore.chunk(player, payload.uploadId(),
                                payload.index(), payload.data());
                    }
                }));
        registrar.playToServer(ScreenVideoUploadFinishPayload.TYPE, ScreenVideoUploadFinishPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (context.player() instanceof net.minecraft.server.level.ServerPlayer player) {
                        com.mcl.cbtc.media.HardDriveVideoStore.finish(player, payload.uploadId());
                    }
                }));
        registrar.playToClient(ScreenVideoUploadResultPayload.TYPE, ScreenVideoUploadResultPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientHandlers.onScreenVideoUploadResult(payload)));
        // 高级显示：屏幕媒体同步、视频文件按需下载
        registrar.playToClient(ScreenMediaSyncPayload.TYPE, ScreenMediaSyncPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientHandlers.onScreenMediaSync(payload)));
        registrar.playToServer(ScreenVideoRequestPayload.TYPE, ScreenVideoRequestPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (context.player() instanceof net.minecraft.server.level.ServerPlayer player) {
                        com.mcl.cbtc.media.ScreenVideoStreamer.request(player, payload.requestId(),
                                payload.anchor(), payload.diskId(), payload.videoId(), payload.format());
                    }
                }));
        registrar.playToClient(ScreenVideoChunkPayload.TYPE, ScreenVideoChunkPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientHandlers.onScreenVideoChunk(payload)));
        // 客户端视频下载进度：广播到全服聊天栏
        registrar.playToServer(ScreenVideoNoticePayload.TYPE, ScreenVideoNoticePayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (context.player() instanceof net.minecraft.server.level.ServerPlayer player) {
                        String key = switch (payload.state()) {
                            case ScreenVideoNoticePayload.SUCCESS -> "cbtc.chat.video_download_success";
                            case ScreenVideoNoticePayload.FAIL -> "cbtc.chat.video_download_fail";
                            case ScreenVideoNoticePayload.RETRY -> "cbtc.chat.video_download_retry";
                            default -> "cbtc.chat.video_download_start";
                        };
                        String name = payload.fileName() == null || payload.fileName().isBlank()
                                ? "?" : payload.fileName();
                        player.server.getPlayerList().broadcastSystemMessage(
                                net.minecraft.network.chat.Component.translatable(key,
                                        net.minecraft.network.chat.Component.literal(
                                                player.getGameProfile().getName()),
                                        net.minecraft.network.chat.Component.literal(name)), false);
                    }
                }));
        registrar.playToServer(ProgramRequestPayload.TYPE, ProgramRequestPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (context.player().level().getBlockEntity(payload.pos())
                            instanceof CBComputerBlockEntity computer
                            && context.player() instanceof net.minecraft.server.level.ServerPlayer serverPlayer) {
                        PacketDistributor.sendToPlayer(serverPlayer,
                                new ProgramSyncPayload(payload.pos(), computer.program().copy(),
                                        computer.computerName()));
                        PacketDistributor.sendToPlayer(serverPlayer,
                                new DeviceStatusPayload(payload.pos(), computer.deviceStatus(),
                                        computer.hasStorageModule(), computer.hasWirelessRedstoneModule(),
                                        computer.hasCableModule(), computer.installedLanIds(),
                                        computer.hasInternetModule(), computer.hasSpeakerModule(),
                                        computer.hasHardDrive(), computer.songNames(), computer.playlistIds()));
                        PacketDistributor.sendToPlayer(serverPlayer,
                                new WarehouseItemsPayload(payload.pos(), computer.warehouseItems()));
                        PacketDistributor.sendToPlayer(serverPlayer,
                                new DisplayDevicesPayload(payload.pos(), computer.displayDeviceEntries()));
                        PacketDistributor.sendToPlayer(serverPlayer,
                                new DeviceListPayload(payload.pos(), computer.peripheralEntries()));
                        // 视频库清单：积木里的"选择视频"下拉需要
                        com.mcl.cbtc.media.HardDriveVideoStore.requestList(serverPlayer, payload.pos());
                    }
                }));
    }
}
