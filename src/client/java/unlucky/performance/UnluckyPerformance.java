package unlucky.performance;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import unlucky.performance.benchmark.Benchmark;
import unlucky.performance.hud.HudCache;
import unlucky.performance.render.cache.TerrainChests;
import unlucky.performance.settings.Config;

public final class UnluckyPerformance implements ClientModInitializer {
	public static final String ID = "unlucky-performance";
	public static final Logger LOGGER = LoggerFactory.getLogger("Unlucky Performance");

	/** UnluckyClient brings the same features; two copies in one game would get in each other's way. */
	public static final boolean ACTIVE = !FabricLoader.getInstance().isModLoaded("unlucky");

	public static final boolean SODIUM = FabricLoader.getInstance().isModLoaded("sodium");

	/** The game's own HUD, for {@link unlucky.performance.feature.FrameSaver}. */
	public static final HudCache GAME_HUD = new HudCache("Game HUD");

	@Override
	public void onInitializeClient() {
		if (!ACTIVE) {
			LOGGER.info("UnluckyClient is installed and has the same features, so this mod stays out of the way");
			return;
		}
		TerrainChests.registerTints();
		Config.load();
		ClientTickEvents.END_CLIENT_TICK.register(client -> Features.tick());
		Benchmark.register();
	}
}
