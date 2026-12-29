package unlucky.performance.feature;

import org.jspecify.annotations.Nullable;
import unlucky.performance.settings.Feature;
import unlucky.performance.settings.Toggle;
import unlucky.performance.util.SpeedTrial;

/** Switches for {@link unlucky.performance.render.cache.RenderCache}. */
public class GeometryCache extends Feature {
	public final Toggle frames = add(new Toggle("Item frames",
			"Work out the model of an item frame once for all of them", true));
	public final Toggle quick = add(new Toggle("Quick item frames",
			"Check item frames in groups and work out their look 20 times a second instead of every frame", true));
	public final Toggle models = add(new Toggle("Still models",
			"Keep the shape of closed chests, signs, beds and other models that do not move", true));
	public final Toggle chests = add(new Toggle("Double chests",
			"Look for the other half of a chest 20 times a second instead of every frame", true));
	public final Toggle terrain = add(new Toggle("Chests in terrain",
			"Draw closed chests and shulker boxes as part of the terrain, and separately only while they open", true));

	public final Toggle auto = add(new Toggle("Only when it helps",
			"Measures your frame times with this on and off now and then, and rests while it makes nothing faster. Chests in terrain are left alone", true));
	private final SpeedTrial trial = SpeedTrial.register(() -> isEnabled() && auto.get());

	public GeometryCache() {
		super("Geometry cache", "Reuses the shape of item frames and chests until they change (off while shaders are on)");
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
