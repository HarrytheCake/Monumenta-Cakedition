package io.github.harrythecake.cakelua.sandbox;

/**
 * The second half of the memory guard (ADR 0016): when the game's heap stays above {@link Limits#heapThreshold} after
 * garbage collection for {@link Limits#heapSamples} collections in a row, every script pack is stopped. Script packs
 * have no memory accounting of their own (Cobalt has none), so this is the net under tables, coroutines and closures;
 * the string cap catches the fast way to fill memory.
 * <p>
 * Checked by {@link ScriptEngine#tick()} between calls. Inside a call, an {@link OutOfMemoryError} is a memory breach of
 * that script pack.
 */
public final class HeapWatchdog {
	private final MemorySource memory;
	private final double threshold;
	private final int samples;
	private long lastCollection = -1;
	private int over;

	public HeapWatchdog(MemorySource memory, Limits limits) {
		this.memory = memory;
		this.threshold = limits.heapThreshold();
		this.samples = limits.heapSamples();
	}

	/**
	 * Take a reading if a new collection finished since the last one.
	 *
	 * @return Whether the heap has now stayed too full long enough: stop every script pack.
	 */
	public boolean check() {
		long collections = memory.collections();
		if (collections == lastCollection) return over >= samples;
		lastCollection = collections;

		long used = memory.usedAfterGc();
		long max = memory.max();
		if (used < 0 || max <= 0) {
			over = 0;
			return false;
		}
		if ((double) used / max >= threshold) {
			over++;
		} else {
			over = 0;
		}
		return over >= samples;
	}

	/** After every pack was stopped: start counting again. */
	public void reset() {
		over = 0;
	}

	/** The latest reading as a share of the heap (0–1), or -1 when unknown. For the pack list's cost display. */
	public double lastShare() {
		long used = memory.usedAfterGc();
		long max = memory.max();
		return used < 0 || max <= 0 ? -1 : (double) used / max;
	}
}
