package dev.horsingaround.ride;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Per-horse riding state. Movement fields are only meaningful on the instance simulating the ride (the rider's client). */
public final class RideState {
	public int gait = RideTuning.STOP;
	/** Locked into riding on by a double tap of W: rides as if W were held, until S. */
	public boolean runLocked;
	/** Ride ticks since W was last pressed, for the double tap. */
	int sinceForwardTap = Integer.MAX_VALUE;
	/** Ridden by a player, so its collision box is narrowed (see the living-entity mixin); kept in step on every side. */
	public boolean narrow;
	/** Ridden and pulling one of Icy's carts: its box keeps its full width all the same. */
	public boolean pullsWide;
	/** Left by its rider, or hitched to a cart, where only the narrowed box fits (between two trunks): it keeps that box until it is out. */
	public boolean keptNarrow;
	/** Current speed as a multiple of the movement-speed attribute; negative when backing up. */
	public float speed;
	public float stamina = 1.0F;
	public boolean exhausted;
	/** Jump power that fired this tick, consumed by the horse mixin; 0 when none. */
	public float pendingJump;
	float yawVelocity;
	float heading;
	/** -1..1: how far the horse has committed its weight to a left/right turn. */
	float turnIntent;
	/** Degrees the head leads the body into the turn. */
	float headLead;
	/** Sideways input while weight is shifting, -1..1 (positive = right). */
	float sidestep;
	/** Intended turn rate for the visual bank; NaN when this instance is not driving the horse. */
	float bankRate = Float.NaN;
	int jumpBuffer;
	/** Out of its depth this tick (floating and swimming). */
	public boolean swimming;
	/**
	 * Heaving out of the water up a bank: ticks into the heave (0 when not), how long the rise takes, where it started
	 * and the bank's top, and the heading it climbs along.
	 */
	public int bankTicks;
	/** The heave is backwards up a step with a cart, on dry land. */
	public boolean bankBack;
	float bankDuration;
	double bankFrom;
	double bankTop;
	float bankYaw;
	/** Ticks until a swimming horse looks properly at the bank in front of it again. */
	int bankLook;
	/**
	 * The last hole jumped with a cart, which carries over it behind the horse: its near edge, the heading, how wide, and how
	 * high the ground is either side; until when (the horse's ticks) it does.
	 */
	double spanX;
	double spanZ;
	float spanAlongX;
	float spanAlongZ;
	float spanLength;
	double spanFrom;
	double spanTo;
	int spanUntil;
	/** Holes jumped by itself, pulling a cart (for tests). */
	public int holesJumped;
	/** Banks climbed out onto (for tests). */
	public int bankClimbs;
	/**
	 * How hard the horse is cutting round, 0..1 (from how far off it the rider looks; eases off as it comes round), whether
	 * the next hard cut may scuff the ground, and how far it has sat back for it (0..1, visual).
	 */
	public float cut;
	boolean scuffReady = true;
	float cutSquat;
	/** Hard cuts that scuffed the ground (for tests). */
	public int cuts;
	/** The rider's line meets a 2-block ledge the horse will jump rather than go round. */
	boolean ledgeOnLine;
	/** The rider's line meets a hurdle (a fence, a wall) the rider can jump: the horse doesn't go round it. */
	boolean hurdleOnLine;
	/**
	 * A hurdle jump: the least climb speed the takeoff needs (blocks/tick; 0 for a plain jump), and the forward speed and
	 * heading it holds in the air until it lands (0 when not hurdling). Hurdles cleared so far (for tests).
	 */
	public float jumpLift;
	public float hurdleForward;
	public float hurdleYaw;
	public int hurdles;
	int rustleCooldown;
	/** Ground contact at the start of the last ridden tick, to keep speed continuous through drops and landings. */
	boolean wasGrounded = true;
	/** The last takeoff was a jump, which already carried the ground speed into the air. */
	public boolean jumpedOff;
	/** In the air from a jump (the rider's or up a ledge) rather than from stepping off something. */
	boolean leapt;

	/** Whether the horse jumped (rather than stepped or fell off something) into the flight it is in. */
	public boolean leapt() {
		return this.leapt;
	}
	/** Stride count at the last huff. */
	int lastHuffStride;
	/**
	 * Server side, for trampling while ridden: where the horse was over the last {@link Trample#WINDOW} ticks (a ring
	 * indexed by {@link #trampleTick}), and how many of those ticks are filled.
	 */
	final double[] trampleX = new double[Trample.WINDOW];
	final double[] trampleZ = new double[Trample.WINDOW];
	int trampleTick;
	int trampleSamples;
	/** Ground speed on the server over the last few ticks, blocks a tick (0 until measured, or with no player riding). */
	public float serverPace;
	/** Huffs played (for tests). */
	public int huffs;
	/** Client tick when the exhausted head shake started; Integer.MIN_VALUE when none. */
	public int headShakeStart = Integer.MIN_VALUE;
	int jumpRecovery;
	/** Detour around an obstacle ahead, degrees added to the heading; eased toward avoidTarget, re-planned every few ticks. */
	public float avoidOffset;
	float avoidTarget;
	int avoidReplan;
	/**
	 * The way the horse is taking through what is on the rider's line (Awareness.WAY_*), the pace the way allows (speed
	 * units; MAX_VALUE for its full pace), and with no way through in sight, how far the best one goes before it meets
	 * something (blocks) and whether that is a danger.
	 */
	public byte way;
	float wayPace = Float.MAX_VALUE;
	float wayRoom;
	boolean wayDanger;
	/** How the way taken steers: degrees off the line, held for this many ticks (then back for the line). */
	float wayAngle;
	int wayHold;
	/** While it goes round something: how far right of the rider's line it is (blocks), the line's heading, and where the horse was last tick. */
	public float lineOffset;
	float lineYaw;
	/** The rider's view last tick, and ticks it has held still (the line is only kept once it has, and the horse has come round to it). */
	float lineViewYaw;
	int lineSettle;
	double lineLastX = Double.NaN;
	double lineLastZ;
	/** The way planned, for the steering overlay: world x and z of points along it every half block, and how many. */
	public float[] wayX;
	public float[] wayZ;
	public int wayPoints;
	/** Distance along the heading to the first danger, and to the first jumpable gap, this tick; MAX_VALUE when none. */
	float dangerAhead = Float.MAX_VALUE;
	/** The danger ahead is a hazard with safe ground just beyond, so the rider may jump it. */
	boolean dangerJumpable;
	float gapAhead = Float.MAX_VALUE;
	/** Tick of the last refusal (snort and head toss), and refusals so far (for tests). */
	int lastRefusal = Integer.MIN_VALUE / 2;
	public int refusals;
	/** Times the edge and hazard guard planted the horse's feet (for tests). */
	public int guardStops;
	public int guardChecks;

	/** For tests: distance to the danger and the wall ahead this tick. */
	public float debugDanger() {
		return this.dangerAhead;
	}

	public float debugWall() {
		return this.wallAhead;
	}

	public float debugGap() {
		return this.gapAhead;
	}

	/** For tests and the steering overlay: world height of the ground carrying the front and the back of the body. */
	public double debugFore() {
		return this.fore;
	}

	public double debugHind() {
		return this.hind;
	}

	/** Ground read under the front and hind hooves, the drawn height offset, and whether in flight (for tests). */
	public String debugGround() {
		return String.format(java.util.Locale.ROOT, "g%.2f/%.2f e%.2f/%.2f off%.2f%s", this.foreGround, this.hindGround, this.fore, this.hind, this.heightOffset,
			this.flying ? " FLY" : "");
	}
	/** Distance along the way ahead to a wall this tick; MAX_VALUE when none. */
	float wallAhead = Float.MAX_VALUE;
	/**
	 * Jumping up a ledge: ticks since the ledge was spotted (0 when not), whether it has taken off, whether the rider
	 * asked for it (jump pressed at the ledge), the ledge's top, the heading, the forward speed of the jump, the climb
	 * speed the hind legs' push builds to, ticks since takeoff, and how far it has sunk onto its haunches (0..1).
	 */
	public int ledgeTicks;
	public boolean ledgeAir;
	boolean ledgeAsked;
	/** How far ahead the ledge was spotted from (blocks): the run-up keeps looking that far. */
	float ledgeReach;
	double ledgeTop;
	float ledgeYaw;
	float ledgeForward;
	float ledgeLift;
	int ledgeAirTicks;
	/** Where the last look for a ledge to climb found none (so standing still against the same face it isn't redone). */
	double ledgeMissX = Double.NaN;
	double ledgeMissY;
	double ledgeMissZ;
	float ledgeMissYaw;
	float ledgeCrouch;
	/**
	 * Room between the horse's head and its rider (render thread): how far the horse stretches its neck forward and the
	 * rider sits back from folding over it (radians), when they were last eased (the horse's age, ticks), and how far apart
	 * the heads were in the last frame drawn (centre to centre, blocks; for tests).
	 */
	public float neckReach;
	public float sitBack;
	/** How fast each is changing, a second. */
	public float neckReachRate;
	public float sitBackRate;
	public float roomAt = Float.NaN;
	public float headGap = Float.MAX_VALUE;
	/** The first rider's drawn seat, blocks from the horse: along its heading, and up (as of their last drawing; for tests). */
	public float seatForward;
	public float seatUp;
	/** The rider as last drawn (for tests): the torso's lean and roll, the legs' swing, the pelvis' rock and the hands' bob, radians. */
	public float riderPitch;
	public float riderRoll;
	public float riderLegs;
	public float riderPelvis;
	public float riderHands;

	/** The move in progress is the horse's in the air, with a hoof put down for it (see the entity mixin): steps up only AIR_STEP. */
	public boolean airFooting;

	/** Rising up a ledge (the climb, before it comes down onto the top). */
	public boolean climbingLedge() {
		return this.ledgeAir && this.ledgeLift > 0.0F;
	}

	/** Ledge jumps made, and where and when the last one took off (for tests). */
	public int ledgeClimbs;
	public double ledgeTakeoffX;
	public double ledgeTakeoffZ;
	public int ledgeTakeoffTick;
	/**
	 * Where this horse's front and hind hooves stand (blocks ahead of and behind its centre) and how far its leg joints
	 * are above them: a vanilla horse's (RideTuning) unless its model is built otherwise (another mod's breeds, measured
	 * on the rider's client as they are drawn).
	 */
	public float foreHooves = RideTuning.FORE_HOOVES;
	public float hindHooves = RideTuning.HIND_HOOVES;
	public float legLength = RideTuning.LEG_LENGTH;
	/** The heading of the cart the horse is pulling (one of Icy's Better Horses'), degrees; NaN when it pulls none. */
	public float cartYaw = Float.NaN;
	/** The longest fall the horse takes with it, for the way out from where it lands (WayOut); any without a cart. */
	double cartFall = Double.MAX_VALUE;
	/** Where the horse pulling it was when it last got anywhere, and the ticks it has been asked on since (see RideController). */
	double cartStuckX;
	double cartStuckZ;
	int cartStuckTicks;
	/**
	 * A breed's trait on this ride (BreedTraits), and its scales this tick: how fast it gathers speed, how much faster its
	 * gallop is, how fast galloping tires it and how fast it gets its wind back. Neutral for every other horse.
	 */
	int trait = BreedTraits.UNKNOWN;
	public float accelScale = 1.0F;
	public float gallopBonus;
	public float drainScale = 1.0F;
	public float regenScale = 1.0F;
	/** How much anything tires it (a gallop, a jump, a swim), against a plain horse. */
	public float effort = 1.0F;
	/** The gait the legs are animated at (client/livestock), kept until the pace is clearly another's. */
	public int shownGait = RideTuning.WALK;
	/** The burst: ticks stood, left, and until the next. The top end: ticks flat out, and how far it has come on (0..1). */
	int standTicks;
	int burstTicks;
	int burstCooldown;
	int topEndTicks;
	float topEnd;
	/** Brick Break: ticks until it can smash a wall again, whether it could now, and whether the rider is at one it will. */
	int smashRest;
	boolean smashes;
	boolean smashOnLine;

	// Visual body pose, computed on every client for every horse.
	float lean;
	float leanO;
	float leanRate;
	float lastBodyYaw;
	float pitch;
	float pitchO;
	/**
	 * Drawn on top of the tilt (degrees): what it still carries of how it was turning before a sudden change, its speed,
	 * and how fast the tilt (the flight's with it) turned last tick. See RideTuning.PITCH_KINK_FREE.
	 */
	float pitchSway;
	float pitchSwayO;
	float pitchSwayRate;
	float pitchTurn;
	/** The tilt of the line between the two ends on its legs, degrees (the drawn tilt follows it, no faster than PITCH_RATE_MAX). */
	float groundTilt;
	/** Tilt with the flight while airborne (nose up taking off, down landing), degrees, on top of the terrain pitch. */
	float jumpPitch;
	float jumpPitchO;
	/** How fast that tilt is changing, degrees a tick. */
	float jumpPitchRate;
	/** Rendered height minus physical height, so block step-ups become a smooth climb. */
	float heightOffset;
	float heightOffsetO;
	/** How fast that is changing, blocks a tick. */
	float offsetRate;
	boolean wasOnGround = true;
	/**
	 * Pushing through leaves: how far the rider has a hand up in front of their face (0..1), their lean back from the
	 * push (degrees, top-back positive, on a spring), and the last clump of leaves their face met.
	 */
	float shield;
	float shieldO;
	float leafPush;
	float leafPushO;
	float leafPushVelocity;
	long lastClump;
	/** Rider's lean against the horse's surges (degrees, top-back positive), on a spring. */
	/**
	 * The rider's seat with the gait: how far they fold forward (degrees) and how much the pelvis rocks with the stride
	 * (0..1), each on a spring (see RideTuning.SEAT_FREQUENCY).
	 */
	float seatLean = RideTuning.FORWARD_LEAN_STILL;
	float seatLeanO = RideTuning.FORWARD_LEAN_STILL;
	float seatLeanRate;
	float seatRock;
	float seatRockO;
	float seatRockRate;
	float inertia;
	float inertiaO;
	float inertiaVelocity;
	float lastGroundSpeed;
	float lastGroundSpeedO;
	/**
	 * The body carried on its legs: world height of the front and the back of the body (at hoof level) and how fast each
	 * is moving (blocks/tick; see RideController.steps), and the ground each is carried toward (reused while the horse
	 * stands still, so probes only run when it moves). NaN until first placed.
	 */
	double fore = Double.NaN;
	double hind = Double.NaN;
	float foreVelocity;
	float hindVelocity;
	double foreGround;
	double hindGround;
	/** The ground each end is carried toward: a step up eased in over a few ticks at a run (NaN until first set). */
	double foreRise = Double.NaN;
	double hindRise = Double.NaN;
	/** How fast the drawn body rose last tick, blocks/tick. */
	public float drawnRise;
	/** How far the front of the drawn body could come down before the chest meets the ground ahead of it (blocks). */
	public float chestRoom = Float.MAX_VALUE;
	/** The ground actually under the front and hind hooves (NaN on level ground or where there is none). */
	double foreFoot = Double.NaN;
	double hindFoot = Double.NaN;
	/** The horse's tick count and height at the last tickVisual, to tell ticks the game skipped (see there). */
	int visualTick;

	/**
	 * The horse's own time for what is eased from frame to frame (its ticks and the partial tick): it never stands still
	 * or steps back, as the world's clock does when the server sets it.
	 */
	public double clock(final float partialTicks) {
		return (double) this.visualTick + partialTicks;
	}
	double visualY = Double.NaN;
	/** In the air from a jump or a fall bigger than a step: the body follows its flight instead of the ground. */
	boolean flying;
	/** Just landed: the legs are still taking the fall up (see RideTuning.LAND_KEEP). */
	boolean landing;
	/**
	 * In the air from a jump or a bigger fall (not swimming or climbing out): the run cycle stops and the legs take the
	 * shape of the jump, by airLegs (0..1); airRise is climbing (1) to falling (-1), for which shape.
	 */
	public boolean inAir;
	float airLegs;
	float airLegsO;
	float airRise;
	float airRiseO;
	float airRiseEase;
	/** The legs' jump shape is from a jump (not a fall off a step): it eases out on landing rather than being dropped. */
	boolean leapLegs;
	/**
	 * Where the model hasn't been drawn yet: how far (blocks) the front and the hind pairs of legs draw up onto ground
	 * higher than a straight leg reaches (on top of standing upright against the body's tilt).
	 */
	float foreLeg;
	float foreLegO;
	float hindLeg;
	float hindLegO;
	/** Share of the last move's travel that a collision took (0 when nothing was hit). */
	public float blocked;
	/** The ridden move in progress (see the entity mixin): where it started and what it asked for. */
	public boolean moving;
	public double moveFromX;
	public double moveFromZ;
	public Vec3 moveDelta = Vec3.ZERO;
	/** Corners slipped past (for tests). */
	public int slips;
	/** Where the rider is asking the horse to go this tick (view plus A/D offset), degrees; for the steering overlay. */
	public float riderYaw;

	// Saddle motion measured from an animation pack (Entity Model Features), written each rendered frame. Client only.
	public float animatedLift;
	public float animatedForward;
	/** Sideways saddle shift, blocks, right positive. */
	public float animatedSide;
	public float animatedPitch;
	public float animatedRoll;
	public long animatedAt;
	/** The frame (see the saddle motion) it was last measured in. */
	public int animatedFrame = -10;
	/** How far up the horse is rearing (0..1), as of its last drawing: the measured motion's baseline holds meanwhile. */
	public float rear;
	/** The rear (0..1) riders were last placed for, and the tick before: the game places them with the stand of a tick ago. */
	float rearSeat;
	float rearSeatO;
	/**
	 * The measured saddle has a rear's whole movement in it, so the shift the game gives a rider is counted twice unless it
	 * comes off (a pack's model through Entity Model Features; not Icy's Better Horses', see the rider's seat in RidePoser).
	 */
	public boolean animatedWholeRear;
	/** Where the first rider is placed from the horse when it isn't rearing, blocks: along its heading, and up. */
	public float restSeatForward = Float.NaN;
	public float restSeatUp;
	/** Frames the head toss was applied through the animation pack (for tests). */
	public int animatedShakeFrames;
	/**
	 * Where the model was last drawn (the model root's parent frame to camera-relative world) and the camera then, so the
	 * legs can find the ground under each hoof as it is drawn. Client only.
	 */
	public final Matrix4f drawnPose = new Matrix4f();
	public double drawnCameraX;
	public double drawnCameraY;
	public double drawnCameraZ;
	public boolean drawnPoseSet;
	/** Per leg (front left, front right, hind left, hind right), the last frame: how far it was drawn up onto its ground, blocks. */
	public final float[] legRise = new float[4];
	/** Per leg, the last frame: how far its hoof was moved back off a step's face it would stand in (blocks, toward the tail). */
	public final float[] legShift = new float[4];
	/** Per leg, the last frame: how far it was swung back off a step's face (radians). */
	public final float[] legBack = new float[4];
	/**
	 * Per leg, how fast {@link #legRise} (blocks a second) and {@link #legBack} (radians a second) are changing on their
	 * springs.
	 */
	public final float[] legRiseVelocity = new float[4];
	public final float[] legBackVelocity = new float[4];
	/** Per leg, where its sole was last frame as the animation put it (world x and z; NaN, not yet) and how fast it moves, smoothed (blocks a second). */
	public final double[] legSoleX = {Double.NaN, Double.NaN, Double.NaN, Double.NaN};
	public final double[] legSoleZ = new double[4];
	public final float[] legSoleVelocityX = new float[4];
	public final float[] legSoleVelocityZ = new float[4];
	/** Whether any leg was drawn up or moved off a face last frame, whether the legs were left as the model's own, and whether some hoof found its ground. */
	public boolean legsActive;
	public boolean legsQuiet;
	public boolean legsFound;
	/** When the legs were last posed (see clock; NaN, not yet), for how long since. */
	public double legRiseAt = Double.NaN;
	/** How much of the jump's shape the legs take (0..1, see AirLegs.shape), eased each frame, and when it last was (see clock). */
	public float airShape;
	public double airShapeAt = Double.NaN;
	/**
	 * How far the drawn body is raised (blocks) because a leg would otherwise have to draw up further than it can, from
	 * the ground under each hoof where the model is drawn (see GroundLegs); added to {@link #heightOffset(float)}. Client only.
	 */
	public float drawnFit;
	/** How fast {@link #drawnFit} is changing, blocks a second. */
	public float drawnFitVelocity;
	/**
	 * The rider's bow (client only): how far it was drawn last frame (0 when not drawing), and when it was loosed (the
	 * horse's ticks with the partial tick; NaN while drawing or none), for the follow-through.
	 */
	public float bowPull;
	public float bowLoosedAt = Float.NaN;
	/** The top of the drawn body in its own part's frame (model pixels), for the layers over it, which have no body to measure (mixin/icy). */
	public float bodyTop = Float.NaN;
	/** Slow averages that remove the pack's rest-pose offset, leaving only the motion. */
	public float animatedLiftBase;
	public float animatedForwardBase;
	public float animatedSideBase;
	public float animatedPitchBase;
	public float animatedRollBase;

	public float heading() {
		return this.heading;
	}

	public float headLead() {
		return this.headLead;
	}

	public float sidestep() {
		return this.sidestep;
	}

	/** Roll into the turn, degrees; positive leans right. */
	public float lean(final float partialTicks) {
		return this.leanO + (this.lean - this.leanO) * partialTicks;
	}

	/** The rear (0..1) the rider's position has in it this frame (behind the horse's own {@code getStandAnim}). */
	public float rearSeat(final float partialTicks) {
		return this.rearSeatO + (this.rearSeat - this.rearSeatO) * partialTicks;
	}

	/** Body pitch, degrees; positive is nose up. */
	public float pitch(final float partialTicks) {
		return this.pitchO + this.pitchSwayO + (this.pitch + this.pitchSway - this.pitchO - this.pitchSwayO) * partialTicks;
	}

	/** Tilt with the flight while airborne, degrees; positive is nose up. */
	public float jumpPitch(final float partialTicks) {
		return this.jumpPitchO + (this.jumpPitch - this.jumpPitchO) * partialTicks;
	}

	/** Head-shake envelope 0..1 at the given time (client ticks), with its phase in radians in {@code phaseOut[0]}. */
	public float headShake(final float ageTicks, final float[] phaseOut) {
		final float t = ageTicks - this.headShakeStart;
		if (t < 0.0F || t > RideTuning.HEAD_SHAKE_TICKS) {
			return 0.0F;
		}
		phaseOut[0] = t * RideTuning.HEAD_SHAKE_RATE;
		final float envelope = (float) Math.sin(Math.PI * t / RideTuning.HEAD_SHAKE_TICKS);
		return envelope * envelope;
	}

	/** How far the rider has a hand up against the leaves, 0..1. */
	public float shield(final float partialTicks) {
		return this.shieldO + (this.shield - this.shieldO) * partialTicks;
	}

	/** Rider lean back from pushing through leaves, degrees. */
	public float leafPush(final float partialTicks) {
		return this.leafPushO + (this.leafPush - this.leafPushO) * partialTicks;
	}

	/** Rider lean from the horse speeding up (back, positive) or slowing (forward), degrees. */
	public float seatLean(final float partialTicks) {
		return this.seatLeanO + (this.seatLean - this.seatLeanO) * partialTicks;
	}

	public float seatRock(final float partialTicks) {
		return this.seatRockO + (this.seatRock - this.seatRockO) * partialTicks;
	}

	public float inertia(final float partialTicks) {
		return this.inertiaO + (this.inertia - this.inertiaO) * partialTicks;
	}

	/** The drawn body is below where the horse stands (landing, crouching): the legs take it up. */
	public boolean lowered() {
		return this.heightOffset < -1.0E-3F || this.heightOffsetO < -1.0E-3F;
	}

	/** How fast the horse moves over the ground, blocks/tick. */
	public float groundSpeed(final float partialTicks) {
		return this.lastGroundSpeedO + (this.lastGroundSpeed - this.lastGroundSpeedO) * partialTicks;
	}

	/** The legs' jump shape is from a jump, and eases out on landing. */
	public boolean leapLegs() {
		return this.leapLegs;
	}

	public float heightOffset(final float partialTicks) {
		return this.heightOffsetO + (this.heightOffset - this.heightOffsetO) * partialTicks + this.drawnFit;
	}

	/** Tail lifted by its swing (radians, up positive), its speed, and the drawn body's climb last tick. */
	float tailLift;
	float tailLiftO;
	float tailVelocity;
	double lastDrawnRise;

	/** Tail lifted by its swing with the horse's motion, radians (up positive). */
	public float tailLift(final float partialTicks) {
		return this.tailLiftO + (this.tailLift - this.tailLiftO) * partialTicks;
	}

	/** How far the legs are in the shape of a jump, 0..1. */
	public float airLegs(final float partialTicks) {
		return this.airLegsO + (this.airLegs - this.airLegsO) * partialTicks;
	}

	/** In a jump: climbing (1) to falling (-1). */
	public float airRise(final float partialTicks) {
		return this.airRiseO + (this.airRise - this.airRiseO) * partialTicks;
	}

	/** Front legs drawn up onto higher ground (where the model hasn't been drawn yet), blocks. */
	public float foreLeg(final float partialTicks) {
		return this.foreLegO + (this.foreLeg - this.foreLegO) * partialTicks;
	}

	/** Hind legs drawn up onto higher ground (where the model hasn't been drawn yet), blocks. */
	public float hindLeg(final float partialTicks) {
		return this.hindLegO + (this.hindLeg - this.hindLegO) * partialTicks;
	}

	/** Steered by a rider since the ride state was last reset: when the rider gets off, it is reset once. */
	boolean steered;

	/** The rider's pose on this horse (bow, neck room), cleared once no one is on it so a new ride doesn't pick it up. */
	void resetPose() {
		this.bowPull = 0.0F;
		this.bowLoosedAt = Float.NaN;
		this.neckReach = 0.0F;
		this.sitBack = 0.0F;
		this.neckReachRate = 0.0F;
		this.sitBackRate = 0.0F;
		this.roomAt = Float.NaN;
	}

	void resetMotion() {
		this.steered = false;
		this.gait = RideTuning.STOP;
		this.runLocked = false;
		this.sinceForwardTap = Integer.MAX_VALUE;
		this.speed = 0.0F;
		this.yawVelocity = 0.0F;
		this.turnIntent = 0.0F;
		this.headLead = 0.0F;
		this.sidestep = 0.0F;
		this.bankRate = Float.NaN;
		this.jumpBuffer = 0;
		this.pendingJump = 0.0F;
		this.avoidOffset = 0.0F;
		this.avoidTarget = 0.0F;
		this.way = 0;
		this.wayPoints = 0;
		this.lineOffset = 0.0F;
		this.lineLastX = Double.NaN;
		this.dangerAhead = Float.MAX_VALUE;
		this.gapAhead = Float.MAX_VALUE;
		this.wallAhead = Float.MAX_VALUE;
		this.ledgeTicks = 0;
		this.ledgeAir = false;
		this.ledgeAsked = false;
		this.ledgeCrouch = 0.0F;
		this.ledgeLift = 0.0F;
		this.leapt = false;
		this.ledgeOnLine = false;
		this.hurdleOnLine = false;
		this.smashOnLine = false;
		this.jumpLift = 0.0F;
		this.hurdleForward = 0.0F;
		this.bankTicks = 0;
		this.bankBack = false;
		this.cut = 0.0F;
		this.cutSquat = 0.0F;
		this.scuffReady = true;
	}

	/** Whether its collision box is the narrowed one. */
	public boolean boxNarrowed() {
		return this.narrow && !this.pullsWide || this.keptNarrow;
	}
}
