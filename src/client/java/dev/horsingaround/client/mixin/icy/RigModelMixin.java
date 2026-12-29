package dev.horsingaround.client.mixin.icy;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.horsingaround.client.render.IcyCartDrawing;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Icy's renderer has turned and tilted the cart by now (its +x to the cart's right, +z behind): the lean over, see {@link IcyCartDrawing}. */
@Pseudo
@Mixin(targets = "icy.betterhorses.net.client.render.rig.RigModel", remap = false)
public abstract class RigModelMixin {
	@Inject(method = "render", at = @At("HEAD"), remap = false)
	private void horsingaround$lean(
		final PoseStack poseStack, final VertexConsumer consumer, @Coerce final Object pose, final int light, final int overlay, final int color, final CallbackInfo ci
	) {
		if (pose instanceof IcyCartDrawing.Pose bones) {
			IcyCartDrawing.lean(bones, poseStack);
		}
	}
}
