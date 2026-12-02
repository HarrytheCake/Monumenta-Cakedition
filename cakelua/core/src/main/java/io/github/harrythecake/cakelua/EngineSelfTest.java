package io.github.harrythecake.cakelua;

import io.github.harrythecake.cakelua.sandbox.Failure;
import io.github.harrythecake.cakelua.sandbox.ModulePath;
import io.github.harrythecake.cakelua.sandbox.Outcome;
import io.github.harrythecake.cakelua.sandbox.PackFiles;
import io.github.harrythecake.cakelua.sandbox.ScriptEngine;
import io.github.harrythecake.cakelua.sandbox.ScriptPack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * A short check of the engine inside the real game (dev client, {@code -Dcakelua.selftest=engine}): the jar's
 * relocated, patched Cobalt loads under the game's class loader, the sandbox is in place, and the budget, the string
 * cap and waiting tasks work there too. The full suite is the unit tests; this proves the shipped jar wires them up.
 * Made-up script names only; nothing touches the game.
 */
public final class EngineSelfTest {
	private EngineSelfTest() {
	}

	/**
	 * @param pass  Whether every check passed.
	 * @param lines One line per check ("PASS …" / "FAIL …").
	 */
	public record Result(boolean pass, List<String> lines) {
	}

	public static Result run() {
		List<String> lines = new ArrayList<>();
		boolean[] ok = {true};
		try (ScriptEngine engine = ScriptEngine.builder().build()) {
			ScriptPack pack = engine.add("selftest", PackFiles.of(Map.of(ModulePath.MAIN, """
					done = false
					function later() wait(1) done = true end
					""")));
			check(lines, ok, "start", () -> pack.start().isDone() ? null : "main.lua did not run");
			check(lines, ok, "lua runs", () -> {
				Outcome o = pack.runChunk("scripts/selftest.lua", "return 6 * 7");
				return o.isDone() && o.first().toInteger() == 42 ? null : o.toString();
			});
			check(lines, ok, "sandbox", () -> {
				Outcome o = pack.runChunk("scripts/selftest.lua",
						"return io == nil and debug == nil and package == nil and string.dump == nil and os.execute == nil and load('\\27Lua') == nil");
				return o.isDone() && o.first().toBoolean() ? null : o.toString();
			});
			check(lines, ok, "wait", () -> {
				Outcome o = pack.call("later");
				if (o.status() != Outcome.Status.WAITING) return "not waiting: " + o;
				engine.tick();
				Outcome done = pack.runChunk("scripts/selftest.lua", "return done");
				return done.isDone() && done.first().toBoolean() ? null : "did not wake up: " + done;
			});
			check(lines, ok, "cpu budget", () -> expectStop(engine, "cpu", "while true do end", Failure.Kind.CPU));
			check(lines, ok, "string cap", () -> expectStop(engine, "strings", "local s = 'x' while true do s = s .. s end", Failure.Kind.MEMORY));
			check(lines, ok, "others unharmed", () -> {
				Outcome o = pack.runChunk("scripts/selftest.lua", "return ('abc'):upper()");
				return o.isDone() && o.first().toString().equals("ABC") ? null : o.toString();
			});
		} catch (Throwable t) {
			ok[0] = false;
			lines.add("FAIL engine: " + t);
		}
		return new Result(ok[0], List.copyOf(lines));
	}

	private static String expectStop(ScriptEngine engine, String id, String code, Failure.Kind kind) {
		ScriptPack p = engine.add(id, PackFiles.of(Map.of(ModulePath.MAIN, "")));
		if (!p.start().isDone()) return "did not start";
		long start = System.nanoTime();
		Outcome o = p.runChunk("scripts/selftest.lua", code);
		long ms = (System.nanoTime() - start) / 1_000_000;
		Failure f = o.failure();
		if (o.status() != Outcome.Status.FAILED || f == null || f.kind() != kind || !f.stopped()
				|| p.status() != ScriptPack.Status.STOPPED) {
			return "expected a " + kind + " stop, got " + o;
		}
		return ms > 2_000 ? "took " + ms + " ms" : null;
	}

	private static void check(List<String> lines, boolean[] ok, String name, Supplier<String> body) {
		String problem;
		try {
			problem = body.get();
		} catch (RuntimeException e) {
			problem = e.toString();
		}
		if (problem == null) {
			lines.add("PASS " + name);
		} else {
			ok[0] = false;
			lines.add("FAIL " + name + ": " + problem);
		}
	}
}
