package unlucky.performance.benchmark;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;
import unlucky.performance.UnluckyPerformance;

/** What has to outlive a restart, or a crash: the player's own settings and the numbers so far. */
final class BenchmarkFile {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** The player's settings, for as long as they are not back. */
	@Nullable JsonObject player;
	/** Measuring right now. Still set at the next start only when the game was closed in between. */
	boolean running;
	/** The game was made ready for the run and has to be restarted. */
	boolean prepared;
	Report report = new Report();

	private static Path path() {
		return FabricLoader.getInstance().getConfigDir().resolve(UnluckyPerformance.ID + "-benchmark.json");
	}

	static BenchmarkFile load() {
		Path path = path();
		if (Files.exists(path)) {
			try {
				BenchmarkFile file = GSON.fromJson(Files.readString(path), BenchmarkFile.class);
				if (file != null) {
					if (file.report == null || file.report.plan != Plan.VERSION) file.report = new Report();
					return file;
				}
			} catch (IOException | JsonParseException e) {
				UnluckyPerformance.LOGGER.warn("{} cannot be read", path, e);
			}
		}
		return new BenchmarkFile();
	}

	void save() {
		Path path = path();
		Path next = path.resolveSibling(path.getFileName() + ".tmp");
		try {
			Files.createDirectories(path.getParent());
			Files.writeString(next, GSON.toJson(this));
			Files.move(next, path, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			UnluckyPerformance.LOGGER.warn("{} cannot be saved", path, e);
		}
	}
}
