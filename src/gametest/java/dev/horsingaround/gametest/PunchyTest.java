package dev.horsingaround.gametest;

import com.mojang.blaze3d.platform.NativeImage;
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
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/**
 * PROBE (measurement, not yet the test): first-person hands and view while riding, with or without Punchy!. The rider looks
 * up at a clear sky, so every pixel that isn't sky is a hand or what it holds.
 */
public final class PunchyTest implements ClientGameTest {
	private static final String SPEED_ATTRIBUTE = "0.225d";
	private final List<String> report = new ArrayList<>();
	private final List<String> series = new ArrayList<>();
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
			server.runCommand("gamerule spawn_mobs false");
			world.getConnection().waitForChunksRender();
			ctx.runOnClient(mc -> {
				mc.options.chatVisibility().set(ChatVisiblity.HIDDEN);
				mc.options.cloudStatus().set(CloudStatus.OFF);
			});
			log("punchy loaded: %s", TestEnv.modLoaded("punchy"));

			section("On foot (what the hands do by themselves)");
			onFoot(ctx, world, "foot stand", "air", false, false);
			onFoot(ctx, world, "foot walk", "air", true, false);
			onFoot(ctx, world, "foot sprint", "air", true, true);

			for (final String item : new String[] {"air", "iron_sword"}) {
				section("Riding, holding " + item);
				ride(ctx, world, "stand " + item, item, -1, "none");
				ride(ctx, world, "walk " + item, item, 0, "none");
				ride(ctx, world, "trot " + item, item, 1, "none");
				ride(ctx, world, "gallop " + item, item, 3, "none");
			}
			section("Riding with this mod's hand bob off (what is left is the other mod's)");
			ctx.runOnClient(mc -> {
				HorseConfig.get().handBob = 0.0F;
				HorseConfig.apply();
			});
			ride(ctx, world, "nobob trot air", "air", 1, "none");
			ride(ctx, world, "nobob gallop air", "air", 3, "none");
			ctx.runOnClient(mc -> {
				HorseConfig.get().handBob = 1.0F;
				HorseConfig.apply();
			});

			section("Getting on (the first ticks in the saddle)");
			mount(ctx, world, 40 * this.lanes++, "air", false);
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			measure(ctx, "mounting", 40, "none");

			section("From the saddle");
			ride(ctx, world, "gallop jump", "air", 3, "jump");
			ride(ctx, world, "gallop swing", "iron_sword", 3, "swing");
			ride(ctx, world, "gallop bow", "bow", 3, "bow");
			ride(ctx, world, "gallop eat", "golden_apple", 3, "eat");
			ride(ctx, world, "stand swing", "iron_sword", -1, "swing");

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

	private void onFoot(final ClientGameTestContext ctx, final TestSingleplayerContext world, final String name, final String item, final boolean walk, final boolean sprint) {
		final TestServerContext server = world.getServer();
		final TestInput input = ctx.getInput();
		final int z = 40 * this.lanes++;
		server.runCommand("ride @p dismount");
		server.runCommand(String.format(Locale.ROOT, "tp @p 0.5 -60 %d.5 90 -45", z));
		server.runCommand("gamemode survival @p");
		server.runCommand("item replace entity @p weapon.mainhand with minecraft:" + item);
		ctx.waitTicks(20);
		world.getConnection().waitForChunksRender();
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		input.lookAt(90.0F, -45.0F);
		if (walk) {
			input.holdKey(o -> o.keyUp);
		}
		if (sprint) {
			input.holdKey(o -> o.keySprint);
		}
		ctx.waitTicks(30);
		measure(ctx, name, 50, "none");
		input.releaseKey(o -> o.keyUp);
		input.releaseKey(o -> o.keySprint);
		server.runCommand("gamemode creative @p");
		ctx.waitTicks(10);
	}

	/** {@code spurs}: -1 stands, 0 walks, 1 trots, 3 gallops. */
	private void ride(final ClientGameTestContext ctx, final TestSingleplayerContext world, final String name, final String item, final int spurs, final String action) {
		final TestInput input = ctx.getInput();
		mount(ctx, world, 40 * this.lanes++, item, true);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		ctx.waitTicks(40);
		if (spurs >= 0) {
			input.holdKey(o -> o.keyUp);
			ctx.waitTicks(2);
			for (int i = 0; i < spurs; i++) {
				input.pressKey(o -> o.keySprint);
				ctx.waitTicks(4);
			}
			ctx.waitTicks(50);
		}
		measure(ctx, name, 50, action);
		input.releaseKey(o -> o.keyUp);
		input.releaseKey(o -> o.keyUse);
		ctx.waitTicks(5);
	}

	/** Samples every tick: the hands on screen, and the view against where this mod alone would put it. */
	private void measure(final ClientGameTestContext ctx, final String name, final int ticks, final String action) {
		final TestInput input = ctx.getInput();
		final String file = "horsingaround_punchy_" + name.replace(' ', '_');
		final double[][] rows = new double[ticks][];
		boolean used = false;
		boolean swung = false;
		boolean arrow = false;
		for (int tick = 0; tick < ticks; tick++) {
			if (tick == 10) {
				switch (action) {
					case "jump" -> input.pressKey(o -> o.keyJump);
					case "swing" -> input.pressKey(o -> o.keyAttack);
					case "bow", "eat" -> input.holdKey(o -> o.keyUse);
					default -> {
					}
				}
			}
			if (tick == 35 && "bow".equals(action)) {
				input.releaseKey(o -> o.keyUse);
			}
			// (Never idle: this mod eases an idle rider's look back to the riding pitch at a trot and faster.)
			input.lookAt(90.0F, -45.0F + (tick & 1) * 0.05F);
			ctx.waitTick();
			arrow |= "bow".equals(action) && tick > 35 && ctx.computeOnClient(PunchyTest::arrowInFlight);
			// {view up off its place, view sideways/along off its place, view turned (degrees), saddle lift, speed, using, swinging}
			final double[] view = ctx.computeOnClient(PunchyTest::view);
			used |= view[5] > 0.0;
			swung |= view[6] > 0.0;
			final boolean keep = tick < 32 && tick % 2 == 0;
			final Path shot = ctx.takeScreenshot(file + "_" + tick);
			// {right: top, centre x, centre y, share; left: top, centre x, centre y, share}
			final double[] hands = hands(shot);
			if (!keep) {
				try {
					Files.deleteIfExists(shot);
				} catch (final IOException e) {
					throw new RuntimeException(e);
				}
			}
			rows[tick] = new double[] {hands[0], hands[1], hands[2], hands[3], hands[4], hands[5], hands[6], hands[7], view[0], view[1], view[2], view[3], view[4], view[5], view[6]};
			this.series.add(String.format(Locale.ROOT, "%s,%d,%.2f,%.2f,%.2f,%.4f,%.2f,%.2f,%.2f,%.4f,%.4f,%.4f,%.3f,%.4f,%.3f,%.0f,%.0f", name, tick,
				hands[0], hands[1], hands[2], hands[3], hands[4], hands[5], hands[6], hands[7], view[0], view[1], view[2], view[3], view[4], view[5], view[6]));
		}
		log("  %s: right hand top %s px, centre x %s, share %s; left hand share %s", name, range(rows, 0), range(rows, 1), range(rows, 3), range(rows, 7));
		log("  %s: view up off its place %s blocks, across %s, turned %s degrees; saddle lift %s; speed %s", name, range(rows, 8), range(rows, 9), range(rows, 10), range(rows, 11), range(rows, 12));
		if ("swing".equals(action)) {
			check(name + ": the sword swung", swung);
		}
		if ("bow".equals(action) || "eat".equals(action)) {
			check(name + ": the item was used", used);
		}
		if ("bow".equals(action)) {
			check(name + ": an arrow flew", arrow);
		}
	}

	private static boolean arrowInFlight(final Minecraft mc) {
		for (final net.minecraft.world.entity.Entity e : mc.level.entitiesForRendering()) {
			if (e instanceof AbstractArrow) {
				return true;
			}
		}
		return false;
	}

	private static String range(final double[][] rows, final int column) {
		double min = Double.MAX_VALUE;
		double max = -Double.MAX_VALUE;
		double sum = 0.0;
		for (final double[] row : rows) {
			min = Math.min(min, row[column]);
			max = Math.max(max, row[column]);
			sum += row[column];
		}
		return String.format(Locale.ROOT, "%.3f..%.3f (mean %.3f, swing %.3f)", min, max, sum / rows.length, max - min);
	}

	private static double[] view(final Minecraft mc) {
		final float partialTicks = RideFeelTest.framePartialTicks(mc);
		final Camera camera = mc.gameRenderer.mainCamera();
		final RideState ride = RideStateHolder.managedRide(mc.player.getVehicle());
		final Vec3 eye = mc.player.getEyePosition(partialTicks);
		final Vec3 at = camera.position();
		final double lift = ride == null ? 0.0 : ride.heightOffset(partialTicks) + RideCamera.frameLift() * RideTuning.FP_BOUNCE_SCALE;
		final double up = at.y - eye.y - lift;
		final double across = Math.hypot(at.x - eye.x, at.z - eye.z);
		final Quaternionf plain = new Quaternionf().rotationYXZ(Mth.PI - camera.yRot() * Mth.DEG_TO_RAD, -camera.xRot() * Mth.DEG_TO_RAD, 0.0F);
		final Quaternionf drawn = camera.rotation();
		final double dot = Math.min(1.0, Math.abs(plain.x * drawn.x + plain.y * drawn.y + plain.z * drawn.z + plain.w * drawn.w));
		final double turned = Math.toDegrees(2.0 * Math.acos(dot));
		final double speed = mc.player.getVehicle() == null ? mc.player.getDeltaMovement().horizontalDistance() : ride == null ? -1.0 : ride.speed;
		return new double[] {up, across, turned, RideCamera.frameLift(), speed, mc.player.isUsingItem() ? 1.0 : 0.0, mc.player.isSwinging() ? 1.0 : 0.0};
	}

	/** What isn't sky in each half of a screenshot, the hotbar's part of the screen left out. */
	private static double[] hands(final Path shot) {
		try (InputStream in = Files.newInputStream(shot); NativeImage image = NativeImage.read(in)) {
			final int w = image.getWidth();
			final int h = image.getHeight();
			final double[] out = new double[8];
			for (int side = 0; side < 2; side++) {
				final int from = side == 0 ? w / 2 : 0;
				final int to = side == 0 ? w : w / 2;
				long count = 0;
				long sumX = 0;
				long sumY = 0;
				int top = h;
				for (int y = 0; y < h; y++) {
					for (int x = from; x < to; x++) {
						// (The hotbar, hearts and bars; the crosshair.)
						if (y > h * 0.68 && x > w * 0.26 && x < w * 0.74 || Math.abs(x - w / 2) < 14 && Math.abs(y - h / 2) < 14) {
							continue;
						}
						final int argb = image.getPixel(x, y);
						final int r = argb >> 16 & 0xFF;
						final int b = argb & 0xFF;
						if (b - r > 50 && b > 140) {
							continue;
						}
						count++;
						sumX += x;
						sumY += y;
						top = Math.min(top, y);
					}
				}
				final int o = side * 4;
				out[o] = top;
				out[o + 1] = count == 0 ? 0.0 : (double) sumX / count;
				out[o + 2] = count == 0 ? 0.0 : (double) sumY / count;
				out[o + 3] = (double) count / ((long) w * h);
			}
			return out;
		} catch (final IOException e) {
			throw new RuntimeException("Could not read " + shot, e);
		}
	}

	/** A horse saddled on flat ground with the rider on, heading west and looking up. */
	private void mount(final ClientGameTestContext ctx, final TestSingleplayerContext world, final int z, final String item, final boolean settle) {
		final TestServerContext server = world.getServer();
		server.runCommand("ride @p dismount");
		server.runCommand(String.format(Locale.ROOT, "tp @p 0.5 -60 %d.5 90 -45", z));
		server.runCommand("item replace entity @p weapon.mainhand with minecraft:" + item);
		ctx.waitTicks(20);
		world.getConnection().waitForChunksRender();
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		final String tag = "punchy_" + z;
		server.runCommand(String.format(Locale.ROOT, "summon " + TestHorse.TYPE + " 0.5 -60 %d.5 {Tame:1b,Variant:1,Rotation:[90f,0f],NoAI:1b,"
			+ "equipment:{saddle:{id:\"minecraft:saddle\",count:1}},attributes:[{id:\"minecraft:movement_speed\",base:%s}],Tags:[\"%s\"]}", z, SPEED_ATTRIBUTE, tag));
		for (int attempt = 0; attempt < 10 && !ctx.computeOnClient(mc -> mc.player.getVehicle() instanceof AbstractHorse); attempt++) {
			ctx.waitTicks(5);
			server.runCommand("data merge entity @e[type=" + TestHorse.TYPE + ",tag=" + tag + ",limit=1] {NoAI:0b}");
			server.runCommand("ride @p mount @e[type=" + TestHorse.TYPE + ",tag=" + tag + ",limit=1]");
		}
		ctx.waitFor(mc -> mc.player.getVehicle() instanceof AbstractHorse);
		ctx.getInput().lookAt(90.0F, -45.0F);
		if (settle) {
			ctx.waitTicks(10);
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

	private void log(final String format, final Object... args) {
		final String line = String.format(Locale.ROOT, format, args);
		this.report.add(line);
		System.out.println("[punchy-test] " + line);
	}

	private void writeReport() {
		try {
			Files.write(TestEnv.gameDir().resolve("horsingaround-punchy-report.txt"), this.report);
			Files.write(TestEnv.gameDir().resolve("horsingaround-punchy-series.csv"), this.series);
		} catch (final IOException e) {
			throw new RuntimeException("Could not write the punchy report", e);
		}
	}
}
