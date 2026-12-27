package dev.horsingaround.gametest;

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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import sekelsta.horse_colors.HorseConfig;
import sekelsta.horse_colors.entity.AbstractHorseGenetic;
import sekelsta.horse_colors.entity.genetics.EquineGenome.Gene;
import sekelsta.horse_colors.entity.genetics.HorseAlleles;

/**
 * Realistic Horse Genetics' features on this mod's riding (issue 202): ridden horses, donkeys and mules of every size, two
 * riders, a mob rider, its tack, items and screens from the saddle, night-blind horses, herds, breeding and saving. Forge
 * 1.20.1 only, with -Pgenetics -Ptests=genetics.
 */
public final class GeneticsTest implements ClientGameTest {
	private static final int GROUND = -60;
	private static final String MOD = "horse_colors:";

	private final List<String> report = new ArrayList<>();
	private int failures;
	private int lane;

	@Override
	public void runTest(final ClientGameTestContext ctx) {
		if (!System.getProperty("horsingaround.tests", "").contains("genetics")) {
			return;
		}
		natural(ctx);
		boolean completed = false;
		try (LogWatch watch = LogWatch.begin();
			TestSingleplayerContext world = ctx.worldBuilder()
				.adjustSettings(settings -> settings.setGameMode(WorldCreationUiState.SelectedGameMode.SURVIVAL))
				.create()) {
			final TestServerContext server = world.getServer();
			server.runCommand("time set noon");
			server.runCommand("difficulty easy");
			server.runCommand(Versions.rule("spawn_mobs") + " false");
			server.runCommand("effect give @p minecraft:resistance infinite 4 true");
			world.getConnection().waitForChunksRender();
			final TestInput input = ctx.getInput();
			for (final String id : new String[] {"horse_felinoid", "donkey", "mule"}) {
				ridden(ctx, input, world, id);
			}
			sizes(ctx, input, world);
			items(ctx, input, world);
			nightBlind(ctx, input, world);
			herd(ctx, input, world);
			mobRider(ctx, world);
			breeding(ctx, input, world);
			saved(ctx, input, world);
			wild(ctx, input, world);
			hills(ctx, input, world);
			rest(ctx, world);

			section("Log");
			final List<String> problems = watch.matching("horsingaround", "horse_colors", "sekelsta", "Exception", "moved wrongly", "moved too quickly", "was expected to be controlling");
			// (Livestock Overhaul beside it: its loot tables and recipes for mods that aren't here don't load, without this mod too.)
			problems.removeIf(line -> line.contains("dragnlivestock:") || line.contains(" tfc:"));
			problems.forEach(line -> log("  %s", line));
			check("no server corrections, exceptions or warnings from either mod", problems.isEmpty());
			completed = true;
		} finally {
			if (!completed) {
				this.failures++;
				log("INCOMPLETE: the run stopped early (see the log for the exception)");
			}
			writeReport();
		}
		TestSummary.failed(this.failures, "horsingaround-genetics-report.txt");
	}

	/** Each of its three kinds: the new controls, its gallop, a jump, the rider in the saddle. */
	private void ridden(final ClientGameTestContext ctx, final TestInput input, final TestSingleplayerContext world, final String id) {
		section("Riding its " + id);
		mount(ctx, world, id, horse -> { });
		check("gets the new controls", managed(ctx));
		check("camera switched to third person", ctx.computeOnClient(mc -> mc.options.getCameraType()) == CameraType.THIRD_PERSON_BACK);
		gallop(ctx, input, world, id);
		jump(ctx, input);
		stop(ctx, input);
		dismount(ctx, input);
	}

	/** Its smallest horse a player can ride and one big enough for two, both riders on its back at a gallop; and one too small to ride. */
	private void sizes(final ClientGameTestContext ctx, final TestInput input, final TestSingleplayerContext world) {
		section("Sizes: the smallest that can be ridden");
		mount(ctx, world, "horse_felinoid", horse -> grow(horse, h -> !h.getGenome().isMiniature() && h.getGenome().getAdultScale() < 0.98F));
		final double scale = ctx.computeOnClient(mc -> (double) genetic(mc.player.getVehicle()).getGenome().getAdultScale());
		final double wide = ctx.computeOnClient(mc -> (double) mc.player.getVehicle().getBbWidth());
		log("  scale %.2f, box %.2f wide", scale, wide);
		gallop(ctx, input, world, "small");
		stop(ctx, input);
		dismount(ctx, input);

		section("Sizes: a horse for two");
		final int x = mount(ctx, world, "horse_felinoid", horse -> grow(horse, h -> h.getGenome().isLarge()));
		final TestServerContext server = world.getServer();
		server.runCommand(String.format(Locale.ROOT, "summon minecraft:villager %d.5 %d 3 {Tags:[\"second_%d\"]}", x, GROUND, x));
		server.runCommand("ride @e[tag=second_" + x + ",limit=1] mount @e[tag=genetic_" + x + ",limit=1]");
		ctx.waitTicks(10);
		check("both are on it", ctx.computeOnClient(mc -> mc.player.getVehicle().getPassengers().size()) == 2);
		check("the player steers", ctx.computeOnClient(mc -> mc.player.getVehicle().getControllingPassenger() == mc.player));
		gallop(ctx, input, world, "two_riders");
		check("both still on it", ctx.computeOnClient(mc -> mc.player.getVehicle() == null ? 0 : mc.player.getVehicle().getPassengers().size()) == 2);
		final double apart = ctx.computeOnClient(mc -> {
			final Entity horse = mc.player.getVehicle();
			final Vec3 between = horse.getPassengers().get(0).position().subtract(horse.getPassengers().get(1).position());
			final float yaw = ((LivingEntity) horse).yBodyRot * Mth.DEG_TO_RAD;
			return between.x * -Mth.sin(yaw) + between.z * Mth.cos(yaw);
		});
		check("the second sits behind the first (blocks along the horse)", apart, 0.4, 1.2);
		// (The horse makes room for the rider in front: with the last one drawn, its neck and the front rider's fold went by the
		// one behind.)
		check("the horse's state follows the seat in front (blocks ahead of its middle)", state(ctx, s -> (double) s.seatForward), -0.3, 0.6);
		stop(ctx, input);
		dismount(ctx, input);
		server.runCommand("tp @e[type=minecraft:villager] ~ -200 ~");

		section("Sizes: a miniature");
		final int small = summon(ctx, world, "horse_felinoid", horse -> grow(horse, h -> h.getGenome().isMiniature()));
		final boolean rode = server.computeOnServer(s -> {
			final AbstractHorseGenetic horse = find(s, small);
			horse.mobInteract(s.getPlayerList().getPlayers().get(0), InteractionHand.MAIN_HAND);
			return horse.isVehicle();
		});
		check("a player can't get on it, as without this mod", !rode);
	}

	/** Its tack, items and screens, used on the horse and from the saddle. */
	private void items(final ClientGameTestContext ctx, final TestInput input, final TestSingleplayerContext world) {
		section("Items, tack and screens");
		final TestServerContext server = world.getServer();
		final int x = summon(ctx, world, "horse_felinoid", horse -> grow(horse, h -> h.getGenome().isLarge()));
		check("a carpet goes on as armour", use(server, x, "minecraft:red_carpet", h -> h.getArmor().is(net.minecraft.world.item.Items.RED_CARPET)));
		server.runOnServer(s -> find(s, x).getHorseChest().setItem(1, ItemStack.EMPTY));
		check("its netherite armour goes on", use(server, x, MOD + "netherite_horse_armor", h -> h.getArmor().getItem() == item(MOD + "netherite_horse_armor")));
		final boolean male = server.computeOnServer(s -> find(s, x).isMale());
		check("its gender change potion works", use(server, x, MOD + "gender_change_item", h -> h.isMale() != male));
		check("its infertility potion works", use(server, x, MOD + "infertility_potion", h -> !h.isFertile()));
		check("its fertility potion works", use(server, x, MOD + "fertility_potion", AbstractHorseGenetic::isFertile));
		use(server, x, "minecraft:book", h -> true);
		check("a book becomes its gene book", server.computeOnServer(s -> s.getPlayerList().getPlayers().get(0).getInventory().hasAnyMatching(i -> i.getItem() == item(MOD + "gene_book"))));
		server.runCommand("ride @p mount @e[tag=genetic_" + x + ",limit=1]");
		ctx.waitFor(mc -> mc.player.getVehicle() != null);
		ctx.waitTicks(5);
		ride(ctx, input);
		shot(ctx, world, "armour");
		stop(ctx, input);
		input.pressKey(o -> o.keyInventory);
		ctx.waitTicks(5);
		check("the inventory key opens its screen from the saddle", "HorseGui".equals(screen(ctx)));
		ctx.takeScreenshot("genetics_inventory");
		ctx.runOnClient(mc -> mc.player.closeContainer());
		ctx.waitTicks(5);
		server.runOnServer(s -> {
			final ServerPlayer player = s.getPlayerList().getPlayers().get(0);
			for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
				if (player.getInventory().getItem(i).getItem() == item(MOD + "gene_book")) {
					final ItemStack book = player.getInventory().getItem(i);
					player.getInventory().setItem(i, ItemStack.EMPTY);
					player.setItemInHand(InteractionHand.MAIN_HAND, book);
				}
			}
		});
		ctx.waitTicks(5);
		input.pressKey(o -> o.keyUse);
		ctx.waitTicks(5);
		check("its gene book opens from the saddle", "GeneBookScreen".equals(screen(ctx)));
		ctx.takeScreenshot("genetics_book");
		ctx.runOnClient(mc -> mc.setScreen(null));
		ctx.waitTicks(5);
		server.runCommand("item replace entity @p weapon.mainhand with minecraft:air");
		dismount(ctx, input);

		final int chest = summon(ctx, world, "donkey", horse -> grow(horse, h -> !h.getGenome().isMiniature()));
		check("its donkey takes a chest", use(server, chest, "minecraft:chest", AbstractHorseGenetic::hasChest));
		check("and an axe takes it off", use(server, chest, "minecraft:iron_axe", h -> !h.hasChest()));
	}

	/**
	 * A horse with two leopard genes sees nothing in the dark, and its speed drops to 0.4 of its own: this mod's gaits follow.
	 * (By day too, on any solid ground, with or without this mod: it reads the light inside the block underfoot.)
	 */
	private void nightBlind(final ClientGameTestContext ctx, final TestInput input, final TestSingleplayerContext world) {
		section("A night-blind horse in the dark");
		final TestServerContext server = world.getServer();
		mount(ctx, world, "horse_felinoid", horse -> {
			grow(horse, h -> !h.getGenome().isMiniature());
			horse.getGenome().setAllele(Gene.leopard, 0, HorseAlleles.LEOPARD);
			horse.getGenome().setAllele(Gene.leopard, 1, HorseAlleles.LEOPARD);
		});
		server.runCommand("time set midnight");
		ctx.waitTicks(20);
		final double share = ctx.computeOnClient(mc -> {
			final LivingEntity horse = (LivingEntity) mc.player.getVehicle();
			return horse.getAttributeValue(Attributes.MOVEMENT_SPEED) / horse.getAttributeBaseValue(Attributes.MOVEMENT_SPEED);
		});
		check("its speed drops (share of its own)", share, 0.35, 0.45);
		gallop(ctx, input, world, "night");
		stop(ctx, input);
		server.runCommand("time set noon");
		dismount(ctx, input);
	}

	/** Its herds follow a ridden horse; and with its ground tie on, a saddled horse stays where it is left. */
	private void herd(final ClientGameTestContext ctx, final TestInput input, final TestSingleplayerContext world) {
		section("Herds and ground tie");
		final TestServerContext server = world.getServer();
		final int x = mount(ctx, world, "horse_felinoid", horse -> {
			grow(horse, h -> h.getGenome().isLarge());
			horse.setMale(false);
		});
		server.runCommand(String.format(Locale.ROOT, "summon %shorse_felinoid %d.5 %d 5.5 {Tags:[\"follower\"],gender:0b}", MOD, x, GROUND));
		server.runOnServer(s -> s.overworld().getAllEntities().forEach(e -> {
			if (e.entityTags().contains("follower")) {
				grow((AbstractHorseGenetic) e, h -> !h.getGenome().isLarge());
				((LivingEntity) e).getAttribute(Attributes.MAX_HEALTH).setBaseValue(10.0);
			} else if (e.entityTags().contains("genetic_" + x)) {
				((LivingEntity) e).getAttribute(Attributes.MAX_HEALTH).setBaseValue(30.0);
				// (For its first 20 s, a horse of its counts as driving a rival off, and none follows it.)
				e.tickCount += 1000;
			}
		}));
		input.lookAt(180.0F, 10.0F);
		input.holdKey(o -> o.keyUp);
		ctx.waitTicks(200);
		stop(ctx, input);
		ctx.waitTicks(100);
		final double gone = ctx.computeOnClient(mc -> Math.abs(mc.player.getVehicle().getZ()));
		final double behind = server.computeOnServer(s -> {
			for (final Entity e : s.overworld().getAllEntities()) {
				if (e.entityTags().contains("follower")) {
					return (double) e.distanceTo(find(s, x));
				}
			}
			return 999.0;
		});
		log("  rode %.1f blocks", gone);
		check("its herd follows the ridden horse (blocks behind)", behind, 0.0, 20.0);
		HorseConfig.COMMON.enableGroundTie.set(true);
		dismount(ctx, input);
		final Vec3 left = server.computeOnServer(s -> find(s, x).position());
		server.runCommand("kill @e[tag=follower]");
		ctx.waitTicks(400);
		check("ground tied, it stays where it is left (blocks strayed)", server.computeOnServer(s -> find(s, x).position().distanceTo(left)), 0.0, 1.0);
		HorseConfig.COMMON.enableGroundTie.set(false);
	}

	/** Its villagers ride: a mob rider steers by its own mind and sits on the horse; none of this mod's riding. */
	private void mobRider(final ClientGameTestContext ctx, final TestSingleplayerContext world) {
		section("A villager riding");
		final TestServerContext server = world.getServer();
		final int x = summon(ctx, world, "horse_felinoid", horse -> grow(horse, h -> h.getGenome().isLarge()));
		server.runCommand(String.format(Locale.ROOT, "summon minecraft:villager %d.5 %d 3 {Tags:[\"villager_%d\"]}", x, GROUND, x));
		server.runCommand("ride @e[tag=villager_" + x + ",limit=1] mount @e[tag=genetic_" + x + ",limit=1]");
		ctx.waitTicks(200);
		check("still on after 10 s", server.computeOnServer(s -> find(s, x).isVehicle()));
		check("the horse keeps its full box", server.computeOnServer(s -> !((RideStateHolder) find(s, x)).horsingaround$ride().narrow));
		final double moved = server.computeOnServer(s -> find(s, x).position().distanceTo(new Vec3(x + 0.5, GROUND, 0.5)));
		log("  moved %.1f blocks", moved);
	}

	/** A mare ridden while pregnant gives birth on time; the foal is hers and can't be ridden. */
	private void breeding(final ClientGameTestContext ctx, final TestInput input, final TestSingleplayerContext world) {
		section("Breeding: a mare ridden while pregnant");
		final TestServerContext server = world.getServer();
		HorseConfig.BREEDING.pregnancyLength.set(100);
		final int x = mount(ctx, world, "horse_felinoid", horse -> {
			grow(horse, h -> h.getGenome().isLarge());
			horse.setMale(false);
			horse.setFertile(true);
		});
		server.runCommand(String.format(Locale.ROOT, "summon %shorse_felinoid %d.5 %d 0.5 {Tame:1b,gender:1b,Tags:[\"sire\"]}", MOD, x + 3, GROUND));
		final boolean pregnant = server.computeOnServer(s -> {
			final AbstractHorseGenetic mare = find(s, x);
			AbstractHorseGenetic sire = null;
			for (final Entity e : s.overworld().getAllEntities()) {
				sire = e.entityTags().contains("sire") ? (AbstractHorseGenetic) e : sire;
			}
			mare.setInLove(null);
			sire.setInLove(null);
			mare.spawnChildFromBreeding(s.overworld(), sire);
			return mare.isPregnant();
		});
		check("she is pregnant", pregnant);
		input.lookAt(180.0F, 10.0F);
		input.holdKey(o -> o.keyUp);
		ctx.waitTicks(130);
		stop(ctx, input);
		final int foals = server.computeOnServer(s -> {
			int found = 0;
			for (final Entity e : s.overworld().getAllEntities()) {
				found += e instanceof AbstractHorseGenetic h && h.isBaby() ? 1 : 0;
			}
			return found;
		});
		check("the foal is born while she is ridden", foals, 1, 3);
		check("the rider is still on her", ctx.computeOnClient(mc -> mc.player.getVehicle() != null));
		shot(ctx, world, "foal");
		dismount(ctx, input);
	}

	/** What needs no rider: a foal with lethal white, its potion brewed, its eggs, and the horses of a village's pens. */
	private void rest(final ClientGameTestContext ctx, final TestSingleplayerContext world) {
		final TestServerContext server = world.getServer();
		section("Lethal white");
		server.runCommand("kill @e[type=!player]");
		final int x = summon(ctx, world, "horse_felinoid", horse -> {
			horse.getGenome().setAllele(Gene.frame, 0, 1);
			horse.getGenome().setAllele(Gene.frame, 1, 1);
		});
		ctx.waitTicks(400);
		check("it doesn't live", !server.computeOnServer(s -> {
			for (final Entity e : s.overworld().getAllEntities()) {
				if (e.entityTags().contains("genetic_" + x) && e.isAlive()) {
					return true;
				}
			}
			return false;
		}));

		section("Brewing, eggs, village pens");
		check("its infertility potion brews", server.computeOnServer(s -> {
			for (final net.minecraft.world.item.alchemy.Potion potion : BuiltInRegistries.POTION) {
				final ItemStack bottle = net.minecraft.world.item.alchemy.PotionUtils.setPotion(new ItemStack(item("minecraft:potion")), potion);
				for (final net.minecraft.world.item.Item with : BuiltInRegistries.ITEM) {
					final ItemStack made = net.minecraftforge.common.brewing.BrewingRecipeRegistry.getOutput(bottle, new ItemStack(with));
					if (!made.isEmpty() && BuiltInRegistries.ITEM.getKey(made.getItem()).toString().equals(MOD + "infertility_potion")) {
						return true;
					}
				}
			}
			return false;
		}));
		for (final net.minecraft.world.item.Item egg : BuiltInRegistries.ITEM) {
			final String id = BuiltInRegistries.ITEM.getKey(egg).toString();
			if (id.startsWith(MOD) && egg instanceof net.minecraft.world.item.SpawnEggItem) {
				server.runCommand("kill @e[type=!player]");
				server.runOnServer(s -> {
					final ServerPlayer player = s.getPlayerList().getPlayers().get(0);
					final net.minecraft.core.BlockPos ground = new net.minecraft.core.BlockPos(x, GROUND - 1, 0);
					player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(egg));
					player.getMainHandItem().useOn(new net.minecraft.world.item.context.UseOnContext(player, InteractionHand.MAIN_HAND,
						new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(ground), net.minecraft.core.Direction.UP, ground, false)));
				});
				ctx.waitTicks(10);
				check(id + " brings " + horses(server), horses(server).startsWith(MOD));
			}
		}
		for (int i = 1; i <= 5; i++) {
			server.runCommand("kill @e[type=!player]");
			server.runCommand(String.format(Locale.ROOT, "place template minecraft:village/common/animals/horses_%d %d %d 0", i, x, GROUND));
			ctx.waitTicks(10);
			final String there = horses(server);
			check("village pen " + i + " has " + there, there.contains(MOD) && !there.contains("minecraft:"));
		}
		server.runCommand("kill @e[type=!player]");
	}

	private static String horses(final TestServerContext server) {
		return server.computeOnServer(s -> {
			final StringBuilder types = new StringBuilder();
			for (final Entity e : s.overworld().getAllEntities()) {
				types.append(e instanceof net.minecraft.world.entity.animal.horse.AbstractHorse ? BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()) + " " : "");
			}
			return types.toString();
		});
	}

	/** Its horses live in a new world, in place of vanilla's (Livestock beside it puts its own there). */
	private void natural(final ClientGameTestContext ctx) {
		section("A natural world");
		HorseConfig.SPAWN.convertVanillaHorses.set(false);
		HorseConfig.SPAWN.convertVanillaDonkeys.set(false);
		try (TestSingleplayerContext world = ctx.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
			settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
			settings.setSeed("201");
		}).create()) {
			final TestServerContext server = world.getServer();
			final StringBuilder all = new StringBuilder();
			for (final String biome : new String[] {"plains", "savanna", "sunflower_plains"}) {
				for (int far = 0; far < 3; far++) {
					final int way = far;
					server.runOnServer(s -> {
						final var from = s.getPlayerList().getPlayers().get(0).blockPosition().offset(way * 600, 0, way * 600);
						final var found = s.overworld().findClosestBiome3d(b -> b.unwrapKey().isPresent() && b.unwrapKey().get().toString().endsWith("minecraft:" + biome + "]"), from, 6400, 32, 64);
						if (found != null) {
							s.getPlayerList().getPlayers().get(0).teleportTo(found.getFirst().getX(), 140.0, found.getFirst().getZ());
						}
					});
					ctx.waitTicks(100);
					world.getConnection().waitForChunksRender();
					all.append(horses(server));
				}
			}
			log("  %s", all);
			check("no vanilla horse or donkey lives there", !all.toString().contains("minecraft:"));
			check("its own do, or Livestock's", all.toString().contains(MOD) || all.toString().contains("dragnlivestock:"));
		}
	}

	/** What its horses do by themselves, by its settings: thrown by a monster, a rival driven off, vanilla's horses turned into its own, a foal grown, wild ones breeding. */
	private void wild(final ClientGameTestContext ctx, final TestInput input, final TestSingleplayerContext world) {
		section("Spooked by a monster");
		final TestServerContext server = world.getServer();
		HorseConfig.COMMON.spookyHorses.set(true);
		final int spooked = mount(ctx, world, "horse_felinoid", horse -> grow(horse, h -> !h.getGenome().isMiniature()));
		check("this mod rides it", managed(ctx));
		server.runCommand(String.format(Locale.ROOT, "summon minecraft:husk %d.5 %d -4.5 {NoAI:1b,Tags:[\"scare\"]}", spooked, GROUND));
		boolean thrown = false;
		for (int i = 0; i < 100 && !thrown; i++) {
			ctx.waitTick();
			thrown = ctx.computeOnClient(mc -> mc.player.getVehicle() == null);
		}
		check("it throws its rider", thrown);
		server.runCommand("kill @e[tag=scare]");
		HorseConfig.COMMON.spookyHorses.set(false);
		if (!thrown) {
			dismount(ctx, input);
		}

		section("Rival stallions");
		final int x = summon(ctx, world, "horse_felinoid", horse -> {
			grow(horse, h -> !h.getGenome().isMiniature());
			horse.setMale(true);
			horse.setFertile(true);
			horse.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40.0);
		});
		server.runCommand(String.format(Locale.ROOT, "summon %shorse_felinoid %d.5 %d 2.5 {gender:0b,NoAI:1b,Tags:[\"mare\"]}", MOD, x + 2, GROUND));
		server.runCommand(String.format(Locale.ROOT, "summon %shorse_felinoid %d.5 %d 5.5 {gender:1b,Tags:[\"rival\"]}", MOD, x + 4, GROUND));
		server.runOnServer(s -> {
			find(s, x).tickCount += 1000;
			grow(genetic(named(s, "mare")), h -> !h.getGenome().isMiniature());
			genetic(named(s, "mare")).setFertile(true);
			grow(genetic(named(s, "rival")), h -> !h.getGenome().isMiniature());
			genetic(named(s, "rival")).setFertile(true);
			genetic(named(s, "rival")).getAttribute(Attributes.MAX_HEALTH).setBaseValue(15.0);
			named(s, "rival").tickCount += 1000;
		});
		double furthest = 0.0;
		for (int i = 0; i < 40; i++) {
			ctx.waitTicks(10);
			furthest = Math.max(furthest, server.computeOnServer(s -> (double) named(s, "rival").distanceTo(named(s, "mare"))));
		}
		check("the stronger drives the other from the mare (blocks)", furthest, 10.0, 200.0);
		server.runCommand("kill @e[type=!player]");

		section("Vanilla's horses into its own");
		HorseConfig.SPAWN.convertVanillaHorses.set(true);
		HorseConfig.SPAWN.convertVanillaDonkeys.set(true);
		HorseConfig.SPAWN.convertVanillaMules.set(true);
		for (final String type : new String[] {"horse", "donkey", "mule"}) {
			server.runCommand(String.format(Locale.ROOT, "summon minecraft:%s %d.5 %d 0.5 {Tame:1b,%s}", type, x, GROUND, Versions.saddle()));
			ctx.waitTicks(10);
			final String now = server.computeOnServer(s -> {
				final StringBuilder types = new StringBuilder();
				for (final Entity e : s.overworld().getAllEntities()) {
					types.append(e instanceof net.minecraft.world.entity.animal.horse.AbstractHorse h ? BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()) + (h.isTamed() ? " tame" : "") : "");
				}
				return types.toString();
			});
			check("vanilla's " + type + " is now " + now, now.startsWith(MOD) && now.endsWith(" tame"));
			server.runCommand("kill @e[type=!player]");
			ctx.waitTicks(3);
		}
		HorseConfig.SPAWN.convertVanillaHorses.set(false);
		HorseConfig.SPAWN.convertVanillaDonkeys.set(false);
		HorseConfig.SPAWN.convertVanillaMules.set(false);

		section("A foal grown");
		final int foal = summon(ctx, world, "horse_felinoid", horse -> {
			grow(horse, h -> !h.getGenome().isMiniature());
			horse.setAge(-60);
		});
		check("a foal to start with", server.computeOnServer(s -> find(s, foal).isBaby()));
		ctx.waitTicks(80);
		check("grown", server.computeOnServer(s -> !find(s, foal).isBaby()));
		server.runCommand("ride @p mount @e[tag=genetic_" + foal + ",limit=1]");
		ctx.waitTicks(10);
		check("ridden this mod's way", managed(ctx));
		dismount(ctx, input);
		server.runCommand("kill @e[type=!player]");

		section("Wild ones breeding by themselves");
		HorseConfig.BREEDING.autobreeding.set(true);
		server.runCommand(String.format(Locale.ROOT, "summon %shorse_felinoid %d.5 %d 0.5 {gender:0b,Tags:[\"mare\"]}", MOD, foal, GROUND));
		server.runCommand(String.format(Locale.ROOT, "summon %shorse_felinoid %d.5 %d 3.5 {gender:1b,Tags:[\"rival\"]}", MOD, foal, GROUND));
		server.runOnServer(s -> {
			for (final String one : new String[] {"mare", "rival"}) {
				grow(genetic(named(s, one)), h -> !h.getGenome().isMiniature());
				genetic(named(s, one)).setFertile(true);
			}
		});
		boolean bred = false;
		for (int i = 0; i < 400 && !bred; i++) {
			bred = server.computeOnServer(s -> {
				final AbstractHorseGenetic she = genetic(named(s, "mare"));
				// (It asks once in 800 ticks, and then one time in twenty.)
				she.tickCount = she.tickCount / 800 * 800 + 799;
				return she.isInLove() || she.isPregnant();
			});
			ctx.waitTick();
		}
		check("a mare and a stallion find each other", bred);
		HorseConfig.BREEDING.autobreeding.set(false);
		server.runCommand("kill @e[type=!player]");
	}

	private static Entity named(final net.minecraft.server.MinecraftServer server, final String tag) {
		for (final Entity e : server.overworld().getAllEntities()) {
			if (e.entityTags().contains(tag)) {
				return e;
			}
		}
		throw new IllegalStateException("No " + tag);
	}

	/** Trotted and galloped over a hill of blocks and one of stairs: no leg out through the back. */
	private void hills(final ClientGameTestContext ctx, final TestInput input, final TestSingleplayerContext world) {
		section("Hills");
		final Map<String, Consumer<AbstractHorseGenetic>> kinds = new LinkedHashMap<>();
		kinds.put("large", horse -> grow(horse, h -> h.getGenome().isLarge()));
		kinds.put("small", horse -> grow(horse, h -> !h.getGenome().isLarge() && !h.getGenome().isMiniature()));
		kinds.put("donkey", horse -> { });
		kinds.forEach((name, make) -> {
			for (final int gait : new int[] {RideTuning.TROT, RideTuning.GALLOP}) {
				mount(ctx, world, name.equals("donkey") ? "donkey" : "horse_felinoid", make);
				HillRide.over(ctx, world, gait, "genetics_hill_" + name, this::check);
				dismount(ctx, input);
			}
		});
	}

	/** Ridden, saved and loaded again, the horse has the genes, sex, tack and stats it had. */
	private void saved(final ClientGameTestContext ctx, final TestInput input, final TestSingleplayerContext world) {
		section("Saving a ridden horse");
		final int x = mount(ctx, world, "horse_felinoid", horse -> grow(horse, h -> !h.getGenome().isMiniature()));
		ride(ctx, input);
		stop(ctx, input);
		final String changed = world.getServer().computeOnServer(s -> {
			final AbstractHorseGenetic horse = find(s, x);
			final CompoundTag before = horse.saveWithoutId(new CompoundTag());
			final AbstractHorseGenetic loaded = (AbstractHorseGenetic) horse.getType().create(s.overworld());
			loaded.load(before);
			final CompoundTag after = loaded.saveWithoutId(new CompoundTag());
			final StringBuilder different = new StringBuilder();
			for (final String key : new String[] {"Genes", "Random", "gender", "fertile", "mother_size", "SaddleItem", "Attributes", "true_age"}) {
				// (The attributes come in no set order.)
				if (!(before.get(key) instanceof ListTag was && after.get(key) instanceof ListTag is ? new HashSet<>(was).equals(new HashSet<>(is)) : Objects.equals(before.get(key), after.get(key)))) {
					different.append(key).append(" ").append(before.get(key)).append(" -> ").append(after.get(key)).append("; ");
				}
			}
			return different.toString();
		});
		check("nothing of its is lost" + (changed.isEmpty() ? "" : ": " + changed), changed.isEmpty());
		dismount(ctx, input);
	}

	// ---- helpers ----

	/** Draws genes at random, of any of its breeds, until the horse is what's wanted. */
	private static void grow(final AbstractHorseGenetic horse, final Predicate<AbstractHorseGenetic> wanted) {
		for (int i = 0; i < 4000; i++) {
			if (wanted.test(horse)) {
				horse.refreshDimensions();
				return;
			}
			// (Its size comes partly from its mother's.)
			horse.setMotherSize(0.7F + horse.getRandom().nextFloat() * 0.9F);
			final CompoundTag data = horse.saveWithoutId(new CompoundTag());
			data.remove("Genes");
			data.remove("Breed");
			horse.readAdditionalSaveData(data);
			horse.setMotherSize(0.7F + horse.getRandom().nextFloat() * 0.9F);
		}
		throw new IllegalStateException("No horse like that in 4000");
	}

	private static AbstractHorseGenetic genetic(final Entity horse) {
		return (AbstractHorseGenetic) horse;
	}

	private static AbstractHorseGenetic find(final net.minecraft.server.MinecraftServer server, final int x) {
		for (final Entity e : server.overworld().getAllEntities()) {
			if (e.entityTags().contains("genetic_" + x)) {
				return (AbstractHorseGenetic) e;
			}
		}
		throw new IllegalStateException("The horse of lane " + x + " is gone");
	}

	private static net.minecraft.world.item.Item item(final String id) {
		return BuiltInRegistries.ITEM.get(new Identifier(id));
	}

	/** Uses an item on the horse, as a right click does, and asks what came of it. */
	private static boolean use(final TestServerContext server, final int x, final String id, final Predicate<AbstractHorseGenetic> result) {
		return server.computeOnServer(s -> {
			final ServerPlayer player = s.getPlayerList().getPlayers().get(0);
			final AbstractHorseGenetic horse = find(s, x);
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item(id)));
			player.interactOn(horse, InteractionHand.MAIN_HAND);
			player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			return result.test(horse);
		});
	}

	private int summon(final ClientGameTestContext ctx, final TestSingleplayerContext world, final String id, final Consumer<AbstractHorseGenetic> make) {
		final TestServerContext server = world.getServer();
		final int x = 20 + 24 * this.lane++;
		server.runCommand(String.format(Locale.ROOT, "tp @p %d %d 4 180 10", x, GROUND));
		ctx.waitTicks(5);
		world.getConnection().waitForChunksRender();
		server.runCommand("kill @e[type=minecraft:armor_stand]");
		server.runCommand(String.format(Locale.ROOT, "summon %s%s %d.5 %d 0.5 {Tame:1b,%s,Rotation:[180f,0f],Tags:[\"genetic_%d\"]}", MOD, id, x, GROUND, Versions.saddle(), x));
		server.runOnServer(s -> make.accept(find(s, x)));
		ctx.waitTicks(5);
		return x;
	}

	private int mount(final ClientGameTestContext ctx, final TestSingleplayerContext world, final String id, final Consumer<AbstractHorseGenetic> make) {
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		final int x = summon(ctx, world, id, make);
		for (int attempt = 0; attempt < 10 && !ctx.computeOnClient(mc -> mc.player.getVehicle() != null); attempt++) {
			world.getServer().runCommand("ride @p mount @e[tag=genetic_" + x + ",limit=1]");
			ctx.waitTicks(5);
		}
		ctx.waitFor(mc -> mc.player.getVehicle() != null);
		ctx.waitTicks(5);
		return x;
	}

	private static boolean managed(final ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> mc.player.getVehicle() instanceof RideStateHolder holder && holder.horsingaround$managed());
	}

	private static <T> T state(final ClientGameTestContext ctx, final Function<RideState, T> read) {
		return ctx.computeOnClient(mc -> read.apply(((RideStateHolder) mc.player.getVehicle()).horsingaround$ride()));
	}

	/** From a stand to a gallop, the keys left held. */
	private static void ride(final ClientGameTestContext ctx, final TestInput input) {
		input.lookAt(180.0F, 10.0F);
		input.holdKey(o -> o.keyUp);
		ctx.waitTicks(2);
		for (int i = 0; i < 3; i++) {
			input.pressKey(o -> o.keySprint);
			ctx.waitTicks(6);
		}
		ctx.waitTicks(50);
	}

	/** To a gallop: at its own speed, and the rider in the saddle as drawn. */
	private void gallop(final ClientGameTestContext ctx, final TestInput input, final TestSingleplayerContext world, final String name) {
		ride(ctx, input);
		final double attribute = ctx.computeOnClient(mc -> ((LivingEntity) mc.player.getVehicle()).getAttributeValue(Attributes.MOVEMENT_SPEED));
		final double top = attribute * RideTuning.TERMINAL_VELOCITY_FACTOR * RideTuning.GAIT_SPEED[RideTuning.GALLOP];
		double total = 0.0;
		for (int i = 0; i < 10; i++) {
			ctx.waitTick();
			total += ctx.computeOnClient(mc -> {
				final Entity v = mc.player.getVehicle();
				return v == null ? 0.0 : Math.hypot(v.getX() - v.xo, v.getZ() - v.zo);
			});
		}
		check("gallops at its own top speed (blocks/tick)", total / 10.0, top * 0.85, top * 1.15);
		check("gait is gallop", state(ctx, s -> s.gait) == RideTuning.GALLOP);
		shot(ctx, world, name);
	}

	private void jump(final ClientGameTestContext ctx, final TestInput input) {
		final double ground = ctx.computeOnClient(mc -> mc.player.getVehicle().getY());
		input.pressKey(o -> o.keyJump);
		double highest = 0.0;
		for (int i = 0; i < 15; i++) {
			ctx.waitTick();
			highest = Math.max(highest, ctx.computeOnClient(mc -> mc.player.getVehicle().getY()) - ground);
		}
		check("jumps on a press (height, blocks)", highest, 0.8, 5.5);
	}

	private static void stop(final ClientGameTestContext ctx, final TestInput input) {
		input.releaseKey(o -> o.keyUp);
		input.pressKey(o -> o.keyDown);
		ctx.waitTicks(60);
	}

	private void dismount(final ClientGameTestContext ctx, final TestInput input) {
		input.releaseKey(o -> o.keyUp);
		input.holdKeyFor(o -> o.keyShift, 3);
		ctx.waitTicks(5);
		check("dismounts with sneak", ctx.computeOnClient(mc -> mc.player.getVehicle() == null));
	}

	private static String screen(final ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> mc.screen == null ? "none" : mc.screen.getClass().getSimpleName());
	}

	/** The horse from its side, without the HUD. */
	private static void shot(final ClientGameTestContext ctx, final TestSingleplayerContext world, final String name) {
		ModShots.side(ctx, world, "genetics_" + name);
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
		System.out.println("[genetics-test] " + line);
	}

	private void writeReport() {
		final Path file = TestEnv.gameDir().resolve("horsingaround-genetics-report.txt");
		try {
			Files.write(file, this.report);
		} catch (final IOException e) {
			throw new RuntimeException("Could not write " + file, e);
		}
	}
}
