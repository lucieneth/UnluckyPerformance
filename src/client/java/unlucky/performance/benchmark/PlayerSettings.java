package unlucky.performance.benchmark;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.GraphicsPreset;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import unlucky.performance.Features;
import unlucky.performance.settings.Config;
import unlucky.performance.settings.Feature;
import unlucky.performance.settings.Setting;

/** Takes note of the player's settings, puts the benchmark's in their place and brings the player's back. */
final class PlayerSettings {
	private static final String OPTIONS = "options", FEATURES = "features", VSYNC = "vsync", PAUSE = "pauseOnLostFocus";
	/** The game's own value for "Unlimited". */
	private static final int UNLIMITED = 260;

	/** Low, because the test is about drawing and not about the world's own work. */
	private static final int SIMULATION = 5;

	private PlayerSettings() {
	}

	private static Map<String, OptionInstance<?>> options(Options options) {
		Map<String, OptionInstance<?>> all = new LinkedHashMap<>();
		// First, because setting a preset sets most of the others.
		all.put("preset", options.graphicsPreset());
		all.put("renderDistance", options.renderDistance());
		all.put("simulationDistance", options.simulationDistance());
		all.put("entityDistance", options.entityDistanceScaling());
		all.put("biomeBlend", options.biomeBlendRadius());
		all.put("chunkUpdates", options.prioritizeChunkUpdates());
		all.put("ambientOcclusion", options.ambientOcclusion());
		all.put("clouds", options.cloudStatus());
		all.put("cloudRange", options.cloudRange());
		all.put("particles", options.particles());
		all.put("mipmaps", options.mipmapLevels());
		all.put("entityShadows", options.entityShadows());
		all.put("menuBlur", options.menuBackgroundBlurriness());
		all.put("cutoutLeaves", options.cutoutLeaves());
		all.put("improvedFog", options.improvedFog());
		all.put("improvedTransparency", options.improvedTransparency());
		all.put("weatherRadius", options.weatherRadius());
		all.put("anisotropy", options.maxAnisotropyBit());
		all.put("textureFiltering", options.textureFiltering());
		all.put("vignette", options.vignette());
		all.put(VSYNC, options.enableVsync());
		all.put("framerateLimit", options.framerateLimit());
		all.put("fov", options.fov());
		return all;
	}

	static JsonObject take(Minecraft mc) {
		JsonObject values = new JsonObject();
		options(mc.options).forEach((name, option) -> values.add(name, write(option)));
		values.addProperty(PAUSE, mc.options.pauseOnLostFocus);
		JsonObject taken = new JsonObject();
		taken.add(OPTIONS, values);
		taken.add(FEATURES, Config.write());
		return taken;
	}

	private static <T> JsonElement write(OptionInstance<T> option) {
		return option.codec().encodeStart(JsonOps.INSTANCE, option.get()).getOrThrow();
	}

	private static <T> void read(OptionInstance<T> option, JsonElement value) {
		option.codec().parse(JsonOps.INSTANCE, value).ifSuccess(option::set);
	}

	/** Brings back what {@link #take} saw and stores it. */
	static void restore(Minecraft mc, JsonObject taken) {
		Textures before = Textures.of(mc.options);
		if (taken.get(OPTIONS) instanceof JsonObject values) {
			options(mc.options).forEach((name, option) -> {
				if (values.has(name)) read(option, values.get(name));
			});
			if (values.has(PAUSE)) mc.options.pauseOnLostFocus = values.get(PAUSE).getAsBoolean();
		}
		before.reloadIfChanged(mc);
		if (taken.get(FEATURES) instanceof JsonObject features) Config.read(features);
		mc.options.save();
		Config.save();
	}

	/** The same for everybody: the game's Fancy preset and nothing that holds the FPS down. */
	static void standard(Minecraft mc, Plan plan) {
		Options options = mc.options;
		Textures before = Textures.of(options);
		options.graphicsPreset().set(GraphicsPreset.FANCY);
		options.applyGraphicsPreset(GraphicsPreset.FANCY);
		options.renderDistance().set(plan.distance());
		options.simulationDistance().set(SIMULATION);
		options.vignette().set(true);
		options.fov().set(70);
		options.framerateLimit().set(UNLIMITED);
		options.enableVsync().set(false);
		options.pauseOnLostFocus = false;
		before.reloadIfChanged(mc);
		for (Feature feature : Features.ALL) {
			// Whole frames only changes with a restart. Its state is what this start of the game tests.
			if (feature == Features.WHOLE_FRAMES) continue;
			feature.setEnabled(false);
			for (Setting<?> setting : feature.settings()) reset(setting);
		}
	}

	/** The settings that need the textures loaded again. The game only does that when its own screen closes. */
	private record Textures(Object mipmaps, Object anisotropy, Object filtering) {
		static Textures of(Options options) {
			return new Textures(options.mipmapLevels().get(), options.maxAnisotropyBit().get(), options.textureFiltering().get());
		}

		void reloadIfChanged(Minecraft mc) {
			if (equals(of(mc.options))) return;
			mc.updateMaxMipLevel(mc.options.mipmapLevels().get());
			mc.delayTextureReload();
		}
	}

	private static <T> void reset(Setting<T> setting) {
		setting.set(setting.initial);
	}

	/** Everything that adds FPS, without the two that lower the quality or the limit. */
	static void features(Report.Mode mode) {
		boolean on = mode != Report.Mode.WITHOUT;
		if (mode != Report.Mode.WHOLE && Features.WHOLE_FRAMES.isEnabled()) Features.WHOLE_FRAMES.setEnabled(false);
		Features.FAST_TERRAIN.setEnabled(on);
		Features.FRAME_SAVER.setEnabled(on);
		Features.GEOMETRY_CACHE.setEnabled(on);
		Features.MULTI_THREAD.setEnabled(on);
		Features.ITEM_FRAMES.setEnabled(on);
	}

	/** Whole frames needs VSync off from the first frame on, so both are stored for the next start. */
	static void beforeRestart(Minecraft mc) {
		mc.options.enableVsync().set(false);
		Features.WHOLE_FRAMES.setEnabled(true);
		mc.options.save();
		Config.save();
	}

	/** {@code now}, but with VSync and Whole frames as they were before the restart. */
	static JsonObject keep(JsonObject before, JsonObject now) {
		now.getAsJsonObject(OPTIONS).add(VSYNC, before.getAsJsonObject(OPTIONS).get(VSYNC));
		String key = Features.WHOLE_FRAMES.key();
		now.getAsJsonObject(FEATURES).add(key, before.getAsJsonObject(FEATURES).get(key));
		return now;
	}
}
