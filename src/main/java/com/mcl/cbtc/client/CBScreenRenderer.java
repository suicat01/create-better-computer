package com.mcl.cbtc.client;

import com.mcl.cbtc.blockentity.CBScreenBlockEntity;
import com.mcl.cbtc.client.media.ScreenVideoPlayer;
import com.mcl.cbtc.client.media.ScreenVideoPlayers;
import com.mcl.cbtc.media.ScreenMediaView;
import com.mcl.cbtc.media.ScreenTextView;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * 在 CB 屏幕上绘制视频。
 * <p>
 * 只有屏幕组的左上角那格负责绘制整块大屏：把视频矩形按中心点旋转、缩放，
 * 再用屏幕矩形裁剪，得到最终可见的多边形。这样视频超出屏幕的部分不会被画到墙外。
 */
public class CBScreenRenderer implements BlockEntityRenderer<CBScreenBlockEntity> {
    /**
     * 屏幕模型的外框在 z=0~1 像素，屏幕面板正面在 z=1 像素（相对方块正面内凹 1 像素）。
     * 视频画在 0.44 格处，比面板再靠前一点点，既不会陷进面板，也不会盖住外框。
     */
    private static final double FACE_OFFSET = 0.44D;

    public CBScreenRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(CBScreenBlockEntity blockEntity, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight, int packedOverlay) {
        ScreenMediaClient.Group group = ScreenMediaClient.at(blockEntity.getBlockPos());
        if (group == null || !group.master().equals(blockEntity.getBlockPos())
                || (group.media().isEmpty() && group.texts().isEmpty())) {
            return;
        }
        int groupWidth = Math.max(1, group.width() * 16);
        int groupHeight = Math.max(1, group.height() * 16);
        Vec3 masterCenter = Vec3.atCenterOf(group.master());
        Direction facing = group.facing();
        Direction right = facing.getCounterClockWise();
        double baseX = group.master().getX();
        double baseY = group.master().getY();
        double baseZ = group.master().getZ();

        // 先按图层画所有视频
        List<ScreenMediaView> medias = new ArrayList<>(group.media());
        medias.sort(java.util.Comparator.comparingInt(ScreenMediaView::layer)
                .thenComparing(ScreenMediaView::number));
        for (int i = 0; i < medias.size(); i++) {
            ScreenMediaView media = medias.get(i);
            if (media.hidden()) {
                continue;
            }
            double faceOffset = FACE_OFFSET + Math.min(0.04D, i * 0.005D);
            if (media.width() <= 0 || media.height() <= 0 || media.frames() <= 0) {
                continue;
            }
            // 旅行者实时摄像头：直接取实时贴图，不走视频解码
            if ("traveler".equals(media.format())) {
                // 分辨率跟着屏幕尺寸走；屏幕被挡住时暂停刷新，省掉一次额外世界渲染
                ResourceLocation live = ScreenCameraTextures.texture(media.videoId(), groupWidth * 12,
                        isFeedVisible(blockEntity, masterCenter));
                if (live == null) {
                    continue;
                }
                drawMedia(poseStack, buffer, live, media, groupWidth, groupHeight,
                        masterCenter, right, facing, baseX, baseY, baseZ, faceOffset, true);
                continue;
            }
            ScreenVideoPlayer player = ScreenVideoPlayers.playerFor(media, group.master());
            if (player == null) {
                continue;
            }
            double seconds = ScreenMediaClient.currentSeconds(group, media, partialTick);
            // 用小数帧位置，播放时在相邻两帧间插值，让 24/30fps 视频在 60fps 屏幕上更顺滑
            double framePosition = seconds * Math.max(1, media.fps());
            framePosition = Math.max(0.0D, Math.min(Math.max(0, media.frames() - 1), framePosition));
            // 纹理按屏幕方块尺寸取 12 倍像素：既不会像 1 倍那样像素风，也不会每帧上传 720p 造成抽帧
            int textureWidth = Math.min(1280, Math.max(256, groupWidth * 12));
            int textureHeight = Math.min(1280, Math.max(256, groupHeight * 12));
            player.requestFrame(framePosition, textureWidth, textureHeight,
                    media.playing() && media.fps() < 48);
            ResourceLocation texture = player.textureId();
            if (texture == null) {
                continue;
            }
            drawMedia(poseStack, buffer, texture, media, groupWidth, groupHeight,
                    masterCenter, right, facing, baseX, baseY, baseZ, faceOffset, false);
        }

        // 再画文字：被更高图层视频完全包含的文字直接不画（当作被盖住），
        // 其余文字始终画在所有视频之上，避免文字和视频的深度互相穿插。
        List<ScreenTextView> texts = new ArrayList<>(group.texts());
        texts.removeIf(ScreenTextView::hidden);
        texts.sort(java.util.Comparator.comparingInt(ScreenTextView::layer)
                .thenComparing(ScreenTextView::number));
        for (int i = 0; i < texts.size(); i++) {
            ScreenTextView text = texts.get(i);
            // 中心点离开屏幕就直接不画（相当于隐藏），不再像以前那样夹在屏幕边缘
            if (text.centerX() < 0.0D || text.centerX() > 1.0D
                    || text.centerY() < 0.0D || text.centerY() > 1.0D) {
                continue;
            }
            if (coveredByHigherMedia(group, text, groupWidth, groupHeight)) {
                continue;
            }
            drawText(poseStack, buffer, text, groupWidth, groupHeight, facing,
                    FACE_OFFSET + 0.01D + Math.min(0.02D, i * 0.002D));
        }
    }

    /** 是否有图层更高、且画面包含文字中心的视频：有就认为文字被这块视频盖住了。 */
    private static boolean coveredByHigherMedia(ScreenMediaClient.Group group, ScreenTextView text,
                                                int groupWidth, int groupHeight) {
        for (ScreenMediaView media : group.media()) {
            if (media.hidden()) {
                continue;
            }
            if (media.layer() <= text.layer() || media.width() <= 0 || media.height() <= 0) {
                continue;
            }
            double scale = Math.max(0.01D, media.scale());
            double halfWidth;
            double halfHeight;
            if (media.forceFill()) {
                halfWidth = groupWidth * scale / 2.0D;
                halfHeight = groupHeight * scale / 2.0D;
            } else {
                double fit = Math.min(groupWidth / (double) media.width(),
                        groupHeight / (double) media.height());
                halfWidth = media.width() * fit * scale / 2.0D;
                halfHeight = media.height() * fit * scale / 2.0D;
            }
            double radians = Math.toRadians(media.rotation());
            double cos = Math.cos(radians);
            double sin = Math.sin(radians);
            double dx = (text.centerX() - media.centerX()) * groupWidth;
            double dy = (text.centerY() - media.centerY()) * groupHeight;
            double localX = dx * cos + dy * sin;
            double localY = -dx * sin + dy * cos;
            if (Math.abs(localX) <= halfWidth && Math.abs(localY) <= halfHeight) {
                return true;
            }
        }
        return false;
    }

    /** 文本画在视频之上：同一套位置 / 旋转 / 缩放，另外叠加字号。 */
    /** 画一段文本：同一套位置 / 旋转 / 缩放，另外叠加字号与图层前后偏移。 */
    private static void drawText(PoseStack poseStack, MultiBufferSource buffer, ScreenTextView text,
                                 int groupWidth, int groupHeight, Direction facing, double faceOffset) {
        if (text.text() == null || text.text().isEmpty()) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        poseStack.pushPose();
        // 与告示牌一致的朝向：+X 为观察者右侧，+Y 为世界上方，+Z 指向观察者
        poseStack.translate(0.5D, 0.5D, 0.5D);
        poseStack.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
        // 记录屏幕所在平面的坐标系：这里 x∈[-0.5, 宽/16-0.5]、y∈[0.5-高/16, 0.5] 就是屏幕矩形
        Matrix4f planeMatrix = new Matrix4f(poseStack.last().pose());
        double x = text.centerX() * groupWidth / 16.0D - 0.5D;
        double y = 0.5D - text.centerY() * groupHeight / 16.0D;
        poseStack.translate(x, y, faceOffset);
        // 下面的 Y 轴翻转（scale 的 -fontScale）已经抵消了屏幕坐标的 y 向下，
        // 所以这里直接用正向角度就能和视频一样呈顺时针旋转。
        poseStack.mulPose(Axis.ZP.rotationDegrees((float) text.rotation()));
        // 字号 = 一行文字的高度（屏幕像素）；字体 1 行 = 9 个字体单位，1 屏幕像素 = 1/16 格
        double fontScale = Math.max(0.01D, text.fontSize()) / (9.0D * 16.0D)
                * Math.max(0.05D, text.scale());
        String[] lines = text.text().split("\n", -1);
        double lineHeight = font.lineHeight;
        double totalHeight = lineHeight * lines.length;

        // 文字顶点裁剪到屏幕矩形：超出屏幕的部分直接切掉，不再画到屏幕外
        ClippedBuffer clipped = new ClippedBuffer(buffer, planeMatrix,
                -0.5D, groupWidth / 16.0D - 0.5D,
                0.5D - groupHeight / 16.0D, 0.5D);

        // 文字总是画在所有视频之上，被更高图层视频盖住的文字已经在外面跳过，
        // 所以直接用原版描边即可：它就是为"文字压在底板之上"设计的，不会出现深度条纹。
        poseStack.pushPose();
        poseStack.scale((float) fontScale, (float) -fontScale, (float) fontScale);
        Matrix4f matrix = poseStack.last().pose();
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].isEmpty()) {
                continue;
            }
            FormattedCharSequence sequence = Component.literal(lines[i]).getVisualOrderText();
            float drawX = -font.width(sequence) / 2.0F;
            float drawY = (float) (-totalHeight / 2.0D + i * lineHeight);
            if (text.outline()) {
                font.drawInBatch8xOutline(sequence, drawX, drawY, text.color(), text.outlineColor(),
                        matrix, clipped, LightTexture.FULL_BRIGHT);
            } else {
                font.drawInBatch(sequence, drawX, drawY, text.color(), false, matrix, clipped,
                        Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
            }
        }
        clipped.flush();
        poseStack.popPose();
        poseStack.popPose();
    }

    /**
     * 按屏幕矩形裁剪文字的四边形：原版字体渲染没有裁剪能力，
     * 这里把每个字形四边形投影到屏幕平面后做多边形裁剪，超出的部分不会画到屏幕外。
     */
    private static final class ClippedBuffer implements MultiBufferSource {
        private final MultiBufferSource delegate;
        private final Matrix4f toPlane;
        private final Matrix4f toWorld;
        private final double left;
        private final double right;
        private final double bottom;
        private final double top;
        private final Map<RenderType, Clipper> buffers = new HashMap<>();

        ClippedBuffer(MultiBufferSource delegate, Matrix4f planeMatrix,
                      double left, double right, double bottom, double top) {
            this.delegate = delegate;
            this.toWorld = new Matrix4f(planeMatrix);
            this.toPlane = new Matrix4f(planeMatrix).invert();
            this.left = left;
            this.right = right;
            this.bottom = bottom;
            this.top = top;
        }

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            // 文字渲染类型不能合并连续几何：BufferSource 每次取缓冲都会结束上一个缓冲，
            // 所以在换缓冲前必须先把所有待提交的四边形写进仍然处于 building 状态的旧缓冲。
            for (Clipper clipper : buffers.values()) {
                clipper.flushQuad();
            }
            Clipper clipper = new Clipper(delegate.getBuffer(type), this);
            buffers.put(type, clipper);
            return clipper;
        }

        void flush() {
            for (Clipper clipper : buffers.values()) {
                clipper.flushQuad();
            }
        }
    }

    /** 攒齐一个四边形后裁剪并提交给下游。 */
    private static final class Clipper implements VertexConsumer {
        private final VertexConsumer parent;
        private final ClippedBuffer owner;
        private final PVertex[] quad = new PVertex[4];
        private int count;

        Clipper(VertexConsumer parent, ClippedBuffer owner) {
            this.parent = parent;
            this.owner = owner;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            if (count == quad.length) {
                flushQuad();
            }
            Vector4f point = owner.toPlane.transform(new Vector4f(x, y, z, 1.0F));
            PVertex vertex = new PVertex();
            vertex.x = point.x();
            vertex.y = point.y();
            vertex.z = point.z();
            quad[count++] = vertex;
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            PVertex vertex = current();
            if (vertex != null) {
                vertex.red = red;
                vertex.green = green;
                vertex.blue = blue;
                vertex.alpha = alpha;
                vertex.hasColor = true;
            }
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            PVertex vertex = current();
            if (vertex != null) {
                vertex.u = u;
                vertex.v = v;
                vertex.hasUv = true;
            }
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            PVertex vertex = current();
            if (vertex != null) {
                vertex.uv1u = u;
                vertex.uv1v = v;
                vertex.hasUv1 = true;
            }
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            PVertex vertex = current();
            if (vertex != null) {
                vertex.uv2u = u;
                vertex.uv2v = v;
                vertex.hasUv2 = true;
            }
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            PVertex vertex = current();
            if (vertex != null) {
                vertex.nx = x;
                vertex.ny = y;
                vertex.nz = z;
                vertex.hasNormal = true;
            }
            return this;
        }

        @Override
        public VertexConsumer misc(VertexFormatElement element, int... values) {
            return this;
        }

        private PVertex current() {
            return count == 0 ? null : quad[count - 1];
        }

        void flushQuad() {
            if (count < 4) {
                count = 0;
                return;
            }
            List<PVertex> polygon = new ArrayList<>(4);
            for (int i = 0; i < 4; i++) {
                polygon.add(quad[i]);
            }
            polygon = clipPolygon(polygon, 0, owner.left, true);
            polygon = clipPolygon(polygon, 0, owner.right, false);
            polygon = clipPolygon(polygon, 1, owner.bottom, true);
            polygon = clipPolygon(polygon, 1, owner.top, false);
            count = 0;
            if (polygon.size() < 3) {
                return;
            }
            // 文字缓冲是 QUADS：用扇形三角化，并把末顶点重复一次补成退化四边形
            for (int i = 1; i < polygon.size() - 1; i++) {
                emit(polygon.get(0));
                emit(polygon.get(i));
                emit(polygon.get(i + 1));
                emit(polygon.get(i + 1));
            }
        }

        private void emit(PVertex vertex) {
            Vector4f point = owner.toWorld.transform(
                    new Vector4f((float) vertex.x, (float) vertex.y, (float) vertex.z, 1.0F));
            parent.addVertex(point.x(), point.y(), point.z());
            if (vertex.hasColor) {
                parent.setColor(vertex.red, vertex.green, vertex.blue, vertex.alpha);
            }
            if (vertex.hasUv) {
                parent.setUv(vertex.u, vertex.v);
            }
            if (vertex.hasUv1) {
                parent.setUv1(vertex.uv1u, vertex.uv1v);
            }
            if (vertex.hasUv2) {
                parent.setUv2(vertex.uv2u, vertex.uv2v);
            }
            if (vertex.hasNormal) {
                parent.setNormal(vertex.nx, vertex.ny, vertex.nz);
            }
        }
    }

    /** 用半平面裁剪屏幕平面内的多边形；axis 0 = x，1 = y。 */
    private static List<PVertex> clipPolygon(List<PVertex> input, int axis, double value, boolean greater) {
        List<PVertex> output = new ArrayList<>();
        if (input.isEmpty()) {
            return output;
        }
        for (int i = 0; i < input.size(); i++) {
            PVertex current = input.get(i);
            PVertex previous = input.get((i + input.size() - 1) % input.size());
            double currentValue = axis == 0 ? current.x : current.y;
            double previousValue = axis == 0 ? previous.x : previous.y;
            boolean currentInside = greater ? currentValue >= value : currentValue <= value;
            boolean previousInside = greater ? previousValue >= value : previousValue <= value;
            if (currentInside != previousInside) {
                double delta = currentValue - previousValue;
                double t = Math.abs(delta) < 1.0E-9D ? 0.0D : (value - previousValue) / delta;
                output.add(PVertex.lerp(previous, current, t));
            }
            if (currentInside) {
                output.add(current);
            }
        }
        return output;
    }

    /** 屏幕平面内的顶点，带插值需要的纹理坐标。 */
    private static final class PVertex {
        double x;
        double y;
        double z;
        float u;
        float v;
        int red = 255;
        int green = 255;
        int blue = 255;
        int alpha = 255;
        int uv1u;
        int uv1v;
        int uv2u;
        int uv2v;
        float nx;
        float ny;
        float nz;
        boolean hasColor;
        boolean hasUv;
        boolean hasUv1;
        boolean hasUv2;
        boolean hasNormal;

        static PVertex lerp(PVertex from, PVertex to, double t) {
            PVertex result = new PVertex();
            result.x = from.x + (to.x - from.x) * t;
            result.y = from.y + (to.y - from.y) * t;
            result.z = from.z + (to.z - from.z) * t;
            result.u = (float) (from.u + (to.u - from.u) * t);
            result.v = (float) (from.v + (to.v - from.v) * t);
            result.red = from.red;
            result.green = from.green;
            result.blue = from.blue;
            result.alpha = from.alpha;
            result.uv1u = from.uv1u;
            result.uv1v = from.uv1v;
            result.uv2u = from.uv2u;
            result.uv2v = from.uv2v;
            result.nx = from.nx;
            result.ny = from.ny;
            result.nz = from.nz;
            result.hasColor = from.hasColor;
            result.hasUv = from.hasUv;
            result.hasUv1 = from.hasUv1;
            result.hasUv2 = from.hasUv2;
            result.hasNormal = from.hasNormal;
            return result;
        }
    }

    /** 玩家到屏幕中心的连线被方块挡住时，摄像头画面没人看得到，不必继续刷新。 */
    private static boolean isFeedVisible(CBScreenBlockEntity blockEntity, Vec3 center) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || blockEntity.getLevel() == null) {
            return true;
        }
        Vec3 eye = minecraft.player.getEyePosition(1.0F);
        var hit = blockEntity.getLevel().clip(new net.minecraft.world.level.ClipContext(
                eye, center, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, minecraft.player));
        return hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS
                || hit.getLocation().distanceToSqr(center) <= 2.25D;
    }

    private static void drawMedia(PoseStack poseStack, MultiBufferSource buffer, ResourceLocation texture,
                                  ScreenMediaView media, int groupWidth, int groupHeight,
                                  Vec3 masterCenter, Direction right, Direction facing,
                                  double baseX, double baseY, double baseZ, double faceOffset,
                                  boolean flipV) {
        double scale = Math.max(0.01D, media.scale());
        double halfWidth;
        double halfHeight;
        if (media.forceFill()) {
            // 强制铺满：忽略媒体宽高比，直接拉伸到整块屏幕
            halfWidth = groupWidth * scale / 2.0D;
            halfHeight = groupHeight * scale / 2.0D;
        } else {
            double fit = Math.min(groupWidth / (double) media.width(),
                    groupHeight / (double) media.height());
            halfWidth = media.width() * fit * scale / 2.0D;
            halfHeight = media.height() * fit * scale / 2.0D;
        }
        double centerX = media.centerX() * groupWidth;
        double centerY = media.centerY() * groupHeight;
        double radians = Math.toRadians(media.rotation());
        double cos = Math.cos(radians);
        double sin = Math.sin(radians);

        List<double[]> polygon = new ArrayList<>(4);
        polygon.add(rotatePoint(-halfWidth, -halfHeight, centerX, centerY, cos, sin));
        polygon.add(rotatePoint(halfWidth, -halfHeight, centerX, centerY, cos, sin));
        polygon.add(rotatePoint(halfWidth, halfHeight, centerX, centerY, cos, sin));
        polygon.add(rotatePoint(-halfWidth, halfHeight, centerX, centerY, cos, sin));
        polygon = clipHalfPlane(polygon, 0, 0.0D, true);
        polygon = clipHalfPlane(polygon, 0, groupWidth, false);
        polygon = clipHalfPlane(polygon, 1, 0.0D, true);
        polygon = clipHalfPlane(polygon, 1, groupHeight, false);
        if (polygon.size() < 3) {
            return;
        }

        VertexConsumer consumer = buffer.getBuffer(RenderType.entityCutoutNoCull(texture));
        if (polygon.size() == 4) {
            // 实体渲染类型是 QUADS：4 个顶点必须一次完整提交，不能按两个三角形拆
            for (double[] point : polygon) {
                emitPoint(consumer, poseStack, point, centerX, centerY, cos, sin, halfWidth, halfHeight,
                        masterCenter, right, facing, baseX, baseY, baseZ, faceOffset, flipV);
            }
            return;
        }
        // 裁剪后不是四边形时按扇形三角化；QUADS 缓冲用重复末顶点补成退化四边形
        double[] first = polygon.get(0);
        for (int i = 1; i < polygon.size() - 1; i++) {
            emitPoint(consumer, poseStack, first, centerX, centerY, cos, sin, halfWidth, halfHeight,
                    masterCenter, right, facing, baseX, baseY, baseZ, faceOffset, flipV);
            emitPoint(consumer, poseStack, polygon.get(i), centerX, centerY, cos, sin, halfWidth, halfHeight,
                    masterCenter, right, facing, baseX, baseY, baseZ, faceOffset, flipV);
            emitPoint(consumer, poseStack, polygon.get(i + 1), centerX, centerY, cos, sin, halfWidth, halfHeight,
                    masterCenter, right, facing, baseX, baseY, baseZ, faceOffset, flipV);
            emitPoint(consumer, poseStack, polygon.get(i + 1), centerX, centerY, cos, sin, halfWidth, halfHeight,
                    masterCenter, right, facing, baseX, baseY, baseZ, faceOffset, flipV);
        }
    }

    private static void emitPoint(VertexConsumer consumer, PoseStack poseStack, double[] point,
                                  double centerX, double centerY, double cos, double sin,
                                  double halfWidth, double halfHeight, Vec3 masterCenter, Direction right,
                                  Direction facing, double baseX, double baseY, double baseZ,
                                  double faceOffset, boolean flipV) {
        double[] uv = uvOf(point[0], point[1], centerX, centerY, cos, sin, halfWidth, halfHeight, flipV);
        double[] world = worldOf(point[0], point[1], masterCenter, right, facing,
                baseX, baseY, baseZ, faceOffset);
        emit(consumer, poseStack, world, uv);
    }

    private static void emit(VertexConsumer consumer, PoseStack poseStack, double[] world, double[] uv) {
        // 实体着色器会用 minecraft_mix_light(法线) 做方向光照：水平法线会让画面偏暗，
        // 朝上的法线能拿到完整亮度，视频颜色才不会被环境光压暗。
        consumer.addVertex(poseStack.last(), (float) world[0], (float) world[1], (float) world[2])
                .setColor(255, 255, 255, 255)
                .setNormal(poseStack.last(), 0.0F, 1.0F, 0.0F)
                .setUv((float) uv[0], (float) uv[1])
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT);
    }

    /** 局部像素 → 相对 master 方块的位置（poseStack 已经平移到 master）。 */
    private static double[] worldOf(double x, double y, Vec3 masterCenter, Direction right, Direction facing,
                                    double baseX, double baseY, double baseZ, double faceOffset) {
        double offset = x / 16.0D - 0.5D;
        double worldX = masterCenter.x + right.getStepX() * offset + facing.getStepX() * faceOffset;
        double worldY = masterCenter.y + 0.5D - y / 16.0D;
        double worldZ = masterCenter.z + right.getStepZ() * offset + facing.getStepZ() * faceOffset;
        return new double[]{worldX - baseX, worldY - baseY, worldZ - baseZ};
    }

    private static double[] uvOf(double x, double y, double centerX, double centerY, double cos, double sin,
                                 double halfWidth, double halfHeight, boolean flipV) {
        double dx = x - centerX;
        double dy = y - centerY;
        double localX = dx * cos + dy * sin;
        double localY = -dx * sin + dy * cos;
        double u = (localX + halfWidth) / (2.0D * halfWidth);
        double v = (localY + halfHeight) / (2.0D * halfHeight);
        // 实时摄像头贴图来自 RenderTarget，纵轴是反的
        return new double[]{u, flipV ? 1.0D - v : v};
    }

    private static double[] rotatePoint(double x, double y, double centerX, double centerY,
                                        double cos, double sin) {
        return new double[]{centerX + x * cos - y * sin, centerY + x * sin + y * cos};
    }

    /** 用半平面裁剪凸多边形；axis 0 = x，1 = y，greater 表示保留大于 value 的部分。 */
    private static List<double[]> clipHalfPlane(List<double[]> input, int axis, double value, boolean greater) {
        List<double[]> output = new ArrayList<>();
        if (input.isEmpty()) {
            return output;
        }
        for (int i = 0; i < input.size(); i++) {
            double[] current = input.get(i);
            double[] previous = input.get((i + input.size() - 1) % input.size());
            boolean currentInside = greater ? current[axis] >= value : current[axis] <= value;
            boolean previousInside = greater ? previous[axis] >= value : previous[axis] <= value;
            if (currentInside != previousInside) {
                double delta = current[axis] - previous[axis];
                double t = Math.abs(delta) < 1.0E-9D ? 0.0D : (value - previous[axis]) / delta;
                output.add(new double[]{previous[0] + (current[0] - previous[0]) * t,
                        previous[1] + (current[1] - previous[1]) * t});
            }
            if (currentInside) {
                output.add(current);
            }
        }
        return output;
    }

    @Override
    public boolean shouldRenderOffScreen(CBScreenBlockEntity blockEntity) {
        return false;
    }

    @Override
    public AABB getRenderBoundingBox(CBScreenBlockEntity blockEntity) {
        ScreenMediaClient.Group group = ScreenMediaClient.at(blockEntity.getBlockPos());
        if (group == null) {
            return new AABB(blockEntity.getBlockPos());
        }
        AABB box = null;
        for (var member : group.members()) {
            AABB part = new AABB(member).inflate(0.6D);
            box = box == null ? part : box.minmax(part);
        }
        return box == null ? new AABB(blockEntity.getBlockPos()) : box;
    }
}
