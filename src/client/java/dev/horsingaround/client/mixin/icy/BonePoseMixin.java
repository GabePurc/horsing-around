package dev.horsingaround.client.mixin.icy;

import dev.horsingaround.client.render.IcyCartDrawing;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/** How the bones of one of Icy's carts are posed for a frame: see {@link IcyCartDrawing}. */
@Pseudo
@Mixin(targets = "icy.betterhorses.net.anim.BonePose", remap = false)
public abstract class BonePoseMixin implements IcyCartDrawing.Pose {
	@Shadow(remap = false)
	@Final
	private Map<String, ?> bones;
	@Unique
	private float horsingaround$roll;

	@Override
	public IcyCartDrawing.@Nullable Bone horsingaround$bone(final String name) {
		return (IcyCartDrawing.Bone) this.bones.get(name);
	}

	@Override
	public float horsingaround$roll() {
		return this.horsingaround$roll;
	}

	@Override
	public void horsingaround$roll(final float degrees) {
		this.horsingaround$roll = degrees;
	}
}
