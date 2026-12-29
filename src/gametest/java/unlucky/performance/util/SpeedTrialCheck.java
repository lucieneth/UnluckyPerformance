package unlucky.performance.util;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import unlucky.performance.feature.FrameSaver;

/** A speed feature stays on where it helps, rests where it does not, and gets another chance. */
public final class SpeedTrialCheck {
	private static final Logger LOGGER = LoggerFactory.getLogger("unlucky-performance-test");
	private static final long MS = 1_000_000L;

	private SpeedTrialCheck() {
	}

	public static void run(ClientGameTestContext context, FrameSaver saver) {
		context.runOnClient(mc -> {
			require(SpeedTrial.paused, "Other tests see every feature fully on");
			SpeedTrial.paused = false;
			try {
				verdicts();
				if (!mc.isWindowActive()) {
					LOGGER.info("[trial] the window has no focus, so nothing is tried in the game");
					return;
				}
				boolean auto = saver.auto.get(), on = saver.isEnabled();
				saver.auto.set(true);
				saver.setEnabled(true);
				long before = SpeedTrial.verdicts, end = System.nanoTime() + SpeedTrial.FIRST + 20_000 * MS;
				while (SpeedTrial.verdicts == before && System.nanoTime() < end) {
					mc.getFramerateLimitTracker().onInputReceived();
					mc.renderFrame(true);
				}
				LOGGER.info("[trial] FrameSaver in the game: {}", saver.idleReason() == null ? "works" : saver.idleReason());
				saver.auto.set(auto);
				saver.setEnabled(on);
				require(SpeedTrial.verdicts > before, "A trial in the game comes to an end");
			} finally {
				SpeedTrial.paused = true;
			}
		});
	}

	private static void verdicts() {
		long[] now = {1};
		SpeedTrial trial = new SpeedTrial(() -> true);
		trial.forget(now[0]);
		require(!trial.due(now[0]) && trial.due(now[0] + SpeedTrial.FIRST), "The first trial waits a moment");
		require(trial(trial, now, 8, 10, 0), "It stays when it helps");
		require(!trial(trial, now, 10, 10, 0), "It rests when it changes nothing");
		require(trial.resting(), "Resting shows");
		require(!trial(trial, now, 9.9, 10, 0), "One percent is not enough to come back");
		require(trial(trial, now, 9, 10, 0), "It comes back when it helps");
		require(!trial(trial, now, 11, 10, 0), "It rests when it costs time");
		require(!trial(trial, now, 16.7, 16.7, 16_666_667), "Waiting for the screen changes nothing while resting");
		require(trial(trial, now, 5, 10, 0), "It comes back again");
		require(trial(trial, now, 16.7, 16.7, 16_666_667), "Waiting for the screen changes nothing while working");
		boolean[] wanted = {true};
		SpeedTrial other = new SpeedTrial(() -> wanted[0]);
		other.forget(now[0]);
		require(!trial(other, now, 12, 10, 0), "Another one rests");
		wanted[0] = false;
		require(other.allows() && !other.due(now[0]), "Without testing itself it always works");
		wanted[0] = true;
		require(other.allows(), "Switching it on again forgets the old answer");
	}

	/** @return whether the feature works afterwards */
	private static boolean trial(SpeedTrial trial, long[] now, double on, double off, long screen) {
		trial.start(now[0]);
		for (int i = 0; i < 100_000; i++) {
			// Everything slowly gets heavier, and now and then there is a stutter.
			long time = (long) ((trial.allows() ? on : off) * MS * (screen > 0 ? 1 : 1 + i * 0.0002) + (screen == 0 && i % 97 == 50 ? 40 * MS : 0));
			now[0] += time;
			if (trial.frame(now[0], time, screen)) return trial.allows();
		}
		throw new AssertionError("Speed trial: no end");
	}

	private static void require(boolean condition, String message) {
		if (!condition) throw new AssertionError("Speed trial: " + message);
	}
}
