package com.mcl.cbtc.mixin;

import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.culling.Frustum;
import com.mojang.blaze3d.pipeline.RenderTarget;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * 临时关闭「极佳画质」的延迟渲染目标。
 * <p>
 * 旅行者摄像头要额外渲染一遍世界。极佳画质下云、天气、物品等会先画到主渲染目标再合成，
 * 直接渲染到摄像头贴图时会出现天空/云缺失、地面空洞；这里在摄像头渲染期间把这些目标置空，
 * 让世界直接画进当前绑定的贴图，渲染完再恢复。
 */
@Mixin(LevelRenderer.class)
public interface LevelRendererAccessorMixin {
    @Accessor("cloudsTarget")
    @Nullable
    RenderTarget cbtc$getCloudsTarget();

    @Accessor("cloudsTarget")
    void cbtc$setCloudsTarget(@Nullable RenderTarget target);

    @Accessor("weatherTarget")
    @Nullable
    RenderTarget cbtc$getWeatherTarget();

    @Accessor("weatherTarget")
    void cbtc$setWeatherTarget(@Nullable RenderTarget target);

    @Accessor("itemEntityTarget")
    @Nullable
    RenderTarget cbtc$getItemEntityTarget();

    @Accessor("itemEntityTarget")
    void cbtc$setItemEntityTarget(@Nullable RenderTarget target);

    @Accessor("particlesTarget")
    @Nullable
    RenderTarget cbtc$getParticlesTarget();

    @Accessor("particlesTarget")
    void cbtc$setParticlesTarget(@Nullable RenderTarget target);

    @Accessor("translucentTarget")
    @Nullable
    RenderTarget cbtc$getTranslucentTarget();

    @Accessor("translucentTarget")
    void cbtc$setTranslucentTarget(@Nullable RenderTarget target);

    @Accessor("entityTarget")
    @Nullable
    RenderTarget cbtc$getEntityTarget();

    @Accessor("entityTarget")
    void cbtc$setEntityTarget(@Nullable RenderTarget target);

    @Accessor("entityEffect")
    @Nullable
    PostChain cbtc$getEntityEffect();

    @Accessor("entityEffect")
    void cbtc$setEntityEffect(@Nullable PostChain effect);

    @Accessor("transparencyChain")
    @Nullable
    PostChain cbtc$getTransparencyChain();

    @Accessor("transparencyChain")
    void cbtc$setTransparencyChain(@Nullable PostChain chain);

    @Accessor("capturedFrustum")
    void cbtc$setCapturedFrustum(@Nullable Frustum frustum);

    @Accessor("captureFrustum")
    void cbtc$setCaptureFrustum(boolean value);
}
