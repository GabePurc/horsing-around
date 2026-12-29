package dev.horsingaround.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.horsingaround.ride.CartTrail;
import dev.horsingaround.ride.IcyCompat;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.joml.Quaternionf;
import org.jspecify.annotations.Nullable;

/**
 * Icy's carts as drawn, behind a horse this mod rides. Its wheel animation jolts the cart's body and bed up and down a
 * fixed amount several times a second, more the faster it goes, and its riders with them; here the cart goes only where
 * its wheels put it (user: "smooth them out fully"), each wheel turning by how far it really rolled, backwards too, and
 * riding on its own suspension. It also leans over (CartTrail). Render thread only. The hooks into Icy's model
 * (mixin/icy, from its 2.5) miss quietly if it changes.
 */
public final class IcyCartDrawing {
	/** The bones of one cart for a frame (Icy's BonePose), and how far over it leans, degrees. */
	public interface Pose {
		@Nullable Bone horsingaround$bone(String name);

		float horsingaround$roll();

		void horsingaround$roll(float degrees);
	}

	/** One of them: its numbers, by SCALE_Z, ROT_X, ROT_Y (radians) and MOVE_Y (pixels). */
	public interface Bone {
		void horsingaround$set(int number, float value);
	}

	private static final int SCALE_Z = 2;
	private static final int ROT_X = 3;
	private static final int ROT_Y = 4;
	private static final int MOVE_Y = 7;
	/** Bones the wheel animation moves, on each of Icy's carts: all to be still, the wheels moving on their own. */
	private static final String[] STILL = {"cart", "cartbody", "cart body", "sides", "axle", "wheels", "back axle", "front axle", "backwheels", "front wheels"};
	private static final String[] COACH_STILL = {"cart", "body"};
	/** The wheels, by CartTrail's FRONT_LEFT..REAR_RIGHT: on both carts 2 and 3 are the rear pair, the wagon's 4 and 5 its front (the odd one on the left). */
	private static final String[] WHEELS = {"wheel5", "wheel4", "wheel3", "wheel2"};
	private static final String[] COACH_WHEELS = {"wheel_front_left", "wheel_front_right", "wheel_back_left", "wheel_back_right"};
	private static final int PIXELS = 16;
	/**
	 * What's hitched to the horse, in Icy's models (pixels, up and behind the cart's origin): the bone, its hinge's height and
	 * distance, and its far end's. Each swings on its hinge and stretches a little to keep that end at the same place on the
	 * horse, wherever the cart has got to (user, 2026-11-06: what's attached to the horse stays attached).
	 */
	private static final String[] SHAFTS = {"Horseleatherbrace", "leather holder", "wooden sides"};
	private static final float[][] SHAFT_AT = {{19.85F, 17.25F, 19.5F, -3.0F}, {24.0F, 17.0F, 24.5F, -3.0F}, {11.0F, 17.5F, 16.0F, -6.0F}};
	private static final String[] COACH_SHAFTS = {"shafts", "traces"};
	private static final float[][] COACH_SHAFT_AT = {{9.0F, 27.0F, 16.0F, -6.0F}, {23.0F, 18.5F, 22.0F, -2.5F}};
	private static final float SHAFT_STRETCH_LEAST = 0.7F;
	private static final float SHAFT_STRETCH_MOST = 3.0F;
	/** How far a shaft's end has been short of where it should be on the horse since last reset, and how many carts were posed (for tests). */
	public static double shaftMiss;
	public static int posed;
	private static final Quaternionf LEAN = new Quaternionf();

	private IcyCartDrawing() {
	}

	/** Before the bones are drawn: the cart's only move is its wheels turning. */
	public static void pose(final CartTrail.Lean cart, final Pose bones, final float partialTick) {
		posed++;
		final CartTrail.Shape shape = IcyCompat.cartShape((Entity) cart);
		final boolean coach = shape == CartTrail.Shape.COACH;
		for (final String name : coach ? COACH_STILL : STILL) {
			set(bones, name, 0.0F, 0.0F);
		}
		// (Forward, the top of a wheel goes forward: a negative rotation.)
		final double turned = -cart.horsingaround$turned(partialTick);
		final String[] wheels = coach ? COACH_WHEELS : WHEELS;
		for (int i = 0; i < wheels.length; i++) {
			final double turn = i < CartTrail.REAR_LEFT ? turned : turned * shape.frontRadius() / shape.rearRadius();
			set(bones, wheels[i], cart.horsingaround$travel(i, partialTick) * PIXELS, (float) (turn % (Math.PI * 2.0)));
		}
		final String[] shafts = coach ? COACH_SHAFTS : SHAFTS;
		for (int i = 0; i < shafts.length; i++) {
			shaft(bones, shafts[i], coach ? COACH_SHAFT_AT[i] : SHAFT_AT[i], cart, partialTick);
		}
		bones.horsingaround$roll(cart.horsingaround$roll(partialTick));
	}

	private static void set(final Pose bones, final String name, final float y, final float rotX) {
		final Bone bone = bones.horsingaround$bone(name);
		if (bone != null) {
			bone.horsingaround$set(MOVE_Y, y);
			bone.horsingaround$set(ROT_X, rotX);
		}
	}

	/** Swings a shaft on its hinge, in the cart's own frame, so its far end is where it is on a level horse straight ahead. */
	private static void shaft(final Pose bones, final String name, final float[] at, final CartTrail.Lean cart, final float partialTick) {
		final Bone bone = bones.horsingaround$bone(name);
		if (bone == null) {
			return;
		}
		final double hingeY = at[0] / PIXELS;
		final double hingeZ = at[1] / PIXELS;
		final double endY = at[2] / PIXELS;
		final double endZ = at[3] / PIXELS;
		// Where that end belongs from the cart's origin, in the world: on the horse's line, as far behind its middle as it is level.
		final float yaw = cart.horsingaround$yaw(partialTick) * Mth.DEG_TO_RAD;
		final float horseYaw = cart.horsingaround$horseYaw(partialTick) * Mth.DEG_TO_RAD;
		final double behind = cart.horsingaround$behind(partialTick);
		final double onHorse = cart.horsingaround$standing() + endZ;
		final double worldX = Mth.sin(horseYaw) * onHorse - Mth.sin(yaw) * behind;
		final double worldZ = -Mth.cos(horseYaw) * onHorse + Mth.cos(yaw) * behind;
		final double worldY = cart.horsingaround$belowHitch(partialTick) + endY;
		// In the cart's frame: turned (+x its right, +z behind), then untilted, then unleaned.
		final double turnedX = -(worldX * Mth.cos(yaw) + worldZ * Mth.sin(yaw));
		final double turnedZ = worldX * Mth.sin(yaw) - worldZ * Mth.cos(yaw);
		final float tilt = cart.horsingaround$tilt(partialTick) * Mth.DEG_TO_RAD;
		final double untiltedY = worldY * Mth.cos(tilt) + turnedZ * Mth.sin(tilt);
		final double z = -worldY * Mth.sin(tilt) + turnedZ * Mth.cos(tilt);
		final float roll = cart.horsingaround$roll(partialTick) * Mth.DEG_TO_RAD;
		final double x = turnedX * Mth.cos(roll) - untiltedY * Mth.sin(roll);
		final double y = turnedX * Mth.sin(roll) + untiltedY * Mth.cos(roll);
		// From the hinge, against how it lies at rest.
		final double dy = y - hingeY;
		final double dz = z - hingeZ;
		final double length = Math.sqrt(x * x + dy * dy + dz * dz);
		final double restY = endY - hingeY;
		final double restLength = Math.sqrt(restY * restY + (endZ - hingeZ) * (endZ - hingeZ));
		final float stretch = (float) Mth.clamp(length / restLength, SHAFT_STRETCH_LEAST, SHAFT_STRETCH_MOST);
		shaftMiss = Math.max(shaftMiss, Math.abs(length - restLength * stretch));
		bone.horsingaround$set(MOVE_Y, 0.0F);
		bone.horsingaround$set(ROT_X, (float) (Math.asin(Mth.clamp(dy / length, -1.0, 1.0)) - Math.asin(restY / restLength)));
		bone.horsingaround$set(ROT_Y, (float) Mth.atan2(-x, -dz));
		bone.horsingaround$set(SCALE_Z, stretch);
	}

	/** The lean over, about the cart's long axis. */
	public static void lean(final Pose bones, final PoseStack poseStack) {
		final float roll = bones.horsingaround$roll();
		if (roll != 0.0F) {
			poseStack.rotateAround(LEAN.rotationZ(-roll * Mth.DEG_TO_RAD), 0.0F, 0.0F, 0.0F);
		}
	}
}
