package dev.horsingaround.smoke;

import dev.horsingaround.client.config.HorseSettingsScreen;
import com.mojang.logging.LogUtils;
import dev.horsingaround.ride.RideState;
import dev.horsingaround.ride.RideStateHolder;
import dev.horsingaround.ride.RideTuning;
import java.io.File;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Locale;
import java.util.function.Consumer;
//? if fabric {
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
//?} elif neoforge {
/*import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
*///?} elif >=1.21.6 {
/*import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
*///?} else {
/*import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.common.Mod;
*///?}
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import org.slf4j.Logger;

/**
 * Smoke test for the whole mod on any Minecraft version (./gradlew runSmoke): a client tick state machine that makes a
 * flat world, rides a horse through a stand, a walk, a gallop, a jump and a stop with simulated keys, and takes
 * screenshots from the side and as the rider, then of a row of leashed mobs and a cow on the player's own lead. Only
 * active with -Dhorsingaround.smoke=true. It logs "Horsing Around smoke test passed" or "... failed" and quits; the
 * Gradle task checks the log.
 *
 * <p>Vanilla draws the local player only through the camera it is the camera entity of, so the side views of the rider
 * are the player's own third-person camera turned a quarter turn: for each frame after a tick the player's view yaw is
 * 90 degrees off (the camera stands at the horse's side, at the distance the mod's riding camera keeps) and tipped down,
 * and before the next tick it is put back, so the ride itself never sees it. Views of anything else (the row of mobs) are from a
 * marker entity that is not in the world.
 */
//? if fabric {
public final class SmokeTest implements ClientModInitializer {
//?} elif neoforge {
/*@Mod(value = "horsingaround_smoke", dist = Dist.CLIENT)
public final class SmokeTest {
*///?} else {
/*@Mod("horsingaround_smoke")
public final class SmokeTest {
*///?}
	private static final Logger LOGGER = LogUtils.getLogger();

	private static final String WORLD = "smoke";
	private static final long SEED = 20261014L;
	/** The whole run, in client ticks (a stuck phase fails instead of hanging). */
	private static final int MAX_TICKS = 9000;
	/** -PsmokeWithoutMod: the same scene with this mod turned off, to see what the game and the animation stack do alone. */
	private static final boolean WITHOUT_MOD = Boolean.getBoolean("horsingaround.smoke.withoutMod");
	/**
	 * -PepicFight (the builds Epic Fight ships for): the run with Epic Fight installed, which draws the player itself in its
	 * own mode, the one a player starts in. =vanilla: in its other mode, where the game draws the player. =attack: with a
	 * sword, swung at a gallop (epic-fight-attack.png). =switch: instead of the ride, what the rider holds changes. =bow:
	 * instead of the ride, a bow is shot from the saddle.
	 */
	private static final String EPIC_FIGHT = System.getProperty("horsingaround.smoke.epicFight");
	/** =switch (and a played game): the hotbar slots taken in turn, from an empty hand: a sword, a bow, the empty hand, an axe, the sword. */
	private static final int[] SWITCH_SLOTS = {1, 2, 0, 3, 1};
	/** =bow: each shot's view, degrees right of the horse's heading and down; ticks a shot; how far off the crosshair's target an arrow may fly, and off the view Epic Fight's model may face. */
	private static final float[] BOW_TURNS = {50.0F, -70.0F};
	private static final float BOW_PITCH = 12.0F;
	private static final int BOW_TICKS = 80;
	private static final float BOW_OFF_SIDE = 3.0F;
	private static final float BOW_OFF_DROP = 5.0F;
	private static final float BOW_OFF_MODEL = 5.0F;
	/**
	 * -Pmusket (NeoForge 1.21.1): with ewewukek's Musket Mod, the rider holding a loaded musket, pistols and cartridges at
	 * hand. For -PsmokePlay: the aim itself is the client tests' (-Ptests=ride -Psections=hands).
	 */
	private static final boolean MUSKET = Boolean.getBoolean("horsingaround.smoke.musket");
	/**
	 * -Dhorsingaround.smoke.wild=seed: instead of the run on the flat, a long ride over a normal world of that seed (a
	 * gallop with turns and jumps, wherever it leads), for the server corrections only natural ground brings out.
	 */
	private static final String WILD = System.getProperty("horsingaround.smoke.wild");
	private static final int WILD_TICKS = 2400;
	/**
	 * -Picy (the builds Icy's Better Horses ships for, below 26.3, where the compat runs have it): instead of
	 * the usual ride, one of Icy's carts behind the horse, its rider as drawn looking back, at a gallop
	 * and in a turn (screenshots/icy-*.png).
	 */
	private static final boolean ICY = Boolean.getBoolean("horsingaround.smoke.icy");
	private static final String[] ICY_SHOTS = {"icy-01-cart.png", "icy-02-looking-back.png", "icy-03-lean.png", "icy-04-turn-side.png", "icy-05-turn-back.png"};
	/**
	 * -PsmokeCloseUp (=degrees: how far the view turns, 90 from the side by default, 150 nearly from the front): the same
	 * run on a large window at a narrow view, with a shot every tick of the moments the head and bridle work hardest
	 * (screenshots/closeup-*.png; the head is off centre, crop to it) and the neck's numbers in the log.
	 */
	private static final String CLOSE_UP = System.getProperty("horsingaround.smoke.closeUp");
	/**
	 * -PsmokePlay: the scene and no test, to play a build by hand. Once the player is in the saddle (with -Picy, driving a
	 * cart hitched behind the horse) the game is theirs. =check: a screenshot from there (play-check.png), then the game quits.
	 */
	private static final String PLAY = System.getProperty("horsingaround.smoke.play");
	private static final float SIDE_TURN = CLOSE_UP == null || CLOSE_UP.isEmpty() ? 90.0F : Float.parseFloat(CLOSE_UP);
	private static final int CLOSE_UP_FOV = 50;

	private static final int FOV = 70;
	/**
	 * The side views of the rider: a narrower view, tipped down so the hooves and the ground are in it. The riding camera
	 * keeps farther from a fast horse, so the view is wider when the horse stands and narrower at a gallop.
	 */
	private static final int SIDE_FOV_STILL = 74;
	private static final int SIDE_FOV_WALK = 64;
	private static final int SIDE_FOV_GALLOP = 52;
	private static final float SIDE_PITCH = 14.0F;
	/** Ticks a key stays down for a tap (the mod reads the click, vanilla the held key). */
	private static final int TAP_TICKS = 3;

	private enum Phase {
		TITLE, LOADING, BUILD, SETTLE, STAND, WALK, GALLOP, JUMP, STOP, REAR, RIDER, ROUGH, WILD, ICY, PLAY, SWITCH, BOW, DISMOUNT, FENCE, LEAD, SETTINGS, FINISH
	}

	private static final String[] SHOTS = {
		"01-stand.png", "02-walk.png", "03-gallop.png", "04-jump.png", "05-stopped.png", "06-first-person.png",
		"07-third-person-back.png", "08-fence-front.png", "09-fence-side.png", "10-lead-cow.png", "11-lead-llama.png", "12-lead-horse.png",
		"13-player-lead.png", "14-rough-slab.png", "15-rough-stairs.png", "16-rough-uneven.png", "17-rough-gallop.png", "18-rearing.png",
		"19-settings-camera.png", "20-settings-comfort.png", "21-settings-hat.png"
	};

	private final Meter meter = new Meter();
	private Phase phase = Phase.TITLE;
	/** Ticks spent in the phase (counted from 0 in its first tick). */
	private int t;
	private int total;
	/** Counts down to quitting once the run is over (leaves the screenshots time to be written). */
	private int exitIn = -1;
	/** -PsmokePlay: the scene is set and the player has the game. */
	private boolean handedOver;
	/** With Epic Fight: ticks the rider was drawn by the wrong one of the two, Epic Fight (in its own mode) and the game (in its other). */
	private int wrongModel;
	/** =bow: where the view was turned to, the way from the eyes to the crosshair's target (yaw, pitch), and the arrows already judged. */
	private float bowView;
	private final float[] bowAim = new float[2];
	private String bowFault = "";
	private final float[] bowChest = new float[BOW_TURNS.length];
	private final java.util.Set<Integer> bowSeen = new java.util.HashSet<>();
	private Minecraft minecraft;
	private MinecraftServer server;
	private Entity horse;
	private float seatRestForward;
	private float seatRestUp;
	private Marker marker;
	/** Whether frames show the rider from the side (see the class comment), and the real view while they do. */
	private boolean sideView;
	private boolean viewTurned;
	/** The real yaw, head yaw and pitch (and last tick's) while the view is turned: the camera follows the head. */
	private final float[] realView = new float[6];
	private KeyMapping tapped;
	private int releaseAt;
	// Measurements across phases.
	private double walkSpeed;
	private double gallopSpeed;
	private double jumpHeight;
	private float cartLean;
	private float cartAngle;
	private float cartBounce;
	private boolean icyModelRidden;
	private int airTicks;
	private int stillTicks;
	private int roughStage;
	private int closeUpFrame;
	// A job running on the server thread.
	private volatile boolean jobDone;
	private volatile Throwable jobError;

	//? if fabric {
	@Override
	public void onInitializeClient() {
		if (Boolean.getBoolean("horsingaround.smoke")) {
			ClientTickEvents.START_CLIENT_TICK.register(this::turnBack);
			ClientTickEvents.END_CLIENT_TICK.register(this::tick);
		}
	}
	//?} elif neoforge {
	/*public SmokeTest() {
		if (Boolean.getBoolean("horsingaround.smoke")) {
			NeoForge.EVENT_BUS.addListener(ClientTickEvent.Pre.class, event -> turnBack(Minecraft.getInstance()));
			NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> tick(Minecraft.getInstance()));
		}
	}
	*///?} elif >=1.21.6 {
	/*public SmokeTest() {
		if (Boolean.getBoolean("horsingaround.smoke")) {
			TickEvent.ClientTickEvent.Pre.BUS.addListener(event -> turnBack(Minecraft.getInstance()));
			TickEvent.ClientTickEvent.Post.BUS.addListener(event -> tick(Minecraft.getInstance()));
		}
	}
	*///?} else {
	/*public SmokeTest() {
		if (Boolean.getBoolean("horsingaround.smoke")) {
			MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, TickEvent.ClientTickEvent.class, event -> {
				if (event.phase == TickEvent.Phase.START) {
					turnBack(Minecraft.getInstance());
				} else {
					tick(Minecraft.getInstance());
				}
			});
		}
	}
	*///?}

	/** Before a tick the rider's view is the real one again. */
	private void turnBack(final Minecraft minecraft) {
		if (this.viewTurned) {
			this.setView(minecraft.player, this.realView[0], this.realView[1], this.realView[2], this.realView[3], this.realView[4], this.realView[5]);
			this.viewTurned = false;
		}
	}

	private void setView(final LocalPlayer player, final float yaw, final float yawOld, final float head, final float headOld, final float pitch, final float pitchOld) {
		player.setYRot(yaw);
		player.yRotO = yawOld;
		player.yHeadRot = head;
		player.yHeadRotO = headOld;
		player.setXRot(pitch);
		player.xRotO = pitchOld;
	}

	private void tick(final Minecraft minecraft) {
		this.minecraft = minecraft;
		if (this.exitIn >= 0) {
			if (this.exitIn-- == 0) {
				minecraft.stop();
			}
			return;
		}
		if (this.handedOver) {
			return;
		}
		try {
			if (++this.total > MAX_TICKS) {
				throw new IllegalStateException("Timed out in phase " + this.phase);
			}
			if (this.tapped != null && this.total >= this.releaseAt) {
				this.tapped.setDown(false);
				this.tapped = null;
			}
			this.step(minecraft, this.t++);
			if (this.sideView && minecraft.player != null) {
				final LocalPlayer player = minecraft.player;
				this.realView[0] = player.getYRot();
				this.realView[1] = player.yRotO;
				this.realView[2] = player.yHeadRot;
				this.realView[3] = player.yHeadRotO;
				this.realView[4] = player.getXRot();
				this.realView[5] = player.xRotO;
				this.setView(player, this.realView[0] + SIDE_TURN, this.realView[0] + SIDE_TURN, this.realView[2] + SIDE_TURN, this.realView[2] + SIDE_TURN, SIDE_PITCH, SIDE_PITCH);
				this.viewTurned = true;
				if (CLOSE_UP != null) {
					minecraft.options.fov().set(CLOSE_UP_FOV);
					this.closeUp(minecraft);
				}
			}
		} catch (final Throwable error) {
			this.fail(minecraft, error);
		}
	}

	private void step(final Minecraft minecraft, final int t) {
		switch (this.phase) {
			case TITLE -> {
				// The title screen, once the start-up overlay is gone: out with the old world, in with a fresh one.
				if (Compat.screen(minecraft) instanceof TitleScreen && !Compat.overlayShown(minecraft)) {
					if (t >= 20) {
						deleteWorld(minecraft.gameDirectory.toPath().resolve("saves").resolve(WORLD));
						if (WILD == null) {
							Compat.createFlatWorld(minecraft, WORLD, SEED);
						} else {
							Compat.createWorld(minecraft, WORLD, Long.parseLong(WILD), WorldPresets.NORMAL);
						}
						this.next(Phase.LOADING);
					}
				} else {
					this.t = 0;
				}
			}
			case LOADING -> {
				this.server = minecraft.getSingleplayerServer();
				final boolean ready = minecraft.level != null && minecraft.player != null && this.server != null
					&& Compat.screen(minecraft) == null
					&& minecraft.level.getChunkSource().hasChunk(minecraft.player.blockPosition().getX() >> 4, minecraft.player.blockPosition().getZ() >> 4);
				if (!ready) {
					this.t = 0;
				} else if (t >= 60) {
					this.next(Phase.BUILD);
				}
			}
			case BUILD -> {
				if (t == 0) {
					this.job(WILD == null ? Scene::build : Scene::wild);
				} else if (this.jobFinished()) {
					this.next(Phase.SETTLE);
				}
			}
			case SETTLE -> {
				// The horse and the scene reach the client; the rider is on the horse.
				if (t >= 40) {
					final Entity vehicle = minecraft.player.getVehicle();
					if (!(vehicle instanceof AbstractHorse)) {
						throw new IllegalStateException("The player is not riding a horse: " + vehicle);
					}
					this.horse = vehicle;
					LOGGER.info("smoke: riding {} at {} {} {}, ground y {}", vehicle.getType(), fmt(vehicle.getX()), fmt(vehicle.getY()), fmt(vehicle.getZ()), Scene.groundY);
					if (EPIC_FIGHT != null) {
						if (EPIC_FIGHT.equals("vanilla")) {
							EpicFight.vanillaMode(minecraft.player);
						} else if (EPIC_FIGHT.equals("attack")) {
							this.server.execute(() -> this.server.getPlayerList().getPlayers().get(0).setItemInHand(
								net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_SWORD)
							));
						} else if (EPIC_FIGHT.equals("switch") || PLAY != null) {
							this.server.execute(() -> {
								final net.minecraft.world.entity.player.Inventory held = this.server.getPlayerList().getPlayers().get(0).getInventory();
								held.setItem(1, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_SWORD));
								held.setItem(2, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BOW));
								held.setItem(3, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_AXE));
							});
						}
						LOGGER.info("smoke: Epic Fight: {}", EpicFight.state(minecraft.player));
					}
					if (MUSKET) {
						this.server.execute(() -> {
							for (final String items : new String[] {"musket[musketmod:loaded=true]", "pistol[musketmod:loaded=true]", "cartridge 32"}) {
								this.server.getCommands().performPrefixedCommand(this.server.createCommandSourceStack().withSuppressedOutput(), "give @p musketmod:" + items);
							}
						});
					}
					this.next(PLAY != null ? Phase.PLAY : "switch".equals(EPIC_FIGHT) ? Phase.SWITCH : "bow".equals(EPIC_FIGHT) ? Phase.BOW : ICY ? Phase.ICY : WILD == null ? Phase.STAND : Phase.WILD);
				}
			}
			case ICY -> this.icyCart(minecraft, t);
			case PLAY -> this.play(minecraft, t);
			case SWITCH -> this.switchItems(minecraft, t);
			case BOW -> this.bowShot(minecraft, t);
			case STAND -> {
				if (t == 0) {
					this.camera(minecraft, minecraft.player, CameraType.THIRD_PERSON_BACK, SIDE_FOV_STILL, false);
					this.sideView = true;
					this.meter.reset();
				}
				this.meter.sample(this.horse);
				if (t == 32) {
					this.shoot(minecraft, SHOTS[0]);
				} else if (t >= 40) {
					this.report("stand", t);
					this.next(Phase.WALK);
				}
			}
			case WALK -> {
				if (t == 0) {
					minecraft.options.keyUp.setDown(true);
					minecraft.options.fov().set(SIDE_FOV_WALK);
					this.meter.reset();
				}
				this.meter.sample(this.horse);
				if (t == 48) {
					this.shoot(minecraft, SHOTS[1]);
				} else if (t >= 60) {
					this.report("walk", t);
					this.walkSpeed = this.meter.tail();
					if (this.walkSpeed < 0.03) {
						throw new IllegalStateException("The horse hardly moves at a walk: " + fmt(this.walkSpeed));
					}
					this.next(Phase.GALLOP);
				}
			}
			case GALLOP -> {
				if (t == 0) {
					minecraft.options.fov().set(SIDE_FOV_GALLOP);
					this.meter.reset();
				}
				// Three taps of the sprint key a few ticks apart, the way a player taps: walk to trot, canter and gallop.
				// (All three at once, the mod sometimes counted two.)
				if (t == 0 || t == 4 || t == 8) {
					this.tap(minecraft.options.keySprint, 1);
				}
				this.meter.sample(this.horse);
				if (EPIC_FIGHT != null && t >= 40 && EpicFight.tookOver() == EPIC_FIGHT.equals("vanilla")) {
					this.wrongModel++;
				}
				if ("attack".equals(EPIC_FIGHT) && t >= 40 && t <= 80) {
					// Three swings at a gallop: riding goes on through them (the gallop's speed is checked below).
					if (t % 20 == 0) {
						this.tap(EpicFight.attackKey(), 1);
					} else if (t % 20 == 6) {
						LOGGER.info("smoke: Epic Fight: {}, speed {}", EpicFight.state(minecraft.player), fmt(this.meter.tail()));
						if (t == 46) {
							this.shoot(minecraft, "epic-fight-attack.png");
						}
					}
				}
				if (t == 92) {
					this.shoot(minecraft, SHOTS[2]);
				} else if (t >= 100) {
					this.report("gallop", t);
					this.gallopSpeed = this.meter.tail();
					if (!WITHOUT_MOD && this.gallopSpeed < this.walkSpeed * 2.8) {
						throw new IllegalStateException("The horse never reached a gallop: " + fmt(this.gallopSpeed) + " against " + fmt(this.walkSpeed));
					}
					if (EPIC_FIGHT != null) {
						// (One model for the whole gallop, swings and all: Epic Fight's in its own mode, the game's in its other.)
						final String drawn = EPIC_FIGHT.equals("vanilla") ? "Epic Fight" : "the game";
						LOGGER.info("smoke: {} drew the rider for {} of {} ticks of the gallop", drawn, this.wrongModel, t - 39);
						if (this.wrongModel > 0) {
							throw new IllegalStateException("For " + this.wrongModel + " ticks of the gallop " + drawn + " drew the rider");
						}
					}
					this.next(Phase.JUMP);
				}
			}
			case JUMP -> this.jump(minecraft, t);
			case STOP -> this.stop(minecraft, t);
			case ROUGH -> this.rough(minecraft, t);
			case WILD -> this.wild(minecraft, t);
			case REAR -> {
				// From the side, the rider at the top of a rear: on the saddle, not floating behind it (with a pack's model).
				if (t == 0) {
					if (!WITHOUT_MOD) {
						this.seatRestForward = ((RideStateHolder) this.horse).horsingaround$ride().seatForward;
						this.seatRestUp = ((RideStateHolder) this.horse).horsingaround$ride().seatUp;
					}
					this.server.execute(() -> {
						if (this.server.getPlayerList().getPlayers().get(0).getVehicle() instanceof AbstractHorse rearing) {
							rearing.standIfPossible();
						}
					});
				} else if (t == 14) {
					if (!WITHOUT_MOD) {
						final RideState ride = ((RideStateHolder) this.horse).horsingaround$ride();
						LOGGER.info(
							"Rearing: seat {} along, {} up from where it rests; saddle {} along, {} up; stand {}", ride.seatForward - this.seatRestForward,
							ride.seatUp - this.seatRestUp, ride.animatedForward - ride.animatedForwardBase, ride.animatedLift - ride.animatedLiftBase,
							((AbstractHorse) this.horse).getStandAnim(0.0F)
						);
					}
					this.shoot(minecraft, SHOTS[17]);
				} else if (t >= 50) {
					this.next(Phase.RIDER);
				}
			}
			case RIDER -> {
				// The rider's own views, with the HUD.
				if (t == 0) {
					this.sideView = false;
					this.camera(minecraft, minecraft.player, CameraType.FIRST_PERSON, FOV, true);
				} else if (t == 12) {
					this.shoot(minecraft, SHOTS[5]);
					minecraft.options.setCameraType(CameraType.THIRD_PERSON_BACK);
				} else if (t == 50) {
					this.shoot(minecraft, SHOTS[6]);
				} else if (t >= 54) {
					this.next(Phase.ROUGH);
				}
			}
			case DISMOUNT -> {
				if (t == 0) {
					this.job(Scene::leadSpot);
				} else if (t == 30) {
					this.jobFinished();
					this.job(Scene::leadCow);
				} else if (t > 30 && this.jobFinished() && minecraft.player.getVehicle() == null && t >= 60) {
					LOGGER.info("smoke: dismounted at {} {} {}", fmt(minecraft.player.getX()), fmt(minecraft.player.getY()), fmt(minecraft.player.getZ()));
					this.next(Phase.FENCE);
				}
			}
			case FENCE -> this.fence(minecraft, t);
			case LEAD -> {
				// The player's own third-person view, from behind: the cow on its lead is on the right.
				if (t == 0) {
					this.camera(minecraft, minecraft.player, CameraType.THIRD_PERSON_BACK, FOV, false);
				} else if (t == 30) {
					this.shoot(minecraft, SHOTS[12]);
				} else if (t >= 33) {
					this.next(Phase.SETTINGS);
				}
			}
			case SETTINGS -> {
				// The settings screen, a tab at a time: it draws its own controls, so every version is worth a look.
				final HorseSettingsScreen.Tab[] tabs = {HorseSettingsScreen.Tab.CAMERA, HorseSettingsScreen.Tab.COMFORT, HorseSettingsScreen.Tab.HAT};
				final int tab = t / 15;
				if (tab >= tabs.length) {
					this.next(Phase.FINISH);
				} else if (t % 15 == 0) {
					HorseSettingsScreen.open(minecraft, tabs[tab]);
				} else if (t % 15 == 8) {
					this.shoot(minecraft, SHOTS[18 + tab]);
				} else if (t % 15 == 14) {
					Compat.screen(minecraft).onClose();
				}
			}
			case FINISH -> {
				if (ICY) {
					LOGGER.info(
						"Horsing Around smoke test passed: Icy's cart, leaning {} degrees over a trench and angled {} off the horse in a turn, its bed bouncing {} blocks",
						fmt(this.cartLean), fmt(this.cartAngle), fmt(this.cartBounce)
					);
					this.exitIn = 40;
					return;
				}
				if (WILD != null) {
					LOGGER.info("Horsing Around smoke test passed: a wild ride of {} ticks", WILD_TICKS);
					this.exitIn = 10;
					return;
				}
				// Every screenshot is on disk (they are written in the background).
				int missing = 0;
				for (final String shot : SHOTS) {
					if (!new File(minecraft.gameDirectory, "screenshots/" + shot).isFile()) {
						missing++;
					}
				}
				if (missing == 0) {
					LOGGER.info(
						"Horsing Around smoke test passed: {} screenshots; speed in blocks per tick: walk {}, gallop {}; jump {} blocks high",
						SHOTS.length, fmt(this.walkSpeed), fmt(this.gallopSpeed), fmt(this.jumpHeight)
					);
					this.exitIn = 10;
				} else if (t >= 200) {
					throw new IllegalStateException(missing + " screenshots were not written");
				}
			}
		}
	}

	/** -PsmokeCloseUp: this tick's shot, in the last of the gallop, the jump, and on the rough course's stairs and steps. */
	private void closeUp(final Minecraft minecraft) {
		final boolean now = switch (this.phase) {
			case GALLOP -> this.t > 60;
			case JUMP -> true;
			case STOP -> this.t <= 10;
			case ROUGH -> this.roughStage == 2 || this.roughStage == 7 || this.roughStage == 8;
			default -> false;
		};
		if (now) {
			final int frame = this.closeUpFrame++;
			this.shoot(minecraft, String.format(Locale.ROOT, "closeup-%04d-%s.png", frame, this.phase.name().toLowerCase(Locale.ROOT)));
			if (!WITHOUT_MOD) {
				final RideState ride = ((RideStateHolder) this.horse).horsingaround$ride();
				final float pitch = ride.pitch(0.0F);
				final float jump = ride.jumpPitch(0.0F);
				LOGGER.info(
					"smoke closeup {}: {} slope {} jump {} neck added {} reach {}", frame, this.phase, fmt(pitch), fmt(jump),
					fmt(RideTuning.neckCounter((pitch + jump) * Mth.DEG_TO_RAD) + ride.neckReach), fmt(ride.neckReach)
				);
			}
		}
	}

	/** Galloping on: a tap of jump, a shot six ticks after the hooves leave the ground, then the landing. */
	private void jump(final Minecraft minecraft, final int t) {
		if (t == 0) {
			this.meter.reset();
			this.airTicks = -1;
			this.jumpHeight = 0.0;
			this.tap(minecraft.options.keyJump, 1);
		}
		this.meter.sample(this.horse);
		final double height = this.horse.getY() - Scene.groundY;
		if (!this.horse.onGround()) {
			this.airTicks++;
			this.jumpHeight = Math.max(this.jumpHeight, height);
			if (this.airTicks == 6) {
				this.shoot(minecraft, SHOTS[3]);
				LOGGER.info("smoke: jump, 6 ticks in the air: {} above ground, speed {}", fmt(height), fmt(this.meter.latest()));
			}
		} else if (this.airTicks > 6) {
			this.report("jump", t);
			this.next(Phase.STOP);
		} else if (t > 40 && WITHOUT_MOD) {
			this.next(Phase.STOP);
		} else if (t > 40) {
			throw new IllegalStateException("The horse did not jump (air ticks " + this.airTicks + ")");
		}
		if (this.airTicks > 80) {
			throw new IllegalStateException("The horse never came down");
		}
	}

	/**
	 * Over the rough course (see {@link Scene#rough}): walking up and down steps and stairs, cantering through leaves and
	 * over uneven ground, galloping over single steps, with side shots of the legs on the way; then a stop. It must get
	 * across (not stuck on a step), and the run fails on any move the server corrected (see gradle/smoke-test.gradle).
	 */
	private void rough(final Minecraft minecraft, final int t) {
		final double z = this.horse.getZ();
		this.meter.sample(this.horse);
		if (t == 0) {
			this.meter.reset();
			this.job(Scene::rough);
			this.camera(minecraft, minecraft.player, CameraType.THIRD_PERSON_BACK, SIDE_FOV_WALK, false);
			this.sideView = true;
			this.roughStage = 0;
			return;
		}
		if (this.roughStage == 0) {
			if (this.jobFinished()) {
				minecraft.options.keyUp.setDown(true);
				this.roughStage = 1;
			}
			return;
		}
		if (this.roughStage == 1 && z > Scene.ROUGH_START + 0.2) {
			this.shoot(minecraft, SHOTS[13]);
			this.roughStage = 2;
		} else if (this.roughStage == 2 && z > 117.6) {
			this.shoot(minecraft, SHOTS[14]);
			this.job(Scene::roughFar);
			this.roughStage = 3;
		} else if (this.roughStage == 3 && z > 126.0 && this.jobFinished()) {
			// Cantering from here.
			this.tap(minecraft.options.keySprint, 1);
			this.roughStage = 4;
		} else if (this.roughStage == 4 && t % 4 == 0 && this.tapped == null) {
			this.tap(minecraft.options.keySprint, 1);
			this.roughStage = 5;
		} else if (this.roughStage == 5 && z > 146.0) {
			this.shoot(minecraft, SHOTS[15]);
			minecraft.options.fov().set(SIDE_FOV_GALLOP);
			this.roughStage = 6;
		} else if (this.roughStage == 6 && z > 160.0 && this.tapped == null) {
			this.tap(minecraft.options.keySprint, 1);
			this.roughStage = 7;
		} else if (this.roughStage == 7 && z > 174.3) {
			this.shoot(minecraft, SHOTS[16]);
			this.roughStage = 8;
		} else if (this.roughStage == 8 && z > Scene.ROUGH_END) {
			this.report("rough", t);
			minecraft.options.keyUp.setDown(false);
			this.roughStage = 9;
		} else if (this.roughStage == 9 && this.meter.latest() < 0.01) {
			this.next(Phase.DISMOUNT);
		}
		if (t >= 2400) {
			throw new IllegalStateException("The horse got stuck on the rough course at z " + fmt(z) + " (stage " + this.roughStage + ")");
		}
	}

	/** The wild ride: a gallop, turning a little every few seconds and jumping now and then, wherever that leads. */
	private void wild(final Minecraft minecraft, final int t) {
		final LocalPlayer player = minecraft.player;
		if (t == 0) {
			this.camera(minecraft, player, CameraType.THIRD_PERSON_BACK, FOV, false);
			minecraft.options.keyUp.setDown(true);
			this.meter.reset();
		}
		if ((t == 4 || t == 8 || t == 12) && this.tapped == null) {
			this.tap(minecraft.options.keySprint, 1);
		} else if (t > 20 && t % 110 == 55 && this.tapped == null) {
			this.tap(minecraft.options.keyJump, 1);
		}
		if (t > 0 && t % 160 == 0) {
			final float yaw = player.getYRot() + (t % 480 == 0 ? -100.0F : 65.0F);
			this.setView(player, yaw, yaw, yaw, yaw, player.getXRot(), player.getXRot());
		}
		this.meter.sample(this.horse);
		if (t % 100 == 0) {
			LOGGER.info("smoke wild: t{} at {} {} {}, speed {}, onGround {}", t, fmt(this.horse.getX()), fmt(this.horse.getY()), fmt(this.horse.getZ()),
				fmt(this.meter.latest()), this.horse.onGround());
		}
		if (t >= WILD_TICKS) {
			minecraft.options.keyUp.setDown(false);
			this.report("wild", t);
			this.next(Phase.FINISH);
		}
	}

	/**
	 * -Picy: Icy's cart behind the horse. Standing, the rider looks ahead, then back over a shoulder (the body stays
	 * square on the bench). A trench is dug under one wheel and the cart leans over, its
	 * rider with it, seen from behind. Then a gallop, into a husk Icy's charge bashes, and a hard turn, from the side and
	 * from behind. (The rider's own camera throughout: the game draws the player for no other.)
	 */
	private void icyCart(final Minecraft minecraft, final int t) {
		final dev.horsingaround.ride.CartTrail.Lean cart = dev.horsingaround.ride.IcyCompat.cartLean(this.horse);
		final float cartYaw = dev.horsingaround.ride.IcyCompat.riddenCartYaw(this.horse, 1.0F);
		if (t == 0) {
			this.job(Scene::hitchCart);
			this.camera(minecraft, minecraft.player, CameraType.THIRD_PERSON_BACK, SIDE_FOV_STILL, false);
			this.sideView = true;
		} else if (t == 40) {
			this.cartHitched();
			this.shoot(minecraft, ICY_SHOTS[0]);
			minecraft.player.setYRot(150.0F);
		} else if (t == 70) {
			this.shoot(minecraft, ICY_SHOTS[1]);
			minecraft.player.setYRot(0.0F);
			this.job(Scene::trench);
			this.sideView = false;
		} else if (t == 110) {
			this.cartLean = Math.abs(cart.horsingaround$roll(1.0F));
			if (!this.jobFinished() || this.cartLean < 5.0F) {
				throw new IllegalStateException("The cart doesn't lean over a trench under one wheel: " + fmt(this.cartLean) + " degrees");
			}
			this.shoot(minecraft, ICY_SHOTS[2]);
			this.job(Scene::fillTrench);
		} else if (t == 120) {
			minecraft.options.fov().set(SIDE_FOV_WALK);
			this.sideView = true;
			minecraft.options.keyUp.setDown(true);
		} else if (t == 124 || t == 128 || t == 132) {
			this.tap(minecraft.options.keySprint, 1);
		} else if (t == 165) {
			this.job(Scene::husk);
		} else if (t == 212) {
			this.job(Scene::bashed);
		} else if (t == 220 && !this.jobFinished()) {
			throw new IllegalStateException("The husk was never looked at");
		} else if (t >= 230 && t < 260) {
			minecraft.player.setYRot(minecraft.player.getYRot() + 4.5F);
			this.cartAngle = Math.max(this.cartAngle, Math.abs(Mth.wrapDegrees(cartYaw - ((net.minecraft.world.entity.LivingEntity) this.horse).yBodyRot)));
			if (t == 246) {
				this.shoot(minecraft, ICY_SHOTS[3]);
				this.sideView = false;
			} else if (t == 252) {
				this.shoot(minecraft, ICY_SHOTS[4]);
			}
		} else if (t == 280) {
			minecraft.options.keyUp.setDown(false);
		} else if (t >= 320) {
			if (this.cartAngle < 5.0F) {
				throw new IllegalStateException("The cart never angled off the horse in a hard turn: " + fmt(this.cartAngle) + " degrees");
			}
			if (this.cartBounce > 0.001F) {
				throw new IllegalStateException("The cart's bed bounces as it rolls: " + fmt(this.cartBounce) + " blocks");
			}
			if (!this.icyModelRidden) {
				throw new IllegalStateException("The saddle's motion was never measured on Icy's model: its hooks didn't run");
			}
			this.next(Phase.FINISH);
		}
		// Rolling: how far Icy's wheel animation lifts the bed (none, behind a horse this mod rides), and whether the rider
		// rides the motion of Icy's own model, measured as it is posed.
		// The run-up and the bash with moves reaching the server unevenly, none one tick and two the next.
		if (t >= 130 && t <= 210) {
			this.server.execute(() -> Scene.hear(this.server, t % 2 == 0));
		}
		if (t >= 150 && t < 280) {
			try {
				this.cartBounce = Math.max(this.cartBounce, Math.abs((float) cart.getClass().getMethod("bedBounce").invoke(cart)));
			} catch (final ReflectiveOperationException e) {
				throw new IllegalStateException("Icy's cart has changed", e);
			}
		}
		if (t == 200) {
			this.icyModelRidden = System.nanoTime() - ((RideStateHolder) this.horse).horsingaround$ride().animatedAt < 1_000_000_000L;
		}
	}

	/**
	 * Issue 179: on Forge, where Icy's mod id is icys_better_horses, this mod didn't see it nor hook its cart, and seated the
	 * rider on the saddle, ahead of the bench.
	 */
	private void cartHitched() {
		if (!dev.horsingaround.ride.IcyCompat.LOADED) {
			throw new IllegalStateException("This mod doesn't see Icy's Better Horses installed");
		}
		if (!this.jobFinished() || Float.isNaN(dev.horsingaround.ride.IcyCompat.riddenCartYaw(this.horse, 1.0F))) {
			throw new IllegalStateException("No cart of Icy's is hitched behind the horse");
		}
		if (dev.horsingaround.ride.IcyCompat.cartLean(this.horse) == null) {
			throw new IllegalStateException("This mod's hooks on Icy's cart don't fit: the cart and its rider are where Icy's mod has them");
		}
		LOGGER.info("smoke: Icy's cart is hitched, and this mod's cart hooks fit");
	}

	/** -PsmokePlay: with -Picy the cart is hitched, seen from behind; then the keys and the view are the player's. */
	private void play(final Minecraft minecraft, final int t) {
		if (t == 0 && ICY) {
			this.job(Scene::hitchCart);
		}
		if (t == 0 && (ICY || MUSKET || EPIC_FIGHT != null)) {
			// (Played for how the rider, or what is behind them, looks.)
			minecraft.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		} else if (t == 40) {
			if (ICY) {
				this.cartHitched();
			}
			LOGGER.info("smoke: the scene is set, and the game is the player's");
			if (PLAY.equals("check")) {
				this.shoot(minecraft, "play-check.png");
				this.exitIn = 30;
			}
			this.handedOver = true;
		}
	}

	/** Forward released: the horse rolls to a stop. */
	/**
	 * -PepicFight=switch: what the rider holds changes in the saddle. The rider stays Epic Fight's to draw throughout (issue
	 * 188: its model and the game's took turns at every change).
	 */
	private void switchItems(final Minecraft minecraft, final int t) {
		if (t == 0) {
			this.camera(minecraft, minecraft.player, CameraType.THIRD_PERSON_BACK, SIDE_FOV_STILL, false);
			this.sideView = true;
		} else if (t % 40 == 20 && t / 40 < SWITCH_SLOTS.length) {
			this.tap(minecraft.options.keyHotbarSlots[SWITCH_SLOTS[t / 40]], 1);
		}
		if (t >= 10 && !EpicFight.tookOver()) {
			this.wrongModel++;
			LOGGER.info("smoke: the game drew the rider {} ticks after a change: {}", (t + 20) % 40, EpicFight.playing(minecraft.player));
		}
		if (t == 70) {
			this.shoot(minecraft, "epic-fight-switch.png");
		} else if (t >= 40 * SWITCH_SLOTS.length + 20) {
			if (this.wrongModel > 0) {
				throw new IllegalStateException("The game drew the rider for " + this.wrongModel + " ticks while what they hold changed");
			}
			LOGGER.info("Horsing Around smoke test passed: Epic Fight drew the rider through {} changes of what they hold", SWITCH_SLOTS.length);
			this.exitIn = 10;
		}
	}

	/**
	 * -PepicFight=bow: a bow drawn and loosed from the saddle, the view turned off the standing horse's heading to one side
	 * and then the other. The riding camera keeps the view, and the arrow goes at what is under its crosshair (issue 191:
	 * Epic Fight's own aiming camera came on with the bow and turned the rider to its own crosshair, so shots went wide).
	 * Its model of the rider turns to the aim: the head faces the view, and the chest comes round with it from one shot to
	 * the next (left square on a mount, the bow pointed along the horse).
	 */
	private void bowShot(final Minecraft minecraft, final int t) {
		final LocalPlayer player = minecraft.player;
		final int shot = t / BOW_TICKS;
		final int at = t % BOW_TICKS;
		if (t == 0) {
			this.camera(minecraft, player, CameraType.THIRD_PERSON_BACK, FOV, true);
			this.server.execute(() -> this.server.getPlayerList().getPlayers().get(0).setItemInHand(
				net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BOW)
			));
		}
		if (at == 10) {
			// (Standing, the horse stays put while the rider looks round. Down a little: the crosshair on the ground, not far off.)
			this.bowView = this.horse.getYRot() + BOW_TURNS[shot];
			this.setView(player, this.bowView, this.bowView, this.bowView, this.bowView, BOW_PITCH, BOW_PITCH);
		} else if (at == 20) {
			minecraft.options.keyUse.setDown(true);
		} else if (at == 45) {
			this.shoot(minecraft, "epic-fight-bow-" + (shot + 1) + ".png");
		} else if (at == 50) {
			// What is under the crosshair, and the way there from the rider's eyes.
			final net.minecraft.client.Camera camera = minecraft.gameRenderer.mainCamera();
			//? if >=1.21.11 {
			final net.minecraft.world.phys.Vec3 from = camera.position();
			final org.joml.Vector3fc f = camera.forwardVector();
			//?} else {
			/*final net.minecraft.world.phys.Vec3 from = camera.getPosition();
			final org.joml.Vector3fc f = camera.getLookVector();
			*///?}
			final net.minecraft.world.phys.Vec3 far = from.add(f.x() * 64.0, f.y() * 64.0, f.z() * 64.0);
			final net.minecraft.world.phys.HitResult hit = minecraft.level.clip(new net.minecraft.world.level.ClipContext(
				from, far, net.minecraft.world.level.ClipContext.Block.OUTLINE, net.minecraft.world.level.ClipContext.Fluid.NONE, player
			));
			final net.minecraft.world.phys.Vec3 target = hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS ? far : hit.getLocation();
			final net.minecraft.world.phys.Vec3 way = target.subtract(player.getEyePosition(1.0F));
			this.bowAim[0] = (float) Math.toDegrees(Math.atan2(-way.x, way.z));
			this.bowAim[1] = (float) -Math.toDegrees(Math.atan2(way.y, Math.sqrt(way.x * way.x + way.z * way.z)));
			final float turned = net.minecraft.util.Mth.wrapDegrees(player.getYRot() - this.bowView);
			LOGGER.info(
				"smoke: bow drawn, shot {}: the view {} off where it was turned, pitch {}; the camera looks {} {}; the crosshair's target {} {} from the eyes;"
					+ " Epic Fight's own camera {}; {}",
				shot + 1, fmt(turned), fmt(player.getXRot()),
				fmt(net.minecraft.util.Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-f.x(), f.z())) - this.bowView)),
				fmt(-Math.toDegrees(Math.asin(f.y()))), fmt(net.minecraft.util.Mth.wrapDegrees(this.bowAim[0] - this.bowView)), fmt(this.bowAim[1]),
				EpicFight.ownCamera() ? "on" : "off", EpicFight.state(player)
			);
			// (Judged with the arrow, so a failing run tells where it went as well.)
			this.bowFault = EpicFight.ownCamera() ? "Epic Fight's own third-person camera was on with the bow drawn; "
				: Math.abs(turned) > 0.5F ? "the view moved " + fmt(turned) + " degrees from where it was turned while the bow was drawn; " : "";
			final float head = EpicFight.jointYaw(player, "Head");
			this.bowChest[shot] = EpicFight.jointYaw(player, "Chest");
			LOGGER.info("smoke: shot {}: Epic Fight's model has its head {} and its chest {} degrees right of the horse, the view {}", shot + 1, fmt(head), fmt(this.bowChest[shot]), fmt(BOW_TURNS[shot]));
			if (Math.abs(net.minecraft.util.Mth.wrapDegrees(head - BOW_TURNS[shot])) > BOW_OFF_MODEL) {
				this.bowFault += "the head of Epic Fight's model faced " + fmt(head) + " degrees right of the horse, the view " + fmt(BOW_TURNS[shot]) + "; ";
			}
			final float round = shot == 0 ? 0.0F : net.minecraft.util.Mth.wrapDegrees(this.bowChest[shot] - this.bowChest[shot - 1] - (BOW_TURNS[shot] - BOW_TURNS[shot - 1]));
			if (Math.abs(round) > BOW_OFF_MODEL) {
				this.bowFault += "the chest of Epic Fight's model came " + fmt(this.bowChest[shot] - this.bowChest[shot - 1]) + " degrees round with a view turned "
					+ fmt(BOW_TURNS[shot] - BOW_TURNS[shot - 1]) + "; ";
			}
			minecraft.options.keyUse.setDown(false);
		} else if (at > 50) {
			for (final Entity e : minecraft.level.entitiesForRendering()) {
				final net.minecraft.world.phys.Vec3 v = e.getDeltaMovement();
				if (e instanceof net.minecraft.world.entity.projectile.Projectile && v.lengthSqr() > 0.25 && !this.bowSeen.contains(e.getId())) {
					this.bowSeen.add(e.getId());
					final float yawOff = net.minecraft.util.Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-v.x, v.z)) - this.bowAim[0]);
					final float pitchOff = (float) -Math.toDegrees(Math.atan2(v.y, Math.sqrt(v.x * v.x + v.z * v.z))) - this.bowAim[1];
					LOGGER.info("smoke: shot {}: the arrow flies {} to the side of the crosshair's target and {} below it (degrees)", shot + 1, fmt(yawOff), fmt(pitchOff));
					// (An arrow scatters by about a degree, and has begun to drop by the time it is seen.)
					if (!this.bowFault.isEmpty() || Math.abs(yawOff) > BOW_OFF_SIDE || Math.abs(pitchOff) > BOW_OFF_DROP) {
						throw new IllegalStateException("Shot " + (shot + 1) + ": " + this.bowFault + "the arrow flew " + fmt(yawOff)
							+ " degrees to the side of the crosshair's target and " + fmt(pitchOff) + " below it");
					}
					if (shot + 1 == BOW_TURNS.length) {
						LOGGER.info("Horsing Around smoke test passed: {} arrows from the saddle flew at what was under the crosshair", BOW_TURNS.length);
						this.exitIn = 10;
					} else {
						this.t = (shot + 1) * BOW_TICKS;
					}
					return;
				}
			}
			if (at == BOW_TICKS - 1) {
				throw new IllegalStateException("Shot " + (shot + 1) + ": no arrow was loosed");
			}
		}
	}

	private void stop(final Minecraft minecraft, final int t) {
		if (t == 0) {
			minecraft.options.keyUp.setDown(false);
			minecraft.options.fov().set(SIDE_FOV_STILL);
			this.meter.reset();
			this.stillTicks = 0;
		}
		this.meter.sample(this.horse);
		this.stillTicks = this.meter.latest() < 0.01 ? this.stillTicks + 1 : 0;
		if (this.stillTicks == 10) {
			this.shoot(minecraft, SHOTS[4]);
		} else if (this.stillTicks >= 14) {
			this.report("stop", t);
			this.next(Phase.REAR);
		} else if (t >= 300) {
			throw new IllegalStateException("The horse did not come to a stop");
		}
	}

	/**
	 * The row of leashed mobs: from the front, from the side, and the leads of the cow, the llama and the horse close up
	 * (the first two in profile, the horse from the front at an angle).
	 */
	private void fence(final Minecraft minecraft, final int t) {
		final double y = Scene.groundY;
		final double mobZ = Scene.ROW_MOB_Z;
		final double leadZ = (mobZ + Scene.ROW_Z) / 2.0;
		if (t == 0) {
			this.camera(minecraft, this.marker(minecraft), CameraType.FIRST_PERSON, 65, false);
			this.aim(0.5, y + 1.7, mobZ + 8.0, 0.5, y + 1.0, mobZ - 1.0);
		} else if (t == 12) {
			this.shoot(minecraft, SHOTS[7]);
			this.aim(13.5, y + 1.6, mobZ + 3.5, 0.5, y + 0.9, mobZ - 1.0);
		} else if (t == 24) {
			this.shoot(minecraft, SHOTS[8]);
			minecraft.options.fov().set(40);
			this.aim(-14.0, y + 1.1, leadZ, Scene.ROW_X[0] + 0.5, y + 0.9, leadZ);
		} else if (t == 36) {
			this.shoot(minecraft, SHOTS[9]);
			this.aim(15.0, y + 1.1, leadZ, Scene.ROW_X[4] + 0.5, y + 1.0, leadZ);
		} else if (t == 48) {
			this.shoot(minecraft, SHOTS[10]);
			this.aim(Scene.ROW_X[3] + 2.5, y + 1.6, mobZ + 3.0, Scene.ROW_X[3] + 0.5, y + 1.1, mobZ - 0.6);
		} else if (t == 60) {
			this.shoot(minecraft, SHOTS[11]);
		} else if (t >= 63) {
			this.next(Phase.LEAD);
		}
	}

	// ---- Camera ----

	/** Sets who the camera is, its perspective and field of view, and whether the HUD is up. */
	private void camera(final Minecraft minecraft, final Entity entity, final CameraType type, final int fov, final boolean hud) {
		minecraft.setCameraEntity(entity);
		minecraft.options.setCameraType(type);
		minecraft.options.fov().set(fov);
		Compat.setHudHidden(minecraft, !hud);
	}

	/** The marker the still views are taken from: not in the world, so nothing draws it. */
	private Marker marker(final Minecraft minecraft) {
		if (this.marker == null) {
			this.marker = Compat.newMarker(minecraft.level);
		}
		return this.marker;
	}

	/** A still camera at a point, looking at another. */
	private void aim(final double x, final double y, final double z, final double targetX, final double targetY, final double targetZ) {
		final double dx = targetX - x;
		final double dz = targetZ - z;
		final float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
		final float pitch = (float) -Math.toDegrees(Math.atan2(targetY - y, Math.sqrt(dx * dx + dz * dz)));
		this.marker.setPos(x, y, z);
		this.marker.setOldPosAndRot();
		this.marker.setYRot(yaw);
		this.marker.setXRot(pitch);
		this.marker.yRotO = yaw;
		this.marker.xRotO = pitch;
	}

	private void shoot(final Minecraft minecraft, final String name) {
		Compat.screenshot(minecraft, name);
	}

	// ---- Keys ----

	/** A press the way the keyboard makes one: the click the mod and vanilla count, and the key held for a moment. */
	private void tap(final KeyMapping key, final int clicks) {
		for (int i = 0; i < clicks; i++) {
			KeyMapping.click(key.getDefaultKey());
		}
		key.setDown(true);
		this.tapped = key;
		this.releaseAt = this.total + TAP_TICKS;
	}

	// ---- Server jobs ----

	private void job(final Consumer<MinecraftServer> job) {
		this.jobDone = false;
		this.jobError = null;
		final MinecraftServer target = this.server;
		target.execute(() -> {
			try {
				job.accept(target);
			} catch (final Throwable error) {
				this.jobError = error;
			} finally {
				this.jobDone = true;
			}
		});
	}

	private boolean jobFinished() {
		if (!this.jobDone) {
			return false;
		}
		if (this.jobError != null) {
			throw new IllegalStateException("A job on the server failed", this.jobError);
		}
		return true;
	}

	// ---- Bookkeeping ----

	private void next(final Phase phase) {
		this.phase = phase;
		this.t = 0;
	}

	private void report(final String name, final int ticks) {
		LOGGER.info(
			"smoke {}: {} ticks, speed {} blocks/tick (last 10 ticks, peak {}), onGround {}, {} above ground, at {} {} {}",
			name, ticks, fmt(this.meter.tail()), fmt(this.meter.peak), this.horse.onGround(), fmt(this.horse.getY() - Scene.groundY),
			fmt(this.horse.getX()), fmt(this.horse.getY()), fmt(this.horse.getZ())
		);
	}

	private void fail(final Minecraft minecraft, final Throwable error) {
		LOGGER.error("Horsing Around smoke test failed in phase {}", this.phase, error);
		try {
			Compat.screenshot(minecraft, "failure.png");
		} catch (final Throwable ignored) {
			// (Nothing more to lose.)
		}
		this.exitIn = 30;
	}

	private static String fmt(final double value) {
		return String.format(Locale.ROOT, "%.3f", value);
	}

	private static void deleteWorld(final Path world) {
		if (!Files.exists(world)) {
			return;
		}
		try {
			Files.walkFileTree(world, new SimpleFileVisitor<>() {
				@Override
				public FileVisitResult visitFile(final Path file, final BasicFileAttributes attributes) throws IOException {
					Files.delete(file);
					return FileVisitResult.CONTINUE;
				}

				@Override
				public FileVisitResult postVisitDirectory(final Path directory, final IOException error) throws IOException {
					Files.delete(directory);
					return FileVisitResult.CONTINUE;
				}
			});
		} catch (final IOException error) {
			throw new IllegalStateException("Could not delete the old world " + world, error);
		}
	}

	/** Horizontal speed of an entity per tick, with the average of its last ten ticks. */
	private static final class Meter {
		private static final int TAIL = 10;
		private final double[] speeds = new double[TAIL];
		private int samples;
		private double peak;
		private double lastX;
		private double lastZ;
		private boolean primed;

		void reset() {
			this.samples = 0;
			this.peak = 0.0;
			this.primed = false;
		}

		void sample(final Entity entity) {
			if (this.primed) {
				final double dx = entity.getX() - this.lastX;
				final double dz = entity.getZ() - this.lastZ;
				final double speed = Math.sqrt(dx * dx + dz * dz);
				this.speeds[this.samples % TAIL] = speed;
				this.samples++;
				this.peak = Math.max(this.peak, speed);
			}
			this.lastX = entity.getX();
			this.lastZ = entity.getZ();
			this.primed = true;
		}

		double latest() {
			return this.samples == 0 ? 0.0 : this.speeds[(this.samples - 1) % TAIL];
		}

		double tail() {
			final int count = Math.min(this.samples, TAIL);
			double sum = 0.0;
			for (int i = 0; i < count; i++) {
				sum += this.speeds[i];
			}
			return count == 0 ? 0.0 : sum / count;
		}
	}
}
