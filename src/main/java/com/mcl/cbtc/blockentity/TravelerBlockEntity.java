package com.mcl.cbtc.blockentity;

import com.google.common.collect.ImmutableList;
import com.mcl.cbtc.block.TravelerBlock;
import com.mcl.cbtc.device.DeviceIdentity;
import com.mcl.cbtc.device.Devices;
import com.mcl.cbtc.registry.CbcBlockEntities;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBoard;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsFormatter;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBehaviour.ValueSettings;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import java.util.List;
import net.createmod.catnip.math.AngleHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 旅行者摄像头的方块实体。
 * <p>
 * 提供一个与智能转速控制器同款的拉条，用来设置视场角：
 * 范围 30–110 度（与 Minecraft 自身的视场角范围一致），默认 70 度。
 * 数值本身通过 {@link #getFov()} 暴露给后续镜头逻辑使用。
 */
public class TravelerBlockEntity extends SmartBlockEntity implements DeviceIdentity {
    /** 视场角下限，与 MC 设置一致。 */
    public static final int MIN_FOV = 30;
    /** 视场角上限（广角），与 MC 设置一致。 */
    public static final int MAX_FOV = 110;
    /** 视场角默认值，与 MC 默认设置一致。 */
    public static final int DEFAULT_FOV = 70;

    /** 视场角拉条。 */
    public FovScrollValueBehaviour fov;
    /** 外设身份：绑定记录靠它指到这台方块。 */
    @org.jetbrains.annotations.Nullable
    private java.util.UUID deviceId;

    public TravelerBlockEntity(BlockPos pos, BlockState state) {
        super(CbcBlockEntities.TRAVELER.get(), pos, state);
    }

    @Override
    public java.util.UUID deviceId() {
        return deviceId;
    }

    @Override
    public void setDeviceId(java.util.UUID id) {
        deviceId = id;
        setChanged();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        Devices.registerIdentity(level, this);
    }

    // setRemoved 在 Create 的 SmartBlockEntity 里是 final，区块卸载也会走到那里；
    // remove() 只在方块真的被移除时调用，正好用来注销身份
    @Override
    public void remove() {
        Devices.forgetIdentity(level, this);
        super.remove();
    }

    /**
     * 每刻把摄像头的世界位姿发给附近玩家。
     * <p>
     * 物理结构里的镜头位置由结构姿态决定，服务端才是准确的；客户端直接按这份数据渲染，
     * 结构移动 / 旋转时画面才能跟着动，也不会因为两端姿势不同而抖动。
     */
    @Override
    public void tick() {
        super.tick();
        if (!(level instanceof net.minecraft.server.level.ServerLevel serverLevel)) {
            return;
        }
        BlockState state = getBlockState();
        TravelerBlock.Mount mount = state.getValue(TravelerBlock.MOUNT);
        Direction facing = state.getValue(TravelerBlock.FACING);
        boolean diagonal = state.getValue(TravelerBlock.DIAGONAL);
        float baseYaw = switch (facing) {
            case SOUTH -> 0.0F;
            case WEST -> 90.0F;
            case NORTH -> 180.0F;
            case EAST -> 270.0F;
            default -> 180.0F;
        };
        if (diagonal) {
            baseYaw += 45.0F;
        }
        double yawRadians = Math.toRadians(baseYaw);
        Vec3 localLook = new Vec3(-Math.sin(yawRadians), 0.0D, Math.cos(yawRadians));
        double eyeHeight = mount == TravelerBlock.Mount.FLOOR ? 5 / 16.0D : 11 / 16.0D;
        double forward = mount == TravelerBlock.Mount.WALL ? 0.12D : 3 / 16.0D + 0.12D;
        Vec3 localEye = new Vec3(worldPosition.getX() + 0.5D, worldPosition.getY() + eyeHeight,
                worldPosition.getZ() + 0.5D).add(localLook.scale(forward));
        Devices.CameraPose pose = Devices.projectCameraPose(level, worldPosition, localEye, localLook);
        Vec3 look = pose.look();
        float yaw = (float) Math.toDegrees(Math.atan2(-look.x, look.z));
        float pitch = (float) Math.toDegrees(-Math.asin(Math.max(-1.0D, Math.min(1.0D, look.y))));
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayersNear(serverLevel, null,
                pose.eye().x, pose.eye().y, pose.eye().z, 128.0D,
                new com.mcl.cbtc.network.CameraPosePayload(
                        serverLevel.dimension().location().toString(), worldPosition.immutable(),
                        pose.eye().x, pose.eye().y, pose.eye().z, yaw, pitch, getFov()));
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        FovScrollValueBehaviour behaviour = new FovScrollValueBehaviour(
                Component.translatable("cbtc.gui.traveler.fov"), this, new TravelerValueBox(),
                MIN_FOV, MAX_FOV);
        behaviour.withFormatter(value -> value + "°");
        behaviour.withCallback(value -> {
            setChanged();
            sendData();
        });
        behaviour.value = DEFAULT_FOV;
        fov = behaviour;
        behaviours.add(behaviour);
    }

    /** 当前视场角（30–110）。供后续镜头 / 瞄准逻辑读取。 */
    public int getFov() {
        return fov == null ? DEFAULT_FOV : Mth.clamp(fov.getValue(), MIN_FOV, MAX_FOV);
    }

    /** 旧存档可能存了 30 以下的数值，读档后统一拉回合法范围。 */
    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (fov != null) {
            fov.value = Mth.clamp(fov.getValue(), MIN_FOV, MAX_FOV);
        }
        deviceId = DeviceIdentity.readId(tag);
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        DeviceIdentity.writeId(tag, deviceId);
    }

    /** 设置视场角，超出范围时自动夹到 30–110。 */
    public void setFov(int value) {
        if (fov != null) {
            fov.setValue(Mth.clamp(value, MIN_FOV, MAX_FOV));
        }
    }

    /** 从世界坐标读取旅行者的视场角；不是旅行者时返回默认值。 */
    public static int fovAt(net.minecraft.world.level.BlockGetter level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof TravelerBlockEntity traveler) {
            return traveler.getFov();
        }
        return DEFAULT_FOV;
    }

    /**
     * 视场角专用拉条。
     * <p>
     * Create 原版 {@link ScrollValueBehaviour} 的数值板固定从 0 开始（只传上限），
     * 所以这里把 30–110 的真实角度映射到数值板的 0–80 区间，显示时再换算回角度。
     * 存档里保存的仍然是真实视场角。
     */
    public static class FovScrollValueBehaviour extends ScrollValueBehaviour {
        private final int min;

        public FovScrollValueBehaviour(Component label, SmartBlockEntity entity,
                                       ValueBoxTransform slot, int min, int max) {
            super(label, entity, slot);
            this.min = min;
            between(min, max);
        }

        @Override
        public ValueSettingsBoard createBoard(Player player, BlockHitResult hitResult) {
            return new ValueSettingsBoard(label, max - min, 10, ImmutableList.of(label),
                    new ValueSettingsFormatter(settings ->
                            Component.literal((settings.value() + min) + "°")));
        }

        @Override
        public ValueSettings getValueSettings() {
            return new ValueSettings(0, Mth.clamp(value - min, 0, max - min));
        }

        @Override
        public void setValueSettings(Player player, ValueSettings settings, boolean ctrl) {
            int target = Mth.clamp(settings.value() + min, min, max);
            if (target == value) {
                return;
            }
            setValue(target);
            playFeedbackSound(this);
        }
    }

    /**
     * 拉条显示位置：
     * <ul>
     *   <li>地面形态：机身顶面（方块中心高度）；</li>
     *   <li>天花板形态：机身底面（方块中心高度）；</li>
     *   <li>墙面形态：镜头所在的外侧面中心。</li>
     * </ul>
     */
    private static class TravelerValueBox extends ValueBoxTransform {
        /** 0.5px，和 Create 原版拉条一样略微压在表面内侧，避免闪烁。 */
        private static final double INSET = 0.5 / 16.0;

        @Override
        public Vec3 getLocalOffset(LevelAccessor level, BlockPos pos, BlockState state) {
            return switch (state.getValue(TravelerBlock.MOUNT)) {
                case FLOOR -> new Vec3(0.5, 0.5 - INSET, 0.5);
                case CEILING -> new Vec3(0.5, 0.5 + INSET, 0.5);
                // 以朝向 north 的镜头面为基准，按 facing 做与 blockstate 相同的水平旋转
                case WALL -> rotateAroundY(new Vec3(0.5, 11 / 16.0, 0.5 + INSET),
                        state.getValue(TravelerBlock.FACING));
            };
        }

        /** 与 blockstate 的 y 旋转一致：north → east → south → west 顺时针。 */
        private static Vec3 rotateAroundY(Vec3 v, Direction facing) {
            return switch (facing) {
                case EAST -> new Vec3(1 - v.z, v.y, v.x);
                case SOUTH -> new Vec3(1 - v.x, v.y, 1 - v.z);
                case WEST -> new Vec3(v.z, v.y, 1 - v.x);
                default -> v;
            };
        }

        @Override
        public void rotate(LevelAccessor level, BlockPos pos, BlockState state, PoseStack ms) {
            Direction side = switch (state.getValue(TravelerBlock.MOUNT)) {
                case FLOOR -> Direction.UP;
                case CEILING -> Direction.DOWN;
                case WALL -> state.getValue(TravelerBlock.FACING);
            };
            // 与 Create 的 ValueBoxTransform.Sided 相同的朝向算法
            float horizontal = AngleHelper.horizontalAngle(side) + 180.0F;
            float vertical = side == Direction.UP ? 90.0F : side == Direction.DOWN ? 270.0F : 0.0F;
            ms.mulPose(Axis.YP.rotationDegrees(horizontal));
            ms.mulPose(Axis.XP.rotationDegrees(vertical));
        }

        @Override
        public float getScale() {
            return 0.4F;
        }
    }
}
