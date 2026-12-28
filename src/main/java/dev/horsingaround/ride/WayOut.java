package dev.horsingaround.ride;

import static dev.horsingaround.ride.RideTuning.*;

import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

/**
 * Whether a horse pulling a cart could get out again from below a drop it can't climb back up (user, 2026-12-27: wagons got
 * stuck down holes and caves). On a hillside it can, on down the hill; in a pit or down a cave it can't, and it won't go in.
 * Blocks count whole here, near enough for that. The rider's client only, like {@link Awareness}; allocates nothing.
 */
final class WayOut {
	/** How far from where it lands a way out is looked for, blocks. */
	private static final int REACH = 10;
	private static final int SIZE = 2 * REACH + 1;
	/** That far off, sky light this bright is out in the open, not further into a cave. */
	private static final int OUTDOORS = 8;
	private static final int DEEPEST = 10;
	private static final int NONE = Integer.MIN_VALUE;
	private static final int LOOK_TICKS = 4;
	private static final float[] SIDES = {0.0F, 0.7F, -0.7F};

	private static final BlockPos.MutableBlockPos POS = new BlockPos.MutableBlockPos();
	private static final boolean[] SEEN = new boolean[SIZE * SIZE];
	private static final int[] CELLS = new int[SIZE * SIZE];
	private static final int[] FLOORS = new int[SIZE * SIZE];

	private WayOut() {
	}

	/** Looks {@code range} blocks ahead for a drop into somewhere with no way out, and has the horse refuse it ({@link RideState#cartFall}). */
	static void look(final AbstractHorse horse, final RideState s, final float range) {
		if (Float.isNaN(s.cartYaw)) {
			s.cartFall = Double.MAX_VALUE;
			return;
		}
		if (horse.tickCount % LOOK_TICKS != 0) {
			return;
		}
		s.cartFall = Double.MAX_VALUE;
		final Level level = horse.level();
		final float rad = horse.getYRot() * Mth.DEG_TO_RAD;
		final float sin = Mth.sin(rad);
		final float cos = Mth.cos(rad);
		for (final float side : SIDES) {
			int floor = Mth.floor(horse.getY() + 0.5);
			for (float m = 0.5F; m <= range + 1.0F; m += 0.5F) {
				final int x = Mth.floor(horse.getX() - sin * m - cos * side);
				final int z = Mth.floor(horse.getZ() + cos * m - sin * side);
				final int next = floor(level, x, z, floor);
				if (next == NONE) {
					break;
				}
				if (floor - next > CART_BACK_STEP && !leadsOut(level, x, next, z, floor)) {
					s.cartFall = CART_BACK_STEP + LEDGE_TOP_LAYER;
					return;
				}
				floor = next;
			}
		}
	}

	/** Whether from (x, floor, z) there is a way back up to {@code start}, or away into the open, climbing no more than it can backing up. */
	private static boolean leadsOut(final Level level, final int x, final int floor, final int z, final int start) {
		Arrays.fill(SEEN, false);
		int count = 1;
		CELLS[0] = REACH * SIZE + REACH;
		FLOORS[0] = floor;
		SEEN[CELLS[0]] = true;
		for (int i = 0; i < count; i++) {
			final int cx = CELLS[i] % SIZE;
			final int cz = CELLS[i] / SIZE;
			for (int way = 0; way < 4; way++) {
				final int nx = cx + (way == 0 ? 1 : way == 1 ? -1 : 0);
				final int nz = cz + (way == 2 ? 1 : way == 3 ? -1 : 0);
				final int cell = nz * SIZE + nx;
				if (SEEN[cell]) {
					continue;
				}
				final int next = floor(level, x + nx - REACH, z + nz - REACH, FLOORS[i]);
				if (next == NONE) {
					continue;
				}
				if (next >= start) {
					return true;
				}
				SEEN[cell] = true;
				if (nx == 0 || nz == 0 || nx == SIZE - 1 || nz == SIZE - 1) {
					if (level.getBrightness(LightLayer.SKY, POS.set(x + nx - REACH, next, z + nz - REACH)) >= OUTDOORS) {
						return true;
					}
					continue;
				}
				CELLS[count] = cell;
				FLOORS[count++] = next;
			}
		}
		return false;
	}

	/** Where a horse coming from a floor at {@code from} would stand in this column: up to CART_BACK_STEP higher, or down; NONE at a wall, over lava or a chasm. */
	private static int floor(final Level level, final int x, final int z, final int from) {
		if (!free(level, x, from, z) || !free(level, x, from + 1, z)) {
			for (int up = 1; up <= CART_BACK_STEP; up++) {
				if (free(level, x, from + up, z) && free(level, x, from + up + 1, z)) {
					return from + up;
				}
			}
			return NONE;
		}
		for (int y = from; y > from - DEEPEST; y--) {
			final BlockState under = level.getBlockState(POS.set(x, y - 1, z));
			final FluidState fluid = under.getFluidState();
			if (fluid.is(FluidTags.LAVA)) {
				return NONE;
			}
			if (fluid.is(FluidTags.WATER) || !open(level, under)) {
				return y;
			}
		}
		return NONE;
	}

	private static boolean free(final Level level, final int x, final int y, final int z) {
		return open(level, level.getBlockState(POS.set(x, y, z)));
	}

	/** Whether the horse goes through the block at {@link #POS}. */
	private static boolean open(final Level level, final BlockState state) {
		return state.isAir() || Foliage.leavesOpen(level) && Foliage.isLeaves(state) || state.getCollisionShape(level, POS).isEmpty();
	}
}
