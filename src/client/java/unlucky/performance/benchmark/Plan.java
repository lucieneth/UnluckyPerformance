package unlucky.performance.benchmark;

import java.util.List;

/**
 * What a run does. Results only compare when it is the same, so raise {@link #VERSION} with every change to it.
 *
 * @param look nanoseconds to look in each of the four directions
 * @param turn nanoseconds for one full turn
 * @param skip nanoseconds left out after every jump of the camera
 */
public record Plan(List<Scene> scenes, int distance, long look, long turn, long skip) {
	public static final int VERSION = 1;
	public static final Plan STANDARD = new Plan(Scene.all(), 16, 1_000_000_000L, 5_000_000_000L, 300_000_000L);

	long length() {
		return 4 * look + turn;
	}
}
