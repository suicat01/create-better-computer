package com.mcl.cbtc.item;

import com.mcl.cbtc.core.Value;
import com.mcl.cbtc.media.ScreenVideoEntry;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import org.jetbrains.annotations.Nullable;

/**
 * 硬盘：装入 CB 拓展器后，给电脑提供一块可持久化的变量存储区。
 * <p>
 * 数据直接写在物品自身的 NBT 里，因此把硬盘拆下来装到另一台电脑上，
 * 之前存的变量仍然可以读到。存有变量时物品带附魔光效，
 * 鼠标悬浮会列出每个变量的名称与当前值。
 */
public class HardDriveItem extends UpgradeModuleItem {
    /** 变量表所在的 NBT 键：一个 CompoundTag，键是变量名，值是 {@link Value#save} 写出的结构。 */
    private static final String VARIABLES = "HardDriveVars";
    /** 硬盘唯一 ID：视频库以它归属，拆下换电脑后仍然有效。 */
    private static final String DISK_ID = "HardDriveDiskId";
    /** 视频元数据列表：ListTag<CompoundTag>，真实文件在服务端世界目录。 */
    private static final String VIDEOS = "HardDriveVideos";

    public HardDriveItem(Properties properties) {
        super(properties);
    }

    /** 读取一块变量；不存在时返回 null。 */
    @Nullable
    public static Value get(ItemStack stack, String name) {
        CompoundTag tag = tag(stack);
        if (!tag.contains(VARIABLES, Tag.TAG_COMPOUND)) {
            return null;
        }
        CompoundTag vars = tag.getCompound(VARIABLES);
        String key = name == null ? "" : name.trim();
        if (key.isEmpty() || !vars.contains(key, Tag.TAG_COMPOUND)) {
            return null;
        }
        return Value.load(vars.getCompound(key));
    }

    /** 写入或更新一块变量。 */
    public static void set(ItemStack stack, String name, Value value) {
        String key = name == null ? "" : name.trim();
        if (key.isEmpty()) {
            return;
        }
        CompoundTag tag = tag(stack);
        CompoundTag vars = tag.contains(VARIABLES, Tag.TAG_COMPOUND)
                ? tag.getCompound(VARIABLES)
                : new CompoundTag();
        CompoundTag entry = new CompoundTag();
        value.save(entry);
        vars.put(key, entry);
        tag.put(VARIABLES, vars);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    /** 硬盘里保存的全部变量名，按写入顺序。 */
    public static List<String> names(ItemStack stack) {
        CompoundTag tag = tag(stack);
        if (!tag.contains(VARIABLES, Tag.TAG_COMPOUND)) {
            return List.of();
        }
        return new ArrayList<>(tag.getCompound(VARIABLES).getAllKeys());
    }

    /** 硬盘唯一 ID；还没生成过时返回空串。 */
    public static String diskId(ItemStack stack) {
        return tag(stack).getString(DISK_ID);
    }

    /** 取硬盘唯一 ID，没有就生成一个并写回物品。 */
    public static String ensureDiskId(ItemStack stack) {
        CompoundTag tag = tag(stack);
        String id = tag.getString(DISK_ID);
        if (id.isEmpty()) {
            id = UUID.randomUUID().toString();
            tag.putString(DISK_ID, id);
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        }
        return id;
    }

    /** 硬盘里的视频元数据，按写入顺序。 */
    public static List<ScreenVideoEntry> videos(ItemStack stack) {
        CompoundTag tag = tag(stack);
        if (!tag.contains(VIDEOS, Tag.TAG_LIST)) {
            return List.of();
        }
        ListTag list = tag.getList(VIDEOS, Tag.TAG_COMPOUND);
        List<ScreenVideoEntry> result = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            result.add(ScreenVideoEntry.load(list.getCompound(i)));
        }
        return result;
    }

    /** 追加或覆盖一条视频元数据。 */
    public static void addVideo(ItemStack stack, ScreenVideoEntry entry) {
        if (entry == null || entry.id() == null || entry.id().isEmpty()) {
            return;
        }
        CompoundTag tag = tag(stack);
        ListTag list = tag.contains(VIDEOS, Tag.TAG_LIST)
                ? tag.getList(VIDEOS, Tag.TAG_COMPOUND) : new ListTag();
        ListTag next = new ListTag();
        for (int i = 0; i < list.size(); i++) {
            CompoundTag existing = list.getCompound(i);
            if (!entry.id().equals(existing.getString("id"))) {
                next.add(existing);
            }
        }
        next.add(entry.save());
        tag.put(VIDEOS, next);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    /** 视频总占用字节数。 */
    public static long videoBytes(ItemStack stack) {
        long total = 0L;
        for (ScreenVideoEntry entry : videos(stack)) {
            total += Math.max(0L, entry.bytes());
        }
        return total;
    }

    /** 是否有任意变量或视频，用于决定是否显示附魔光效。 */
    public static boolean hasData(ItemStack stack) {
        return !names(stack).isEmpty() || !videos(stack).isEmpty();
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return hasData(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        List<String> names = names(stack);
        if (names.isEmpty()) {
            tooltip.add(Component.translatable("item.cbtc.hard_drive.empty").withStyle(ChatFormatting.GRAY));
        } else {
            tooltip.add(Component.translatable("item.cbtc.hard_drive.count", names.size())
                    .withStyle(ChatFormatting.AQUA));
            for (String name : names) {
                Value value = get(stack, name);
                tooltip.add(Component.literal("· " + name + " = " + (value == null ? "" : value.asText()))
                        .withStyle(ChatFormatting.GRAY));
            }
        }
        List<ScreenVideoEntry> videos = videos(stack);
        if (!videos.isEmpty()) {
            long bytes = videoBytes(stack);
            tooltip.add(Component.translatable("item.cbtc.hard_drive.videos", videos.size(),
                    String.format(java.util.Locale.ROOT, "%.1f", bytes / 1048576.0D))
                    .withStyle(ChatFormatting.GOLD));
        }
    }

    private static CompoundTag tag(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null ? new CompoundTag() : data.copyTag();
    }
}
