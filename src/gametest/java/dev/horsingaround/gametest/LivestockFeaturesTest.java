package dev.horsingaround.gametest;

import com.dragn0007.dragnlivestock.entities.util.AbstractOMount;
import com.dragn0007.dragnlivestock.util.LOTags;
import dev.horsingaround.gametest.harness.ClientGameTest;
import dev.horsingaround.gametest.harness.TestInput;
import dev.horsingaround.gametest.harness.context.ClientGameTestContext;
import dev.horsingaround.gametest.harness.context.TestServerContext;
import dev.horsingaround.gametest.harness.context.TestSingleplayerContext;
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
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The rest of what Livestock Overhaul has, next to this mod (LivestockTest rides its mounts): every wagon driven, every
 * piece of tack worn on a ride, everything used by hand on a horse, breeding, milk, wool and crates, wild herds running
 * from a rider, and its animals in a natural world.
 */
public final class LivestockFeaturesTest implements ClientGameTest {
	private static final String MOD = "dragnlivestock:";
	private static final int GROUND = -60;
	private static final List<String> SECTIONS = List.of("wagons", "tack", "hands", "breeding", "yields", "herds", "items", "natural");

	private final List<String> report = new ArrayList<>();
	private int failures;
	private int lane;

	@Override
	public void runTest(final ClientGameTestContext ctx) {
		if (!System.getProperty("horsingaround.tests", "").contains("livestock") || SECTIONS.stream().noneMatch(LivestockFeaturesTest::part)) {
			return;
		}
		boolean completed = false;
		try (LogWatch watch = LogWatch.begin()) {
			if (part("natural")) {
				this.natural(ctx);
			}
			try (TestSingleplayerContext world = ctx.worldBuilder().adjustSettings(settings -> settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
				final TestServerContext server = world.getServer();
				server.runCommand("time set noon");
				server.runCommand(Versions.rule("spawn_mobs") + " false");
				world.getConnection().waitForChunksRender();
				server.runCommand("clear @p");
				final Map<String, Runnable> parts = new LinkedHashMap<>();
				parts.put("wagons", () -> this.wagons(ctx, world));
				parts.put("tack", () -> this.tack(ctx, world));
				parts.put("hands", () -> this.hands(ctx, world));
				parts.put("breeding", () -> this.breeding(ctx, world));
				parts.put("yields", () -> this.yields(ctx, world));
				parts.put("herds", () -> this.herds(ctx, world));
				parts.put("items", () -> this.items(ctx, world));
				parts.forEach((name, part) -> {
					if (part(name)) {
						part.run();
					}
				});
			}
			final List<String> found = watch.matching("horsingaround", "moved wrongly", "moved too quickly", "was expected to be controlling");
			found.forEach(line -> this.log("  %s", line));
			this.check("no corrections, and nothing in the log names this mod", found.isEmpty());
			completed = true;
		} finally {
			if (!completed) {
				this.failures++;
				this.log("INCOMPLETE: the run stopped early (see the log for the exception)");
			}
			this.writeReport();
		}
		TestSummary.failed(this.failures, "horsingaround-livestock-features-report.txt");
	}

	private static boolean part(final String name) {
		final String sections = System.getProperty("horsingaround.sections", "");
		return sections.isEmpty() || Arrays.asList(sections.split(",")).contains(name);
	}

	/** Each of its wagons with a full team of the animals this mod rides, driven and turned: the team stays in its place before it. */
	private void wagons(final ClientGameTestContext ctx, final TestSingleplayerContext world) {
		final TestServerContext server = world.getServer();
		final TestInput input = ctx.getInput();
		for (final String wagon : new String[] {
			"goods_cart", "mining_cart", "transport_cart", "cabriolet", "coupe", "covered_wagon", "livestock_wagon", "lumber_wagon", "plow", "mower", "sleigh", "dog_sled"
		}) {
			this.log("== %s", wagon);
			final int x = this.place(ctx, world);
			server.runCommand(String.format(Locale.ROOT, "summon %s%s %d.5 %d 0.5 {Rotation:[180f,0f],Tags:[\"wagon\"]}", MOD, wagon, x, GROUND));
			ctx.waitTicks(5);
			final Vec3[] places = server.computeOnServer(s -> places(tagged(s, "wagon")));
			// (The transport cart is drawn by small animals; a horse is its load.)
			final String[] team = wagon.equals("dog_sled") || wagon.equals("transport_cart") ? new String[] {"o_donkey"} : new String[] {"o_horse", "o_mule"};
			final StringBuilder left = new StringBuilder();
			for (int i = 0; i < places.length; i++) {
				final String animal = "drawn_" + i;
				server.runCommand(String.format(Locale.ROOT, "summon %s%s %d.5 %d 3.5 {Tame:1b,Tags:[\"team\",\"%s\"]}", MOD, team[i % team.length], x + 3, GROUND, animal));
				ctx.waitTicks(3);
				server.runOnServer(s -> {
					final ServerPlayer player = player(s);
					((Mob) tagged(s, animal)).setLeashedTo(player, true);
					player.setShiftKeyDown(true);
					player.interactOn(tagged(s, "wagon"), InteractionHand.MAIN_HAND);
					player.setShiftKeyDown(false);
				});
				ctx.waitTicks(2);
				if (server.computeOnServer(s -> ((Mob) tagged(s, animal)).isLeashed())) {
					left.append(' ').append(animal);
				}
			}
			this.check(wagon + ": its team of " + places.length + " is hitched" + left, left.isEmpty());
			// (For a few seconds after getting off, the game lets nobody on again.)
			for (int i = 0; i < 12 && !ctx.computeOnClient(mc -> mc.player.getVehicle() != null); i++) {
				server.runOnServer(s -> player(s).interactOn(tagged(s, "wagon"), InteractionHand.MAIN_HAND));
				ctx.waitTicks(8);
			}
			if (!ctx.computeOnClient(mc -> mc.player.getVehicle() != null)) {
				this.check(wagon + ": the player gets on by hand", false);
				server.runCommand("kill @e[tag=wagon]");
				server.runCommand("kill @e[tag=team]");
				continue;
			}
			final Vec3 from = server.computeOnServer(s -> tagged(s, "wagon").position());
			input.lookAt(180.0F, 10.0F);
			if (wagon.equals("plow") || wagon.equals("mower")) {
				input.holdKeyFor(o -> o.keyJump, 3);
				ctx.waitTicks(3);
			}
			input.holdKey(o -> o.keyUp);
			ctx.waitTicks(60);
			double off = server.computeOnServer(s -> outOfPlace(tagged(s, "wagon"), places, s));
			input.holdKey(o -> o.keyLeft);
			ctx.waitTicks(25);
			off = Math.max(off, server.computeOnServer(s -> outOfPlace(tagged(s, "wagon"), places, s)));
			final float turned = server.computeOnServer(s -> Math.abs(net.minecraft.util.Mth.wrapDegrees(tagged(s, "wagon").getYRot() - 180.0F)));
			ctx.takeScreenshot("livestock_wagon_" + wagon);
			input.releaseKey(o -> o.keyLeft);
			input.releaseKey(o -> o.keyUp);
			this.check(wagon + ": is drawn along (blocks in 4 s)", server.computeOnServer(s -> tagged(s, "wagon").position()).distanceTo(from), 2.0, 100.0);
			this.check(wagon + ": turns (degrees)", turned, 5.0, 180.0);
			this.check(wagon + ": each of its team in its place (blocks off)", off, 0.0, 0.8);
			if (wagon.equals("plow") || wagon.equals("mower")) {
				if (wagon.equals("plow")) {
					this.check(wagon + ": tills the ground it goes over (blocks)", server.computeOnServer(s -> count(s, x, Blocks.FARMLAND)), 6.0, 1000.0);
				} else {
					input.holdKeyFor(o -> o.keyJump, 3);
					ctx.waitTicks(10);
					input.holdKeyFor(o -> o.keyUp, 60);
					this.check(wagon + ": makes a path of the ground it goes over (blocks)", server.computeOnServer(s -> count(s, x, Blocks.DIRT_PATH)), 6.0, 1000.0);
				}
			}
			input.holdKeyFor(o -> o.keyShift, 3);
			ctx.waitTicks(5);
			this.check(wagon + ": the player gets off", ctx.computeOnClient(mc -> mc.player.getVehicle() == null));
			server.runCommand("kill @e[tag=wagon]");
			server.runCommand("kill @e[tag=team]");
		}
	}

	private static Vec3[] places(final Entity wagon) {
		try {
			return (Vec3[]) wagon.getClass().getField("ANIMALS").get(null);
		} catch (final ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	/** The furthest any of the wagon's team is from a place of its own before it (blocks, level). */
	private static double outOfPlace(final Entity wagon, final Vec3[] places, final net.minecraft.server.MinecraftServer server) {
		double most = 0.0;
		for (int i = 0; i < places.length; i++) {
			final Vec3 at = places[i].yRot(-wagon.getYRot() * net.minecraft.util.Mth.DEG_TO_RAD).add(wagon.position());
			double nearest = 99.0;
			for (int j = 0; j < places.length; j++) {
				final Entity animal = tagged(server, "drawn_" + j);
				if (animal != null) {
					nearest = Math.min(nearest, Math.hypot(animal.getX() - at.x, animal.getZ() - at.z));
				}
			}
			most = Math.max(most, nearest);
		}
		return most;
	}

	private static double count(final net.minecraft.server.MinecraftServer server, final int x, final net.minecraft.world.level.block.Block block) {
		int found = 0;
		for (final BlockPos pos : BlockPos.betweenClosed(x - 8, GROUND - 1, -40, x + 7, GROUND - 1, 8)) {
			if (server.overworld().getBlockState(pos).is(block)) {
				found++;
			}
		}
		return found;
	}

	/** Every saddle, armor, blanket and decoration of its own (and vanilla's armor), put on a horse under its rider. */
	private void tack(final ClientGameTestContext ctx, final TestSingleplayerContext world) {
		this.log("== tack");
		final TestServerContext server = world.getServer();
		final int x = this.place(ctx, world);
		this.summon(ctx, world, "o_horse", "Breed:0,", x, "tack");
		final List<String> names = server.computeOnServer(s -> {
			final AbstractOMount horse = (AbstractOMount) tagged(s, "tack");
			final List<String> found = new ArrayList<>();
			BuiltInRegistries.ITEM.forEach(item -> {
				final String id = BuiltInRegistries.ITEM.getKey(item).toString();
				final int slot = slot(horse, new ItemStack(item));
				if (slot >= 0 && (id.startsWith(MOD) || id.startsWith("minecraft:"))) {
					found.add(slot + " " + id);
				}
			});
			return found;
		});
		final int[] kinds = new int[3];
		final StringBuilder wrong = new StringBuilder();
		for (final String name : names) {
			final int slot = name.charAt(0) - '0';
			final String id = name.substring(2);
			kinds[slot]++;
			this.wear(server, "tack", slot, id);
			ctx.waitTicks(2);
			final boolean worn = ctx.computeOnClient(mc -> {
				final AbstractOMount horse = (AbstractOMount) mc.player.getVehicle();
				final ItemStack shown = slot == 0 ? horse.getSaddleItem() : slot == 1 ? horse.getArmor() : horse.getDecorItem();
				return BuiltInRegistries.ITEM.getKey(shown.getItem()).toString().equals(id);
			});
			if (!worn || !managed(ctx)) {
				wrong.append(' ').append(id);
			}
			if (kinds[slot] % 24 == 3) {
				ModShots.side(ctx, world, "livestock_tack_" + slot + "_" + id.substring(id.indexOf(':') + 1));
			}
			if (slot > 0) {
				this.wear(server, "tack", slot, "minecraft:air");
			}
		}
		this.log("  %d saddles, %d armors, %d decorations", kinds[0], kinds[1], kinds[2]);
		this.check("there are saddles, armors and decorations", kinds[0] > 10 && kinds[1] > 10 && kinds[2] > 10);
		this.check("each is worn and seen, and this mod still rides" + wrong, wrong.isEmpty());
		this.getOff(ctx);

		// What armor weighs: its own slowness on the breeds that mind it, with this mod's gallop.
		for (final String[] breed : new String[][] {{"mustang", "0"}, {"shire", "12"}, {"thoroughbred", "4"}}) {
			final int lane = this.place(ctx, world);
			this.summon(ctx, world, "o_horse", "Breed:" + breed[1] + ",", lane, "gear_" + lane);
			final double[] bare = this.gallop(ctx);
			this.wear(server, "gear_" + lane, 1, "minecraft:diamond_horse_armor");
			ctx.waitTicks(40);
			final double[] heavy = pace(ctx);
			ctx.getInput().releaseKey(o -> o.keyUp);
			this.log("  %s in diamond: %.3f of its speed, gallops at %.3f of it", breed[0], heavy[1] / bare[1], heavy[0] / bare[0]);
			this.check(breed[0] + ": gallops as much slower in armor as its own rules say (times)", heavy[0] / bare[0] / (heavy[1] / bare[1]), 0.95, 1.05);
			ctx.waitTicks(20);
			this.getOff(ctx);
		}
	}

	/** Which of its horse's slots an item goes in: saddle, armor, decoration; -1 for none. */
	private static int slot(final AbstractOMount horse, final ItemStack stack) {
		//? if >=1.20.5 {
		final boolean armor = horse.isBodyArmorItem(stack);
		//?} else
		/*final boolean armor = horse.isArmor(stack);*/
		return horse.isSaddle(stack) ? 0 : armor ? 1 : stack.is(LOTags.Items.DECOR_FOR_O_MOUNTS) ? 2 : -1;
	}

	private void wear(final TestServerContext server, final String tag, final int slot, final String id) {
		server.runCommand("item replace entity @p weapon.mainhand with " + id);
		server.runOnServer(s -> {
			final ServerPlayer player = player(s);
			try {
				final java.lang.reflect.Field field = AbstractHorse.class.getDeclaredField("inventory");
				field.setAccessible(true);
				((SimpleContainer) field.get(tagged(s, tag))).setItem(slot, player.getItemInHand(InteractionHand.MAIN_HAND).copy());
			} catch (final ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
			player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		});
	}

	/** Every item of its own used on a tamed horse, standing and sneaking; the ones for horses do what they are for. */
	private void hands(final ClientGameTestContext ctx, final TestSingleplayerContext world) {
		this.log("== things used on a horse");
		final TestServerContext server = world.getServer();
		final int x = this.place(ctx, world);
		// {item, sneaking, what it changes on the horse}
		final String[][] uses = {
			{MOD + "mount_key", "sneak", "Locked"}, {MOD + "utility_knife", "sneak", "IsSnipped"}, {MOD + "coat_oscillator", "", "Variant"},
			{MOD + "marking_oscillator", "", "Overlay"}, {MOD + "breed_oscillator", "", "Breed"}, {"minecraft:packed_ice", "", "IsBranded"},
			{MOD + "mane_scissors", "", "Mane"}, {MOD + "tail_scissors", "", "Tail"}, {"minecraft:poppy", "", "Flower_Type"},
			{"minecraft:golden_carrot", "", "InLove"}, {MOD + "black_saddle", "", "SaddleItem"}
		};
		for (final String[] use : uses) {
			server.runCommand(String.format(Locale.ROOT, "summon %so_horse %d.5 %d 3.5 {Breed:0,Gender:0,Mane:3,Tail:3,NoAI:1b,Tags:[\"hands\"]}", MOD, x, GROUND));
			ctx.waitTicks(3);
			server.runCommand("item replace entity @p weapon.mainhand with " + use[0]);
			final String changed = server.computeOnServer(s -> {
				final ServerPlayer player = player(s);
				final AbstractHorse horse = (AbstractHorse) tagged(s, "hands");
				if (!use[0].equals("minecraft:packed_ice")) {
					horse.tameWithName(player);
				}
				final CompoundTag before = horse.saveWithoutId(new CompoundTag());
				player.setShiftKeyDown(use[1].equals("sneak"));
				player.interactOn(horse, InteractionHand.MAIN_HAND);
				player.setShiftKeyDown(false);
				return changes(before, horse.saveWithoutId(new CompoundTag()));
			});
			this.check(use[0] + " changes the horse's " + use[2] + ":" + changed, changed.contains(" " + use[2]));
			server.runCommand("kill @e[tag=hands]");
			ctx.waitTicks(2);
		}
		server.runCommand(String.format(Locale.ROOT, "summon %so_horse %d.5 %d 3.5 {Breed:0,Gender:0,Tame:1b,NoAI:1b,Tags:[\"hands\"]}", MOD, x, GROUND));
		server.runCommand("item replace entity @p weapon.mainhand with " + MOD + "gender_test_strip");
		ctx.waitTicks(3);
		server.runOnServer(s -> {
			((AbstractHorse) tagged(s, "hands")).tameWithName(player(s));
			player(s).interactOn(tagged(s, "hands"), InteractionHand.MAIN_HAND);
		});
		this.check("a test strip tells a mare", server.computeOnServer(s -> holds(player(s), MOD + "female_gender_test_strip")));
		server.runCommand("clear @p");
		server.runCommand("kill @e[tag=hands]");
	}

	/** The top-level values that differ, each after a space. */
	private static String changes(final CompoundTag before, final CompoundTag after) {
		final StringBuilder out = new StringBuilder();
		for (final String key : new TreeSet<>(after.getAllKeys())) {
			if (!after.get(key).equals(before.get(key))) {
				out.append(' ').append(key);
			}
		}
		return out.toString();
	}

	/** A pair of each of its animals bred by hand; a foal that grows up is ridden by this mod, with the numbers it was born with. */
	private void breeding(final ClientGameTestContext ctx, final TestSingleplayerContext world) {
		final TestServerContext server = world.getServer();
		for (final String[] pair : new String[][] {
			{"o_horse", "o_horse", "golden_carrot", "o_horse"}, {"o_donkey", "o_donkey", "golden_carrot", "o_donkey"}, {"o_horse", "o_donkey", "golden_carrot", "o_mule"},
			{"unicorn", "unicorn", "emerald", "unicorn"}, {"o_camel", "o_camel", "cactus", "o_camel"}, {"caribou", "caribou", "", "caribou"},
			{"o_cow", "o_cow", "wheat", "o_cow"}, {"o_mooshroom", "o_mooshroom", "wheat", "o_mooshroom"}, {"o_sheep", "o_sheep", "wheat", "o_sheep"},
			{"o_pig", "o_pig", "carrot", "o_pig"}, {"o_goat", "o_goat", "wheat", "o_goat"}, {"farm_goat", "farm_goat", "wheat", "farm_goat"},
			{"o_llama", "o_llama", "hay_block", "o_llama"}, {"o_rabbit", "o_rabbit", "carrot", "o_rabbit"}, {"o_chicken", "o_chicken", "wheat_seeds", ""}
		}) {
			this.log("== a pair of %s and %s", pair[0], pair[1]);
			final int x = this.place(ctx, world);
			for (int i = 0; i < 2; i++) {
				server.runCommand(String.format(Locale.ROOT, "summon %s%s %d.5 %d 3.5 {Gender:%d,Breed:0,Tame:1b,Tags:[\"pair\",\"pair_%d\"]}", MOD, pair[i], x - i, GROUND, i, i));
			}
			ctx.waitTicks(5);
			final String fed = server.computeOnServer(s -> {
				final ServerPlayer player = player(s);
				final StringBuilder not = new StringBuilder();
				for (int i = 0; i < 2; i++) {
					final net.minecraft.world.entity.animal.Animal animal = (net.minecraft.world.entity.animal.Animal) tagged(s, "pair_" + i);
					if (animal instanceof AbstractHorse horse) {
						horse.tameWithName(player);
					} else if (animal instanceof net.minecraft.world.entity.TamableAnimal pet) {
						pet.tame(player);
					}
					for (final String food : pair[2].isEmpty() ? new String[] {"carrot", "wheat", "sweet_berries", "golden_carrot", "apple", "moss_block"} : new String[] {pair[2]}) {
						if (!animal.isInLove()) {
							player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item("minecraft:" + food), 4));
							player.interactOn(animal, InteractionHand.MAIN_HAND);
						}
					}
					player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
					if (!animal.isInLove()) {
						not.append(' ').append(pair[i]);
					}
				}
				return not.toString();
			});
			this.check("fed by hand, both are in love" + fed, fed.isEmpty());
			final Predicate<Entity> born = pair[3].isEmpty() ? e -> e instanceof ItemEntity egg && id(egg.getItem()).contains("egg")
				: e -> e instanceof AgeableMob young && young.isBaby() && typeOf(young).equals(MOD + pair[3]);
			boolean found = false;
			for (int i = 0; i < 40 && !found; i++) {
				ctx.waitTicks(10);
				found = server.computeOnServer(s -> near(s, x, born) != null);
			}
			this.check(pair[3].isEmpty() ? "she lays a fertilized egg" : "they have a young " + pair[3], found);
			if (found && Arrays.asList("o_horse", "o_mule", "o_donkey", "unicorn").contains(pair[3])) {
				final double[] numbers = server.computeOnServer(s -> {
					final AbstractHorse foal = (AbstractHorse) near(s, x, born);
					foal.addTag("foal");
					this.log("  parents %s and %s, foal %s", numbers(tagged(s, "pair_0")), numbers(tagged(s, "pair_1")), numbers(foal));
					foal.setAge(-2);
					foal.tameWithName(player(s));
					return new double[] {foal.getAttributeValue(Attributes.MOVEMENT_SPEED), foal.getAttributeValue(Attributes.JUMP_STRENGTH), foal.getMaxHealth()};
				});
				server.runCommand("kill @e[tag=pair]");
				ctx.waitTicks(10);
				this.check("the foal grows up", server.computeOnServer(s -> !((AgeableMob) tagged(s, "foal")).isBaby()));
				this.wear(server, "foal", 0, "minecraft:saddle");
				server.runCommand("ride @p mount @e[tag=foal,limit=1]");
				ctx.waitFor(mc -> mc.player.getVehicle() != null);
				ctx.waitTicks(5);
				this.check("grown, it is ridden this mod's way", managed(ctx));
				final double[] pace = this.gallop(ctx);
				ctx.getInput().releaseKey(o -> o.keyUp);
				this.check("at the speed it was born with (times)", pace[1] / numbers[0], 0.99, 1.01);
				this.check("...which its gallop comes from (blocks/tick for its speed)", pace[0] / numbers[0], 1.5, 4.0);
				ctx.waitTicks(20);
				this.getOff(ctx);
			}
			server.runCommand("kill @e[type=!player]");
			ctx.waitTicks(3);
		}
	}

	private static String numbers(final Entity horse) {
		final LivingEntity living = (LivingEntity) horse;
		return String.format(Locale.ROOT, "(speed %.3f, jump %.2f, health %.0f)", living.getAttributeValue(Attributes.MOVEMENT_SPEED), living.getAttributeValue(Attributes.JUMP_STRENGTH), living.getMaxHealth());
	}

	/** Milk, wool, and an animal taken away in a crate and let out again as it was. */
	private void yields(final ClientGameTestContext ctx, final TestSingleplayerContext world) {
		this.log("== milk, wool and crates");
		final TestServerContext server = world.getServer();
		final int x = this.place(ctx, world);
		for (final String[] use : new String[][] {
			{"o_cow", "minecraft:bucket", "milk_bucket"}, {"o_sheep", "minecraft:bucket", "milk_bucket"}, {"farm_goat", "minecraft:bucket", "milk_bucket"},
			{"o_llama", "minecraft:bucket", "milk_bucket"}, {"o_sheep", "minecraft:shears", "wool"}
		}) {
			server.runCommand("clear @p");
			server.runCommand(String.format(Locale.ROOT, "summon %s%s %d.5 %d 3.5 {Gender:0,Tame:1b,NoAI:1b,Tags:[\"yield\"]}", MOD, use[0], x, GROUND));
			server.runCommand("item replace entity @p weapon.mainhand with " + use[1]);
			ctx.waitTicks(3);
			server.runOnServer(s -> player(s).interactOn(tagged(s, "yield"), InteractionHand.MAIN_HAND));
			ctx.waitTicks(3);
			final String got = server.computeOnServer(s -> {
				final StringBuilder all = new StringBuilder();
				for (int i = 0; i < player(s).getInventory().getContainerSize(); i++) {
					final ItemStack stack = player(s).getInventory().getItem(i);
					all.append(stack.isEmpty() ? "" : " " + id(stack));
				}
				for (final Entity e : s.overworld().getAllEntities()) {
					all.append(e instanceof ItemEntity dropped && Math.abs(e.getX() - x) < 5.0 ? " " + id(dropped.getItem()) : "");
				}
				return all.toString();
			});
			this.check(use[0] + " gives " + use[2] + ":" + got, got.contains(use[2]));
			server.runCommand("kill @e[type=!player]");
			ctx.waitTicks(2);
		}
		server.runCommand("clear @p");
		server.runCommand(String.format(Locale.ROOT, "summon %so_horse %d.5 %d 3.5 {Breed:5,Variant:4,NoAI:1b,Tags:[\"crated\"]}", MOD, x, GROUND));
		server.runCommand("item replace entity @p weapon.mainhand with " + MOD + "animal_crate");
		ctx.waitTicks(3);
		final String before = server.computeOnServer(s -> {
			((AbstractHorse) tagged(s, "crated")).tameWithName(player(s));
			return numbers(tagged(s, "crated"));
		});
		server.runOnServer(s -> player(s).interactOn(tagged(s, "crated"), InteractionHand.MAIN_HAND));
		ctx.waitTicks(3);
		this.check("a horse goes into a crate", server.computeOnServer(s -> tagged(s, "crated") == null));
		server.runOnServer(s -> {
			final ServerPlayer player = player(s);
			player.getMainHandItem().useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(new Vec3(x + 0.5, GROUND, 3.5), Direction.UP, new BlockPos(x, GROUND - 1, 3), false)));
		});
		ctx.waitTicks(5);
		final String after = server.computeOnServer(s -> tagged(s, "crated") == null ? "gone" : numbers(tagged(s, "crated")));
		this.check("and comes out with its own numbers " + before + ": " + after, after.equals(before));
		server.runCommand("clear @p");
		if (!after.equals("gone")) {
			this.wear(server, "crated", 0, "minecraft:saddle");
			server.runCommand("ride @p mount @e[tag=crated,limit=1]");
			ctx.waitTicks(10);
			this.check("to be ridden this mod's way", managed(ctx));
			this.getOff(ctx);
		}
	}

	/** Its wild herds run from a ridden horse. */
	private void herds(final ClientGameTestContext ctx, final TestSingleplayerContext world) {
		this.log("== wild animals and a rider");
		final TestServerContext server = world.getServer();
		for (final String wild : new String[] {"o_cow", "o_sheep", "o_horse"}) {
			final int x = this.place(ctx, world);
			for (int i = 0; i < 3; i++) {
				server.runCommand(String.format(Locale.ROOT, "summon %s%s %d.5 %d -11.5 {Tags:[\"wild\",\"wild_%d\"]}", MOD, wild, x + 2 * i - 2, GROUND, i));
			}
			this.summon(ctx, world, "o_horse", "Breed:0,", x, "rider_" + x);
			ctx.waitTicks(80);
			final double furthest = server.computeOnServer(s -> {
				double least = 99.0;
				for (int i = 0; i < 3; i++) {
					least = Math.min(least, tagged(s, "wild_" + i).distanceTo(player(s)));
				}
				return least;
			});
			this.check("wild " + wild + "s keep away from it (the nearest, blocks)", furthest, 13.0, 99.0);
			this.getOff(ctx);
			server.runCommand("kill @e[type=!player]");
			ctx.waitTicks(3);
		}
	}

	/** Every animal out of its spawn egg (its fish, bees and frogs too), and every food of its eaten. */
	private void items(final ClientGameTestContext ctx, final TestSingleplayerContext world) {
		this.log("== every spawn egg and every food");
		final TestServerContext server = world.getServer();
		final int x = this.place(ctx, world);
		final List<String> eggs = new ArrayList<>();
		final List<String> foods = new ArrayList<>();
		for (final net.minecraft.world.item.Item item : BuiltInRegistries.ITEM) {
			final String id = BuiltInRegistries.ITEM.getKey(item).toString();
			if (id.startsWith(MOD)) {
				if (item instanceof net.minecraft.world.item.SpawnEggItem) {
					eggs.add(id);
				} else if (food(item) && !(item instanceof net.minecraft.world.item.MilkBucketItem)) {
					// (Its milk buckets count as food but don't feed: the game's own milk bucket never does.)
					foods.add(id);
				}
			}
		}
		final StringBuilder left = new StringBuilder();
		for (final String egg : eggs) {
			server.runOnServer(s -> {
				final ServerPlayer player = player(s);
				player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item(egg)));
				final BlockPos ground = new BlockPos(x, GROUND - 1, 0);
				player.getMainHandItem().useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(ground), Direction.UP, ground, false)));
			});
			// (Long enough to be drawn and to think.)
			ctx.waitTicks(10);
			if (!server.computeOnServer(s -> near(s, x, e -> e instanceof Mob && typeOf(e).startsWith(MOD)) != null)) {
				left.append(' ').append(egg);
			}
			server.runCommand("kill @e[type=!player]");
			ctx.waitTicks(2);
		}
		this.check("each of " + eggs.size() + " spawn eggs brings its animal" + left, !eggs.isEmpty() && left.isEmpty());
		final String uneaten = server.computeOnServer(s -> {
			final ServerPlayer player = player(s);
			final StringBuilder not = new StringBuilder();
			for (final String id : foods) {
				player.getFoodData().setFoodLevel(2);
				new ItemStack(item(id)).finishUsingItem(player.level(), player);
				if (player.getFoodData().getFoodLevel() <= 2) {
					not.append(' ').append(id);
				}
			}
			player.removeAllEffects();
			return not.toString();
		});
		this.check("each of " + foods.size() + " foods feeds the player" + uneaten, !foods.isEmpty() && uneaten.isEmpty());
	}

	private static boolean food(final net.minecraft.world.item.Item item) {
		//? if >=1.20.5 {
		return new ItemStack(item).has(net.minecraft.core.component.DataComponents.FOOD);
		//?} else
		/*return item.isEdible();*/
	}

	/** A world as players make it: its animals live there in place of vanilla's, and one of its horses found there is ridden. */
	private void natural(final ClientGameTestContext ctx) {
		this.log("== a natural world");
		try (TestSingleplayerContext world = ctx.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
			settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
			settings.setSeed("201");
		}).create()) {
			final TestServerContext server = world.getServer();
			final Map<String, Integer> all = new TreeMap<>();
			for (final String biome : new String[] {"plains", "savanna", "forest", "meadow"}) {
				server.runOnServer(s -> {
					final var found = s.overworld().findClosestBiome3d(b -> b.unwrapKey().isPresent() && b.unwrapKey().get().toString().endsWith("minecraft:" + biome + "]"), player(s).blockPosition(), 6400, 32, 64);
					if (found != null) {
						final BlockPos at = found.getFirst();
						player(s).teleportTo(at.getX(), 140.0, at.getZ());
					}
				});
				ctx.waitTicks(100);
				world.getConnection().waitForChunksRender();
				server.runOnServer(s -> {
					for (final Entity e : s.overworld().getAllEntities()) {
						if (e instanceof net.minecraft.world.entity.animal.Animal) {
							all.merge(typeOf(e), 1, Integer::sum);
						}
					}
				});
			}
			this.log("  %s", all);
			final int own = all.entrySet().stream().filter(e -> e.getKey().startsWith(MOD)).mapToInt(Map.Entry::getValue).sum();
			this.check("its animals live there", own, 5.0, 10000.0);
			final StringBuilder left = new StringBuilder();
			for (final String type : new String[] {"horse", "donkey", "cow", "sheep", "pig", "chicken", "rabbit"}) {
				left.append(all.containsKey("minecraft:" + type) ? " " + type : "");
			}
			this.check("in place of vanilla's" + left, left.isEmpty());
		}
	}

	private static Entity near(final net.minecraft.server.MinecraftServer server, final int x, final Predicate<Entity> wanted) {
		for (final Entity e : server.overworld().getAllEntities()) {
			if (Math.abs(e.getX() - x) < 14.0 && wanted.test(e)) {
				return e;
			}
		}
		return null;
	}

	private static String typeOf(final Entity e) {
		return BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();
	}

	private static String id(final ItemStack stack) {
		return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
	}

	private static net.minecraft.world.item.Item item(final String id) {
		for (final net.minecraft.world.item.Item item : BuiltInRegistries.ITEM) {
			if (BuiltInRegistries.ITEM.getKey(item).toString().equals(id)) {
				return item;
			}
		}
		throw new IllegalArgumentException(id);
	}

	private static boolean holds(final ServerPlayer player, final String id) {
		return player.getInventory().countItem(item(id)) > 0;
	}

	private static ServerPlayer player(final net.minecraft.server.MinecraftServer server) {
		return server.getPlayerList().getPlayers().get(0);
	}

	private static Entity tagged(final net.minecraft.server.MinecraftServer server, final String tag) {
		for (final Entity e : server.overworld().getAllEntities()) {
			if (e.isAlive() && e.entityTags().contains(tag)) {
				return e;
			}
		}
		return null;
	}

	private int place(final ClientGameTestContext ctx, final TestSingleplayerContext world) {
		final int x = 20 + 32 * this.lane++;
		world.getServer().runCommand(String.format(Locale.ROOT, "tp @p %d %d 6 180 10", x, GROUND));
		ctx.waitTicks(5);
		world.getConnection().waitForChunksRender();
		return x;
	}

	private void summon(final ClientGameTestContext ctx, final TestSingleplayerContext world, final String id, final String data, final int x, final String tag) {
		final TestServerContext server = world.getServer();
		server.runCommand(String.format(Locale.ROOT, "summon %s%s %d.5 %d 0.5 {%sTame:1b,%s,Rotation:[180f,0f],Tags:[\"%s\"]}", MOD, id, x, GROUND, data, Versions.saddle(), tag));
		ctx.waitTicks(5);
		server.runCommand("ride @p mount @e[tag=" + tag + ",limit=1]");
		ctx.waitFor(mc -> mc.player.getVehicle() != null);
		ctx.waitTicks(5);
	}

	/** From the saddle to a full gallop north; {blocks a tick, the horse's speed}. W stays held. */
	private double[] gallop(final ClientGameTestContext ctx) {
		final TestInput input = ctx.getInput();
		input.lookAt(180.0F, 10.0F);
		input.holdKey(o -> o.keyUp);
		ctx.waitTicks(10);
		for (int i = 0; i < 8 && ride(ctx, s -> s.gait) < RideTuning.GALLOP; i++) {
			input.pressKey(o -> o.keySprint);
			ctx.waitTicks(4);
		}
		ctx.waitTicks(40);
		return pace(ctx);
	}

	private static double[] pace(final ClientGameTestContext ctx) {
		double total = 0.0;
		for (int i = 0; i < 10; i++) {
			ctx.waitTick();
			total += ctx.computeOnClient(mc -> Math.hypot(mc.player.getVehicle().getX() - mc.player.getVehicle().xo, mc.player.getVehicle().getZ() - mc.player.getVehicle().zo));
		}
		return new double[] {total / 10.0, ctx.computeOnClient(mc -> ((LivingEntity) mc.player.getVehicle()).getAttributeValue(Attributes.MOVEMENT_SPEED))};
	}

	private void getOff(final ClientGameTestContext ctx) {
		ctx.getInput().holdKeyFor(o -> o.keyShift, 3);
		ctx.waitFor(mc -> mc.player.getVehicle() == null);
		ctx.waitTicks(3);
	}

	private static boolean managed(final ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> mc.player.getVehicle() instanceof RideStateHolder h && h.horsingaround$managed());
	}

	private static <T> T ride(final ClientGameTestContext ctx, final Function<RideState, T> read) {
		return ctx.computeOnClient(mc -> read.apply(((RideStateHolder) mc.player.getVehicle()).horsingaround$ride()));
	}

	private void check(final String name, final boolean ok) {
		if (!ok) {
			this.failures++;
		}
		this.log("  %s  %s", ok ? "PASS" : "FAIL", name);
	}

	private void check(final String name, final double value, final double min, final double max) {
		final boolean ok = value >= min && value <= max;
		if (!ok) {
			this.failures++;
		}
		this.log("  %s  %s = %.3f  (target %.3f..%.3f)", ok ? "PASS" : "FAIL", name, value, min, max);
	}

	private void log(final String format, final Object... args) {
		final String line = String.format(Locale.ROOT, format, args);
		this.report.add(line);
		System.out.println("[livestock-test] " + line);
	}

	private void writeReport() {
		final Path file = TestEnv.gameDir().resolve("horsingaround-livestock-features-report.txt");
		try {
			Files.write(file, this.report);
		} catch (final IOException e) {
			throw new RuntimeException("Could not write " + file, e);
		}
	}
}
