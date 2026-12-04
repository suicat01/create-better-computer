package com.mcl.cbtc.compat.sable;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import java.util.UUID;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 物理结构（Sable 子世界）的射线检测。
 * <p>
 * 结构的方块存放在独立的存储区坐标里，主世界射线碰不到它们，
 * 必须先把线段逆变换到结构局部空间再检测。刚体变换下直线仍是直线，
 * 因此局部射线检测与真实碰撞一致；命中点 / 法线再变换回主世界使用。
 */
public final class SubLevelTrace {
    /** 离炮口这么近的命中当作炮管自碰撞忽略（格）。 */
    private static final double SELF_CLEARANCE = 1.0D;

    /**
     * 物理结构上的射线命中：世界坐标 + 结构局部坐标。
     * <p>
     * {@code distanceSqr} 是局部空间里命中点到线段起点的距离平方，刚体变换下与世界空间等距，
     * 可以直接用来在不同结构之间比较远近。
     */
    public record Hit(Vec3 point, Vec3 normal, UUID subLevelId, Vec3 localPoint,
                      Vec3 localNormal, Vec3 localDirection, double distanceSqr) {
    }

    private SubLevelTrace() {
    }

    /**
     * 把一段世界线段变换到每个结构的局部空间做方块射线检测，返回最近的结构命中。
     *
     * @param muzzle 炮口世界坐标；离它 1 格内的命中会被忽略，避免炮管自碰撞
     */
    @Nullable
    public static Hit trace(Level level, Vec3 from, Vec3 to, Vec3 muzzle) {
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return null;
        }
        Hit best = null;
        for (SubLevel sub : container.getAllSubLevels()) {
            LevelPlot plot = sub.getPlot();
            if (plot == null) {
                continue;
            }
            Pose3dc pose = sub.logicalPose();
            Vec3 localFrom = pose.transformPositionInverse(from);
            Vec3 localTo = pose.transformPositionInverse(to);
            // 存储区里各结构的地块是并排的，先把线段裁到本结构自己的地块范围，
            // 避免射线在别人的地块上提前停下
            double[] span = spanInPlot(level, plot, localFrom, localTo);
            if (span == null) {
                continue;
            }
            Vec3 localDelta = localTo.subtract(localFrom);
            Vec3 clipFrom = localFrom.add(localDelta.scale(span[0]));
            Vec3 clipTo = localFrom.add(localDelta.scale(span[1]));
            BlockHitResult hit = level.clip(new ClipContext(clipFrom, clipTo,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                    (net.minecraft.world.entity.Entity) null));
            if (hit.getType() != HitResult.Type.BLOCK) {
                continue;
            }
            Vec3 localPoint = hit.getLocation();
            if (!plot.contains(localPoint)) {
                continue;
            }
            Vec3 worldPoint = pose.transformPosition(localPoint);
            if (worldPoint.distanceToSqr(muzzle) < SELF_CLEARANCE * SELF_CLEARANCE) {
                continue;
            }
            double distance = localPoint.distanceToSqr(localFrom);
            if (best != null && distance >= best.distanceSqr()) {
                continue;
            }
            Direction face = hit.getDirection();
            Vec3 localNormal = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
            Vec3 worldNormal = pose.transformNormal(localNormal).normalize();
            best = new Hit(worldPoint, worldNormal, sub.getUniqueId(), localPoint, localNormal,
                    localTo.subtract(localFrom), distance);
        }
        return best;
    }

    /**
     * 线段与结构地块包围盒的相交参数范围（0~1）；不相交时返回 null。
     * 地块在存储区里是一块独立的大坐标区域，先裁掉区外部分，射线就只会落在本结构上。
     */
    @Nullable
    private static double[] spanInPlot(Level level, LevelPlot plot, Vec3 from, Vec3 to) {
        ChunkPos min = plot.getChunkMin();
        ChunkPos max = plot.getChunkMax();
        double[] origins = {from.x, from.y, from.z};
        double[] deltas = {to.x - from.x, to.y - from.y, to.z - from.z};
        double[] lower = {min.getMinBlockX(), level.getMinBuildHeight(), min.getMinBlockZ()};
        double[] upper = {max.getMaxBlockX() + 1.0D, level.getMaxBuildHeight(),
                max.getMaxBlockZ() + 1.0D};
        double start = 0.0D;
        double end = 1.0D;
        for (int axis = 0; axis < 3; axis++) {
            if (Math.abs(deltas[axis]) < 1.0E-9D) {
                if (origins[axis] < lower[axis] || origins[axis] > upper[axis]) {
                    return null;
                }
                continue;
            }
            double near = (lower[axis] - origins[axis]) / deltas[axis];
            double far = (upper[axis] - origins[axis]) / deltas[axis];
            if (near > far) {
                double swap = near;
                near = far;
                far = swap;
            }
            start = Math.max(start, near);
            end = Math.min(end, far);
            if (start > end) {
                return null;
            }
        }
        return new double[]{start, end};
    }
}
