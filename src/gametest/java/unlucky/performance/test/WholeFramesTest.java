package unlucky.performance.test;

import com.mojang.renderpearl.api.device.GpuSurface.PresentMode;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import unlucky.performance.Features;
import unlucky.performance.feature.WholeFrames;

/** Too late once the window has been used another way, as it has here: then nothing changes until a restart. */
public final class WholeFramesTest {
	public static void run(ClientGameTestContext context, TestServerContext server) {
		WholeFrames module = Features.WHOLE_FRAMES;
		boolean wasOn = module.isEnabled();
		context.runOnClient(mc -> {
			boolean vsync = mc.options.enableVsync().get();
			var surface = mc.windowSurface();
			boolean possible = !surface.isDXGI() && surface.supportedPresentModes().contains(PresentMode.MAILBOX);
			try {
				module.setEnabled(false);
				mc.options.enableVsync().set(false);
				mc.invalidateSurfaceConfiguration();
				PresentMode before = mode(mc);
				module.setEnabled(true);
				mc.invalidateSurfaceConfiguration();
				if (mode(mc) != before) throw new AssertionError("Switched to " + mode(mc) + " while running");
				String label = possible ? "after a restart" : "not available here";
				if (!module.idleReason().equals(label)) throw new AssertionError("The reason given is " + module.idleReason());
				mc.options.enableVsync().set(true);
				mc.invalidateSurfaceConfiguration();
				if (mode(mc) != PresentMode.FIFO) throw new AssertionError("VSync was replaced by " + mode(mc));
			} finally {
				module.setEnabled(wasOn);
				mc.options.enableVsync().set(vsync);
				mc.invalidateSurfaceConfiguration();
			}
		});
	}

	private static PresentMode mode(net.minecraft.client.Minecraft mc) {
		for (int i = 0; i < 3; i++) mc.renderFrame(true);
		return mc.windowSurface().currentConfiguration().orElseThrow().presentMode();
	}
}
