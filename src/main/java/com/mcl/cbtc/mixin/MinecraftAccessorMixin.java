package com.mcl.cbtc.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * 允许临时替换主渲染目标。
 * <p>
 * 摄像头离屏渲染时，极佳画质的云 / 天气 / 物品合成会调用
 * {@code Minecraft#getMainRenderTarget().bindWrite(...)}，把内容画到玩家主画面上，
 * 造成主画面地平线黑带。渲染期间把“主目标”换成摄像头贴图，画完再换回来。
 */
@Mixin(Minecraft.class)
public interface MinecraftAccessorMixin {
    @Accessor("mainRenderTarget")
    RenderTarget cbtc$getMainRenderTarget();

    @Mutable
    @Accessor("mainRenderTarget")
    void cbtc$setMainRenderTarget(RenderTarget target);
}
