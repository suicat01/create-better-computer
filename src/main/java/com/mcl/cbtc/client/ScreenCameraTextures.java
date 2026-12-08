package com.mcl.cbtc.client;

import com.mcl.cbtc.block.TravelerBlock;
import com.mcl.cbtc.blockentity.TravelerBlockEntity;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

/**
 * CB 屏幕的「旅行者实时摄像头」画面。
 * <p>
 * 屏幕渲染时按媒体里的 {@code traveler:<dim>|<x>|<y>|<z>} 取一张实时贴图；
 * 每张摄像头贴图对应一个 {@link TextureTarget}，在关卡渲染结束后按旅行者的
 * 位置 / 朝向 / 视场角把世界重新渲染进目标，再作为普通贴图画到屏幕上。
 * 摄像头画面按 10fps 刷新，避免每帧都多渲染一遍世界。
 */
public final class ScreenCameraTextures {
    /** 同一台摄像头的最小刷新间隔（毫秒）。 */
    private static final long CAPTURE_INTERVAL_MS = 66L;
    /** 超过这么久没被屏幕请求就释放贴图。 */
    private static final long IDLE_TIMEOUT_MS = 10_000L;
    /** 请求后多久内仍算「屏幕可见」，用于挑选需要渲染的摄像头。 */
    private static final long REQUEST_WINDOW_MS = 500L;

    private static final Map<String, CameraTexture> TEXTURES = new HashMap<>();
    /** 服务端下发的世界位姿，按 {@code dim|x|y|z} 索引；物理结构里的镜头靠它跟随结构。 */
    private static final Map<String, SyncedPose> POSES = new HashMap<>();
    private static long nextId;
    /** 防止重入：摄像头渲染会再次触发 RenderLevelStageEvent。 */
    private static boolean capturing;
    /** 渲染失败后的冷却时间，避免每帧重复尝试导致崩溃循环。 */
    private static long nextRetryAt;

    private ScreenCameraTextures() {
    }

    /** 接收服务端下发的摄像头世界位姿。 */
    public static void acceptPose(com.mcl.cbtc.network.CameraPosePayload payload) {
        POSES.put(poseKey(payload.dimension(), payload.pos()),
                new SyncedPose(payload.x(), payload.y(), payload.z(), payload.yaw(), payload.pitch(),
                        payload.fov(), System.currentTimeMillis()));
    }

    private static String poseKey(String dimension, BlockPos pos) {
        return dimension + "|" + pos.getX() + "|" + pos.getY() + "|" + pos.getZ();
    }

    private static SyncedPose freshPose(String videoId, long now) {
        if (videoId == null || !videoId.startsWith("traveler:")) {
            return null;
        }
        SyncedPose pose = POSES.get(videoId.substring("traveler:".length()));
        // 位姿断流（走远 / 结构卸载）时退回本地推算
        return pose == null || now - pose.receivedAt > 1500L ? null : pose;
    }

    private record SyncedPose(double x, double y, double z, float yaw, float pitch, int fov,
                              long receivedAt) {
    }

    /**
     * 供屏幕渲染器调用：返回实时画面贴图；维度不同 / 区块未加载时返回 null。
     *
     * @param requestedWidth 屏幕希望的分辨率宽度，实际会夹在 256–1024 之间
     */
    public static ResourceLocation texture(String videoId, int requestedWidth, boolean requestCapture) {
        CameraSource source = CameraSource.parse(videoId);
        if (source == null) {
            return null;
        }
        Minecraft minecraft = Minecraft.getInstance();
        Level level = minecraft.level;
        if (level == null || !level.dimension().location().toString().equals(source.dimension())) {
            return null;
        }
        long now = System.currentTimeMillis();
        // 有服务端位姿时不需要客户端区块已加载（物理结构存储区可能不在玩家附近）
        if (freshPose(videoId, now) == null && !level.isLoaded(source.pos())) {
            return null;
        }
        CameraTexture texture = TEXTURES.get(videoId);
        if (texture == null) {
            texture = create(videoId, source);
            TEXTURES.put(videoId, texture);
        }
        int width = Math.max(256, Math.min(1024, requestedWidth));
        texture.desiredWidth = width;
        texture.desiredHeight = Math.max(144, Math.round(width * 9.0F / 16.0F));
        // 屏幕被挡住时不再请求新画面，省掉一次完整的额外世界渲染
        if (requestCapture) {
            texture.lastRequest = now;
        }
        return texture.textureId;
    }

    /**
     * 一整帧渲染完成后再把世界从摄像头视角渲染进贴图。
     * <p>
     * 不能放在 RenderLevelStageEvent.AFTER_LEVEL：本机装了 Veil（Sable 的渲染管线），
     * 它会在 AFTER_LEVEL 之后才把整个世界合成到屏幕，此时额外调用一次 renderLevel
     * 会被它的管线接管 / 污染全局状态，主画面地平线上会出现一条黑带。
     * 放到 RenderFrameEvent.Post 后，本帧已经彻底结束，离屏渲染与主画面互不影响。
     */
    public static void onRenderFrame(net.neoforged.neoforge.client.event.RenderFrameEvent.Post event) {
        if (capturing) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null || TEXTURES.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        evictIdle(now);
        if (now < nextRetryAt) {
            return;
        }
        CameraTexture due = null;
        for (CameraTexture texture : TEXTURES.values()) {
            if (now - texture.lastRequest > REQUEST_WINDOW_MS) {
                continue;
            }
            // 创建 RenderTarget 会改变 GL 绑定，放在主画面渲染结束后再创建
            if (texture.target == null) {
                ensureTarget(texture);
            }
            if (now - texture.lastCapture < captureInterval(minecraft, texture)) {
                continue;
            }
            if (due == null || texture.lastCapture < due.lastCapture) {
                due = texture;
            }
        }
        if (due == null) {
            return;
        }
        capturing = true;
        try {
            capture(minecraft, due, event.getPartialTick());
        } catch (Throwable error) {
            // 摄像头渲染失败时释放这张贴图并冷却一段时间，避免每帧重复报错
            nextRetryAt = System.currentTimeMillis() + 5000L;
            release(due);
            TEXTURES.remove(due.videoId);
            com.mcl.cbtc.CreateBetterComputer.LOGGER.debug("旅行者摄像头渲染失败：{}", error.toString());
        } finally {
            minecraft.getMainRenderTarget().bindWrite(true);
            capturing = false;
        }
    }

    /**
     * 根据摄像头离玩家的远近决定刷新间隔：近距离保持流畅，远距离降低刷新，
     * 避免看不到细节的小屏幕也每帧重渲染一遍世界。
     */
    private static long captureInterval(Minecraft minecraft, CameraTexture texture) {
        if (minecraft.player == null) {
            return CAPTURE_INTERVAL_MS;
        }
        BlockPos worldPos = com.mcl.cbtc.device.Devices.projectPos(minecraft.level, texture.source.pos());
        double distance = minecraft.player.position().distanceTo(Vec3.atCenterOf(worldPos));
        if (distance <= 16.0D) {
            return 50L;
        }
        if (distance <= 32.0D) {
            return 100L;
        }
        if (distance <= 64.0D) {
            return 200L;
        }
        return 500L;
    }

    /** 断线 / 退出世界时释放所有目标。 */
    public static void clear() {
        for (CameraTexture texture : new ArrayList<>(TEXTURES.values())) {
            release(texture);
        }
        TEXTURES.clear();
        POSES.clear();
    }

    private static CameraTexture create(String videoId, CameraSource source) {
        return new CameraTexture(videoId, source);
    }

    /** 延迟到渲染阶段之外创建 RenderTarget，避免打断正在进行的关卡渲染。 */
    private static void ensureTarget(CameraTexture texture) {
        int width = Math.max(256, texture.desiredWidth);
        int height = Math.max(144, texture.desiredHeight);
        if (texture.target == null) {
            TextureTarget target = new TextureTarget(width, height, true, false);
            target.setFilterMode(org.lwjgl.opengl.GL11.GL_LINEAR);
            TargetTexture wrapped = new TargetTexture(target);
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("cbtc",
                    "dynamic/camera_" + nextId++);
            Minecraft.getInstance().getTextureManager().register(id, wrapped);
            texture.target = target;
            texture.texture = wrapped;
            texture.textureId = id;
            return;
        }
        // 屏幕尺寸变化较大时跟随调整分辨率；小幅变化不重建，避免闪烁
        if (Math.abs(texture.target.width - width) > width * 0.25F) {
            texture.target.resize(width, height, false);
        }
    }

    private static void evictIdle(long now) {
        Iterator<Map.Entry<String, CameraTexture>> iterator = TEXTURES.entrySet().iterator();
        while (iterator.hasNext()) {
            CameraTexture texture = iterator.next().getValue();
            if (now - texture.lastRequest > IDLE_TIMEOUT_MS) {
                release(texture);
                iterator.remove();
            }
        }
        POSES.entrySet().removeIf(entry -> now - entry.getValue().receivedAt > 5000L);
    }

    private static void release(CameraTexture texture) {
        try {
            if (texture.target != null) {
                texture.target.destroyBuffers();
            }
        } catch (Throwable ignored) {
        }
    }

    private static void capture(Minecraft minecraft, CameraTexture texture, DeltaTracker deltaTracker) {
        if (texture.target == null) {
            return;
        }
        Level level = minecraft.level;
        BlockPos pos = texture.source.pos();
        long now = System.currentTimeMillis();
        SyncedPose synced = freshPose(texture.videoId, now);
        BlockState state = level.getBlockState(pos);
        boolean hasState = state.getBlock() instanceof TravelerBlock;
        Vec3 eye;
        float yaw;
        float pitch;
        int fov;
        if (hasState) {
            // 朝向始终用客户端能看到的状态计算：和玩家看到的镜头方向保持一致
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
            // 45° 斜向：模型元素绕 Y 轴 -45°，对应偏航角 +45°
            if (diagonal) {
                baseYaw += 45.0F;
            }
            double yawRadians = Math.toRadians(baseYaw);
            Vec3 localLook = new Vec3(-Math.sin(yawRadians), 0.0D, Math.cos(yawRadians));
            double eyeHeight = mount == TravelerBlock.Mount.FLOOR ? 5 / 16.0D : 11 / 16.0D;
            // 镜头再向外挪一点，避免近平面把机身自己的边缘剪进画面
            double forward = mount == TravelerBlock.Mount.WALL ? 0.12D : 3 / 16.0D + 0.12D;
            Vec3 localEye = new Vec3(pos.getX() + 0.5D, pos.getY() + eyeHeight, pos.getZ() + 0.5D)
                    .add(localLook.scale(forward));
            com.mcl.cbtc.device.Devices.CameraPose pose =
                    com.mcl.cbtc.device.Devices.projectCameraPose(level, pos, localEye, localLook);
            Vec3 look = pose.look();
            yaw = (float) Math.toDegrees(Math.atan2(-look.x, look.z));
            pitch = (float) Math.toDegrees(-Math.asin(Math.max(-1.0D, Math.min(1.0D, look.y))));
            if (synced != null) {
                // 位置用服务端的权威投影：物理结构移动时画面跟着动
                eye = new Vec3(synced.x(), synced.y(), synced.z());
                fov = synced.fov();
            } else {
                eye = pose.eye();
                fov = TravelerBlockEntity.fovAt(level, pos);
            }
        } else if (synced != null) {
            // 结构存储区在客户端没加载时，只能用服务端下发的完整位姿
            eye = new Vec3(synced.x(), synced.y(), synced.z());
            yaw = synced.yaw();
            pitch = synced.pitch();
            fov = synced.fov();
        } else {
            throw new IllegalStateException("camera unavailable");
        }

        ArmorStand stand = new ArmorStand(EntityType.ARMOR_STAND, level);
        double feetY = eye.y - stand.getEyeHeight();
        stand.setPos(eye.x, feetY, eye.z);
        stand.xo = eye.x;
        stand.yo = feetY;
        stand.zo = eye.z;
        stand.setYRot(yaw);
        stand.setXRot(pitch);
        stand.yRotO = yaw;
        stand.xRotO = pitch;

        float partialTick = deltaTracker.getGameTimeDeltaPartialTick(true);
        Camera camera = new Camera();
        camera.setup(level, stand, false, false, partialTick);
        // 直接把位姿覆盖成镜头的精确值：
        // 其他模组会在 ComputeCameraAngles 里按玩家视角改写角度，导致画面倾斜 / 抖动 / 拍到机身
        com.mcl.cbtc.mixin.CameraAccessorMixin accessor =
                (com.mcl.cbtc.mixin.CameraAccessorMixin) (Object) camera;
        accessor.cbtc$setRotation(yaw, pitch, 0.0F);
        accessor.cbtc$setPosition(eye.x, eye.y, eye.z);
        Matrix4f view = new Matrix4f().rotation(camera.rotation().conjugate(new Quaternionf()));
        // 摄像头画面不需要看太远，但远平面必须覆盖云层高度（y≈192），否则云和天空会被裁掉
        float far = Math.min(Math.max(256.0F, minecraft.gameRenderer.getDepthFar()), 384.0F);
        Matrix4f projection = new Matrix4f().perspective(
                (float) Math.toRadians(fov), texture.target.width / (float) texture.target.height,
                0.1F, far);

        com.mcl.cbtc.mixin.LevelRendererAccessorMixin levelAccessor =
                (com.mcl.cbtc.mixin.LevelRendererAccessorMixin) (Object) minecraft.levelRenderer;
        // 关键：把渲染系统的投影矩阵也换成摄像头投影。
        // 地形 / 实体 / 天空的着色器都读 RenderSystem 的投影，只传参数不设置的话
        // 实体和天空会按玩家视角的投影绘制，出现错位和天空异常。
        Matrix4f oldProjection = new Matrix4f(RenderSystem.getProjectionMatrix());
        // 雾的颜色 / 范围也会被嵌套渲染改写；离屏渲染结束后必须原样还原，
        // 否则会残留到之后的绘制中，主画面地平线出现一条黑带
        float[] fogColor = RenderSystem.getShaderFogColor().clone();
        float oldFogStart = RenderSystem.getShaderFogStart();
        float oldFogEnd = RenderSystem.getShaderFogEnd();
        com.mojang.blaze3d.shaders.FogShape oldFogShape = RenderSystem.getShaderFogShape();
        // 极佳画质下 renderLevel 会把云 / 天气 / 物品合成回 Minecraft#getMainRenderTarget，
        // 渲染期间把主目标临时换成摄像头贴图，避免污染玩家主画面
        com.mcl.cbtc.mixin.MinecraftAccessorMixin minecraftAccessor =
                (com.mcl.cbtc.mixin.MinecraftAccessorMixin) (Object) minecraft;
        com.mojang.blaze3d.pipeline.RenderTarget savedMainTarget =
                minecraftAccessor.cbtc$getMainRenderTarget();
        boolean swapped = false;
        texture.target.bindWrite(true);
        try {
            minecraftAccessor.cbtc$setMainRenderTarget(texture.target);
            swapped = true;
            minecraft.gameRenderer.resetProjectionMatrix(projection);
            // 地平线以外的虚空/未加载区域用当前雾色清屏。
            // 用纯天空色会和远处被雾化的地形对不上，留下一条深色横带。
            // 注意 copy：renderLevel 会原地改写这个静态数组，不能直接持有引用
            RenderSystem.clearColor(fogColor[0], fogColor[1], fogColor[2], 1.0F);
            // 清掉可能残留的玩家视角视锥，确保按摄像头视锥裁剪区块
            levelAccessor.cbtc$setCapturedFrustum(null);
            levelAccessor.cbtc$setCaptureFrustum(false);
            minecraft.levelRenderer.killFrustum();
            minecraft.levelRenderer.prepareCullFrustum(camera.getPosition(), view, projection);
            minecraft.levelRenderer.renderLevel(deltaTracker, false, camera,
                    minecraft.gameRenderer, minecraft.gameRenderer.lightTexture(), view, projection);
        } finally {
            if (swapped) {
                minecraftAccessor.cbtc$setMainRenderTarget(savedMainTarget);
            }
            savedMainTarget.bindWrite(true);
            minecraft.gameRenderer.resetProjectionMatrix(oldProjection);
            // 恢复成渲染前主画面的清屏色（雾色），不能恢复成黑色，
            // 否则主画面的地平线接缝会变成黑带
            RenderSystem.clearColor(fogColor[0], fogColor[1], fogColor[2], 1.0F);
            RenderSystem.setShaderFogColor(fogColor[0], fogColor[1], fogColor[2]);
            RenderSystem.setShaderFogStart(oldFogStart);
            RenderSystem.setShaderFogEnd(oldFogEnd);
            RenderSystem.setShaderFogShape(oldFogShape);
            levelAccessor.cbtc$setCapturedFrustum(null);
            levelAccessor.cbtc$setCaptureFrustum(false);
        }
        texture.lastCapture = System.currentTimeMillis();
    }

    /** 把 RenderTarget 的颜色贴图包装成 TextureManager 可识别的贴图。 */
    private static final class TargetTexture extends AbstractTexture {
        private final TextureTarget target;

        private TargetTexture(TextureTarget target) {
            this.target = target;
        }

        @Override
        public int getId() {
            return target.getColorTextureId();
        }

        @Override
        public void load(ResourceManager resourceManager) {
        }

        @Override
        public void close() {
            target.destroyBuffers();
        }
    }

    private static final class CameraTexture {
        private final String videoId;
        private final CameraSource source;
        private TextureTarget target;
        @SuppressWarnings("unused")
        private TargetTexture texture;
        private ResourceLocation textureId;
        private int desiredWidth = 320;
        private int desiredHeight = 180;
        private long lastRequest;
        private long lastCapture;

        private CameraTexture(String videoId, CameraSource source) {
            this.videoId = videoId;
            this.source = source;
        }
    }

    /** 解析 {@code traveler:<dim>|<x>|<y>|<z>}。 */
    private record CameraSource(String dimension, BlockPos pos) {
        private static CameraSource parse(String videoId) {
            if (videoId == null || !videoId.startsWith("traveler:")) {
                return null;
            }
            String[] parts = videoId.substring("traveler:".length()).split("\\|");
            if (parts.length != 4) {
                return null;
            }
            try {
                return new CameraSource(parts[0], new BlockPos(Integer.parseInt(parts[1]),
                        Integer.parseInt(parts[2]), Integer.parseInt(parts[3])));
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
    }
}
