package dev.horsingaround.client.mixin.icy;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.horsingaround.ride.CartTrail;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The game leaves out what isn't in view by its box. A cart's box lies low at its horse's height, while the cart is drawn on its
 * wheels, up to a few blocks above that: from close under it, it vanished with the animals in it (user, 2026-12-27). So
 * a cart that would be left out is looked for where it is drawn.
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
	/** From the hitch to the end of a stagecoach, whichever way it heads, and its roof's height. */
	private static final double REACH = 8.5;
	private static final double HEIGHT = 5.0;
	private static final double CLOSE = 24.0;

	@ModifyReturnValue(method = "shouldRender", at = @At("RETURN"))
	private boolean horsingaround$cartInView(final boolean inView, final Entity entity, final Frustum frustum, final double x, final double y, final double z) {
		// (From further away its box is in view with it, and the game leaves far things out for being far.)
		if (inView || entity.distanceToSqr(x, y, z) > CLOSE * CLOSE) {
			return inView;
		}
		final Entity cart = entity instanceof CartTrail.Lean ? entity : entity.getVehicle();
		if (!(cart instanceof CartTrail.Lean lean) || !lean.horsingaround$rolling()) {
			return false;
		}
		final double base = cart.getY() + lean.horsingaround$drawnAbove(1.0F);
		return frustum.isVisible(new AABB(cart.getX() - REACH, base - 1.0, cart.getZ() - REACH, cart.getX() + REACH, base + HEIGHT, cart.getZ() + REACH));
	}
}
