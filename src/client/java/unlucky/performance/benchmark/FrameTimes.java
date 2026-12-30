package unlucky.performance.benchmark;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.util.Arrays;

/** The times of a stretch of frames, in nanoseconds. */
final class FrameTimes {
	private final LongArrayList times = new LongArrayList();
	private long total;

	void add(long nanos) {
		times.add(nanos);
		total += nanos;
	}

	void addAll(FrameTimes other) {
		times.addAll(other.times);
		total += other.total;
	}

	double fps() {
		return total == 0 ? 0 : times.size() * 1e9 / total;
	}

	/** FPS over the slowest hundredth of the frames. */
	double slowest() {
		if (times.isEmpty()) return 0;
		long[] sorted = times.toLongArray();
		Arrays.sort(sorted);
		int count = Math.max(1, sorted.length / 100);
		long sum = 0;
		for (int i = sorted.length - count; i < sorted.length; i++) sum += sorted[i];
		return count * 1e9 / sum;
	}
}
