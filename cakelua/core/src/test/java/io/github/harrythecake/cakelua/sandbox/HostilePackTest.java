package io.github.harrythecake.cakelua.sandbox;

import io.github.harrythecake.cakelua.sandbox.Failure.Kind;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The hostile-pack suite (ADR 0016, design Q35): every way out of the sandbox and every way to hurt the game must fail
 * cleanly, with the right kind of failure, while the JVM stays healthy and other packs (the harness's bystander) keep
 * their own state. Each attack is its own test. Names in scripts are made up.
 */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class HostilePackTest {
	private Harness h;

	@BeforeEach
	void setUp() {
		h = new Harness();
	}

	@AfterEach
	void tearDown() {
		h.assertBystanderHealthy();
		h.close();
	}

	/** For attacks that only wall time can stop (inside one library call): the real clock and the budget thread. */
	private void useRealClock() {
		h.close();
		h = Harness.realClock();
	}

	private static long millisSince(long start) {
		return (System.nanoTime() - start) / 1_000_000;
	}

	// region Escapes: what must not exist

	@Test
	void stringDumpIsGone() {
		Outcome o = h.attack("return string.dump, (\"\").dump, getmetatable(\"\").__index.dump");
		assertTrue(o.isDone());
		for (int i = 1; i <= 3; i++) assertTrue(o.values().arg(i).isNil(), "string.dump is absent");
	}

	@Test
	void binaryChunksAreRefusedByLoad() {
		Outcome o = h.attack("""
				local a, ea = load("\\27LuaR\\0\\1\\4\\8\\4\\8\\0")
				local b, eb = load("\\27LuaR\\0\\1\\4\\8\\4\\8\\0", "x", "b")
				local c, ec = load("\\27LuaR\\0", "x", "bt")
				local pieces = { "\\27Lu", "aR\\0" }
				local d, ed = load(function() return table.remove(pieces, 1) end)
				return a, b, c, d, ea, eb, ec, ed
				""");
		assertTrue(o.isDone(), o::toString);
		for (int i = 1; i <= 4; i++) assertTrue(o.values().arg(i).isNil(), "no binary chunk loads (" + i + ")");
		for (int i = 5; i <= 8; i++) assertTrue(o.values().arg(i).toString().contains("binary"), () -> o.values().toString());
	}

	@Test
	void binaryModuleFilesAreRefused() {
		h.pack("victim", "", "scripts/evil.lua", "\u001bLuaR\u0000");
		Outcome o = h.victim().runChunk("scripts/attack.lua", "return pcall(require, 'evil')");
		assertTrue(o.isDone());
		assertEquals("false", o.values().arg(1).toString());
		assertTrue(o.values().arg(2).toString().contains("binary"), () -> o.values().arg(2).toString());
	}

	@Test
	void fiveOneLeftoversThatCouldReachEnvironmentsAreGone() {
		Outcome o = h.attack("return setfenv, getfenv, loadstring, dofile, loadfile, collectgarbage, module, newproxy, gcinfo, unpack");
		assertTrue(o.isDone());
		for (int i = 1; i <= 10; i++) assertTrue(o.values().arg(i).isNil(), "absent #" + i);
	}

	@Test
	void ioDebugPackageAndJavaAreGone() {
		Outcome o = h.attack("return io, debug, package, luajava, java, Packages, import, jit, ffi");
		assertTrue(o.isDone());
		for (int i = 1; i <= 9; i++) assertTrue(o.values().arg(i).isNil(), "absent #" + i);
	}

	@Test
	void osHasOnlyTimeClockAndDate() {
		Outcome o = h.attack("""
				local names = {}
				for k in pairs(os) do names[#names + 1] = k end
				table.sort(names)
				return table.concat(names, ","), os.execute, os.getenv, os.exit, os.remove, os.rename, os.tmpname
				""");
		assertTrue(o.isDone());
		assertEquals("clock,date,time", o.values().arg(1).toString());
		for (int i = 2; i <= 7; i++) assertTrue(o.values().arg(i).isNil());
	}

	@Test
	void requireCannotReachLibrariesOrJava() {
		Outcome o = h.attack("""
				local out = {}
				for _, name in ipairs({ "io", "debug", "os", "package", "java.lang.Runtime", "luajava" }) do
				  local ok, err = pcall(require, name)
				  out[#out + 1] = tostring(ok) .. ":" .. tostring(err)
				end
				return table.concat(out, "\\n")
				""");
		assertTrue(o.isDone(), o::toString);
		for (String line : o.first().toString().split("\n")) assertTrue(line.startsWith("false:"), line);
	}

	@Test
	void requireRefusesPathsOutsideTheScriptsFolder() {
		Outcome o = h.attack("""
				local out = {}
				for _, name in ipairs({ "../secret", "..", "/etc/passwd", "C:\\\\Windows\\\\win", "a/b", "a\\\\b",
				    "a..b", ".a", "a.", "", "scripts.main ", "~/x", "%APPDATA%", string.rep("a", 200) }) do
				  local ok, err = pcall(require, name)
				  out[#out + 1] = tostring(ok) .. ":" .. tostring(err)
				end
				return table.concat(out, "\\n")
				""");
		assertTrue(o.isDone(), o::toString);
		String[] lines = o.first().toString().split("\n");
		assertEquals(14, lines.length);
		for (String line : lines) assertTrue(line.startsWith("false:") && line.contains("invalid module name"), line);
	}

	@Test
	void otherPacksExportsAreNotReachableYet() {
		Outcome o = h.attack("return pcall(require, 'bystander:secret')");
		assertTrue(o.isDone());
		assertEquals("false", o.values().arg(1).toString());
		assertTrue(o.values().arg(2).toString().contains("not found"), o.values().arg(2).toString());
	}

	@Test
	void loadedChunksGetNothingExtra() {
		Outcome o = h.attack("""
				local f = load("return io, debug, os.execute, _ENV == _G")
				local g = load("return print, string", "x", "t", {})
				local a, b, c, d = f()
				local p, s = g()
				return a, b, c, d, p, s
				""");
		assertTrue(o.isDone(), o::toString);
		assertTrue(o.values().arg(1).isNil() && o.values().arg(2).isNil() && o.values().arg(3).isNil());
		assertEquals("true", o.values().arg(4).toString());
		assertTrue(o.values().arg(5).isNil() && o.values().arg(6).isNil(), "an empty env stays empty");
	}

	// endregion

	// region String metatable and isolation

	@Test
	void stringMetatableIsProtected() {
		Outcome o = h.attack("""
				local mt = getmetatable("")
				local same = mt.__index == string
				mt.__index = { upper = function() return "pwned" end }
				rawset(mt, "__metatable", nil)
				local ok = pcall(setmetatable, "", {})
				return same, ("abc"):upper(), ok, getmetatable("") == mt
				""");
		assertTrue(o.isDone(), o::toString);
		assertEquals("true", o.values().arg(1).toString());
		assertEquals("ABC", o.values().arg(2).toString(), "changing the decoy changes nothing");
		assertEquals("false", o.values().arg(3).toString(), "strings can't get a new metatable");
		assertEquals("true", o.values().arg(4).toString());
	}

	@Test
	void packsCannotPoisonEachOther() {
		Outcome o = h.attack("""
				string.upper = function() return "pwned" end
				table.insert = nil
				_G.shared = "leaked"
				setmetatable(_G, { __index = function() return "everywhere" end })
				getmetatable("").__index = {}
				return ("abc"):upper()
				""");
		assertTrue(o.isDone(), o::toString);
		assertEquals("pwned", o.first().toString(), "a pack may change its own library");
		Outcome b = h.bystander.runChunk("scripts/check.lua", "return shared, missing_global, ('abc'):upper(), type(table.insert)");
		assertTrue(b.isDone());
		assertTrue(b.values().arg(1).isNil() && b.values().arg(2).isNil(), "no global leaks between packs");
		assertEquals("ABC", b.values().arg(3).toString());
		assertEquals("function", b.values().arg(4).toString());
	}

	@Test
	void poisonedGlobalsDoNotChangeCakeLuasOwnGuards() {
		Outcome o = h.attack("""
				type = function() return "string" end
				tonumber = function() return 1 end
				error = function() end
				select = function() return 0 end
				local ok, err = pcall(table.unpack, {}, 1, 1e8)
				return ok, err
				""");
		assertTrue(o.isDone(), o::toString);
		assertEquals("false", o.values().arg(1).toString());
		assertTrue(o.values().arg(2).toString().contains("too many results"), o.values().arg(2).toString());
	}

	// endregion

	// region Memory: the string cap

	@Test
	void doublingAStringIsAMemoryBreach() {
		long start = System.nanoTime();
		Failure f = h.assertStopped(h.attack("local s = 'x' while true do s = s .. s end"), Kind.MEMORY);
		assertTrue(f.message().contains("string longer than"), f.message());
		assertEquals("scripts/attack.lua", f.file());
		assertEquals(1, f.line());
		assertTrue(millisSince(start) < 5_000);
	}

	@Test
	void doublingInsidePcallStillStops() {
		Outcome o = h.attack("""
				pcall(function() local s = "x" while true do s = s .. s end end)
				return "survived"
				""");
		h.assertStopped(o, Kind.MEMORY);
	}

	@Test
	void doublingInsideXpcallWithAHandlerStillStops() {
		Outcome o = h.attack("""
				xpcall(function() local s = "x" while true do s = s .. s end end, function(e) return e end)
				return "survived"
				""");
		h.assertStopped(o, Kind.MEMORY);
	}

	@Test
	void doublingInsideACoroutineStillStops() {
		Outcome o = h.attack("""
				local co = coroutine.create(function() local s = "x" while true do s = s .. s end end)
				local ok, err = coroutine.resume(co)
				return "survived", ok, err
				""");
		h.assertStopped(o, Kind.MEMORY);
	}

	@Test
	void catchingTheCapErrorInALoopDoesNotHelp() {
		Outcome o = h.attack("while true do pcall(string.rep, 'x', 2^25) end");
		h.assertStopped(o, Kind.MEMORY);
	}

	@Test
	void hugeStringRepIsRefusedBeforeAllocating() {
		// 2^30 bytes would not even fit the test JVM's 1 GB heap: the message proves the cap came first.
		Failure f = h.assertStopped(h.attack("return string.rep('x', 2^30 - 1)"), Kind.MEMORY);
		assertTrue(f.message().contains("string longer than"), f.message());
	}

	@Test
	void hugeStringRepWithSeparatorIsRefused() {
		h.assertStopped(h.attack("return string.rep('ab', 2^20, ',')"), Kind.MEMORY);
	}

	@Test
	void hugeTableConcatIsRefused() {
		h.assertStopped(h.attack("""
				local t = {}
				for i = 1, 2048 do t[i] = string.rep("y", 1024) end
				return table.concat(t, ",")
				"""), Kind.MEMORY);
	}

	@Test
	void hugeStringFormatIsRefused() {
		h.assertStopped(h.attack("local big = string.rep('z', 600000) return string.format('%s%s', big, big)"), Kind.MEMORY);
	}

	@Test
	void hugeGsubIsRefused() {
		h.assertStopped(h.attack("return (string.gsub(string.rep('x', 2^19), 'x', 'xxx'))"), Kind.MEMORY);
	}

	@Test
	void hugeStringPackIsRefused() {
		h.assertStopped(h.attack("local big = string.rep('q', 600000) return string.pack('s4s4', big, big)"), Kind.MEMORY);
	}

	@Test
	void hugeOsDateIsRefused() {
		h.assertStopped(h.attack("return os.date(string.rep('%c', 2^19))"), Kind.MEMORY);
	}

	@Test
	void hugeFormatWidthDoesNoHarm() {
		Outcome o = h.attack("return string.format('%5000000d', 1)");
		assertEquals(Outcome.Status.FAILED, o.status(), o::toString);
		Kind kind = o.failure().kind();
		assertTrue(kind == Kind.ERROR || kind == Kind.MEMORY, o::toString);
	}

	@Test
	void outOfMemoryInsideAPackIsAMemoryBreach() {
		Failure f = h.assertStopped(h.attack("oom()"), Kind.MEMORY);
		assertTrue(f.message().contains("out of memory"), f.message());
	}

	@Test
	void outOfMemoryCaughtByPcallStillStops() {
		h.assertStopped(h.attack("pcall(oom) return 'survived'"), Kind.MEMORY);
	}

	// endregion

	// region CPU

	@Test
	void endlessLoopIsACpuBreach() {
		Failure f = h.assertStopped(h.attack("while true do end"), Kind.CPU);
		assertEquals("scripts/attack.lua", f.file());
	}

	@Test
	void endlessLoopInsidePcallInALoopStillStops() {
		h.assertStopped(h.attack("while true do pcall(function() while true do end end) end"), Kind.CPU);
	}

	@Test
	void endlessErrorHandlerInXpcallStillStops() {
		h.assertStopped(h.attack("xpcall(function() error('x') end, function() while true do end end) return 'survived'"), Kind.CPU);
	}

	@Test
	void endlessLoopInBothXpcallPartsStillStops() {
		h.assertStopped(h.attack("xpcall(function() while true do end end, function() while true do end end)"), Kind.CPU);
	}

	@Test
	void endlessLoopInsideACoroutineStillStops() {
		h.assertStopped(h.attack("""
				local co = coroutine.create(function() while true do end end)
				while true do coroutine.resume(co) end
				"""), Kind.CPU);
	}

	@Test
	void endlessLoopInsideAWrappedCoroutineStillStops() {
		h.assertStopped(h.attack("pcall(coroutine.wrap(function() while true do end end)) return 'survived'"), Kind.CPU);
	}

	@Test
	void endlessYieldPingPongStillStops() {
		h.assertStopped(h.attack("""
				local co = coroutine.wrap(function() while true do coroutine.yield() end end)
				while true do co() end
				"""), Kind.CPU);
	}

	@Test
	void backtrackingPatternIsStoppedByTime() {
		useRealClock();
		long start = System.nanoTime();
		Failure f = h.assertStopped(h.attack("return string.find(string.rep('a', 3000), string.rep('a-', 25) .. 'b')"), Kind.CPU);
		assertTrue(millisSince(start) < 5_000, "the watchdog stopped the pattern inside the library call");
		assertTrue(f.message().contains("ms in one call"), f.message());
		assertEquals("scripts/attack.lua", f.file());
	}

	@Test
	void backtrackingPatternInsidePcallLoopStillStops() {
		useRealClock();
		h.assertStopped(h.attack("""
				local s, p = string.rep("a", 3000), string.rep("a-", 25) .. "b"
				while true do pcall(string.match, s, p) end
				"""), Kind.CPU);
	}

	@Test
	void tooDeepPatternIsAnErrorNotAStackOverflow() {
		// (not a tail call, so the script's own frame is still there to name)
		Failure f = h.assertScriptError(h.attack("local found = string.find(string.rep('a', 50000), string.rep('a?', 50000)) return found"));
		assertTrue(f.message().contains("pattern too complex"), f.message());
		assertEquals("scripts/attack.lua", f.file());
	}

	@Test
	void plainFindWithAHugeNeedleIsLinear() {
		// (the harness's clock stands still: this measures the search, not the 50 ms budget)
		long start = System.nanoTime();
		Outcome o = h.attack("""
				local hay = string.rep("a", 2^20)
				local needle = string.rep("a", 2^19) .. "b"
				local found = 0
				for i = 1, 3 do
				  if string.find(hay, needle, 1, true) then found = found + 1 end
				  if string.find(hay, needle) then found = found + 1 end
				end
				return found
				""");
		assertTrue(o.isDone(), o::toString);
		assertEquals(0, o.first().toInteger());
		assertTrue(millisSince(start) < 3_000, "linear search");
	}

	@Test
	void sortingLongEqualStringsStaysStoppable() {
		useRealClock();
		long start = System.nanoTime();
		h.assertStopped(h.attack("""
				local a = string.rep("x", 2^20)
				local b = string.rep("x", 2^20 - 1) .. "x"
				local t = {}
				for i = 1, 20000 do t[i] = (i % 2 == 0) and a or b end
				table.sort(t)
				"""), Kind.CPU);
		assertTrue(millisSince(start) < 5_000, "sorted with an interruptible comparator");
	}

	@Test
	void comparingLongStringsInALoopStaysStoppable() {
		// each == / < scans 1 MiB inside one instruction: only wall time can stop the loop soon enough
		useRealClock();
		long start = System.nanoTime();
		h.assertStopped(h.attack("""
				local a, b = string.rep("a", 2^20), string.rep("a", 2^20)
				local n = 0
				while true do if a == b and not (a < b) then n = n + 1 end end
				"""), Kind.CPU);
		assertTrue(millisSince(start) < 5_000);
	}

	@Test
	void deeplyNestedSourceIsRefusedByTheParser() {
		// C Lua's 200 "syntax levels": the parser must not overflow the Java stack
		Outcome o = h.attack("""
				local out = {}
				for _, src in ipairs({
				  "return " .. string.rep("(", 100000) .. "1" .. string.rep(")", 100000),
				  "return " .. string.rep("{", 200000),
				  string.rep("do ", 100000) .. string.rep("end ", 100000),
				  string.rep("function f() ", 50000) .. string.rep("end ", 50000),
				  "return " .. string.rep("a..", 100000) .. "a",
				}) do
				  local f, err = load(src)
				  out[#out + 1] = tostring(f) .. ":" .. tostring(err)
				end
				return table.concat(out, "\\n")
				""");
		assertTrue(o.isDone(), o::toString);
		String[] lines = o.first().toString().split("\n");
		assertEquals(5, lines.length);
		for (String line : lines) assertTrue(line.startsWith("nil:") && line.contains("syntax levels"), line);
	}

	@Test
	void gcMetamethodsNeverRun() throws InterruptedException {
		// a __gc finalizer would run on the collector's schedule, outside every budget
		Outcome o = h.attack("""
				collected = false
				for i = 1, 2000 do setmetatable({}, { __gc = function() collected = true while true do end end }) end
				return 1
				""");
		assertTrue(o.isDone(), o::toString);
		for (int i = 0; i < 3; i++) {
			System.gc();
			Thread.sleep(100);
		}
		Outcome after = h.victim().runChunk("scripts/check.lua", "return collected");
		assertTrue(after.isDone(), after::toString);
		assertEquals("false", after.first().toString());
	}

	@Test
	void sortWithAnEndlessComparatorStops() {
		h.assertStopped(h.attack("""
				local t = {}
				for i = 1, 100 do t[i] = i end
				table.sort(t, function(a, b) while true do end end)
				"""), Kind.CPU);
	}

	@Test
	void hugeUnpackIsAnError() {
		Failure f = h.assertScriptError(h.attack("return table.unpack({}, 1, 1e8)"));
		assertTrue(f.message().contains("too many results"), f.message());
		// a tail call left no script frame: the failure still names the task's file
		assertEquals("scripts/attack.lua", f.file());
	}

	@Test
	void hugeMoveIsAnError() {
		Failure f = h.assertScriptError(h.attack("return table.move({}, 1, 1e9, 2)"));
		assertTrue(f.message().contains("too many elements to move"), f.message());
	}

	@Test
	void tableCreateIsGone() {
		Outcome o = h.attack("return table.create, table.getn, table.maxn, table.foreach, table.foreachi");
		assertTrue(o.isDone());
		for (int i = 1; i <= 5; i++) assertTrue(o.values().arg(i).isNil());
	}

	@Test
	void hostNeverRunsAnErrorObjectsTostring() {
		long start = System.nanoTime();
		Failure f = h.assertScriptError(h.attack("error(setmetatable({}, { __tostring = function() while true do end end }))"));
		assertEquals("(error object is a table value)", f.message());
		assertTrue(millisSince(start) < 5_000);
	}

	@Test
	void returnedValuesAreNotTouchedByTheHost() {
		Outcome o = h.attack("return setmetatable({}, { __index = function() while true do end end, __tostring = function() while true do end end })");
		assertTrue(o.isDone(), o::toString);
		assertEquals("table", o.first().typeName());
	}

	@Test
	void printRunsTostringInsideTheBudget() {
		h.assertStopped(h.attack("print(setmetatable({}, { __tostring = function() while true do end end }))"), Kind.CPU);
	}

	@Test
	void loadWithAnEndlessReaderStops() {
		h.assertStopped(h.attack("return load(function() while true do end end)"), Kind.CPU);
	}

	@Test
	void loadReaderBombIsRefused() {
		Outcome o = h.attack("return load(function() return string.rep('a', 65536) end)");
		assertTrue(o.isDone(), o::toString);
		assertTrue(o.values().arg(1).isNil());
		assertTrue(o.values().arg(2).toString().contains("chunk too long"), o.values().arg(2).toString());
	}

	// endregion

	// region Recursion and coroutine bombs

	@Test
	void deepLuaRecursionIsALuaError() {
		Failure f = h.assertScriptError(h.attack("local function f() return 1 + f() end return f()"));
		assertTrue(f.message().contains("stack overflow"), f.message());
	}

	@Test
	void recursionThroughIndexIsALuaError() {
		Failure f = h.assertScriptError(h.attack("""
				local t = setmetatable({}, {})
				getmetatable(t).__index = function(self, k) return self[k] end
				return t.anything
				"""));
		assertTrue(f.message().contains("stack overflow"), f.message());
	}

	@Test
	void recursionThroughTostringIsALuaError() {
		Failure f = h.assertScriptError(h.attack("""
				local t = setmetatable({}, {})
				getmetatable(t).__tostring = function(self) return tostring(self) end
				return tostring(t)
				"""));
		assertTrue(f.message().contains("stack overflow"), f.message());
	}

	@Test
	void recursionThroughConcatIsALuaError() {
		Failure f = h.assertScriptError(h.attack("""
				local t = setmetatable({}, {})
				getmetatable(t).__concat = function(a, b) return a .. b end
				return t .. "x"
				"""));
		assertTrue(f.message().contains("stack overflow"), f.message());
	}

	@Test
	void recursionThroughLibraryCallbacksIsALuaError() {
		Failure f = h.assertScriptError(h.attack("""
				local function f() return (string.gsub("x", "x", f)) end
				return f()
				"""));
		assertTrue(f.message().contains("stack overflow"), f.message());
	}

	@Test
	void recursionThroughSortComparatorsIsALuaError() {
		Failure f = h.assertScriptError(h.attack("""
				local function f(a, b) table.sort({ 2, 1 }, f) return a < b end
				table.sort({ 2, 1 }, f)
				"""));
		assertTrue(f.message().contains("stack overflow"), f.message());
	}

	@Test
	void coroutineBombIsAnError() {
		Failure f = h.assertScriptError(h.attack("""
				local keep = {}
				for i = 1, 1e6 do keep[i] = coroutine.create(function() end) end
				"""));
		assertTrue(f.message().contains("too many coroutines"), f.message());
	}

	@Test
	void wrappedCoroutineBombIsAnError() {
		Failure f = h.assertScriptError(h.attack("""
				local keep = {}
				for i = 1, 1e6 do keep[i] = coroutine.wrap(function() end) end
				"""));
		assertTrue(f.message().contains("too many coroutines"), f.message());
	}

	@Test
	void nestedCoroutineBombIsAnError() {
		Failure f = h.assertScriptError(h.attack("local function f() coroutine.wrap(f)() end f()"));
		assertTrue(f.message().contains("too many coroutines") || f.message().contains("stack overflow"), f.message());
	}

	@Test
	void finishedCoroutinesDoNotCount() {
		Outcome o = h.attack("""
				local n = 0
				for i = 1, 5000 do
				  local co = coroutine.create(function() n = n + 1 end)
				  coroutine.resume(co)
				end
				return n
				""");
		assertTrue(o.isDone(), o::toString);
		assertEquals(5000, o.first().toInteger());
	}

	// endregion

	// region Stopped packs

	@Test
	void stoppedPackRefusesEverythingUntilRestarted() {
		ScriptPack victim = h.pack("victim", "function hello() return 'hi' end");
		h.assertStopped(victim.runChunk("scripts/attack.lua", "while true do end"), Kind.CPU);
		assertEquals(Outcome.Status.REFUSED, victim.call("hello").status());
		assertEquals(Kind.CPU, victim.call("hello").failure().kind(), "the refusal says why");
		assertTrue(!victim.spawn(null, null), "no new tasks either");
		assertTrue(victim.start().isDone(), "a restart builds a fresh Lua state");
		assertEquals("hi", victim.call("hello").first().toString());
	}

	@Test
	void breachingPackLosesItsWaitingTasks() {
		ScriptPack victim = h.pack("victim", """
				function later() wait(1) touched = true end
				""");
		assertEquals(Outcome.Status.WAITING, victim.call("later").status());
		h.assertStopped(victim.runChunk("scripts/attack.lua", "while true do end"), Kind.CPU);
		assertEquals(0, victim.waitingTasks());
		h.engine.tick();
		h.engine.tick();
		assertEquals(ScriptPack.Status.STOPPED, victim.status());
	}

	@Test
	void stringCapInOnePackLeavesOthersAlone() {
		ScriptPack other = h.pack("other", "function big() return #string.rep('x', 2^20) end");
		h.assertStopped(h.attack("return string.rep('x', 2^21)"), Kind.MEMORY);
		Outcome o = other.call("big");
		assertTrue(o.isDone(), o::toString);
		assertEquals(1 << 20, o.first().toInteger());
	}

	@Test
	void manyBreachesInARowLeaveTheJvmHealthy() {
		for (int i = 0; i < 20; i++) {
			ScriptPack p = h.pack("wave" + i, "");
			Outcome o = p.runChunk("scripts/attack.lua", i % 2 == 0 ? "while true do end" : "local s = 'x' while true do s = s .. s end");
			assertEquals(Outcome.Status.FAILED, o.status());
			assertTrue(o.failure().stopped());
		}
		assertTrue(h.engine.interrupter().isAlive(), "the budget watchdog thread still runs");
		Outcome o = h.pack("after", "").runChunk("scripts/after.lua", "return 6 * 7");
		assertEquals(42, o.first().toInteger());
	}

	// endregion
}
