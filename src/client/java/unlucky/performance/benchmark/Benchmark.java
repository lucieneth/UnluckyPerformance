package unlucky.performance.benchmark;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import unlucky.performance.Features;
import unlucky.performance.UnluckyPerformance;
import unlucky.performance.feature.WholeFrames;
import unlucky.performance.gui.BenchmarkResultScreen;
import unlucky.performance.gui.BenchmarkScreen;
import unlucky.performance.settings.Config;
import unlucky.performance.util.SpeedTrial;

/**
 * Measures the same places in the same world with the same settings on every computer, with the mod off and on.
 *
 * <p>Whole frames only works from the first frame on, but can be switched off at any time. So the player restarts
 * the game once before the run, all places are measured with it, then again without it.
 */
public final class Benchmark {
	private static final boolean TEST = System.getProperty("fabric.client.gametest") != null;
	private static final int TICKS = 20;
	/** How often one mode is measured in one place at most, when the results do not agree. */
	private static final int MOST_REPEATS = 4;
	/** An untouched world has nearly all chunks after this, even on a slow processor. */
	private static final int LONGEST_WAIT = 300 * TICKS;

	private static @Nullable Benchmark running;
	private static boolean started;

	private enum Phase {
		OPENING, CHUNKS, WARMING, MEASURING
	}

	/** One measurement. The first of a mode only gets the game up to speed and does not count. */
	private record Round(Scene scene, Report.Mode mode, boolean counts) {
	}

	private record Pair(Sample first, Sample second, double spread) {
	}

	private record Sample(FrameTimes still, FrameTimes turning) {
		Sample() {
			this(new FrameTimes(), new FrameTimes());
		}
	}

	private final Minecraft mc = Minecraft.getInstance();
	private final Plan plan;
	private final BenchmarkFile file;
	private final BenchmarkWorld world = new BenchmarkWorld();
	private final Report report = new Report();
	private final List<Round> rounds = new ArrayList<>();
	private final Map<Report.Mode, List<Sample>> samples = new EnumMap<>(Report.Mode.class);
	private final boolean trialsPaused = SpeedTrial.paused;

	private Phase phase = Phase.OPENING;
	private int round, ticks, steady, chunks, direction;
	private boolean leaving;
	private long began, last;
	private Sample sample = new Sample();

	private Benchmark(Plan plan, BenchmarkFile file) {
		this.plan = plan;
		this.file = file;
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (running != null) running.tick();
		});
		ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
			if (started || !(screen instanceof TitleScreen)) return;
			started = true;
			// The game is still busy opening this screen.
			mc.schedule(() -> resume(mc));
		});
	}

	/** Goes on after a restart, or cleans up when the game ended in the middle of a run. */
	private static void resume(Minecraft mc) {
		BenchmarkFile file = BenchmarkFile.load();
		if (file.running) {
			giveBack(mc, file);
			BenchmarkWorld.delete(mc);
			mc.gui.setScreen(new BenchmarkScreen(mc.gui.screen(), "The game closed during the last benchmark. Your settings are back."));
		} else if (file.prepared) {
			mc.gui.setScreen(new BenchmarkScreen(mc.gui.screen(), null));
		}
	}

	public static boolean isRunning() {
		return running != null;
	}

	/** Whether the player went through the restart for this. */
	public static boolean isPrepared() {
		return BenchmarkFile.load().prepared;
	}

	/** Whether the game has to be restarted to measure everything. */
	public static boolean needsRestart() {
		return WholeFrames.available() && !Features.WHOLE_FRAMES.running() && !isPrepared();
	}

	public static @Nullable Report lastReport() {
		Report report = BenchmarkFile.load().report;
		return report.isEmpty() ? null : report;
	}

	/** Stores what the next start of the game needs. */
	public static void prepare() {
		Minecraft mc = Minecraft.getInstance();
		BenchmarkFile file = BenchmarkFile.load();
		if (file.player == null) file.player = PlayerSettings.take(mc);
		file.prepared = true;
		file.save();
		PlayerSettings.beforeRestart(mc);
	}

	/** The player changed their mind after {@link #prepare}. */
	public static void forget() {
		BenchmarkFile file = BenchmarkFile.load();
		if (file.prepared) giveBack(Minecraft.getInstance(), file);
	}

	private static void giveBack(Minecraft mc, BenchmarkFile file) {
		if (file.player != null) PlayerSettings.restore(mc, file.player);
		file.player = null;
		file.running = file.prepared = false;
		file.save();
	}

	public static void start(Plan plan) {
		if (running != null) return;
		Minecraft mc = Minecraft.getInstance();
		BenchmarkFile file = BenchmarkFile.load();
		JsonObject now = PlayerSettings.take(mc);
		file.player = file.player == null ? now : PlayerSettings.keep(file.player, now);
		file.prepared = false;
		file.running = true;
		file.save();
		running = new Benchmark(plan, file);
		running.begin();
	}

	private void begin() {
		SpeedTrial.paused = true;
		PlayerSettings.standard(mc, plan);
		boolean whole = Features.WHOLE_FRAMES.running();
		if (whole) {
			for (Scene scene : plan.scenes()) add(scene, Report.Mode.WHOLE, Report.Mode.WHOLE);
		} else {
			report.note(WholeFrames.available() ? "Whole frames did not start, so it is not in the result."
					: "Whole frames needs Vulkan and a graphics driver that supports it, so it is not in the result.");
		}
		for (Scene scene : plan.scenes()) {
			add(scene, Report.Mode.WITHOUT, Report.Mode.WITH, Report.Mode.WITH, Report.Mode.WITHOUT);
		}
		BenchmarkWorld.create(mc);
	}

	private void add(Scene scene, Report.Mode... modes) {
		if (scene == plan.scenes().getFirst()) rounds.add(new Round(scene, modes[1], false));
		for (Report.Mode mode : modes) rounds.add(new Round(scene, mode, true));
	}

	private void tick() {
		if (leaving) return;
		Screen screen = mc.gui.screen();
		if (screen instanceof PauseScreen) {
			end("The benchmark was stopped. Your settings are back.");
			return;
		}
		ticks++;
		if (phase == Phase.OPENING) {
			if (mc.level != null && mc.player != null && screen == null) {
				world.setUp(mc);
				arrive();
			} else if (ticks > LONGEST_WAIT) {
				end("The benchmark's world did not open. Your settings are back.");
			}
			return;
		}
		if (mc.level == null || mc.player == null) {
			end("The benchmark's world was closed. Your settings are back.");
			return;
		}
		if (screen != null) mc.gui.setScreen(null);
		mc.gui.toastManager().clear();
		mc.getFramerateLimitTracker().onInputReceived();
		hover(mc.player);
		if (phase == Phase.CHUNKS) {
			waitForChunks();
		} else if (phase == Phase.WARMING) {
			warm();
		}
	}

	private Round now() {
		return rounds.get(round);
	}

	private void hover(LocalPlayer player) {
		player.getAbilities().flying = true;
		player.setDeltaMovement(Vec3.ZERO);
	}

	private void enter(Phase next) {
		phase = next;
		ticks = steady = 0;
	}

	private void arrive() {
		Scene scene = now().scene();
		PlayerSettings.features(now().mode());
		world.go(mc, scene);
		world.show(mc, "Loading " + scene.name() + ". Press Esc to stop.", round, rounds.size());
		chunks = 0;
		samples.clear();
		enter(Phase.CHUNKS);
	}

	private void waitForChunks() {
		Scene scene = now().scene();
		look(0, scene.pitch());
		if (mc.player.position().distanceTo(new Vec3(scene.x() + 0.5, scene.y(), scene.z() + 0.5)) > 2) {
			if (ticks > LONGEST_WAIT) end("The benchmark could not reach its next place. Your settings are back.");
			return;
		}
		int loaded = mc.level.getChunkSource().getLoadedChunksCount();
		steady = loaded == chunks ? steady + 1 : 0;
		chunks = loaded;
		// The view is a circle, with a margin the server adds.
		double all = Math.PI * Math.pow(plan.distance() + 2.5, 2);
		boolean ready = loaded > all * 0.9 ? steady >= 3 * TICKS : steady >= 15 * TICKS;
		if (!ready && ticks < LONGEST_WAIT) return;
		if (!scene.biome().isEmpty()
				&& !mc.level.getBiome(mc.player.blockPosition()).unwrapKey().map(key -> key.identifier().getPath()).orElse("").equals(scene.biome())) {
			report.note("Another mod changes how worlds look, so do not compare this with other computers.");
		}
		world.clearMobs(mc);
		if (scene.crowd()) world.placeCrowd(mc, scene);
		startWarming();
	}

	private void startWarming() {
		Round now = now();
		PlayerSettings.features(now.mode());
		world.show(mc, now.scene().name() + " " + now.mode().text + ". Press Esc to stop.", round, rounds.size());
		direction = 0;
		enter(Phase.WARMING);
	}

	/** Every direction has to be on screen once, because hidden chunks are not built. */
	private void warm() {
		look(direction * 90, now().scene().pitch());
		if (ticks < TICKS / 2 || mc.gui.overlay() != null || !mc.levelRenderer.hasRenderedAllSections() && ticks < 30 * TICKS) return;
		ticks = 0;
		if (++direction < 4) return;
		System.gc();
		sample = new Sample();
		began = 0;
		enter(Phase.MEASURING);
	}

	/** Runs before every frame. */
	public static void beginFrame() {
		if (running != null && running.phase == Phase.MEASURING && !running.leaving) running.measure();
	}

	private void measure() {
		if (mc.player == null) return;
		long now = System.nanoTime();
		if (!TEST && !mc.isWindowActive()) {
			// Another window is in front and the numbers would be wrong. Starts over once the game is back.
			if (began != 0) world.show(mc, "Waiting for you to click the game window.", round, rounds.size());
			sample = new Sample();
			began = 0;
			return;
		}
		if (began == 0) began = last = now;
		long at = now - began, took = now - last;
		last = now;
		if (at >= plan.length()) {
			finishRound();
			return;
		}
		float pitch = now().scene().pitch();
		if (at < 4 * plan.look()) {
			if (at % plan.look() - took >= plan.skip()) sample.still.add(took);
			look(at / plan.look() * 90, pitch);
		} else {
			long turned = at - 4 * plan.look();
			if (turned - took >= plan.skip()) sample.turning.add(took);
			look(360f * turned / plan.turn(), pitch);
		}
	}

	private void look(float yaw, float pitch) {
		LocalPlayer player = mc.player;
		player.setYRot(yaw);
		player.yRotO = yaw;
		player.setXRot(pitch);
		player.xRotO = pitch;
		player.setYHeadRot(yaw);
		player.yHeadRotO = yaw;
	}

	private void finishRound() {
		Round done = now();
		if (done.counts()) samples.computeIfAbsent(done.mode(), key -> new ArrayList<>()).add(sample);
		round++;
		if (round == rounds.size() || now().scene() != done.scene()) repeatUnsteady(done.scene());
		boolean last = round == rounds.size();
		if (last || now().scene() != done.scene()) {
			samples.forEach((mode, repeats) -> report.add(mode, done.scene().name(), speed(repeats)));
			if (done.scene().crowd()) world.removeCrowd(mc);
			// Leaving the world in the middle of a frame is not safe.
			enter(Phase.CHUNKS);
			if (last) {
				report.describe(mc);
				end(null);
			} else {
				arrive();
			}
		} else {
			startWarming();
		}
	}

	/** Something else on the computer can spoil a measurement. Then the same one runs again. */
	private void repeatUnsteady(Scene scene) {
		samples.forEach((mode, repeats) -> {
			if (repeats.size() < MOST_REPEATS && steadiest(repeats).spread > Report.UNSTEADY) rounds.add(round, new Round(scene, mode, true));
		});
	}

	/** The two repeats that agree best. */
	private static Pair steadiest(List<Sample> repeats) {
		Pair best = null;
		for (int i = 0; i < repeats.size(); i++) {
			for (int j = i + 1; j < repeats.size(); j++) {
				Sample a = repeats.get(i), b = repeats.get(j);
				double spread = Math.max(apart(a.still, b.still), apart(a.turning, b.turning));
				if (best == null || spread < best.spread) best = new Pair(a, b, spread);
			}
		}
		return best;
	}

	private static double apart(FrameTimes a, FrameTimes b) {
		double slower = Math.min(a.fps(), b.fps());
		return slower <= 0 ? 0 : Math.max(a.fps(), b.fps()) / slower - 1;
	}

	private Report.Speed speed(List<Sample> repeats) {
		Pair pair = steadiest(repeats);
		FrameTimes still = new FrameTimes(), turning = new FrameTimes();
		for (Sample repeat : List.of(pair.first, pair.second)) {
			still.addAll(repeat.still);
			turning.addAll(repeat.turning);
		}
		report.spread = Math.max(report.spread, pair.spread);
		return new Report.Speed(still.fps(), still.slowest(), turning.fps(), turning.slowest());
	}

	/** Leaves the world and gives everything back. {@code problem} is null after a complete run. */
	private void end(@Nullable String problem) {
		leaving = true;
		mc.schedule(() -> {
			try {
				if (mc.level != null) {
					mc.level.disconnect(Gui.SAVING_LEVEL);
					mc.disconnectWithSavingScreen();
				}
				BenchmarkWorld.delete(mc);
			} catch (RuntimeException e) {
				UnluckyPerformance.LOGGER.error("The benchmark's world did not close", e);
			}
			SpeedTrial.paused = trialsPaused;
			if (problem == null) file.report = report;
			giveBack(mc, file);
			running = null;
			Screen title = new TitleScreen();
			mc.gui.setScreen(problem == null ? new BenchmarkResultScreen(title, report) : new BenchmarkScreen(title, problem));
			if (problem == null) UnluckyPerformance.LOGGER.info("Benchmark finished\n{}", report.text());
		});
	}
}
