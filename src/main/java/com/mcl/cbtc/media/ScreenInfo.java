package com.mcl.cbtc.media;

import com.mcl.cbtc.block.CBScreenBlock;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 相连 CB 屏幕组成的一块大屏。
 * <p>
 * 只有朝向相同、四方向（上下左右）相邻的 CB 屏幕才算同一块屏幕。坐标换算：
 * 站在屏幕正面看，x 向右、y 向下；每格 16 像素。master 是屏幕左上角那一格。
 */
public record ScreenInfo(List<BlockPos> members, BlockPos master, int width, int height, Direction facing) {
    private static final int MAX_BLOCKS = 1024;

    /** 取坐标所在的屏幕组；坐标不是 CB 屏幕时返回 null。 */
    public static ScreenInfo groupAt(Level level, BlockPos pos) {
        if (level == null || pos == null || !level.isLoaded(pos)) {
            return null;
        }
        BlockState start = level.getBlockState(pos);
        if (!(start.getBlock() instanceof CBScreenBlock)) {
            return null;
        }
        Direction facing = start.getValue(CBScreenBlock.FACING);
        Direction right = facing.getCounterClockWise();
        Set<BlockPos> visited = new HashSet<>();
        Deque<BlockPos> queue = new ArrayDeque<>();
        visited.add(pos.immutable());
        queue.add(pos.immutable());
        List<BlockPos> members = new ArrayList<>();
        int minU = Integer.MAX_VALUE;
        int minV = Integer.MAX_VALUE;
        int maxU = Integer.MIN_VALUE;
        int maxV = Integer.MIN_VALUE;
        while (!queue.isEmpty() && visited.size() <= MAX_BLOCKS) {
            BlockPos current = queue.removeFirst();
            members.add(current);
            int u = u(current, right);
            int v = -current.getY();
            minU = Math.min(minU, u);
            maxU = Math.max(maxU, u);
            minV = Math.min(minV, v);
            maxV = Math.max(maxV, v);
            Direction[] directions = {
                    Direction.UP, Direction.DOWN, facing.getClockWise(), facing.getCounterClockWise()};
            for (Direction direction : directions) {
                BlockPos neighbor = current.relative(direction);
                if (visited.contains(neighbor) || !level.isLoaded(neighbor)) {
                    continue;
                }
                BlockState state = level.getBlockState(neighbor);
                if (state.getBlock() instanceof CBScreenBlock
                        && state.getValue(CBScreenBlock.FACING) == facing) {
                    visited.add(neighbor.immutable());
                    queue.add(neighbor.immutable());
                }
            }
        }
        if (members.isEmpty()) {
            return null;
        }
        BlockPos master = members.get(0);
        for (BlockPos member : members) {
            if (u(member, right) == minU && -member.getY() == minV) {
                master = member;
                break;
            }
        }
        return new ScreenInfo(List.copyOf(members), master.immutable(),
                maxU - minU + 1, maxV - minV + 1, facing);
    }

    private static int u(BlockPos pos, Direction right) {
        return pos.getX() * right.getStepX() + pos.getZ() * right.getStepZ();
    }

    /** 该方块在屏幕组里的列 / 行（左上角为 0,0）。 */
    public int[] localOf(BlockPos pos) {
        Direction right = facing.getCounterClockWise();
        int u = u(pos, right);
        int v = -pos.getY();
        int masterU = u(master, right);
        int masterV = -master.getY();
        return new int[]{u - masterU, v - masterV};
    }

    /** 屏幕组的像素尺寸。 */
    public int pixelWidth() {
        return width * 16;
    }

    public int pixelHeight() {
        return height * 16;
    }
}
