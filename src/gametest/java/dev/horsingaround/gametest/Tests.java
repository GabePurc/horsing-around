package dev.horsingaround.gametest;

import dev.horsingaround.gametest.harness.ClientGameTest;
import java.util.List;

/**
 * Every client test, in the order a game runs them (each picks itself from -Dhorsingaround.tests); the summary last. The
 * harness (src/gametest/.../harness) runs them on every loader.
 */
public final class Tests {
	private Tests() {
	}

	public static List<ClientGameTest> all() {
		// (Icy's, Real Camera's and the store's and gallery's are 26.3's alone until their compat packs move, issue 127.)
		return List.of(
			new RideFeelTest(), new TerrainRideTest(), new PerfTest(), new MountsTest(), new ServerRideTest(), new HatTest(),
			new SettingsTest(), new ThirdPersonTest(), new SpatialGuiTest(),
			//? if forge && <1.20.2 || neoforge && <1.21.2
			/*new LivestockTest(), new LivestockFeaturesTest(),*/
			//? if forge && <1.20.2 {
			/*// (Made only when asked for: without Realistic Horse Genetics its classes aren't there to load it with.)
			ctx -> {
				if (System.getProperty("horsingaround.tests", "").contains("genetics")) {
					new GeneticsTest().runTest(ctx);
				}
			},
			*///?}
			//? if >=26.3
			new IcyFeaturesTest(), new RealCameraTest(), new GalleryTest(), new StoreMediaTest(),
			new TestSummary()
		);
	}
}
