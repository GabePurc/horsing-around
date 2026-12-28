package dev.horsingaround.ride;

import dev.horsingaround.HorsingAround;
import dev.horsingaround.Platform;
import dev.horsingaround.net.ServerRules;
import java.util.function.IntSupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/**
 * DragN's Livestock Overhaul (Forge 1.20.1 and NeoForge 1.21.1). Its horses, donkeys, mules and unicorns (the livestock
 * tag) ride as every horse does, or with its own riding where the server picks that ({@link HorseConfig#livestockRidingStyle};
 * user decision, 2026-12-26). Everything else of the mod's stays: breeds, coats, tack, seats, second riders, emotes, wagons;
 * and so does its own riding for the animals it adds riding to (camels, cattle, goats, caribou, llamas).
 *
 * <p>A tag of its own, not the managed one: a client with an older version of this mod, which can't take over its riding,
 * must not think it manages them.
 */
public final class LivestockCompat {
	public static final String MOD_ID = "dragnlivestock";
	public static final boolean LOADED = Platform.isModLoaded(MOD_ID);
	private static final TagKey<net.minecraft.world.entity.EntityType<?>> HORSES = TagKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(HorsingAround.MOD_ID, "livestock"));

	/** Its setting for how long a horse sprints, seconds (set by mixin/livestock/CommonConfigMixin). */
	public static IntSupplier sprintSeconds = () -> 0;

	/** Its mounts (by mixin/livestock/AbstractOMountMixin). */
	public interface Mount {
		/** Back to no gait of its own: its gaits are changes to the horse's speed, which this mod's riding sets its pace by. */
		void horsingaround$dropGaits();

		/** How long it can sprint, ticks: its setting and what its breed adds. */
		int horsingaround$sprintTime();

		/** Whether no fall hurts it or its rider (its unicorns). */
		boolean horsingaround$fallsUnhurt();
	}

	/** Its horses, donkeys, mules and unicorns, each with a sprint timer of its own (by mixin/livestock/SprintMixin). */
	public interface Sprinter {
		int horsingaround$maxSprint();
	}

	private LivestockCompat() {
	}

	/** Whether its own riding is the one its horses use, on this side: the server's setting, or what it told this client. */
	public static boolean itsRiding(final Level level) {
		return LOADED && (level.isClientSide() ? ServerRules.livestockRides : HorseConfig.get().livestockRidingStyle == HorseConfig.LivestockRidingStyle.LIVESTOCK);
	}

	/** Whether this is one of its horses, and this mod rides it. */
	public static boolean ours(final Entity horse) {
		//? if >=26.1 {
		return LOADED && horse.is(HORSES) && !itsRiding(horse.level());
		//?} else
		/*return LOADED && horse.getType().is(HORSES) && !itsRiding(horse.level());*/
	}

	/** Whether no fall hurts the horse or its rider. */
	static boolean fallsUnhurt(final Entity horse) {
		return LOADED && horse instanceof Mount mount && mount.horsingaround$fallsUnhurt();
	}
}
