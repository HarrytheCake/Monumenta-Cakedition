package io.github.harrythecake.cakeconfighub.shared.discovery;

/**
 * How far a read of another game folder is, for the screen's progress line (a cold hard disk can take half a minute
 * for a big pack), and the player's Back while it runs. Written by the worker, read by the render thread.
 */
public final class Progress {
	/** What the worker is doing now. */
	public enum Stage { WAITING, DISCOVERING, MODS, SETTINGS, DONE }

	private volatile Stage stage = Stage.WAITING;
	private volatile int done;
	private volatile int total;
	private volatile boolean cancelled;

	public Stage stage() {
		return stage;
	}

	/** Jars read so far (stage MODS). */
	public int done() {
		return done;
	}

	/** Jars to read (stage MODS; 0 = not known yet). */
	public int total() {
		return total;
	}

	public boolean cancelled() {
		return cancelled;
	}

	/** The player went back: the worker stops at the next jar, and its result is thrown away. */
	public void cancel() {
		cancelled = true;
	}

	void stage(Stage s) {
		stage = s;
	}

	void total(int n) {
		total = n;
		done = 0;
	}

	void step() {
		done++;
	}

	/** No progress wanted (tests, a read nobody watches). */
	static Progress none() {
		return new Progress();
	}
}
