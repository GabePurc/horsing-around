package dev.horsingaround.client.livestock;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.horsingaround.client.compat.ShaderShadows;
import dev.horsingaround.client.render.AnimatedHorseModel;
import dev.horsingaround.client.render.LegacyRenderState;
import dev.horsingaround.client.render.Legs;
import dev.horsingaround.client.render.RidePoseState;
import dev.horsingaround.client.render.RidePoser;
import dev.horsingaround.client.render.SaddleMotion;
import dev.horsingaround.client.render.state.LivingEntityRenderState;
import dev.horsingaround.ride.RideState;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.cache.object.GeoQuad;
import software.bernie.geckolib.cache.object.GeoVertex;

/**
 * The ride on Livestock Overhaul's horses, donkeys, mules and unicorns, which GeckoLib draws: the body's tilt on the
 * ground, in jumps and in turns, and on top of its own animation what any self-animated horse gets (AnimatedHorseModel:
 * hooves on the ground, the shape of a jump, neck and tail), with the rider on the real motion of its back.
 *
 * <p>That code works on the game's model parts: vanilla's legs are one piece each, in model space. So each of these legs
 * (thigh, cannon and hoof, bent by the animation) stands in as one straight part, its sole where the animation has the
 * hoof, and whatever the ride does to that part is done to the whole leg. GeckoLib's bones turn and move about pivots in
 * model pixels, up and to the left positive; everything here is in the game's (down and to the right), so each is
 * mirrored on the way in and out. Render thread only.
 */
public final class LivestockModel {
	/** By model, one for each breed's shape; started over if ever more (the models are new ones after a resource reload). */
	private static final Map<BakedGeoModel, LivestockModel> MODELS = new IdentityHashMap<>();
	private static final int MODELS_MOST = 100;
	private static final LivestockModel NONE = new LivestockModel();
	private static final LivingEntityRenderState STATE = new LivingEntityRenderState();
	private static final String[] LEGS = {"front_left_leg", "front_right_leg", "back_left_leg", "back_right_leg"};
	/** The game's models stand on y = 24, pixels down from their origin. */
	private static final float GROUND = 24.0F;
	private static final float PIXELS = 16.0F;
	/** How far under the top of the back a thigh stays (pixels), unless the animation has it higher. */
	private static final float UNDER_BACK = 0.3F;
	/**
	 * The most a leg folds at its middle joint on the level (radians). The more the body leans the way the joint points, the
	 * less the lower leg folds, down to the least, or it would stick out over the back; leaning the other way, the more, up to
	 * the most. And how the fold is worked out: in so many steps, or once this close (pixels).
	 */
	private static final float FOLD = 70.0F * Mth.DEG_TO_RAD;
	private static final float FOLD_LEAST = 20.0F * Mth.DEG_TO_RAD;
	private static final float FOLD_MOST = 110.0F * Mth.DEG_TO_RAD;
	private static final float SHORTEN_MOST = 0.4F;
	private static final int FOLD_STEPS = 6;
	private static final float FOLD_CLOSE = 0.05F;

	// Scratch.
	private static final Frame ABOVE = new Frame();
	private static final Frame BODY = new Frame();
	private static final Frame UPPER = new Frame();
	private static final Frame LOWER = new Frame();
	private static final Frame HOOF = new Frame();
	private static final Frame WHOLE = new Frame();
	private static final Vector3f HIP = new Vector3f();
	private static final Vector3f SOLE = new Vector3f();
	private static final Vector3f HIP_NOW = new Vector3f();
	private static final Vector3f HIP_RIDDEN = new Vector3f();
	private static final Vector3f KNEE = new Vector3f();
	private static final Vector3f FETLOCK = new Vector3f();
	private static final Vector3f CORNER = new Vector3f();
	private static final Vector3f UP = new Vector3f();
	private static final Vector3f ROOF = new Vector3f();
	private static final Vector3f SLIDE = new Vector3f();
	private static final Vector3f ALONG = new Vector3f();
	private static final Vector3f ANGLES = new Vector3f();
	private static final Quaternionf TURN = new Quaternionf();
	/** Frames a horse of its was drawn with the ride's legs (for tests). */
	public static int riddenFrames;
	/** Legs folded to keep their thighs under the back (for tests). */
	public static int foldedFrames;

	private final Leg[] legs;
	private final GeoBone torso;
	private final GeoBone neck;
	private final GeoBone tail;
	private final Edited[] edited;
	private final ModelPart torsoPart = part();
	private final ModelPart neckPart = part();
	private final ModelPart tailPart = part();
	private final Vector3f saddle = new Vector3f();

	/** A leg: its bones from the hip down to the one with the hoof, and the part that stands in for it. */
	private static final class Leg {
		final GeoBone[] bones;
		/** The middle of the sole, standing. */
		final Vector3f sole;
		final float length;
		/** Which way its middle joint bends: a knee forward (1), a hock back (-1). */
		final float bends;
		/** The thigh's box from the side, and the top of the body over it, standing. */
		final float thighTop;
		final float thighBottom;
		final float thighFront;
		final float thighBack;
		final float roof;
		/** The lower leg from its joint, standing: how far down the next joint is, and its box from the side. */
		final float lowerLength;
		final float lowerTop;
		final float lowerFront;
		final float lowerBack;
		/** Its lower bones as the ride leaves them, where it folds. */
		final @Nullable Edited lower;
		final @Nullable Edited hoof;
		final ModelPart part = part();
		/** Where the part stood before the ride moved it. */
		float swing;
		float y;
		float z;

		Leg(final GeoBone[] bones, final Vector3f sole, final float half, final boolean front, final GeoBone torso) {
			this.bones = bones;
			this.sole = sole;
			pivot(bones[0], HIP);
			final float dy = sole.y - HIP.y;
			final float dz = sole.z - HIP.z;
			this.length = Mth.sqrt(dy * dy + dz * dz);
			this.part.setInitialPose(PartPose.offsetAndRotation(sole.x, HIP.y, HIP.z, (float) Math.atan2(dz, dy), 0.0F, 0.0F));
			Legs.give(this.part, half, this.length);
			this.bends = front ? 1.0F : -1.0F;
			this.thighTop = GROUND - extent(bones[0], 1, false);
			this.thighBottom = GROUND - extent(bones[0], 1, true);
			this.thighFront = extent(bones[0], 2, true);
			this.thighBack = extent(bones[0], 2, false);
			this.lower = bones.length > 2 ? new Edited(bones[1]) : null;
			this.hoof = bones.length > 2 ? new Edited(bones[2]) : null;
			final GeoBone lower = bones.length > 2 ? bones[1] : bones[0];
			this.lowerLength = bones.length > 2 ? lower.getPivotY() - bones[2].getPivotY() : 0.0F;
			this.lowerTop = lower.getPivotY() - extent(lower, 1, false);
			this.lowerFront = extent(lower, 2, true) - lower.getPivotZ();
			this.lowerBack = extent(lower, 2, false) - lower.getPivotZ();
			float roof = -Float.MAX_VALUE;
			for (final GeoCube cube : torso.getCubes()) {
				if (extent(cube, 2, true) * PIXELS < this.thighBack && extent(cube, 2, false) * PIXELS > this.thighFront) {
					roof = Math.max(roof, extent(cube, 1, false) * PIXELS);
				}
			}
			this.roof = GROUND - roof;
		}
	}

	/** Where a point of the resting model goes: turned, then moved. */
	private static final class Frame {
		final Quaternionf turn = new Quaternionf();
		final Vector3f move = new Vector3f();
		private final Vector3f pivot = new Vector3f();

		Frame set(final Frame other) {
			this.turn.set(other.turn);
			this.move.set(other.move);
			return this;
		}

		Frame identity() {
			this.turn.identity();
			this.move.zero();
			return this;
		}

		/** Then, inside this, as the bone has it. */
		Frame bone(final GeoBone bone) {
			TURN.rotationZYX(bone.getRotZ(), -bone.getRotY(), -bone.getRotX());
			LivestockModel.pivot(bone, this.pivot);
			TURN.transform(this.pivot, ANGLES);
			this.pivot.add(bone.getPosX(), -bone.getPosY(), bone.getPosZ()).sub(ANGLES);
			this.move.add(this.turn.transform(this.pivot));
			this.turn.mul(TURN);
			return this;
		}

		Vector3f at(final Vector3f point) {
			return this.turn.transform(point).add(this.move);
		}
	}

	/** A bone the ride moves, as the animation had it and as the ride left it. */
	private static final class Edited {
		final GeoBone bone;
		private final float[] animated = new float[6];
		private final float[] ridden = new float[6];
		private boolean sized;
		private float tall;
		private float deep;

		Edited(final GeoBone bone) {
			this.bone = bone;
			this.ridden[0] = Float.NaN;
		}

		/** Back to the animation's, when it hasn't run since (the game paused, or the horse drawn twice in a frame). */
		void begin() {
			final GeoBone b = this.bone;
			final float[] r = this.ridden;
			// (The animation doesn't put back what it has nothing for.)
			if (this.sized && b.getScaleY() == this.tall && b.getScaleZ() == this.deep) {
				size(b, 1.0F, 1.0F);
			}
			this.sized = false;
			if (b.getRotX() == r[0] && b.getRotY() == r[1] && b.getRotZ() == r[2] && b.getPosX() == r[3] && b.getPosY() == r[4] && b.getPosZ() == r[5]) {
				final float[] a = this.animated;
				b.setRotX(a[0]);
				b.setRotY(a[1]);
				b.setRotZ(a[2]);
				b.setPosX(a[3]);
				b.setPosY(a[4]);
				b.setPosZ(a[5]);
			} else {
				read(b, this.animated);
			}
		}

		/** Drawn so much taller and deeper, for this frame. */
		void size(final float taller, final float deeper) {
			size(this.bone, taller, deeper);
			this.sized = true;
			this.tall = taller;
			this.deep = deeper;
		}

		private static void size(final GeoBone b, final float tall, final float deep) {
			b.setScaleY(tall);
			b.setScaleZ(deep);
		}

		void end() {
			read(this.bone, this.ridden);
			// (Marked changed, the animation would leave the bone as it is where it has nothing for it.)
			this.bone.resetStateChanges();
		}

		private static void read(final GeoBone b, final float[] into) {
			into[0] = b.getRotX();
			into[1] = b.getRotY();
			into[2] = b.getRotZ();
			into[3] = b.getPosX();
			into[4] = b.getPosY();
			into[5] = b.getPosZ();
		}
	}

	/** As a horse of its starts being drawn: the body's tilt, about the ground and its own middle. */
	public static void tilt(final LivingEntity horse, final PoseStack poseStack, final float partialTicks) {
		STATE.fill(horse, partialTicks);
		RidePoser.extract(horse, STATE, partialTicks);
		((RidePoseState) STATE).horsingaround$applyPose(poseStack);
	}

	/** Once its animation has run, before its bones are drawn; {@code poseStack} is where the model is. */
	public static void ride(final BakedGeoModel model, final LivingEntity horse, final RideState ride, final PoseStack poseStack, final float partialTicks) {
		LivestockModel parts = MODELS.get(model);
		if (parts == null) {
			if (MODELS.size() >= MODELS_MOST) {
				MODELS.clear();
			}
			parts = read(model);
			MODELS.put(model, parts);
		}
		if (parts == NONE) {
			return;
		}
		// (Not from a shader pack's shadow pass: its pose stack has the sun's view in it.)
		if (!ShaderShadows.drawing()) {
			RidePoser.drawnAt(ride, poseStack, Minecraft.getInstance().gameRenderer.getMainCamera().getPosition());
			ride.drawnPose.scale(-1.0F, -1.0F, 1.0F).translate(0.0F, -GROUND / PIXELS, 0.0F);
		}
		parts.ride(horse, ride, partialTicks);
	}

	private void ride(final LivingEntity horse, final RideState ride, final float partialTicks) {
		for (final Edited bone : this.edited) {
			bone.begin();
		}
		this.measureSaddle(ride);
		ride.animatedWholeRear = false;
		AnimatedHorseModel.fitLegs(
			ride, this.legs[0].sole.z, this.legs[2].sole.z, (this.legs[0].length + this.legs[2].length) * 0.5F, 1.0F
		);
		for (final Leg leg : this.legs) {
			stand(leg);
		}
		AnimatedHorseModel.legs(
			LegacyRenderState.horseRoot(false), PIXELS, this.legs[0].part, this.legs[1].part, this.legs[2].part, this.legs[3].part, ride, partialTicks
		);
		for (final Leg leg : this.legs) {
			this.follow(leg);
		}
		this.neckPart.setRotation(-this.neck.getRotX(), -this.neck.getRotY(), this.neck.getRotZ());
		if (AnimatedHorseModel.neck(this.neckPart, ride, horse.tickCount + partialTicks, partialTicks)) {
			ride.animatedShakeFrames++;
		}
		this.neck.setRotX(-this.neckPart.xRot);
		this.neck.setRotY(-this.neckPart.yRot);
		this.neck.setRotZ(this.neckPart.zRot);
		this.tailPart.xRot = -this.tail.getRotX();
		AnimatedHorseModel.tail(this.tailPart, ride, partialTicks);
		this.tail.setRotX(-this.tailPart.xRot);
		for (final Edited bone : this.edited) {
			bone.end();
		}
		riddenFrames++;
	}

	private void measureSaddle(final RideState ride) {
		above(this.torso, WHOLE).bone(this.torso);
		WHOLE.at(pivot(this.torso, HIP));
		WHOLE.turn.getEulerAnglesZYX(ANGLES);
		this.torsoPart.setPos(HIP.x, HIP.y, HIP.z);
		this.torsoPart.setRotation(ANGLES.x, ANGLES.y, ANGLES.z);
		SaddleMotion.measure(ride, this.torsoPart, this.saddle.x, this.saddle.y, this.saddle.z);
		// (Its seats are set for the horse standing still, so the rider goes all the way with its back, in a buck as in a
		// gallop: not from the middle of the motion, as with a pack whose standing pose isn't known.)
		ride.animatedLiftBase = 0.0F;
		ride.animatedForwardBase = 0.0F;
		ride.animatedSideBase = 0.0F;
		ride.animatedPitchBase = 0.0F;
		ride.animatedRollBase = 0.0F;
	}

	/** Puts the leg's part where the animation has the leg: straight from the hip, its sole on the hoof's. */
	private static void stand(final Leg leg) {
		above(leg.bones[0], WHOLE);
		pivot(leg.bones[0], HIP).add(leg.bones[0].getPosX(), -leg.bones[0].getPosY(), leg.bones[0].getPosZ());
		WHOLE.at(HIP);
		for (final GeoBone bone : leg.bones) {
			WHOLE.bone(bone);
		}
		WHOLE.at(SOLE.set(leg.sole));
		final ModelPart part = leg.part;
		part.xRot = (float) Math.atan2(SOLE.z - HIP.z, SOLE.y - HIP.y);
		part.yRot = 0.0F;
		part.zRot = 0.0F;
		part.x = SOLE.x;
		part.y = SOLE.y - leg.length * Mth.cos(part.xRot);
		part.z = SOLE.z - leg.length * Mth.sin(part.xRot);
		leg.swing = part.xRot;
		leg.y = part.y;
		leg.z = part.z;
	}

	/**
	 * Moves the leg's bones as the ride moved its part: all as one, drawn up into the body, for as long as its thigh stays
	 * inside. These models' hind thighs reach almost to the top of the back, so past that the thigh stays under it and the
	 * leg folds at its own joints instead, the hoof where the ride has it.
	 */
	private void follow(final Leg leg) {
		final ModelPart part = leg.part;
		final float turned = part.xRot - leg.swing;
		if (turned == 0.0F && part.y == leg.y && part.z == leg.z) {
			return;
		}
		final GeoBone hip = leg.bones[0];
		above(hip, ABOVE);
		UPPER.set(ABOVE).bone(hip);
		pivot(hip, HIP);
		UPPER.at(HIP);
		// Where the hip is, and where the ride would have it: turned about where the part was, to where it is.
		HIP_NOW.set(HIP);
		ride(HIP, leg, turned);
		float upperTurn = turned;
		if (leg.bones.length > 2) {
			LOWER.set(UPPER).bone(leg.bones[1]);
			HOOF.set(LOWER).bone(leg.bones[2]);
			LOWER.at(pivot(leg.bones[1], KNEE));
			HOOF.at(pivot(leg.bones[2], FETLOCK));
			upperTurn = this.fold(leg, turned);
		}
		// Back in the body's own frame.
		TURN.rotationX(upperTurn).mul(UPPER.turn, UPPER.turn);
		ABOVE.turn.conjugate();
		ABOVE.turn.transform(HIP.sub(ABOVE.move));
		HIP.sub(pivot(hip, SOLE));
		hip.setPosX(HIP.x);
		hip.setPosY(-HIP.y);
		hip.setPosZ(HIP.z);
		turn(hip, ABOVE.turn.mul(UPPER.turn, TURN));
	}

	/** Moves a point of the leg as the ride moved its part. */
	private static void ride(final Vector3f point, final Leg leg, final float turned) {
		point.sub(0.0F, leg.y, leg.z).rotateX(turned).add(0.0F, leg.part.y, leg.part.z);
	}

	/**
	 * Keeps the leg's thigh under the back, as the animation has the leg (HIP_NOW, KNEE, FETLOCK, and the bones' frames) and
	 * where the ride moves its hip (HIP): brings the hip down as far as the thigh would come out, and bends the leg to match, up
	 * to FOLD; from there the lower leg slides up into the thigh.
	 * Gives the thigh's turn, with the hip in HIP and the lower bones turned.
	 */
	private float fold(final Leg leg, final float turned) {
		// The way up out of the back, and how far out the thigh is as the animation has it (that much is the animation's own).
		BODY.identity();
		above(this.torso, BODY).bone(this.torso);
		BODY.turn.transform(UP.set(0.0F, -1.0F, 0.0F));
		final float roof = UP.dot(BODY.at(ROOF.set(0.0F, leg.roof, HIP_NOW.z)));
		final float allowed = Math.max(this.out(leg, HIP_NOW, 0.0F) - roof, -UNDER_BACK);
		if (this.out(leg, HIP, turned) - roof <= allowed) {
			return turned;
		}
		final float upperY = KNEE.y - HIP_NOW.y;
		final float upperZ = KNEE.z - HIP_NOW.z;
		final float lowerY = FETLOCK.y - KNEE.y;
		final float lowerZ = FETLOCK.z - KNEE.z;
		final float upper = Mth.sqrt(upperY * upperY + upperZ * upperZ);
		final float lower = Mth.sqrt(lowerY * lowerY + lowerZ * lowerZ);
		final float upperAngle = (float) Math.atan2(upperZ, upperY);
		final float lowerAngle = (float) Math.atan2(lowerZ, lowerY);
		final float bent = (lowerAngle - upperAngle) * leg.bends;
		ride(FETLOCK, leg, turned);
		final float noseUp = (float) Math.atan2(UP.z, -UP.y);
		final float foldMost = Mth.clamp(FOLD + noseUp * leg.bends, FOLD_LEAST, FOLD_MOST);
		float turn = turned;
		float bend = bent;
		float down = 0.0F;
		HIP_RIDDEN.set(HIP);
		for (int i = 0; i < FOLD_STEPS; i++) {
			final float more = this.out(leg, HIP, turn) - roof - allowed;
			if (more <= FOLD_CLOSE && i > 0) {
				break;
			}
			down += more;
			HIP.set(HIP_RIDDEN).sub(UP.x * down, UP.y * down, UP.z * down);
			final float y = FETLOCK.y - HIP.y;
			final float z = FETLOCK.z - HIP.z;
			final float cos = (y * y + z * z - upper * upper - lower * lower) / (2.0F * upper * lower);
			bend = (float) Math.acos(Mth.clamp(cos, -1.0F, 1.0F));
			// (A leg the animation has a little past straight eases over to its bend rather than snapping.)
			if (bent < 0.0F) {
				bend = Mth.lerp(Math.min(down, 1.0F), bent, bend);
			}
			final float reach = Math.min(bend, FOLD);
			bend = Math.min(bend, foldMost);
			final float reachY = upper + lower * Mth.cos(reach);
			final float reachZ = lower * Mth.sin(reach) * leg.bends;
			turn = (float) Math.atan2(z, y) - (float) Math.atan2(reachZ, reachY) - upperAngle;
		}
		final float then = upperAngle + turn + bend * leg.bends;
		// The hoof exactly where the ride has it: what the fold can't take up, the lower leg slides up into the thigh.
		KNEE.sub(HIP_NOW).rotateX(turn).add(HIP);
		SLIDE.set(0.0F, FETLOCK.y - lower * Mth.cos(then), FETLOCK.z - lower * Mth.sin(then));
		LOWER.turn.rotateLocalX(then - lowerAngle);
		HOOF.turn.rotateLocalX(turned);
		this.shorten(leg, roof - UNDER_BACK);
		SLIDE.sub(0.0F, KNEE.y, KNEE.z);
		// Each bone turned against the one it hangs from.
		TURN.rotationX(turn).mul(UPPER.turn, TURN).conjugate();
		TURN.transform(SLIDE);
		final GeoBone knee = leg.bones[1];
		knee.setPosX(knee.getPosX() + SLIDE.x);
		knee.setPosY(knee.getPosY() - SLIDE.y);
		knee.setPosZ(knee.getPosZ() + SLIDE.z);
		turn(knee, TURN.mul(LOWER.turn));
		turn(leg.bones[2], LOWER.turn.conjugate().mul(HOOF.turn));
		foldedFrames++;
		return turn;
	}

	/**
	 * On the smallest, with a hoof up on a block nearly as high as the back, even the folded lower leg (its joint at SLIDE,
	 * turned as LOWER) would come out: it is drawn as much shorter as keeps it in, the hoof as big as it was and where it was.
	 */
	private void shorten(final Leg leg, final float limit) {
		LOWER.turn.transformInverse(UP, ALONG);
		final float rise = -ALONG.y * (leg.lowerLength - leg.lowerTop);
		if (rise <= 0.01F) {
			return;
		}
		final float foot = UP.dot(SLIDE) + ALONG.y * leg.lowerLength + Math.max(ALONG.z * leg.lowerFront, ALONG.z * leg.lowerBack);
		final float scale = Math.max((limit - foot) / rise, SHORTEN_MOST);
		if (scale >= 1.0F) {
			return;
		}
		SLIDE.add(LOWER.turn.transform(ALONG.set(0.0F, (1.0F - scale) * leg.lowerLength, 0.0F)));
		leg.lower.size(scale, 1.0F);
		// (The hoof hangs from the lower leg and shrinks with it: each way of its own made as long again.)
		final float cos = LOWER.turn.transformInverse(HOOF.turn.transform(ALONG.set(0.0F, 1.0F, 0.0F))).y;
		final float squash = 1.0F - scale * scale;
		leg.hoof.size(1.0F / Mth.sqrt(1.0F - squash * cos * cos), 1.0F / Mth.sqrt(1.0F - squash * (1.0F - cos * cos)));
	}

	/** How far up out of the back (along UP) the thigh's highest corner is, with the hip here and the thigh turned so from the animation's. */
	private float out(final Leg leg, final Vector3f hip, final float turn) {
		float most = -Float.MAX_VALUE;
		for (int i = 0; i < 4; i++) {
			UPPER.at(CORNER.set(0.0F, (i & 1) == 0 ? leg.thighTop : leg.thighBottom, (i & 2) == 0 ? leg.thighFront : leg.thighBack))
				.sub(HIP_NOW).rotateX(turn).add(hip);
			most = Math.max(most, UP.y * CORNER.y + UP.z * CORNER.z);
		}
		return most;
	}

	private static void turn(final GeoBone bone, final Quaternionf turn) {
		turn.getEulerAnglesZYX(ANGLES);
		bone.setRotX(-ANGLES.x);
		bone.setRotY(-ANGLES.y);
		bone.setRotZ(ANGLES.z);
	}

	/** Where what the bone hangs from has it. */
	private static Frame above(final GeoBone bone, final Frame out) {
		final GeoBone parent = bone.getParent();
		return parent == null ? out.identity() : above(parent, out).bone(parent);
	}

	private static Vector3f pivot(final GeoBone bone, final Vector3f out) {
		return out.set(-bone.getPivotX(), GROUND - bone.getPivotY(), bone.getPivotZ());
	}

	private static ModelPart part() {
		return new ModelPart(List.of(), Map.of());
	}

	private LivestockModel() {
		this.legs = new Leg[0];
		this.torso = null;
		this.neck = null;
		this.tail = null;
		this.edited = new Edited[0];
	}

	private LivestockModel(final Leg[] legs, final GeoBone torso, final GeoBone saddle, final GeoBone neck, final GeoBone tail) {
		this.legs = legs;
		this.torso = torso;
		this.neck = neck;
		this.tail = tail;
		final List<Edited> edited = new ArrayList<>(List.of(new Edited(neck), new Edited(tail)));
		for (final Leg leg : legs) {
			for (final GeoBone bone : leg.bones) {
				edited.add(leg.lower != null && bone == leg.bones[1] ? leg.lower : leg.hoof != null && bone == leg.bones[2] ? leg.hoof : new Edited(bone));
			}
		}
		this.edited = edited.toArray(new Edited[0]);
		pivot(torso, HIP);
		this.torsoPart.setInitialPose(PartPose.offset(HIP.x, HIP.y, HIP.z));
		pivot(saddle, this.saddle);
	}

	/** Finds the model's bones; {@link #NONE} if it isn't built as its grown horses are (its foals aren't ridden). */
	private static LivestockModel read(final BakedGeoModel model) {
		final GeoBone saddle = model.getBone("saddle").orElse(null);
		final GeoBone neck = model.getBone("neck").orElse(null);
		final GeoBone tail = model.getBone("tail").orElse(null);
		if (saddle == null || saddle.getParent() == null || neck == null || tail == null) {
			return NONE;
		}
		final Leg[] legs = new Leg[4];
		for (int i = 0; i < 4; i++) {
			final GeoBone hip = model.getBone(LEGS[i]).orElse(null);
			legs[i] = hip == null ? null : leg(hip, i < 2, saddle.getParent());
			if (legs[i] == null) {
				return NONE;
			}
		}
		return new LivestockModel(legs, saddle.getParent(), saddle, neck, tail);
	}

	/** The leg from this bone down: to the bone with the lowest box, whose underside is the sole. */
	private static @Nullable Leg leg(final GeoBone hip, final boolean front, final GeoBone torso) {
		final Deque<GeoBone> left = new ArrayDeque<>(List.of(hip));
		GeoBone hoof = null;
		GeoCube box = null;
		float lowest = Float.MAX_VALUE;
		while (!left.isEmpty()) {
			final GeoBone bone = left.pop();
			left.addAll(bone.getChildBones());
			for (final GeoCube cube : bone.getCubes()) {
				final float bottom = extent(cube, 1, true);
				// (Not the feathering that hides the hoof, which only some have.)
				if (!bone.getName().contains("feather") && bottom < lowest - 0.01F) {
					lowest = bottom;
					hoof = bone;
					box = cube;
				}
			}
		}
		if (hoof == null) {
			return null;
		}
		final List<GeoBone> bones = new ArrayList<>();
		for (GeoBone bone = hoof; bone != hip.getParent(); bone = bone.getParent()) {
			bones.add(0, bone);
		}
		final Vector3f sole = new Vector3f(
			-(extent(box, 0, true) + extent(box, 0, false)) * 0.5F * PIXELS, GROUND - lowest * PIXELS, (extent(box, 2, true) + extent(box, 2, false)) * 0.5F * PIXELS
		);
		return new Leg(bones.toArray(new GeoBone[0]), sole, (extent(box, 2, false) - extent(box, 2, true)) * 0.5F * PIXELS, front, torso);
	}

	/** The least or greatest x, y or z of all the bone's boxes, pixels. */
	private static float extent(final GeoBone bone, final int axis, final boolean least) {
		float out = least ? Float.MAX_VALUE : -Float.MAX_VALUE;
		for (final GeoCube cube : bone.getCubes()) {
			out = least ? Math.min(out, extent(cube, axis, true)) : Math.max(out, extent(cube, axis, false));
		}
		return out * PIXELS;
	}

	/** A box's least or greatest x, y or z (axis 0, 1, 2), blocks. */
	private static float extent(final GeoCube cube, final int axis, final boolean least) {
		float out = least ? Float.MAX_VALUE : -Float.MAX_VALUE;
		for (final GeoQuad quad : cube.quads()) {
			if (quad != null) {
				for (final GeoVertex vertex : quad.vertices()) {
					final float value = vertex.position().get(axis);
					out = least ? Math.min(out, value) : Math.max(out, value);
				}
			}
		}
		return out;
	}
}
