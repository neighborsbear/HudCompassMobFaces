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
import hudcompassfaces.mixin.LivingEntityRendererAccessor;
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
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.AbstractFish;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.monster.Silverfish;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Draws a mob's face straight from the front or the side, the way the game shows it, and reads it back as pixel art.
 * One icon pixel is one texture pixel. Only where parts sit between pixels or at an angle does the icon use two or
 * four times as many. Nothing is ever smoothed.
 */
public final class IconRenderer {
    private static final int CANVAS = 512;
    private static final int MAX_ICON = 96;
    /** Pictures are first taken this many times finer than the texture. */
    private static final int FINE = 4;
    /** Layers that show what a mob carries or wears, or passing effects, rather than the mob itself. */
    private static final Pattern NOT_THE_MOB = Pattern.compile("(?i).*(item|armor|cape|elytra|customhead|arrow|stinger"
            + "|stuckin|spinattack|saddle|energyswirl|power|carried|carrying|holds|onshoulder|crackiness|flower|decor|wind|mushroom|wardenemissive).*");
    /** Above this, the front view is taken to show a pair of eyes. */
    private static final float EYES = 0.12f;

    private interface Drawing { void draw(float yaw, PoseStack pose, MultiBufferSource buffers); }

    private static TextureTarget canvas;
    /** True while a mob is being drawn for an icon, so its name tag can be left out. */
    static boolean active;

    /** Whether models keep their resting pose while being drawn, so that no animation tilts the face. */
    private static boolean frozen;

    public static boolean isFrozen() {
        return active && frozen;
    }

    private IconRenderer() {}

    static Picture render(EntityRenderer<LivingEntity> renderer, LivingEntity original, boolean headOnly, IconSpec hints) {
        IconSpec spec = hints;
        LivingEntity copy = null;
        try {
            copy = Sitter.copy(original);
        } catch (RuntimeException ignored) {
            // Some mobs cannot be created on the client; draw the real one instead.
        }
        LivingEntity entity = copy == null ? original : copy;
        ResourceLocation skin = renderer.getTextureLocation(entity);
        // The shell of a shulker is only open, and the spikes of a silverfish only show, through their animation.
        frozen = headOnly && !(entity instanceof Shulker || entity instanceof Silverfish);
        Drawing body = (yaw, pose, buffers) -> drawBody(entity, pose, buffers);

        // A fish's head runs straight on into its body, so only the whole fish is recognisable.
        if (headOnly && entity instanceof AbstractFish && spec == IconSpec.AUTO) spec = IconSpec.WHOLE_SIDE;
        boolean whole = !headOnly || spec.parts().contains(IconSpec.WHOLE);
        if (!(renderer instanceof LivingEntityRenderer<?, ?> living)) {
            Picture image = whole ? null : fromParts(renderer, skin, spec);
            return image != null ? image : withGecko(renderer, body, skin, spec, whole);
        }
        if (!whole && !(spec.rotate().isEmpty() && spec.move().isEmpty())) {
            Picture image = fromParts(living.getModel(), skin, spec);
            if (image != null) return image;
        }

        List<RenderLayer<?, ?>> layers = ((LivingEntityRendererAccessor) living).hudcompassfaces$layers();
        List<RenderLayer<?, ?>> allLayers = List.copyOf(layers);
        layers.removeIf(IconRenderer::isNotTheMob);
        Runnable restore = whole ? null : HeadFinder.isolateHead(living.getModel(), layers, spec);
        try {
            if (restore != null) {
                Picture image = choose(body, skin, spec, !(living.getModel() instanceof HeadedModel));
                if (image != null) return image;
                restore.run();
                restore = null;
            }
            return choose(body, skin, spec, !whole);
        } finally {
            if (restore != null) restore.run();
            layers.clear();
            layers.addAll(allLayers);
        }
    }

    private static boolean isNotTheMob(RenderLayer<?, ?> layer) {
        for (Class<?> c = layer.getClass(); c != RenderLayer.class && c != null; c = c.getSuperclass())
            if (NOT_THE_MOB.matcher(c.getSimpleName()).matches()) return true;
        return false;
    }

    /** Draws parts of a model directly, for renderers that keep a model of their own and for posed icons. */
    private static Picture fromParts(Object model, ResourceLocation skin, IconSpec spec) {
        List<ModelPart> parts = HeadFinder.find(model, spec.parts());
        if (parts.isEmpty()) return null;
        Map<ModelPart, float[]> turned = byPart(model, spec.rotate()), moved = byPart(model, spec.move());
        return choose((yaw, pose, buffers) -> drawParts(parts, spec.hide(), turned, moved, skin, pose, buffers), skin, spec,
                !(model instanceof HeadedModel));
    }

    private static Map<ModelPart, float[]> byPart(Object model, Map<String, float[]> byName) {
        Map<ModelPart, float[]> parts = new HashMap<>();
        byName.forEach((name, value) -> {
            ModelPart part = HeadFinder.named(model, name);
            if (part != null) parts.put(part, value);
        });
        return parts;
    }

    private static Picture withGecko(Object renderer, Drawing body, ResourceLocation skin, IconSpec spec, boolean whole) {
        if (!whole) {
            // GeckoLib only knows its bones once the mob has been drawn.
            measure(body, 0, 0, 0);
            Runnable restore = HeadFinder.isolateGeckoHead(renderer, spec);
            if (restore != null) {
                try {
                    Picture image = choose(body, skin, spec, true);
                    if (image != null) return image;
                } finally {
                    restore.run();
                }
            }
        }
        return choose(body, skin, spec, !whole);
    }

    /** @param density icon pixels per texture pixel */
    record Picture(NativeImage image, int density) {}

    /** A finished icon, and the same picture at one pixel per texture pixel for judging where the eyes are. fullWidth is before any neck was cut off. */
    private record Face(NativeImage icon, int density, NativeImage plain, int fullWidth) {
        Picture take() {
            plain.close();
            return new Picture(icon, density);
        }

        void close() {
            plain.close();
            icon.close();
        }
    }

    private static Picture choose(Drawing drawing, ResourceLocation skin, IconSpec spec, boolean trim) {
        Face front = spec.view() == IconSpec.View.SIDE ? null : finish(capture(drawing, 0, skin), spec, trim, false);
        if (front != null && spec.view() == IconSpec.View.FRONT) return front.take();
        Face side = finish(capture(drawing, 90, skin), spec, trim, true);
        if (side == null) return front == null ? null : front.take();
        if (front == null) return side.take();
        if (eyesAreOnTheSide(front, side)) {
            front.close();
            return side.take();
        }
        side.close();
        return front.take();
    }

    /** Fish, horses and whales have long, narrow heads with an eye on each side. Without any eyes, the front wins. */
    private static boolean eyesAreOnTheSide(Face front, Face side) {
        float frontScore = eyeScore(front.plain), sideScore = sideEyeScore(side.plain);
        if (sideScore < 0.3f || sideScore < frontScore) return false;
        return frontScore < EYES || side.fullWidth >= front.fullWidth * 1.3f;
    }

    private static void drawParts(List<ModelPart> parts, List<String> hide, Map<ModelPart, float[]> turned,
                                  Map<ModelPart, float[]> moved, ResourceLocation skin, PoseStack pose, MultiBufferSource buffers) {
        VertexConsumer buffer = buffers.getBuffer(RenderType.entityCutoutNoCull(skin));
        for (ModelPart part : parts) {
            // Models are shared and keep the pose of the last mob drawn; use the resting pose for the icon.
            List<ModelPart> tree = part.getAllParts().toList();
            List<PartPose> before = tree.stream().map(ModelPart::storePose).collect(Collectors.toList());
            boolean visible = part.visible;
            tree.forEach(ModelPart::resetPose);
            part.visible = true;
            List<ModelPart> tack = HeadFinder.leftOut(part, hide).stream().filter(p -> p.visible).toList();
            tack.forEach(p -> p.visible = false);
            for (ModelPart p : tree) {
                float[] angles = turned.get(p), offset = moved.get(p);
                if (angles != null) p.offsetRotation(new Vector3f(angles).mul(Mth.DEG_TO_RAD));
                if (offset != null) p.offsetPos(new Vector3f(offset));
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

    private static Geometry measure(Drawing drawing, float yaw, float roll, float lean) {
        Geometry geometry = new Geometry();
        PoseStack pose = new PoseStack();
        pose.mulPose(Axis.ZP.rotationDegrees(roll));
        pose.mulPose(Axis.XP.rotationDegrees(lean));
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
        drawing.draw(yaw, pose, type -> geometry);
        return geometry;
    }

    /** The view at FINE pixels per texture pixel, lined up so that every FINE x FINE block is one texture pixel. */
    private static NativeImage capture(Drawing drawing, float yaw, ResourceLocation skin) {
        Geometry g = measure(drawing, yaw, 0, 0);
        float roll = 0, lean = 0;
        if (yaw != 0) {
            // Horses hold their head at a slight angle; level it so the pixels stay square.
            float tilt = g.tilt();
            if (Math.abs(tilt) > 0.5f && Math.abs(tilt) < 31) {
                roll = -tilt;
                g = measure(drawing, yaw, roll, 0);
            }
        } else {
            // Look straight at a face that leans a little, or a strip of the top of the head shows.
            lean = g.lean();
            if (lean != 0) g = measure(drawing, yaw, 0, lean);
        }
        if (!(g.maxX > g.minX) || !(g.maxY > g.minY) || Float.isInfinite(g.maxX - g.minX + g.maxY - g.minY)) return null;
        g.findGrid(skin);
        float extent = Math.max(g.maxX - g.minX, g.maxY - g.minY);
        float pitch = Math.max(g.pitch / FINE, extent / (CANVAS / 2f - 2 * FINE));

        int left = Mth.ceil((g.gridX - g.minX) / pitch - 0.01f), top = Mth.ceil((g.gridY - g.minY) / pitch - 0.01f);
        left = Mth.positiveCeilDiv(left, FINE) * FINE;
        top = Mth.positiveCeilDiv(top, FINE) * FINE;
        int width = left + Mth.ceil((g.maxX - g.gridX) / pitch - 0.01f), height = top + Mth.ceil((g.maxY - g.gridY) / pitch - 0.01f);
        int cell = Math.min(CANVAS / Math.max(width, height), 5);
        if (cell < 1 || width < 1 || height < 1) return null;

        PoseStack pose = new PoseStack();
        float scale = cell / pitch;
        pose.scale(scale, scale, -scale);
        pose.translate(left * pitch - g.gridX, top * pitch - g.gridY, -(g.minZ + g.maxZ) / 2);
        pose.mulPose(Axis.ZP.rotationDegrees(roll));
        pose.mulPose(Axis.XP.rotationDegrees(lean));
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

    /** Whether the lowest third is a neck behind the face. A goat's snout also hangs down, but at the front. */
    private static boolean endsInNeck(NativeImage src, int[] box) {
        int[] head = bounds(src, (box[1] + box[3]) / 2);
        for (int x = box[0]; x < box[2]; x++)
            for (int y = box[3] - (box[3] - box[1]) / 3; y < box[3]; y++)
                if (opaque(src.getPixelRGBA(x, y))) return x - head[0] >= (head[2] - head[0]) / 4;
        return false;
    }

    /** Cuts away empty borders and, when the shape is so tall that it must include a neck or a body, what is below the face. */
    private static Face finish(NativeImage src, IconSpec spec, boolean trim, boolean side) {
        if (src == null) return null;
        try (src) {
            int[] box = bounds(src, src.getHeight());
            if (box == null) return null;
            int w = box[2] - box[0], h = box[3] - box[1], cut = box[3];
            if (spec.keep() > 0) cut = box[1] + Math.round(h * spec.keep());
            else if (trim && side && w >= 8 * FINE && h > w * 0.8f && endsInNeck(src, box)) {
                // Horses and camels: keep the head and the start of the neck, not all of it.
                int[] head = bounds(src, box[1] + h / 2);
                box[0] = head[0];
                box[2] = head[2];
                // The front quarter of the head ends at the chin; only a little of the neck goes below it.
                int width = head[2] - head[0], chin = box[1];
                for (int y = box[1]; y < box[3]; y++)
                    for (int x = head[0]; x < head[0] + width / 4; x++) if (opaque(src.getPixelRGBA(x, y))) chin = y + 1;
                cut = chin + Math.round(width * 0.28f / FINE) * FINE;
            }
            else if (trim && !side && h > w * 1.9f) cut = box[1] + Math.round(w * 1.3f);
            box[3] = Math.min(box[3], Math.max(cut, box[1] + 1));

            if (side && spec.length() > 0) box[2] = box[0] + Math.max(FINE, Math.round(w * spec.length() / FINE) * FINE);

            NativeImage plain = sample(src, box, FINE);
            int step = isMadeOfBlocks(src, box, FINE) ? FINE : isMadeOfBlocks(src, box, FINE / 2) ? FINE / 2 : 1;
            while (Math.max(box[2] - box[0], box[3] - box[1]) / step > MAX_ICON) step *= 2;
            return new Face(sample(src, box, step), Math.max(1, FINE / step), plain, w);
        }
    }

    /** Left, top, right and bottom (exclusive) of everything visible above the limit. */
    private static int[] bounds(NativeImage src, int limit) {
        int x0 = src.getWidth(), y0 = src.getHeight(), x1 = -1, y1 = -1;
        for (int y = 0; y < Math.min(limit, src.getHeight()); y++)
            for (int x = 0; x < src.getWidth(); x++)
                if (opaque(src.getPixelRGBA(x, y))) {
                    x0 = Math.min(x0, x); x1 = Math.max(x1, x);
                    y0 = Math.min(y0, y); y1 = Math.max(y1, y);
                }
        return x1 < 0 ? null : new int[]{x0, y0, x1 + 1, y1 + 1};
    }

    /** Whether every size x size block inside the box has a single colour, so one pixel can stand for it. */
    private static boolean isMadeOfBlocks(NativeImage src, int[] box, int size) {
        for (int y = box[1]; y < box[3]; y++)
            for (int x = box[0]; x < box[2]; x++) {
                int a = pixel(src, box, x, y), b = pixel(src, box, x / size * size, y / size * size);
                if (a != b) return false;
            }
        return true;
    }

    /** Takes one pixel from each block of the given size, without mixing colours. */
    private static NativeImage sample(NativeImage src, int[] box, int size) {
        int left = box[0] / size, top = box[1] / size;
        int width = Mth.positiveCeilDiv(box[2], size) - left, height = Mth.positiveCeilDiv(box[3], size) - top;
        NativeImage out = new NativeImage(width, height, true);
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++)
                out.setPixelRGBA(x, y, pixel(src, box, (left + x) * size + size / 2, (top + y) * size + size / 2));
        return out;
    }

    private static int pixel(NativeImage src, int[] box, int x, int y) {
        if (x < box[0] || y < box[1] || x >= box[2] || y >= box[3]) return 0;
        int p = src.getPixelRGBA(x, y);
        return opaque(p) ? p : 0;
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

        /** How far the biggest visible face is turned within the picture, in degrees between -45 and 45. */
        float tilt() {
            float largest = 0, tilt = 0;
            for (int i = 0; i + 3 < vertices.size(); i += 4) {
                float[] a = vertices.get(i), b = vertices.get(i + 1), c = vertices.get(i + 2);
                float area = Math.abs((b[0] - a[0]) * (c[1] - b[1]) - (b[1] - a[1]) * (c[0] - b[0]));
                if (area <= largest * 1.001f) continue;
                largest = area;
                float angle = (float) Math.toDegrees(Math.atan2(b[1] - a[1], b[0] - a[0]));
                tilt = angle - 90 * Math.round(angle / 90);
            }
            return tilt;
        }

        /** How far to turn the picture so that its biggest forward face is seen head-on, or 0 if it leans too far. */
        float lean() {
            float largest = 0, lean = 0;
            for (int i = 0; i + 3 < vertices.size(); i += 4) {
                float[] a = vertices.get(i), b = vertices.get(i + 1), c = vertices.get(i + 2);
                float ux = b[0] - a[0], uy = b[1] - a[1], uz = b[2] - a[2], vx = c[0] - b[0], vy = c[1] - b[1], vz = c[2] - b[2];
                float ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
                float angle = nz == 0 ? 90 : (float) Math.toDegrees(Math.atan(ny / nz));
                if (Math.abs(angle) > 20 || Math.abs(nz) <= largest * 1.001f) continue;
                largest = Math.abs(nz);
                lean = angle;
            }
            return Math.abs(lean) > 0.5f ? lean : 0;
        }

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
                if (z1 - z0 > 0.01f || !straight(i) || area < 1e-4f || pixels < 0.5f || (u1 - u0) * texW < 0.5f) continue;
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

        /** Whether the face's sides run along the picture's sides. */
        private boolean straight(int first) {
            float[] a = vertices.get(first), b = vertices.get(first + 1);
            return Math.min(Math.abs(a[0] - b[0]), Math.abs(a[1] - b[1])) < 1e-3f;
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
