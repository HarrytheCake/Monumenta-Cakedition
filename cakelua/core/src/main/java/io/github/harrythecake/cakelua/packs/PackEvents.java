package io.github.harrythecake.cakelua.packs;

import io.github.harrythecake.cakelua.game.GameEvent;
import io.github.harrythecake.cakelua.lib.LuaData;
import io.github.harrythecake.cakelua.sandbox.ScriptPack;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaError;
import io.github.harrythecake.cakelua.shadow.cobalt.function.LuaFunction;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import static io.github.harrythecake.cakelua.shadow.cobalt.ValueFactory.varargsOf;

/**
 * Pack events (Q16): {@code events.emit("mypack:secret_found", data)} in one script pack, {@code events.on(name, fn)}
 * in any. A name is {@code <pack id>:<event>} and a pack may only emit under its own id. The data is copied
 * ({@link LuaData}), never shared, and every listener gets its own copy as a new task at the next tick, inside the
 * tick budget ({@code fn(data, fromPack)}).
 * <p>
 * The game's own events ({@link GameEvent}: {@code tick}, {@code chat}, …) use the same {@code events.on}, with a name
 * without a colon. They reach each listener as a new task ({@link #fire}), except press events ({@code key},
 * {@code command}), which the pack runs at once ({@link #pressHandlers}).
 */
public final class PackEvents {
	public static final Pattern NAME = Pattern.compile("[a-z0-9_-]{1,64}:[a-z0-9_./-]{1,64}");
	public static final int MAX_LISTENERS = 256;
	public static final int MAX_EMITS_PER_TICK = 64;
	public static final int MAX_QUEUED = 1024;
	public static final long MAX_DATA = 64 * 1024;

	private record Pending(String name, @Nullable Object data, String from) {
	}

	private final Map<String, Map<String, List<LuaFunction>>> listeners = new HashMap<>();
	private final Map<String, Map<GameEvent, List<LuaFunction>>> gameListeners = new HashMap<>();
	private final Map<String, Integer> emitsThisTick = new HashMap<>();
	private final ArrayDeque<Pending> queue = new ArrayDeque<>();

	/** A pack started again (or stopped): its old handlers belong to a Lua state that is gone. */
	public void forget(String pack) {
		listeners.remove(pack);
		gameListeners.remove(pack);
	}

	public void clear() {
		listeners.clear();
		gameListeners.clear();
		queue.clear();
		emitsThisTick.clear();
	}

	public void on(String pack, String name, LuaFunction fn) throws LuaError {
		checkName(name);
		checkCount(pack);
		listeners.computeIfAbsent(pack, k -> new LinkedHashMap<>()).computeIfAbsent(name, k -> new ArrayList<>()).add(fn);
	}

	/** Listen to one of the game's own events (the caller checked the permission it needs). */
	public void on(String pack, GameEvent event, LuaFunction fn) throws LuaError {
		checkCount(pack);
		gameListeners.computeIfAbsent(pack, k -> new EnumMap<>(GameEvent.class)).computeIfAbsent(event, k -> new ArrayList<>()).add(fn);
	}

	public boolean off(String pack, GameEvent event, LuaFunction fn) {
		Map<GameEvent, List<LuaFunction>> own = gameListeners.get(pack);
		if (own == null) return false;
		List<LuaFunction> list = own.get(event);
		return list != null && list.remove(fn);
	}

	private void checkCount(String pack) throws LuaError {
		int count = 0;
		Map<String, List<LuaFunction>> own = listeners.get(pack);
		if (own != null) count += own.values().stream().mapToInt(List::size).sum();
		Map<GameEvent, List<LuaFunction>> game = gameListeners.get(pack);
		if (game != null) count += game.values().stream().mapToInt(List::size).sum();
		if (count >= MAX_LISTENERS) throw new LuaError("too many event handlers (the limit is " + MAX_LISTENERS + ")");
	}

	/** Whether any pack listens to the event (the game side skips building data nobody wants). */
	public boolean anyListens(GameEvent event) {
		for (Map<GameEvent, List<LuaFunction>> m : gameListeners.values()) {
			List<LuaFunction> l = m.get(event);
			if (l != null && !l.isEmpty()) return true;
		}
		return false;
	}

	/**
	 * A game event: every listener gets its own copy of the data as a new task (it runs at this tick's engine run).
	 *
	 * @param data Plain data, each converted fresh per listener ({@link LuaData#toLua}).
	 */
	public void fire(GameEvent event, Function<String, @Nullable ScriptPack> running, Consumer<String> dropped, @Nullable Object... data) {
		for (Map.Entry<String, Map<GameEvent, List<LuaFunction>>> e : gameListeners.entrySet()) {
			List<LuaFunction> fns = e.getValue().get(event);
			if (fns == null || fns.isEmpty()) continue;
			ScriptPack target = running.apply(e.getKey());
			if (target == null) continue;
			for (LuaFunction fn : List.copyOf(fns)) {
				if (!target.spawn(fn, args(data))) {
					dropped.accept(e.getKey() + " missed the event " + event.id + " (too many waiting tasks)");
				}
			}
		}
	}

	/** The packs with at least one handler for the event, in no set order. */
	public List<String> packsListening(GameEvent event) {
		List<String> out = new java.util.ArrayList<>();
		for (Map.Entry<String, Map<GameEvent, List<LuaFunction>>> e : gameListeners.entrySet()) {
			List<LuaFunction> l = e.getValue().get(event);
			if (l != null && !l.isEmpty()) out.add(e.getKey());
		}
		return out;
	}

	/** The pack's handlers of a press event, to run at once. */
	public List<LuaFunction> pressHandlers(String pack, GameEvent event) {
		Map<GameEvent, List<LuaFunction>> own = gameListeners.get(pack);
		List<LuaFunction> l = own == null ? null : own.get(event);
		return l == null ? List.of() : List.copyOf(l);
	}

	/** Fresh Lua values for one listener. */
	public static io.github.harrythecake.cakelua.shadow.cobalt.Varargs args(@Nullable Object... data) {
		if (data == null || data.length == 0) return io.github.harrythecake.cakelua.shadow.cobalt.Constants.NONE;
		io.github.harrythecake.cakelua.shadow.cobalt.LuaValue[] v = new io.github.harrythecake.cakelua.shadow.cobalt.LuaValue[data.length];
		for (int i = 0; i < data.length; i++) v[i] = LuaData.toLua(data[i]);
		return varargsOf(v);
	}

	public boolean off(String pack, String name, LuaFunction fn) {
		Map<String, List<LuaFunction>> own = listeners.get(pack);
		if (own == null) return false;
		List<LuaFunction> list = own.get(name);
		return list != null && list.remove(fn);
	}

	public void emit(String pack, String name, @Nullable Object data) throws LuaError {
		checkName(name);
		if (!name.startsWith(pack + ":")) {
			throw new LuaError("a script pack may only emit its own events: '" + pack + ":...' (not '" + name + "')");
		}
		int n = emitsThisTick.merge(pack, 1, Integer::sum);
		if (n > MAX_EMITS_PER_TICK) throw new LuaError("too many events in one tick (the limit is " + MAX_EMITS_PER_TICK + ")");
		if (queue.size() >= MAX_QUEUED) throw new LuaError("too many events waiting (the limit is " + MAX_QUEUED + ")");
		queue.add(new Pending(name, data, pack));
	}

	static void checkName(String name) throws LuaError {
		if (!NAME.matcher(name).matches()) {
			throw new LuaError("event names are '<pack id>:<event>' (lowercase, like \"mypack:secret_found\") "
					+ "or one of the game's events: " + String.join(", ", GameEvent.ids()));
		}
	}

	/**
	 * Hand queued events to their listeners (a task each), then start a new tick's emit count.
	 *
	 * @param running A running pack by id, or null.
	 * @param dropped Told about events a listener couldn't take (too many waiting tasks).
	 */
	public void deliver(Function<String, @Nullable ScriptPack> running, Consumer<String> dropped) {
		emitsThisTick.clear();
		int n = queue.size();
		for (int i = 0; i < n; i++) {
			Pending p = queue.poll();
			for (Map.Entry<String, Map<String, List<LuaFunction>>> e : listeners.entrySet()) {
				List<LuaFunction> fns = e.getValue().get(p.name());
				if (fns == null || fns.isEmpty()) continue;
				ScriptPack target = running.apply(e.getKey());
				if (target == null) continue;
				for (LuaFunction fn : List.copyOf(fns)) {
					if (!target.spawn(fn, varargsOf(LuaData.toLua(p.data()), LuaData.text(p.from())))) {
						dropped.accept(e.getKey() + " missed the event " + p.name() + " (too many waiting tasks)");
					}
				}
			}
		}
	}
}
