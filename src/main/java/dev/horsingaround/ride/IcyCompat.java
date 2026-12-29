package dev.horsingaround.ride;

import dev.horsingaround.Platform;
import dev.horsingaround.net.ServerRules;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Icy's Better Horses (user request, 2026-10-31). With it installed too, the server picks whose riding horses use
 * ({@link HorseConfig#ridingStyle}: the host's setting in singleplayer, the server's own file on a server):
 * <ul>
 * <li>this mod's (the default): it rides Icy's breeds as well as vanilla's horses (the managed tag lists them), and Icy's
 * own riding that would change how they ride (gaits, double-tap auto-ride, swim boost, its speed abilities) is
 * turned off by the mixins in mixin/icy and client/mixin/icy; its breeds' speed abilities come back on this mod's gaits
 * and stamina (BreedTraits). Everything else of Icy's stays: breeds, bond, tack, carts, combat, rearing, its models.</li>
 * <li>Icy's: this mod leaves every horse alone.</li>
 * </ul>
 * Clients hear the server's choice in {@code StylePayload}.
 */
public final class IcyCompat {
	/** Its namespace, and its mod id on Fabric. */
	public static final String MOD_ID = "icys-better-horses";
	/** (Forge and NeoForge mod ids can't have hyphens: there it is {@code icys_better_horses}.) */
	public static final boolean LOADED = Platform.isModLoaded(MOD_ID) || Platform.isModLoaded("icys_better_horses");
	/** The horses Icy's mod rides: vanilla's horse, donkey, mule and undead horses, and its breeds. */
	private static final TagKey<net.minecraft.world.entity.EntityType<?>> ICY_HORSES = TagKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(MOD_ID, "horses"));
	/** What Icy's Brick Break smashes. */
	static final TagKey<net.minecraft.world.level.block.Block> BREAKABLE = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(MOD_ID, "horse_breakable"));
	private static final MethodHandles.Lookup LOOKUP = MethodHandles.publicLookup();

	private IcyCompat() {
	}

	/** Whether Icy's riding is the one horses use, on this side: the server's setting, or what it told this client. */
	public static boolean icyRides(final Level level) {
		return LOADED && (level.isClientSide() ? ServerRules.icyRides : HorseConfig.get().ridingStyle == HorseConfig.RidingStyle.ICYS);
	}

	/** On this client: Icy's mod is installed, but the server rides horses with this mod. */
	public static boolean oursOnClient() {
		return LOADED && ServerRules.present && !ServerRules.icyRides;
	}

	/** A horse Icy's mod has its own hooks on. */
	public static boolean icyHorse(final Entity horse) {
		//? if >=26.1 {
		return LOADED && horse.is(ICY_HORSES);
		//?} else
		/*return LOADED && horse.getType().is(ICY_HORSES);*/
	}

	/** Icy's bond tier for the horse (0, 1, 2...; 0 if its mod changed and the bond can't be read). */
	public static int bondTier(final Entity horse) {
		if (Api.BOND == null || Api.BOND_TIER == null) {
			return 0;
		}
		try {
			return (int) Api.BOND_TIER.invokeExact((int) Api.BOND.invokeExact(horse));
		} catch (final Throwable e) {
			return 0;
		}
	}

	/**
	 * Whether Icy's own switch for a breed ability (BhAbility, by name) is on: its config (if it can't be read, as
	 * Icy's comes: only Brick Break is off).
	 */
	public static boolean abilityOn(final int trait) {
		final MethodHandle on = trait < Api.ABILITY_ON.length ? Api.ABILITY_ON[trait] : null;
		if (on == null) {
			return trait < BreedTraits.SHIRE;
		}
		try {
			return (boolean) on.invokeExact();
		} catch (final Throwable e) {
			return trait < BreedTraits.SHIRE;
		}
	}

	/**
	 * Which of the horse's breed abilities just went off, by Icy's number for its badge (shown for two seconds), or -1 for
	 * none.
	 */
	public static int pulse(final Entity horse) {
		if (Api.PULSE == null || Api.PULSE_VARIANT == null) {
			return -1;
		}
		try {
			final int pulse = (int) Api.PULSE.invokeExact(horse);
			return pulse == 0 ? -1 : (int) Api.PULSE_VARIANT.invokeExact(pulse);
		} catch (final Throwable e) {
			return -1;
		}
	}

	/** Whether one of Icy's breeds walks through cobwebs and berry bushes unhurt and unslowed (the Percheron, the Icelandic). */
	public static boolean unsnagged(final Entity horse) {
		if (!LOADED || Gear.UNSNAGGED == null) {
			return false;
		}
		try {
			return (boolean) Gear.UNSNAGGED.invokeExact(horse);
		} catch (final Throwable e) {
			return false;
		}
	}

	/** Whether the horse pulls one of Icy's carts: its riders sit on the cart's bench, which Icy's mod seats and rocks. */
	public static boolean pullsCart(final Entity horse) {
		if (!LOADED || Gear.CART == null) {
			return false;
		}
		try {
			return (boolean) Gear.CART.invokeExact(horse);
		} catch (final Throwable e) {
			return false;
		}
	}

	/** Whether the horse wears Icy's Glidewing Harness, switched on and charged: it glides down any drop and lands unhurt. */
	public static boolean glides(final Entity horse) {
		if (!LOADED || Gear.GLIDES == null) {
			return false;
		}
		try {
			return (boolean) Gear.GLIDES.invokeExact(horse);
		} catch (final Throwable e) {
			return false;
		}
	}

	/**
	 * The heading of the cart the horse pulls, as drawn (degrees; NaN if it pulls none): on the rider's client, the one
	 * the ride steers by (CartTrail turns it).
	 */
	public static float cartYaw(final Entity horse) {
		if (!LOADED || Gear.CART_ENTITY == null || Gear.CART_YAW == null || !pullsCart(horse)) {
			return Float.NaN;
		}
		try {
			final Object cart = (Object) Gear.CART_ENTITY.invokeExact(horse);
			return cart == null ? Float.NaN : (float) Gear.CART_YAW.invokeExact(cart);
		} catch (final Throwable e) {
			return Float.NaN;
		}
	}

	/** The horse this mod rides that pulls a stagecoach beside this one, drawn there on the client; null for any other. */
	public static @Nullable AbstractHorse coachLead(final AbstractHorse horse) {
		if (!LOADED || Gear.COACH_OF_PARTNER == null || Gear.CART_HORSE == null) {
			return null;
		}
		try {
			final Object coach = (Object) Gear.COACH_OF_PARTNER.invokeExact(horse);
			return coach != null && (Entity) Gear.CART_HORSE.invokeExact(coach) instanceof AbstractHorse lead && RideStateHolder.managedRide(lead) != null ? lead : null;
		} catch (final Throwable e) {
			return null;
		}
	}

	/** How one of Icy's carts is built (the small cart's if it can't be read). */
	public static CartTrail.Shape cartShape(final Entity cart) {
		try {
			if (Gear.COACH != null && (boolean) Gear.COACH.invokeExact(cart)) {
				return CartTrail.Shape.COACH;
			}
			if (Gear.LARGE != null && (boolean) Gear.LARGE.invokeExact(cart)) {
				return CartTrail.Shape.WAGON;
			}
		} catch (final Throwable e) {
			// (The small cart's, below.)
		}
		return CartTrail.Shape.SMALL;
	}

	/** The cart a rider sits in, or that a horse it rides pulls, if any: {@code vehicle} is the cart or the horse. */
	public static CartTrail.@Nullable Lean cartLean(final Entity vehicle) {
		if (!LOADED) {
			return null;
		}
		if (vehicle instanceof CartTrail.Lean cart) {
			return cart;
		}
		// (Any rider of anything asks: only a horse has Icy's gear to look up.)
		if (!(vehicle instanceof AbstractHorse) || Gear.CART_ENTITY == null || !pullsCart(vehicle)) {
			return null;
		}
		try {
			return (Object) Gear.CART_ENTITY.invokeExact(vehicle) instanceof CartTrail.Lean cart ? cart : null;
		} catch (final Throwable e) {
			return null;
		}
	}

	/**
	 * The heading, as drawn, of the cart a rider is on behind a horse this mod rides: {@code vehicle} is the horse that
	 * pulls it (the rider is on its bench) or the cart (in its back). NaN for anything else. Icy's own, so it holds where
	 * this mod's cart hooks don't fit.
	 */
	public static float riddenCartYaw(final Entity vehicle, final float partialTick) {
		if (!LOADED || Gear.CART_CLASS == null || Gear.CART_ENTITY == null || Gear.CART_YAW_AT == null || Gear.CART_HORSE == null) {
			return Float.NaN;
		}
		try {
			final Object cart;
			final Entity horse;
			if (vehicle instanceof AbstractHorse) {
				cart = pullsCart(vehicle) ? (Object) Gear.CART_ENTITY.invokeExact(vehicle) : null;
				horse = vehicle;
			} else if (Gear.CART_CLASS.isInstance(vehicle)) {
				cart = vehicle;
				horse = (Entity) Gear.CART_HORSE.invokeExact((Object) vehicle);
			} else {
				return Float.NaN;
			}
			return cart == null || RideStateHolder.managedRide(horse) == null ? Float.NaN : (float) Gear.CART_YAW_AT.invokeExact(cart, partialTick);
		} catch (final Throwable e) {
			return Float.NaN;
		}
	}

	/** How far above its feet Icy's mod has the driver of a cart seated, and turns them about. */
	public static float seatPivot(final Entity driver, final Entity horse) {
		//? if >=1.20.5 {
		return (float) driver.getVehicleAttachmentPoint(horse).y;
		//?} else {
		/*try {
			return Gear.SEAT_DROP == null ? 0.0F : (float) (double) Gear.SEAT_DROP.invokeExact(driver);
		} catch (final Throwable e) {
			return 0.0F;
		}
		*///?}
	}

	/** Whether the cart the horse pulls has something too tall to roll over right behind it. */
	public static boolean cartBlockedBehind(final Entity horse) {
		final CartTrail.Lean cart = cartLean(horse);
		return cart != null && cart.horsingaround$blockedBehind();
	}

	/**
	 * Whether the horse wears Icy's horseshoes, switched on: they let it walk on powder snow. Read from the gear flags
	 * Icy's mod sends clients, so it holds on the rider's client too (the shoes themselves are only on the server).
	 */
	public static boolean shod(final Entity horse) {
		if (!LOADED || Gear.SHOD == null || !(horse instanceof AbstractHorse)) {
			return false;
		}
		try {
			// (The switch on if it can't be read.)
			return (Gear.HOOVES_ON == null || (boolean) Gear.HOOVES_ON.invokeExact()) && (boolean) Gear.SHOD.invokeExact(horse);
		} catch (final Throwable e) {
			return false;
		}
	}

	/**
	 * Icy's gear, looked up the first time it's needed: (Entity) boolean, a cart in the harness slot; a working harness;
	 * shoes in the hoof slot; () boolean, the shoes' switch; (Entity) boolean, a wagon, a stagecoach; and
	 * (Entity) Object, the horse's cart, and (Object) float, its heading as drawn.
	 */
	private static final class Gear {
		private static final @Nullable Class<?> HORSE_DATA = find(() -> Class.forName("icy.betterhorses.net.IHorseData"));
		private static final @Nullable Class<?> CART_CLASS = find(() -> Class.forName("icy.betterhorses.net.entity.HorseCartEntity"));
		static final @Nullable MethodHandle CART = find(() -> LOOKUP.findVirtual(HORSE_DATA, "bh_hasCartGear", MethodType.methodType(boolean.class))
			.asType(MethodType.methodType(boolean.class, Entity.class)));
		static final @Nullable MethodHandle GLIDES = find(() -> LOOKUP.findStatic(Class.forName("icy.betterhorses.net.feature.Stabilizer"), "hasStabilizerGear", MethodType.methodType(boolean.class, HORSE_DATA))
			.asType(MethodType.methodType(boolean.class, Entity.class)));
		static final @Nullable MethodHandle SHOD = find(() -> {
			final Class<?> slot = Class.forName("icy.betterhorses.net.inventory.GearSlot");
			return MethodHandles.insertArguments(LOOKUP.findVirtual(HORSE_DATA, "bh_hasGear", MethodType.methodType(boolean.class, slot)), 1, slot.getField("HOOVES").get(null))
				.asType(MethodType.methodType(boolean.class, Entity.class));
		});
		static final @Nullable MethodHandle UNSNAGGED = find(() -> LOOKUP.findStatic(Class.forName("icy.betterhorses.net.feature.breed.SlowBlockImmunity"), "ignoresSlowBlocks", MethodType.methodType(boolean.class, Entity.class)));
		static final @Nullable MethodHandle HOOVES_ON = find(() -> LOOKUP.findStatic(Class.forName("icy.betterhorses.net.BhConfig"), "hoovesEnabled", MethodType.methodType(boolean.class)));
		static final @Nullable MethodHandle COACH_OF_PARTNER = find(() -> LOOKUP.findStatic(CART_CLASS, "clientCoachOfPartner", MethodType.methodType(CART_CLASS, AbstractHorse.class))
			.asType(MethodType.methodType(Object.class, AbstractHorse.class)));
		static final @Nullable MethodHandle LARGE = cartIs("isLarge");
		static final @Nullable MethodHandle COACH = cartIs("isCoach");
		static final @Nullable MethodHandle CART_ENTITY = find(() -> LOOKUP.findVirtual(HORSE_DATA, "bh_getCartEntity", MethodType.methodType(CART_CLASS))
			.asType(MethodType.methodType(Object.class, Entity.class)));
		static final @Nullable MethodHandle CART_YAW = find(() -> MethodHandles.insertArguments(LOOKUP.findVirtual(CART_CLASS, "gluedRenderYaw", MethodType.methodType(float.class, float.class)), 1, 1.0F)
			.asType(MethodType.methodType(float.class, Object.class)));
		/** (Object, float) float: a cart's heading as drawn at a part-tick, and (Object) Entity: the horse it is hitched to. */
		static final @Nullable MethodHandle CART_YAW_AT = find(() -> LOOKUP.findVirtual(CART_CLASS, "gluedRenderYaw", MethodType.methodType(float.class, float.class))
			.asType(MethodType.methodType(float.class, Object.class, float.class)));
		static final @Nullable MethodHandle CART_HORSE = find(() -> LOOKUP.findVirtual(CART_CLASS, "boundHorse", MethodType.methodType(AbstractHorse.class))
			.asType(MethodType.methodType(Entity.class, Object.class)));

		//? if <1.20.5
		/*static final @Nullable MethodHandle SEAT_DROP = find(() -> LOOKUP.findStatic(Class.forName("icy.betterhorses.net.BhRiderSeat"), "seatDrop", MethodType.methodType(double.class, Entity.class)));*/

		private static @Nullable MethodHandle cartIs(final String question) {
			return find(() -> {
				final Class<?> type = Class.forName("icy.betterhorses.net.entity.CartType");
				return MethodHandles.filterReturnValue(
					LOOKUP.findVirtual(CART_CLASS, "type", MethodType.methodType(type)),
					LOOKUP.findVirtual(type, question, MethodType.methodType(boolean.class))
				).asType(MethodType.methodType(boolean.class, Entity.class));
			});
		}
	}

	/** Icy's API, looked up the first time it's needed (only ever with Icy's mod installed). */
	private static final class Api {
		private static final @Nullable Class<?> HORSE_DATA = find(() -> Class.forName("icy.betterhorses.net.IHorseData"));
		/** (Entity) int: the horse's bond, and (int) int: its tier. */
		static final @Nullable MethodHandle BOND = find(() -> LOOKUP.findVirtual(HORSE_DATA, "bh_getBond", MethodType.methodType(int.class))
			.asType(MethodType.methodType(int.class, Entity.class)));
		static final @Nullable MethodHandle BOND_TIER = find(() -> LOOKUP.findStatic(Class.forName("icy.betterhorses.net.BhHorseTraits"), "bondTier", MethodType.methodType(int.class, int.class)));
		/** () boolean, by BreedTraits' trait: the switches for the Quarter Horse's burst, the Thoroughbred's top end, the Arabian's endurance,
		 * the draughts' Brick Break. */
		static final @Nullable MethodHandle[] ABILITY_ON = {null, ability("QUARTER_BURST"), ability("THOROUGHBRED_TOP_END"), ability("ARABIAN_ENDURANCE"),
			ability("SHIRE_BRICK"), ability("BELGIAN_BRICK")};
		/** (Entity) int: the horse's pulse, 0 when nothing just went off, and (int) int: which it is. */
		static final @Nullable MethodHandle PULSE = find(() -> LOOKUP.findVirtual(HORSE_DATA, "bh_getPulse", MethodType.methodType(int.class))
			.asType(MethodType.methodType(int.class, Entity.class)));
		static final @Nullable MethodHandle PULSE_VARIANT = find(() -> LOOKUP.findStatic(Class.forName("icy.betterhorses.net.BhSurge"), "variant", MethodType.methodType(int.class, int.class)));

		private static @Nullable MethodHandle ability(final String name) {
			return find(() -> {
				final Class<?> ability = Class.forName("icy.betterhorses.net.BhAbility");
				return LOOKUP.findVirtual(ability, "on", MethodType.methodType(boolean.class)).bindTo(ability.getField(name).get(null));
			});
		}
	}

	/** A lookup into Icy's mod, which may throw if that mod changed. */
	private interface Find<T> {
		T find() throws ReflectiveOperationException;
	}

	/**
	 * What {@code lookup} finds, or null if Icy's mod doesn't have it (any more), or has it but its class won't load. Each is
	 * looked up on its own, so a change in that mod turns off only the part of the compat that uses what changed.
	 */
	private static <T> @Nullable T find(final Find<T> lookup) {
		try {
			return lookup.find();
		} catch (final ReflectiveOperationException | RuntimeException | LinkageError e) {
			return null;
		}
	}
}
