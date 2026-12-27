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
import java.util.Map;

/**
 * Turns mobs into small face textures. Each kind of mob is rendered once, off screen, from its own model and
 * texture, so modded mobs need no prepared icon. At most one icon is generated per frame.
 */
@EventBusSubscriber(modid = HudCompassFaces.MODID, value = Dist.CLIENT)
public final class MobIcons {
    private static final int MAX_CACHED = 256;
    private static final Logger LOGGER = LogUtils.getLogger();

    private record Key(EntityType<?> type, ResourceLocation skin, FacesConfig.IconMode mode) {}
    /** location is null when generation failed, so the overlay falls back to a dot. */
    public record Icon(ResourceLocation location, int width, int height) {}
    private static final Icon FAILED = new Icon(null, 0, 0);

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
            key = new Key(entity.getType(), renderer(entity).getTextureLocation(entity), mode);
        } catch (Exception e) {
            return null;
        }
        Icon icon = ICONS.get(key);
        if (icon != null) return icon.location == null ? null : icon;
        PENDING.putIfAbsent(key, entity);
        return null;
    }

    public static void generateNext() {
        if (PENDING.isEmpty()) return;
        var it = PENDING.entrySet().iterator();
        var next = it.next();
        it.remove();
        LivingEntity entity = next.getValue();
        // A burning or hurt mob would be captured with flames or a red tint; it is queued again when next drawn.
        if (entity.isRemoved() || entity.isOnFire() || entity.hurtTime > 0 || entity.deathTime > 0) return;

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
        if (icon.location != null) Minecraft.getInstance().getTextureManager().release(icon.location);
    }

    private static Icon generate(LivingEntity entity, Key key) throws IOException {
        NativeImage image;
        // A hand-drawn icon in a resource pack always wins.
        var drawn = Minecraft.getInstance().getResourceManager().getResource(
                EntityType.getKey(key.type).withPath(p -> "textures/hudcompassfaces/" + p + ".png"));
        if (drawn.isPresent()) {
            try (var in = drawn.get().open()) {
                image = NativeImage.read(in);
            }
        } else {
            image = IconRenderer.render(renderer(entity), entity, key.skin,
                    key.mode == FacesConfig.IconMode.HEAD_FIRST, IconSpec.load(key.type));
        }
        if (image == null) return FAILED;

        int width = image.getWidth(), height = image.getHeight();
        ResourceLocation location = ResourceLocation.fromNamespaceAndPath(HudCompassFaces.MODID, "icon/" + nextId++);
        Minecraft.getInstance().getTextureManager().register(location, new DynamicTexture(image));
        return new Icon(location, width, height);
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
