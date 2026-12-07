package dev.horsingaround.smoke;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.player.LocalPlayer;

/**
 * Epic Fight, for -PepicFight runs (the builds it ships for). By reflection: the test compiles on every version, with
 * or without it.
 */
final class EpicFight {
	private EpicFight() {
	}

	/** Epic Fight's side of the local player. */
	private static Object patch(final LocalPlayer player) throws ReflectiveOperationException {
		return Class.forName("yesman.epicfight.world.capabilities.EpicFightCapabilities").getMethod("getLocalPlayerPatch", LocalPlayer.class).invoke(null, player);
	}

	/** Its other mode, where it leaves drawing the player to the game. */
	static void vanillaMode(final LocalPlayer player) {
		try {
			final Object patch = patch(player);
			patch.getClass().getMethod("toVanillaMode", boolean.class).invoke(patch, true);
		} catch (final ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	/** The mode the player is in, and what Epic Fight has it doing. */
	static String state(final LocalPlayer player) {
		try {
			final Object patch = patch(player);
			final Object state = patch.getClass().getMethod("getEntityState").invoke(patch);
			return patch.getClass().getMethod("getPlayerMode").invoke(patch) + ", " + patch.getClass().getMethod("getCurrentLivingMotion").invoke(patch)
				+ (Boolean.TRUE.equals(state.getClass().getMethod("attacking").invoke(state)) ? ", attacking" : "");
		} catch (final ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Whether Epic Fight drew the rider last drawn itself, in place of the game. */
	static boolean tookOver() {
		//? if >=1.21.2 {
		return false;
		//?} else
		/*return dev.horsingaround.client.compat.EpicFightRider.tookOver;*/
	}

	/** The animation Epic Fight has the player in (its base layer's). */
	static String playing(final LocalPlayer player) {
		try {
			final Object patch = patch(player);
			final Object animator = patch.getClass().getMethod("getClientAnimator").invoke(patch);
			final Class<?> accessor = Class.forName("yesman.epicfight.api.asset.AssetAccessor");
			final Object layer = animator.getClass().getMethod("getPlayerFor", accessor).invoke(animator, (Object) null);
			return String.valueOf(accessor.getMethod("get").invoke(layer.getClass().getMethod("getAnimation").invoke(layer)));
		} catch (final ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Whether its own third-person camera is on: it takes the mouse and turns the player to its own crosshair. */
	static boolean ownCamera() {
		try {
			final Class<?> api = Class.forName("yesman.epicfight.api.client.camera.EpicFightCameraAPI");
			return (Boolean) api.getMethod("isTPSMode").invoke(api.getMethod("getInstance").invoke(null));
		} catch (final ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Which way a joint of its model of the player faces, as last posed: degrees to the right of the way the model faces. */
	static float jointYaw(final LocalPlayer player, final String name) {
		try {
			final Object patch = patch(player);
			final Object armature = patch.getClass().getMethod("getArmature").invoke(patch);
			final Object joint = armature.getClass().getMethod("searchJointByName", String.class).invoke(armature, name);
			final Object[] posed = (Object[]) armature.getClass().getMethod("getPoseMatrices").invoke(armature);
			final Class<?> matrix = Class.forName("yesman.epicfight.api.utils.math.OpenMatrix4f");
			// (From where the joint rests to where it is: what that does to straight ahead.)
			final Object moved = matrix.getMethod("mul", matrix, matrix, matrix).invoke(
				null, posed[(Integer) joint.getClass().getMethod("getId").invoke(joint)], joint.getClass().getMethod("getToOrigin").invoke(joint), null
			);
			return (float) Math.toDegrees(Math.atan2(-matrix.getField("m20").getFloat(moved), matrix.getField("m22").getFloat(moved)));
		} catch (final ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Its attack key (the left mouse button, as vanilla's). */
	static KeyMapping attackKey() {
		try {
			return (KeyMapping) Class.forName("yesman.epicfight.client.input.EpicFightKeyMappings").getField("ATTACK").get(null);
		} catch (final ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}
}
