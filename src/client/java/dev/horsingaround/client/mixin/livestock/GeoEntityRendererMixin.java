package dev.horsingaround.client.mixin.livestock;

import com.dragn0007.dragnlivestock.entities.util.AbstractOMount;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.horsingaround.client.livestock.LivestockModel;
import dev.horsingaround.ride.RideState;
import dev.horsingaround.ride.RideStateHolder;
import net.minecraft.world.entity.Entity;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/**
 * Livestock Overhaul's horses are drawn by GeckoLib's renderer, not the game's for living things: the ride's pose goes on
 * here, as LivingEntityRendererMixin and the horse models get it (LivestockModel). Anything else GeckoLib draws passes
 * straight through. (Not on a re-render: a coat or tack layer, drawn on the same pose and bones.)
 */
@Mixin(value = GeoEntityRenderer.class, remap = false)
public abstract class GeoEntityRendererMixin {
	@Inject(
		method = "preRender",
		at = @At(value = "FIELD", target = "Lsoftware/bernie/geckolib/renderer/GeoEntityRenderer;entityRenderTranslations:Lorg/joml/Matrix4f;", opcode = Opcodes.PUTFIELD, shift = At.Shift.AFTER),
		remap = false
	)
	private void horsingaround$tilt(
		final CallbackInfo ci, @Local(argsOnly = true) final PoseStack poseStack, @Local(argsOnly = true) final Entity drawn, @Local(argsOnly = true) final boolean again,
		@Local(argsOnly = true, ordinal = 0) final float partialTicks
	) {
		if (!again && drawn instanceof AbstractOMount horse && RideStateHolder.managedRide(horse) != null) {
			LivestockModel.tilt(horse, poseStack, partialTicks);
		}
	}

	@Inject(
		method = "actuallyRender",
		at = @At(value = "FIELD", target = "Lsoftware/bernie/geckolib/renderer/GeoEntityRenderer;modelRenderTranslations:Lorg/joml/Matrix4f;", opcode = Opcodes.PUTFIELD, shift = At.Shift.AFTER),
		remap = false
	)
	private void horsingaround$ride(
		final CallbackInfo ci, @Local(argsOnly = true) final PoseStack poseStack, @Local(argsOnly = true) final Entity drawn, @Local(argsOnly = true) final BakedGeoModel model,
		@Local(argsOnly = true) final boolean again, @Local(argsOnly = true, ordinal = 0) final float partialTicks
	) {
		final RideState ride = again || !(drawn instanceof AbstractOMount) ? null : RideStateHolder.managedRide(drawn);
		if (ride != null) {
			LivestockModel.ride(model, (AbstractOMount) drawn, ride, poseStack, partialTicks);
		}
	}
}
