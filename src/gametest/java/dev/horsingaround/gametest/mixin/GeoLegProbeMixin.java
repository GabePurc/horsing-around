package dev.horsingaround.gametest.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.horsingaround.gametest.GeoLegProbe;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/** {@link LegProbeMixin} for the horses GeckoLib draws (Livestock Overhaul's): where the model's pose is taken off again. */
@Mixin(value = GeoEntityRenderer.class, remap = false)
public abstract class GeoLegProbeMixin {
	@Inject(method = "actuallyRender", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;popPose()V"))
	private void horsingaroundtest$measureLegs(
		final CallbackInfo ci, @Local(argsOnly = true) final PoseStack poseStack, @Local(argsOnly = true) final Entity entity, @Local(argsOnly = true) final BakedGeoModel model,
		@Local(argsOnly = true) final boolean again, @Local(argsOnly = true, ordinal = 0) final float partialTicks
	) {
		if (!again) {
			GeoLegProbe.measure(model, entity, poseStack, partialTicks);
		}
	}
}
