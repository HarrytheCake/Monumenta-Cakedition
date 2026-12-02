package io.github.harrythecake.cakelua.sandbox;

import io.github.harrythecake.cakelua.shadow.cobalt.Constants;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaError;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaState;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaString;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaTable;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaThread;
import io.github.harrythecake.cakelua.shadow.cobalt.LuaValue;
import io.github.harrythecake.cakelua.shadow.cobalt.UnwindThrowable;
import io.github.harrythecake.cakelua.shadow.cobalt.Varargs;
import io.github.harrythecake.cakelua.shadow.cobalt.debug.DebugFrame;
import io.github.harrythecake.cakelua.shadow.cobalt.function.RegisteredFunction;
import io.github.harrythecake.cakelua.shadow.cobalt.function.ResumableVarArgFunction;
import io.github.harrythecake.cakelua.shadow.cobalt.lib.Bit32Lib;
import io.github.harrythecake.cakelua.shadow.cobalt.lib.CoreLibraries;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static io.github.harrythecake.cakelua.shadow.cobalt.ValueFactory.valueOf;

/**
 * Builds a script pack's global environment: what is listed here exists, nothing else does (ADR 0016).
 * <ul>
 *     <li>Cobalt's base library without {@code setfenv}, {@code getfenv}, {@code loadstring}, {@code unpack} (Lua 5.1
 *     leftovers); Cobalt has no {@code dofile}, {@code loadfile}, {@code collectgarbage} or {@code print} in it.
 *     {@code load} is text-only, its reader function is collected under the script-file cap.</li>
 *     <li>{@code string} without {@code dump} (and {@code gfind}); pattern functions refuse patterns deeper than
 *     {@link Limits#patternComplexity}. The string metatable answers {@code getmetatable("")} with a decoy.</li>
 *     <li>{@code table} without {@code getn}, {@code maxn}, {@code create}, {@code foreach}, {@code foreachi};
 *     {@code unpack}, {@code sort}, {@code move}, {@code insert}, {@code remove}, {@code concat} with size limits.</li>
 *     <li>{@code math}, {@code utf8}, {@code bit32}; {@code coroutine} with a cap on live coroutines.</li>
 *     <li>{@code os} with only {@code time}, {@code clock}, {@code date} ({@link OsLibrary}).</li>
 *     <li>CakeLua's own: {@code print} (to the script pack's log), {@code require} (own {@code scripts/} only, M1 adds
 *     {@code pack:module}), {@code wait(ticks)}, {@code waitUntil(fn)}.</li>
 * </ul>
 * Never installed: {@code io}, {@code debug}, {@code package}, {@code luajava}, binary chunks.
 * <p>
 * The guards that have to run Lua (they read {@code #t}, which may call {@code __len}) are in {@link #PRELUDE}, a
 * chunk run once per Lua state; its file name in errors is {@code [cakelua]}.
 */
final class SafeLibraries {
	static final String PRELUDE_NAME = "=[cakelua]";

	/** Globals a script pack starts with (tests check the environment against this). */
	static final List<String> GLOBALS = List.of(
			"_G", "_VERSION", "assert", "error", "getmetatable", "ipairs", "load", "next", "pairs", "pcall", "rawequal",
			"rawget", "rawlen", "rawset", "select", "setmetatable", "tonumber", "tostring", "type", "xpcall",
			"bit32", "coroutine", "math", "os", "string", "table", "utf8",
			"print", "require", "wait", "waitUntil");

	/** Sort natively only while comparing strings stays cheap (see {@link #sortIsCheap}). */
	private static final long SORT_NATIVE_COST = 1L << 22;

	private SafeLibraries() {
	}

	/** The Java half; returns the host table the {@link #PRELUDE} chunk is called with. */
	static LuaTable install(ScriptPack pack, LuaState state, Limits limits, OsClocks os) throws LuaError {
		CoreLibraries.standardGlobals(state);
		Bit32Lib.add(state);
		LuaTable g = state.globals();

		for (String name : List.of("setfenv", "getfenv", "loadstring", "unpack")) g.rawset(name, Constants.NIL);
		LuaTable string = g.rawget("string").checkTable();
		string.rawset("dump", Constants.NIL);
		string.rawset("gfind", Constants.NIL);
		LuaTable table = g.rawget("table").checkTable();
		for (String name : List.of("getn", "maxn", "create", "foreach", "foreachi")) table.rawset(name, Constants.NIL);

		// The string metatable is this state's own (one Lua state per script pack); still, a script mustn't swap it
		// for CakeLua's own Lua code. getmetatable("") gets a decoy with the same __index.
		LuaTable decoy = new LuaTable();
		decoy.rawset("__index", string);
		state.stringMetatable.rawset(Constants.METATABLE, decoy);

		g.rawset("os", OsLibrary.create(os.epochSeconds(), os.zone(), os.monotonic(), os.start()));

		LuaTable coroutine = g.rawget("coroutine").checkTable();
		coroutine.rawset("create", RegisteredFunction.of("create", (s, fn) -> pack.newCoroutine(s, fn.checkFunction())).create());
		coroutine.rawset("wrap", RegisteredFunction.of("wrap", (s, fn) -> new WrappedCoroutine(pack.newCoroutine(s, fn.checkFunction()))).create());

		LuaTable host = new LuaTable();
		host.rawset("log", RegisteredFunction.of("print", (s, line) -> {
			pack.printLine(utf8(line.checkLuaString()));
			return Constants.NIL;
		}).create());
		host.rawset("checkPattern", RegisteredFunction.of("checkPattern", (s, p) -> valueOf(patternIsSimpleEnough(p, limits.patternComplexity()))).create());
		host.rawset("sortNative", RegisteredFunction.of("sortNative", (s, t) -> valueOf(sortIsCheap(s, t))).create());
		host.rawset("isTask", RegisteredFunction.of("isTask", (s, co) -> valueOf(co instanceof LuaThread thread && pack.isTask(thread))).create());
		host.rawset("findModule", RegisteredFunction.ofV("require", (s, args) -> pack.findModule(s, args.arg(1).checkLuaString())).create());
		host.rawset("wait", new WaitFunction(pack));
		host.rawset("unpackMax", valueOf(limits.unpackMax()));
		host.rawset("sortMax", valueOf(limits.sortMax()));
		host.rawset("moveMax", valueOf(limits.moveMax()));
		host.rawset("concatMax", valueOf(limits.concatMax()));
		host.rawset("chunkMax", valueOf(limits.scriptFileMax()));
		return host;
	}

	/**
	 * Whether a pattern's recursion stays within C Lua's limit. Cobalt's matcher recurses once per capture bracket and
	 * per quantifier ({@code ? * + -}) and has no depth limit of its own, so a long pattern would overflow the Java
	 * stack. Escaped characters ({@code %x}) don't count; dashes inside sets do (an overestimate).
	 */
	static boolean patternIsSimpleEnough(LuaValue pattern, int max) {
		if (!(pattern instanceof LuaString p)) return true;
		int count = 0;
		for (int i = 0, n = p.length(); i < n; i++) {
			switch (p.charAt(i)) {
				case '%' -> i++;
				case '(', ')', '?', '*', '+', '-' -> {
					if (++count > max) return false;
				}
				default -> {
				}
			}
		}
		return true;
	}

	/**
	 * Whether {@code table.sort} may use Cobalt's built-in comparison. Built-in comparisons run without interrupt
	 * checks, and comparing two long strings scans them, so a table of a few long, equal strings could hold the game
	 * for minutes. When the estimate (comparisons × string length) is high, the prelude sorts with a Lua comparator
	 * instead, which the budget can stop. Tables with a metatable always take the Lua path.
	 */
	static boolean sortIsCheap(LuaState state, LuaValue value) {
		if (!(value instanceof LuaTable t) || t.getMetatable(state) != null) return false;
		int n = t.length();
		if (n < 2) return true;
		int maxLen = 0;
		for (int i = 1; i <= n; i++) {
			if (t.rawget(i) instanceof LuaString s && s.length() > maxLen) maxLen = s.length();
		}
		long comparisons = (long) n * (64 - Long.numberOfLeadingZeros(n));
		return comparisons * (1 + maxLen / 256) <= SORT_NATIVE_COST;
	}

	static String utf8(LuaString s) {
		byte[] bytes = new byte[s.length()];
		s.copyTo(bytes, 0);
		return new String(bytes, StandardCharsets.UTF_8);
	}

	/** The clocks behind {@code os}. */
	record OsClocks(java.util.function.LongSupplier epochSeconds, java.time.ZoneId zone, Clock monotonic, long start) {
	}

	/**
	 * {@code wait(ticks)}: pauses the task that is running for that many game ticks (at least 1). Only the task itself
	 * may wait, not a coroutine it created: that coroutine's yield would go to the script, not to CakeLua.
	 */
	static final class WaitFunction extends ResumableVarArgFunction<Void> {
		private final ScriptPack pack;

		WaitFunction(ScriptPack pack) {
			this.pack = pack;
		}

		@Override
		protected Varargs invoke(LuaState state, DebugFrame di, Varargs args) throws LuaError, UnwindThrowable {
			LuaValue arg = args.arg(1);
			long ticks = arg.isNil() ? 1 : arg.checkLong();
			if (ticks < 0) throw new LuaError("bad argument #1 to 'wait' (ticks can't be negative)");
			pack.beforeWait(state.getCurrentThread(), Math.max(1, ticks));
			return LuaThread.yield(state, Constants.NONE);
		}

		@Override
		public Varargs resume(LuaState state, Void object, Varargs value) {
			return Constants.NONE;
		}
	}

	/** {@code coroutine.wrap}, built on a counted coroutine (same behaviour as Cobalt's own). */
	static final class WrappedCoroutine extends ResumableVarArgFunction<Void> {
		private final LuaThread thread;

		WrappedCoroutine(LuaThread thread) {
			this.thread = thread;
		}

		@Override
		protected Varargs invoke(LuaState state, DebugFrame di, Varargs args) throws LuaError, UnwindThrowable {
			return LuaThread.resume(state, thread, args);
		}

		@Override
		public Varargs resume(LuaState state, Void object, Varargs value) {
			return value;
		}
	}

	/**
	 * The Lua half, called once with the host table. Every library function it uses is captured in a local first,
	 * so a script that replaces a global can't change what these guards do.
	 */
	static final String PRELUDE = """
			local h = ...
			local type, tonumber, tostring, error, select = type, tonumber, tostring, error, select
			local string, table, coroutine = string, table, coroutine
			local concat, unpack, sort, move, insert, remove =
			  table.concat, table.unpack, table.sort, table.move, table.insert, table.remove
			local find, match, gmatch, gsub = string.find, string.match, string.gmatch, string.gsub
			local resume, rawload = coroutine.resume, load
			local checkPattern, sortNative, isTask, log, findModule, wait =
			  h.checkPattern, h.sortNative, h.isTask, h.log, h.findModule, h.wait
			local UNPACK_MAX, SORT_MAX, MOVE_MAX, CONCAT_MAX, CHUNK_MAX =
			  h.unpackMax, h.sortMax, h.moveMax, h.concatMax, h.chunkMax

			-- elements from i to j (j defaults to #t); nil when they aren't numbers (the real function then says why)
			local function span(t, i, j)
			  local ni = i == nil and 1 or tonumber(i)
			  local nj
			  if j == nil then nj = #t else nj = tonumber(j) end
			  if type(ni) == "number" and type(nj) == "number" then return nj - ni + 1 end
			end

			function table.unpack(t, ...)
			  if type(t) == "table" then
			    local n = span(t, ...)
			    if n and n > UNPACK_MAX then error("too many results to unpack (the limit is " .. UNPACK_MAX .. ")", 2) end
			  end
			  return unpack(t, ...)
			end

			function table.concat(t, ...)
			  if type(t) == "table" then
			    local _, i, j = ...
			    local n = span(t, i, j)
			    if n and n > CONCAT_MAX then error("too many elements to concatenate (the limit is " .. CONCAT_MAX .. ")", 2) end
			  end
			  return concat(t, ...)
			end

			local function lessThan(a, b) return a < b end
			function table.sort(t, comp, ...)
			  if type(t) == "table" then
			    local n = #t
			    if type(n) == "number" and n > SORT_MAX then
			      error("table too long to sort (the limit is " .. SORT_MAX .. " elements)", 2)
			    end
			    if comp == nil and not sortNative(t) then return sort(t, lessThan) end
			  end
			  return sort(t, comp, ...)
			end

			function table.move(a1, f, e, ...)
			  local nf, ne = tonumber(f), tonumber(e)
			  if type(nf) == "number" and type(ne) == "number" and ne - nf + 1 > MOVE_MAX then
			    error("too many elements to move (the limit is " .. MOVE_MAX .. ")", 2)
			  end
			  return move(a1, f, e, ...)
			end

			function table.insert(t, ...)
			  if select("#", ...) >= 2 and type(t) == "table" then
			    local pos, n = tonumber((...)), #t
			    if type(pos) == "number" and type(n) == "number" and n - pos + 1 > MOVE_MAX then
			      error("too many elements to shift (the limit is " .. MOVE_MAX .. ")", 2)
			    end
			  end
			  return insert(t, ...)
			end

			function table.remove(t, ...)
			  if select("#", ...) >= 1 and type(t) == "table" then
			    local pos, n = tonumber((...)), #t
			    if type(pos) == "number" and type(n) == "number" and n - pos > MOVE_MAX then
			      error("too many elements to shift (the limit is " .. MOVE_MAX .. ")", 2)
			    end
			  end
			  return remove(t, ...)
			end

			local function pattern(p)
			  if not checkPattern(p) then error("pattern too complex", 3) end
			end
			function string.find(s, p, ...)
			  local _, plain = ...
			  if not plain then pattern(p) end
			  return find(s, p, ...)
			end
			function string.match(s, p, ...) pattern(p) return match(s, p, ...) end
			function string.gmatch(s, p, ...) pattern(p) return gmatch(s, p, ...) end
			function string.gsub(s, p, ...) pattern(p) return gsub(s, p, ...) end

			function load(chunk, name, mode, ...)
			  if type(chunk) == "function" then
			    local parts, total, reader = {}, 0, chunk
			    while true do
			      local piece = reader()
			      if piece == nil or piece == "" then break end
			      if type(piece) == "number" then piece = tostring(piece) end
			      if type(piece) ~= "string" then return nil, "reader function must return a string" end
			      total = total + #piece
			      if total > CHUNK_MAX then return nil, "chunk too long (the limit is " .. CHUNK_MAX .. " bytes)" end
			      parts[#parts + 1] = piece
			    end
			    chunk = concat(parts)
			  end
			  if mode ~= nil then
			    if type(mode) ~= "string" then return rawload(chunk, name, mode, ...) end
			    if not find(mode, "t", 1, true) then
			      return nil, "binary chunks can't be loaded (mode is '" .. mode .. "')"
			    end
			  end
			  return rawload(chunk, name, "t", ...)
			end

			function print(...)
			  local n = select("#", ...)
			  local parts = { ... }
			  for i = 1, n do parts[i] = tostring(parts[i]) end
			  log(concat(parts, "\\t", 1, n))
			end

			function coroutine.resume(co, ...)
			  if isTask(co) then error("cannot resume a CakeLua task: it resumes by itself after wait", 2) end
			  return resume(co, ...)
			end

			_G.wait = wait
			function waitUntil(condition)
			  if type(condition) ~= "function" then
			    error("bad argument #1 to 'waitUntil' (function expected, got " .. type(condition) .. ")", 2)
			  end
			  while not condition() do wait(1) end
			end

			local loaded, LOADING = {}, {}
			function require(name)
			  if type(name) ~= "string" then
			    error("bad argument #1 to 'require' (string expected, got " .. type(name) .. ")", 2)
			  end
			  local value = loaded[name]
			  if value == LOADING then error("loop or previous error loading module '" .. name .. "'", 2) end
			  if value ~= nil then return value end
			  local fn, err = findModule(name)
			  if not fn then error(err, 2) end
			  loaded[name] = LOADING
			  local result = fn(name)
			  if result == nil then result = true end
			  loaded[name] = result
			  return result
			end
			""";
}
