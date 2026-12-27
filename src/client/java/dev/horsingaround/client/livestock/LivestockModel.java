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

	// Scratch.
	private static final Frame ABOVE = new Frame();
	private static final Frame LOCAL = new Frame();
	private static final Frame WHOLE = new Frame();
	private static final Vector3f HIP = new Vector3f();
	private static final Vector3f SOLE = new Vector3f();
	private static final Vector3f ANGLES = new Vector3f();
	private static final Quaternionf TURN = new Quaternionf();
	/** Frames a horse of its was drawn with the ride's legs (for tests). */
	public static int riddenFrames;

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
		final ModelPart part = part();
		/** Where the part stood before the ride moved it. */
		float swing;
		float y;
		float z;

		Leg(final GeoBone[] bones, final Vector3f sole, final float half) {
			this.bones = bones;
			this.sole = sole;
			pivot(bones[0], HIP);
			final float dy = sole.y - HIP.y;
			final float dz = sole.z - HIP.z;
			this.length = Mth.sqrt(dy * dy + dz * dz);
			this.part.setInitialPose(PartPose.offsetAndRotation(sole.x, HIP.y, HIP.z, (float) Math.atan2(dz, dy), 0.0F, 0.0F));
			Legs.give(this.part, half, this.length);
		}
	}

	/** Where a point of the resting model goes: turned, then moved. */
	private static final class Frame {
		final Quaternionf turn = new Quaternionf();
		final Vector3f move = new Vector3f();
		private final Vector3f pivot = new Vector3f();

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

		Edited(final GeoBone bone) {
			this.bone = bone;
			this.ridden[0] = Float.NaN;
		}

		/** Back to the animation's, when it hasn't run since (the game paused, or the horse drawn twice in a frame). */
		void begin() {
			final GeoBone b = this.bone;
			final float[] r = this.ridden;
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
			follow(leg);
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

	/** Moves the leg's bones, all as one, as the ride moved its part. */
	private static void follow(final Leg leg) {
		final ModelPart part = leg.part;
		final float turned = part.xRot - leg.swing;
		if (turned == 0.0F && part.y == leg.y && part.z == leg.z) {
			return;
		}
		final GeoBone hip = leg.bones[0];
		above(hip, ABOVE);
		LOCAL.identity().bone(hip);
		// The whole of it: the bone's own place, in the body's, then the ride's turn about where the part was, to where it is.
		WHOLE.turn.set(ABOVE.turn).mul(LOCAL.turn);
		pivot(hip, HIP);
		LOCAL.at(HIP);
		ABOVE.at(HIP);
		HIP.sub(0.0F, leg.y, leg.z).rotateX(turned).add(0.0F, part.y, part.z);
		TURN.rotationX(turned).mul(WHOLE.turn);
		// Back in the body's own frame.
		ABOVE.turn.conjugate();
		ABOVE.turn.transform(HIP.sub(ABOVE.move));
		HIP.sub(pivot(hip, SOLE));
		ABOVE.turn.mul(TURN, TURN).getEulerAnglesZYX(ANGLES);
		hip.setPosX(HIP.x);
		hip.setPosY(-HIP.y);
		hip.setPosZ(HIP.z);
		hip.setRotX(-ANGLES.x);
		hip.setRotY(-ANGLES.y);
		hip.setRotZ(ANGLES.z);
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
		this.edited = new Edited[] {
			new Edited(legs[0].bones[0]), new Edited(legs[1].bones[0]), new Edited(legs[2].bones[0]), new Edited(legs[3].bones[0]), new Edited(neck), new Edited(tail)
		};
		pivot(torso, HIP);
		this.torsoPart.setInitialPose(PartPose.offset(HIP.x, HIP.y, HIP.z));
		pivot(saddle, this.saddle);
	}

	/** Finds the model's bones; {@link #NONE} if it isn't built as its grown horses are (its foals aren't ridden). */
	private static LivestockModel read(final BakedGeoModel model) {
		final Leg[] legs = new Leg[4];
		for (int i = 0; i < 4; i++) {
			final GeoBone hip = model.getBone(LEGS[i]).orElse(null);
			legs[i] = hip == null ? null : leg(hip);
			if (legs[i] == null) {
				return NONE;
			}
		}
		final GeoBone saddle = model.getBone("saddle").orElse(null);
		final GeoBone neck = model.getBone("neck").orElse(null);
		final GeoBone tail = model.getBone("tail").orElse(null);
		if (saddle == null || saddle.getParent() == null || neck == null || tail == null) {
			return NONE;
		}
		return new LivestockModel(legs, saddle.getParent(), saddle, neck, tail);
	}

	/** The leg from this bone down: to the bone with the lowest box, whose underside is the sole. */
	private static @Nullable Leg leg(final GeoBone hip) {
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
		return new Leg(bones.toArray(new GeoBone[0]), sole, (extent(box, 2, false) - extent(box, 2, true)) * 0.5F * PIXELS);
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
