package unlucky.performance.feature;

import com.mojang.renderpearl.api.device.GpuSurface;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;
import unlucky.performance.settings.Feature;

/**
 * With VSync off the game replaces the picture while the monitor is still drawing it. Here each finished frame
 * waits for the monitor's next turn instead, and a newer one takes its place if it is ready first, so nothing
 * holds the game back.
 *
 * <p>Only from the first frame on. Nvidia's driver remembers the first way a window was used: switched later, even
 * with a new surface, the game is held to twice the monitor's rate. So turning this on waits for a restart.
 */
public class WholeFrames extends Feature {
	private static WholeFrames self;
	/** The window has shown frames another way, so it is too late for this one. */
	private static boolean late;

	public WholeFrames() {
		super("Whole frames", "No torn picture with VSync off, and more FPS on some graphics cards (needs Vulkan and a restart)");
		self = this;
	}

	/** The mode to show frames in, given what the game picked. */
	public static GpuSurface.PresentMode choose(GpuSurface.PresentMode picked, GpuSurface surface) {
		GpuSurface.PresentMode mode = choose(picked, self != null && self.isEnabled() && possible(surface), late);
		if (mode != GpuSurface.PresentMode.MAILBOX) late = true;
		return mode;
	}

	private static GpuSurface.PresentMode choose(GpuSurface.PresentMode picked, boolean wanted, boolean late) {
		return wanted && !late && picked == GpuSurface.PresentMode.IMMEDIATE ? GpuSurface.PresentMode.MAILBOX : picked;
	}

	/** A DirectX window is always held to twice the monitor's rate. */
	private static boolean possible(GpuSurface surface) {
		return !surface.isDXGI() && surface.supportedPresentModes().contains(GpuSurface.PresentMode.MAILBOX);
	}

	/** Whether this window could show whole frames after a restart. */
	public static boolean available() {
		return possible(Minecraft.getInstance().windowSurface());
	}

	/** Whether the window shows whole frames right now. */
	public boolean running() {
		return isEnabled() && idleReason() == null;
	}

	/** The game asks for the mode again before its next frame. */
	@Override
	protected void onDisable() {
		Minecraft mc = Minecraft.getInstance();
		if (mc != null) mc.invalidateSurfaceConfiguration();
	}

	@Override
	public @Nullable String idleReason() {
		Minecraft mc = Minecraft.getInstance();
		if (!possible(mc.windowSurface())) return "not available here";
		if (mc.options.enableVsync().get()) return "VSync is on";
		return late ? "after a restart" : null;
	}
}
