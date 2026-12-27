package dev.horsingaround.gametest;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.horsingaround.client.render.PartData;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Measures the ridden horse's legs exactly as they are drawn, after the model and any animation pack (Fresh Animations)
 * and this mod posed them: hooked in after the model renderer draws a model (see the gametest {@code ModelFeatureRendererMixin}),
 * it walks the drawn parts with the same pose the renderer used. Per leg: how far the hoof's sole is off the ground under it,
 * whether the top of the leg is still up inside the body (a gap there is a leg come off), and whether any of the leg is in a
 * block.
 * Test-only; nothing here runs in play.
 */
public final class LegProbe {
	/** Front left, front right, hind left, hind right (vanilla's part names, which animation packs keep). */
	public static final String[] LEGS = {"left_front_leg", "right_front_leg", "left_hind_leg", "right_hind_leg"};
	/** The same legs on Icy's Better Horses' models. */
	private static final String[] ICY_LEGS = {"front_left_leg", "front_right_leg", "back_left_leg", "back_right_leg"};

	/** Realistic Horse Genetics' model (Forge 1.20.1): its legs are three parts each, a neck and a head side by side. */
	private static final String GENETICS_MODEL = "sekelsta.horse_colors.client.renderer.HorseGeneticModel";

	private static volatile boolean armed;
	/** A horse no one rides to measure instead (client side), or null for the ridden one. */
	public static volatile AbstractHorse target;
	private static volatile boolean wantTree;
	/** The parts' tree, written once when asked for. */
	public static volatile String tree;

	/** Frames measured since {@link #reset}. */
	public static int frames;
	/** Snaps since {@link #reset}: the most a sole moved against the horse from one frame to the next (blocks), and how often past SOLE_SNAP. */
	public static double soleSnapMost;
	public static int snaps;
	/** The first snaps since {@link #reset}, what each was. */
	public static final StringBuilder snapLog = new StringBuilder();
	static final double SOLE_SNAP = 0.2;
	private static final double[][] lastSole = new double[4][3];
	/** Per leg, last frame: how far it was drawn up and swung back, the pack's own lift, and the ground under it (what a snap changed). */
	private static final double[][] lastLeg = new double[4][4];
	private static boolean haveLast;
	/** Per leg, the last frame drawn: the hoof's lowest point above the ground under its sole (blocks; negative is sunk in). */
	public static final double[] gap = new double[4];
	/** How far the body's underside is in the ground at its deepest corner (blocks, the shortest way out). */
	public static double bodyInside;
	/** The same for the chest end of it alone (the rest is the hindquarters). */
	public static double chestInside;
	/** How far the neck and head are in the ground at their deepest corner (blocks, the shortest way out). */
	public static double headInside;
	/** How far the rest of the leg, above the sole, is in a block at its deepest (blocks, the shortest way out). */
	public static final double[] legInside = new double[4];
	/** How far the middle of the top of the leg is up inside the body (blocks; negative, a gap shows). */
	public static final double[] hip = new double[4];
	/** Per leg: how far any of it is out through the top of the body, against the way the body leans (blocks; negative, under it): the last frame, and the most since {@link #reset}. */
	public static final double[] through = new double[4];
	public static final double[] throughMost = new double[4];
	/** How far the back is above the rider's seat as drawn (blocks; negative, they sit over it): the least and the most since {@link #reset}. */
	public static double sunkLeast;
	public static double sunkMost;
	/** Frames since {@link #reset} with the rider in the back: it further above their seat than they sit down into any saddle (blocks). */
	public static int sunkFrames;
	private static final double SUNK = 0.3;
	/** The sole's centre (world). */
	public static final double[][] sole = new double[4][3];
	/** The top of the leg (world). */
	public static final double[][] top = new double[4][3];
	/** How far behind the horse's middle its body ends, along its heading (blocks, the last frame drawn). */
	public static double rump;
	/** Per leg since {@link #reset}: the sole's centre across the horse, least and most (blocks, its left positive). */
	public static final double[] soleSideLow = new double[4];
	public static final double[] soleSideHigh = new double[4];

	// Scratch for a frame (render thread).
	private static final double[] lowest = new double[4];
	private static final double[] soleY = new double[4];
	private static final double[][] soleCorners = new double[4][12];
	private static final double[] topY = new double[4];
	private static final double[][] topCorners = new double[4][12];
	private static final double[] belly = new double[12];
	private static double bellyVolume;
	private static final double[] back = new double[3];
	@SuppressWarnings("unchecked")
	private static final java.util.List<double[]>[] legCorners = new java.util.List[] {new java.util.ArrayList<double[]>(), new java.util.ArrayList<double[]>(), new java.util.ArrayList<double[]>(), new java.util.ArrayList<double[]>()};
	private static final Vector3f point = new Vector3f();
	private static final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
	private static final StringBuilder dump = new StringBuilder();
	private static Level level;

	private LegProbe() {
	}

	public static void arm(final boolean on) {
		armed = on;
		reset();
	}

	/** Measures the frames drawn from now on, or stops, keeping what it has so far (the store clips measure only their own frames). */
	public static void listen(final boolean on) {
		armed = on;
	}

	/**
	 * Frame by frame: the frames where the body (the middle of its underside) or a sole (against the body) jumped much
	 * faster than it moved the frame before (a snap or a hitch between ticks), what each was, and how many.
	 */
	public static final StringBuilder spikes = new StringBuilder();
	public static int spikeCount;
	private static final double[] lastHeights = new double[5];
	private static final double[] lastSpeeds = new double[5];
	private static double lastTime = Double.NaN;

	public static void reset() {
		spikes.setLength(0);
		spikeCount = 0;
		lastTime = Double.NaN;
		frames = 0;
		soleSnapMost = 0.0;
		snaps = 0;
		snapLog.setLength(0);
		haveLast = false;
		Arrays.fill(throughMost, -Double.MAX_VALUE);
		sunkLeast = Double.MAX_VALUE;
		sunkMost = -Double.MAX_VALUE;
		sunkFrames = 0;
		Arrays.fill(soleSideLow, Double.MAX_VALUE);
		Arrays.fill(soleSideHigh, -Double.MAX_VALUE);
	}

	public static void requestTree() {
		tree = null;
		wantTree = true;
	}

	/** After a model is drawn: if it is the ridden horse's body, measures its legs. */
	public static void measure(final Object model, final Object state, final PoseStack.Pose pose) {
		if (state instanceof LivingEntityRenderState s) {
			measure(model, s.x, s.y, s.z, s.bodyRot, pose);
		}
	}

	/** After a model is drawn for an entity drawn at (x, y, z) turned bodyRot: if it is the ridden horse's body, measures its legs. */
	public static void measure(final Object model, final double x, final double y, final double z, final float bodyRot, final PoseStack.Pose pose) {
		// (Not a shader pack's shadow pass: its pose has the sun's view in it.)
		if (!armed || dev.horsingaround.client.compat.ShaderShadows.drawing()) {
			return;
		}
		final Minecraft mc = Minecraft.getInstance();
		final AbstractHorse horse = target != null ? target : mc.player != null && mc.player.getVehicle() instanceof AbstractHorse ridden ? ridden : null;
		//? if >=1.21.2 {
		if (horse == null || Math.abs(x - horse.getX()) > 1.0
			|| Math.abs(z - horse.getZ()) > 1.0 || !(mc.getEntityRenderDispatcher().getRenderer(horse) instanceof LivingEntityRenderer<?, ?, ?> renderer)
			|| renderer.getModel() != model) {
			return;
		}
		//?} else {
		/*if (horse == null || Math.abs(x - horse.getX()) > 1.0
			|| Math.abs(z - horse.getZ()) > 1.0 || !(mc.getEntityRenderDispatcher().getRenderer(horse) instanceof LivingEntityRenderer<?, ?> renderer)
			|| renderer.getModel() != model || !(model instanceof net.minecraft.client.model.HorseModel<?>) && !GENETICS_MODEL.equals(model.getClass().getName()) || horse.isBaby()) {
			return;
		}
		*///?}
		measure(root(model), horse, x, y, z, bodyRot, pose);
	}

	/** Whether legs are being measured now, and this entity's. */
	public static boolean wants(final net.minecraft.world.entity.Entity entity) {
		final Minecraft mc = Minecraft.getInstance();
		return armed && !dev.horsingaround.client.compat.ShaderShadows.drawing() && entity == (target != null ? target : mc.player == null ? null : mc.player.getVehicle());
	}

	/** The horse's model under {@code root}, drawn at (x, y, z) turned bodyRot: measures its legs. */
	public static void measure(final ModelPart root, final AbstractHorse horse, final double x, final double y, final double z, final float bodyRot, final PoseStack.Pose pose) {
		final Minecraft mc = Minecraft.getInstance();
		final Vec3 cam = mc.gameRenderer.mainCamera().position();
		Arrays.fill(lowest, Double.MAX_VALUE);
		Arrays.fill(soleY, Double.MAX_VALUE);
		Arrays.fill(topY, -Double.MAX_VALUE);
		Arrays.fill(legInside, 0.0);
		level = horse.level();
		bellyVolume = 0.0;
		for (final java.util.List<double[]> corners : legCorners) {
			corners.clear();
		}
		headInside = 0.0;
		final boolean dumping = wantTree;
		if (dumping) {
			dump.setLength(0);
		}
		final PoseStack stack = new PoseStack();
		stack.last().pose().set(pose.pose());
		stack.last().normal().set(pose.normal());
		//? if <1.20.5 {
		/*// (Before 1.20.5 the pose starts with the camera's turn: taken off, as the mod does for the legs.)
		final net.minecraft.client.Camera view = mc.gameRenderer.getMainCamera();
		final float viewYaw = (-view.getYRot() - 180.0F) * Mth.DEG_TO_RAD;
		final float viewPitch = -view.getXRot() * Mth.DEG_TO_RAD;
		stack.last().pose().set(new org.joml.Matrix4f().rotationY(viewYaw).rotateX(viewPitch).mul(pose.pose()));
		stack.last().normal().set(new org.joml.Matrix3f().rotationY(viewYaw).rotateX(viewPitch).mul(pose.normal()));
		*///?}
		walk(root, "root", stack, -1, false, false, cam, dumping, 0);
		if (dumping) {
			tree = dump.toString();
			wantTree = false;
		}
		final float yaw = horse.getVisualRotationYInDegrees() * Mth.DEG_TO_RAD;
		final double fx = -Mth.sin(yaw);
		final double fz = Mth.cos(yaw);
		bodyInside = 0.0;
		chestInside = 0.0;
		if (bellyVolume > 0.0) {
			final float heading = horse.getVisualRotationYInDegrees() * Mth.DEG_TO_RAD;
			final double hx = -Mth.sin(heading);
			final double hz = Mth.cos(heading);
			final double middle = (belly[0] + belly[3] + belly[6] + belly[9]) * 0.25 * hx + (belly[2] + belly[5] + belly[8] + belly[11]) * 0.25 * hz;
			rump = 0.0;
			for (int i = 0; i < 4; i++) {
				rump = Math.max(rump, -((belly[i * 3] - x) * hx + (belly[i * 3 + 2] - z) * hz));
			}
			for (int i = 0; i < 4; i++) {
				final double in = insideAt(level, belly[i * 3], belly[i * 3 + 2], belly[i * 3 + 1]);
				bodyInside = Math.max(bodyInside, in);
				if (belly[i * 3] * hx + belly[i * 3 + 2] * hz > middle) {
					chestInside = Math.max(chestInside, in);
				}
			}
		}
		// The belly's plane (its normal up).
		final double ax = belly[0], ay = belly[1], az = belly[2];
		double nx = (belly[4] - ay) * (belly[8] - az) - (belly[5] - az) * (belly[7] - ay);
		double ny = (belly[5] - az) * (belly[6] - ax) - (belly[3] - ax) * (belly[8] - az);
		double nz = (belly[3] - ax) * (belly[7] - ay) - (belly[4] - ay) * (belly[6] - ax);
		final double nl = Math.sqrt(nx * nx + ny * ny + nz * nz);
		final double sign = ny < 0.0 ? -1.0 : 1.0;
		nx *= sign / nl;
		ny *= sign / nl;
		nz *= sign / nl;
		if (bellyVolume > 0.0) {
			final double height = (back[0] - ax) * nx + (back[1] - ay) * ny + (back[2] - az) * nz;
			for (int leg = 0; leg < 4; leg++) {
				through[leg] = Double.NEGATIVE_INFINITY;
				for (final double[] c : legCorners[leg]) {
					through[leg] = Math.max(through[leg], (c[0] - ax) * nx + (c[1] - ay) * ny + (c[2] - az) * nz - height);
				}
				throughMost[leg] = Math.max(throughMost[leg], through[leg]);
			}
			if (horse.getFirstPassenger() != null) {
				final Vec3 placed = horse.getFirstPassenger().position().subtract(horse.position()).add(x, y, z);
				final dev.horsingaround.ride.RideState s = dev.horsingaround.ride.RideStateHolder.managedRide(horse);
				final Vec3 rider = s == null || s.seatUp == 0.0F ? placed : new Vec3(x + fx * s.seatForward, y + s.seatUp, z + fz * s.seatForward);
				final double sunk = back[1] - ((rider.x - back[0]) * nx + (rider.z - back[2]) * nz) / ny - rider.y - dev.horsingaround.ride.RideTuning.RIDER_SEAT_HEIGHT;
				sunkLeast = Math.min(sunkLeast, sunk);
				sunkMost = Math.max(sunkMost, sunk);
				sunkFrames += sunk > SUNK ? 1 : 0;
			}
		}
		for (int leg = 0; leg < 4; leg++) {
			if (lowest[leg] == Double.MAX_VALUE) {
				gap[leg] = Double.NaN;
				hip[leg] = Double.NaN;
				continue;
			}
			final double[] c = soleCorners[leg];
			// (The sole's lowest corner.)
			lowest[leg] = Math.min(Math.min(c[1], c[4]), Math.min(c[7], c[10]));
			double ground = Double.NEGATIVE_INFINITY;
			double inside = 0.0;
			double cx = 0.0, cy = 0.0, cz = 0.0;
			for (int i = 0; i < 4; i++) {
				ground = Math.max(ground, groundAt(level, c[i * 3], c[i * 3 + 2], lowest[leg]));
				inside = Math.max(inside, insideAt(level, c[i * 3], c[i * 3 + 2], lowest[leg]));
				cx += c[i * 3] * 0.25;
				cy += c[i * 3 + 1] * 0.25;
				cz += c[i * 3 + 2] * 0.25;
			}
			ground = Math.max(ground, groundAt(level, cx, cz, lowest[leg]));
			inside = Math.max(inside, insideAt(level, cx, cz, lowest[leg]));
			// In a block: how far in, the shortest way out (a hoof touching a step's face is barely in it); else how high above
			// the ground under it.
			gap[leg] = inside > 1.0E-3 ? -inside : lowest[leg] - ground;
			sole[leg][0] = cx;
			sole[leg][1] = cy;
			sole[leg][2] = cz;
			final double[] t = topCorners[leg];
			double tx = 0.0, ty = 0.0, tz = 0.0;
			for (int i = 0; i < 4; i++) {
				tx += t[i * 3] * 0.25;
				ty += t[i * 3 + 1] * 0.25;
				tz += t[i * 3 + 2] * 0.25;
			}
			// (The middle of the leg's top: it reaches far enough up that a corner may poke out of the belly with no gap.)
			hip[leg] = bellyVolume > 0.0 ? (tx - ax) * nx + (ty - ay) * ny + (tz - az) * nz : Double.NaN;
			top[leg][0] = tx;
			top[leg][1] = ty;
			top[leg][2] = tz;
		}
		// Snaps: where the sole is against the horse, from the last frame.
		for (int leg = 0; leg < 4; leg++) {
			final double rx = sole[leg][0] - x, ry = sole[leg][1] - y, rz = sole[leg][2] - z;
			if (!Double.isNaN(gap[leg])) {
				final double side = rx * Mth.cos(bodyRot * Mth.DEG_TO_RAD) + rz * Mth.sin(bodyRot * Mth.DEG_TO_RAD);
				soleSideLow[leg] = Math.min(soleSideLow[leg], side);
				soleSideHigh[leg] = Math.max(soleSideHigh[leg], side);
			}
			if (haveLast && !Double.isNaN(gap[leg])) {
				final double dSole = Math.sqrt(Mth.square(rx - lastSole[leg][0]) + Mth.square(ry - lastSole[leg][1]) + Mth.square(rz - lastSole[leg][2]));
				soleSnapMost = Math.max(soleSnapMost, dSole);
				if (dSole > SOLE_SNAP) {
					snaps++;
					if (snapLog.length() < 4000) {
						final dev.horsingaround.ride.RideState ride = ((dev.horsingaround.ride.RideStateHolder) horse).horsingaround$ride();
						snapLog.append(String.format(Locale.ROOT, "[t%d %s sole %.2f drawn up %.2f (was %.2f) back %.2f (was %.2f) pack lift %.2f (was %.2f) ground %+.2f (was %+.2f) tilt %.1f air %.2f] ",
							horse.tickCount, new String[] {"FL", "FR", "HL", "HR"}[leg], dSole, ride.legRise[leg], lastLeg[leg][0], ride.legBack[leg], lastLeg[leg][1],
							dev.horsingaround.client.render.GroundLegs.PACK_LIFTS[leg], lastLeg[leg][2], dev.horsingaround.client.render.GroundLegs.TARGETS[leg * 5 + 1] - y,
							lastLeg[leg][3], ride.pitch(1.0F), ride.airLegs(1.0F)));
					}
				}
			}
			final dev.horsingaround.ride.RideState rideNow = ((dev.horsingaround.ride.RideStateHolder) horse).horsingaround$ride();
			lastLeg[leg][0] = rideNow.legRise[leg];
			lastLeg[leg][1] = rideNow.legBack[leg];
			lastLeg[leg][2] = dev.horsingaround.client.render.GroundLegs.PACK_LIFTS[leg];
			lastLeg[leg][3] = dev.horsingaround.client.render.GroundLegs.TARGETS[leg * 5 + 1] - y;
			lastSole[leg][0] = rx;
			lastSole[leg][1] = ry;
			lastSole[leg][2] = rz;
		}
		haveLast = true;
		frames++;
		spikes(horse, mc);
	}

	/** Compares this frame's heights (the body, and each sole against it) with the last two frames' (see {@link #spikes}). */
	private static void spikes(final AbstractHorse horse, final Minecraft mc) {
		if (bellyVolume <= 0.0) {
			return;
		}
		final double time = horse.level().getGameTime() + mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
		final double body = (belly[1] + belly[4] + belly[7] + belly[10]) * 0.25;
		final double dt = (time - lastTime) / 20.0;
		final String[] names = {"body", "FL", "FR", "HL", "HR"};
		for (int i = 0; i < 5; i++) {
			final double height = i == 0 ? body : sole[i - 1][1] - body;
			if (dt > 1.0E-4 && !Double.isNaN(height) && !Double.isNaN(lastHeights[i])) {
				final double speed = (height - lastHeights[i]) / dt;
				// A jump: moving more than 3 blocks a second faster than the frame before, and by more than a hundredth.
				if (Math.abs(speed - lastSpeeds[i]) > 3.0 && Math.abs(height - lastHeights[i]) > 0.01 && spikes.length() < 4000) {
					spikeCount++;
					final dev.horsingaround.ride.RideState ride = ((dev.horsingaround.ride.RideStateHolder) horse).horsingaround$ride();
					spikes.append(String.format(Locale.ROOT, "%n      t%.2f %s %+.3f in a frame (%.1f -> %.1f blocks/s); tilt %.2f fit %.3f offset %.3f drawn up %.2f %.2f %.2f %.2f",
						time, names[i], height - lastHeights[i], lastSpeeds[i], speed, ride.pitch(1.0F), ride.drawnFit, ride.heightOffset(1.0F) - ride.drawnFit,
						ride.legRise[0], ride.legRise[1], ride.legRise[2], ride.legRise[3]));
				}
				lastSpeeds[i] = speed;
			} else if (dt > 1.0E-4) {
				lastSpeeds[i] = 0.0;
			}
			if (dt > 1.0E-4 || Double.isNaN(lastTime)) {
				lastHeights[i] = height;
			}
		}
		if (dt > 1.0E-4 || Double.isNaN(lastTime)) {
			lastTime = time;
		}
	}

	/** The model's root part (before 1.21.2 a horse model has none: an adult's parts under a stand-in). */
	private static ModelPart root(final Object model) {
		//? if >=1.21.9 {
		return ((Model<?>) model).root();
		//?} elif >=1.21.2 {
		/*return ((Model) model).root();
		*///?} else {
		/*if (GENETICS_MODEL.equals(model.getClass().getName())) {
			return new ModelPart(java.util.List.of(), Map.of("body", part(model, "body"), "neck", part(model, "neck"), "head", part(model, "head"),
				"left_front_leg", part(model, "frontLeftLeg"), "right_front_leg", part(model, "frontRightLeg"),
				"left_hind_leg", part(model, "backLeftThigh"), "right_hind_leg", part(model, "backRightThigh")));
		}
		final dev.horsingaround.gametest.mixin.HorseModelAccessor horse = (dev.horsingaround.gametest.mixin.HorseModelAccessor) model;
		// (An adult's parts sit straight in the model's space: the root stand-in for them is left as it is.)
		return new ModelPart(java.util.List.of(), Map.of("body", horse.horsingaroundtest$body(), "head_parts", horse.horsingaroundtest$headParts(),
			"left_front_leg", horse.horsingaroundtest$leftFrontLeg(), "right_front_leg", horse.horsingaroundtest$rightFrontLeg(),
			"left_hind_leg", horse.horsingaroundtest$leftHindLeg(), "right_hind_leg", horse.horsingaroundtest$rightHindLeg(), "tail", horse.horsingaroundtest$tail()));
		*///?}
	}

	//? if <1.21.2 {
	/*private static ModelPart part(final Object model, final String field) {
		try {
			final java.lang.reflect.Field f = model.getClass().getDeclaredField(field);
			f.setAccessible(true);
			return (ModelPart) f.get(model);
		} catch (final ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}
	*///?}

	// A box's faces, each its corners (x, y, z in the model's pixels). Before 1.21.2 the faces are private (on NeoForge their
	// classes too): made from the box's corners in turn, as vanilla makes them.
	private static float[][][] faces(final ModelPart.Cube cube) {
		//? if >=1.21.2 {
		final float[][][] faces = new float[cube.polygons.length][][];
		for (int f = 0; f < faces.length; f++) {
			final ModelPart.Vertex[] vertices = cube.polygons[f].vertices();
			faces[f] = new float[vertices.length][];
			for (int v = 0; v < vertices.length; v++) {
				faces[f][v] = xyz(vertices[v]);
			}
		}
		return faces;
		//?} else {
		/*final float x0 = cube.minX, y0 = cube.minY, z0 = cube.minZ, x1 = cube.maxX, y1 = cube.maxY, z1 = cube.maxZ;
		return new float[][][] {
			{{x1, y0, z1}, {x0, y0, z1}, {x0, y0, z0}, {x1, y0, z0}},
			{{x1, y1, z0}, {x0, y1, z0}, {x0, y1, z1}, {x1, y1, z1}},
			{{x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}, {x0, y1, z0}},
			{{x1, y0, z0}, {x0, y0, z0}, {x0, y1, z0}, {x1, y1, z0}},
			{{x1, y0, z1}, {x1, y0, z0}, {x1, y1, z0}, {x1, y1, z1}},
			{{x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}}
		};
		*///?}
	}

	//? if >=1.21.9 {
	private static float[] xyz(final ModelPart.Vertex vertex) {
		return new float[] {vertex.x(), vertex.y(), vertex.z()};
	}
	//?} elif >=1.21.2 {
	/*private static float[] xyz(final ModelPart.Vertex vertex) {
		return new float[] {vertex.pos().x(), vertex.pos().y(), vertex.pos().z()};
	}
	*///?}

	private static void walk(
		final ModelPart part, final String name, final PoseStack stack, final int legOf, final boolean inBody, final boolean inHead, final Vec3 cam,
		final boolean dumping, final int depth
	) {
		int leg = legOf;
		if (leg < 0) {
			for (int i = 0; i < LEGS.length; i++) {
				if (LEGS[i].equals(name) || ICY_LEGS[i].equals(name)) {
					leg = i;
				}
			}
		}
		final boolean body = inBody || "body".equals(name);
		// (The neck and head: vanilla's head_parts, the neck with the head, mane and mouth on it; Fresh Animations' neck in the
		// body, not the tack on it.)
		final boolean head = inHead || "head_parts".equals(name) || "head".equals(name) || name.contains("neck") && !name.contains("headpiece")
			|| name.startsWith("EMF_head") && !name.startsWith("EMF_headpiece");
		final PartData access = (PartData) (Object) part;
		if (dumping && (leg >= 0 || depth <= 1 || body && depth <= 2)) {
			final PartPose initial = part.getInitialPose();
			dump.append("  ".repeat(depth)).append(String.format(Locale.ROOT,
				"%s [%s]%s pos(%.2f %.2f %.2f) rot(%.1f %.1f %.1f) initial pos(%.2f %.2f %.2f) rot(%.1f %.1f %.1f)", name,
				part.getClass().getSimpleName(), part.visible ? (part.skipDraw ? " skipDraw" : "") : " HIDDEN", part.x, part.y, part.z,
				part.xRot * Mth.RAD_TO_DEG, part.yRot * Mth.RAD_TO_DEG, part.zRot * Mth.RAD_TO_DEG, initial.x(), initial.y(), initial.z(),
				initial.xRot() * Mth.RAD_TO_DEG, initial.yRot() * Mth.RAD_TO_DEG, initial.zRot() * Mth.RAD_TO_DEG));
			for (final ModelPart.Cube cube : access.horsingaround$cubes()) {
				float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE, minZ = Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
				for (final float[][] polygon : faces(cube)) {
					for (final float[] vertex : polygon) {
						minY = Math.min(minY, vertex[1]);
						maxY = Math.max(maxY, vertex[1]);
						minZ = Math.min(minZ, vertex[2]);
						maxZ = Math.max(maxZ, vertex[2]);
					}
				}
				dump.append(String.format(Locale.ROOT, " cube[%d faces y %.2f..%.2f z %.2f..%.2f]", faces(cube).length, minY, maxY, minZ, maxZ));
			}
			dump.append('\n');
		}
		if (!part.visible) {
			return;
		}
		stack.pushPose();
		part.translateAndRotate(stack);
		final Matrix4f matrix = stack.last().pose();
		if (!part.skipDraw && (leg >= 0 || body || head)) {
			for (final ModelPart.Cube cube : access.horsingaround$cubes()) {
				if (leg >= 0) {
					leg(cube, matrix, leg, cam);
				} else if (head) {
					for (int i = 0; i < 8; i++) {
						matrix.transformPosition((i & 1) == 0 ? cube.minX / 16.0F : cube.maxX / 16.0F, (i & 2) == 0 ? cube.minY / 16.0F : cube.maxY / 16.0F,
							(i & 4) == 0 ? cube.minZ / 16.0F : cube.maxZ / 16.0F, point);
						headInside = Math.max(headInside, insideAt(level, point.x + cam.x, point.z + cam.z, point.y + cam.y));
					}
				} else {
					belly(cube, matrix, cam);
				}
			}
		}
		for (final Map.Entry<String, ModelPart> child : access.horsingaround$children().entrySet()) {
			walk(child.getValue(), child.getKey(), stack, leg, body, head, cam, dumping, depth + 1);
		}
		stack.popPose();
	}

	/**
	 * A leg's box: its lowest point, its lowest end face (the sole), its highest end face (the top of the leg), and how far
	 * its sides are in a block (read a quarter, half and three quarters of the way down each corner edge).
	 */
	private static void leg(final ModelPart.Cube cube, final Matrix4f matrix, final int leg, final Vec3 cam) {
		float minY = Float.MAX_VALUE;
		float maxY = -Float.MAX_VALUE;
		for (final float[][] polygon : faces(cube)) {
			for (final float[] vertex : polygon) {
				minY = Math.min(minY, vertex[1]);
				maxY = Math.max(maxY, vertex[1]);
			}
		}
		for (final float[][] polygon : faces(cube)) {
			final float[][] vertices = polygon;
			boolean atTop = vertices.length == 4;
			boolean atBottom = vertices.length == 4;
			double centreY = 0.0;
			for (final float[] vertex : vertices) {
				atTop &= vertex[1] == minY;
				atBottom &= vertex[1] == maxY;
				matrix.transformPosition(vertex[0] / 16.0F, vertex[1] / 16.0F, vertex[2] / 16.0F, point);
				lowest[leg] = Math.min(lowest[leg], point.y + cam.y);
				legCorners[leg].add(new double[] {point.x + cam.x, point.y + cam.y, point.z + cam.z});
				centreY += (point.y + cam.y) / vertices.length;
			}
			if (atBottom && centreY < soleY[leg]) {
				soleY[leg] = centreY;
				corners(vertices, matrix, cam, soleCorners[leg]);
			}
			if (atTop && centreY > topY[leg]) {
				topY[leg] = centreY;
				corners(vertices, matrix, cam, topCorners[leg]);
			}
			if (atBottom) {
				// Up each corner edge from the sole.
				for (final float[] vertex : vertices) {
					for (int k = 1; k <= 3; k++) {
						final float y = (maxY + (minY - maxY) * k * 0.25F) / 16.0F;
						matrix.transformPosition(vertex[0] / 16.0F, y, vertex[2] / 16.0F, point);
						legInside[leg] = Math.max(legInside[leg], insideAt(level, point.x + cam.x, point.z + cam.z, point.y + cam.y));
					}
				}
			}
		}
	}

	/** The body's box (the biggest box in the body): its underside. */
	private static void belly(final ModelPart.Cube cube, final Matrix4f matrix, final Vec3 cam) {
		final double volume = (double) (cube.maxX - cube.minX) * (cube.maxY - cube.minY) * (cube.maxZ - cube.minZ);
		if (Math.abs(volume) <= bellyVolume) {
			return;
		}
		float maxY = -Float.MAX_VALUE;
		float minY = Float.MAX_VALUE;
		for (final float[][] polygon : faces(cube)) {
			for (final float[] vertex : polygon) {
				maxY = Math.max(maxY, vertex[1]);
				minY = Math.min(minY, vertex[1]);
			}
		}
		for (final float[][] polygon : faces(cube)) {
			boolean under = polygon.length == 4;
			for (final float[] vertex : polygon) {
				under &= vertex[1] == maxY;
			}
			if (under) {
				bellyVolume = Math.abs(volume);
				corners(polygon, matrix, cam, belly);
				matrix.transformPosition(polygon[0][0] / 16.0F, minY / 16.0F, polygon[0][2] / 16.0F, point);
				back[0] = point.x + cam.x;
				back[1] = point.y + cam.y;
				back[2] = point.z + cam.z;
				return;
			}
		}
	}

	private static void corners(final float[][] vertices, final Matrix4f matrix, final Vec3 cam, final double[] out) {
		for (int i = 0; i < 4; i++) {
			matrix.transformPosition(vertices[i][0] / 16.0F, vertices[i][1] / 16.0F, vertices[i][2] / 16.0F, point);
			out[i * 3] = point.x + cam.x;
			out[i * 3 + 1] = point.y + cam.y;
			out[i * 3 + 2] = point.z + cam.z;
		}
	}

	/**
	 * How far a point at (x, {@code y}, z) is inside a block's collision shape, the shortest way out (up through its top,
	 * or sideways out of its column); 0 if it isn't in one.
	 */
	private static double insideAt(final Level level, final double x, final double z, final double y) {
		final int bx = Mth.floor(x);
		final int by = Mth.floor(y);
		final int bz = Mth.floor(z);
		final double lx = x - bx;
		final double ly = y - by;
		final double lz = z - bz;
		pos.set(bx, by, bz);
		double most = 0.0;
		for (final AABB box : level.getBlockState(pos).getCollisionShape(level, pos).toAabbs()) {
			if (lx > box.minX && lx < box.maxX && ly > box.minY && ly < box.maxY && lz > box.minZ && lz < box.maxZ) {
				// (Out of the top, or sideways only where the neighbour there isn't solid at that height.)
				double out = box.maxY - ly;
				out = Math.min(out, sideways(level, bx, by, bz, ly, lx - box.minX, -1, 0));
				out = Math.min(out, sideways(level, bx, by, bz, ly, box.maxX - lx, 1, 0));
				out = Math.min(out, sideways(level, bx, by, bz, ly, lz - box.minZ, 0, -1));
				out = Math.min(out, sideways(level, bx, by, bz, ly, box.maxZ - lz, 0, 1));
				most = Math.max(most, out);
			}
		}
		return most;
	}

	/** {@code distance} if the neighbour that way leaves room at height {@code ly}, else the way out isn't that way. */
	private static double sideways(final Level level, final int bx, final int by, final int bz, final double ly, final double distance, final int dx, final int dz) {
		pos.set(bx + dx, by, bz + dz);
		for (final AABB box : level.getBlockState(pos).getCollisionShape(level, pos).toAabbs()) {
			if (ly > box.minY && ly < box.maxY) {
				return Double.MAX_VALUE;
			}
		}
		return distance;
	}

	/** The top of the highest thing to stand on at (x, z) no more than 0.6 above {@code y}. */
	private static double groundAt(final Level level, final double x, final double z, final double y) {
		final int bx = Mth.floor(x);
		final int bz = Mth.floor(z);
		final double lx = x - bx;
		final double lz = z - bz;
		final int high = Mth.floor(y + 0.6);
		double best = Double.NEGATIVE_INFINITY;
		for (int by = high; by >= high - 3; by--) {
			pos.set(bx, by, bz);
			for (final AABB box : level.getBlockState(pos).getCollisionShape(level, pos).toAabbs()) {
				if (lx >= box.minX - 1.0E-4 && lx <= box.maxX + 1.0E-4 && lz >= box.minZ - 1.0E-4 && lz <= box.maxZ + 1.0E-4) {
					final double t = by + box.maxY;
					if (t <= y + 0.6 && t > best) {
						best = t;
					}
				}
			}
		}
		return best;
	}

	/** The last frame, one line. */
	public static String line() {
		final StringBuilder out = new StringBuilder();
		final String[] names = {"FL", "FR", "HL", "HR"};
		for (int i = 0; i < 4; i++) {
			out.append(String.format(Locale.ROOT, "%s gap%+.2f leg%+.2f hip%+.2f  ", names[i], gap[i], -legInside[i], hip[i]));
		}
		out.append(String.format(Locale.ROOT, "body in %.2f (chest %.2f)  ", bodyInside, chestInside));
		return out.toString();
	}
}
