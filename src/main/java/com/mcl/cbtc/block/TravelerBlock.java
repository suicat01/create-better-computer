package com.mcl.cbtc.block;

import com.mcl.cbtc.blockentity.TravelerBlockEntity;
import com.mcl.cbtc.registry.CbcBlockEntities;
import com.mojang.serialization.MapCodec;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.foundation.block.IBE;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntityTicker;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 旅行者摄像头。
 * <p>
 * 三种安装形态：
 * <ul>
 *   <li>放在方块顶面 → 地面形态；</li>
 *   <li>挂在方块底面 → 天花板形态；</li>
 *   <li>贴在方块侧面 → 墙上形态。</li>
 * </ul>
 * 放置时只决定基础朝向；地面 / 天花板形态可以用扳手在 8 个水平方向
 * （每 45° 一个）之间循环，墙面形态的朝向由所贴的墙决定。
 */
public class TravelerBlock extends Block implements IWrenchable, IBE<TravelerBlockEntity> {
    public static final MapCodec<TravelerBlock> CODEC = simpleCodec(TravelerBlock::new);
    public static final EnumProperty<Mount> MOUNT = EnumProperty.create("mount", Mount.class);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty DIAGONAL = BooleanProperty.create("diagonal");

    // ---------------------------------------------------------------- 碰撞 / 选中体积
    // 坐标全部按 1/16 格换算，形状与模型元素一一对应（facing=north 时建模）

    /** 地面形态：底座 6x6、机身 6x6x6、两侧支撑臂。 */
    private static final VoxelShape FLOOR_SHAPE = Shapes.or(
            Shapes.box(5 / 16.0, 0, 5 / 16.0, 11 / 16.0, 1 / 16.0, 11 / 16.0),
            Shapes.box(5 / 16.0, 2 / 16.0, 5 / 16.0, 11 / 16.0, 8 / 16.0, 11 / 16.0),
            Shapes.box(4 / 16.0, 0, 7 / 16.0, 5 / 16.0, 5 / 16.0, 9 / 16.0),
            Shapes.box(11 / 16.0, 0, 7 / 16.0, 12 / 16.0, 5 / 16.0, 9 / 16.0));
    /** 天花板形态：与地面形态上下镜像。 */
    private static final VoxelShape CEILING_SHAPE = Shapes.or(
            Shapes.box(5 / 16.0, 15 / 16.0, 5 / 16.0, 11 / 16.0, 1, 11 / 16.0),
            Shapes.box(5 / 16.0, 8 / 16.0, 5 / 16.0, 11 / 16.0, 14 / 16.0, 11 / 16.0),
            Shapes.box(4 / 16.0, 11 / 16.0, 7 / 16.0, 5 / 16.0, 1, 9 / 16.0),
            Shapes.box(11 / 16.0, 11 / 16.0, 7 / 16.0, 12 / 16.0, 1, 9 / 16.0));
    /** 墙上形态：背板贴南侧（facing=north 时），镜头朝北。 */
    private static final VoxelShape WALL_SHAPE = Shapes.or(
            Shapes.box(5 / 16.0, 8 / 16.0, 15 / 16.0, 11 / 16.0, 14 / 16.0, 1),
            Shapes.box(5 / 16.0, 8 / 16.0, 8 / 16.0, 11 / 16.0, 14 / 16.0, 14 / 16.0),
            Shapes.box(4 / 16.0, 10 / 16.0, 11 / 16.0, 5 / 16.0, 12 / 16.0, 1),
            Shapes.box(11 / 16.0, 10 / 16.0, 11 / 16.0, 12 / 16.0, 12 / 16.0, 1));
    /**
     * 45° 形态：模型绕竖轴旋转后仍以方块中心为轴，水平方向的最大半径约 4.24px
     * （6x6 底座的对角线一半），因此用一个居中包围盒近似。
     */
    private static final VoxelShape FLOOR_DIAGONAL_SHAPE =
            Shapes.box(3.75 / 16.0, 0, 3.75 / 16.0, 12.25 / 16.0, 8 / 16.0, 12.25 / 16.0);
    private static final VoxelShape CEILING_DIAGONAL_SHAPE =
            Shapes.box(3.75 / 16.0, 8 / 16.0, 3.75 / 16.0, 12.25 / 16.0, 1, 12.25 / 16.0);

    public TravelerBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState()
                .setValue(MOUNT, Mount.FLOOR)
                .setValue(FACING, Direction.NORTH)
                .setValue(DIAGONAL, false));
    }

    public enum Mount implements StringRepresentable {
        FLOOR("floor"),
        CEILING("ceiling"),
        WALL("wall");

        private final String name;

        Mount(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    public Class<TravelerBlockEntity> getBlockEntityClass() {
        return TravelerBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends TravelerBlockEntity> getBlockEntityType() {
        return CbcBlockEntities.TRAVELER.get();
    }

    /** 拉条行为需要方块实体每刻刷新（数值同步 / 动画）。 */
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        return new SmartBlockEntityTicker<>();
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(MOUNT, FACING, DIAGONAL);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return travelerShape(state);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos,
                                           CollisionContext context) {
        return travelerShape(state);
    }

    private static final VoxelShape[] FLOOR_SHAPES = rotations(FLOOR_SHAPE);
    private static final VoxelShape[] CEILING_SHAPES = rotations(CEILING_SHAPE);
    private static final VoxelShape[] WALL_SHAPES = rotations(WALL_SHAPE);

    private static VoxelShape travelerShape(BlockState state) {
        Mount mount = state.getValue(MOUNT);
        int facing = state.getValue(FACING).get2DDataValue();
        return switch (mount) {
            case FLOOR -> state.getValue(DIAGONAL) ? FLOOR_DIAGONAL_SHAPE : FLOOR_SHAPES[facing];
            case CEILING -> state.getValue(DIAGONAL) ? CEILING_DIAGONAL_SHAPE : CEILING_SHAPES[facing];
            case WALL -> WALL_SHAPES[facing];
        };
    }

    /**
     * 生成四个水平朝向的形状，下标使用 {@link Direction#get2DDataValue()} 的顺序
     * （south=0、west=1、north=2、east=3），顺时针每次旋转 90°，与 blockstate 的 y 旋转一致。
     */
    private static VoxelShape[] rotations(VoxelShape base) {
        VoxelShape[] shapes = new VoxelShape[4];
        VoxelShape east = rotateOnce(base);
        VoxelShape south = rotateOnce(east);
        VoxelShape west = rotateOnce(south);
        shapes[Direction.SOUTH.get2DDataValue()] = south;
        shapes[Direction.WEST.get2DDataValue()] = west;
        shapes[Direction.NORTH.get2DDataValue()] = base;
        shapes[Direction.EAST.get2DDataValue()] = east;
        return shapes;
    }

    private static VoxelShape rotateOnce(VoxelShape shape) {
        VoxelShape result = Shapes.empty();
        for (AABB box : shape.toAabbs()) {
            // 顺时针 90°：x' = 16 - z，z' = x
            VoxelShape rotated = Shapes.box(1 - box.maxZ, box.minY, box.minX,
                    1 - box.minZ, box.maxY, box.maxX);
            result = Shapes.or(result, rotated);
        }
        return result;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction clicked = context.getClickedFace();
        Mount mount = clicked == Direction.UP ? Mount.FLOOR
                : clicked == Direction.DOWN ? Mount.CEILING : Mount.WALL;
        Direction facing = mount == Mount.WALL
                ? clicked
                : context.getHorizontalDirection().getOpposite();
        // 普通放置只决定基础朝向，斜向由扳手调整
        return defaultBlockState()
                .setValue(MOUNT, mount)
                .setValue(FACING, facing.getAxis().isHorizontal() ? facing : Direction.NORTH)
                .setValue(DIAGONAL, false);
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        Mount mount = state.getValue(MOUNT);
        Direction facing = state.getValue(FACING);
        BlockPos supportPos;
        Direction supportFace;
        switch (mount) {
            case FLOOR -> {
                supportPos = pos.below();
                supportFace = Direction.UP;
            }
            case CEILING -> {
                supportPos = pos.above();
                supportFace = Direction.DOWN;
            }
            default -> {
                // 墙上形态：背面（朝向的反方向）必须贴着方块
                supportPos = pos.relative(facing.getOpposite());
                supportFace = facing;
            }
        }
        return level.getBlockState(supportPos).isFaceSturdy(level, supportPos, supportFace);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
                                  LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (!state.canSurvive(level, pos)) {
            return Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    /**
     * 扳手调整朝向：地面 / 天花板形态在 8 个水平方向之间循环
     * （每次先切到 45°，再切到下一个正方向）；墙面形态的朝向由墙决定，不能单独转。
     */
    @Override
    public BlockState getRotatedBlockState(BlockState state, Direction face) {
        if (state.getValue(MOUNT) == Mount.WALL || !face.getAxis().isVertical()) {
            return state;
        }
        if (!state.getValue(DIAGONAL)) {
            return state.setValue(DIAGONAL, true);
        }
        return state.setValue(DIAGONAL, false)
                .setValue(FACING, state.getValue(FACING).getClockWise());
    }
}
