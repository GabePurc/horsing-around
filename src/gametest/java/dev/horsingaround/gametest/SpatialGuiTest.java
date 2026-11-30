package dev.horsingaround.gametest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import dev.horsingaround.gametest.harness.ClientGameTest;
import dev.horsingaround.gametest.harness.TestInput;
import dev.horsingaround.gametest.harness.context.ClientGameTestContext;
import dev.horsingaround.gametest.harness.context.TestServerContext;
import dev.horsingaround.gametest.harness.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.phys.Vec3;

/**
 * Screens opened from the saddle with Spatial GUI, which draws them on a plane in the world and moves the camera to frame
 * it: the player's own inventory and the horse's, standing and at a gallop, in first and third person. Its view has to take
 * over without fighting the riding camera, and the riding camera has to come back after. Runs in the spatialgui compat pack
 * (26.3) and with -PspatialGui -Ptests=spatialgui (Fabric and NeoForge 1.21.1).
 */
public final class SpatialGuiTest implements ClientGameTest {
	private static final double SPEED = 0.225;
	/**
	 * Spatial GUI eases its camera over 300 ms, about six ticks: the most of its whole move done in one tick. A snap does it
	 * all at once (1.0, before the riding camera made way for its framing); its easing measured 0.66 at most, on a slow tick.
	 */
	private static final double MOST_IN_A_TICK = 0.8;
	/** Framing the screen moves the camera this far off the riding camera at least (blocks; it measured 2.6 to 3.6). */
	private static final double FRAMED = 1.5;
	/** Back where the riding camera sat before the screen (blocks; it measured under 0.01). */
	private static final double BACK_TO_RIDE = 0.05;

	private final List<String> report = new ArrayList<>();
	private int failures;
	private int lanes;

	@Override
	public void runTest(final ClientGameTestContext ctx) {
		if (!System.getProperty("horsingaround.tests", "").contains("spatialgui")) {
			return;
		}
		TestPacks.enable(ctx);
		boolean completed = false;
		try (LogWatch watch = LogWatch.begin();
			TestSingleplayerContext world = ctx.worldBuilder()
				.adjustSettings(settings -> settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE))
				.create()) {
			final TestServerContext server = world.getServer();
			server.runCommand("time set noon");
			server.runCommand(Versions.rule("spawn_mobs") + " false");
			world.getConnection().waitForChunksRender();
			ctx.runOnClient(mc -> mc.options.chatVisibility().set(ChatVisiblity.HIDDEN));

			check("Spatial GUI is loaded", TestEnv.modLoaded("spatial_gui"));
			// (Its list leaves the horse's screen out; a player who wants it adds it, as here.)
			ctx.runOnClient(mc -> addHorseScreen());
			for (final CameraType camera : new CameraType[] {CameraType.FIRST_PERSON, CameraType.THIRD_PERSON_BACK}) {
				final String view = camera == CameraType.FIRST_PERSON ? "first person" : "third person";
				section(view);
				for (final String screen : new String[] {"inventory", "horse"}) {
					scenario(ctx, world, camera, view, screen, false);
					scenario(ctx, world, camera, view, screen, true);
				}
			}

			section("Log");
			final List<String> problems = watch.matching("horsingaround", "Exception", "moved wrongly", "moved too quickly", "was expected to be controlling");
			problems.forEach(line -> log("  %s", line));
			check("no server corrections, exceptions or mod warnings on the whole run", problems.isEmpty());
			completed = true;
		} finally {
			if (!completed) {
				this.failures++;
				log("INCOMPLETE: the run stopped early (see the log for the exception)");
			}
			writeReport();
		}
		TestSummary.failed(this.failures, "horsingaround-spatialgui-report.txt");
	}

	private void scenario(
		final ClientGameTestContext ctx, final TestSingleplayerContext world, final CameraType camera, final String view, final String screen, final boolean gallop
	) {
		final String what = view + ", " + screen + (gallop ? " at a gallop" : " standing");
		final String shot = "horsingaround_spatialgui_" + (camera == CameraType.FIRST_PERSON ? "first" : "third") + "_" + screen + (gallop ? "_gallop" : "_standing");
		final TestInput input = ctx.getInput();
		mount(ctx, world, 40 * this.lanes++);
		ctx.runOnClient(mc -> mc.options.setCameraType(camera));
		ctx.waitTicks(30);
		final Vec3 rest = ctx.computeOnClient(SpatialGuiTest::offRider);
		if (gallop) {
			input.holdKey(o -> o.keyUp);
			ctx.waitTicks(2);
			for (int i = 0; i < 3; i++) {
				input.pressKey(o -> o.keySprint);
				ctx.waitTicks(4);
			}
			ctx.waitTicks(30);
		}
		final double speed = ctx.computeOnClient(mc -> mc.player.getVehicle().getDeltaMovement().horizontalDistance());
		final Vec3 before = ctx.computeOnClient(SpatialGuiTest::offRider);

		if ("horse".equals(screen)) {
			input.pressKey(o -> o.keyInventory);
		} else {
			ctx.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
		}
		ctx.waitFor(mc -> mc.gui.screen() != null);
		input.releaseKey(o -> o.keyUp);
		boolean active = false;
		double moved = 0.0;
		double fastest = 0.0;
		Vec3 last = before;
		for (int tick = 0; tick < 60; tick++) {
			ctx.waitTick();
			active |= ctx.computeOnClient(mc -> spatialActive());
			final Vec3 off = ctx.computeOnClient(SpatialGuiTest::offRider);
			moved = Math.max(moved, off.distanceTo(before));
			fastest = Math.max(fastest, off.distanceTo(last));
			last = off;
			if (tick == 10 || tick == 45) {
				ctx.takeScreenshot(shot + "_" + tick);
			}
		}
		final String screenName = ctx.computeOnClient(mc -> mc.gui.screen() == null ? "none" : mc.gui.screen().getClass().getSimpleName());
		ctx.runOnClient(mc -> {
			if (mc.gui.screen() != null) {
				mc.gui.screen().onClose();
			}
		});
		double closing = 0.0;
		for (int tick = 0; tick < 200 && (tick < 40 || ctx.computeOnClient(mc -> spatialActive())); tick++) {
			ctx.waitTick();
			final Vec3 off = ctx.computeOnClient(SpatialGuiTest::offRider);
			closing = Math.max(closing, off.distanceTo(last));
			last = off;
		}
		ctx.waitTicks(40);
		final Vec3 after = ctx.computeOnClient(SpatialGuiTest::offRider);
		ctx.takeScreenshot(shot + "_closed");

		final double startZ = ctx.computeOnClient(mc -> mc.player.getZ());
		input.holdKey(o -> o.keyUp);
		ctx.waitTicks(40);
		input.releaseKey(o -> o.keyUp);
		final double rodeOn = startZ - ctx.computeOnClient(mc -> mc.player.getZ());

		log("  %s: %s at speed %.3f; the camera moved %.2f from the ride camera, at most %.2f in a tick (%.2f closing); back %.3f off where it sat",
			what, screenName, speed, moved, fastest, closing, after.distanceTo(rest));
		check(what + ": Spatial GUI draws the screen", active);
		// (From first person too: it frames the screen from behind, as in third.)
		check(what + ": Spatial GUI frames it (blocks off the camera)", moved, FRAMED, 100.0);
		check(what + ": eased opening (most of the move in a tick)", fastest / Math.max(moved, 0.01), 0.0, MOST_IN_A_TICK);
		check(what + ": eased closing (most of the move in a tick)", closing / Math.max(moved, 0.01), 0.0, MOST_IN_A_TICK);
		check(what + ": the riding camera is back after (blocks off)", after.distanceTo(rest), 0.0, BACK_TO_RIDE);
		check(what + ": the horse rides on after (blocks in 2 s)", rodeOn, 3.0, 100.0);
	}

	/** A saddled horse on flat ground facing north, the rider on. */
	private void mount(final ClientGameTestContext ctx, final TestSingleplayerContext world, final int x) {
		final TestServerContext server = world.getServer();
		server.runCommand("ride @p dismount");
		server.runCommand(String.format(Locale.ROOT, "tp @p %d.5 -60 0.5 180 10", x));
		ctx.waitTicks(20);
		world.getConnection().waitForChunksRender();
		final String tag = "spatial_" + x;
		server.runCommand(String.format(Locale.ROOT, "summon %s %d.5 -60 0.5 {Tame:1b,Variant:1,Rotation:[180f,0f],NoAI:1b,%s,%s,Tags:[\"%s\"]}",
			TestHorse.TYPE, x, Versions.saddle(), Versions.attributes("movement_speed", SPEED), tag));
		for (int attempt = 0; attempt < 10 && !ctx.computeOnClient(mc -> mc.player.getVehicle() instanceof AbstractHorse); attempt++) {
			ctx.waitTicks(5);
			server.runCommand("data merge entity @e[type=" + TestHorse.TYPE + ",tag=" + tag + ",limit=1] {NoAI:0b}");
			server.runCommand("ride @p mount @e[type=" + TestHorse.TYPE + ",tag=" + tag + ",limit=1]");
		}
		ctx.waitFor(mc -> mc.player.getVehicle() instanceof AbstractHorse);
		ctx.getInput().lookAt(180.0F, 10.0F);
		ctx.waitTicks(10);
	}

	/** Where the camera is against the rider, drawn this frame. */
	private static Vec3 offRider(final Minecraft mc) {
		final float partialTicks = RideFeelTest.framePartialTicks(mc);
		final Vec3 rider = new Vec3(
			Mth.lerp(partialTicks, mc.player.xOld, mc.player.getX()),
			Mth.lerp(partialTicks, mc.player.yOld, mc.player.getY()) + mc.player.getEyeHeight(),
			Mth.lerp(partialTicks, mc.player.zOld, mc.player.getZ()));
		return mc.gameRenderer.mainCamera().position().subtract(rider);
	}

	/** Spatial GUI's classes aren't on the tests' classpath, and only this test reads them. */
	private static boolean spatialActive() {
		try {
			return (boolean) Class.forName("org.tastytrash.spatialGUI.api.SpatialGUIAPI").getMethod("isActive").invoke(null);
		} catch (final ReflectiveOperationException e) {
			throw new AssertionError("Spatial GUI's API moved", e);
		}
	}

	@SuppressWarnings("unchecked")
	private static void addHorseScreen() {
		try {
			final Class<?> manager = Class.forName("org.tastytrash.spatialGUI.config.ConfigManager");
			final Object config = manager.getMethod("config").invoke(null);
			final List<String> screens = (List<String>) config.getClass().getField("enabledScreens").get(config);
			final List<String> withHorse = new ArrayList<>(screens);
			withHorse.add("HorseInventoryScreen");
			withHorse.add("net.minecraft.client.gui.screens.inventory.HorseInventoryScreen");
			config.getClass().getField("enabledScreens").set(config, withHorse);
			manager.getMethod("clearCache").invoke(null);
		} catch (final ReflectiveOperationException e) {
			throw new AssertionError("Spatial GUI's settings moved", e);
		}
	}

	private void section(final String name) {
		log("== %s", name);
	}

	private void check(final String name, final boolean ok) {
		if (!ok) {
			this.failures++;
		}
		log("  %s  %s", ok ? "PASS" : "FAIL", name);
	}

	private void check(final String name, final double value, final double min, final double max) {
		final boolean ok = value >= min && value <= max;
		if (!ok) {
			this.failures++;
		}
		log("  %s  %s = %.3f  (target %.3f..%.3f)", ok ? "PASS" : "FAIL", name, value, min, max);
	}

	private void log(final String format, final Object... args) {
		final String line = String.format(Locale.ROOT, format, args);
		this.report.add(line);
		System.out.println("[spatialgui-test] " + line);
	}

	private void writeReport() {
		final Path file = TestEnv.gameDir().resolve("horsingaround-spatialgui-report.txt");
		try {
			Files.write(file, this.report);
		} catch (final IOException e) {
			throw new RuntimeException("Could not write " + file, e);
		}
	}
}
