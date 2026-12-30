package dev.horsingaround.client.render;

import static dev.horsingaround.ride.RideTuning.*;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.horsingaround.ride.CartTrail;
import dev.horsingaround.ride.IcyCompat;
import dev.horsingaround.ride.RideState;
import dev.horsingaround.ride.RideStateHolder;
import java.util.List;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The reins of Icy's Better Horses' carts, behind a horse this mod rides: from the horse's mouth to the driver's fists,
 * both as drawn in this very frame (user, 2026-12-29: they jumped around). Icy's mod ties them to a point ahead of the horse
 * and one over the bench, neither of which knows of the horse's nodding head, its lean and tilt, or the driver's arms.
 *
 * <p>The fists are worked out from the bench and the driver's arms (RiderPose#drive leaves where on the body they are), as
 * the horse may be drawn before the driver is; the mouth from the model just drawn. Render thread.
 */
public final class CartReins {
	/** A horse model that knows where its mouth is. */
	public interface Mouth {
		/** Its parts from the root out to the nose. */
		ModelPart[] horsingaround$nose();

		/** The bit's end on one side of the nose, model pixels in the nose's own frame. */
		void horsingaround$bit(boolean left, Vector3f out);
	}

	/** Shoulder pivots, and the fist down the arm from there (model pixels). */
	private static final float SHOULDER_OUT = 5.0F;
	private static final float SHOULDER_DOWN = 2.0F;
	private static final float FIST_OUT = 1.0F;
	private static final float FIST_DOWN = 9.0F;
	/** How vanilla draws a player, and a villager's kind: this much smaller than its model, whose feet are this far down. */
	private static final float BODY_SCALE = 0.9375F;
	private static final float MODEL_DOWN = 1.501F;
	private static final long FISTS_KEPT = 250_000_000L;

	private static final Matrix4f DRIVER = new Matrix4f();
	private static final Matrix4f HORSE = new Matrix4f();
	private static final Matrix4f UNDONE = new Matrix4f();
	private static final PoseStack NOSE = new PoseStack();
	private static final Quaternionf TURN = new Quaternionf();
	private static final Vector3f AT = new Vector3f();
	private static final Vector3f OTHER = new Vector3f();

	private CartReins() {
	}

	/** Where the driver holds the reins of {@code horse}, or its partner before a stagecoach (right, then left); null if this mod doesn't tie them. */
	public static Vec3 @Nullable [] fists(final AbstractHorse horse, final float partialTick) {
		final AbstractHorse lead = IcyCompat.pullsCart(horse) ? horse : IcyCompat.coachLead(horse);
		final RideState ride = lead == null ? null : RideStateHolder.managedRide(lead);
		final CartTrail.Lean cart = ride == null ? null : IcyCompat.cartLean(lead);
		final LivingEntity driver = lead == null ? null : lead.getControllingPassenger();
		if (cart == null || !cart.horsingaround$rolling() || driver == null) {
			return null;
		}
		// As RidePoser and Icy's renderer turn the driver: seated on the bench, tilted and leaned over with it about the seat.
		final Vec3 seat = cart.horsingaround$drawnSeat(driver, partialTick);
		final float yaw = cart.horsingaround$yaw(partialTick) * Mth.DEG_TO_RAD;
		final float roll = cart.horsingaround$roll(partialTick) * Mth.DEG_TO_RAD;
		final float pivot = IcyCompat.seatPivot(driver, lead);
		//? if >=1.20.5 {
		final float leanPivot = pivot;
		final float scale = driver.getScale();
		//?} else {
		/*final float leanPivot = 0.0F;
		final float scale = 1.0F;
		*///?}
		DRIVER.translation(0.0F, pivot, 0.0F)
			.rotateY(Mth.PI - yaw)
			.rotateX(cart.horsingaround$tilt(partialTick) * Mth.DEG_TO_RAD)
			.rotateY(yaw - Mth.PI)
			.translate(0.0F, leanPivot - pivot, 0.0F)
			.rotate(TURN.rotationAxis(roll, -Mth.sin(yaw), 0.0F, Mth.cos(yaw)))
			.translate(0.0F, -leanPivot, 0.0F)
			.scale(scale)
			.rotateY(Mth.PI - yaw)
			.scale(-BODY_SCALE / 16.0F, -BODY_SCALE / 16.0F, BODY_SCALE / 16.0F)
			.translate(0.0F, -MODEL_DOWN * 16.0F, 0.0F);
		final long now = System.nanoTime();
		if (now - ride.fistsAt > FISTS_KEPT) {
			// (Not drawn, as in first person before 26.3: the arms as they would be.)
			rest(ride);
		}
		// Both reins in the one hand while the other is busy, passed over smoothly.
		final float dt = Mth.clamp((now - ride.reinsPassedAt) * 1.0E-9F, 0.0F, 0.1F);
		ride.reinsPassedAt = now;
		ride.reinsPassed += Mth.clamp(ride.reinsTo - ride.reinsPassed, -dt / REINS_PASS_SECONDS, dt / REINS_PASS_SECONDS);
		return new Vec3[] {fist(ride, seat, false), fist(ride, seat, true)};
	}

	private static Vec3 fist(final RideState ride, final Vec3 seat, final boolean left) {
		final float[] fists = ride.fists;
		final int own = left ? 3 : 0;
		final int other = 3 - own;
		OTHER.set(fists[other], fists[other + 1], fists[other + 2]);
		AT.set(fists[own], fists[own + 1], fists[own + 2]).lerp(OTHER, Math.max(left ? ride.reinsPassed : -ride.reinsPassed, 0.0F));
		DRIVER.transformPosition(AT);
		return seat.add(AT.x, AT.y, AT.z);
	}

	/** Both arms holding the reins, undrawn. */
	private static void rest(final RideState ride) {
		ride.reinsTo = 0.0F;
		for (int side = 0; side < 2; side++) {
			final float out = side == 0 ? -1.0F : 1.0F;
			TURN.rotationZYX(0.0F, out * REINS_ARM_INWARD, -DRIVE_ARM_FORWARD).transform(AT.set(out * FIST_OUT, FIST_DOWN, 0.0F));
			ride.fists[side * 3] = AT.x + out * SHOULDER_OUT;
			ride.fists[side * 3 + 1] = AT.y + SHOULDER_DOWN;
			ride.fists[side * 3 + 2] = AT.z;
		}
	}

	/** The driver's arms as posed: where the fists are on the body, and which of them hold the reins. */
	static void hold(final RideState ride, final ModelPart rightArm, final ModelPart leftArm, final boolean rightHolds, final boolean leftHolds) {
		hold(ride, rightArm, 0, -1.0F);
		hold(ride, leftArm, 3, 1.0F);
		ride.reinsTo = rightHolds == leftHolds ? 0.0F : leftHolds ? -1.0F : 1.0F;
		ride.fistsAt = System.nanoTime();
	}

	private static void hold(final RideState ride, final ModelPart arm, final int at, final float out) {
		TURN.rotationZYX(arm.zRot, arm.yRot, arm.xRot).transform(AT.set(out * FIST_OUT, FIST_DOWN, 0.0F));
		ride.fists[at] = AT.x + arm.x;
		ride.fists[at + 1] = AT.y + arm.y;
		ride.fists[at + 2] = AT.z + arm.z;
	}

	/** The horse with these reins is about to be drawn, its model turned this way. */
	public static void drawn(final PoseStack poseStack) {
		HORSE.set(poseStack.last().pose());
	}

	/** One end of the bit from where the horse is, blocks, on the model just drawn ({@code poseStack} is at the horse again). */
	private static Vector3f bit(final Mouth model, final PoseStack poseStack, final boolean left) {
		NOSE.pushPose();
		NOSE.last().pose().set(poseStack.last().pose()).invert(UNDONE);
		NOSE.last().pose().set(UNDONE).mul(HORSE);
		for (final ModelPart part : model.horsingaround$nose()) {
			part.translateAndRotate(NOSE);
		}
		model.horsingaround$bit(left, AT);
		NOSE.last().pose().transformPosition(AT.div(16.0F));
		NOSE.popPose();
		return AT;
	}

	//? if >=1.21.9 {
	/** Ties the two reins Icy's mod put last on the horse's leads. */
	public static void tie(final Mouth model, final net.minecraft.client.renderer.entity.state.EntityRenderState state, final Vec3[] fists, final PoseStack poseStack) {
		final List<net.minecraft.client.renderer.entity.state.EntityRenderState.LeashState> leads = state.leashStates;
		if (leads == null || leads.size() < 2) {
			return;
		}
		for (int side = 0; side < 2; side++) {
			final net.minecraft.client.renderer.entity.state.EntityRenderState.LeashState rein = leads.get(leads.size() - 2 + side);
			final Vector3f bit = bit(model, poseStack, side == 1);
			rein.offset = new Vec3(bit.x, bit.y, bit.z);
			rein.start = new Vec3(state.x + bit.x, state.y + bit.y, state.z + bit.z);
			rein.end = fists[side];
		}
	}
	//?} elif <1.21.2 {
	/*// Before 1.21.2 Icy's mod draws them itself, a horse at a time: the model that was just drawn, for its renderer to say.
	private static net.minecraft.client.model.@Nullable EntityModel<?> model;

	// A rein to be drawn: from the horse, and how far it goes.
	public interface Strand {
		void draw(Vector3f from, float x, float y, float z, Vec3 start, Vec3 end);
	}

	public static void drawn(final PoseStack poseStack, final net.minecraft.client.model.EntityModel<?> drawnModel) {
		drawn(poseStack);
		model = drawnModel;
	}

	// Whether this mod drew the reins of the horse that was just drawn.
	public static boolean draw(final AbstractHorse horse, final float partialTick, final PoseStack poseStack, final Strand strand) {
		final Vec3[] fists = model instanceof Mouth ? fists(horse, partialTick) : null;
		if (fists == null) {
			return false;
		}
		final Vec3 at = new Vec3(Mth.lerp(partialTick, horse.xOld, horse.getX()), Mth.lerp(partialTick, horse.yOld, horse.getY()), Mth.lerp(partialTick, horse.zOld, horse.getZ()));
		for (int side = 0; side < 2; side++) {
			final Vector3f bit = bit((Mouth) model, poseStack, side == 1);
			final Vec3 start = at.add(bit.x, bit.y, bit.z);
			final Vec3 end = fists[side];
			strand.draw(bit, (float) (end.x - start.x), (float) (end.y - start.y), (float) (end.z - start.z), start, end);
		}
		model = null;
		return true;
	}
	*///?}
}
