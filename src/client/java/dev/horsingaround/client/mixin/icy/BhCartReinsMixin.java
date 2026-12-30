package dev.horsingaround.client.mixin.icy;

//? if <1.21.2 {
/*import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.horsingaround.client.render.CartReins;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Before 1.21.2 Icy's mod draws a cart's reins itself, once the horse is drawn: from the mouth to the fists instead, see CartReins.
@Pseudo
@Mixin(targets = "icy.betterhorses.net.client.render.BhCartReins", remap = false)
public abstract class BhCartReinsMixin {
	@Shadow(remap = false)
	private static void strand(
		final VertexConsumer consumer, final Matrix4f pose, final float dx, final float dy, final float dz, final int startBlockLight, final int endBlockLight,
		final int startSkyLight, final int endSkyLight
	) {
		throw new AssertionError();
	}

	@Inject(method = "render", at = @At("HEAD"), cancellable = true, remap = false)
	private static void horsingaround$tied(final AbstractHorse horse, final float partialTick, final PoseStack poseStack, final MultiBufferSource buffer, final CallbackInfo ci) {
		final Level level = horse.level();
		if (CartReins.draw(horse, partialTick, poseStack, (from, x, y, z, start, end) -> {
			final BlockPos startBlock = BlockPos.containing(start);
			final BlockPos endBlock = BlockPos.containing(end);
			poseStack.pushPose();
			poseStack.translate(from.x, from.y, from.z);
			strand(
				buffer.getBuffer(RenderType.leash()), poseStack.last().pose(), x, y, z, level.getBrightness(LightLayer.BLOCK, startBlock),
				level.getBrightness(LightLayer.BLOCK, endBlock), level.getBrightness(LightLayer.SKY, startBlock), level.getBrightness(LightLayer.SKY, endBlock)
			);
			poseStack.popPose();
		})) {
			ci.cancel();
		}
	}
}
*///?}
