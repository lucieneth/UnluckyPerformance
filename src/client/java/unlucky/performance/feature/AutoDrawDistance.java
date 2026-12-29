package unlucky.performance.feature;

import java.util.ArrayDeque;
import unlucky.performance.settings.Amount;
import unlucky.performance.settings.Feature;
import unlucky.performance.settings.Toggle;

/**
 * Adjusts render distance to hold an FPS target.
 * Inspired by Stardust's AutoDrawDistance.
 */
public class AutoDrawDistance extends Feature {
	public final Amount targetFps = add(new Amount("Target FPS", "FPS to hold", 60, 30, 240, 5));
	public final Amount minDistance = add(new Amount("Min chunks", "Lowest render distance", 4, 2, 32, 1));
	public final Amount maxDistance = add(new Amount("Max chunks", "Highest render distance", 16, 2, 32, 1));
	public final Amount sampleWindow = add(new Amount("Sample window", "Seconds of FPS samples to average", 5, 3, 10, 1));
	public final Amount checkInterval = add(new Amount("Check interval", "Seconds between adjustment decisions", 2, 1, 10, 1));
	public final Amount downThreshold = add(new Amount("Down threshold", "FPS below target before reducing chunks", 5, 0, 60, 1));
	public final Amount upThreshold = add(new Amount("Up threshold", "FPS above target before increasing chunks", 15, 0, 120, 1));
	public final Amount cooldown = add(new Amount("Cooldown after change", "Seconds to wait after changing distance", 4, 0, 30, 1));
	public final Amount stepUp = add(new Amount("Step up", "Chunks added when stable", 1, 1, 4, 1));
	public final Amount stepDown = add(new Amount("Step down", "Chunks removed when under target", 1, 1, 4, 1));
	public final Toggle emergencyDrop = add(new Toggle("Fast emergency drop",
			"Remove several chunks after a severe FPS dip", true));
	public final Toggle ignoreMenus = add(new Toggle("Ignore menus/loading",
			"Do not sample or adjust while a screen is open", true));
	public final Amount joinGrace = add(new Amount("World join grace", "Seconds to wait after joining a world",
			5, 0, 30, 1));

	private int ticksUntilCheck;
	private int cooldownTicks;
	private int joinTicks;
	private final ArrayDeque<Integer> samples = new ArrayDeque<>();

	public AutoDrawDistance() {
		super("Auto render distance", "Holds an FPS target by adjusting render distance");
	}

	@Override
	protected void onEnable() {
		ticksUntilCheck = checkInterval.get() * 20;
		cooldownTicks = 0;
		joinTicks = 0;
		samples.clear();
	}

	@Override
	public void onTick() {
		if (mc().level == null) {
			joinTicks = 0;
			samples.clear();
			return;
		}
		joinTicks++;
		if (ignoreMenus.get() && mc().gui.screen() != null) return;
		int maxSamples = sampleWindow.get() * 20;
		samples.addLast(mc().getFps());
		while (samples.size() > maxSamples) samples.removeFirst();
		if (cooldownTicks > 0) cooldownTicks--;
		if (--ticksUntilCheck > 0 || joinTicks < joinGrace.get() * 20 || samples.isEmpty()
				|| cooldownTicks > 0) return;
		ticksUntilCheck = checkInterval.get() * 20;

		int fps = (int) Math.round(samples.stream().mapToInt(Integer::intValue).average().orElse(0));
		int current = mc().options.renderDistance().get();
		int min = (int) Math.min(minDistance.get(), maxDistance.get());
		int max = (int) Math.max(minDistance.get(), maxDistance.get());

		if (fps < targetFps.get() - downThreshold.get() && current > min) {
			int step = emergencyDrop.get() && fps < targetFps.get() / 2 ? stepDown.get() * 2 : stepDown.get();
			mc().options.renderDistance().set(Math.max(min, current - step));
			cooldownTicks = cooldown.get() * 20;
		} else if (fps > targetFps.get() + upThreshold.get() && current < max) {
			mc().options.renderDistance().set(Math.min(max, current + stepUp.get()));
			cooldownTicks = cooldown.get() * 20;
		}
	}
}
