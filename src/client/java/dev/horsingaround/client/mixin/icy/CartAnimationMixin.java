package dev.horsingaround.client.mixin.icy;

import dev.horsingaround.client.render.IcyCartDrawing;
import dev.horsingaround.ride.CartTrail;
import java.util.function.Function;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Once Icy's mod has animated a cart for a frame, one rolling behind a horse this mod rides is posed by its wheels: see {@link IcyCartDrawing}. */
@Pseudo
@Mixin(targets = "icy.betterhorses.net.entity.HorseCartEntity", remap = false)
public abstract class CartAnimationMixin {
	@Inject(method = "animate", at = @At("RETURN"), remap = false)
	private void horsingaround$posed(final double age, final float partialTick, final boolean frozen, final Function<?, ?> clips, @Coerce final Object pose, final CallbackInfo ci) {
		if (this instanceof CartTrail.Lean cart && cart.horsingaround$rolling() && pose instanceof IcyCartDrawing.Pose bones) {
			IcyCartDrawing.pose(cart, bones, partialTick);
		}
	}
}
