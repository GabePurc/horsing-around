//? if >=26.4 {
/*package dev.horsingaround.ride;

/^*
 * What {@code Mth.clamp} did until 26.4 dropped it ({@code stonecutter.gradle} points its calls here). Not Java's own
 * {@code Math.clamp}: that one throws when the limits cross.
 ^/
public final class Clamp {
	private Clamp() {
	}

	public static int clamp(final int value, final int min, final int max) {
		return Math.min(Math.max(value, min), max);
	}

	public static float clamp(final float value, final float min, final float max) {
		return value < min ? min : Math.min(value, max);
	}

	public static double clamp(final double value, final double min, final double max) {
		return value < min ? min : Math.min(value, max);
	}
}
*///?}
