package com.mcl.cbtc.compat.cbc;

import com.happysg.radar.compat.cbc.CBCMuzzleUtil;
import com.happysg.radar.compat.cbc.CannonMountContext;
import com.happysg.radar.compat.cbc.CannonUtil;
import com.happysg.radar.targeting.ProjectileSimulator;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.munitions.config.DimensionMunitionProperties;
import rbasamoyai.createbigcannons.munitions.config.DimensionMunitionPropertiesHandler;
import rbasamoyai.createbigcannons.munitions.config.components.BallisticPropertiesComponent;

/**
 * 读取 CBC 火炮当前这一发的发射参数。
 * <p>
 * 只有同时装了 Create Big Cannons 与 Create: Radars 时才会加载本类；
 * 真正的弹道模拟与落点渲染交给客户端，服务端只负责同步参数。
 */
public final class CannonImpactPredictor {
    /**
     * 一发炮弹的发射参数：炮口位置、方向、运载工具速度与弹道属性。
     */
    public record Profile(Vec3 muzzle, Vec3 direction, Vec3 inheritedVelocity,
                          double speed, double gravity, double drag, boolean quadratic,
                          double dragDensity) {
    }

    /** 模拟上限（刻）：与客户端落点预测保持一致。 */
    private static final int MAX_TICKS = 400;
    /** 离炮口这么近的命中当作炮管自碰撞忽略（格）。 */
    private static final double SELF_CLEARANCE = 1.0D;

    private CannonImpactPredictor() {
    }

    /**
     * 读取一门已组装火炮当前炮弹的发射参数。
     *
     * @return 发射参数；未组装、没有装填炮弹或弹道参数缺失时返回 null
     */
    @Nullable
    public static Profile profile(ServerLevel level, BlockEntity mount) {
        CannonMountContext context = CannonMountContext.of(mount);
        if (context == null || !context.hasAssembledCannon()) {
            return null;
        }
        PitchOrientedContraptionEntity entity = context.getContraption();
        if (entity == null || !(entity.getContraption() instanceof AbstractMountedCannonContraption contraption)) {
            return null;
        }
        // 落点预测只针对大口径火炮：小口径机炮的弹道意义不大
        if (!CannonUtil.isBigCannon(contraption)) {
            return null;
        }
        CannonUtil.BigCannonShotState state = CannonUtil.resolveBigCannonShotState(contraption, level);
        if (state == null || !state.hasProjectile()) {
            return null;
        }
        BallisticPropertiesComponent ballistics = state.ballistics();
        double speed = state.speed();
        if (ballistics == null || !(speed > 0.0D)) {
            return null;
        }
        Vec3 muzzle = CBCMuzzleUtil.getCBCSpawnAnchorWorld(entity);
        Vec3 forward = CBCMuzzleUtil.getForwardWorld(entity);
        if (forward.lengthSqr() < 1.0E-8D) {
            return null;
        }
        // 与 CBC 自身一致的维度倍率
        DimensionMunitionProperties dimension = DimensionMunitionPropertiesHandler.getProperties(level);
        return new Profile(muzzle, forward.normalize(), entity.getDeltaMovement(), speed,
                ballistics.gravity() * dimension.gravityMultiplier(), ballistics.drag(),
                ballistics.isQuadraticDrag(), dimension.dragMultiplier());
    }

    /**
     * 在服务端模拟这一发炮弹会落在哪里。
     * <p>
     * 另一门火炮瞄准这个点时，只要两门炮的炮弹与装药相同，落点就会一致。
     * 物理结构上的命中也要算进来，所以每段除了主世界射线还要做结构局部射线检测。
     *
     * @return 预测落点的世界坐标；没有火炮 / 炮弹或模拟失败时返回 null
     */
    @Nullable
    public static Vec3 impactPoint(ServerLevel level, BlockEntity mount) {
        Profile profile = profile(level, mount);
        if (profile == null) {
            return null;
        }
        try {
            Vec3 muzzle = profile.muzzle();
            Vec3[] hit = new Vec3[1];
            ProjectileSimulator.SimulationResult result = new ProjectileSimulator().simulate(
                    muzzle, profile.direction(), profile.inheritedVelocity(), profile.speed(),
                    profile.gravity(), profile.drag(), profile.quadratic(), false,
                    profile.dragDensity(), MAX_TICKS, level,
                    (previous, current) -> {
                        Vec3 point = traceBlock(level, muzzle, previous.position(), current.position());
                        if (point == null) {
                            return false;
                        }
                        hit[0] = point;
                        return true;
                    });
            if (hit[0] != null) {
                return hit[0];
            }
            // 没撞到方块：从模拟终点向下找地面（甲板也算）
            Vec3 end = result.endPosition();
            Vec3 ground = traceBlock(level, muzzle, end, end.add(0.0D, -256.0D, 0.0D));
            if (ground != null) {
                return ground;
            }
            return end.y < level.getMinBuildHeight() ? null : end;
        } catch (Throwable ignored) {
            // 模拟失败时这次不刷新瞄准，保持上一次朝向
            return null;
        }
    }

    /** 弹道反解的迭代次数上限。 */
    private static final int AIM_ITERATIONS = 8;

    /**
     * 求一门火炮把炮弹打到指定世界坐标所需的炮管方向（世界空间）。
     * <p>
     * 直接对准落点会因重力与阻力打不到，所以这里用与落点预测完全相同的弹道模型，
     * 反复修正瞄准点，直到模拟轨迹在目标水平距离处正好经过目标高度。
     *
     * @return 炮管的世界方向；没有火炮 / 炮弹或该点不可达时返回 null
     */
    @Nullable
    public static Vec3 aimDirection(ServerLevel level, BlockEntity mount, Vec3 target) {
        Profile profile = profile(level, mount);
        if (profile == null || target == null) {
            return null;
        }
        try {
            Vec3 muzzle = profile.muzzle();
            double range = Math.hypot(target.x - muzzle.x, target.z - muzzle.z);
            if (range < 0.5D) {
                // 目标几乎在正上方/正下方，直接指过去
                Vec3 direct = target.subtract(muzzle);
                return direct.lengthSqr() < 1.0E-8D ? null : direct.normalize();
            }
            Vec3 aim = target;
            for (int i = 0; i < AIM_ITERATIONS; i++) {
                Vec3 direction = aim.subtract(muzzle);
                if (direction.lengthSqr() < 1.0E-8D) {
                    return null;
                }
                Vec3 crossing = crossingAtRange(level, profile, direction.normalize(), range);
                if (crossing == null) {
                    return null;
                }
                Vec3 error = target.subtract(crossing);
                aim = aim.add(error);
                // 误差小于 5 厘米就认为已经打中
                if (error.lengthSqr() < 0.0025D) {
                    break;
                }
            }
            Vec3 direction = aim.subtract(muzzle);
            return direction.lengthSqr() < 1.0E-8D ? null : direction.normalize();
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 沿给定方向发射时，水平距离达到 range 的那个点（插值到两刻之间）。 */
    @Nullable
    private static Vec3 crossingAtRange(Level level, Profile profile, Vec3 direction, double range) {
        ProjectileSimulator.SimulationResult result = new ProjectileSimulator().simulate(
                profile.muzzle(), direction, profile.inheritedVelocity(), profile.speed(),
                profile.gravity(), profile.drag(), profile.quadratic(), false,
                profile.dragDensity(), MAX_TICKS, level);
        Vec3 muzzle = profile.muzzle();
        Vec3 previous = muzzle;
        double previousDistance = 0.0D;
        for (com.happysg.radar.targeting.Trajectory.Sample sample : result.samples()) {
            Vec3 position = sample.position();
            double distance = Math.hypot(position.x - muzzle.x, position.z - muzzle.z);
            if (distance >= range) {
                double span = distance - previousDistance;
                double t = span < 1.0E-9D ? 0.0D : (range - previousDistance) / span;
                return previous.add(position.subtract(previous).scale(t));
            }
            previous = position;
            previousDistance = distance;
        }
        return null;
    }

    /** 一段线段上的最近命中：主世界射线 + 物理结构局部射线，取更近的那个。 */
    @Nullable
    private static Vec3 traceBlock(Level level, Vec3 muzzle, Vec3 from, Vec3 to) {
        double nearest = Double.MAX_VALUE;
        Vec3 best = null;
        BlockHitResult world = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, (net.minecraft.world.entity.Entity) null));
        if (world.getType() == HitResult.Type.BLOCK) {
            Vec3 point = world.getLocation();
            if (point.distanceToSqr(muzzle) >= SELF_CLEARANCE * SELF_CLEARANCE) {
                best = point;
                nearest = point.distanceToSqr(from);
            }
        }
        if (ModList.get().isLoaded("sable")) {
            try {
                com.mcl.cbtc.compat.sable.SubLevelTrace.Hit sub =
                        com.mcl.cbtc.compat.sable.SubLevelTrace.trace(level, from, to, muzzle);
                if (sub != null && sub.distanceSqr() < nearest) {
                    best = sub.point();
                }
            } catch (Throwable ignored) {
                // 结构检测失败时保留普通世界命中
            }
        }
        return best;
    }
}
