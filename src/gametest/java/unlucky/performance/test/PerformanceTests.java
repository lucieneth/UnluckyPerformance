package unlucky.performance.test;

import java.util.function.BiConsumer;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import unlucky.performance.render.cache.FrameSaverTest;
import unlucky.performance.render.cache.GeometryCacheTest;
import unlucky.performance.render.cache.NearbyLightTest;
import unlucky.performance.render.parallel.ParallelFrameCheck;
import unlucky.performance.render.terrain.FastTerrainTest;

/** The settings first, then every feature in a world. Set UNLUCKY_ONLY to a name below to run just that one. */
public final class PerformanceTests implements FabricClientGameTest {
	private static final Logger LOGGER = LoggerFactory.getLogger("unlucky-performance-test");

	@Override
	public void runTest(ClientGameTestContext context) {
		SettingsTest.run(context);
		if (wanted("Benchmark")) BenchmarkTest.run(context);
		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			singleplayer.getConnection().waitForChunksRender();
			step("FastTerrain", context, singleplayer, FastTerrainTest::run);
			step("FrameSaver", context, singleplayer, FrameSaverTest::run);
			step("NearbyLight", context, singleplayer, NearbyLightTest::run);
			step("GeometryCache", context, singleplayer, GeometryCacheTest::run);
			step("MultiThread", context, singleplayer, (c, server) -> ParallelFrameCheck.run(c, singleplayer));
			step("WholeFrames", context, singleplayer, WholeFramesTest::run);
			step("Limits", context, singleplayer, LimitsTest::run);
		}
	}

	private static boolean wanted(String name) {
		String only = System.getenv("UNLUCKY_ONLY");
		return only == null || only.equals(name);
	}

	private static void step(String name, ClientGameTestContext context, TestSingleplayerContext singleplayer,
			BiConsumer<ClientGameTestContext, TestServerContext> test) {
		if (!wanted(name)) return;
		long start = System.nanoTime();
		test.accept(context, singleplayer.getServer());
		LOGGER.info("[done] {} in {} s", name, (System.nanoTime() - start) / 1_000_000_000L);
	}
}
