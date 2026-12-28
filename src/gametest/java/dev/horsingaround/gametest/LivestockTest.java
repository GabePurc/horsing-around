package dev.horsingaround.gametest;

import com.dragn0007.dragnlivestock.client.event.LivestockOverhaulClientEvent;
import com.dragn0007.dragnlivestock.entities.util.AbstractOMount;
import com.dragn0007.dragnlivestock.util.LivestockOverhaulClientConfig;
import com.mojang.blaze3d.platform.InputConstants;
import dev.horsingaround.HorsingAround;
import dev.horsingaround.Platform;
import dev.horsingaround.gametest.harness.ClientGameTest;
import dev.horsingaround.gametest.harness.TestInput;
import dev.horsingaround.gametest.harness.context.ClientGameTestContext;
import dev.horsingaround.gametest.harness.context.TestDedicatedServerConnection;
import dev.horsingaround.gametest.harness.context.TestDedicatedServerContext;
import dev.horsingaround.gametest.harness.context.TestServerContext;
import dev.horsingaround.gametest.harness.context.TestSingleplayerContext;
import dev.horsingaround.gametest.harness.screenshot.TestScreenshotOptions;
import dev.horsingaround.net.ServerRules;
import dev.horsingaround.ride.HorseConfig;
import dev.horsingaround.ride.LivestockCompat;
import dev.horsingaround.ride.RideState;
import dev.horsingaround.ride.RideStateHolder;
import dev.horsingaround.ride.RideTuning;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
//? if >=1.20.5 {
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.animation.AnimationController;
//?} else {
/*import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.core.animation.AnimationController;
*///?}

/**
 * DragN's Livestock Overhaul (issue 201): each of its mounts ridden (its horses, donkeys, mules and unicorns by this mod,
 * the rest by its own riding), the switch to its riding for all of them, its breeds' endurance, its models' legs on a step, its emotes,
 * its unicorns on lava and off a height, two riders on a draft horse, its screen from the saddle, vanilla's horses turning
 * into its own, a cart it draws, and a dedicated server. In runCompatLivestock on the builds it ships for (Forge 1.20.1,
 * NeoForge 1.21.1), or with -Plivestock -Ptests=livestock. (livestockRide runs the ride tests on its horse.)
 */
public final class LivestockTest implements ClientGameTest {
	private static final int GROUND = -60;
	private static final String MOD = "dragnlivestock:";
	private static final int LEFT_CTRL = 341;
	private static final int LEFT_ALT = 342;

	private final List<String> report = new ArrayList<>();
	private int failures;
	private int lane;

	private static final boolean OLD_ATTRIBUTES =
		//? if >=1.20.5 {
		false;
		//?} else {
		/*true;
		*///?}

	private record Mount(String name, String id, String data) {
		/** Whether this mod rides it. */
		boolean ours() {
			return this.id.equals("o_horse") || this.id.equals("unicorn") || this.id.equals("o_donkey") || this.id.equals("o_mule");
		}
	}

	// (Not its farm goat, which takes no player as a rider.)
	private static final List<Mount> MOUNTS = List.of(
		new Mount("mustang", "o_horse", "Breed:0,"),
		new Mount("shire", "o_horse", "Breed:12,"),
		new Mount("shetland", "o_horse", "Breed:19,"),
		new Mount("thoroughbred", "o_horse", "Breed:4,"),
		new Mount("undead", "o_horse", "Breed:0,Undead:1b,"),
		new Mount("unicorn", "unicorn", ""),
		new Mount("donkey", "o_donkey", ""),
		new Mount("mule", "o_mule", ""),
		new Mount("camel", "o_camel", ""),
		new Mount("caribou", "caribou", ""),
		new Mount("cow", "o_cow", ""),
		new Mount("ox", "o_cow", "Breed:10,"),
		new Mount("mooshroom", "o_mooshroom", ""),
		new Mount("moobloom", "moobloom", ""),
		new Mount("goat", "o_goat", ""),
		new Mount("llama", "o_llama", "")
	);


	/** The shapes to try: all, or those the sections name (-PcompatSections=hills,shetland,welsh). */
	private static List<Mount> shapes() {
		final List<Mount> named = System.getProperty("horsingaround.sections", "").isEmpty() ? List.of() : SHAPES.stream().filter(mount -> part(mount.name.replace(' ', '_'))).toList();
		return named.isEmpty() ? SHAPES : named;
	}

	/** One of each shape of model this mod rides: small, light, heavy, tall, each kind of mule. */
	private static final List<Mount> SHAPES = List.of(
		new Mount("mustang", "o_horse", "Breed:0,"), new Mount("shire", "o_horse", "Breed:12,"), new Mount("percheron", "o_horse", "Breed:14,"),
		new Mount("shetland", "o_horse", "Breed:19,"), new Mount("welsh", "o_horse", "Breed:15,"), new Mount("thoroughbred", "o_horse", "Breed:4,"),
		new Mount("undead", "o_horse", "Breed:0,Undead:1b,"), new Mount("unicorn", "unicorn", ""), new Mount("donkey", "o_donkey", ""),
		new Mount("mule", "o_mule", "Breed:0,"), new Mount("mini mule", "o_mule", "Breed:1,"), new Mount("draft mule", "o_mule", "Breed:2,")
	);

	@Override
	public void runTest(final ClientGameTestContext ctx) {
		if (!System.getProperty("horsingaround.tests", "").contains("livestock")) {
			return;
		}
		boolean completed = false;
		if (part("server")) {
			onServer(ctx);
		}
		try (LogWatch watch = LogWatch.begin();
			TestSingleplayerContext world = ctx.worldBuilder()
				.adjustSettings(settings -> settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE))
				.create()) {
			final TestServerContext server = world.getServer();
			server.runCommand("time set noon");
			server.runCommand(Versions.rule("spawn_mobs") + " false");
			world.getConnection().waitForChunksRender();
			final Map<String, Runnable> parts = new LinkedHashMap<>();
			parts.put("mounts", () -> MOUNTS.forEach(mount -> look(ctx, world, mount)));
			parts.put("switch", () -> itsRiding(ctx, world));
			parts.put("taming", () -> taming(ctx, world));
			parts.put("endurance", () -> endurance(ctx, world));
			parts.put("hud", () -> hud(ctx, world));
			parts.put("stats", () -> stats(ctx, world));
			parts.put("legs", () -> legs(ctx, world));
			parts.put("hills", () -> hills(ctx, world));
			parts.put("breeds", () -> breeds(ctx, world));
			parts.put("emotes", () -> emotes(ctx, world));
			parts.put("unicorns", () -> unicorns(ctx, world));
			parts.put("riders", () -> twoRiders(ctx, world));
			parts.put("replaced", () -> replaced(ctx, world));
			parts.put("cart", () -> cart(ctx, world));
			parts.forEach((name, part) -> {
				if (part(name)) {
					part.run();
				}
			});
			problems(watch);
			completed = true;
		} finally {
			if (!completed) {
				this.failures++;
				log("INCOMPLETE: the run stopped early (see the log for the exception)");
			}
			writeReport();
		}
		TestSummary.failed(this.failures, "horsingaround-livestock-report.txt");
	}

	/** Whether this part runs (-PcompatSections=taming,hills runs only those). */
	private static boolean part(final String name) {
		final String sections = System.getProperty("horsingaround.sections", "");
		return sections.isEmpty() || Arrays.asList(sections.split(",")).contains(name);
	}

	private void look(final ClientGameTestContext ctx, final TestSingleplayerContext world, final Mount mount) {
		log("== %s", mount.name);
		final TestServerContext server = world.getServer();
		final TestInput input = ctx.getInput();
		final int x = 20 + 16 * this.lane++;
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		server.runCommand(String.format(Locale.ROOT, "tp @p %d %d 6 180 10", x, GROUND));
		ctx.waitTicks(5);
		world.getConnection().waitForChunksRender();
		server.runCommand(String.format(Locale.ROOT, "summon %s%s %d.5 %d 0.5 {%sTame:1b,%sRotation:[180f,0f],Tags:[\"look_%d\"]}", MOD, mount.id, x, GROUND, mount.data, Versions.saddle() + ",", x));
		for (int attempt = 0; attempt < 6 && !ctx.computeOnClient(mc -> mc.player.getVehicle() != null); attempt++) {
			ctx.waitTicks(5);
			server.runCommand("ride @p mount @e[tag=look_" + x + ",limit=1]");
		}
		ctx.waitTicks(5);
		if (!ctx.computeOnClient(mc -> mc.player.getVehicle() != null)) {
			final String found = server.computeOnServer(s -> {
				final StringBuilder entities = new StringBuilder();
				for (final Entity e : s.overworld().getAllEntities()) {
					if (e.entityTags().contains("look_" + x)) {
						entities.append(e).append(' ');
					}
				}
				return entities.toString();
			});
			check("can be mounted (found " + found + ")", false);
			return;
		}
		final String seated = ctx.computeOnClient(mc -> {
			final Entity v = mc.player.getVehicle();
			final Vec3 seat = mc.player.position().subtract(v.position());
			return String.format(Locale.ROOT, "%s managed=%s camera=%s width=%.2f seat=(%.2f %.2f %.2f) controlled=%s speed attr=%.3f jump=%s", v.getClass().getSimpleName(),
				v instanceof RideStateHolder h && h.horsingaround$managed(), mc.options.getCameraType(), v.getBbWidth(), seat.x, seat.y, seat.z,
				v.getControllingPassenger() == mc.player, ((LivingEntity) v).getAttributeValue(Attributes.MOVEMENT_SPEED), v instanceof net.minecraft.world.entity.PlayerRideableJumping);
		});
		log("  %s", seated);
		final boolean ours = mount.ours();
		check(ours ? "gets the new controls" : "keeps its own controls", managed(ctx) == ours && managedOnServer(world, "look_" + x) == ours);
		check("the camera " + (ours ? "goes to third person" : "stays"), ctx.computeOnClient(mc -> mc.options.getCameraType()) == (ours ? CameraType.THIRD_PERSON_BACK : CameraType.FIRST_PERSON));
		input.lookAt(180.0F, 10.0F);
		ctx.waitTicks(5);
		ModShots.side(ctx, world, "livestock_" + mount.name + "_stand");
		input.holdKey(o -> o.keyUp);
		ctx.waitTicks(30);
		final double walk = speed(ctx);
		check("goes on W (blocks/tick)", walk, 0.05, 1.5);
		ModShots.side(ctx, world, "livestock_" + mount.name + "_w");
		if (ours) {
			this.gaits(ctx, world, mount, x);
		} else {
			this.itsKeys(ctx, world, mount, walk);
		}
		input.releaseKey(o -> o.keyUp);
		ctx.waitTicks(30);
		input.pressKey(o -> o.keyInventory);
		ctx.waitTicks(8);
		final String screen = ctx.computeOnClient(mc -> mc.screen == null ? "none" : mc.screen.getClass().getName());
		// (Its cows have none on 1.20.1, but for the ox, and its llama has vanilla's.)
		final boolean cow = OLD_ATTRIBUTES && (mount.id.contains("cow") || mount.id.contains("moo")) && !mount.name.equals("ox");
		check("the inventory key opens its screen: " + screen, cow ? screen.equals("none") : screen.startsWith("com.dragn0007.") || mount.name.equals("llama") && screen.endsWith(".HorseInventoryScreen"));
		ctx.runOnClient(mc -> mc.player.closeContainer());
		ctx.waitTicks(3);
		input.holdKeyFor(o -> o.keyShift, 3);
		ctx.waitTicks(5);
		check("dismounts with sneak", ctx.computeOnClient(mc -> mc.player.getVehicle() == null));
		check("the camera is as it was", ctx.computeOnClient(mc -> mc.options.getCameraType()) == CameraType.FIRST_PERSON);
	}

	/** One this mod rides: its gaits by the sprint key, each drawn with Livestock Overhaul's own animation for it, a jump on the press. */
	private void gaits(final ClientGameTestContext ctx, final TestSingleplayerContext world, final Mount mount, final int x) {
		final TestInput input = ctx.getInput();
		final String[] drawn = {"", "walk", "trot", "run", "sprint"};
		if (mount.name.equals("mustang")) {
			input.holdKey(o -> LivestockOverhaulClientEvent.HORSE_SPANISH_WALK_TOGGLE);
			ctx.waitTicks(10);
			check("its Spanish walk plays while its key is held", ctx.computeOnClient(mc -> animation(mc.player.getVehicle())).equals("spanish_walk"));
			input.releaseKey(o -> LivestockOverhaulClientEvent.HORSE_SPANISH_WALK_TOGGLE);
			ctx.waitTicks(10);
		}
		double before = 0.0;
		boolean faster = true;
		final StringBuilder wrong = new StringBuilder();
		for (int press = 0; press <= 3; press++) {
			if (press > 0) {
				input.pressKey(o -> o.keySprint);
				ctx.waitTicks(40);
			}
			final double speed = speed(ctx);
			final int gait = ride(ctx, s -> s.gait);
			final String shown = ctx.computeOnClient(mc -> animation(mc.player.getVehicle()));
			final double rate = ctx.computeOnClient(mc -> controller(mc.player.getVehicle()).getAnimationSpeed());
			log("  gait %d: %.3f blocks/tick, drawn at '%s' x%.2f", gait, speed, shown, rate);
			faster &= gait == RideTuning.GALLOP && before > 0.0 && speed > before - 0.01 || speed > before + 0.02;
			before = speed;
			if (!shown.equals(drawn[gait]) || rate < 0.5 || rate > 1.8) {
				wrong.append(' ').append(gait).append(':').append(shown);
			}
		}
		check("the sprint key speeds it up a gait at a time", faster);
		check("to a gallop", ride(ctx, s -> s.gait) == RideTuning.GALLOP);
		check("each gait is drawn with its own animation, at a natural rate" + wrong, wrong.isEmpty());
		ModShots.side(ctx, world, "livestock_" + mount.name + "_gallop");
		// (Left ctrl, its speed-up key, is the sprint key too. Pressed after it, its slow-down key would take that gait off again.)
		check("its speed-up key gives it none of its own gaits", !itsGait(world, "look_" + x));
		input.pressKey(InputConstants.Type.KEYBOARD.getOrCreate(LEFT_ALT));
		ctx.waitTicks(5);
		check("nor does its slow-down key", !itsGait(world, "look_" + x));
		check("its sprint bar is there", !ctx.computeOnClient(mc -> sprintBarHidden()));
		final double from = ctx.computeOnClient(mc -> mc.player.getVehicle().getY());
		input.pressKey(o -> o.keyJump);
		double highest = 0.0;
		for (int i = 0; i < 30; i++) {
			ctx.waitTick();
			highest = Math.max(highest, ctx.computeOnClient(mc -> mc.player.getVehicle() == null ? 0.0 : mc.player.getVehicle().getY()) - from);
			if (i == 5) {
				ModShots.side(ctx, world, "livestock_" + mount.name + "_jump");
			}
		}
		check("jumps on a press (blocks)", highest, 0.8, 5.0);
	}

	/** One of the rest: Livestock Overhaul's speed keys and charged jump. */
	private void itsKeys(final ClientGameTestContext ctx, final TestSingleplayerContext world, final Mount mount, final double walk) {
		final TestInput input = ctx.getInput();
		input.pressKey(InputConstants.Type.KEYBOARD.getOrCreate(LEFT_CTRL));
		ctx.waitTicks(30);
		final double fast = speed(ctx);
		// (Its llama answers to neither key.)
		final boolean keys = !mount.name.equals("llama");
		check("its speed-up key (left ctrl) speeds it up (blocks/tick)", fast, keys ? walk + 0.02 : walk - 0.02, 2.5);
		ModShots.side(ctx, world, "livestock_" + mount.name + "_ctrl");
		for (int i = 1; i <= 3; i++) {
			input.pressKey(InputConstants.Type.KEYBOARD.getOrCreate(LEFT_ALT));
			ctx.waitTicks(25);
		}
		check("its slow-down key (left alt) slows it down (blocks/tick)", speed(ctx), 0.0, keys ? walk - 0.02 : walk + 0.02);
		for (int i = 1; i <= 2; i++) {
			input.pressKey(InputConstants.Type.KEYBOARD.getOrCreate(LEFT_CTRL));
			ctx.waitTicks(5);
		}
		ctx.waitTicks(15);
		final double from = ctx.computeOnClient(mc -> mc.player.getVehicle() == null ? 0.0 : mc.player.getVehicle().getY());
		// (Before 1.20.5 its goat crashes the game as it jumps, without this mod too: it has no jump strength.)
		final boolean jumps = !(OLD_ATTRIBUTES && mount.id.equals("o_goat"));
		if (jumps) {
			input.holdKey(o -> o.keyJump);
			ctx.waitTicks(12);
			input.releaseKey(o -> o.keyJump);
		}
		double highest = 0.0;
		for (int i = 0; i < 20; i++) {
			ctx.waitTick();
			highest = Math.max(highest, ctx.computeOnClient(mc -> mc.player.getVehicle() == null ? 0.0 : mc.player.getVehicle().getY()) - from);
			if (i == 5) {
				ModShots.side(ctx, world, "livestock_" + mount.name + "_jump");
			}
		}
		log("  charged jump: %s", jumps ? String.format(Locale.ROOT, "%.2f blocks", highest) : "left out");
	}

	/** The host switches to its riding and back, from the saddle: both sides follow, and its keys work again meanwhile. */
	private void itsRiding(final ClientGameTestContext ctx, final TestSingleplayerContext world) {
		log("== its own riding picked");
		final TestInput input = ctx.getInput();
		final int x = place(ctx, world);
		summon(ctx, world, "o_horse", "", x, "0.5", "switch");
		check("this mod's riding to start with", managed(ctx) && !ctx.computeOnClient(mc -> ServerRules.livestockRides));
		pick(ctx, world, HorseConfig.LivestockRidingStyle.LIVESTOCK);
		check("the client hears the switch", ctx.computeOnClient(mc -> ServerRules.livestockRides));
		check("its own controls, on both sides", !managed(ctx) && !managedOnServer(world, "switch"));
		input.lookAt(180.0F, 10.0F);
		input.holdKey(o -> o.keyUp);
		ctx.waitTicks(20);
		final double walk = speed(ctx);
		input.pressKey(InputConstants.Type.KEYBOARD.getOrCreate(LEFT_CTRL));
		ctx.waitTicks(30);
		check("its speed-up key works", speed(ctx), walk + 0.02, 2.5);
		check("by a gait of its own", itsGait(world, "switch"));
		pick(ctx, world, HorseConfig.LivestockRidingStyle.HORSING_AROUND);
		check("switched back, this mod rides it again, on both sides", managed(ctx) && managedOnServer(world, "switch"));
		check("with its gait dropped", !itsGait(world, "switch"));
		input.releaseKey(o -> o.keyUp);
		ctx.waitTicks(20);
		getOff(ctx);
	}

	private static void pick(final ClientGameTestContext ctx, final TestSingleplayerContext world, final HorseConfig.LivestockRidingStyle style) {
		world.getServer().runOnServer(server -> {
			HorseConfig.get().livestockRidingStyle = style;
			HorsingAround.styleChanged(server);
		});
		ctx.waitTicks(5);
	}

	/** Livestock Overhaul's own bars over the hotbar on the horses this mod rides, telling its stamina. */
	private void hud(final ClientGameTestContext ctx, final TestSingleplayerContext world) {
		log("== its sprint bar on this mod's riding");
		final TestInput input = ctx.getInput();
		world.getServer().runCommand("gamemode survival @p");
		LivestockOverhaulClientConfig.HORSE_SPRINT_TIMER.set(true);
		for (final Mount mount : List.of(new Mount("mustang", "o_horse", "Breed:0,"), new Mount("donkey", "o_donkey", ""), new Mount("draft mule", "o_mule", "Breed:2,"), new Mount("unicorn", "unicorn", ""))) {
			final int x = place(ctx, world);
			summon(ctx, world, mount.id, mount.data, x, "0.5", "hud_" + x);
			check(mount.name + ": its sprint bar isn't kept off the screen", !ctx.computeOnClient(mc -> sprintBarHidden()));
			input.lookAt(180.0F, 10.0F);
			input.holdKey(o -> o.keyUp);
			for (int i = 0; i < 3; i++) {
				input.pressKey(o -> o.keySprint);
				ctx.waitTicks(5);
			}
			final StringBuilder off = new StringBuilder();
			for (final float share : new float[] {0.95F, 0.75F, 0.5F, 0.2F, 0.01F}) {
				ctx.runOnClient(mc -> ((RideStateHolder) mc.player.getVehicle()).horsingaround$ride().stamina = share);
				ctx.waitTicks(3);
				final float[] told = ctx.computeOnClient(mc -> new float[] {
					((RideStateHolder) mc.player.getVehicle()).horsingaround$ride().stamina, (float) sprint(mc.player.getVehicle(), "sprintTick") / ((LivestockCompat.Mount) mc.player.getVehicle()).horsingaround$sprintTime()
				});
				if (Math.abs(told[0] - told[1]) > 0.002F) {
					off.append(String.format(Locale.ROOT, " %.3f for %.3f", told[1], told[0]));
				}
				if (mount.name.equals("mustang") || share == 0.5F) {
					ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "livestock_hud_%s_%02d", mount.name, Math.round(share * 100))).withSize(960, 720));
				}
			}
			check(mount.name + ": its sprint timer is the ride's stamina" + off, off.isEmpty());
			input.releaseKey(o -> o.keyUp);
			ctx.waitTicks(20);
			getOff(ctx);
		}
		LivestockOverhaulClientConfig.HORSE_SPRINT_TIMER.set(false);
		world.getServer().runCommand("gamemode creative @p");
	}

	/** One of its public numbers (each of its mounts has its own copy). */
	private static int sprint(final Entity horse, final String field) {
		try {
			return horse.getClass().getField(field).getInt(horse);
		} catch (final ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	/** A gallop lasts as long as Livestock Overhaul has each kind of breed sprint, by its setting. */
	private void endurance(final ClientGameTestContext ctx, final TestSingleplayerContext world) {
		log("== endurance by breed");
		final TestInput input = ctx.getInput();
		final Mount[] kinds = {
			new Mount("warmblood", "o_horse", "Breed:2,"), new Mount("stock", "o_horse", "Breed:0,"), new Mount("draft", "o_horse", "Breed:12,"), new Mount("pony", "o_horse", "Breed:19,"),
			new Mount("racing", "o_horse", "Breed:4,"), new Mount("donkey", "o_donkey", ""), new Mount("mule", "o_mule", "Breed:0,"), new Mount("draft mule", "o_mule", "Breed:2,")
		};
		final int[] seconds = {105, 85, 65, 55, 45, 45, 85, 65};
		check("the server's setting for it reaches the client (seconds)", ctx.computeOnClient(mc -> ServerRules.livestockSprint / 20.0), 45.0, 45.0);
		for (int i = 0; i < kinds.length; i++) {
			final int x = place(ctx, world);
			summon(ctx, world, kinds[i].id, kinds[i].data, x, "0.5", "endure_" + x);
			gallop(ctx);
			final float before = ride(ctx, s -> s.stamina);
			ctx.waitTicks(40);
			final double lasts = 2.0 / (before - ride(ctx, s -> s.stamina));
			check(kinds[i].name + ": a full gallop lasts as long as its sprint (seconds)", lasts, seconds[i] - 2.0, seconds[i] + 2.0);
			final float full = ride(ctx, s -> s.stamina);
			input.pressKey(o -> o.keyJump);
			ctx.waitTicks(3);
			check("...and a jump tires it by as much less than a plain horse (stamina)", full - ride(ctx, s -> s.stamina), 0.02 * 28.0 / seconds[i], 0.06 * 28.0 / seconds[i] + 0.004);
			input.releaseKey(o -> o.keyUp);
			ctx.waitTicks(40);
			getOff(ctx);
		}
		// (A dedicated server's setting, sent to the client on joining.)
		ctx.runOnClient(mc -> ServerRules.livestockSprint = 90 * 20);
		final int x = place(ctx, world);
		summon(ctx, world, "o_horse", "Breed:4,", x, "0.5", "endure_set");
		ctx.waitTicks(3);
		check("a server's own setting is the one it lasts by (seconds)", ctx.computeOnClient(mc -> ((LivestockCompat.Mount) mc.player.getVehicle()).horsingaround$sprintTime() / 20.0), 90.0, 90.0);
		ctx.runOnClient(mc -> ServerRules.livestockSprint = 45 * 20);
		getOff(ctx);
	}

	/** From the saddle to a full gallop north. */
	private static void gallop(final ClientGameTestContext ctx) {
		final TestInput input = ctx.getInput();
		input.lookAt(180.0F, 10.0F);
		input.holdKey(o -> o.keyUp);
		ctx.waitTicks(10);
		for (int i = 0; i < 8 && ride(ctx, s -> s.gait) < RideTuning.GALLOP; i++) {
			input.pressKey(o -> o.keySprint);
			ctx.waitTicks(4);
		}
		ctx.waitTicks(40);
	}

	/** Two horses of one breed, each with its own numbers: how fast and how high each goes by this mod's riding and by its own. */
	private void stats(final ClientGameTestContext ctx, final TestSingleplayerContext world) {
		log("== each horse's own numbers");
		final TestInput input = ctx.getInput();
		final double[][] horses = {{0.18, 0.5, 40.0}, {0.27, 0.95, 70.0}};
		for (final HorseConfig.LivestockRidingStyle style : HorseConfig.LivestockRidingStyle.values()) {
			pick(ctx, world, style);
			final double[][] rode = new double[2][3];
			for (int i = 0; i < 2; i++) {
				final int x = place(ctx, world);
				final String tag = "stats_" + x;
				final double[] own = horses[i];
				summon(ctx, world, "o_horse", "Breed:0,", x, "0.5", tag);
				world.getServer().runOnServer(s -> {
					final LivingEntity horse = (LivingEntity) tagged(s, tag);
					horse.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(own[0]);
					horse.getAttribute(Attributes.JUMP_STRENGTH).setBaseValue(own[1]);
					horse.getAttribute(Attributes.MAX_HEALTH).setBaseValue(own[2]);
					horse.setHealth((float) own[2]);
				});
				ctx.waitTicks(3);
				gallop(ctx);
				rode[i][0] = speed(ctx);
				input.releaseKey(o -> o.keyUp);
				ctx.waitTicks(40);
				final double from = ctx.computeOnClient(mc -> mc.player.getVehicle().getY());
				// (Its own riding jumps on letting go, this mod's on the press.)
				input.holdKey(o -> o.keyJump);
				double highest = 0.0;
				for (int tick = 0; tick < 45; tick++) {
					ctx.waitTick();
					if (tick == 12) {
						input.releaseKey(o -> o.keyJump);
					}
					highest = Math.max(highest, ctx.computeOnClient(mc -> mc.player.getVehicle().getY()) - from);
				}
				rode[i][1] = highest;
				rode[i][2] = ctx.computeOnClient(mc -> ((LivingEntity) mc.player.getVehicle()).getMaxHealth());
				getOff(ctx);
			}
			log("  %s: %.3f and %.3f blocks/tick (x%.2f), jumps %.2f and %.2f blocks, health %.0f and %.0f", style, rode[0][0], rode[1][0], rode[1][0] / rode[0][0], rode[0][1], rode[1][1], rode[0][2], rode[1][2]);
			if (style == HorseConfig.LivestockRidingStyle.HORSING_AROUND) {
				check("a horse half again as fast gallops half again as fast (times)", rode[1][0] / rode[0][0], 1.4, 1.6);
				check("one that jumps higher does (blocks more)", rode[1][1] - rode[0][1], 0.5, 6.0);
				check("each keeps its own health", rode[0][2] == 40.0 && rode[1][2] == 70.0);
			}
		}
		pick(ctx, world, HorseConfig.LivestockRidingStyle.HORSING_AROUND);
	}

	/** Each shape of model with its front hooves on a half block and its hind ones on the ground: tilted, every hoof on what is under it. */
	private void legs(final ClientGameTestContext ctx, final TestSingleplayerContext world) {
		log("== legs on a step");
		final TestServerContext server = world.getServer();
		for (final Mount mount : MOUNTS) {
			if (!mount.ours()) {
				continue;
			}
			final int x = place(ctx, world);
			server.runCommand(String.format(Locale.ROOT, "fill %d %d 0 %d %d -6 minecraft:smooth_stone_slab", x - 3, GROUND, x + 3, GROUND));
			summon(ctx, world, mount.id, mount.data, x, "1.0", "legs_" + x);
			ctx.waitTicks(30);
			ctx.runOnClient(mc -> LegProbe.arm(true));
			ctx.waitTicks(3);
			final double[] probe = ctx.computeOnClient(mc -> new double[] {
				LegProbe.frames, Math.max(Math.abs(LegProbe.gap[0]), Math.abs(LegProbe.gap[1])), Math.max(Math.abs(LegProbe.gap[2]), Math.abs(LegProbe.gap[3])),
				Math.min(LegProbe.sole[0][1], LegProbe.sole[1][1]) - Math.max(LegProbe.sole[2][1], LegProbe.sole[3][1])
			});
			log("  %s: %s", mount.name, ctx.computeOnClient(mc -> LegProbe.line()));
			log("  hooves %.2f ahead and %.2f behind, legs %.2f long", ride(ctx, s -> s.foreHooves), ride(ctx, s -> s.hindHooves), ride(ctx, s -> s.legLength));
			ctx.runOnClient(mc -> LegProbe.arm(false));
			check(mount.name + ": tilts up onto it (degrees)", ride(ctx, s -> s.pitch(1.0F)), 5.0, 35.0);
			check(mount.name + ": the front hooves are up on the slab", probe[3], 0.4, 0.6);
			check(mount.name + ": and on it, not above or in it (blocks off)", probe[0] == 0.0 ? 9.0 : probe[1], 0.0, 0.08);
			check(mount.name + ": the hind ones on the ground (blocks off)", probe[0] == 0.0 ? 9.0 : probe[2], 0.0, 0.08);
			ModShots.side(ctx, world, "livestock_" + mount.name + "_step");
			getOff(ctx);
		}
	}

	/** Every shape of model (one breed for each) up and down a hill of full blocks and one of stairs: its legs stay inside its body, none out through its back. */
	private void hills(final ClientGameTestContext ctx, final TestSingleplayerContext world) {
		log("== up and down hills");
		for (final Mount mount : shapes()) {
			for (final int gait : new int[] {RideTuning.TROT, RideTuning.GALLOP}) {
				final int x = place(ctx, world);
				summon(ctx, world, mount.id, mount.data, x, "0.5", "hills_" + x);
				HillRide.over(ctx, world, gait, "livestock_hill_" + mount.name.replace(' ', '_'), this::check);
				getOff(ctx);
			}
		}
	}

	/** Every one of its breeds, galloped over the hills by this mod's riding. */
	private void breeds(final ClientGameTestContext ctx, final TestSingleplayerContext world) {
		log("== every breed");
		for (int breed = 0; breed < 30; breed++) {
			final int x = place(ctx, world);
			summon(ctx, world, "o_horse", "Breed:" + breed + ",", x, "0.5", "breed_" + x);
			check("breed " + breed + " rides this mod's way", ctx.computeOnClient(mc -> mc.player.getVehicle() instanceof RideStateHolder h && h.horsingaround$managed()));
			HillRide.over(ctx, world, RideTuning.GALLOP, "livestock_breed_" + breed, this::check);
			getOff(ctx);
		}
	}

	/** Mounted by hand, untamed and bareback, through its bucking: by this mod's riding and by its own; against standing tamed under each. */
	private void taming(final ClientGameTestContext ctx, final TestSingleplayerContext world) {
		log("== taming");
		world.getServer().runCommand("clear @p");
		for (final HorseConfig.LivestockRidingStyle style : HorseConfig.LivestockRidingStyle.values()) {
			pick(ctx, world, style);
			for (final Mount mount : shapes()) {
				for (final boolean tame : new boolean[] {true, false}) {
					final int x = place(ctx, world);
					final String tag = "tame_" + x;
					world.getServer().runCommand(String.format(Locale.ROOT, "summon %s%s %d.5 %d 3.5 {%sTame:%db,Rotation:[180f,0f],Tags:[\"%s\"]}", MOD, mount.id, x, GROUND, mount.data, tame ? 1 : 0, tag));
					ctx.waitTicks(10);
					ctx.runOnClient(mc -> LegProbe.arm(true));
					for (int tick = 0; tick < 60; tick++) {
						if (ctx.computeOnClient(mc -> mc.player.getVehicle() == null)) {
							byHand(world, tag);
						}
						ctx.waitTick();
						if (tick == 20 && style == HorseConfig.LivestockRidingStyle.HORSING_AROUND) {
							ModShots.side(ctx, world, "livestock_" + (tame ? "tame_" : "buck_") + mount.name);
						}
					}
					log("  %s, %s, %s: %s", style, mount.name, tame ? "tame" : "untamed", ctx.computeOnClient(mc -> String.format(Locale.ROOT, "the back %.2f to %.2f above their seat, %d frames of it in it, drawn at '%s', managed %s",
						LegProbe.sunkLeast, LegProbe.sunkMost, LegProbe.sunkFrames, mc.player.getVehicle() == null ? "-" : animation(mc.player.getVehicle()), mc.player.getVehicle() instanceof RideStateHolder h && h.horsingaround$managed())));
					if (style == HorseConfig.LivestockRidingStyle.HORSING_AROUND) {
						// (Its own riding holds the rider still while the back heaves up around them.)
						check(mount.name + (tame ? ", tame" : ", bucking") + ": the rider isn't in its back (frames)", ctx.computeOnClient(mc -> LegProbe.sunkFrames), 0.0, 2.0);
						check("...nor off it (blocks)", ctx.computeOnClient(mc -> LegProbe.sunkLeast), -0.4, 0.3);
					}
					ctx.runOnClient(mc -> LegProbe.arm(false));
					world.getServer().runCommand("ride @p dismount");
					world.getServer().runCommand("kill @e[tag=" + tag + "]");
					ctx.waitTicks(3);
				}
			}
		}
		pick(ctx, world, HorseConfig.LivestockRidingStyle.HORSING_AROUND);
	}

	/** The player uses their empty hand on it. */
	private static void byHand(final TestSingleplayerContext world, final String tag) {
		world.getServer().runOnServer(s -> s.getPlayerList().getPlayers().get(0).interactOn(tagged(s, tag), net.minecraft.world.InteractionHand.MAIN_HAND));
	}

	/** Its emotes, played at a stand from the saddle, by its own riding and then this mod's: the hooves lift as high on both. */
	private void emotes(final ClientGameTestContext ctx, final TestSingleplayerContext world) {
		log("== emotes");
		final int x = place(ctx, world);
		summon(ctx, world, "o_horse", "", x, "0.5", "emotes");
		final String[] names = {"bow", "piaffe", "wave", "levade"};
		final double[][] own = new double[names.length][];
		pick(ctx, world, HorseConfig.LivestockRidingStyle.LIVESTOCK);
		for (int i = 0; i < names.length; i++) {
			own[i] = emote(ctx, names[i]);
		}
		pick(ctx, world, HorseConfig.LivestockRidingStyle.HORSING_AROUND);
		ctx.waitTicks(20);
		for (int i = 0; i < names.length; i++) {
			final double[] ours = emote(ctx, names[i]);
			log("  %s: front hooves up to %.2f (its own riding %.2f), hind %.2f (%.2f)", names[i], ours[0], own[i][0], ours[1], own[i][1]);
			check(names[i] + ": plays", own[i][0] > 0.03 ? ours[0] : ours[1], 0.03, 3.0);
			check(names[i] + ": the front hooves as high as by its own riding (blocks apart)", Math.abs(ours[0] - own[i][0]), 0.0, 0.15);
			check(names[i] + ": the hind ones too", Math.abs(ours[1] - own[i][1]), 0.0, 0.15);
			ctx.runOnClient(mc -> LegProbe.arm(false));
			play(ctx, names[i]);
			ctx.waitTicks(18);
			ModShots.side(ctx, world, "livestock_emote_" + names[i]);
			ctx.waitTicks(60);
		}
		getOff(ctx);
	}

	private static void play(final ClientGameTestContext ctx, final String name) {
		// (On the client: its server only passes them on to other games.)
		ctx.runOnClient(mc -> ((AbstractOMount) mc.player.getVehicle()).playEmote(name, "play_once"));
	}

	/** Plays it: the highest a front and a hind hoof get above the ground, blocks. */
	private static double[] emote(final ClientGameTestContext ctx, final String name) {
		ctx.runOnClient(mc -> LegProbe.arm(true));
		play(ctx, name);
		final double[] up = new double[2];
		for (int tick = 0; tick < 70; tick++) {
			ctx.waitTick();
			final double[] now = ctx.computeOnClient(mc -> LegProbe.frames == 0 ? null
				: new double[] {Math.max(LegProbe.sole[0][1], LegProbe.sole[1][1]), Math.max(LegProbe.sole[2][1], LegProbe.sole[3][1])});
			if (now != null) {
				up[0] = Math.max(up[0], now[0] - GROUND);
				up[1] = Math.max(up[1], now[1] - GROUND);
			}
		}
		return up;
	}

	/** What only its unicorns can do: the Nether's walks on lava, and none of them is hurt by a fall. The horse knows it, so it doesn't refuse. */
	private void unicorns(final ClientGameTestContext ctx, final TestSingleplayerContext world) {
		log("== unicorns on lava and off a height");
		final TestServerContext server = world.getServer();
		final TestInput input = ctx.getInput();
		int x = place(ctx, world);
		server.runCommand(String.format(Locale.ROOT, "fill %d %d -8 %d %d -20 minecraft:lava", x - 4, GROUND - 1, x + 4, GROUND - 1));
		summon(ctx, world, "unicorn", "Species:1,", x, "0.5", "lava");
		input.lookAt(180.0F, 10.0F);
		input.holdKey(o -> o.keyUp);
		ctx.waitTicks(200);
		input.releaseKey(o -> o.keyUp);
		check("the Nether unicorn crosses lava (blocks past the near edge)", ctx.computeOnClient(mc -> -8.0 - mc.player.getVehicle().getZ()), 14.0, 200.0);
		ctx.waitTicks(20);
		getOff(ctx);

		x = place(ctx, world);
		server.runCommand(String.format(Locale.ROOT, "fill %d %d 8 %d %d -8 minecraft:stone", x - 3, GROUND, x + 3, GROUND + 9));
		server.runCommand(String.format(Locale.ROOT, "tp @p %d %d 6 180 10", x, GROUND + 10));
		summon(ctx, world, "unicorn", "Species:0,", x, "0.5", "drop", GROUND + 10);
		final float health = server.computeOnServer(s -> ((LivingEntity) tagged(s, "drop")).getHealth());
		input.lookAt(180.0F, 10.0F);
		input.holdKey(o -> o.keyUp);
		ctx.waitTicks(120);
		input.releaseKey(o -> o.keyUp);
		check("a unicorn takes a 10-block drop it is ridden at (height left, blocks)", ctx.computeOnClient(mc -> mc.player.getVehicle().getY() - GROUND), -0.1, 0.6);
		check("and is unhurt", server.computeOnServer(s -> ((LivingEntity) tagged(s, "drop")).getHealth()), health, health);
		ctx.waitTicks(20);
		getOff(ctx);
	}

	private void summon(final ClientGameTestContext ctx, final TestSingleplayerContext world, final String id, final String data, final int x, final String z, final String tag) {
		summon(ctx, world, id, data, x, z, tag, GROUND);
	}

	/** One of its mounts, tame and saddled, facing north, with the player on it. */
	private void summon(
		final ClientGameTestContext ctx, final TestSingleplayerContext world, final String id, final String data, final int x, final String z, final String tag, final int y
	) {
		final TestServerContext server = world.getServer();
		server.runCommand(String.format(Locale.ROOT, "summon %s%s %d.5 %d %s {%sTame:1b,%s,Rotation:[180f,0f],Tags:[\"%s\"]}", MOD, id, x, y, z, data, Versions.saddle(), tag));
		for (int attempt = 0; attempt < 6 && !ctx.computeOnClient(mc -> mc.player.getVehicle() != null); attempt++) {
			ctx.waitTicks(5);
			server.runCommand("ride @p mount @e[tag=" + tag + ",limit=1]");
		}
		ctx.waitFor(mc -> mc.player.getVehicle() != null);
		ctx.waitTicks(5);
	}

	private static void getOff(final ClientGameTestContext ctx) {
		ctx.getInput().holdKeyFor(o -> o.keyShift, 3);
		ctx.waitFor(mc -> mc.player.getVehicle() == null);
		ctx.waitTicks(3);
	}

	private static boolean managed(final ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> mc.player.getVehicle() instanceof RideStateHolder h && h.horsingaround$managed());
	}

	private static boolean managedOnServer(final TestSingleplayerContext world, final String tag) {
		return world.getServer().computeOnServer(s -> tagged(s, tag) instanceof RideStateHolder h && h.horsingaround$managed());
	}

	private static <T> T ride(final ClientGameTestContext ctx, final Function<RideState, T> read) {
		return ctx.computeOnClient(mc -> read.apply(((RideStateHolder) mc.player.getVehicle()).horsingaround$ride()));
	}

	/** Whether the server has it at one of Livestock Overhaul's own gaits (a change to its speed). */
	private static boolean itsGait(final TestSingleplayerContext world, final String tag) {
		return world.getServer().computeOnServer(s -> {
			final AttributeInstance speed = ((LivingEntity) tagged(s, tag)).getAttribute(Attributes.MOVEMENT_SPEED);
			return speed.getModifiers().stream().anyMatch(m -> m.equals(AbstractOMount.SPRINT_SPEED_MOD) || m.equals(AbstractOMount.TROT_SPEED_MOD) || m.equals(AbstractOMount.WALK_SPEED_MOD));
		});
	}

	private static AnimationController<?> controller(final Entity horse) {
		return ((GeoAnimatable) horse).getAnimatableInstanceCache().getManagerForId(horse.getId()).getAnimationControllers().get("controller");
	}

	private static String animation(final Entity horse) {
		final var playing = controller(horse).getCurrentAnimation();
		return playing == null ? "none" : playing.animation().name();
	}

	/** Whether its sprint bar would be kept off the screen now (asked as the game asks before it draws each part of it). */
	private static boolean sprintBarHidden() {
		final Minecraft mc = Minecraft.getInstance();
		//? if neoforge {
		final var event = new net.neoforged.neoforge.client.event.RenderGuiLayerEvent.Pre(
			new net.minecraft.client.gui.GuiGraphics(mc, mc.renderBuffers().bufferSource()), mc.getTimer(), Identifier.fromNamespaceAndPath("dragnlivestock", "horse_sprint_hud"), (graphics, delta) -> {}
		);
		net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(event);
		return event.isCanceled();
		//?} else {
		/*final var event = new net.minecraftforge.client.event.RenderGuiOverlayEvent.Pre(
			mc.getWindow(), new net.minecraft.client.gui.GuiGraphics(mc, mc.renderBuffers().bufferSource()), 1.0F,
			new net.minecraftforge.client.gui.overlay.NamedGuiOverlay(Identifier.fromNamespaceAndPath("dragnlivestock", "sprint_hud"), (gui, graphics, delta, width, height) -> {})
		);
		return net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(event);
		*///?}
	}

	/** Its draft breeds carry a second rider behind the first. */
	private void twoRiders(final ClientGameTestContext ctx, final TestSingleplayerContext world) {
		log("== two riders on a shire");
		final TestServerContext server = world.getServer();
		final TestInput input = ctx.getInput();
		final int x = place(ctx, world);
		server.runCommand(String.format(Locale.ROOT, "summon %so_horse %d.5 %d 0.5 {Breed:12,Tame:1b,%s,Rotation:[180f,0f],Tags:[\"two\"]}", MOD, x, GROUND, Versions.saddle()));
		server.runCommand(String.format(Locale.ROOT, "summon minecraft:villager %d.5 %d 3 {Tags:[\"second\"]}", x, GROUND));
		ctx.waitTicks(5);
		server.runCommand("ride @p mount @e[tag=two,limit=1]");
		server.runCommand("ride @e[tag=second,limit=1] mount @e[tag=two,limit=1]");
		ctx.waitTicks(10);
		check("both are on it", ctx.computeOnClient(mc -> mc.player.getVehicle() == null ? 0 : mc.player.getVehicle().getPassengers().size()) == 2);
		input.lookAt(180.0F, 10.0F);
		input.holdKey(o -> o.keyUp);
		ctx.waitTicks(30);
		check("the player still steers (blocks/tick)", speed(ctx), 0.1, 1.5);
		ModShots.side(ctx, world, "livestock_two_riders");
		input.releaseKey(o -> o.keyUp);
		ctx.waitTicks(10);
		input.holdKeyFor(o -> o.keyShift, 3);
		ctx.waitTicks(5);
	}

	/** Vanilla's horses, donkeys and mules turn into its own as they appear. */
	private void replaced(final ClientGameTestContext ctx, final TestSingleplayerContext world) {
		log("== vanilla's horses become its own");
		final TestServerContext server = world.getServer();
		for (final String type : new String[] {"horse", "donkey", "mule"}) {
			final int x = place(ctx, world);
			// (Several: it leaves out a share of the animals it replaces, its "spawn prevention".)
			for (int i = 0; i < 12; i++) {
				server.runCommand(String.format(Locale.ROOT, "summon minecraft:%s %d.5 %d 0.5", type, x, GROUND));
			}
			ctx.waitTicks(10);
			final String now = server.computeOnServer(s -> {
				final java.util.Set<String> types = new java.util.TreeSet<>();
				for (final Entity e : s.overworld().getAllEntities()) {
					if (e instanceof LivingEntity && Math.abs(e.getX() - x) < 6.0 && !(e instanceof net.minecraft.world.entity.player.Player)) {
						types.add(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString());
					}
				}
				return String.join(" ", types);
			});
			check("vanilla's " + type + " is now " + now, now.equals(MOD + "o_" + type));
		}
	}

	/** One of its horses on a lead hitched to its goods cart, and the cart driven: the horse goes with it, as it was. */
	private void cart(final ClientGameTestContext ctx, final TestSingleplayerContext world) {
		log("== driving its goods cart");
		final TestServerContext server = world.getServer();
		final TestInput input = ctx.getInput();
		final int x = place(ctx, world);
		server.runCommand(String.format(Locale.ROOT, "summon %sgoods_cart %d.5 %d 0.5 {Rotation:[180f,0f],Tags:[\"cart\"]}", MOD, x, GROUND));
		server.runCommand(String.format(Locale.ROOT, "summon %so_horse %d.5 %d 0.5 {Breed:7,Tame:1b,Tags:[\"drawn\"]}", MOD, x + 3, GROUND));
		ctx.waitTicks(10);
		final String hitched = server.computeOnServer(s -> {
			final net.minecraft.server.level.ServerPlayer player = s.getPlayerList().getPlayers().get(0);
			final Entity cart = tagged(s, "cart");
			final Entity horse = tagged(s, "drawn");
			if (cart == null || horse == null) {
				return "cart " + cart + ", horse " + horse;
			}
			((net.minecraft.world.entity.Mob) horse).setLeashedTo(player, true);
			player.setShiftKeyDown(true);
			player.interactOn(cart, net.minecraft.world.InteractionHand.MAIN_HAND);
			player.setShiftKeyDown(false);
			return "";
		});
		check("the horse is hitched" + hitched, hitched.isEmpty());
		ctx.waitTicks(5);
		server.runCommand("ride @p mount @e[tag=cart,limit=1]");
		ctx.waitTicks(10);
		check("the player is on the cart", ctx.computeOnClient(mc -> mc.player.getVehicle() != null));
		final double[] apart = new double[2];
		apart[0] = apart(server);
		final Vec3 from = server.computeOnServer(s -> tagged(s, "cart").position());
		input.holdKey(o -> o.keyUp);
		ctx.waitTicks(100);
		final Vec3 to = server.computeOnServer(s -> tagged(s, "cart").position());
		apart[1] = apart(server);
		ctx.takeScreenshot("livestock_cart");
		input.releaseKey(o -> o.keyUp);
		check("the cart is drawn along (blocks in 5 s)", to.distanceTo(from), 3.0, 100.0);
		check("the horse keeps its place before it (blocks)", apart[1], apart[0] - 0.6, apart[0] + 0.6);
		check("the drawn horse keeps its full box", server.computeOnServer(s -> !((RideStateHolder) tagged(s, "drawn")).horsingaround$ride().narrow));
		input.holdKeyFor(o -> o.keyShift, 3);
		ctx.waitTicks(5);
		check("gets off the cart", ctx.computeOnClient(mc -> mc.player.getVehicle() == null));
	}

	private static double apart(final TestServerContext server) {
		return server.computeOnServer(s -> (double) tagged(s, "cart").distanceTo(tagged(s, "drawn")));
	}

	/** Its horses ridden on a dedicated server with both mods: no corrections, and nobody thrown out. */
	private void onServer(final ClientGameTestContext ctx) {
		log("== on a dedicated server");
		boolean completed = false;
		final Path settings = Platform.configDir().resolve("horsingaround.json");
		try {
			Files.deleteIfExists(settings);
		} catch (final IOException e) {
			throw new IllegalStateException(e);
		}
		try (LogWatch watch = LogWatch.begin(); TestDedicatedServerContext server = ctx.worldBuilder().createServer()) {
			check("the server writes the settings file its riding style goes in", Files.exists(settings));
			server.runCommand("time set noon");
			server.runCommand(Versions.rule("spawn_mobs") + " false");
			try (TestDedicatedServerConnection connection = server.connect()) {
				connection.waitForChunksRender();
				server.runCommand("gamemode creative @a");
				final TestInput input = ctx.getInput();
				for (final String id : new String[] {"o_horse", "o_donkey", "o_mule", "o_camel"}) {
					server.runCommand("tp @a 8 " + GROUND + " 6 180 10");
					ctx.waitTicks(10);
					connection.waitForChunksRender();
					server.runCommand(String.format(Locale.ROOT, "summon %s%s 8.5 %d 0.5 {Tame:1b,%s,Rotation:[180f,0f],Tags:[\"%s\"]}", MOD, id, GROUND, Versions.saddle(), id));
					ctx.waitTicks(10);
					server.runCommand("ride @p mount @e[tag=" + id + ",limit=1]");
					ctx.waitFor(mc -> mc.player.getVehicle() != null);
					ctx.waitTicks(3);
					check(id + (id.equals("o_camel") ? " keeps its own controls" : " gets the new controls"), managed(ctx) != id.equals("o_camel"));
					input.lookAt(180.0F, 10.0F);
					input.holdKey(o -> o.keyUp);
					ctx.waitTicks(20);
					input.pressKey(InputConstants.Type.KEYBOARD.getOrCreate(LEFT_CTRL));
					ctx.waitTicks(40);
					check(id + " goes (blocks/tick)", speed(ctx), 0.1, 1.5);
					input.releaseKey(o -> o.keyUp);
					ctx.waitTicks(20);
					final Vec3 here = ctx.computeOnClient(mc -> mc.player.getVehicle().position());
					final Vec3 there = server.computeOnServer(s -> tagged(s, id).position());
					check(id + " is where the server has it (blocks off)", here.distanceTo(there), 0.0, 0.3);
					server.runCommand("ride @p dismount");
					server.runCommand("kill @e[tag=" + id + "]");
					ctx.waitTicks(5);
				}
			}
			problems(watch);
			completed = true;
		} finally {
			if (!completed) {
				this.failures++;
				log("INCOMPLETE: the server run stopped early (see the log for the exception)");
				writeReport();
			}
		}
	}

	private void problems(final LogWatch watch) {
		// (Its own data has errors without this mod too: loot tables and advancements that name mods not here.)
		final List<String> found = watch.matching("horsingaround", "moved wrongly", "moved too quickly", "was expected to be controlling");
		found.forEach(line -> log("  %s", line));
		check("no corrections, and nothing in the log names this mod", found.isEmpty());
	}

	private static Entity tagged(final net.minecraft.server.MinecraftServer server, final String tag) {
		for (final Entity e : server.overworld().getAllEntities()) {
			if (e.entityTags().contains(tag)) {
				return e;
			}
		}
		return null;
	}

	/** A fresh lane, the player at its south end. */
	private int place(final ClientGameTestContext ctx, final TestSingleplayerContext world) {
		final int x = 20 + 16 * this.lane++;
		world.getServer().runCommand(String.format(Locale.ROOT, "tp @p %d %d 6 180 10", x, GROUND));
		ctx.waitTicks(5);
		world.getConnection().waitForChunksRender();
		return x;
	}

	private static double speed(final ClientGameTestContext ctx) {
		double total = 0.0;
		for (int i = 0; i < 10; i++) {
			ctx.waitTick();
			total += ctx.computeOnClient(mc -> {
				final Entity v = mc.player.getVehicle();
				return v == null ? 0.0 : Math.hypot(v.getX() - v.xo, v.getZ() - v.zo);
			});
		}
		return total / 10.0;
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
		System.out.println("[livestock-test] " + line);
	}

	private void writeReport() {
		final Path file = TestEnv.gameDir().resolve("horsingaround-livestock-report.txt");
		try {
			Files.write(file, this.report);
		} catch (final IOException e) {
			throw new RuntimeException("Could not write " + file, e);
		}
	}
}
