package unlucky.performance.feature;

import org.jspecify.annotations.Nullable;
import unlucky.performance.settings.Amount;
import unlucky.performance.settings.Feature;
import unlucky.performance.settings.Toggle;
import unlucky.performance.util.SpeedTrial;

/** Switches for {@link unlucky.performance.render.parallel.ParallelFrame}. */
public class MultiThread extends Feature {
	public final Amount threads = add(new Amount("Threads",
			"How many extra threads help the main one", 3, 1, 7, 1));
	public final Toggle models = add(new Toggle("Items and blocks",
			"Dropped items, item frames, displays and other block models", true));
	public final Toggle mobs = add(new Toggle("Mobs and players",
			"Animals, monsters, players, armour and other animated models", true));
	public final Toggle particles = add(new Toggle("Particles",
			"Smoke, rain splashes, explosions and other particles", true));

	public final Toggle auto = add(new Toggle("Only when it helps",
			"Measures your frame times with this on and off now and then, and rests while it makes nothing faster", true));
	private final SpeedTrial trial = SpeedTrial.register(() -> isEnabled() && auto.get());

	public MultiThread() {
		super("Multi-threading", "Prepares parts of each frame on several CPU cores (off while shaders are on)");
	}

	/** Switched on, and worth it here as far as the last trial could tell. */
	public boolean working() {
		return isEnabled() && trial.allows();
	}

	@Override
	public @Nullable String idleReason() {
		return resting(trial);
	}
}
