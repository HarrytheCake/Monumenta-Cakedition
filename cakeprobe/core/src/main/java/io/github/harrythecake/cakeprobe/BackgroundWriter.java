package io.github.harrythecake.cakeprobe;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * One daemon thread ("CakeProbe writer") that flushes the current store every few seconds, so the game thread never
 * touches the disk while recording (design Q20).
 */
public final class BackgroundWriter {
	private static final Logger LOG = LoggerFactory.getLogger("cakeprobe");

	private final ScheduledExecutorService exec = Executors.newSingleThreadScheduledExecutor(r -> {
		Thread t = new Thread(r, "CakeProbe writer");
		t.setDaemon(true);
		return t;
	});
	private final Supplier<@Nullable CaptureStore> store;
	private @Nullable ScheduledFuture<?> task;
	private int seconds;

	public BackgroundWriter(Supplier<@Nullable CaptureStore> store) {
		this.store = store;
	}

	/** (Re)starts the periodic flush every {@code seconds}. */
	public synchronized void start(int seconds) {
		if (task != null && this.seconds == seconds) {
			return;
		}
		if (task != null) {
			task.cancel(false);
		}
		this.seconds = seconds;
		task = exec.scheduleWithFixedDelay(this::flushNow, seconds, seconds, TimeUnit.SECONDS);
	}

	private void flushNow() {
		try {
			CaptureStore s = store.get();
			if (s != null) {
				s.flush(false);
			}
		} catch (RuntimeException e) {
			LOG.warn("CakeProbe writer: {}", e.toString());
		}
	}

	/** Runs a job on the writer thread (compaction on leave), after anything already queued. */
	public void submit(Runnable job) {
		exec.execute(() -> {
			try {
				job.run();
			} catch (RuntimeException e) {
				LOG.warn("CakeProbe writer: {}", e.toString());
			}
		});
	}

	/** Waits for queued jobs (at most {@code millis}); for quitting and the self-test. */
	public void await(long millis) {
		try {
			exec.submit(() -> {
			}).get(millis, TimeUnit.MILLISECONDS);
		} catch (Exception e) {
			LOG.warn("CakeProbe writer: waited too long ({})", e.toString());
		}
	}
}
