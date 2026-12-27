package hudcompassfaces.mixin;

import net.minecraft.world.entity.monster.Shulker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Shulker.class)
public interface ShulkerAccessor {
    @Accessor("currentPeekAmount")
    void hudcompassfaces$setPeek(float amount);

    @Accessor("currentPeekAmountO")
    void hudcompassfaces$setPeekBefore(float amount);
}
