package hudcompassfaces.mixin;

import hudcompassfaces.client.HeadFinder;
import hudcompassfaces.client.IconRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The same as {@link ModelPartMixin} for GeckoLib mobs. Does nothing when GeckoLib is not installed. */
@Pseudo
@Mixin(targets = "software.bernie.geckolib.model.GeoModel", remap = false)
public abstract class GeoModelMixin {
    @Inject(method = "handleAnimations", at = @At("RETURN"), require = 0, remap = false)
    private void hudcompassfaces$rest(CallbackInfo ci) {
        if (IconRenderer.isFrozen()) HeadFinder.restGeckoBones(this);
    }
}
