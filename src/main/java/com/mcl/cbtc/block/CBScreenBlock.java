package com.mcl.cbtc.block;

import com.mcl.cbtc.blockentity.CBScreenBlockEntity;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import org.jetbrains.annotations.Nullable;

/**
 * CB屏幕：可以和朝向相同的 CB屏幕 拼成一面墙。
 * <p>
 * 四个布尔属性记录上下左右是否连着同类屏幕，模型按连接形状自动切换边框；
 * 上方 / 下方是世界方向，左右是屏幕自身朝向的左右（转 90° 后模型跟着转）。
 * 视频 / 图片播放等功能后续由方块实体补充。
 */
public class CBScreenBlock extends HorizontalDirectionalBlock implements EntityBlock {
    public static final MapCodec<CBScreenBlock> CODEC = simpleCodec(CBScreenBlock::new);
    public static final BooleanProperty UP = BooleanProperty.create("up");
    public static final BooleanProperty DOWN = BooleanProperty.create("down");
    public static final BooleanProperty LEFT = BooleanProperty.create("left");
    public static final BooleanProperty RIGHT = BooleanProperty.create("right");

    public CBScreenBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState()
                .setValue(FACING, Direction.NORTH)
                .setValue(UP, false)
                .setValue(DOWN, false)
                .setValue(LEFT, false)
                .setValue(RIGHT, false));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, UP, DOWN, LEFT, RIGHT);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        // 正面朝向玩家：玩家面对屏幕放下时，屏幕正面朝玩家
        BlockState state = defaultBlockState()
                .setValue(FACING, context.getHorizontalDirection().getOpposite());
        return connectedState(state, context.getLevel(), context.getClickedPos());
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
                                  LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        return connectedState(state, level, pos);
    }

    /** 按四周邻居重新计算连接状态。 */
    private static BlockState connectedState(BlockState state, LevelAccessor level, BlockPos pos) {
        Direction facing = state.getValue(FACING);
        return state
                .setValue(UP, connects(level, pos, Direction.UP, facing))
                .setValue(DOWN, connects(level, pos, Direction.DOWN, facing))
                // 左右以「站在屏幕正面看」为准：面朝北时左手是东，所以左 = 顺时针方向
                .setValue(LEFT, connects(level, pos, facing.getClockWise(), facing))
                .setValue(RIGHT, connects(level, pos, facing.getCounterClockWise(), facing));
    }

    /** 邻居是朝向相同的 CB屏幕 时算连接。 */
    private static boolean connects(LevelAccessor level, BlockPos pos, Direction direction,
                                    Direction facing) {
        BlockState neighbor = level.getBlockState(pos.relative(direction));
        return neighbor.getBlock() instanceof CBScreenBlock
                && neighbor.getValue(FACING) == facing;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CBScreenBlockEntity(pos, state);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (state.getBlock() != newState.getBlock()) {
            if (level.isClientSide) {
                // 客户端立即停止这一组屏幕的画面和声音，不等服务端同步
                com.mcl.cbtc.client.ScreenMediaClient.removeBlock(pos);
            } else if (level instanceof net.minecraft.server.level.ServerLevel serverLevel) {
                // 拆掉任意一格都清空整组媒体；被拆的如果是 master，剩余方块也不能接手继续播
                Direction facing = state.getValue(FACING);
                java.util.Set<BlockPos> cleared = new java.util.HashSet<>();
                for (Direction direction : new Direction[]{
                        Direction.UP, Direction.DOWN,
                        facing.getClockWise(), facing.getCounterClockWise()}) {
                    BlockPos neighbor = pos.relative(direction);
                    if (!(serverLevel.getBlockState(neighbor).getBlock() instanceof CBScreenBlock)) {
                        continue;
                    }
                    com.mcl.cbtc.media.ScreenInfo group =
                            com.mcl.cbtc.media.ScreenInfo.groupAt(serverLevel, neighbor);
                    if (group != null && cleared.add(group.master())) {
                        com.mcl.cbtc.media.ScreenMediaController.clearAll(serverLevel, group);
                    }
                }
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    /** 服务端每刻推进媒体播放；屏幕组只有左上角那格真正做事。 */
    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        if (level.isClientSide) {
            return null;
        }
        return (tickLevel, pos, tickState, blockEntity) -> {
            if (blockEntity instanceof CBScreenBlockEntity screen) {
                screen.serverTick();
            }
        };
    }
}
