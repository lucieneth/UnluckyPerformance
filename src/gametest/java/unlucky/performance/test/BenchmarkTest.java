package unlucky.performance.test;

import static unlucky.performance.test.SettingsTest.require;

import com.google.gson.JsonObject;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import org.slf4j.LoggerFactory;
import unlucky.performance.Features;
import unlucky.performance.benchmark.Benchmark;
import unlucky.performance.benchmark.Plan;
import unlucky.performance.benchmark.Report;
import unlucky.performance.benchmark.Scene;
import unlucky.performance.gui.BenchmarkResultScreen;
import unlucky.performance.gui.BenchmarkScreen;
import unlucky.performance.settings.Config;

/** Runs the benchmark in small. Set UNLUCKY_BENCHMARK for the one players get. */
final class BenchmarkTest {
	private static final int LONGEST = 40 * 60 * 20;

	private BenchmarkTest() {
	}

	static void run(ClientGameTestContext context) {
		boolean full = System.getenv("UNLUCKY_BENCHMARK") != null;
		Plan plan = full ? Plan.STANDARD
				: new Plan(Scene.all().subList(3, 5), 4, 200_000_000L, 600_000_000L, 20_000_000L);
		int fov = context.computeOnClient(mc -> mc.options.fov().get());
		int distance = context.computeOnClient(mc -> mc.options.renderDistance().get());
		JsonObject before = context.computeOnClient(mc -> {
			mc.options.fov().set(83);
			mc.options.renderDistance().set(7);
			Features.FOCUS_FPS.setEnabled(true);
			return Config.write();
		});

		context.setScreen(() -> new BenchmarkScreen(new TitleScreen(), null));
		context.waitTicks(5);
		context.takeScreenshot("benchmark-start");

		context.runOnClient(mc -> Benchmark.start(plan));
		if (full) {
			context.waitFor(mc -> mc.level != null && mc.gui.screen() == null, LONGEST);
			for (int i = 0; i < 12 && Benchmark.isRunning(); i++) {
				context.waitTicks(i < 2 ? 100 : 600);
				context.takeScreenshot("benchmark-run-" + i);
			}
		}
		context.waitFor(mc -> !Benchmark.isRunning(), LONGEST);
		// The textures load again when the player had other settings.
		context.waitFor(mc -> mc.gui.overlay() == null, LONGEST);
		context.waitTicks(5);
		context.takeScreenshot("benchmark-result");
		context.runOnClient(mc -> {
			require(mc.gui.screen() instanceof BenchmarkResultScreen, "no result after the benchmark");
			Report report = Benchmark.lastReport();
			require(report != null && report.scenes().size() == plan.scenes().size(), "the result does not have every place");
			for (Scene scene : plan.scenes()) {
				for (Report.Mode mode : report.modes()) {
					Report.Speed speed = report.speed(mode, scene.name());
					require(speed != null && speed.still() > 0 && speed.turning() > 0 && speed.stillSlowest() > 0, scene + " has no FPS");
				}
			}
			LoggerFactory.getLogger("unlucky-performance-test").info("[benchmark]\n{}", report.text());
		});
		cleanedUp(context, before);

		context.runOnClient(mc -> Benchmark.start(plan));
		context.waitFor(mc -> mc.level != null && mc.gui.screen() == null, LONGEST);
		context.waitTicks(20);
		context.runOnClient(mc -> mc.gui.setScreen(new PauseScreen(true)));
		context.waitFor(mc -> !Benchmark.isRunning(), LONGEST);
		context.runOnClient(mc -> {
			require(mc.gui.screen() instanceof BenchmarkScreen, "stopping does not lead back to the start");
			require(Benchmark.lastReport() != null, "stopping lost the last result");
		});
		cleanedUp(context, before);

		context.runOnClient(mc -> {
			Benchmark.prepare();
			require(Benchmark.isPrepared() && Features.WHOLE_FRAMES.isEnabled(), "nothing was stored for the restart");
			Benchmark.forget();
			require(!Benchmark.isPrepared(), "the restart is still planned");
		});
		cleanedUp(context, before);
		context.runOnClient(mc -> {
			Features.FOCUS_FPS.setEnabled(false);
			mc.options.fov().set(fov);
			mc.options.renderDistance().set(distance);
			mc.gui.setScreen(new TitleScreen());
		});
	}

	private static void cleanedUp(ClientGameTestContext context, JsonObject before) {
		context.runOnClient(mc -> {
			require(mc.level == null, "the world is still open");
			require(mc.options.fov().get() == 83 && mc.options.renderDistance().get() == 7, "the player's video settings are not back");
			require(Config.write().equals(before), "the player's features are not back: " + Config.write());
			Path world = mc.getLevelSource().getBaseDir().resolve("unlucky-performance-benchmark-temporary");
			require(!Files.exists(world), "the benchmark's world is still there");
		});
	}
}
