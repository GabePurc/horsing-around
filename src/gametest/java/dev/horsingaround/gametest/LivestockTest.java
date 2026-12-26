package dev.horsingaround.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.horsingaround.gametest.harness.ClientGameTest;
import dev.horsingaround.gametest.harness.TestInput;
import dev.horsingaround.gametest.harness.context.ClientGameTestContext;
import dev.horsingaround.gametest.harness.context.TestDedicatedServerConnection;
import dev.horsingaround.gametest.harness.context.TestDedicatedServerContext;
import dev.horsingaround.gametest.harness.context.TestServerContext;
import dev.horsingaround.gametest.harness.context.TestSingleplayerContext;
import dev.horsingaround.ride.RideStateHolder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

/**
 * DragN's Livestock Overhaul (issue 201): each of its mounts ridden, two riders on a draft horse, its screen from the saddle,
 * vanilla's horses turning into its own, a cart it draws, and a dedicated server. In runCompatLivestock on the builds it
 * ships for (Forge 1.20.1, NeoForge 1.21.1), or with -Plivestock -Ptests=livestock.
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

	@Override
	public void runTest(final ClientGameTestContext ctx) {
		if (!System.getProperty("horsingaround.tests", "").contains("livestock")) {
			return;
		}
		boolean completed = false;
		onServer(ctx);
		try (LogWatch watch = LogWatch.begin();
			TestSingleplayerContext world = ctx.worldBuilder()
				.adjustSettings(settings -> settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE))
				.create()) {
			final TestServerContext server = world.getServer();
			server.runCommand("time set noon");
			server.runCommand(Versions.rule("spawn_mobs") + " false");
			world.getConnection().waitForChunksRender();
			for (final Mount mount : MOUNTS) {
				look(ctx, world, mount);
			}
			twoRiders(ctx, world);
			replaced(ctx, world);
			cart(ctx, world);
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
		input.lookAt(180.0F, 10.0F);
		ctx.waitTicks(5);
		ModShots.side(ctx, world, "livestock_" + mount.name + "_stand");
		input.holdKey(o -> o.keyUp);
		ctx.waitTicks(30);
		final double walk = speed(ctx);
		check("goes on W (blocks/tick)", walk, 0.05, 1.5);
		ModShots.side(ctx, world, "livestock_" + mount.name + "_w");
		input.pressKey(InputConstants.Type.KEYBOARD.getOrCreate(LEFT_CTRL));
		ctx.waitTicks(30);
		final double fast = speed(ctx);
		// (Its llama answers to neither key.)
		final boolean llama = mount.name.equals("llama");
		final boolean keys = !llama;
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
		if (mount.id.endsWith("horse") || mount.id.equals("unicorn") || mount.id.equals("o_donkey") || mount.id.equals("o_mule")) {
			check("a charged jump (blocks)", highest, 1.0, 5.0);
		} else {
			log("  charged jump: %s", jumps ? String.format(Locale.ROOT, "%.2f blocks", highest) : "left out");
		}
		input.releaseKey(o -> o.keyUp);
		ctx.waitTicks(30);
		input.pressKey(o -> o.keyInventory);
		ctx.waitTicks(8);
		final String screen = ctx.computeOnClient(mc -> mc.screen == null ? "none" : mc.screen.getClass().getName());
		// (Its cows have none on 1.20.1, but for the ox, and its llama has vanilla's.)
		final boolean cow = OLD_ATTRIBUTES && (mount.id.contains("cow") || mount.id.contains("moo")) && !mount.name.equals("ox");
		check("the inventory key opens its screen: " + screen, cow ? screen.equals("none") : screen.startsWith("com.dragn0007.") || llama && screen.endsWith(".HorseInventoryScreen"));
		ctx.runOnClient(mc -> mc.player.closeContainer());
		ctx.waitTicks(3);
		input.holdKeyFor(o -> o.keyShift, 3);
		ctx.waitTicks(5);
		check("dismounts with sneak", ctx.computeOnClient(mc -> mc.player.getVehicle() == null));
		check("the camera is as it was", ctx.computeOnClient(mc -> mc.options.getCameraType()) == CameraType.FIRST_PERSON);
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
		try (LogWatch watch = LogWatch.begin(); TestDedicatedServerContext server = ctx.worldBuilder().createServer()) {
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
