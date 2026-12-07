package dev.horsingaround.client.compat;

//? if <1.21.2 {
/*import com.mojang.blaze3d.vertex.PoseStack;
import dev.horsingaround.Platform;
import dev.horsingaround.client.RideCamera;
import dev.horsingaround.client.render.LegacyRenderState;
import dev.horsingaround.client.render.RidePoseState;
import dev.horsingaround.ride.RideTuning;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
*///?}

/**
 * Epic Fight (Forge 1.20.1 and NeoForge 1.21.1) draws a player in its own mode itself, from the loader's event before a
 * living entity is drawn, and then calls the game's drawing off. The game's renderer is where a rider is moved onto the
 * saddle as drawn, so Epic Fight's rider stayed where the game seats it, upright: through the horse's back in a rear, above
 * it in a jump. The rider's move is put on the event's pose instead while the event is handled, so Epic Fight's model sits
 * on the saddle and leans as the rider does.
 *
 * <p>Its limbs are Epic Fight's own, in its own sitting pose: none of this mod's reins, stirrups or bow. The rider is its to
 * draw all the same, for as long as the player is in its mode (user, 2026-12-06; issue 188): left to the game between Epic
 * Fight's actions, the rider changed from one model to the other at every swing. In its other mode the game draws the rider,
 * posed by this mod.
 *
 * <p>Epic Fight has a third-person camera of its own, which by default comes on whenever a bow is drawn. It takes the mouse
 * and turns the player to its own crosshair, apart from the riding camera's: a rider's shots went wide (issue 191). The
 * loaders' {@code EpicFightHooks} keep it off while the riding camera has the view, as Epic Fight itself does for other
 * camera mods.
 *
 * <p>Its model of a rider faces the way the mount does, and on a mount Epic Fight leaves the chest square when it aims: in
 * the base game a mount turns with the view. This mod's horse does not, so a drawn bow pointed along the horse, wherever
 * the rider aimed, and past 50 degrees the head stopped short of the view too (Epic Fight turns it from the way the player's
 * own body faces, which follows the view). While its rider aims, {@code EpicFightHooks} turn the chest and the head to the
 * view ({@link #aim}).
 */
public final class EpicFightRider {
	//? if <1.21.2 {
	/*public static final boolean LOADED = Platform.isModLoaded("epicfight");
	private static boolean moved;
	// Whether Epic Fight drew the rider last drawn, the game's drawing called off (the tests read it).
	public static boolean tookOver;
	// The turn aim() last worked out for Epic Fight's model, degrees to the right about its upright: the chest's from square
	// in the saddle, and the head's on top of the chest's and its own.
	public static float chestTurn;
	public static float headTurn;
	// A rider who has aimed: how far into the aim they are (0..1), and when they were last drawn (their age, ticks).
	private static final java.util.WeakHashMap<Entity, float[]> AIMS = new java.util.WeakHashMap<>();

	private EpicFightRider() {
	}

	// Whether the riding camera has the view (Epic Fight's own third-person camera keeps off then).
	public static boolean ridingView() {
		final Minecraft minecraft = Minecraft.getInstance();
		return RideCamera.isActive(minecraft.getCameraEntity(), minecraft);
	}

	// Works out the turn of Epic Fight's model of {@code rider}, being drawn now, toward where they aim: whether there is
	// any. {@code bodyYaw}: the way Epic Fight takes the player's body to face, which it turns the head from.
	public static boolean aim(final LivingEntity rider, final boolean aiming, final float bodyYawO, final float bodyYaw, final float partialTicks) {
		float[] aim = AIMS.get(rider);
		if (!(rider.getVehicle() instanceof LivingEntity mount) || !posed(rider) || aim == null && !aiming) {
			return false;
		}
		final float now = rider.tickCount + partialTicks;
		if (aim == null) {
			aim = new float[] {0.0F, now};
			AIMS.put(rider, aim);
		}
		// (Not drawn for a while, in first person say: there by the time they are seen again.)
		final float passed = Mth.clamp(now - aim[1], 0.0F, RideTuning.EPIC_FIGHT_AIM_TICKS) / RideTuning.EPIC_FIGHT_AIM_TICKS;
		aim[0] = Mth.clamp(aim[0] + (aiming ? passed : -passed), 0.0F, 1.0F);
		aim[1] = now;
		if (aim[0] <= 0.0F) {
			return false;
		}
		final float in = aim[0] * aim[0] * (3.0F - 2.0F * aim[0]);
		final float view = Mth.wrapDegrees(Mth.rotLerp(partialTicks, rider.yHeadRotO, rider.yHeadRot) - Mth.rotLerp(partialTicks, mount.yBodyRotO, mount.yBodyRot));
		final float twist = RideTuning.BOW_TWIST_MAX * Mth.RAD_TO_DEG;
		final float chest = Mth.clamp(view, -twist, twist);
		final float head = Mth.clamp(view - chest, -RideTuning.EPIC_FIGHT_HEAD_MAX, RideTuning.EPIC_FIGHT_HEAD_MAX);
		final float headNow = Mth.rotLerp(partialTicks, Mth.wrapDegrees(rider.yHeadRotO - bodyYawO), Mth.wrapDegrees(rider.yHeadRot - bodyYaw));
		chestTurn = in * chest;
		headTurn = in * (head - headNow);
		return true;
	}

	// Whether {@code player} is a rider this mod poses, being drawn now.
	public static boolean posed(final Entity player) {
		return LegacyRenderState.of(player) instanceof RidePoseState pose && pose.horsingaround$isRider();
	}

	// Before anyone handles the event (listened for at the highest priority; the other at the lowest).
	public static void before(final PoseStack poseStack) {
		final LivingEntityRenderState rider = LegacyRenderState.riderState();
		if (rider != null) {
			poseStack.pushPose();
			// (Its riding pose is made for the height the game seats a rider at: not sunk into the saddle as this mod's is.)
			poseStack.translate(0.0F, RideTuning.RIDER_SEAT_DROP, 0.0F);
			((RidePoseState) rider).horsingaround$applyPose(poseStack);
			moved = true;
		}
	}

	// After everyone has, whether or not the game's drawing was called off (it moves the rider itself).
	public static void after(final PoseStack poseStack, final boolean calledOff) {
		if (moved) {
			poseStack.popPose();
			moved = false;
			tookOver = calledOff;
		}
	}
	*///?}
}
