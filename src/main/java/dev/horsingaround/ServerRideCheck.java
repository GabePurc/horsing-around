package dev.horsingaround;

import com.mojang.authlib.GameProfile;
import dev.horsingaround.ride.RideState;
import dev.horsingaround.ride.RideStateHolder;
import dev.horsingaround.ride.RideTuning;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
//? if >=1.21.5 {
import net.minecraft.world.entity.EquipmentSlot;
//?}
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
//? if >=1.21.1 {
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
//?}
//? if >=1.21.5 {
import net.minecraft.world.level.GameType;
//?}
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The bare-server ride, the dedicated server's half of the mixin audit (so every build rides it, Fabric's and Forge's
 * release jars on production servers, without any client code): a saddled horse ridden by a server-side rider holding W,
 * whom the server rides with the real ride controller as for any rider it simulates, gallops over a platform high above
 * the world and tramples the chickens in its way. The server then quits; the audit fails unless the log says it passed.
 */
final class ServerRideCheck {
	/** The line the Gradle task looks for in the log. */
	static final String PASSED = "Horsing Around server ride passed";
	private static final String FAILED = "Horsing Around server ride failed: ";
	private static final Logger LOGGER = LoggerFactory.getLogger("horsingaround");
	/** Long enough for the scene's chunk to start ticking and the gallop to reach the chickens, several times over. */
	private static final int MAX_TICKS = 200;
	/** The scene: a stone platform 8 by 16 in chunk 0, 0 of the overworld, above anything the world generates. */
	private static final int FLOOR = 250;
	private static final double START_X = 3.5;
	private static final double START_Z = 0.5;
	private static final BlockPos SPOT = new BlockPos(3, FLOOR, 3);
	private static final AABB SCENE = new AABB(0.0, FLOOR - 8.0, 0.0, 16.0, FLOOR + 8.0, 16.0);
	/** A rider holding W. */
	private static final RiderBridge FORWARD = new RiderBridge() {
		//? if >=1.21.2 {
		private final Input forward = new Input(true, false, false, false, false, false, false);
		//?} else {
		/*private final Input forward = new Input() {
			@Override
			public boolean forward() {
				return true;
			}
		};
		*///?}

		@Override
		public Input input(final Player rider) {
			return this.forward;
		}

		@Override
		public int forwardPresses() {
			return 0;
		}

		@Override
		public int spurPresses() {
			return 0;
		}

		@Override
		public int reinPresses() {
			return 0;
		}

		@Override
		public int jumpPresses() {
			return 0;
		}

		@Override
		public void onJump(final Player rider, final float power) {
		}
	};

	private static AbstractHorse horse;
	private static Player rider;
	private static List<LivingEntity> chickens = List.of();
	private static int ticks;
	/** Between {@link #start} and the scene: waiting for the forced chunk to tick its entities. */
	private static boolean loading;

	private ServerRideCheck() {
	}

	/** Loads the scene's chunk; {@link #tick} then sets the scene, judges the ride and stops the server. */
	static void start(final MinecraftServer server) {
		server.overworld().setChunkForced(0, 0, true);
		loading = true;
		ticks = 0;
	}

	private static void scene(final MinecraftServer server) {
		try {
			final ServerLevel level = server.overworld();
			// (A run that stopped half way left its scene in the saved world.)
			level.getEntitiesOfClass(Entity.class, SCENE, entity -> !(entity instanceof Player)).forEach(Entity::discard);
			for (int x = 0; x < 8; x++) {
				for (int z = 0; z < 16; z++) {
					level.setBlockAndUpdate(new BlockPos(x, FLOOR - 1, z), Blocks.STONE.defaultBlockState());
				}
			}
			horse = summon(server, level, AbstractHorse.class, "horse", START_X, START_Z, "Tame:1b,");
			horse.setTamed(true);
			saddle(horse);
			chickens = List.of(
				summon(server, level, LivingEntity.class, "chicken", START_X, START_Z + 3.0, "NoAI:1b,"),
				summon(server, level, LivingEntity.class, "chicken", START_X, START_Z + 5.0, "NoAI:1b,")
			);
			if (!((RideStateHolder) horse).horsingaround$managed()) {
				throw new IllegalStateException("the horse family is not managed on a dedicated server");
			}
			rider = rider(level);
			rider.setPos(START_X, FLOOR, START_Z);
			if (!rider.startRiding(horse)) {
				throw new IllegalStateException("the rider could not get on the horse");
			}
			final RideState s = ((RideStateHolder) horse).horsingaround$ride();
			s.gait = RideTuning.GALLOP;
			s.speed = RideTuning.GAIT_SPEED[RideTuning.GALLOP];
			HorsingAround.bridge = FORWARD;
		} catch (final RuntimeException e) {
			LOGGER.error(FAILED + "the scene could not be set", e);
			end(server);
		}
	}

	/** Each server tick while the ride runs: passes as soon as everything holds, fails after {@link #MAX_TICKS}. */
	static void tick(final MinecraftServer server) {
		if (loading) {
			// (Chunk 0, 0 packs to 0 on every version.)
			if (server.overworld().isPositionEntityTicking(SPOT) && server.overworld().areEntitiesLoaded(0L)) {
				loading = false;
				ticks = 0;
				scene(server);
			} else if (++ticks >= MAX_TICKS) {
				LOGGER.error(FAILED + "the scene's chunk did not start ticking in {} ticks", ticks);
				end(server);
			}
			return;
		}
		if (horse == null) {
			return;
		}
		final String wrong = wrong();
		if (wrong == null) {
			LOGGER.info("{} ({} ticks)", PASSED, ticks);
			end(server);
		} else if (++ticks >= MAX_TICKS) {
			LOGGER.error(FAILED + "{} (after {} ticks; the horse at {}, {}, {})", wrong, ticks, horse.getX(), horse.getY(), horse.getZ());
			end(server);
		}
	}

	private static String wrong() {
		if (horse.getBbWidth() >= 1.0F) {
			return "the ridden horse's box did not narrow on the server";
		}
		if (horse.getZ() < START_Z + 2.0) {
			return "the server did not ride the horse forward";
		}
		for (final LivingEntity chicken : chickens) {
			if (chicken.isAlive() && chicken.getHealth() >= chicken.getMaxHealth()) {
				return "the galloping horse did not trample the chickens in its way";
			}
		}
		return null;
	}

	private static void end(final MinecraftServer server) {
		HorsingAround.bridge = RiderBridge.NONE;
		loading = false;
		if (rider != null) {
			rider.stopRiding();
		}
		if (horse != null) {
			horse.discard();
		}
		chickens.forEach(Entity::discard);
		server.overworld().setChunkForced(0, 0, false);
		horse = null;
		rider = null;
		chickens = List.of();
		server.halt(false);
	}

	/** A player the server simulates, as the game's own tests make (not in the world, only on the horse). */
	private static Player rider(final ServerLevel level) {
		return new Rider(level, new GameProfile(UUID.randomUUID(), "server-ride"));
	}

	/**
	 * Named, not anonymous: javac names an anonymous class's constructor parameters after the superclass's, and a
	 * Minecraft jar that calls them all {@code o} (Forge 1.20.1 on CI) then fails to compile.
	 */
	private static final class Rider extends Player {
		Rider(final ServerLevel level, final GameProfile profile) {
			//? if >=1.21.6 {
			super(level, profile);
			//?} else
			/*super(level, BlockPos.ZERO, 0.0F, profile);*/
		}

		//? if >=1.21.5 {
		@Override
		public GameType gameMode() {
			return GameType.SURVIVAL;
		}

		@Override
		public boolean isClientAuthoritative() {
			return false;
		}
		//?} else {
		/*@Override
		public boolean isSpectator() {
			return false;
		}

		@Override
		public boolean isCreative() {
			return false;
		}

		@Override
		public boolean isLocalPlayer() {
			return true;
		}
		*///?}
	}

	private static void saddle(final AbstractHorse horse) {
		//? if >=1.21.5 {
		horse.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
		//?} elif >=1.21.1 {
		/*horse.equipSaddle(new ItemStack(Items.SADDLE), null);
		*///?} else {
		/*horse.equipSaddle(null);
		*///?}
	}

	/** Summoned by command, which reads the same on every version. */
	private static <T extends Entity> T summon(
		final MinecraftServer server, final ServerLevel level, final Class<T> type, final String id, final double x, final double z, final String nbt
	) {
		server.getCommands().performPrefixedCommand(
			server.createCommandSourceStack().withSuppressedOutput(),
			String.format(Locale.ROOT, "summon minecraft:%s %.2f %d %.2f {%sRotation:[0.0f,0.0f]}", id, x, FLOOR, z, nbt)
		);
		final List<T> found = level.getEntitiesOfClass(type, new AABB(x - 0.5, FLOOR - 0.5, z - 0.5, x + 0.5, FLOOR + 2.0, z + 0.5));
		if (found.size() != 1) {
			throw new IllegalStateException("expected one " + id + " at " + x + ", " + z + ", found " + found.size());
		}
		return found.get(0);
	}
}
