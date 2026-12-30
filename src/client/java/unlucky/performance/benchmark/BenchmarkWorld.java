package unlucky.performance.benchmark;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.HashSet;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelStorageSource;
import unlucky.performance.UnluckyPerformance;

/** The world of the benchmark: always the same seed, noon and clear, with nothing in it that moves by itself. */
final class BenchmarkWorld {
	/** The name of the folder. It is deleted after every run, so it must never be one a player would pick. */
	private static final String ID = "unlucky-performance-benchmark-temporary";
	private static final String BAR = "unlucky_performance:benchmark";
	private static final String[] MOBS = {"cow", "pig", "sheep", "husk", "villager"};
	private static final String[] BLOCKS = {"chest", "ender_chest", "barrel", "decorated_pot"};
	private static final int CROWD = 400;

	/** The blocks of the crowd, to take them away again. */
	private final List<String> placed = new ArrayList<>();

	static void create(Minecraft mc) {
		delete(mc);
		LevelSettings settings = new LevelSettings("Unlucky Performance benchmark", GameType.CREATIVE,
				new LevelSettings.DifficultySettings(Difficulty.NORMAL, false, false), true, WorldDataConfiguration.DEFAULT);
		mc.createWorldOpenFlows().createFreshLevel(ID, settings, new WorldOptions(Scene.SEED, true, false),
				WorldPresets::createNormalWorldDimensions, new TitleScreen());
	}

	static void delete(Minecraft mc) {
		if (!mc.getLevelSource().levelExists(ID)) return;
		try (LevelStorageSource.LevelStorageAccess access = mc.getLevelSource().createAccess(ID)) {
			access.deleteLevel();
		} catch (IOException e) {
			UnluckyPerformance.LOGGER.warn("The benchmark's world cannot be deleted", e);
		}
	}

	void setUp(Minecraft mc) {
		run(mc, List.of("gamemode creative @a", "time set 6000", "weather clear 999999",
				"gamerule advance_time false", "gamerule advance_weather false", "gamerule random_tick_speed 0",
				"gamerule spawn_mobs false", "gamerule mob_drops false", "gamerule show_advancement_messages false",
				"bossbar add " + BAR + " \"\"", "bossbar set " + BAR + " players @a"));
	}

	void show(Minecraft mc, String text, int round, int rounds) {
		run(mc, List.of("bossbar set " + BAR + " name \"" + text + "\"", "bossbar set " + BAR + " max " + rounds, "bossbar set " + BAR + " value " + round));
	}

	void go(Minecraft mc, Scene scene) {
		run(mc, List.of("tp @a " + scene.x() + ".5 " + scene.y() + " " + scene.z() + ".5 0 " + scene.pitch()));
	}

	/** Animals that came with the terrain wander, and would make every run different. */
	void clearMobs(Minecraft mc) {
		run(mc, List.of("kill @e[type=!player]"));
	}

	void placeCrowd(Minecraft mc, Scene scene) {
		IntegratedServer server = mc.getSingleplayerServer();
		if (server == null) return;
		server.execute(() -> {
			Random random = new Random(3);
			List<String> commands = new ArrayList<>();
			Set<Long> taken = new HashSet<>();
			for (int i = 0, tries = 0; i < CROWD && tries < CROWD * 20; tries++) {
				double angle = random.nextDouble() * Math.PI * 2, far = 5 + random.nextDouble() * 35;
				int x = scene.x() + (int) (Math.cos(angle) * far), z = scene.z() + (int) (Math.sin(angle) * far);
				int y = server.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				// Nothing under trees, where it would be out of sight, and one thing per place.
				if (y != server.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) || !taken.add(BlockPos.asLong(x, 0, z))) continue;
				if (i % 2 == 0) {
					commands.add("summon " + MOBS[i / 2 % MOBS.length] + " " + x + ".5 " + y + " " + z
							+ ".5 {NoAI:1b,Silent:1b,Invulnerable:1b,PersistenceRequired:1b}");
				} else {
					String at = x + " " + y + " " + z;
					placed.add(at);
					commands.add("setblock " + at + " " + BLOCKS[i / 2 % BLOCKS.length]);
				}
				i++;
			}
			run(server, commands);
		});
	}

	void removeCrowd(Minecraft mc) {
		IntegratedServer server = mc.getSingleplayerServer();
		if (server == null) return;
		server.execute(() -> {
			List<String> commands = new ArrayList<>(List.of("kill @e[type=!player]"));
			for (String at : placed) commands.add("setblock " + at + " air");
			placed.clear();
			run(server, commands);
		});
	}

	private static void run(Minecraft mc, List<String> commands) {
		IntegratedServer server = mc.getSingleplayerServer();
		if (server != null) server.execute(() -> run(server, commands));
	}

	private static void run(IntegratedServer server, List<String> commands) {
		for (String command : commands) {
			server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
		}
	}
}
