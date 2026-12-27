package hudcompassfaces.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Draws the icons on HUD Compass's bar, which spans 90 pixels (one per degree) either side of centre. */
public final class MobFaceOverlay {
    private static final int HALF_WIDTH = 90;
    private static final int CENTER_Y = 14;

    private record Target(LivingEntity entity, double distance) {}

    private MobFaceOverlay() {}

    public static void render(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;

        float partial = delta.getGameTimeDeltaPartialTick(false);
        Vec3 eye = mc.player.getPosition(partial);
        float yaw = Mth.lerp(partial, mc.player.yHeadRotO, mc.player.yHeadRot);
        int range = FacesConfig.RANGE.get();
        int size = FacesConfig.ICON_SIZE.get();
        float centerX = graphics.guiWidth() / 2;

        List<Target> targets = findTargets(mc, eye, range);
        // Farthest first, so the nearest mob ends up on top.
        for (int i = targets.size() - 1; i >= 0; i--) {
            LivingEntity entity = targets.get(i).entity;
            Vec3 pos = entity.getPosition(partial);
            float angle = (float) Math.toDegrees(-Math.atan2(pos.x - eye.x, pos.z - eye.z));
            float offset = Mth.wrapDegrees(angle - yaw);
            if (Math.abs(offset) > HALF_WIDTH) continue;

            float alpha = (float) Mth.clamp((range - targets.get(i).distance) / (range * 0.25), 0.15, 1);
            draw(graphics, entity, centerX + offset, size, alpha);
        }
    }

    private static List<Target> findTargets(Minecraft mc, Vec3 eye, int range) {
        Set<ResourceLocation> hidden = new HashSet<>();
        for (String id : FacesConfig.HIDDEN.get()) hidden.add(ResourceLocation.tryParse(id));

        List<Target> found = new ArrayList<>();
        for (var e : mc.level.entitiesForRendering()) {
            if (!(e instanceof LivingEntity entity) || entity == mc.player || !wanted(entity)) continue;
            double distance = entity.position().distanceTo(eye);
            if (distance > range || !entity.isAlive() || entity.isInvisibleTo(mc.player)
                    || entity.isPassengerOfSameVehicle(mc.player) || entity == mc.player.getVehicle()
                    || hidden.contains(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()))) continue;
            found.add(new Target(entity, distance));
        }
        found.sort(Comparator.comparingDouble(Target::distance));
        int max = FacesConfig.MAX_ICONS.get();
        return found.size() > max ? found.subList(0, max) : found;
    }

    private static boolean wanted(LivingEntity entity) {
        if (entity instanceof AbstractClientPlayer p) return FacesConfig.SHOW_PLAYERS.get() && !p.isSpectator();
        if (!(entity instanceof Mob)) return false;
        return entity instanceof Enemy ? FacesConfig.SHOW_HOSTILE.get() : FacesConfig.SHOW_PEACEFUL.get();
    }

    /** Works in screen pixels: every icon pixel becomes a whole number of them, so nothing is blurred or uneven. */
    private static void draw(GuiGraphics graphics, LivingEntity entity, float x, int size, float alpha) {
        int guiScale = Math.max(1, (int) Minecraft.getInstance().getWindow().getGuiScale());
        graphics.pose().pushPose();
        graphics.pose().scale(1f / guiScale, 1f / guiScale, 1);
        graphics.pose().translate(Math.round(x * guiScale), CENTER_Y * guiScale, 0);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        graphics.setColor(1, 1, 1, alpha);

        MobIcons.Icon icon;
        if (entity instanceof AbstractClientPlayer player) {
            int side = 8 * Math.max(1, Math.round(size * guiScale / 8f));
            PlayerFaceRenderer.draw(graphics, player.getSkin(), -side / 2, -side / 2, side);
        } else if ((icon = MobIcons.get(entity)) != null) {
            int longest = Math.max(icon.width(), icon.height()), room = size * guiScale;
            int zoom = Math.max(1, Math.round((float) room / longest)), shrink = 1;
            while (longest * zoom / shrink > room * 1.3f) shrink++;
            int w = icon.width() * zoom / shrink, h = icon.height() * zoom / shrink;
            graphics.blit(icon.location(), -w / 2, -h / 2, w, h, 0, 0, icon.width(), icon.height(), icon.width(), icon.height());
        } else {
            int r = 2 * guiScale;
            graphics.fill(-r, -r, r, r, entity instanceof Enemy ? 0xFFE04040 : 0xFF50C050);
            graphics.flush();
        }
        graphics.setColor(1, 1, 1, 1);
        graphics.pose().popPose();
    }
}
