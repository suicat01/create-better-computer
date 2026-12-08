package com.mcl.cbtc.client;

import com.mcl.cbtc.media.ScreenVideoEntry;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

/** 当前电脑的硬盘视频清单，供积木里的"选择视频"下拉与编辑器预览使用。 */
public final class ScreenVideoLibrary {
    private ScreenVideoLibrary() {
    }

    public record Library(String diskId, List<ScreenVideoEntry> entries) {
    }

    private static final Map<BlockPos, Library> LIBRARIES = new ConcurrentHashMap<>();

    public static void accept(BlockPos computerPos, String diskId, List<ScreenVideoEntry> entries) {
        LIBRARIES.put(computerPos.immutable(),
                new Library(diskId == null ? "" : diskId, List.copyOf(entries)));
    }

    @Nullable
    public static Library get(BlockPos computerPos) {
        return computerPos == null ? null : LIBRARIES.get(computerPos);
    }

    @Nullable
    public static ScreenVideoEntry entry(BlockPos computerPos, String videoId) {
        Library library = get(computerPos);
        if (library == null) {
            return null;
        }
        for (ScreenVideoEntry entry : library.entries()) {
            if (entry.id().equals(videoId)) {
                return entry;
            }
        }
        return null;
    }

    public static void clear() {
        LIBRARIES.clear();
    }
}
