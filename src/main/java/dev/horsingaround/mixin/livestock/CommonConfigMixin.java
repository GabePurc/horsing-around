package dev.horsingaround.mixin.livestock;

import com.dragn0007.dragnlivestock.util.LivestockOverhaulCommonConfig;
import dev.horsingaround.ride.LivestockCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hands Livestock Overhaul's setting for how long its horses sprint to LivestockCompat, which every build has (its classes, not). */
@Mixin(value = LivestockOverhaulCommonConfig.class, remap = false)
public abstract class CommonConfigMixin {
	@Inject(method = "<clinit>", at = @At("TAIL"), remap = false)
	private static void horsingaround$sprintTime(final CallbackInfo ci) {
		LivestockCompat.sprintSeconds = () -> LivestockOverhaulCommonConfig.BASE_HORSE_SPRINT_TIME.get();
	}
}
