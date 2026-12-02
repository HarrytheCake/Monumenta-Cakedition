package io.github.harrythecake.cakelua.sandbox;

import io.github.harrythecake.cakelua.shadow.cobalt.LuaState;

import java.util.concurrent.locks.LockSupport;

/**
 * The time half of the CPU budget. The instruction hook can only count while Lua code runs; time spent inside one
 * library call (a pattern that backtracks, a big {@code table.concat}) has no instructions. This daemon thread watches
 * the deadline of the call that is running and, once it passes, sets the Lua state's interrupt flag; Cobalt checks the
 * flag between instructions and inside pattern matching, and {@link ScriptPack}'s interrupt handler then stops the
 * script pack.
 * <p>
 * It never touches a script pack's data: it only calls {@link LuaState#interrupt()}, which is a volatile write meant
 * to be called from other threads. One thread per {@link ScriptEngine}.
 */
final class Interrupter implements AutoCloseable {
	private static final long POLL_NANOS = 1_000_000L;

	private final Clock clock;
	private final Thread thread;
	private volatile boolean closed;

	private volatile LuaState armed;
	private volatile long deadline;
	private volatile long generation;
	private long fired = -1;

	Interrupter(Clock clock) {
		this.clock = clock;
		thread = new Thread(this::run, "CakeLua budget watchdog");
		thread.setDaemon(true);
		thread.start();
	}

	/** Watch a call that must end by {@code deadlineNanos} (on {@link #clock}). */
	void arm(LuaState state, long deadlineNanos) {
		deadline = deadlineNanos;
		armed = state;
		generation++;
		LockSupport.unpark(thread);
	}

	void disarm() {
		armed = null;
	}

	private void run() {
		while (!closed) {
			LuaState state = armed;
			if (state == null) {
				LockSupport.park(this);
				continue;
			}
			long gen = generation;
			long now = clock.nanoTime();
			long until = deadline;
			if (now - until >= 0) {
				if (fired != gen && armed == state && generation == gen) {
					fired = gen;
					state.interrupt();
				}
				LockSupport.parkNanos(this, POLL_NANOS);
			} else {
				LockSupport.parkNanos(this, Math.min(until - now, POLL_NANOS));
			}
		}
	}

	@Override
	public void close() {
		closed = true;
		armed = null;
		LockSupport.unpark(thread);
		try {
			thread.join(1_000);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	boolean isAlive() {
		return thread.isAlive();
	}
}
