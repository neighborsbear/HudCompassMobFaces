package hudcompassfaces.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import hudcompassfaces.HudCompassFaces;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.common.util.TriState;
import org.slf4j.Logger;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Turns mobs into small face textures. Each kind of mob is rendered once, off screen, from its own model and
 * texture, so modded mobs need no prepared icon. At most one icon is generated per frame.
 */
@EventBusSubscriber(modid = HudCompassFaces.MODID, value = Dist.CLIENT)
public final class MobIcons {
    private static final int MAX_CACHED = 256;
    private static final Logger LOGGER = LogUtils.getLogger();

    private record Key(EntityType<?> type, ResourceLocation skin, Object look, FacesConfig.IconMode mode) {}
    private static final Icon FAILED = new Icon(null, 1);

    /** An icon's pixels, plus the texture drawn from them at the size the screen currently needs. */
    public static final class Icon {
        /** Null when no icon could be made, so the overlay falls back to a dot. */
        final NativeImage pixels;
        /** Icon pixels per texture pixel. */
        private final int density;
        private List<Integer> madeFor;
        private ResourceLocation location;
        int width, height;

        Icon(NativeImage pixels, int density) {
            this.pixels = pixels;
            this.density = density;
        }

        /**
         * A texture to be shown one to one on screen pixels: enlarged by a whole number, with a border around it.
         * @param dot how many screen pixels one texture pixel takes, the same for every mob so they keep their real proportions
         */
        ResourceLocation texture(int dot, int border, int borderColor) {
            List<Integer> wanted = List.of(dot, border, borderColor);
            if (wanted.equals(madeFor)) return location;
            close();
            madeFor = wanted;

            int longest = Math.max(pixels.getWidth(), pixels.getHeight());
            int zoom = dot, skip = density;
            // Only oversized pictures, such as large hand-drawn ones, are shrunk to fit.
            while (longest * zoom / skip > MAX_DOTS * dot) skip++;
            int w = Math.max(1, pixels.getWidth() * zoom / skip), h = Math.max(1, pixels.getHeight() * zoom / skip);
            width = w + border * 2;
            height = h + border * 2;
            NativeImage image = new NativeImage(width, height, true);
            for (int y = 0; y < height; y++)
                for (int x = 0; x < width; x++) {
                    int color = at(x - border, y - border, w, h, zoom, skip);
                    if (color == 0 && border > 0 && touches(x - border, y - border, w, h, zoom, skip, border)) color = borderColor;
                    image.setPixelRGBA(x, y, color);
                }
            location = ResourceLocation.fromNamespaceAndPath(HudCompassFaces.MODID, "icon/" + nextId++);
            Minecraft.getInstance().getTextureManager().register(location, new DynamicTexture(image));
            return location;
        }

        private int at(int x, int y, int w, int h, int zoom, int skip) {
            if (x < 0 || y < 0 || x >= w || y >= h) return 0;
            int color = pixels.getPixelRGBA(Math.min((2 * x + 1) * skip / (2 * zoom), pixels.getWidth() - 1),
                    Math.min((2 * y + 1) * skip / (2 * zoom), pixels.getHeight() - 1));
            return color >>> 24 > 25 ? color : 0;
        }

        private boolean touches(int x, int y, int w, int h, int zoom, int skip, int border) {
            for (int dy = -border; dy <= border; dy++)
                for (int dx = -border; dx <= border; dx++)
                    if (at(x + dx, y + dy, w, h, zoom, skip) != 0) return true;
            return false;
        }

        private void close() {
            if (location != null) Minecraft.getInstance().getTextureManager().release(location);
            location = null;
            madeFor = null;
        }
    }

    /** The longest side an icon may have, in texture pixels. The largest vanilla one is the warden with 36. */
    private static final int MAX_DOTS = 40;
    private static final Map<Key, Icon> ICONS = new LinkedHashMap<>(64, 0.75f, true);
    private static final Map<Key, LivingEntity> PENDING = new LinkedHashMap<>();
    private static int nextId;

    private MobIcons() {}

    /** The icon for this mob, or null while it is not ready or cannot be made. */
    public static Icon get(LivingEntity entity) {
        FacesConfig.IconMode mode = FacesConfig.ICON_MODE.get();
        if (mode == FacesConfig.IconMode.OFF) return null;
        Key key;
        try {
            key = new Key(entity.getType(), renderer(entity).getTextureLocation(entity), Sitter.look(entity), mode);
        } catch (Exception e) {
            return null;
        }
        Icon icon = ICONS.get(key);
        if (icon != null) return icon.pixels == null ? null : icon;
        PENDING.putIfAbsent(key, entity);
        return null;
    }

    public static void generateNext() {
        if (PENDING.isEmpty()) return;
        var it = PENDING.entrySet().iterator();
        var next = it.next();
        it.remove();
        LivingEntity entity = next.getValue();
        if (entity.isRemoved()) return;

        Icon icon = FAILED;
        try {
            icon = generate(entity, next.getKey());
        } catch (Exception e) {
            LOGGER.warn("Could not make a compass icon for {}", EntityType.getKey(entity.getType()), e);
        }
        ICONS.put(next.getKey(), icon);
        if (ICONS.size() > MAX_CACHED) {
            var oldest = ICONS.entrySet().iterator();
            release(oldest.next().getValue());
            oldest.remove();
        }
    }

    public static void clear() {
        ICONS.values().forEach(MobIcons::release);
        ICONS.clear();
        PENDING.clear();
    }

    private static void release(Icon icon) {
        if (icon.pixels == null) return;
        icon.close();
        icon.pixels.close();
    }

    private static Icon generate(LivingEntity entity, Key key) throws IOException {
        // A hand-drawn icon in a resource pack always wins.
        var drawn = Minecraft.getInstance().getResourceManager().getResource(
                EntityType.getKey(key.type).withPath(p -> "textures/hudcompassfaces/" + p + ".png"));
        if (drawn.isPresent()) {
            try (var in = drawn.get().open()) {
                return new Icon(NativeImage.read(in), 1);
            }
        }
        var picture = IconRenderer.render(renderer(entity), entity,
                key.mode == FacesConfig.IconMode.HEAD_FIRST, IconSpec.load(key.type));
        return picture == null ? FAILED : new Icon(picture.image(), picture.density());
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static EntityRenderer<LivingEntity> renderer(LivingEntity entity) {
        return (EntityRenderer) Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity);
    }

    @SubscribeEvent
    public static void hideNameTag(RenderNameTagEvent event) {
        if (IconRenderer.active) event.setCanRender(TriState.FALSE);
    }
}
