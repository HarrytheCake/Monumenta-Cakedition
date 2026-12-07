package io.github.harrythecake.cakelua.lib;

import io.github.harrythecake.cakelua.shadow.cobalt.LuaError;
import io.github.harrythecake.cakelua.shadow.cobalt.function.LuaFunction;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One script pack's timers ({@code time.after}, {@code time.every}): each due timer starts its function as a new task
 * (so it may {@code wait}). At most {@link #MAX} at once. Thrown away with the pack's Lua state.
 */
public final class Timers {
	public static final int MAX = 256;

	private static final class Timer {
		final LuaFunction fn;
		final long period;
		long next;

		Timer(LuaFunction fn, long period, long next) {
			this.fn = fn;
			this.period = period;
			this.next = next;
		}
	}

	private final Map<Integer, Timer> timers = new LinkedHashMap<>();
	private int nextId = 1;

	/**
	 * @param now    The pack manager's tick.
	 * @param delay  Ticks until the first run (at least 1).
	 * @param period Ticks between runs after that, or 0 to run once.
	 * @return The timer's id.
	 */
	public int add(long now, long delay, long period, LuaFunction fn) throws LuaError {
		if (timers.size() >= MAX) throw new LuaError("too many timers (the limit is " + MAX + ")");
		int id = nextId++;
		timers.put(id, new Timer(fn, period, now + Math.max(1, delay)));
		return id;
	}

	public boolean cancel(int id) {
		return timers.remove(id) != null;
	}

	public void clear() {
		timers.clear();
	}

	public int size() {
		return timers.size();
	}

	/** The functions due at this tick (repeating timers move on, one-shot ones are removed). */
	public List<LuaFunction> due(long now) {
		List<LuaFunction> out = new ArrayList<>();
		Iterator<Timer> it = timers.values().iterator();
		while (it.hasNext()) {
			Timer t = it.next();
			if (t.next > now) continue;
			out.add(t.fn);
			if (t.period > 0) t.next = now + t.period;
			else it.remove();
		}
		return out;
	}
}
