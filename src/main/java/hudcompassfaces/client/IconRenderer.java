package hudcompassfaces.client;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HeadedModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Renders a mob's face straight from the front or the side and reads back exactly one pixel per texture pixel,
 * so icons are the mob's own pixel art with no smoothing.
 */
final class IconRenderer {
    private static final int CANVAS = 512;
    private static final int MAX_ICON = 64;
    /** Above this, the front view is taken to show a pair of eyes. */
    private static final float EYES = 0.12f;

    private interface Drawing { void draw(float yaw, PoseStack pose, MultiBufferSource buffers); }

    private static TextureTarget canvas;
    /** True while a mob is being drawn for an icon, so its name tag can be left out. */
    static boolean active;

    private IconRenderer() {}

    static NativeImage render(EntityRenderer<LivingEntity> renderer, LivingEntity entity, ResourceLocation skin,
                              boolean headOnly, IconSpec spec) {
        Object model = renderer instanceof LivingEntityRenderer<?, ?> living ? living.getModel() : renderer;
        List<ModelPart> parts = headOnly ? HeadFinder.find(model, spec.parts()) : List.of();
        if (!parts.isEmpty()) {
            Map<ModelPart, float[]> turned = new HashMap<>();
            spec.rotate().forEach((name, angles) -> {
                ModelPart part = HeadFinder.named(model, name);
                if (part != null) turned.put(part, angles);
            });
            NativeImage image = choose((yaw, pose, buffers) -> drawParts(parts, turned, yaw != 0, skin, pose, buffers), skin, spec,
                    !(model instanceof HeadedModel));
            if (image != null) return image;
        }

        // GeckoLib only knows its bones once the mob has been drawn.
        Drawing body = (yaw, pose, buffers) -> drawBody(entity, pose, buffers);
        if (headOnly) {
            measure(body, 0);
            Runnable restore = HeadFinder.isolateGeckoHead(renderer, spec.parts());
            if (restore != null) {
                try {
                    NativeImage image = choose(body, skin, spec, true);
                    if (image != null) return image;
                } finally {
                    restore.run();
                }
            }
        }
        return choose(body, skin, spec, headOnly);
    }

    private static NativeImage choose(Drawing drawing, ResourceLocation skin, IconSpec spec, boolean trim) {
        if (spec.view() == IconSpec.View.SIDE) return finish(capture(drawing, 90, skin), spec, trim, true);
        NativeImage front = finish(capture(drawing, 0, skin), spec, trim, false);
        if (front == null || spec.view() == IconSpec.View.FRONT) return front;
        NativeImage side = finish(capture(drawing, 90, skin), spec, trim, true);
        if (side == null) return front;
        if (eyesAreOnTheSide(front, side)) {
            front.close();
            return side;
        }
        side.close();
        return front;
    }

    /** Fish, horses and whales have long, narrow heads with an eye on each side. Without any eyes, the front wins. */
    private static boolean eyesAreOnTheSide(NativeImage front, NativeImage side) {
        float frontScore = eyeScore(front), sideScore = sideEyeScore(side);
        if (sideScore < 0.3f || sideScore <= frontScore) return false;
        return frontScore < EYES || side.getWidth() >= front.getWidth() * 1.3f;
    }

    private static void drawParts(List<ModelPart> parts, Map<ModelPart, float[]> turned, boolean side, ResourceLocation skin, PoseStack pose, MultiBufferSource buffers) {
        VertexConsumer buffer = buffers.getBuffer(RenderType.entityCutoutNoCull(skin));
        for (ModelPart part : parts) {
            // Models are shared and keep the pose of the last mob drawn; use the resting pose for the icon.
            List<ModelPart> tree = part.getAllParts().toList();
            List<PartPose> before = tree.stream().map(ModelPart::storePose).collect(Collectors.toList());
            boolean visible = part.visible;
            tree.forEach(ModelPart::resetPose);
            part.visible = true;
            // From the side, level the head so it lines up with the pixels. From the front, keep a real tilt
            // (a hoglin shows its face that way) but not a slight one.
            if (side || Math.abs(part.xRot) + Math.abs(part.yRot) + Math.abs(part.zRot) < 0.3f) part.setRotation(0, 0, 0);
            List<ModelPart> tack = HeadFinder.equipment(part).stream().filter(p -> p.visible).toList();
            tack.forEach(p -> p.visible = false);
            for (ModelPart p : tree) {
                float[] angles = turned.get(p);
                if (angles != null) p.offsetRotation(new Vector3f(angles).mul(Mth.DEG_TO_RAD));
            }
            part.render(pose, buffer, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            part.visible = visible;
            tack.forEach(p -> p.visible = true);
            for (int i = 0; i < before.size(); i++) tree.get(i).loadPose(before.get(i));
        }
    }

    private static void drawBody(LivingEntity entity, PoseStack pose, MultiBufferSource buffers) {
        EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        float body = entity.yBodyRot, bodyO = entity.yBodyRotO, head = entity.yHeadRot, headO = entity.yHeadRotO;
        float yRot = entity.getYRot(), yRotO = entity.yRotO, xRot = entity.getXRot(), xRotO = entity.xRotO;
        boolean hitBoxes = dispatcher.shouldRenderHitBoxes();
        entity.yBodyRot = entity.yBodyRotO = entity.yHeadRot = entity.yHeadRotO = entity.yRotO = 180;
        entity.setYRot(180);
        entity.setXRot(0);
        entity.xRotO = 0;
        dispatcher.setRenderShadow(false);
        dispatcher.setRenderHitBoxes(false);
        active = true;
        pose.pushPose();
        try {
            pose.mulPose(Axis.ZP.rotationDegrees(180));
            dispatcher.render(entity, 0, 0, 0, 0, 1, pose, buffers, LightTexture.FULL_BRIGHT);
        } finally {
            pose.popPose();
            active = false;
            dispatcher.setRenderShadow(true);
            dispatcher.setRenderHitBoxes(hitBoxes);
            entity.yBodyRot = body; entity.yBodyRotO = bodyO; entity.yHeadRot = head; entity.yHeadRotO = headO;
            entity.setYRot(yRot); entity.yRotO = yRotO; entity.setXRot(xRot); entity.xRotO = xRotO;
        }
    }

    private static Geometry measure(Drawing drawing, float yaw) {
        Geometry geometry = new Geometry();
        PoseStack pose = new PoseStack();
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
        drawing.draw(yaw, pose, type -> geometry);
        return geometry;
    }

    /** One output pixel per texture pixel, or null when nothing would be visible. */
    private static NativeImage capture(Drawing drawing, float yaw, ResourceLocation skin) {
        Geometry g = measure(drawing, yaw);
        if (!(g.maxX > g.minX) || !(g.maxY > g.minY) || Float.isInfinite(g.maxX - g.minX + g.maxY - g.minY)) return null;
        g.findGrid(skin);
        float extent = Math.max(g.maxX - g.minX, g.maxY - g.minY);
        float pitch = Math.max(g.pitch, extent / (MAX_ICON * 2));

        // Whole texture pixels around the reference corner. Overlays stick out by half a pixel, which is left out.
        int left = Mth.ceil((g.gridX - g.minX) / pitch - 0.51f), top = Mth.ceil((g.gridY - g.minY) / pitch - 0.51f);
        int width = left + Mth.ceil((g.maxX - g.gridX) / pitch - 0.51f), height = top + Mth.ceil((g.maxY - g.gridY) / pitch - 0.51f);
        int cell = Math.min(CANVAS / Math.max(width, height), 15);
        if (cell < 1 || width < 1 || height < 1) return null;

        PoseStack pose = new PoseStack();
        float scale = cell / pitch;
        pose.scale(scale, scale, -scale);
        pose.translate(left * pitch - g.gridX, top * pitch - g.gridY, -(g.minZ + g.maxZ) / 2);
        pose.mulPose(Axis.YP.rotationDegrees(yaw));

        Minecraft mc = Minecraft.getInstance();
        if (canvas == null) {
            canvas = new TextureTarget(CANVAS, CANVAS, true, Minecraft.ON_OSX);
            canvas.setClearColor(0, 0, 0, 0);
        }
        var modelView = RenderSystem.getModelViewStack();
        RenderSystem.backupProjectionMatrix();
        modelView.pushMatrix();
        try (NativeImage full = new NativeImage(CANVAS, CANVAS, false)) {
            canvas.clear(Minecraft.ON_OSX);
            canvas.bindWrite(true);
            RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, CANVAS, CANVAS, 0, 1000, 21000), VertexSorting.ORTHOGRAPHIC_Z);
            modelView.identity().translate(0, 0, -11000);
            RenderSystem.applyModelViewMatrix();
            FogRenderer.setupNoFog();
            RenderSystem.setShaderColor(1, 1, 1, 1);
            // Light from the viewer, so both views show the texture's own colours.
            RenderSystem.setShaderLights(new Vector3f(0, 0, 1), new Vector3f(0, 0, 1));
            MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
            try {
                drawing.draw(yaw, pose, buffers);
            } finally {
                buffers.endBatch();
            }
            RenderSystem.bindTexture(canvas.getColorTextureId());
            full.downloadTexture(0, false);

            NativeImage out = new NativeImage(width, height, true);
            for (int y = 0; y < height; y++)
                for (int x = 0; x < width; x++)
                    out.setPixelRGBA(x, y, full.getPixelRGBA(x * cell + cell / 2, CANVAS - 1 - (y * cell + cell / 2)));
            return out;
        } finally {
            modelView.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.restoreProjectionMatrix();
            Lighting.setupFor3DItems();
            mc.getMainRenderTarget().bindWrite(true);
        }
    }

    /** Cuts away empty borders and, when the shape is so tall that it must include a neck or a body, what is below the face. */
    private static NativeImage finish(NativeImage src, IconSpec spec, boolean trim, boolean side) {
        if (src == null) return null;
        try (src) {
            int x0 = src.getWidth(), y0 = src.getHeight(), x1 = -1, y1 = -1;
            for (int pass = 0; pass < 2; pass++) {
                int limit = pass == 0 ? src.getHeight() - 1 : y1, from = pass == 0 ? 0 : y0;
                x0 = src.getWidth(); y0 = src.getHeight(); x1 = y1 = -1;
                for (int y = from; y <= limit; y++)
                    for (int x = 0; x < src.getWidth(); x++)
                        if (opaque(src.getPixelRGBA(x, y))) {
                            x0 = Math.min(x0, x); x1 = Math.max(x1, x);
                            y0 = Math.min(y0, y); y1 = Math.max(y1, y);
                        }
                if (x1 < 0) return null;
                if (pass == 1) break;
                int w = x1 - x0 + 1, h = y1 - y0 + 1;
                if (spec.keep() > 0) y1 = y0 + Math.max(1, Math.round(h * spec.keep())) - 1;
                else if (trim && side && w >= 8 && h > w) y1 = y0 + Math.round(w * 0.8f) - 1;
                else if (trim && !side && h > w * 1.9f) y1 = y0 + Math.round(w * 1.3f) - 1;
            }
            int w = x1 - x0 + 1, h = y1 - y0 + 1, step = Mth.ceil(Math.max(w, h) / (float) MAX_ICON);
            NativeImage out = new NativeImage(Mth.ceil(w / (float) step), Mth.ceil(h / (float) step), true);
            for (int y = 0; y < out.getHeight(); y++)
                for (int x = 0; x < out.getWidth(); x++)
                    out.setPixelRGBA(x, y, src.getPixelRGBA(x0 + x * step, y0 + y * step));
            return out;
        }
    }

    /** How strongly the picture shows a mirrored pair of spots that stand out from what surrounds them. */
    static float eyeScore(NativeImage img) {
        int w = img.getWidth(), h = img.getHeight();
        float best = 0;
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w / 2; x++) {
                int a = img.getPixelRGBA(x, y), b = img.getPixelRGBA(w - 1 - x, y);
                if (!opaque(a) || !opaque(b)) continue;
                float score = Math.min(contrast(img, x, y), contrast(img, w - 1 - x, y)) - distance(a, b);
                best = Math.max(best, score);
            }
        return best;
    }

    static float sideEyeScore(NativeImage img) {
        float best = 0;
        for (int y = 0; y < img.getHeight(); y++)
            for (int x = 0; x < img.getWidth(); x++)
                if (opaque(img.getPixelRGBA(x, y))) best = Math.max(best, contrast(img, x, y));
        return best;
    }

    /** Distance from the middle (median) colour of the 5x5 neighbourhood. */
    private static float contrast(NativeImage img, int cx, int cy) {
        int[][] channels = new int[3][25];
        int n = 0;
        for (int y = Math.max(0, cy - 2); y <= Math.min(img.getHeight() - 1, cy + 2); y++)
            for (int x = Math.max(0, cx - 2); x <= Math.min(img.getWidth() - 1, cx + 2); x++) {
                int p = img.getPixelRGBA(x, y);
                if (!opaque(p)) continue;
                for (int c = 0; c < 3; c++) channels[c][n] = p >> c * 8 & 255;
                n++;
            }
        int median = 0xFF << 24;
        for (int c = 0; c < 3; c++) {
            java.util.Arrays.sort(channels[c], 0, n);
            median |= channels[c][n / 2] << c * 8;
        }
        return distance(img.getPixelRGBA(cx, cy), median);
    }

    private static float distance(int a, int b) {
        int sum = 0;
        for (int c = 0; c < 3; c++) sum += Math.abs((a >> c * 8 & 255) - (b >> c * 8 & 255));
        return sum / 765f;
    }

    private static boolean opaque(int pixel) {
        return pixel >>> 24 > 25;
    }

    /** Records the outline of what is drawn, and where the texture's pixels fall on it. */
    private static final class Geometry implements VertexConsumer {
        float minX = Float.POSITIVE_INFINITY, minY = minX, minZ = minX;
        float maxX = Float.NEGATIVE_INFINITY, maxY = maxX, maxZ = maxX;
        float pitch = 1 / 16f, gridX, gridY;
        private final List<float[]> vertices = new ArrayList<>();

        void findGrid(ResourceLocation skin) {
            gridX = minX;
            gridY = minY;
            Minecraft.getInstance().getTextureManager().getTexture(skin).bind();
            int texW = GlStateManager._getTexLevelParameter(3553, 0, 4096), texH = GlStateManager._getTexLevelParameter(3553, 0, 4097);

            List<float[]> faces = new ArrayList<>();
            float largest = 0;
            for (int i = 0; i + 3 < vertices.size(); i += 4) {
                float x0 = Float.MAX_VALUE, y0 = x0, z0 = x0, u0 = x0, v0 = x0, x1 = -x0, y1 = x1, z1 = x1, u1 = x1, v1 = x1;
                for (int j = i; j < i + 4; j++) {
                    float[] v = vertices.get(j);
                    x0 = Math.min(x0, v[0]); x1 = Math.max(x1, v[0]);
                    y0 = Math.min(y0, v[1]); y1 = Math.max(y1, v[1]);
                    z0 = Math.min(z0, v[2]); z1 = Math.max(z1, v[2]);
                    u0 = Math.min(u0, v[3]); u1 = Math.max(u1, v[3]);
                    v0 = Math.min(v0, v[4]); v1 = Math.max(v1, v[4]);
                }
                float pixels = (v1 - v0) * texH, area = (x1 - x0) * (y1 - y0);
                if (z1 - z0 > 0.01f || area < 1e-4f || pixels < 0.5f || (u1 - u0) * texW < 0.5f) continue;
                faces.add(new float[]{(y1 - y0) / pixels, x0, y0, area});
                largest = Math.max(largest, area);
            }
            // Overlay layers are slightly inflated; the finest pixels among the big faces belong to the head itself.
            float[] best = null;
            for (float[] f : faces)
                if (f[3] >= largest * 0.25f && (best == null || f[0] < best[0] - 1e-4f || (f[0] < best[0] + 1e-4f && f[3] > best[3]))) best = f;
            if (best != null) {
                pitch = best[0];
                gridX = best[1];
                gridY = best[2];
            }
        }

        @Override public VertexConsumer addVertex(float x, float y, float z) {
            minX = Math.min(minX, x); maxX = Math.max(maxX, x);
            minY = Math.min(minY, y); maxY = Math.max(maxY, y);
            minZ = Math.min(minZ, z); maxZ = Math.max(maxZ, z);
            vertices.add(new float[]{x, y, z, 0, 0});
            return this;
        }
        @Override public VertexConsumer setUv(float u, float v) {
            if (!vertices.isEmpty()) {
                float[] last = vertices.get(vertices.size() - 1);
                last[3] = u;
                last[4] = v;
            }
            return this;
        }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
    }
}
