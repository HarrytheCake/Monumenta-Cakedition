package io.github.harrythecake.cakelua.sandbox;

import io.github.harrythecake.cakelua.sandbox.Failure.Kind;
import io.github.harrythecake.cakelua.shadow.cobalt.function.LuaFunction;
import io.github.harrythecake.cakelua.shadow.cobalt.Varargs;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import static io.github.harrythecake.cakelua.shadow.cobalt.ValueFactory.valueOf;
import static io.github.harrythecake.cakelua.shadow.cobalt.ValueFactory.varargsOf;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What well-behaved script packs get: tasks that wait, ordinary errors, strings under the cap, modules, logs. */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class NormalBehaviourTest {
	private Harness h;

	@AfterEach
	void tearDown() {
		if (h != null) {
			h.assertBystanderHealthy();
			h.close();
		}
	}

	private Harness harness() {
		return h = new Harness();
	}

	private Harness harness(Limits limits, boolean fakeClock) {
		return h = new Harness(limits, fakeClock);
	}

	private static String run(ScriptPack pack, String code) {
		Outcome o = pack.runChunk("scripts/check.lua", code);
		assertTrue(o.isDone(), o::toString);
		return o.first().toString();
	}

	// region Tasks

	@Test
	void waitPausesATaskForTicks() {
		harness();
		ScriptPack p = h.pack("waiter", """
				trace = {}
				function job(name, ticks)
				  trace[#trace + 1] = name .. ":start"
				  wait(ticks)
				  trace[#trace + 1] = name .. ":after" .. ticks
				  wait()
				  trace[#trace + 1] = name .. ":end"
				end
				""");
		assertEquals(Outcome.Status.WAITING, p.call("job", valueOf("a"), valueOf(2)).status());
		assertEquals("a:start", run(p, "return table.concat(trace, ',')"));
		h.engine.tick();
		assertEquals("a:start", run(p, "return table.concat(trace, ',')"), "tick 1: still waiting");
		h.engine.tick();
		assertEquals("a:start,a:after2", run(p, "return table.concat(trace, ',')"), "tick 2: woke up");
		h.engine.tick();
		assertEquals("a:start,a:after2,a:end", run(p, "return table.concat(trace, ',')"));
		assertEquals(0, p.waitingTasks());
	}

	@Test
	void waitUntilChecksEveryTick() {
		harness();
		ScriptPack p = h.pack("waiter", """
				function waiter() waitUntil(function() return ready end) done = true end
				""");
		assertEquals(Outcome.Status.WAITING, p.call("waiter").status());
		h.engine.tick();
		h.engine.tick();
		assertEquals("nil", run(p, "return tostring(done)"));
		run(p, "ready = true return 1");
		h.engine.tick();
		assertEquals("true", run(p, "return tostring(done)"));
	}

	@Test
	void mainLuaMayWait() {
		harness();
		ScriptPack p = h.pack("starter", "stage = 1 wait(1) stage = 2");
		assertEquals("1", run(p, "return tostring(stage)"));
		h.engine.tick();
		assertEquals("2", run(p, "return tostring(stage)"));
	}

	@Test
	void spawnedTasksRunAtTheNextTick() {
		harness();
		ScriptPack p = h.pack("spawner", "ran = {} function work(name) ran[#ran + 1] = name end");
		LuaFunction work = (LuaFunction) p.globals().rawget("work");
		assertTrue(p.spawn(work, varargsOf(valueOf("x"))));
		assertTrue(p.spawn(work, varargsOf(valueOf("y"))));
		assertEquals("", run(p, "return table.concat(ran, ',')"));
		h.engine.tick();
		assertEquals("x,y", run(p, "return table.concat(ran, ',')"));
	}

	@Test
	void waitInsideAScriptsOwnCoroutineIsAnError() {
		harness();
		Failure f = h.assertScriptError(h.attack("coroutine.wrap(function() wait(1) end)()"));
		assertTrue(f.message().contains("wait only works directly in a task"), f.message());
	}

	@Test
	void yieldingOutOfATaskIsAnError() {
		harness();
		Failure f = h.assertScriptError(h.attack("coroutine.yield(1)"));
		assertTrue(f.message().contains("can't yield"), f.message());
	}

	@Test
	void scriptsCannotResumeTasks() {
		harness();
		ScriptPack p = h.pack("victim", "function sleeper() me = coroutine.running() wait(5) woke = true end");
		assertEquals(Outcome.Status.WAITING, p.call("sleeper").status());
		Outcome o = p.runChunk("scripts/check.lua", "return coroutine.resume(me)");
		Failure f = h.assertScriptError(o);
		assertTrue(f.message().contains("cannot resume a CakeLua task"), f.message());
		assertEquals("nil", run(p, "return tostring(woke)"));
	}

	@Test
	void tooManyWaitingTasksIsAnError() {
		harness(Limits.builder().maxWaitingTasks(3).build(), true);
		ScriptPack p = h.pack("victim", "function nap() wait(100) end");
		for (int i = 0; i < 3; i++) assertEquals(Outcome.Status.WAITING, p.call("nap").status());
		Failure f = h.assertScriptError(p.call("nap"));
		assertTrue(f.message().contains("too many waiting tasks"), f.message());
	}

	// endregion

	// region Errors

	@Test
	void pcallCatchesOrdinaryErrors() {
		harness();
		Outcome o = h.attack("""
				local ok1, e1 = pcall(error, "boom")
				local ok2, e2 = pcall(error, { code = 7 })
				local ok3, e3 = pcall(function() local x = nil; return x.field end)
				return ok1, e1, ok2, e2.code, ok3, e3
				""");
		assertTrue(o.isDone(), o::toString);
		assertEquals("false", o.values().arg(1).toString());
		assertEquals("boom", o.values().arg(2).toString());
		assertEquals(7, o.values().arg(4).toInteger());
		assertTrue(o.values().arg(6).toString().startsWith("scripts/attack.lua:3:"), o.values().arg(6).toString());
		assertTrue(h.failures.isEmpty(), "caught errors are no failures");
	}

	@Test
	void failureNamesFileAndLine() {
		harness();
		ScriptPack p = h.pack("victim", """
				local util = require("util.check")
				function fail()
				  error("main went wrong")
				end
				function failDeep() util.boom() end
				""", "scripts/util/check.lua", """
				local M = {}
				function M.boom()
				  local t = nil
				  return t.missing
				end
				return M
				""");
		Failure f1 = h.assertScriptError(p.call("fail"));
		assertEquals("scripts/main.lua", f1.file());
		assertEquals(3, f1.line());
		assertTrue(f1.message().contains("main went wrong"));
		assertTrue(f1.stack().startsWith("stack traceback:"), f1.stack());
		Failure f2 = h.assertScriptError(p.call("failDeep"));
		assertEquals("scripts/util/check.lua", f2.file());
		assertEquals(4, f2.line());
		assertEquals("scripts/util/check.lua:4", f2.where());
	}

	@Test
	void fiveErrorsWithinTenSecondsStopThePack() {
		harness(Limits.DEFAULT, true);
		ScriptPack p = h.pack("victim", "function fail() error('again') end");
		for (int i = 0; i < 4; i++) {
			h.assertScriptError(p.call("fail"));
			h.fakeClock.advanceMillis(3_000);
		}
		// errors at 0, 3, 6, 9 s; the fifth at 12 s sees only 3, 6, 9, 12 in its window
		h.assertScriptError(p.call("fail"));
		Failure f = null;
		for (int i = 0; i < 2; i++) f = p.call("fail").failure();
		assertTrue(f != null && f.stopped(), () -> "the fifth error within 10 s stops the pack");
		assertEquals(Kind.ERROR, f.kind());
		assertTrue(f.message().contains("5 errors within 10 s"), f.message());
		assertEquals(ScriptPack.Status.STOPPED, p.status());
	}

	@Test
	void mainLuaErrorsStopThePackAtStart() {
		harness();
		ScriptPack p = h.engine.add("broken", PackFiles.of(java.util.Map.of(ModulePath.MAIN, "local x = \nfunction(")));
		Outcome o = p.start();
		assertEquals(Outcome.Status.FAILED, o.status());
		assertTrue(o.failure().stopped());
		assertEquals("scripts/main.lua", o.failure().file());
		assertEquals(ScriptPack.Status.STOPPED, p.status());

		ScriptPack loops = h.engine.add("loops", PackFiles.of(java.util.Map.of(ModulePath.MAIN, "while true do end")));
		h.assertStopped(loops.start(), Kind.CPU);

		ScriptPack empty = h.engine.add("empty", PackFiles.of(java.util.Map.of()));
		Outcome none = empty.start();
		assertEquals(Outcome.Status.FAILED, none.status());
		assertTrue(none.failure().message().contains("no scripts/main.lua"));
	}

	// endregion

	// region Strings, modules, log, os

	@Test
	void stringsUpToTheCapWork() {
		harness();
		Outcome o = h.attack("""
				local a = string.rep("x", 2^20)
				local b = string.rep("x", 2^19)
				b = b .. b
				local c = table.concat({ string.rep("y", 2^19), string.rep("y", 2^19) })
				return #a, #b, #c, a == b, #string.format("%s", a)
				""");
		assertTrue(o.isDone(), o::toString);
		for (int i = 1; i <= 3; i++) assertEquals(1 << 20, o.values().arg(i).toInteger());
		assertEquals("true", o.values().arg(4).toString());
		assertEquals(1 << 20, o.values().arg(5).toInteger());
	}

	@Test
	void oneByteOverTheCapIsABreach() {
		harness();
		h.assertStopped(h.attack("local a = string.rep('x', 2^20) return a .. 'y'"), Kind.MEMORY);
	}

	@Test
	void unpackAndSortWorkUpToTheirLimits() {
		harness();
		Outcome o = h.attack("""
				local t = {}
				for i = 1, 100000 do t[i] = i end
				local n = select("#", table.unpack(t, 1, 100000))
				local s = {}
				for i = 1, 20000 do s[i] = 20000 - i end
				table.sort(s)
				local words = { "pear", "apple", "fig" }
				table.sort(words)
				return n, s[1], s[20000], table.concat(words, ",")
				""");
		assertTrue(o.isDone(), o::toString);
		assertEquals(100000, o.values().arg(1).toInteger());
		assertEquals(0, o.values().arg(2).toInteger());
		assertEquals(19999, o.values().arg(3).toInteger());
		assertEquals("apple,fig,pear", o.values().arg(4).toString());
	}

	@Test
	void tableShiftsAndSortsOverTheirLimitsAreErrors() {
		harness(Limits.builder().moveMax(1000).sortMax(1000).concatMax(1000).unpackMax(1000).errorsToStop(100).build(), true);
		ScriptPack p = h.pack("victim", "t = {} for i = 1, 2000 do t[i] = i end");
		for (String call : new String[]{"table.insert(t, 1, 0)", "table.remove(t, 1)", "table.sort(t)", "table.concat(t)",
				"table.unpack(t)", "table.move(t, 1, 2000, 2)"}) {
			Outcome o = p.runChunk("scripts/check.lua", call);
			Failure f = h.assertScriptError(o);
			assertTrue(f.message().contains("limit"), f.message());
		}
		assertEquals("2001,2000", run(p, "table.insert(t, 2001) local n = #t table.remove(t) return n .. ',' .. #t"));
	}

	@Test
	void requireLoadsOwnModulesOnce() {
		harness();
		ScriptPack p = h.pack("modules", """
				loads = 0
				local a = require("util.math")
				local b = require("util.math")
				same = a == b
				answer = a.double(21)
				flag = require("noreturn")
				""", "scripts/util/math.lua", """
				loads = loads + 1
				return { double = function(x) return x * 2 end }
				""", "scripts/noreturn.lua", "local x = 1");
		assertEquals("1,true,42,true", run(p, "return loads .. ',' .. tostring(same) .. ',' .. answer .. ',' .. tostring(flag)"));
	}

	@Test
	void requireReportsLoopsMissingModulesAndSyntaxErrors() {
		harness();
		ScriptPack p = h.pack("modules", "", "scripts/a.lua", "require('b') return 1", "scripts/b.lua", "require('a') return 2",
				"scripts/bad.lua", "return {");
		assertTrue(run(p, "return select(2, pcall(require, 'a'))").contains("loop or previous error loading module 'a'"));
		assertTrue(run(p, "return select(2, pcall(require, 'missing'))").contains("not found"));
		assertTrue(run(p, "return select(2, pcall(require, 'bad'))").contains("error loading module 'bad'"));
	}

	@Test
	void printGoesToThePackLog() {
		harness();
		ScriptPack p = h.pack("printer", "print('hello', 1, nil, true) print() print(setmetatable({}, { __tostring = function() return 'custom' end }))");
		assertEquals(java.util.List.of("hello\t1\tnil\ttrue", "", "custom"), p.log());
		assertTrue(h.log.contains("printer: hello\t1\tnil\ttrue"));
	}

	@Test
	void printIsLimitedPerTick() {
		harness(Limits.builder().logLinesPerTick(3).logLineMax(10).build(), true);
		ScriptPack p = h.pack("printer", "for i = 1, 10 do print(string.rep('x', 50)) end");
		assertEquals(3, p.log().size());
		assertEquals("xxxxxxxxxx…", p.log().get(0));
		h.engine.tick();
		run(p, "print('next') return 1");
		assertTrue(p.log().contains("(7 more printed lines in one tick were left out)"), p.log()::toString);
		assertEquals("next", p.log().get(p.log().size() - 1));
	}

	@Test
	void osTimeAndDateWork() {
		harness();
		Outcome o = h.attack("""
				return os.time(), os.date("!%Y-%m-%d %H:%M:%S", 0), os.date("!*t", 86400).day,
				  os.date("!%c", 0), os.time({ year = 2026, month = 12, day = 2, hour = 0 }), os.date("%A %B %j"),
				  type(os.clock()), select(2, pcall(os.date, "%Q"))
				""");
		assertTrue(o.isDone(), o::toString);
		Varargs v = o.values();
		assertEquals(1_796_169_600L, (long) v.arg(1).toDouble());
		assertEquals("1970-01-01 00:00:00", v.arg(2).toString());
		assertEquals(2, v.arg(3).toInteger());
		assertEquals("Thu Jan  1 00:00:00 1970", v.arg(4).toString());
		assertEquals(1_796_169_600L, (long) v.arg(5).toDouble());
		assertEquals("Wednesday December 336", v.arg(6).toString());
		assertEquals("number", v.arg(7).toString());
		assertTrue(v.arg(8).toString().contains("invalid conversion specifier"), v.arg(8).toString());
	}

	// endregion

	// region Budgets with a fake clock

	@Test
	void instructionBudgetIsPerCall() {
		harness(Limits.DEFAULT, true); // a clock that stands still: only the instruction count can run out
		ScriptPack p = h.pack("counter", "function count(n) local x = 0 for i = 1, n do x = x + i end return x end");
		for (int i = 0; i < 20; i++) assertTrue(p.call("count", valueOf(100_000)).isDone(), "each call has its own budget");
		Failure f = h.assertStopped(p.call("count", valueOf(10_000_000)), Kind.CPU);
		assertTrue(f.message().contains("instructions"), f.message());
	}

	@Test
	void timeBudgetIsPerCall() {
		harness(Limits.DEFAULT, true);
		ScriptPack p = h.pack("slow", "function slow(ms) burn(ms) local x = 0 for i = 1, 1000 do x = x + i end return x end");
		for (int i = 0; i < 5; i++) assertTrue(p.call("slow", valueOf(40)).isDone(), "40 ms per call is fine");
		Failure f = h.assertStopped(p.call("slow", valueOf(60)), Kind.CPU);
		assertTrue(f.message().contains("50 ms"), f.message());
	}

	@Test
	void tickBudgetDefersWorkToTheNextTick() {
		harness(Limits.DEFAULT, true);
		ScriptPack p = h.pack("busy", "ran = {} function work(name) burn(1) ran[#ran + 1] = name end");
		LuaFunction work = (LuaFunction) p.globals().rawget("work");
		for (String name : new String[]{"t1", "t2", "t3"}) p.spawn(work, varargsOf(valueOf(name)));
		h.engine.tick();
		assertEquals("t1,t2", run(p, "return table.concat(ran, ',')"), "2 ms budget: two tasks of 1 ms");
		assertEquals(ScriptPack.Status.RUNNING, p.status(), "running over the tick budget doesn't stop a pack");
		h.engine.tick();
		assertEquals("t1,t2,t3", run(p, "return table.concat(ran, ',')"));
	}

	@Test
	void tickBudgetRotatesBetweenPacks() {
		harness(Limits.DEFAULT, true);
		ScriptPack a = h.pack("first", "ran = 0 function work() burn(1) ran = ran + 1 end");
		ScriptPack b = h.pack("second", "ran = 0 function work() burn(1) ran = ran + 1 end");
		for (ScriptPack p : new ScriptPack[]{a, b}) {
			LuaFunction work = (LuaFunction) p.globals().rawget("work");
			for (int i = 0; i < 4; i++) p.spawn(work, varargsOf());
		}
		h.engine.tick();
		h.engine.tick();
		int ranA = Integer.parseInt(run(a, "return tostring(ran)"));
		int ranB = Integer.parseInt(run(b, "return tostring(ran)"));
		assertTrue(ranA > 0 && ranB > 0, "both packs got time: " + ranA + "/" + ranB);
	}

	// endregion

	// region Heap watchdog

	@Test
	void heapWatchdogStopsEveryPack() {
		harness();
		ScriptPack other = h.pack("other", "");
		h.memory.max = 1_000;
		h.memory.collected(500);
		h.engine.tick();
		assertEquals(ScriptPack.Status.RUNNING, other.status());
		h.memory.collected(950);
		h.engine.tick();
		assertEquals(ScriptPack.Status.RUNNING, other.status(), "one reading isn't enough");
		h.engine.tick();
		assertEquals(ScriptPack.Status.RUNNING, other.status(), "the same reading again doesn't count");
		h.memory.collected(960);
		h.engine.tick();
		for (ScriptPack p : h.engine.packs()) {
			assertEquals(ScriptPack.Status.STOPPED, p.status(), p.id());
			assertEquals(Kind.WATCHDOG, p.stopReason().kind());
		}
		h.memory.collected(300);
		assertTrue(other.start().isDone(), "packs can start again");
		h.restartBystander();
		h.engine.tick();
		assertEquals(ScriptPack.Status.RUNNING, other.status());
	}

	@Test
	void heapWatchdogResetsAfterAGoodReading() {
		Harness.FakeMemory memory = new Harness.FakeMemory();
		HeapWatchdog dog = new HeapWatchdog(memory, Limits.DEFAULT);
		assertFalse(dog.check(), "no reading yet");
		memory.collected(950);
		assertFalse(dog.check());
		memory.collected(100);
		assertFalse(dog.check());
		memory.collected(950);
		assertFalse(dog.check());
		memory.collected(990);
		assertTrue(dog.check());
	}

	// endregion

	@Test
	void modulePathAcceptsOnlyPlainNames() {
		assertEquals("scripts/util/math.lua", ModulePath.parse("util.math").file());
		assertEquals("exports/api.lua", ModulePath.parse("other-pack:api").file());
		for (String bad : new String[]{"", "..", "../x", "a..b", ".a", "a.", "a/b", "a\\b", "/x", "C:x", "a b", "Pack:x", "a:b:c", "x:"}) {
			assertNull(ModulePath.parse(bad), bad);
		}
	}

	@Test
	void jvmMemorySourceReadsTheHeap() throws InterruptedException {
		JvmMemorySource source = JvmMemorySource.shared();
		assertTrue(source.max() > 0);
		long before = source.collections();
		System.gc();
		for (int i = 0; i < 50 && source.collections() == before; i++) Thread.sleep(20);
		assertTrue(source.collections() > before, "a collection was seen");
		assertTrue(source.usedAfterGc() > 0 && source.usedAfterGc() <= source.max());
	}
}
