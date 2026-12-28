package dev.horsingaround.gametest;

/**
 * The horse the ride tests ride: a vanilla horse, or with -Dhorsingaround.horse=<entity id> another mod's (the icys
 * compat pack rides one of Icy's Better Horses' breeds through the same tests, geneticsRide Realistic Horse Genetics', livestockRide
 * Livestock Overhaul's).
 */
final class TestHorse {
	static final String TYPE = System.getProperty("horsingaround.horse", "minecraft:horse");
	/** Its box's width with nobody on it, blocks (vanilla's; Realistic Horse Genetics', 1.2 at its full-size 1.1; or Livestock Overhaul's). */
	static final double WIDTH = genetics() ? 1.32 : livestock() ? 1.5 : 1.4;
	/** The same narrowed to its body, ridden. */
	static final double NARROW = livestock() ? 0.967 : 0.9;
	/** Whether its saddle hangs its stirrups where this mod can hold them (Livestock Overhaul's are fixed to it). */
	static final boolean STIRRUPS = !livestock();
	/** How far its body may come down onto its legs as it stops, blocks (Genetics' own trot lifts all four hooves at once: 0.043; Livestock Overhaul's 0.030). */
	static final double STOP_DIP = genetics() || livestock() ? 0.05 : 0.03;

	/**
	 * Livestock Overhaul's are longer in the leg (1.05 blocks against 0.63) and stand and stride further apart: on steps a hoof
	 * hangs over the next one lower for longer. And they are hurt by a shorter fall, so they slow more down steps.
	 */
	static final boolean LEGGY = livestock();

	private static boolean genetics() {
		return TYPE.startsWith("horse_colors:");
	}

	private static boolean livestock() {
		return TYPE.startsWith("dragnlivestock:");
	}

	private TestHorse() {
	}
}
