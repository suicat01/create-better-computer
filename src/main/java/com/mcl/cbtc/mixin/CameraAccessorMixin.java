package com.mcl.cbtc.mixin;

import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * 允许直接设置相机位姿。
 * <p>
 * 旅行者摄像头需要精确的镜头位置 / 朝向。走 {@code Camera#setup} 时，其他模组会在
 * {@code ViewportEvent.ComputeCameraAngles} 里改写角度（玩家视角晃动、结构旋转等），
 * 导致摄像头画面倾斜、抖动甚至拍到机身；这里在 setup 之后直接把位姿覆盖掉。
 */
@Mixin(Camera.class)
public interface CameraAccessorMixin {
    @Invoker("setRotation")
    void cbtc$setRotation(float yaw, float pitch, float roll);

    @Invoker("setPosition")
    void cbtc$setPosition(double x, double y, double z);
}
