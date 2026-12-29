package unlucky.performance.feature;

import org.jspecify.annotations.Nullable;
import unlucky.performance.settings.Amount;
import unlucky.performance.settings.Feature;
import unlucky.performance.settings.Toggle;
import unlucky.performance.util.SpeedTrial;

/** Skips work whose answer is already known and reuses what barely changes between frames. */
public class FrameSaver extends Feature {
	/** Read many thousands of times a second, so not through the feature list. */
	private static FrameSaver instance;

	public final Toggle particles = add(new Toggle("Particles in open air",
			"Smoke and other particles only look for blocks to bump into when some are near", true));
	public final Toggle entities = add(new Toggle("Entities out of view",
			"Entities behind you are ruled out before the slower checks", true));

	public final Toggle hud = add(new Toggle("Limit game HUD redraws",
			"Redraws the hotbar, chat and scoreboard at their own refresh rate instead of every frame", true));
	public final Amount hudRate = add(new Amount("HUD refresh rate",
			"How many times a second the hotbar, chat and scoreboard are redrawn", 60, 20, 240, 5), hud);

	public final Toggle world = add(new Toggle("Reuse entities",
			"Draws mobs, chests and particles from the last frame again until the refresh rate asks for new ones. "
					+ "The camera, terrain and your hand still move every frame. Off with shaders", true));
	public final Amount worldRate = add(new Amount("Entity refresh rate",
			"How many times a second mobs, chests and particles are updated", 250, 60, 500, 10), world);

	public final Toggle light = add(new Toggle("Remember light",
			"Light on chests and the ground under mob shadows are looked up again only after a block or light changed", true));

	public final Toggle auto = add(new Toggle("Only when it helps",
			"Measures your frame times with this on and off now and then, and rests while it makes nothing faster", true));
	private final SpeedTrial trial = SpeedTrial.register(() -> isEnabled() && auto.get());

	public FrameSaver() {
		super("Frame saver", "Skips and reuses work between frames, for more FPS everywhere");
		instance = this;
	}

	public static boolean skipsParticles() {
		return instance != null && instance.working() && instance.particles.get();
	}

	public static boolean skipsEntities() {
		return instance != null && instance.working() && instance.entities.get();
	}

	public static boolean storesHud() {
		return instance != null && instance.working() && instance.hud.get();
	}

	public static boolean holdsWorld() {
		return instance != null && instance.working() && instance.world.get();
	}

	public static boolean keepsLight() {
		return instance != null && instance.working() && instance.light.get();
	}

	/** How long held entities may be drawn again. */
	public static long holdNanos() {
		return (long) (1_000_000_000L / instance.worldRate.get());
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
