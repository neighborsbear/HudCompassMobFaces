package hudcompassfaces.mixin;

import hudcompassfaces.client.CuriosCompass;
import hudcompassfaces.client.MobFaceOverlay;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "dev.gigaherz.hudcompass.client.HudOverlay", remap = false)
public class HudOverlayMixin {
    /** TAIL is reached only when HUD Compass has decided to draw, so both share one visibility rule. */
    @Inject(method = "render", at = @At("TAIL"))
    private void hudcompassfaces$drawFaces(GuiGraphics graphics, DeltaTracker delta, CallbackInfo ci) {
        MobFaceOverlay.render(graphics, delta);
    }

    /** A compass worn in a Curios slot counts as held and as carried. */
    @Inject(method = {"findCompassInInventory", "findCompassInHands"}, at = @At("RETURN"), cancellable = true, require = 2)
    private void hudcompassfaces$checkCurios(CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() && CuriosCompass.isWorn()) cir.setReturnValue(true);
    }
}
