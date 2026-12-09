package io.github.harrythecake.cakeprobe;

import java.util.ArrayDeque;

/**
 * At most {@code limit} new captures in any 60 seconds (design Q20). {@link #allow} records one and says whether it
 * still fits; the caller pauses recording when it doesn't.
 */
public final class RateLimit {
	public static final long WINDOW_MS = 60_000;

	private final ArrayDeque<Long> times = new ArrayDeque<>();
	private int limit;

	public RateLimit(int limit) {
		this.limit = limit;
	}

	public synchronized void setLimit(int limit) {
		this.limit = limit;
	}

	/** Counts one new capture at {@code now}; false when that makes more than the limit within the window. */
	public synchronized boolean allow(long now) {
		while (!times.isEmpty() && times.peekFirst() <= now - WINDOW_MS) {
			times.pollFirst();
		}
		if (limit > 0 && times.size() >= limit) {
			return false;
		}
		times.addLast(now);
		return true;
	}

	public synchronized void reset() {
		times.clear();
	}

	public synchronized int inWindow(long now) {
		while (!times.isEmpty() && times.peekFirst() <= now - WINDOW_MS) {
			times.pollFirst();
		}
		return times.size();
	}
}
