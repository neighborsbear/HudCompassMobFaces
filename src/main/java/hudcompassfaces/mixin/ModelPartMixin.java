package hudcompassfaces.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import hudcompassfaces.client.IconRenderer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While an icon is drawn, every part stays in the model's resting pose, whatever the animation asks for. */
@Mixin(ModelPart.class)
public abstract class ModelPartMixin {
    @Shadow public float x;
    @Shadow public float y;
    @Shadow public float z;
    @Shadow public float xScale;
    @Shadow public float yScale;
    @Shadow public float zScale;
    @Shadow private PartPose initialPose;

    @Inject(method = "translateAndRotate", at = @At("HEAD"), cancellable = true)
    private void hudcompassfaces$rest(PoseStack stack, CallbackInfo ci) {
        if (!IconRenderer.isFrozen()) return;
        PartPose rest = initialPose;
        // Parts built by hand have no resting pose of their own.
        if (rest == PartPose.ZERO && (x != 0 || y != 0 || z != 0)) return;
        stack.translate(rest.x / 16, rest.y / 16, rest.z / 16);
        stack.mulPose(Axis.ZP.rotation(rest.zRot));
        stack.mulPose(Axis.YP.rotation(rest.yRot));
        stack.mulPose(Axis.XP.rotation(rest.xRot));
        stack.scale(xScale, yScale, zScale);
        ci.cancel();
    }
}
