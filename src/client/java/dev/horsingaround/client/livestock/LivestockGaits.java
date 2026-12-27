package dev.horsingaround.client.livestock;

import com.dragn0007.dragnlivestock.client.event.LivestockOverhaulClientEvent;
import com.dragn0007.dragnlivestock.entities.util.AbstractOMount;
import com.dragn0007.dragnlivestock.entities.util.LOAnims;
import dev.horsingaround.client.mixin.livestock.AnimationControllerAccessor;
import dev.horsingaround.ride.RideState;
import dev.horsingaround.ride.RideStateHolder;
import dev.horsingaround.ride.RideTuning;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
//? if >=1.20.5 {
import software.bernie.geckolib.animation.Animation;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.animation.RawAnimation;
//?} else {
/*import software.bernie.geckolib.core.animation.Animation;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.animation.RawAnimation;
*///?}

/**
 * Which of Livestock Overhaul's animations a horse this mod rides is drawn with, and how fast: its walk, trot, run and
 * sprint for the walk, trot, canter and gallop, at the pace it goes over the ground (which every client sees, so it looks
 * the same to all of them). In a jump the stride all but stops, and the legs take the ride's shape (LivestockModel).
 */
public final class LivestockGaits {
	private static final RawAnimation SPANISH_WALK = RawAnimation.begin().then("spanish_walk", Animation.LoopType.LOOP);
	/** By gait, blocks a second its hooves cover on the ground in that animation, on the mod's plain horse. */
	private static final float[] NATURAL = {1.25F, 1.25F, 3.6F, 7.7F, 8.5F};
	/** The plain horse's leg length as the ride has it (AnimatedHorseModel.fitLegs). */
	private static final float NATURAL_LEG = 1.05F;
	/** How much of a pace beyond the natural one goes into a faster stride, not a longer one, and the fastest. */
	private static final double QUICKEN = 0.7;
	private static final float FASTEST = 1.8F;
	private static final float SLOWEST = 0.3F;
	/** The stride left in the air. */
	private static final float AIR_STRIDE = 0.05F;
	/** Slower than this is standing, blocks a tick. */
	private static final float STILL = 0.012F;
	/** A gait is kept until the pace is this far (a share of the horse's own speed) into the next. */
	private static final float KEEP = 0.04F;
	/** Changes of speed smaller than this aren't worth making. */
	private static final double STEP = 0.01;

	private LivestockGaits() {
	}

	/** Sets the animation of a mount this mod rides; false leaves it to Livestock Overhaul (any other, or one bucking). */
	public static boolean animate(final AbstractOMount horse, final AnimationState<?> state) {
		final RideStateHolder holder = (RideStateHolder) horse;
		if (!holder.horsingaround$playerRidden() || !horse.isTamed() || horse.isWearingRodeoHarness()) {
			return false;
		}
		final RideState ride = holder.horsingaround$ride();
		final AnimationController<?> controller = state.getController();
		final float pace = ride.groundSpeed(state.getPartialTick());
		if (horse.isInWater() && !horse.onGround()) {
			controller.setAnimation(LOAnims.SWIM);
			speed(controller, state, 1.0);
			return true;
		}
		if (pace < STILL) {
			controller.setAnimation(LOAnims.IDLE);
			speed(controller, state, 1.0);
			return true;
		}
		final double dx = horse.getX() - horse.xo;
		final double dz = horse.getZ() - horse.zo;
		final float yaw = horse.yBodyRot * Mth.DEG_TO_RAD;
		final double forward = dz * Mth.cos(yaw) - dx * Mth.sin(yaw);
		final double right = -dx * Mth.cos(yaw) - dz * Mth.sin(yaw);
		final int gait = ride.shownGait = forward < 0.0 ? RideTuning.WALK : gait(pace / RideTuning.topSpeed(horse), ride.shownGait);
		final boolean sideways = Math.abs(right) > Math.abs(forward);
		controller.setAnimation(switch (gait) {
			case RideTuning.WALK -> sideways ? right > 0.0 ? LOAnims.RIGHT_WALK_STRAFE : LOAnims.LEFT_WALK_STRAFE
				: forward < 0.0 ? LOAnims.BACKWARDS_WALK : spanishWalk(horse) ? SPANISH_WALK : LOAnims.WALK;
			case RideTuning.TROT -> sideways ? right > 0.0 ? LOAnims.RIGHT_TROT_STRAFE : LOAnims.LEFT_TROT_STRAFE : LOAnims.TROT;
			case RideTuning.CANTER -> LOAnims.RUN;
			default -> LOAnims.SPRINT;
		});
		final double natural = NATURAL[gait] * ride.legLength / NATURAL_LEG;
		final float stride = Mth.clamp((float) Math.pow(pace * 20.0 / natural, QUICKEN), SLOWEST, FASTEST);
		speed(controller, state, Mth.lerp(ride.airLegs(state.getPartialTick()), stride, AIR_STRIDE));
		return true;
	}

	/** The gait whose pace this is (a share of the horse's own speed), leaving {@code shown} only once clearly out of it. */
	private static int gait(final float share, final int shown) {
		int gait = RideTuning.WALK;
		while (gait < RideTuning.GALLOP) {
			final float between = (RideTuning.GAIT_SPEED[gait] + RideTuning.GAIT_SPEED[gait + 1]) * 0.5F;
			if (share < between + (gait < shown ? -KEEP : KEEP)) {
				break;
			}
			gait++;
		}
		return gait;
	}

	/** Its Spanish walk, while the rider holds the key for it. */
	private static boolean spanishWalk(final AbstractOMount horse) {
		return LivestockOverhaulClientEvent.HORSE_SPANISH_WALK_TOGGLE.isDown() && horse.getControllingPassenger() == Minecraft.getInstance().player;
	}

	/**
	 * Changes how fast the animation plays from where it is: GeckoLib counts its time as the speed times the ticks since it
	 * started, so a new speed alone would jump it to another point of the stride.
	 */
	private static void speed(final AnimationController<?> controller, final AnimationState<?> state, final double speed) {
		final double before = controller.getAnimationSpeed();
		if (Math.abs(speed - before) < STEP) {
			return;
		}
		final AnimationControllerAccessor clock = (AnimationControllerAccessor) controller;
		final double played = (state.animationTick - clock.horsingaround$tickOffset()) * before;
		if (played > 0.0) {
			clock.horsingaround$setTickOffset(state.animationTick - played / speed);
		}
		controller.setAnimationSpeed(speed);
	}
}
