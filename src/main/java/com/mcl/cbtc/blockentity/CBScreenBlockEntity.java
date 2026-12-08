package com.mcl.cbtc.blockentity;

import com.mcl.cbtc.media.ScreenInfo;
import com.mcl.cbtc.media.ScreenMedia;
import com.mcl.cbtc.media.ScreenMediaView;
import com.mcl.cbtc.network.ScreenMediaSyncPayload;
import com.mcl.cbtc.registry.CbcBlockEntities;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * CB 屏幕的方块实体。
 * <p>
 * 相连的 CB 屏幕视为一个整体：整组屏幕共用同一份媒体列表，列表存在每一块屏幕的 NBT 里，
 * 由左上角那格（master）负责推进播放进度并定期同步给附近客户端。master 被拆掉时，
 * 新 master 手里也有一份不超过 2 秒的旧进度，不会让画面直接消失。
 */
public class CBScreenBlockEntity extends BlockEntity {
    private static final String MEDIA_KEY = "CbtcScreenMedia";
    private static final String TEXT_KEY = "CbtcScreenTexts";

    private final List<ScreenMedia> media = new ArrayList<>();
    private final List<com.mcl.cbtc.media.ScreenText> texts = new ArrayList<>();
    private ScreenInfo cachedGroup;
    private int groupRefresh;
    private int syncCooldown;
    private boolean mediaDirty;

    public CBScreenBlockEntity(BlockPos pos, BlockState state) {
        super(CbcBlockEntities.CB_SCREEN.get(), pos, state);
    }

    /** 屏幕组里的媒体列表；只应由服务端控制器修改。 */
    public List<ScreenMedia> media() {
        return media;
    }

    /** 屏幕组里的文本列表；只应由服务端控制器修改。 */
    public List<com.mcl.cbtc.media.ScreenText> texts() {
        return texts;
    }

    public boolean isMaster() {
        return cachedGroup != null && cachedGroup.master().equals(worldPosition);
    }

    /** 服务端每刻：只有 master 推进播放与同步。 */
    public void serverTick() {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        if (cachedGroup == null || --groupRefresh <= 0) {
            cachedGroup = ScreenInfo.groupAt(serverLevel, worldPosition);
            groupRefresh = 20;
        }
        if (cachedGroup == null || !cachedGroup.master().equals(worldPosition)) {
            return;
        }
        // 新加的方块可能变成新的左上角 master；它自己还没有媒体/文本，先从同组旧方块接过来
        if (media.isEmpty() || texts.isEmpty()) {
            for (BlockPos pos : cachedGroup.members()) {
                if (pos.equals(worldPosition)) {
                    continue;
                }
                BlockEntity other = com.mcl.cbtc.device.Devices.blockEntityAt(level, pos);
                if (!(other instanceof CBScreenBlockEntity screen)) {
                    continue;
                }
                if (media.isEmpty() && !screen.media.isEmpty()) {
                    for (ScreenMedia item : screen.media) {
                        media.add(item.copy());
                    }
                    setChanged();
                }
                if (texts.isEmpty() && !screen.texts.isEmpty()) {
                    for (com.mcl.cbtc.media.ScreenText item : screen.texts) {
                        texts.add(item.copy());
                    }
                    setChanged();
                }
                if (!media.isEmpty() && !texts.isEmpty()) {
                    break;
                }
            }
        }
        boolean changed = false;
        for (ScreenMedia item : media) {
            if (!item.playing) {
                continue;
            }
            double duration = item.duration();
            item.position += 0.05D * Math.max(0.05D, Math.min(4.0D, item.playbackSpeed));
            if (duration > 0 && item.position >= duration) {
                item.position = duration;
                item.playing = false;
                item.finished = true;
            }
            changed = true;
        }
        if (mediaDirty) {
            mediaDirty = false;
            setChanged();
        }
        // 播放进度不再每秒标脏区块：否则每次自动保存都要重写屏幕所在区块，
        // 屏幕装在 Sable 结构上时还会连带整块结构反复落盘，保存世界会非常慢。
        // 进度只在媒体真正变化时落盘；退出世界时所有区块都会完整保存，进度不会丢。
        if (--syncCooldown <= 0) {
            syncCooldown = 10;
            if (!media.isEmpty() || !texts.isEmpty() || changed) {
                broadcast(cachedGroup);
            }
        }
        // 每 2 秒把进度抄给同组其它屏幕：master 被拆后新 master 能接着播
        if (serverLevel.getGameTime() % 40 == 0) {
            copyToMembers(cachedGroup, false);
        }
    }

    /** 控制器写入媒体后调用：立刻抄给同组方块并广播。 */
    public void commitAndSync(ScreenInfo group) {
        copyToMembers(group, true);
        setChanged();
        syncCooldown = 0;
        broadcast(group);
    }

    public void markMediaDirty() {
        mediaDirty = true;
        setChanged();
    }

    private void copyToMembers(ScreenInfo group, boolean markDirty) {
        if (level == null || group == null) {
            return;
        }
        for (BlockPos pos : group.members()) {
            if (pos.equals(worldPosition)) {
                continue;
            }
            BlockEntity be = com.mcl.cbtc.device.Devices.blockEntityAt(level, pos);
            if (!(be instanceof CBScreenBlockEntity screen)) {
                continue;
            }
            screen.media.clear();
            for (ScreenMedia item : media) {
                screen.media.add(item.copy());
            }
            screen.texts.clear();
            for (com.mcl.cbtc.media.ScreenText item : texts) {
                screen.texts.add(item.copy());
            }
            screen.mediaDirty = false;
            // 只有媒体真正变化（放置/删除/拆屏）时才把成员区块标脏；
            // 每 2 秒的进度备份不落盘，否则保存世界会被整组屏幕拖慢。
            if (markDirty) {
                screen.setChanged();
            }
        }
    }

    private void broadcast(ScreenInfo group) {
        if (!(level instanceof ServerLevel serverLevel) || group == null) {
            return;
        }
        List<ScreenMediaView> views = new ArrayList<>(media.size());
        for (ScreenMedia item : media) {
            views.add(ScreenMediaView.of(item));
        }
        List<com.mcl.cbtc.media.ScreenTextView> textViews = new ArrayList<>(texts.size());
        for (com.mcl.cbtc.media.ScreenText item : texts) {
            textViews.add(com.mcl.cbtc.media.ScreenTextView.of(item));
        }
        // 屏幕可能装在 Sable 物理结构上，同步半径要按投影后的真实世界坐标算
        net.minecraft.world.phys.Vec3 world = null;
        com.mcl.cbtc.device.Devices.DeviceLocation location =
                com.mcl.cbtc.device.Devices.locate(serverLevel, worldPosition);
        if (location != null) {
            world = com.mcl.cbtc.device.Devices.worldPos(serverLevel, location);
        }
        if (world == null) {
            world = net.minecraft.world.phys.Vec3.atCenterOf(worldPosition);
        }
        PacketDistributor.sendToPlayersNear(serverLevel, null,
                world.x, world.y, world.z, 128.0D,
                new ScreenMediaSyncPayload(serverLevel.dimension().location().toString(),
                        group.master(), group.members(), group.width(), group.height(), group.facing(),
                        serverLevel.getGameTime(), views, textViews));
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        // 整组屏幕共用一份媒体列表，只让左上角 master 落盘即可。
        // 27x16 的大屏如果每格都写一遍媒体，保存世界会被几百份重复 NBT 拖死。
        if (!isMasterForSave()) {
            return;
        }
        ListTag list = new ListTag();
        for (ScreenMedia item : media) {
            list.add(item.save());
        }
        tag.put(MEDIA_KEY, list);
        ListTag textList = new ListTag();
        for (com.mcl.cbtc.media.ScreenText item : texts) {
            textList.add(item.save());
        }
        tag.put(TEXT_KEY, textList);
    }

    /** 保存时判断当前方块是否为整组屏幕的 master；还没算出分组时按 master 处理，避免丢数据。 */
    private boolean isMasterForSave() {
        return cachedGroup == null || cachedGroup.master().equals(worldPosition);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        media.clear();
        ListTag list = tag.getList(MEDIA_KEY, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            media.add(ScreenMedia.load(list.getCompound(i)));
        }
        texts.clear();
        ListTag textList = tag.getList(TEXT_KEY, Tag.TAG_COMPOUND);
        for (int i = 0; i < textList.size(); i++) {
            texts.add(com.mcl.cbtc.media.ScreenText.load(textList.getCompound(i)));
        }
        groupRefresh = 0;
    }
}
