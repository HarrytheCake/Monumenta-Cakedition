package io.github.harrythecake.cakelua.sandbox;

/**
 * Where the heap watchdog reads the game's memory. The game uses {@link JvmMemorySource}; tests pass a fake one.
 */
public interface MemorySource {
	/** Heap in use right after the most recent garbage collection, in bytes, or -1 while no collection has finished. */
	long usedAfterGc();

	/** How many collections have finished so far, so readings after the same collection aren't counted twice. */
	long collections();

	/** The most heap the game may use, in bytes. */
	long max();
}
