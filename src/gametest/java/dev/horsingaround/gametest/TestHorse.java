package dev.horsingaround.gametest;

/**
 * The horse the ride tests ride: a vanilla horse, or with -Dhorsingaround.horse=<entity id> another mod's (the icys
 * compat pack rides one of Icy's Better Horses' breeds through the same tests, geneticsRide Realistic Horse Genetics').
 */
final class TestHorse {
	static final String TYPE = System.getProperty("horsingaround.horse", "minecraft:horse");
	/** Its box's width with nobody on it, blocks (vanilla's, or Realistic Horse Genetics': 1.2 at its full-size 1.1). */
	static final double WIDTH = genetics() ? 1.32 : 1.4;
	/** How far its body may come down onto its legs as it stops, blocks (Genetics' own trot lifts all four hooves at once: 0.043). */
	static final double STOP_DIP = genetics() ? 0.05 : 0.03;

	private static boolean genetics() {
		return TYPE.startsWith("horse_colors:");
	}

	private TestHorse() {
	}
}
