package hudcompassfaces.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.capabilities.EntityCapability;
import net.neoforged.neoforge.items.IItemHandler;

/** Reads Curios slots through its dependency-free capability; simply finds nothing when Curios is absent. */
public final class CuriosCompass {
    private static final EntityCapability<IItemHandler, Void> CURIOS = EntityCapability.createVoid(
            ResourceLocation.fromNamespaceAndPath("curios", "item_handler"), IItemHandler.class);
    private static final TagKey<Item> SHOWS_COMPASS = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("hudcompass", "makes_hudcompass_visible"));

    private CuriosCompass() {}

    public static boolean isWorn() {
        var player = Minecraft.getInstance().player;
        if (player == null) return false;
        IItemHandler items = player.getCapability(CURIOS);
        if (items == null) return false;
        for (int i = 0; i < items.getSlots(); i++)
            if (items.getStackInSlot(i).is(SHOWS_COMPASS)) return true;
        return false;
    }
}
