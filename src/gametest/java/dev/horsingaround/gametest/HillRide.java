package dev.horsingaround.gametest;

import dev.horsingaround.gametest.harness.TestInput;
import dev.horsingaround.gametest.harness.context.ClientGameTestContext;
import dev.horsingaround.gametest.harness.context.TestServerContext;
import dev.horsingaround.gametest.harness.context.TestSingleplayerContext;
import dev.horsingaround.ride.RideTuning;
import java.util.Locale;
import net.minecraft.util.Mth;

/** A ridden horse north over a hill of whole blocks and one of stairs: the tops of its legs stay inside its back, up and down both. */
final class HillRide {
	/** How much further out than on the flat a leg may be (blocks): a pixel and a half, which vanilla's donkeys reach for a frame. */
	private static final double MORE = 0.1;

	interface Check {
		void check(String name, double value, double min, double max);
	}

	private HillRide() {
	}

	/** The rider is mounted and alone on flat ground, 90 blocks of it ahead. Pictures from the side at a trot, named so. */
	static void over(final ClientGameTestContext ctx, final TestSingleplayerContext world, final int gait, final String name, final Check check) {
		final TestServerContext server = world.getServer();
		final TestInput input = ctx.getInput();
		final int[] at = ctx.computeOnClient(mc -> new int[] {Mth.floor(mc.player.getVehicle().getX()), Mth.floor(mc.player.getVehicle().getY() + 0.1), Mth.floor(mc.player.getVehicle().getZ()) - 18});
		final int x = at[0];
		final int z = at[2];
		for (int i = 0; i < 6; i++) {
			final int y = at[1] + i;
			fill(server, x, y, z - 4 - 2 * i, z - 34 + 2 * i, "grass_block");
			fill(server, x, y, z - 46 - i, z - 64 + i, "stone");
			fill(server, x, y, z - 46 - i, z - 46 - i, "stone_stairs[facing=north]");
			fill(server, x, y, z - 64 + i, z - 64 + i, "stone_stairs[facing=south]");
		}
		ctx.waitTicks(5);
		input.lookAt(180.0F, 10.0F);
		input.holdKey(o -> o.keyUp);
		ctx.waitTicks(3);
		for (int i = RideTuning.WALK; i < gait; i++) {
			input.pressKey(o -> o.keySprint);
			ctx.waitTicks(3);
		}
		ctx.runOnClient(mc -> LegProbe.arm(true));
		final double[] stops = {-1.5, -11.0, -27.0, -49.0, -61.0};
		final String[] names = {"flat", "up", "down", "up_stairs", "down_stairs"};
		int stop = 0;
		double front = -9.0;
		double hind = -9.0;
		double[] own = {0.0, 0.0};
		final StringBuilder where = new StringBuilder();
		for (int tick = 0; tick < 900 && stop < 5; tick++) {
			ctx.waitTick();
			if (ctx.computeOnClient(mc -> mc.player.getVehicle().getZ()) >= z + stops[stop]) {
				continue;
			}
			if (gait == RideTuning.TROT && stop > 0) {
				ModShots.side(ctx, world, name + "_" + names[stop]);
			}
			if (stop % 2 == 0) {
				ctx.waitTicks(stop == 0 ? 0 : 4);
				final double[] most = ctx.computeOnClient(mc -> new double[] {Math.max(LegProbe.throughMost[0], LegProbe.throughMost[1]), Math.max(LegProbe.throughMost[2], LegProbe.throughMost[3])});
				where.append(String.format(Locale.ROOT, " %s %.3f, %.3f;", stop == 0 ? "flat" : stop == 2 ? "blocks" : "stairs", most[0], most[1]));
				if (stop == 0) {
					// (Its own animation has them this high.)
					own = most;
				}
				front = Math.max(front, most[0]);
				hind = Math.max(hind, most[1]);
				ctx.runOnClient(mc -> LegProbe.reset());
			}
			stop++;
		}
		input.releaseKey(o -> o.keyUp);
		ctx.runOnClient(mc -> LegProbe.arm(false));
		final String of = name + (gait == RideTuning.GALLOP ? " at a gallop" : " at a trot");
		check.check(of + ": over both hills (places passed)", stop, 5.0, 5.0);
		check.check(of + ": no front leg out through its back (blocks above it; front, hind:" + where + ")", front, -9.0, Math.max(own[0], 0.0) + MORE);
		check.check(of + ": no hind leg either", hind, -8.0, Math.max(own[1], 0.0) + MORE);
		ctx.waitTicks(20);
	}

	private static void fill(final TestServerContext server, final int x, final int y, final int from, final int to, final String block) {
		server.runCommand(String.format(Locale.ROOT, "fill %d %d %d %d %d %d minecraft:%s", x - 3, y, from, x + 3, y, to, block));
	}
}
