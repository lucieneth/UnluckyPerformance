package unlucky.performance.util;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;

/**
 * Finds out whether a speed feature really makes frames faster here, and rests it while it does not.
 *
 * <p>Every feature has some cost of its own, and whether it pays off depends on the computer and the
 * place. So now and then a feature is switched on and off several times within about two seconds.
 * Neighbouring stretches are compared with each other and the middle result counts, so neither one
 * stutter nor a slow turn towards something heavier decides. Features take turns: two at once
 * could not be told apart. Client thread only.
 */
public final class SpeedTrial {
	/** One stretch with the feature on or off. */
	static final long WINDOW = 200_000_000L;
	/** The graphics card and the caches need a moment after each switch. */
	private static final long SETTLE = 40_000_000L;
	private static final int SETTLE_FRAMES = 4, MIN_FRAMES = 8;
	private static final long GIVE_UP = 1_000_000_000L;
	static final int PAIRS = 5;
	/** What it has to win to stay on, and to come back after a rest. */
	private static final double KEEP = 1.01, RETURN = 1.03;
	static final long FIRST = 5_000_000_000L, REPEAT = 60_000_000_000L, LONGEST = 480_000_000_000L;

	/** The tests decide for themselves what is on. */
	public static boolean paused = System.getProperty("fabric.client.gametest") != null;

	/** For the tests. */
	static long verdicts;

	private static final List<SpeedTrial> ALL = new ArrayList<>();
	private static SpeedTrial current;
	private static Object place;
	private static long started;

	private final BooleanSupplier wanted;
	private final double[] on = new double[PAIRS], off = new double[PAIRS];
	private boolean helps = true;
	private int window = -1;
	private long windowStart, spent, next, pause = REPEAT;
	private int frames, settled;

	/** @param wanted whether the feature is switched on and allowed to test itself */
	public SpeedTrial(BooleanSupplier wanted) {
		this.wanted = wanted;
	}

	/** Also takes part in the turns; for features that live as long as the client. */
	public static SpeedTrial register(BooleanSupplier wanted) {
		SpeedTrial trial = new SpeedTrial(wanted);
		ALL.add(trial);
		return trial;
	}

	/** Whether the feature should work in this frame. */
	public boolean allows() {
		if (paused || !wanted.getAsBoolean()) return true;
		return window < 0 ? helps : onIn(window);
	}

	/** Not needed at the moment, as far as the last trial could tell. */
	public boolean resting() {
		return !paused && !helps && wanted.getAsBoolean();
	}

	/** On, off, off, on, ...: whatever slowly changes meanwhile favours neither side. */
	private static boolean onIn(int window) {
		return (window / 2 % 2 == 0) == (window % 2 == 0);
	}

	/** At the start of a frame, before anything asks what is on. */
	public static void beginFrame() {
		started = 0;
		if (paused) return;
		Minecraft mc = Minecraft.getInstance();
		long now = System.nanoTime();
		if (mc.level != place) {
			place = mc.level;
			for (SpeedTrial trial : ALL) trial.forget(now);
			current = null;
		}
		if (mc.level == null || mc.gui.screen() != null || !mc.isWindowActive() || unlucky.performance.render.parallel.ParallelFrame.shadersActive()) {
			if (current != null) current.stop(now);
			current = null;
			return;
		}
		if (current == null) {
			for (SpeedTrial trial : ALL) {
				if (trial.due(now)) {
					current = trial;
					trial.start(now);
					break;
				}
			}
		}
		started = System.nanoTime();
	}

	/** The picture is on its way to the screen; waiting for the frame limit comes after this. */
	public static void endFrame() {
		if (started == 0 || current == null) return;
		long now = System.nanoTime();
		Minecraft mc = Minecraft.getInstance();
		var monitor = mc.options.enableVsync().get() ? mc.getWindow().findBestMonitor() : null;
		int rate = monitor == null ? 0 : (int) monitor.currentMode().getRefreshRate();
		if (current.frame(now, now - started, rate > 0 ? 1_000_000_000L / rate : 0)) current = null;
	}

	boolean due(long now) {
		if (!wanted.getAsBoolean()) {
			// Switched off by hand: the next time starts without old verdicts.
			forget(now);
			return false;
		}
		return now - next >= 0;
	}

	void forget(long now) {
		helps = true;
		window = -1;
		pause = REPEAT;
		next = now + FIRST;
	}

	void start(long now) {
		window = 0;
		nextWindow(now);
	}

	/** Interrupted: says nothing, so try again soon. */
	private void stop(long now) {
		window = -1;
		next = now + FIRST;
	}

	private void nextWindow(long now) {
		windowStart = now;
		spent = 0;
		frames = settled = 0;
	}

	/**
	 * @param time what the frame took
	 * @param screen how long the screen shows a picture when the game waits for it, otherwise 0
	 * @return true when the trial is over
	 */
	boolean frame(long now, long time, long screen) {
		if (window < 0 || !wanted.getAsBoolean()) {
			stop(now);
			return true;
		}
		if (now - windowStart < SETTLE || settled < SETTLE_FRAMES) {
			settled++;
			return false;
		}
		spent += time;
		frames++;
		if (now - windowStart < WINDOW) return false;
		if (frames < MIN_FRAMES) {
			if (now - windowStart < GIVE_UP) return false;
			stop(now);
			next = now + REPEAT;
			return true;
		}
		(onIn(window) ? on : off)[window / 2] = (double) spent / frames;
		if (++window < 2 * PAIRS) {
			nextWindow(now);
			return false;
		}
		window = -1;
		judge(now, screen);
		return true;
	}

	private void judge(long now, long screen) {
		verdicts++;
		double[] gain = new double[PAIRS];
		double fastest = Double.MAX_VALUE;
		for (int i = 0; i < PAIRS; i++) {
			gain[i] = off[i] / on[i];
			fastest = Math.min(fastest, Math.min(on[i], off[i]));
		}
		Arrays.sort(gain);
		// The screen sets the pace: both ways look the same, which proves nothing.
		boolean waiting = screen > 0 && fastest > screen * 0.9 && fastest < screen * 1.1;
		if (!waiting) {
			boolean before = helps;
			helps = gain[PAIRS / 2] >= (helps ? KEEP : RETURN);
			// The same answer again and again needs asking less often.
			pause = helps == before ? Math.min(LONGEST, pause * 2) : REPEAT;
		}
		next = now + pause;
	}
}
