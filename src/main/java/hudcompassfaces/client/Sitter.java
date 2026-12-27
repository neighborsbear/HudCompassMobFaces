package hudcompassfaces.client;

import hudcompassfaces.mixin.EntityAccessor;
import hudcompassfaces.mixin.ShulkerAccessor;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.VariantHolder;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.animal.TropicalFish;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.npc.VillagerDataHolder;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.ArrayList;
import java.util.List;

/** Tells differently coloured mobs of one kind apart, and makes a calm copy of a mob to draw the icon from. */
final class Sitter {
    /** The first synched-data id after those of Mob itself: pose, health, flags and so on come before it. */
    private static final int FIRST_OWN_DATA = 16;

    private Sitter() {}

    static Object look(LivingEntity entity) {
        List<Object> look = new ArrayList<>();
        look.add(entity.isBaby());
        if (entity instanceof VariantHolder<?> holder && holder.getVariant() != null) look.add(holder.getVariant());
        if (entity instanceof TropicalFish fish) {
            look.add(fish.getBaseColor());
            look.add(fish.getPatternColor());
        }
        if (entity instanceof Sheep sheep) {
            look.add(sheep.getColor());
            look.add(sheep.isSheared());
        }
        if (entity instanceof Horse horse) look.add(horse.getMarkings());
        if (entity instanceof VillagerDataHolder villager) {
            look.add(villager.getVillagerData().getType());
            look.add(villager.getVillagerData().getProfession());
        }
        return look;
    }

    /** A new mob that looks the same but stands still, unhurt and awake with nothing in its hands, or null. */
    static LivingEntity copy(LivingEntity original) {
        if (!(original.getType().create(original.level()) instanceof LivingEntity copy)) return null;
        var values = original.getEntityData().getNonDefaultValues();
        boolean vanilla = BuiltInRegistries.ENTITY_TYPE.getKey(original.getType()).getNamespace().equals("minecraft");
        if (values != null) {
            List<SynchedEntityData.DataValue<?>> own = new ArrayList<>();
            for (var value : values) {
                if (value.id() < FIRST_OWN_DATA) continue;
                // In vanilla mobs these hold passing states such as sitting or sleeping; a sheep keeps its colour there.
                boolean state = value.value() instanceof Boolean || value.value() instanceof Byte;
                if (vanilla && state && !(original instanceof Sheep)) continue;
                own.add(value);
            }
            copy.getEntityData().assignValues(own);
        }
        if (copy instanceof Mob mob) mob.setBaby(original.isBaby());
        copy.setPos(original.position());
        copy.setOldPosAndRot();
        // A bee in the air leans forward and shows its back.
        copy.setOnGround(true);
        // Fish on dry land are drawn lying on their side.
        if (copy instanceof WaterAnimal) ((EntityAccessor) copy).hudcompassfaces$setInWater(true);
        // A shut shulker is just a box, so let it peek out of its shell.
        if (copy instanceof ShulkerAccessor shulker) {
            shulker.hudcompassfaces$setPeek(0.3f);
            shulker.hudcompassfaces$setPeekBefore(0.3f);
        }
        if (copy instanceof Pufferfish puffer) puffer.setPuffState(Pufferfish.STATE_FULL);
        return copy;
    }
}
