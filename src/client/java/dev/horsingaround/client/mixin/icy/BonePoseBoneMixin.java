package dev.horsingaround.client.mixin.icy;

import dev.horsingaround.client.render.IcyCartDrawing;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

/** One bone of a {@link BonePoseMixin}: Icy's mod keeps its scale, rotation and position, three numbers each. */
@Pseudo
@Mixin(targets = "icy.betterhorses.net.anim.BonePose$Bone", remap = false)
public abstract class BonePoseBoneMixin implements IcyCartDrawing.Bone {
	@Shadow(remap = false)
	@Final
	private float[] values;

	@Override
	public void horsingaround$set(final int number, final float value) {
		this.values[number] = value;
	}
}
