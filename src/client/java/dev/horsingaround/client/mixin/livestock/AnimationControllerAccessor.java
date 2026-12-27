package dev.horsingaround.client.mixin.livestock;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
//? if >=1.20.5 {
import software.bernie.geckolib.animation.AnimationController;
//?} else
/*import software.bernie.geckolib.core.animation.AnimationController;*/

/** When an animation counts from, so its speed can change without its stride jumping (see client/livestock/LivestockGaits). */
@Mixin(value = AnimationController.class, remap = false)
public interface AnimationControllerAccessor {
	@Accessor(value = "tickOffset", remap = false)
	double horsingaround$tickOffset();

	@Accessor(value = "tickOffset", remap = false)
	void horsingaround$setTickOffset(double tick);
}
