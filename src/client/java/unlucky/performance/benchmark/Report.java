package unlucky.performance.benchmark;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.device.DeviceInfo;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.debug.DebugEntrySystemSpecs;
import org.jspecify.annotations.Nullable;
import unlucky.performance.UnluckyPerformance;
import unlucky.performance.render.parallel.ParallelFrame;

/** The numbers of a benchmark. Gson stores it as it is. */
public final class Report {
	/** What was switched on. */
	public enum Mode {
		WITHOUT("without the mod"),
		WITH("with the mod"),
		WHOLE("with the mod and Whole frames");

		public final String text;

		Mode(String text) {
			this.text = text;
		}
	}

	/** Average FPS and the FPS of the slowest hundredth, first standing still, then turning around. */
	public record Speed(double still, double stillSlowest, double turning, double turningSlowest) {
		public double average(boolean turn) {
			return turn ? turning : still;
		}

		public double slowest(boolean turn) {
			return turn ? turningSlowest : stillSlowest;
		}
	}

	/** More than this much between two rounds of the same thing, and something else was using the computer. */
	static final double UNSTEADY = 0.1;
	private static final int NAME_WIDTH = 16;

	int plan = Plan.VERSION;
	Map<Mode, Map<String, Speed>> speeds = new EnumMap<>(Mode.class);
	/** The largest difference between two rounds of the same thing, as a share. */
	double spread;
	Map<String, String> computer = new LinkedHashMap<>();
	List<String> notes = new ArrayList<>();

	void add(Mode mode, String scene, Speed speed) {
		speeds.computeIfAbsent(mode, key -> new LinkedHashMap<>()).put(scene, speed);
	}

	void note(String note) {
		if (!notes.contains(note)) notes.add(note);
	}

	public boolean isEmpty() {
		return speeds.isEmpty();
	}

	/** What was measured, with less switched on first. */
	public List<Mode> modes() {
		return speeds.keySet().stream().sorted().toList();
	}

	public List<String> scenes() {
		return speeds.isEmpty() ? List.of() : List.copyOf(speeds.values().iterator().next().keySet());
	}

	public @Nullable Speed speed(Mode mode, String scene) {
		Map<String, Speed> scenes = speeds.get(mode);
		return scenes == null ? null : scenes.get(scene);
	}

	/** The mode with the most switched on, for the comparison with {@link Mode#WITHOUT}. */
	public Mode best() {
		return speeds.containsKey(Mode.WHOLE) ? Mode.WHOLE : Mode.WITH;
	}

	/** The geometric mean over all scenes, so that no single fast one decides it. */
	public double overall(Mode mode, boolean turn, boolean slowest) {
		Map<String, Speed> scenes = speeds.get(mode);
		if (scenes == null || scenes.isEmpty()) return 0;
		double sum = 0;
		for (Speed speed : scenes.values()) sum += Math.log(Math.max(0.01, slowest ? speed.slowest(turn) : speed.average(turn)));
		return Math.exp(sum / scenes.size());
	}

	public static String gain(double from, double to) {
		return from <= 0 || to <= 0 ? "-" : String.format(Locale.ROOT, "%+.0f%%", (to / from - 1) * 100);
	}

	public List<String> notes() {
		List<String> all = new ArrayList<>(notes);
		if (spread > UNSTEADY) {
			all.add(String.format(Locale.ROOT, "The FPS moved by up to %.0f%% between repeats. Close other programs and run it again.",
					spread * 100));
		}
		return all;
	}

	/** Fills in what it was measured on. */
	void describe(Minecraft mc) {
		Map<String, String> now = new LinkedHashMap<>();
		DeviceInfo device = RenderSystem.getDevice().getDeviceInfo();
		now.put("Graphics card", device.name());
		now.put("Processor", DebugEntrySystemSpecs.getCpuInfo());
		now.put("Graphics API", device.backendName() + ", driver " + device.driverInfo());
		now.put("Resolution", mc.getWindow().getWidth() + "x" + mc.getWindow().getHeight()
				+ (mc.options.fullscreen().get() ? " fullscreen" : " window"));
		now.put("Game", "Minecraft " + SharedConstants.getCurrentVersion().name() + ", Unlucky Performance " + version(UnluckyPerformance.ID)
				+ ", " + (UnluckyPerformance.SODIUM ? "Sodium " + version("sodium") : "no Sodium"));
		now.put("Settings", "Fancy, " + mc.options.renderDistance().get() + " chunks, VSync off, " + (ParallelFrame.shadersOn() ? "shaders on" : "no shaders"));
		computer = now;
	}

	public Map<String, String> computer() {
		return computer;
	}

	private static String version(String mod) {
		return FabricLoader.getInstance().getModContainer(mod).map(found -> found.getMetadata().getVersion().getFriendlyString()).orElse("?");
	}

	/** The whole result for a chat or a forum post. */
	public String text() {
		StringBuilder text = new StringBuilder("```\nUnlucky Performance benchmark " + plan + "\n");
		computer.forEach((name, value) -> text.append(name).append(": ").append(value).append('\n'));
		table(text, "Standing still", false);
		table(text, "Looking around", true);
		for (String note : notes()) text.append("\nNote: ").append(note);
		if (!notes().isEmpty()) text.append('\n');
		return text.append("```").toString();
	}

	private void table(StringBuilder text, String title, boolean turn) {
		text.append('\n').append(title).append(", average FPS (slowest 1%)\n");
		int number = 1;
		for (Mode mode : modes()) text.append("  ").append(number++).append(" = ").append(mode.text).append('\n');
		for (String scene : scenes()) {
			StringBuilder line = new StringBuilder(pad(scene, NAME_WIDTH));
			for (Mode mode : modes()) {
				Speed speed = speed(mode, scene);
				line.append(pad(speed == null ? "-" : pair(speed.average(turn), speed.slowest(turn)), NAME_WIDTH));
			}
			Speed from = speed(Mode.WITHOUT, scene), to = speed(best(), scene);
			text.append(line).append(from == null || to == null ? "" : gain(from.average(turn), to.average(turn))).append('\n');
		}
		StringBuilder line = new StringBuilder(pad("Overall", NAME_WIDTH));
		for (Mode mode : modes()) line.append(pad(pair(overall(mode, turn, false), overall(mode, turn, true)), NAME_WIDTH));
		text.append(line).append(gain(overall(Mode.WITHOUT, turn, false), overall(best(), turn, false))).append('\n');
	}

	private static String pair(double average, double slowest) {
		return String.format(Locale.ROOT, "%.0f (%.0f)", average, slowest);
	}

	private static String pad(String text, int width) {
		return text.length() >= width ? text + ' ' : text + " ".repeat(width - text.length());
	}
}
