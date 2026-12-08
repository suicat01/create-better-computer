package com.mcl.cbtc.media;

import com.mcl.cbtc.CreateBetterComputer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/** 玩家退出时清掉未完成的上传会话，避免临时文件残留。 */
@EventBusSubscriber(modid = CreateBetterComputer.MODID)
public final class HardDriveVideoEvents {
    private HardDriveVideoEvents() {
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        HardDriveVideoStore.onLogout(event.getEntity().getUUID());
    }
}
