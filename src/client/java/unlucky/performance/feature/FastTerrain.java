package unlucky.performance.feature;

import org.jspecify.annotations.Nullable;
import unlucky.performance.UnluckyPerformance;
import unlucky.performance.settings.Feature;
import unlucky.performance.settings.Toggle;
import unlucky.performance.util.SpeedTrial;

/** Less work for the graphics card in the terrain that Sodium draws. Does nothing without Sodium. */
public class FastTerrain extends Feature {
	public final Toggle pixels = add(new Toggle("Cheaper pixels",
			"Draws blocks with a shader that skips the work you can't see", true));

	public final Toggle culling = add(new Toggle("Skip hidden terrain",
			"Doesn't draw the parts of the world that are behind hills, trees and walls", true));

	public final Toggle things = add(new Toggle("Skip hidden mobs",
			"Doesn't draw mobs, chests and the like behind hills, trees and walls either. What glows or shows its name stays", true),
			culling);

	public final Toggle auto = add(new Toggle("Only when it helps",
			"Measures your frame times with this on and off now and then, and rests while it makes nothing faster", true));
	private final SpeedTrial trial = SpeedTrial.register(() -> isEnabled() && auto.get());

	private static FastTerrain self;

	public FastTerrain() {
		super("Fast terrain", "Draws the same world with less work for the graphics card (needs Sodium)");
		self = this;
	}

	/** Switched on, and worth it here as far as the last trial could tell. */
	public boolean working() {
		return isEnabled() && trial.allows();
	}

	/** Whether our pixel shader draws the terrain. */
	public static boolean pixels() {
		return self != null && self.pixels.get() && self.working();
	}

	/** Whether terrain that other terrain hides is left out. */
	public static boolean culling() {
		return self != null && self.culling.get() && self.working();
	}

	/** Whether that goes for mobs and chests too. */
	public static boolean things() {
		return self != null && self.things.get() && culling();
	}

	@Override
	public @Nullable String idleReason() {
		return UnluckyPerformance.SODIUM ? resting(trial) : "needs Sodium";
	}
}
