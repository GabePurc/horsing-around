package dev.horsingaround.client.compat;

import com.github.exopandora.shouldersurfing.api.client.IShoulderSurfing;
//? if >=1.21.11 {
import com.github.exopandora.shouldersurfing.api.client.Perspective;
//?} elif >=1.21.2 {
/*import com.github.exopandora.shouldersurfing.api.model.Perspective;
*///?} elif >=1.21 {
/*import com.github.exopandora.shouldersurfing.api.client.Perspective;
*///?} elif >=1.20.2 {
/*import com.github.exopandora.shouldersurfing.api.model.Perspective;
*///?} else {
/*import com.github.exopandora.shouldersurfing.api.client.Perspective;
*///?}
import dev.horsingaround.Platform;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.function.Supplier;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;
import org.slf4j.LoggerFactory;

/**
 * Other camera mods. While one of them is placing the third-person camera, the riding camera steps aside instead of
 * fighting it (the rest of the ride, the rider and the horse are unaffected).
 */
public final class CameraMods {
	/** Shoulder Surfing Reloaded is installed, and its API is one this build knows (off for good once a call doesn't fit). */
	private static boolean shoulderSurfing = Platform.isModLoaded("shouldersurfing");
	/**
	 * Perspective API is installed (Leawind's Third Person 3.x runs on it), with an API this build knows. It owns the view: F5
	 * cycles its views, and it sets the game's camera type to match the one it shows.
	 */
	private static boolean perspectiveApi = Platform.isModLoaded("perspective_api") && PerspectiveApi.IS_CURRENT != null;
	private static final boolean LEAWIND = Platform.isModLoaded("leawind_third_person");
	/**
	 * Leawind's Third Person is a 2.x, with a state this build knows (off for good once a call doesn't fit). It takes over the
	 * game's own third person from behind, without Perspective API: 2.x are its stable releases, 3.x its betas.
	 */
	private static boolean leawind2 = LEAWIND && Leawind2.AVAILABLE != null && Leawind2.THIRD_PERSON != null;
	/** Spatial GUI is installed, with an API this build knows (off for good once a call doesn't fit). */
	private static boolean spatialGui = Platform.isModLoaded("spatial_gui") && SpatialGui.ACTIVE != null && SpatialGui.CLOSING != null;
	/** F5 was down at the end of the last tick. */
	private static boolean viewKeyDown;

	private CameraMods() {
	}

	/** Client start-up. */
	public static void init() {
		if (perspectiveApi) {
			try {
				PerspectiveApi.register();
			} catch (final Throwable e) {
				unknownPerspectiveApi(e);
			}
		}
	}

	/** End of every client tick. */
	public static void tick(final Minecraft minecraft) {
		if (perspectiveApi) {
			// F5 let go while the view mounting turned to is held: the rider picked one with Perspective API's switcher
			// (a tap steps through its views, holding opens its wheel), which shows from now on.
			final boolean down = minecraft.options.keyTogglePerspective.isDown();
			if (viewKeyDown && !down) {
				PerspectiveApi.held = null;
			}
			viewKeyDown = down;
		}
	}

	/**
	 * Whether Spatial GUI shows a screen in the world or is easing the camera back from one. It frames the screen from where
	 * the camera was placed, at the end of placing it, and eases back there: the riding camera is placed first and its work
	 * kept on top (CameraMixin), so neither jumps.
	 */
	public static boolean spatialGuiFraming() {
		if (!spatialGui) {
			return false;
		}
		try {
			return (boolean) SpatialGui.ACTIVE.invokeExact() || (boolean) SpatialGui.CLOSING.invokeExact();
		} catch (final Throwable e) {
			spatialGui = false;
			LoggerFactory.getLogger("horsingaround").warn("Spatial GUI's API isn't one this version knows; the riding camera won't make way for its screens", e);
			return false;
		}
	}

	/** Whether another mod is driving the third-person camera right now. */
	public static boolean otherCameraActive() {
		if (shoulderSurfing) {
			try {
				return ShoulderSurfing.active();
			} catch (final LinkageError e) {
				unknownShoulderSurfing(e);
			}
		}
		return leawindView();
	}

	/**
	 * Where the rider looks, which the horse heads for: their own facing, or Leawind's camera while its view is on (the
	 * mouse turns that camera, and Leawind's turns the rider toward where they ride).
	 */
	public static float lookYaw(final Minecraft minecraft, final Player rider) {
		if (!lookIsCamera(minecraft, rider)) {
			return rider.getYRot();
		}
		//? if >=1.21.11 {
		return minecraft.gameRenderer.mainCamera().yRot();
		//?} else
		/*return minecraft.gameRenderer.mainCamera().getYRot();*/
	}

	/** Where the rider looks is another mod's camera (Leawind's), turned by the mouse apart from the rider's own facing. */
	public static boolean lookIsCamera(final Minecraft minecraft, final Player rider) {
		return rider == minecraft.getCameraEntity() && leawindView();
	}

	/**
	 * Switches the view between first and third person the way the installed camera mod expects. Shoulder Surfing keeps
	 * its own perspective, and only hands back first person through its API. Perspective API is asked to show a view until
	 * the rider picks another or this hands it back: Leawind's, if installed (as Shoulder Surfing's is what third person
	 * shows with it), else its plain third person.
	 */
	public static void setCameraType(final Minecraft minecraft, final CameraType type) {
		if (perspectiveApi) {
			PerspectiveApi.held = type == CameraType.FIRST_PERSON ? null : LEAWIND && !leawind2 ? PerspectiveApi.LEAWIND : PerspectiveApi.THIRD_PERSON_BACK;
			return;
		}
		if (shoulderSurfing) {
			try {
				ShoulderSurfing.setCameraType(minecraft, type);
				return;
			} catch (final LinkageError e) {
				unknownShoulderSurfing(e);
			}
		}
		minecraft.options.setCameraType(type);
	}

	/**
	 * Whether the view is still the one the riding camera switched to (vanilla third person, or Shoulder Surfing's; with
	 * Perspective API, the view it was asked to show, until the rider picked another).
	 */
	public static boolean isThirdPersonBack(final Minecraft minecraft) {
		return perspectiveApi ? PerspectiveApi.held != null : minecraft.options.getCameraType() == CameraType.THIRD_PERSON_BACK;
	}

	/** Leawind's Third Person shows its view, placing the camera itself. */
	private static boolean leawindView() {
		if (leawind2) {
			try {
				return (boolean) Leawind2.AVAILABLE.invokeExact() && (boolean) Leawind2.THIRD_PERSON.invokeExact();
			} catch (final Throwable e) {
				leawind2 = false;
				LoggerFactory.getLogger("horsingaround").warn("Leawind's Third Person isn't one this version knows; the riding camera won't step aside for it", e);
				return false;
			}
		}
		if (!LEAWIND || !perspectiveApi) {
			return false;
		}
		try {
			return PerspectiveApi.isCurrent(PerspectiveApi.LEAWIND);
		} catch (final Throwable e) {
			unknownPerspectiveApi(e);
			return false;
		}
	}

	/**
	 * A Shoulder Surfing Reloaded whose API moved from the one this build was made against (its packages and entry point
	 * changed between its releases): the riding camera carries on without it.
	 */
	private static void unknownShoulderSurfing(final LinkageError e) {
		shoulderSurfing = false;
		LoggerFactory.getLogger("horsingaround").warn("Shoulder Surfing Reloaded's API isn't one this version knows; the riding camera won't step aside for it", e);
	}

	/** Likewise a Perspective API whose API moved. */
	private static void unknownPerspectiveApi(final Throwable e) {
		perspectiveApi = false;
		PerspectiveApi.held = null;
		LoggerFactory.getLogger("horsingaround").warn("Perspective API's API isn't one this version knows; the riding camera won't step aside for Leawind's Third Person", e);
	}

	/** Spatial GUI's API, found by name (only looked up when it is installed). */
	private static final class SpatialGui {
		private static final String API = "org.tastytrash.spatialGUI.api.SpatialGUIAPI";
		/** {@code isActive()}: a screen is shown in the world. */
		static final @Nullable MethodHandle ACTIVE = find("isActive");
		/** {@code isClosingScreen()}: one is closing, the camera easing back. */
		static final @Nullable MethodHandle CLOSING = find("isClosingScreen");

		private static @Nullable MethodHandle find(final String name) {
			try {
				return MethodHandles.publicLookup().findStatic(Class.forName(API), name, MethodType.methodType(boolean.class));
			} catch (final ReflectiveOperationException | LinkageError e) {
				return null;
			}
		}
	}

	/** Leawind's Third Person 2.x, found by name (only looked up when Leawind's is installed; its 3.x has other packages). */
	private static final class Leawind2 {
		private static final String PACKAGE = "com.github.leawind.thirdperson.";
		/** {@code ThirdPerson.isAvailable()}: it is turned on, in a world. */
		static final @Nullable MethodHandle AVAILABLE = find("ThirdPerson", "isAvailable");
		/** {@code ThirdPersonStatus.isRenderingInThirdPerson()}: its view shows (not while it dips into first person). */
		static final @Nullable MethodHandle THIRD_PERSON = find("ThirdPersonStatus", "isRenderingInThirdPerson");

		private static @Nullable MethodHandle find(final String owner, final String name) {
			try {
				return MethodHandles.publicLookup().findStatic(Class.forName(PACKAGE + owner, false, CameraMods.class.getClassLoader()), name, MethodType.methodType(boolean.class));
			} catch (final ReflectiveOperationException | LinkageError e) {
				return null;
			}
		}
	}

	/** Only loaded when Shoulder Surfing Reloaded is. */
	private static final class ShoulderSurfing {
		private static IShoulderSurfing instance() {
			//? if >=1.21.11 {
			return IShoulderSurfing.getInstance();
			//?} else
			/*return com.github.exopandora.shouldersurfing.api.client.ShoulderSurfing.getInstance();*/
		}

		static boolean active() {
			return instance().isShoulderSurfing();
		}

		static void setCameraType(final Minecraft minecraft, final CameraType type) {
			if (type == CameraType.FIRST_PERSON) {
				instance().changePerspective(Perspective.FIRST_PERSON);
			} else {
				minecraft.options.setCameraType(type);
			}
		}
	}

	/**
	 * Perspective API, found by name: its public API is the same on every Minecraft version and loader, unlike its jars.
	 * Its views are picked by an override chain over its own switcher (F5): this adds a link that shows {@link #held}.
	 */
	private static final class PerspectiveApi {
		static final String THIRD_PERSON_BACK = "perspective_api.third_person_back";
		static final String LEAWIND = "leawind_third_person.third_person";
		/** Above the player's switcher (the lowest), below any mod that forces a view of its own. */
		private static final int PRIORITY = 1000;
		private static final String API = "io.github.leawind.perspectiveapi.api.";
		/** {@code PerspectiveAPI.isCurrent(String)}, or null if it isn't there. */
		static final @Nullable MethodHandle IS_CURRENT = find();
		/** The view mounting turned to, shown until the rider picks another or gets off; null for none. */
		static volatile @Nullable String held;

		private static @Nullable MethodHandle find() {
			try {
				return MethodHandles.publicLookup().findStatic(Class.forName(API + "PerspectiveAPI"), "isCurrent", MethodType.methodType(boolean.class, String.class));
			} catch (final ReflectiveOperationException | LinkageError e) {
				return null;
			}
		}

		static boolean isCurrent(final String id) throws Throwable {
			return (boolean) IS_CURRENT.invokeExact(id);
		}

		static void register() throws ReflectiveOperationException {
			final Class<?> api = Class.forName(API + "PerspectiveAPI");
			final java.lang.reflect.Method chain = api.getMethod("getOverrideChain");
			final java.lang.reflect.Method add = Class.forName(API + "PerspectiveOverrideChain").getMethod("register", int.class, Supplier.class);
			final Supplier<@Nullable String> view = () -> held;
			// (Its runtime may not be up yet: it runs this once it is.)
			api.getMethod("runWhenReady", String.class, Runnable.class).invoke(null, "horsingaround:mount_view", (Runnable) () -> {
				try {
					add.invoke(chain.invoke(null), PRIORITY, view);
				} catch (final ReflectiveOperationException | RuntimeException e) {
					unknownPerspectiveApi(e);
				}
			});
		}
	}
}
