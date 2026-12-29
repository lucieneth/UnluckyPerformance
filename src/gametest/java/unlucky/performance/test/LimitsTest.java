package unlucky.performance.test;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import unlucky.performance.Features;

/** Auto render distance goes up with frames to spare and down without, and the unfocused cap only ever lowers the limit. */
final class LimitsTest {
	private LimitsTest() {
	}

	static void run(ClientGameTestContext context, TestServerContext server) {
		var auto = Features.AUTO_DRAW_DISTANCE;
		int[] before = context.computeOnClient(mc -> new int[] {mc.options.renderDistance().get(), mc.options.framerateLimit().get()});
		try {
			context.runOnClient(mc -> {
				mc.options.renderDistance().set(5);
				mc.options.framerateLimit().set(60);
				auto.minDistance.set(4);
				auto.maxDistance.set(7);
				auto.targetFps.set(30);
				auto.upThreshold.set(0);
				auto.downThreshold.set(0);
				auto.sampleWindow.set(3);
				auto.checkInterval.set(1);
				auto.cooldown.set(0);
				auto.setEnabled(true);
			});
			context.waitFor(mc -> mc.options.renderDistance().get() == 7, 600);
			context.runOnClient(mc -> auto.targetFps.set(240));
			context.waitFor(mc -> mc.options.renderDistance().get() == 4, 600);
			context.runOnClient(mc -> {
				var focus = Features.FOCUS_FPS;
				focus.setEnabled(true);
				boolean focused = mc.getWindow().isFocused();
				SettingsTest.require(focus.apply(260) == (focused ? 260 : focus.fps.get()), "The cap holds only without focus");
				SettingsTest.require(focus.apply(10) == 10, "A lower limit stays");
				focus.setEnabled(false);
			});
		} finally {
			context.runOnClient(mc -> {
				auto.setEnabled(false);
				for (var setting : auto.settings()) reset(setting);
				mc.options.renderDistance().set(before[0]);
				mc.options.framerateLimit().set(before[1]);
			});
		}
	}

	private static <T> void reset(unlucky.performance.settings.Setting<T> setting) {
		setting.set(setting.initial);
	}
}
