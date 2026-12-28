package dev.horsingaround.gametest;

import dev.horsingaround.client.RideCamera;
import dev.horsingaround.gametest.harness.ClientGameTest;
import dev.horsingaround.gametest.harness.TestInput;
import dev.horsingaround.gametest.harness.context.ClientGameTestContext;
import dev.horsingaround.gametest.harness.context.TestServerContext;
import dev.horsingaround.gametest.harness.context.TestSingleplayerContext;
import dev.horsingaround.ride.HorseConfig;
import dev.horsingaround.ride.RideState;
import dev.horsingaround.ride.RideStateHolder;
import dev.horsingaround.ride.RideTuning;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;
import net.minecraft.client.CameraType;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/**
 * First person on horseback with Punchy!, which draws the player's arms itself and animates them and the view. The two have
 * to share the screen: the view stays where this mod puts it, its arms are drawn with this mod's hand bob riding on them and
 * not doubling them, and swinging, shooting and eating work from the saddle. Runs in the punchy compat pack (26.3) and with
 * -Ppunchy -Ptests=punchy elsewhere.
 *
 * <p>Its licence forbids reading its code, so all of this is measured from outside: the rider looks up at a clear sky, where
 * every pixel that isn't sky is an arm or what it holds.
 */
public final class PunchyTest implements ClientGameTest {
	private static final double SPEED = 0.225;
	/** The view against where this mod alone puts it (blocks; it measured within 0.002, and 0.005 in a jump). */
	private static final double VIEW_OFF = 0.02;
	/** The view against the rider's look (degrees; it measured 0.08, the angles' own rounding). */
	private static final double VIEW_TURNED = 0.5;
	/** Punchy!'s tilt on getting on (30 degrees, the same on a camel, which this mod leaves alone) is over by now (ticks; it measured 18). */
	private static final int SETTLED = 40;
	/**
	 * Its arms travel as far with this mod's hand bob as without (the spread of their height on screen, on over off; it measured
	 * 0.98 to 1.01). The bob reaches them at four fifths of what it does to vanilla's hand, a twentieth more travel at a gallop:
	 * a bob as big as their own motion would make this 1.4.
	 */
	private static final double BOB_ON_ITS_ARMS = 1.15;

	private final List<String> report = new ArrayList<>();
	private int failures;
	private int lanes;

	@Override
	public void runTest(final ClientGameTestContext ctx) {
		if (!System.getProperty("horsingaround.tests", "").contains("punchy")) {
			return;
		}
		TestPacks.enable(ctx);
		boolean completed = false;
		try (LogWatch watch = LogWatch.begin();
			TestSingleplayerContext world = ctx.worldBuilder()
				.adjustSettings(settings -> settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE))
				.create()) {
			final TestServerContext server = world.getServer();
			// (The sun in the east, behind a rider heading west: nothing in the sky they look up at.)
			server.runCommand("time set 3000");
			server.runCommand("weather clear");
			server.runCommand(Versions.rule("spawn_mobs") + " false");
			world.getConnection().waitForChunksRender();
			ctx.runOnClient(mc -> {
				mc.options.chatVisibility().set(ChatVisiblity.HIDDEN);
				mc.options.cloudStatus().set(CloudStatus.OFF);
			});
			check("Punchy! is loaded", TestEnv.modLoaded("punchy"));

			section("Getting on");
			mount(ctx, world, "air", false);
			final Lane on = measure(ctx, "getting on", 60, false, "none");
			check("getting on: the view is level again (ticks)", on.settled, 0.0, SETTLED);

			section("The view and the arms at each gait");
			ride(ctx, world, "standing", "air", -1, false, "none");
			ride(ctx, world, "walk", "air", 0, true, "none");
			ride(ctx, world, "trot", "air", 1, true, "none");
			final Lane gallop = ride(ctx, world, "gallop", "air", 3, true, "none");
			ctx.runOnClient(mc -> {
				HorseConfig.get().handBob = 0.0F;
				HorseConfig.apply();
			});
			final Lane plain = ride(ctx, world, "gallop, this mod's hand bob off", "air", 3, true, "none");
			ctx.runOnClient(mc -> {
				HorseConfig.get().handBob = 1.0F;
				HorseConfig.apply();
			});
			log("  the arms' height on screen spreads %.4f of it at a gallop, %.4f with this mod's hand bob off", gallop.armSpread, plain.armSpread);
			check("gallop: this mod's hand bob doesn't double its arms' own motion (travel, on over off)", gallop.armSpread / Math.max(plain.armSpread, 1.0E-4), 0.0, BOB_ON_ITS_ARMS);

			section("From the saddle, at a gallop");
			ride(ctx, world, "jump", "air", 3, false, "jump");
			final Lane swing = ride(ctx, world, "sword", "iron_sword", 3, false, "swing");
			check("sword: it swings", swing.swung);
			final Lane bow = ride(ctx, world, "bow", "bow", 3, false, "bow");
			check("bow: it draws", bow.used);
			check("bow: an arrow flies", bow.arrow);
			final Lane eat = ride(ctx, world, "food", "golden_apple", 3, false, "eat");
			check("food: it is eaten", eat.used);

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
		TestSummary.failed(this.failures, "horsingaround-punchy-report.txt");
	}

	/** What a lane saw. */
	private static final class Lane {
		/** The first tick from which the view stayed level. */
		int settled;
		/** How far the right arm's height on screen spreads (standard deviation, as a share of the screen's height). */
		double armSpread;
		boolean swung;
		boolean used;
		boolean arrow;
	}

	/** {@code spurs}: -1 stands, 0 walks, 1 trots, 3 gallops. */
	private Lane ride(
		final ClientGameTestContext ctx, final TestSingleplayerContext world, final String name, final String item, final int spurs, final boolean arms, final String action
	) {
		final TestInput input = ctx.getInput();
		mount(ctx, world, item, true);
		if (spurs >= 0) {
			input.holdKey(o -> o.keyUp);
			ctx.waitTicks(2);
			for (int i = 0; i < spurs; i++) {
				input.pressKey(o -> o.keySprint);
				ctx.waitTicks(4);
			}
			for (int tick = 0; tick < 50; tick++) {
				look(input, tick);
				ctx.waitTick();
			}
		}
		final Lane lane = measure(ctx, name, 40, arms, action);
		input.releaseKey(o -> o.keyUp);
		input.releaseKey(o -> o.keyUse);
		ctx.waitTicks(5);
		return lane;
	}

	/** Up at the sky, and never still: this mod eases an idle rider's look back to the riding pitch at a trot and faster. */
	private static void look(final TestInput input, final int tick) {
		input.lookAt(90.0F, -45.0F + (tick & 1) * 0.05F);
	}

	/** Samples the view every tick against where this mod alone would put it and, with {@code arms}, the arms on screen. */
	private Lane measure(final ClientGameTestContext ctx, final String name, final int samples, final boolean arms, final String action) {
		final TestInput input = ctx.getInput();
		final String file = "horsingaround_punchy_" + name.replaceAll("[ ,']+", "_");
		final Lane lane = new Lane();
		final boolean gettingOn = "getting on".equals(name);
		double up = 0.0;
		double across = 0.0;
		double turned = 0.0;
		double leftArm = 0.0;
		double rightArm = 0.0;
		final double[] heights = new double[samples];
		for (int sample = 0; sample < samples; sample++) {
			if (sample == 5) {
				switch (action) {
					case "jump" -> input.pressKey(o -> o.keyJump);
					case "swing" -> input.pressKey(o -> o.keyAttack);
					case "bow", "eat" -> input.holdKey(o -> o.keyUse);
					default -> {
					}
				}
			}
			if (sample == 30 && "bow".equals(action)) {
				input.releaseKey(o -> o.keyUse);
			}
			look(input, sample);
			ctx.waitTick();
			// {up, across, turned}
			final double[] view = ctx.computeOnClient(PunchyTest::view);
			//? if >=26.3 {
			lane.swung |= ctx.computeOnClient(mc -> mc.player.isSwinging());
			//?} else
			/*lane.swung |= ctx.computeOnClient(mc -> mc.player.getAttackAnim(1.0F) > 0.0F);*/
			lane.used |= ctx.computeOnClient(mc -> mc.player.isUsingItem());
			lane.arrow |= "bow".equals(action) && sample > 30 && ctx.computeOnClient(PunchyTest::arrowInFlight);
			if (gettingOn) {
				if (view[2] > VIEW_TURNED) {
					lane.settled = sample + 1;
				}
			} else {
				up = Math.max(up, Math.abs(view[0]));
				across = Math.max(across, view[1]);
				turned = Math.max(turned, view[2]);
			}
			if (arms || sample == 10 || sample == 20) {
				final Path shot = ctx.takeScreenshot(file + "_" + sample);
				if (arms) {
					// {right: share, height; left: share}
					final double[] seen = arms(shot);
					rightArm = Math.max(rightArm, seen[0]);
					heights[sample] = seen[1];
					leftArm = Math.max(leftArm, seen[2]);
					if (sample % 10 != 0) {
						try {
							Files.deleteIfExists(shot);
						} catch (final IOException e) {
							throw new RuntimeException(e);
						}
					}
				}
			}
		}
		if (!gettingOn) {
			check(name + ": the view is where this mod puts it (blocks off, up)", up, 0.0, VIEW_OFF);
			check(name + ": the view is where this mod puts it (blocks off, across)", across, 0.0, VIEW_OFF);
			check(name + ": the view looks where the rider does (degrees off)", turned, 0.0, VIEW_TURNED);
		}
		if (arms) {
			double mean = 0.0;
			for (final double height : heights) {
				mean += height / samples;
			}
			double spread = 0.0;
			for (final double height : heights) {
				spread += (height - mean) * (height - mean) / samples;
			}
			lane.armSpread = Math.sqrt(spread);
			check(name + ": its right arm is drawn (most of the screen it fills)", rightArm, 0.005, 0.3);
			check(name + ": its left arm is drawn, on the reins (most of the screen it fills)", leftArm, 0.005, 0.3);
		}
		return lane;
	}

	private static boolean arrowInFlight(final Minecraft mc) {
		for (final net.minecraft.world.entity.Entity e : mc.level.entitiesForRendering()) {
			if (e.getType().getDescriptionId().endsWith(".arrow")) {
				return true;
			}
		}
		return false;
	}

	/** {how far the view is above where this mod alone puts it, how far across, how far it is turned off the look (degrees)}. */
	private static double[] view(final Minecraft mc) {
		final Vec3 at = mc.gameRenderer.mainCamera().position();
		final float partialTicks = drawnAt(mc, at);
		final RideState ride = RideStateHolder.managedRide(mc.player.getVehicle());
		final Vec3 eye = mc.player.getEyePosition(partialTicks);
		final double lift = ride == null ? 0.0 : ride.heightOffset(partialTicks) + RideCamera.frameLift() * RideTuning.FP_BOUNCE_SCALE;
		//? if >=1.21.11 {
		final float yaw = mc.gameRenderer.mainCamera().yRot();
		final float pitch = mc.gameRenderer.mainCamera().xRot();
		//?} else {
		/*final float yaw = mc.gameRenderer.mainCamera().getYRot();
		final float pitch = mc.gameRenderer.mainCamera().getXRot();
		*///?}
		// (The camera's rotation as its own angles make it: anything more was turned onto it after.)
		//? if >=1.20.5 {
		final Quaternionf plain = new Quaternionf().rotationYXZ(Mth.PI - yaw * Mth.DEG_TO_RAD, -pitch * Mth.DEG_TO_RAD, 0.0F);
		//?} else
		/*final Quaternionf plain = new Quaternionf().rotationYXZ(-yaw * Mth.DEG_TO_RAD, pitch * Mth.DEG_TO_RAD, 0.0F);*/
		final Quaternionf drawn = mc.gameRenderer.mainCamera().rotation();
		final double dot = Math.min(1.0, Math.abs(plain.x * drawn.x + plain.y * drawn.y + plain.z * drawn.z + plain.w * drawn.w));
		return new double[] {at.y - eye.y - lift, Math.hypot(at.x - eye.x, at.z - eye.z), Math.toDegrees(2.0 * Math.acos(dot))};
	}

	/**
	 * The partial tick the last frame was drawn at. Where the camera doesn't keep it (off the frame clock the game's own has
	 * moved on by the time a test reads it), it is read off how far along this tick's travel the view is.
	 */
	private static float drawnAt(final Minecraft mc, final Vec3 at) {
		//? if >=26.3 {
		return RideFeelTest.framePartialTicks(mc);
		//?} elif >=26.1 {
		/*return alongTravel(mc, at);
		*///?} elif >=1.20.3 {
		/*return RideFeelTest.framePartialTicks(mc);
		*///?} else
		/*return alongTravel(mc, at);*/
	}

	private static float alongTravel(final Minecraft mc, final Vec3 at) {
		final double dx = mc.player.getX() - mc.player.xo;
		final double dz = mc.player.getZ() - mc.player.zo;
		final double travel = dx * dx + dz * dz;
		if (travel < 1.0E-8) {
			return RideFeelTest.framePartialTicks(mc);
		}
		return (float) Mth.clamp(((at.x - mc.player.xo) * dx + (at.z - mc.player.zo) * dz) / travel, 0.0, 1.0);
	}

	/**
	 * What isn't sky in a screenshot, leaving out the hotbar's part of the screen and the crosshair: {the right half's share of
	 * the screen, its height on screen (0 the top, 1 the bottom), the left half's share}.
	 */
	private static double[] arms(final Path shot) {
		final BufferedImage image;
		try {
			image = ImageIO.read(shot.toFile());
		} catch (final IOException e) {
			throw new RuntimeException("Could not read " + shot, e);
		}
		final int w = image.getWidth();
		final int h = image.getHeight();
		final long[] count = new long[2];
		long rightY = 0;
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				if (y > h * 0.68 && x > w * 0.26 && x < w * 0.74 || Math.abs(x - w / 2) < 14 && Math.abs(y - h / 2) < 14) {
					continue;
				}
				final int argb = image.getRGB(x, y);
				final int r = argb >> 16 & 0xFF;
				final int b = argb & 0xFF;
				if (b - r > 50 && b > 140) {
					continue;
				}
				if (x >= w / 2) {
					count[0]++;
					rightY += y;
				} else {
					count[1]++;
				}
			}
		}
		final double pixels = (double) w * h;
		return new double[] {count[0] / pixels, count[0] == 0 ? 1.0 : (double) rightY / count[0] / h, count[1] / pixels};
	}

	/** A horse saddled on flat ground with the rider on in first person, heading west and looking up. */
	private void mount(final ClientGameTestContext ctx, final TestSingleplayerContext world, final String item, final boolean settle) {
		final TestServerContext server = world.getServer();
		final int z = 40 * this.lanes++;
		server.runCommand("ride @p dismount");
		server.runCommand(String.format(Locale.ROOT, "tp @p 0.5 -60 %d.5 90 -45", z));
		server.runCommand("item replace entity @p weapon.mainhand with minecraft:" + item);
		ctx.waitTicks(20);
		world.getConnection().waitForChunksRender();
		final String tag = "punchy_" + z;
		server.runCommand(String.format(Locale.ROOT, "summon %s 0.5 -60 %d.5 {Tame:1b,Variant:1,Rotation:[90f,0f],NoAI:1b,%s,%s,Tags:[\"%s\"]}",
			TestHorse.TYPE, z, Versions.saddle(), Versions.attributes("movement_speed", SPEED), tag));
		for (int attempt = 0; attempt < 10 && !ctx.computeOnClient(mc -> mc.player.getVehicle() instanceof AbstractHorse); attempt++) {
			ctx.waitTicks(5);
			server.runCommand("data merge entity @e[type=" + TestHorse.TYPE + ",tag=" + tag + ",limit=1] {NoAI:0b}");
			server.runCommand("ride @p mount @e[type=" + TestHorse.TYPE + ",tag=" + tag + ",limit=1]");
		}
		ctx.waitFor(mc -> mc.player.getVehicle() instanceof AbstractHorse);
		// (After getting on: this mod's view on mounting is its third-person one.)
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		ctx.getInput().lookAt(90.0F, -45.0F);
		if (settle) {
			ctx.waitTicks(SETTLED + 10);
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
		System.out.println("[punchy-test] " + line);
	}

	private void writeReport() {
		final Path file = TestEnv.gameDir().resolve("horsingaround-punchy-report.txt");
		try {
			Files.write(file, this.report);
		} catch (final IOException e) {
			throw new RuntimeException("Could not write " + file, e);
		}
	}
}
