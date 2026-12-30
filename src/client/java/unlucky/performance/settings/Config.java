package unlucky.performance.settings;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonPrimitive;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;
import unlucky.performance.Features;
import unlucky.performance.UnluckyPerformance;

/** The settings on disk, in {@code config/unlucky-performance.json}. */
public final class Config {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final String ENABLED = "enabled";

	private Config() {
	}

	public static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve(UnluckyPerformance.ID + ".json");
	}

	public static void load() {
		Path file = file();
		if (!Files.exists(file)) return;
		try {
			read(GSON.fromJson(Files.readString(file), JsonObject.class));
		} catch (IOException | JsonParseException e) {
			UnluckyPerformance.LOGGER.warn("{} cannot be read, using the defaults", file, e);
		}
	}

	/** Takes over what the object holds and leaves the rest alone. */
	public static void read(@Nullable JsonObject json) {
		if (json == null) return;
		for (Feature feature : Features.ALL) {
			if (!(json.get(feature.key()) instanceof JsonObject values)) continue;
			for (Setting<?> setting : feature.settings()) {
				if (values.has(setting.key())) setting.read(values.get(setting.key()));
			}
			if (values.get(ENABLED) instanceof JsonPrimitive on && on.isBoolean()) feature.setEnabled(on.getAsBoolean());
		}
	}

	/** All settings as they are now. */
	public static JsonObject write() {
		JsonObject json = new JsonObject();
		for (Feature feature : Features.ALL) {
			JsonObject values = new JsonObject();
			values.addProperty(ENABLED, feature.isEnabled());
			for (Setting<?> setting : feature.settings()) values.add(setting.key(), setting.write());
			json.add(feature.key(), values);
		}
		return json;
	}

	public static void save() {
		Path file = file();
		Path next = file.resolveSibling(file.getFileName() + ".tmp");
		try {
			Files.createDirectories(file.getParent());
			Files.writeString(next, GSON.toJson(write()));
			Files.move(next, file, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			UnluckyPerformance.LOGGER.warn("{} cannot be saved", file, e);
		}
	}
}
