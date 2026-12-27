package dev.horsingaround.client.mixin.livestock;

import com.dragn0007.dragnlivestock.entities.donkey.ODonkey;
import com.dragn0007.dragnlivestock.entities.horse.OHorse;
import com.dragn0007.dragnlivestock.entities.mule.OMule;
import com.dragn0007.dragnlivestock.entities.util.AbstractOMount;
import dev.horsingaround.client.livestock.LivestockGaits;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
//? if >=1.20.5 {
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.animation.PlayState;
//?} else {
/*import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.object.PlayState;
*///?}

/**
 * Livestock Overhaul picks a mount's animation by its own gaits, which a horse this mod rides never has: it always ran.
 * One of those is animated at the gait it goes instead (LivestockGaits). (The unicorn is an OHorse.)
 */
@Mixin(value = {OHorse.class, ODonkey.class, OMule.class}, remap = false)
public abstract class GaitAnimationMixin {
	@Inject(method = "predicate", at = @At("HEAD"), cancellable = true, remap = false)
	private void horsingaround$gait(final AnimationState<?> state, final CallbackInfoReturnable<PlayState> cir) {
		if (LivestockGaits.animate((AbstractOMount) (Object) this, state)) {
			cir.setReturnValue(PlayState.CONTINUE);
		}
	}
}
