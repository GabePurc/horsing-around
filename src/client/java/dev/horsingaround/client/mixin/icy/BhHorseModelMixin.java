package dev.horsingaround.client.mixin.icy;

import dev.horsingaround.client.render.AnimatedHorseModel;
import dev.horsingaround.client.render.Legs;
import dev.horsingaround.client.render.RidePoseState;
import dev.horsingaround.client.render.SaddleMotion;
import dev.horsingaround.ride.RideState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Icy's horse models animate their own gaits: the body bobs and pitches with the stride, and banks into turns. On a
 * horse this mod rides they are treated as an animation pack's are: the horse banks with this mod's lean alone (Icy's on
 * top of it leaned nearly twice as far), the stride's motion is Icy's alone (measured here, so the rider rides it and no
 * vanilla-timed motion is laid over it), the ride fits its legs (where the hooves stand, how long the legs are), and adds
 * what it adds to any self-animated model (AnimatedHorseModel: hooves on the ground, jumps, neck, tail, stirrups). Runs for each layer Icy draws (its tack layers animate their own
 * copy of the model), so they stay together.
 */
@Pseudo
@Mixin(targets = "icy.betterhorses.net.client.render.BhHorseModel", remap = false)
public abstract class BhHorseModelMixin {
	/** Where the saddle sits: this far above the body's pivot, model pixels (where Icy's own models seat the rider). */
	@Unique
	private static final float SADDLE_UP = 5.0F;
	/** The most a leg stays out over the back (pixels): some breeds stand with a hind leg this much out, and Icy's own steps up have it out further. */
	@Unique
	private static final float OUT_MOST = 0.5F;

	@Shadow(remap = false)
	@Final
	private ModelPart body;
	@Shadow(remap = false)
	@Final
	private ModelPart neck;
	@Shadow(remap = false)
	@Final
	private ModelPart tail;
	@Shadow(remap = false)
	@Final
	private ModelPart frontLeftLeg;
	@Shadow(remap = false)
	@Final
	private ModelPart frontRightLeg;
	@Shadow(remap = false)
	@Final
	private ModelPart backLeftLeg;
	@Shadow(remap = false)
	@Final
	private ModelPart backRightLeg;
	@Shadow(remap = false)
	@Final
	private ModelPart rootPart;

	/** The saddle layer's stirrups (looked up the first time; other layers have none). */
	@Unique
	private @Nullable ModelPart horsingaround$leftStirrup;
	@Unique
	private @Nullable ModelPart horsingaround$rightStirrup;
	@Unique
	private boolean horsingaround$stirrupsLooked;
	/** A leg was drawn shorter the last time (Icy's own pose doesn't say how long they are). */
	@Unique
	private boolean horsingaround$shortened;

	/**
	 * Only the ride's lean banks the horse, and only the ride's jump tilt (nose up taking off, down to land) tilts it in a
	 * jump: Icy's jumps tilt its body too, which leant it back twice as far (user, 2026-11-02). Its jumps' legs, neck and
	 * head stay. And in the air its legs keep still: Icy's model paddles them in a panic all through a glide in its
	 * Glidewing Harness, and flails them in a long fall; they hold the jump's shape instead, as on any horse this mod rides.
	 */
	@Unique
	private void horsingaround$ourBank(final Object state, final @Nullable RideState ride) {
		if (this.horsingaround$shortened) {
			this.frontLeftLeg.yScale = 1.0F;
			this.frontRightLeg.yScale = 1.0F;
			this.backLeftLeg.yScale = 1.0F;
			this.backRightLeg.yScale = 1.0F;
			this.horsingaround$shortened = false;
		}
		if (ride != null) {
			final BhHorseRenderStateAccess icy = (BhHorseRenderStateAccess) state;
			icy.horsingaround$setBankWeight(0.0F);
			icy.horsingaround$setJumpPitchScale(0.0F);
			icy.horsingaround$setPanicWeight(0.0F);
			icy.horsingaround$setJumpFlail(0.0F);
		}
	}

	/** Once Icy's model is posed, for the horse this mod rides: {@code time} is its age in ticks. */
	@Unique
	private void horsingaround$ride(final Object state, final @Nullable RideState ride, final float time) {
		if (ride == null) {
			return;
		}
		// Its jump clip moves the hind legs across the body and turns one about its length (play-test, 2026-11-06: they
		// went sideways for a moment in every jump). The ride's jump shape only swings legs fore and aft, so that stayed.
		final float clip = ((BhHorseRenderStateAccess) state).horsingaround$jumpLegWeight();
		if (clip > 0.0F) {
			AnimatedHorseModel.straighten(this.frontLeftLeg, clip);
			AnimatedHorseModel.straighten(this.frontRightLeg, clip);
			AnimatedHorseModel.straighten(this.backLeftLeg, clip);
			AnimatedHorseModel.straighten(this.backRightLeg, clip);
		}
		final PartPose initial = this.body.getInitialPose();
		SaddleMotion.measure(ride, this.body, initial.x(), initial.y() - SADDLE_UP, initial.z());
		ride.animatedWholeRear = false;
		AnimatedHorseModel.fitLegs(this.frontLeftLeg, this.backLeftLeg, ride);
		final float partialTicks = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true);
		// (Their hind legs reach to the top of the back: drawn up over a step, they stood out over the rump. They get shorter there instead.)
		final float measured = Legs.back(this.body);
		if (!Float.isNaN(measured)) {
			ride.bodyTop = measured;
		}
		final float back = ride.bodyTop;
		final float frontLeft = Mth.clamp(Legs.out(this.frontLeftLeg, this.body, back), -Legs.UNDER_BACK, OUT_MOST);
		final float frontRight = Mth.clamp(Legs.out(this.frontRightLeg, this.body, back), -Legs.UNDER_BACK, OUT_MOST);
		final float backLeft = Mth.clamp(Legs.out(this.backLeftLeg, this.body, back), -Legs.UNDER_BACK, OUT_MOST);
		final float backRight = Mth.clamp(Legs.out(this.backRightLeg, this.body, back), -Legs.UNDER_BACK, OUT_MOST);
		AnimatedHorseModel.legs(
			this.rootPart, 16.0F / this.rootPart.yScale, this.frontLeftLeg, this.frontRightLeg, this.backLeftLeg, this.backRightLeg, ride, partialTicks
		);
		horsingaround$under(this.frontLeftLeg, back, frontLeft);
		horsingaround$under(this.frontRightLeg, back, frontRight);
		horsingaround$under(this.backLeftLeg, back, backLeft);
		horsingaround$under(this.backRightLeg, back, backRight);
		AnimatedHorseModel.tail(this.tail, ride, partialTicks);
		if (AnimatedHorseModel.neck(this.neck, ride, time, partialTicks)) {
			ride.animatedShakeFrames++;
		}
		if (!this.horsingaround$stirrupsLooked) {
			this.horsingaround$leftStirrup = AnimatedHorseModel.find(this.rootPart, "left_saddle");
			this.horsingaround$rightStirrup = AnimatedHorseModel.find(this.rootPart, "right_saddle");
			this.horsingaround$stirrupsLooked = true;
		}
		AnimatedHorseModel.stirrups(this.horsingaround$leftStirrup, this.horsingaround$rightStirrup, this.body);
	}

	@Unique
	private void horsingaround$under(final ModelPart part, final float back, final float most) {
		final Legs.Leg leg = Legs.of(part);
		final float more = leg == null ? 0.0F : Legs.out(part, this.body, back) - most;
		// (Not a number where no body has been drawn yet: left as it is.)
		if (more > 0.0F) {
			Legs.shorten(part, leg, this.body, more);
			this.horsingaround$shortened = true;
		}
	}

	//? if >=1.21.2 {
	@Inject(method = "setupAnim(Licy/betterhorses/net/client/render/BhHorseRenderState;)V", at = @At("HEAD"))
	private void horsingaround$beforePosing(@Coerce final Object state, final CallbackInfo ci) {
		horsingaround$ourBank(state, ((RidePoseState) state).horsingaround$rideState());
	}

	// (At every return: drawing the same model again in a frame, Icy's restores the pose it saved and returns early.)
	@Inject(method = "setupAnim(Licy/betterhorses/net/client/render/BhHorseRenderState;)V", at = @At("RETURN"))
	private void horsingaround$posed(@Coerce final Object state, final CallbackInfo ci) {
		horsingaround$ride(state, ((RidePoseState) state).horsingaround$rideState(), ((net.minecraft.client.renderer.entity.state.LivingEntityRenderState) state).ageInTicks);
	}
	//?} else {
	/*// Before 1.21.2 Icy's model fills a state of its own from the horse, then poses from it here: this mod's is that of the
	// horse being drawn (nothing else is posed while it is).
	@Inject(method = "setupState", at = @At("HEAD"))
	private void horsingaround$beforePosing(@Coerce final Object state, final CallbackInfo ci) {
		horsingaround$ourBank(state, horsingaround$drawnRide());
	}

	@Inject(method = "setupState", at = @At("RETURN"))
	private void horsingaround$posed(@Coerce final Object state, final CallbackInfo ci) {
		horsingaround$ride(state, horsingaround$drawnRide(), ((BhHorseRenderStateAccess) state).horsingaround$ageInTicks());
	}

	@Unique
	private static @Nullable RideState horsingaround$drawnRide() {
		return dev.horsingaround.client.render.LegacyRenderState.state() instanceof RidePoseState pose ? pose.horsingaround$rideState() : null;
	}
	*///?}
}
