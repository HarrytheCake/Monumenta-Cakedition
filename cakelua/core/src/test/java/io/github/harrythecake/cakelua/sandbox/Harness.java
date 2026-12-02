package io.github.harrythecake.cakelua.sandbox;

import io.github.harrythecake.cakelua.shadow.cobalt.Constants;
import io.github.harrythecake.cakelua.shadow.cobalt.function.RegisteredFunction;

import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A script engine for tests, with a bystander pack that must stay healthy whatever the other packs do, and two test
 * functions installed into every pack: {@code burn(ms)} moves the fake clock on, {@code oom()} throws an
 * {@link OutOfMemoryError} like a failed allocation would.
 */
final class Harness implements AutoCloseable {
	static final String BYSTANDER_MAIN = """
			counter = 0
			function bump() counter = counter + 1 return counter, ("abc"):upper(), type(table.insert) end
			""";

	final FakeClock fakeClock = new FakeClock();
	final FakeMemory memory = new FakeMemory();
	final List<Failure> failures = new ArrayList<>();
	final List<String> log = new ArrayList<>();
	final ScriptEngine engine;
	final ScriptPack bystander;
	private int bumps;

	/**
	 * The default limits on the fake clock, which stands still unless a script calls {@code burn}: only the
	 * instruction count can run out, so a slow or cold JVM can't turn a test's work into a time breach. Tests about
	 * wall time (the budget watchdog thread stopping a library call) use {@link #realClock()}.
	 */
	Harness() {
		this(Limits.DEFAULT, true);
	}

	/** The default limits on the real clock (the 50 ms per call is real time). */
	static Harness realClock() {
		return new Harness(Limits.DEFAULT, false);
	}

	/**
	 * @param fake Use the fake clock (budgets by time are then driven by {@code burn}); else the real one.
	 */
	Harness(Limits limits, boolean fake) {
		engine = ScriptEngine.builder()
				.limits(limits)
				.clock(fake ? fakeClock : Clock.SYSTEM)
				.memory(memory)
				.epochSeconds(() -> 1_796_169_600L) // 2026-12-02 00:00:00 UTC
				.zone(ZoneOffset.UTC)
				.logSink((pack, line) -> log.add(pack + ": " + line))
				.failureListener(f -> {
					failures.add(f);
					System.out.println("[failure] " + f);
				})
				.install((pack, state, g) -> {
					g.rawset("burn", RegisteredFunction.of("burn", (s, ms) -> {
						fakeClock.advance(ms.checkLong() * 1_000_000L);
						return Constants.NIL;
					}).create());
					g.rawset("oom", RegisteredFunction.of("oom", s -> {
						throw new OutOfMemoryError("test: a failed allocation");
					}).create());
				})
				.build();
		bystander = engine.add("bystander", PackFiles.of(Map.of(ModulePath.MAIN, BYSTANDER_MAIN)));
		assertTrue(bystander.start().isDone(), "the bystander pack starts");
		assertBystanderHealthy();
	}

	/** A started pack: {@code files} alternates paths and sources; main.lua defaults to empty. */
	ScriptPack pack(String id, String main, String... files) {
		Map<String, String> map = new HashMap<>();
		map.put(ModulePath.MAIN, main);
		for (int i = 0; i + 1 < files.length; i += 2) map.put(files[i], files[i + 1]);
		ScriptPack pack = engine.add(id, PackFiles.of(map));
		Outcome start = pack.start();
		assertTrue(start.status() == Outcome.Status.DONE || start.status() == Outcome.Status.WAITING, () -> "start: " + start);
		return pack;
	}

	/** Run code in a fresh pack named "victim" under one call's budget. */
	Outcome attack(String code) {
		ScriptPack victim = engine.pack("victim") != null ? engine.pack("victim") : pack("victim", "");
		return victim.runChunk("scripts/attack.lua", code);
	}

	ScriptPack victim() {
		return engine.pack("victim");
	}

	/** The pack stopped with this kind of failure, refuses calls, and the bystander still runs. */
	Failure assertStopped(Outcome outcome, Failure.Kind kind) {
		assertEquals(Outcome.Status.FAILED, outcome.status(), () -> "outcome: " + outcome);
		Failure f = outcome.failure();
		assertNotNull(f);
		assertEquals(kind, f.kind(), () -> "failure: " + f);
		assertTrue(f.stopped(), () -> "stopped: " + f);
		ScriptPack victim = engine.pack(f.packId());
		assertNotNull(victim);
		assertEquals(ScriptPack.Status.STOPPED, victim.status());
		assertEquals(Outcome.Status.REFUSED, victim.runChunk("scripts/again.lua", "return 1").status(), "a stopped pack refuses calls");
		assertBystanderHealthy();
		return f;
	}

	/** A script error that didn't stop the pack; the pack still answers. */
	Failure assertScriptError(Outcome outcome) {
		assertEquals(Outcome.Status.FAILED, outcome.status(), () -> "outcome: " + outcome);
		Failure f = outcome.failure();
		assertNotNull(f);
		assertEquals(Failure.Kind.ERROR, f.kind(), () -> "failure: " + f);
		assertTrue(!f.stopped(), () -> "not stopped: " + f);
		ScriptPack pack = engine.pack(f.packId());
		assertNotNull(pack);
		assertEquals(ScriptPack.Status.RUNNING, pack.status());
		assertEquals(2, pack.runChunk("scripts/again.lua", "return 1 + 1").first().toInteger(), "the pack still runs");
		assertBystanderHealthy();
		return f;
	}

	/** Start the bystander again (after the heap watchdog stopped it): its counter starts from scratch. */
	void restartBystander() {
		assertTrue(bystander.start().isDone());
		bumps = 0;
	}

	void assertBystanderHealthy() {
		Outcome o = bystander.call("bump");
		assertTrue(o.isDone(), () -> "bystander: " + o);
		bumps++;
		assertEquals(bumps, o.values().arg(1).toInteger(), "the bystander's state is its own");
		assertEquals("ABC", o.values().arg(2).toString(), "the bystander's string library is untouched");
		assertEquals("function", o.values().arg(3).toString(), "the bystander's table library is untouched");
	}

	@Override
	public void close() {
		engine.close();
	}

	static final class FakeClock implements Clock {
		private final AtomicLong now = new AtomicLong(1_000_000_000L);

		@Override
		public long nanoTime() {
			return now.get();
		}

		void advance(long nanos) {
			now.addAndGet(nanos);
		}

		void advanceMillis(long millis) {
			advance(millis * 1_000_000L);
		}
	}

	static final class FakeMemory implements MemorySource {
		volatile long used = -1;
		volatile long collections;
		volatile long max = 1_000;

		/** A garbage collection finished with this much in use. */
		void collected(long usedAfter) {
			used = usedAfter;
			collections++;
		}

		@Override
		public long usedAfterGc() {
			return used;
		}

		@Override
		public long collections() {
			return collections;
		}

		@Override
		public long max() {
			return max;
		}
	}
}
