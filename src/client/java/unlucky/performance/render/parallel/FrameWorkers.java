package unlucky.performance.render.parallel;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import java.util.function.IntConsumer;

/**
 * A few threads that help the render thread through one loop and then sleep again.
 *
 * <p>The render thread works on the same tasks and returns only when all of them are
 * done, so nothing it owns can change under a worker. A worker that wakes up late
 * finds no task left; it can never hold the frame back by not having started.
 */
final class FrameWorkers {
	static final int MAX = 7;
	/** Loops of one frame follow each other closely; waking a parked thread costs more than this. */
	private static final long SPIN_NANOS = 20_000L;

	private static final Worker[] WORKERS = new Worker[MAX];
	private static volatile Job current;

	private FrameWorkers() {}

	/** Runs every task, on this thread and up to {@code helpers} others; rethrows the first failure. */
	static void run(int helpers, int tasks, IntConsumer task) {
		Job job = new Job(tasks, Math.min(helpers, MAX), task);
		current = job;
		for (int i = 0; i < job.helpers; i++) {
			if (WORKERS[i] == null) {
				WORKERS[i] = new Worker(i);
				WORKERS[i].start();
			} else if (WORKERS[i].parked) {
				LockSupport.unpark(WORKERS[i]);
			}
		}
		job.work();
		while (job.done.get() < tasks) Thread.onSpinWait();
		// Lets go of the frame's objects.
		current = null;
		if (job.failure != null) throw new IllegalStateException("A frame worker failed", job.failure);
	}

	private static final class Job {
		final int tasks;
		final int helpers;
		final IntConsumer task;
		final AtomicInteger next = new AtomicInteger();
		final AtomicInteger done = new AtomicInteger();
		volatile Throwable failure;

		Job(int tasks, int helpers, IntConsumer task) {
			this.tasks = tasks;
			this.helpers = helpers;
			this.task = task;
		}

		void work() {
			for (int i = next.getAndIncrement(); i < tasks; i = next.getAndIncrement()) {
				try {
					task.accept(i);
				} catch (Throwable t) {
					failure = t;
				} finally {
					done.incrementAndGet();
				}
			}
		}
	}

	private static final class Worker extends Thread {
		private final int index;
		volatile boolean parked;

		Worker(int index) {
			super("Unlucky frame worker " + index);
			this.index = index;
			setDaemon(true);
		}

		@Override
		public void run() {
			Job last = null;
			long idleSince = System.nanoTime();
			while (true) {
				Job job = current;
				if (job != null && job != last && index < job.helpers) {
					last = job;
					job.work();
					idleSince = System.nanoTime();
				} else if (System.nanoTime() - idleSince < SPIN_NANOS) {
					Thread.onSpinWait();
				} else {
					last = null;
					parked = true;
					// Looked at again after raising the flag, or a job set in between would be missed.
					job = current;
					if (job == null || index >= job.helpers || job.next.get() >= job.tasks) LockSupport.park(this);
					parked = false;
					idleSince = System.nanoTime();
				}
			}
		}
	}
}
