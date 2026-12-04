package com.mcl.cbtc.client;

import com.happysg.radar.targeting.ProjectileSimulator;
import com.mcl.cbtc.compat.sable.SubLevelTrace;
import java.util.UUID;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

/**
 * 客户端本地弹道模拟。
 * <p>
 * 用服务端同步过来的炮口参数与雷达模组的模拟器，在本地世界逐刻积分；
 * 客户端每收到一次参数只算一次，渲染时直接复用结果，因此没有网络延迟。
 * 物理结构（Sable 子世界）的方块不在主世界坐标上，普通射线检测会直接穿过去，
 * 所以每一段还要额外把线段变换到结构局部再检测一次。
 */
final class ClientImpactPredictor {
    /** 模拟上限（刻）：20 秒足够大口径炮弹落地。 */
    private static final int MAX_TICKS = 400;
    /** 离炮口这么近的命中当作炮管自碰撞忽略（格）。 */
    private static final double SELF_CLEARANCE = 1.0D;

    /**
     * 本地模拟结果：落点、表面法线、入射方向与飞行时间（刻）。
     * <p>
     * 命中物理结构时同时带上结构 UUID 与局部坐标 / 法线 / 入射方向，
     * 渲染时按结构姿态插值，标记就会跟着结构移动、倾斜。
     */
    record Hit(Vec3 point, Vec3 normal, Vec3 direction, int ticks,
               @Nullable UUID subLevelId, @Nullable Vec3 localPoint,
               @Nullable Vec3 localNormal, @Nullable Vec3 localDirection) {
        static Hit world(Vec3 point, Vec3 normal, Vec3 direction) {
            return new Hit(point, normal, direction, 0, null, null, null, null);
        }
    }

    private ClientImpactPredictor() {
    }

    @Nullable
    static Hit compute(Level level, GunnerSightImpact.Shot shot) {
        if (level == null || shot == null) {
            return null;
        }
        Vec3 muzzle = shot.muzzle();
        Hit[] blocked = new Hit[1];
        Vec3[] blockedDirection = new Vec3[1];
        ProjectileSimulator.SimulationResult result = new ProjectileSimulator().simulate(
                muzzle, shot.direction(), shot.inheritedVelocity(), shot.speed(), shot.gravity(),
                shot.drag(), shot.quadratic(), false, shot.dragDensity(), MAX_TICKS, level,
                (previous, current) -> {
                    Vec3 from = previous.position();
                    Vec3 to = current.position();
                    Hit hit = trace(level, muzzle, from, to);
                    if (hit == null) {
                        return false;
                    }
                    blocked[0] = hit;
                    blockedDirection[0] = to.subtract(from);
                    return true;
                });
        if (blocked[0] != null) {
            Hit hit = blocked[0];
            Vec3 direction = blockedDirection[0] == null ? new Vec3(0.0D, -1.0D, 0.0D)
                    : blockedDirection[0];
            return new Hit(hit.point(), hit.normal(), direction, result.ticks(),
                    hit.subLevelId(), hit.localPoint(), hit.localNormal(), hit.localDirection());
        }
        // 没撞到方块：从模拟终点向下找地面
        Vec3 end = result.endPosition();
        Hit ground = trace(level, muzzle, end, end.add(0.0D, -256.0D, 0.0D));
        if (ground != null) {
            return new Hit(ground.point(), ground.normal(), new Vec3(0.0D, -1.0D, 0.0D),
                    result.ticks(), ground.subLevelId(), ground.localPoint(), ground.localNormal(),
                    ground.localDirection());
        }
        // 兜底：落在虚空上方时至少给出模拟终点，避免完全看不到标记
        if (end.y < level.getMinBuildHeight()) {
            return null;
        }
        return Hit.world(end, new Vec3(0.0D, 1.0D, 0.0D), new Vec3(0.0D, -1.0D, 0.0D));
    }

    /**
     * 一段线段上的最近命中：先做普通世界射线，再把线段变换到每个物理结构的局部空间检测，
     * 取更近的那个。结构方块存在独立的存储区坐标里，主世界射线是碰不到它们的。
     */
    @Nullable
    private static Hit trace(Level level, Vec3 muzzle, Vec3 from, Vec3 to) {
        double nearest = Double.MAX_VALUE;
        Hit best = null;
        BlockHitResult world = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, (net.minecraft.world.entity.Entity) null));
        if (world.getType() == HitResult.Type.BLOCK) {
            Vec3 point = world.getLocation();
            if (point.distanceToSqr(muzzle) >= SELF_CLEARANCE * SELF_CLEARANCE) {
                Direction face = world.getDirection();
                best = Hit.world(point, new Vec3(face.getStepX(), face.getStepY(), face.getStepZ()),
                        to.subtract(from));
                nearest = point.distanceToSqr(from);
            }
        }
        if (ModList.get().isLoaded("sable")) {
            try {
                SubLevelTrace.Hit sub = SubLevelTrace.trace(level, from, to, muzzle);
                if (sub != null && sub.distanceSqr() < nearest) {
                    best = new Hit(sub.point(), sub.normal(), to.subtract(from), 0,
                            sub.subLevelId(), sub.localPoint(), sub.localNormal(), sub.localDirection());
                }
            } catch (Throwable ignored) {
                // 结构检测失败时保留普通世界命中
            }
        }
        return best;
    }
}
