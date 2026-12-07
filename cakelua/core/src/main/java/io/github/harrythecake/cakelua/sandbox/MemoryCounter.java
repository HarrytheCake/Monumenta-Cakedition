package io.github.harrythecake.cakelua.sandbox;

import io.github.harrythecake.cakelua.shadow.cobalt.Constants;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaError;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaState;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaString;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaTable;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaThread;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaValue;
import io.github.harrythecake.cakelua.shadow.cobalt.Prototype;
import io.github.harrythecake.cakelua.shadow.cobalt.Varargs;
import io.github.harrythecake.cakelua.shadow.cobalt.debug.DebugFrame;
import io.github.harrythecake.cakelua.shadow.cobalt.debug.Upvalue;
import io.github.harrythecake.cakelua.shadow.cobalt.function.LuaClosure;
import io.github.harrythecake.cakelua.shadow.cobalt.function.LuaFunction;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * The per-pack memory count (author's M0 answer 4, M2 question 6): an estimate of the bytes a script pack's Lua values
 * hold, found by walking everything its Lua state can reach (globals, the tasks and coroutines with their stacks,
 * closures' upvalues, metatables). Cobalt keeps no count of its own.
 * <p>
 * The walk is spread over ticks ({@link #step}: a few thousand values at a time), so the number is an estimate of a
 * state that may change meanwhile. A walk that passes the limit stops early: that pack (only that one) is stopped with a
 * MEMORY failure. Sizes are rough JVM sizes (object headers, arrays, string bytes); numbers and booleans count nothing.
 */
final class MemoryCounter {
	private static final long TABLE = 64;
	private static final long ENTRY = 40;
	private static final long STRING = 48;
	private static final long CLOSURE = 40;
	private static final long UPVALUE = 24;
	private static final long FUNCTION = 32;
	private static final long THREAD = 256;
	private static final long FRAME = 96;
	private static final long PROTOTYPE = 128;

	private final Map<Object, Boolean> seen = new IdentityHashMap<>();
	private final ArrayDeque<Object> work = new ArrayDeque<>();
	private @Nullable LuaState state;
	private long bytes;
	private long last = -1;
	private boolean walking;

	/** The last finished walk's estimate in bytes, or -1 before the first one finished. */
	long lastBytes() {
		return last;
	}

	boolean walking() {
		return walking;
	}

	/** Start a new walk from the pack's roots. */
	void begin(LuaState state, Iterable<LuaThread> threads) {
		reset();
		this.state = state;
		walking = true;
		push(state.globals());
		for (LuaThread t : threads) push(t);
	}

	void reset() {
		seen.clear();
		work.clear();
		state = null;
		bytes = 0;
		walking = false;
	}

	/** Forget everything (the pack's state is gone). */
	void clear() {
		reset();
		last = -1;
	}

	/**
	 * Walk on.
	 *
	 * @param maxValues How many values to look at now.
	 * @param limit     Stop as soon as the estimate passes this.
	 * @return The finished estimate (also when it passed {@code limit}), or -1 while the walk goes on.
	 */
	long step(int maxValues, long limit) {
		if (!walking) return last;
		for (int i = 0; i < maxValues && !work.isEmpty(); i++) {
			visit(work.pop());
			if (bytes > limit) return finish();
		}
		return work.isEmpty() ? finish() : -1;
	}

	private long finish() {
		long result = bytes;
		reset();
		last = result;
		return result;
	}

	private void push(@Nullable Object o) {
		if (o == null || o instanceof Boolean) return;
		if (o instanceof LuaValue v && (v.isNil() || v.type() == Constants.TBOOLEAN || v.type() == Constants.TNUMBER)) return;
		if (seen.put(o, Boolean.TRUE) == null) work.push(o);
	}

	private void visit(Object o) {
		if (o instanceof LuaString s) {
			bytes += STRING + s.length();
		} else if (o instanceof LuaTable t) {
			bytes += TABLE;
			LuaValue k = Constants.NIL;
			try {
				while (true) {
					Varargs n = t.next(k);
					k = n.first();
					if (k.isNil()) break;
					bytes += ENTRY;
					push(k);
					push(n.arg(2));
				}
			} catch (LuaError e) {
				// a table changed under the walk: count what was seen
			}
			if (state != null) push(t.getMetatable(state));
		} else if (o instanceof LuaClosure c) {
			Prototype p = c.getPrototype();
			int n = p.upvalues();
			bytes += CLOSURE + n * 8L;
			push(p);
			for (int i = 0; i < n; i++) push(c.getUpvalue(i));
		} else if (o instanceof Upvalue u) {
			bytes += UPVALUE;
			push(u.getValue());
		} else if (o instanceof Prototype p) {
			bytes += PROTOTYPE + p.code.length * 4L + p.constants.length * 8L + p.lineInfo.length * 4L;
			for (LuaValue k : p.constants) push(k);
			for (Prototype child : p.children) push(child);
		} else if (o instanceof LuaThread t) {
			bytes += THREAD;
			for (DebugFrame f = t.getDebugState().getStack(); f != null; f = f.previous) {
				bytes += FRAME;
				push(f.func);
				push(f.closure);
				if (f.stack != null) {
					bytes += f.stack.length * 8L;
					for (LuaValue v : f.stack) push(v);
				}
				pushVarargs(f.varargs);
				pushVarargs(f.extras);
			}
		} else if (o instanceof LuaFunction) {
			bytes += FUNCTION;
		}
	}

	private void pushVarargs(@Nullable Varargs v) {
		if (v == null) return;
		int n = Math.min(v.count(), 4096);
		bytes += n * 8L;
		for (int i = 1; i <= n; i++) push(v.arg(i));
	}
}
