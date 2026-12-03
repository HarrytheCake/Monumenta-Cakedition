# CakeLua: agent reference

Client-only mod (`cakelua`, package `io.github.harrythecake.cakelua`), **Apache-2.0** (keep `NOTICE`; changed files say so), started 2026-12-02 from the grilling in `../docs/cakelua-design.md` (Q1–Q40; local). Sandbox: ADR 0016; fair play: ADR 0017 (both in `../docs/adr/`, local). Terms: [`GLOSSARY.md`](GLOSSARY.md). Cake multiloader kit layout, **only Fabric 1.20.4** (`core/` + `1.20.4/common` + `1.20.4/fabric`), plus `cobalt/` (the patched Lua VM). Hand-over notes while a milestone is open: [`PROGRESS.md`](PROGRESS.md).

**Milestones** (design doc): **M0 engine = this code** (unit tests only); M1 script packs (loader, manifest, permissions, storage, settings, pack list, `/cakelua`, annotations, example pack); M2 client API + strict/open modes; M3 CakeCinematic; M4 bridges. Each starts only on the author's go.

## Layout

```
cobalt/          Cobalt 0.9.10 (cc.tweaked:cobalt, MIT): the release jar + 4 patched upstream files + LengthLimit (new),
                 relocated to io.github.harrythecake.cakelua.shadow.cobalt → build/libs/cobalt-relocated.jar.
                 PATCHES.md = upstream commit, SHA-256s, patches 1–7, how to update.
core/  main:     CakeLua (ids, banner), EngineSelfTest (in-game check), sandbox/:
                   ScriptEngine (all packs, tick budget, heap watchdog, budget watchdog thread; builder)
                   ScriptPack (one Lua state; tasks = coroutines; budgets, breaches, failures, log, cost)
                   SafeLibraries (the environment + Lua PRELUDE with the size guards), OsLibrary (time/clock/date)
                   Limits, Failure, Outcome, PackFiles, ModulePath, Clock, MemorySource/JvmMemorySource, HeapWatchdog,
                   Interrupter, LogSink; seams for later: ExportResolver (M1 pack:module), LibraryInstaller (M2 API)
       resources: assets/cakelua/icon.png (placeholder, generated 2026-12-03: crescent moon + cake slice)
       test:     sandbox/{Harness, HostilePackTest, NormalBehaviourTest, SandboxEnvironmentTest}, EngineSelfTestTest
1.20.4/common/   (empty: nothing Minecraft-side in M0)
1.20.4/fabric/   CakeLuaFabric (client entrypoint: logs the banner; -Dcakelua.selftest=engine), fabric.mod.json;
                 build.gradle embeds cobalt-relocated.jar into the mod jar
licenses/        cobalt-LICENSE (MIT), cobalt-LICENSE.doubles (BSD-3) → jar META-INF/cakelua/licenses/
LICENSE, NOTICE  → jar LICENSE_cakelua, NOTICE_cakelua
```

## How the engine works (M0)

- **One `ScriptPack` = one Cobalt `LuaState`**, built fresh by `start()` (also after a stop). `SafeLibraries.install` builds the globals (exact list: `SafeLibraries.GLOBALS`, also written out in `SandboxEnvironmentTest`), then the Lua `PRELUDE` (chunk name `[cakelua]`) wraps the library functions that need guards; it captures every library function in locals first, so a script replacing a global can't change the guards.
- **Every entry is a task:** its own `LuaThread`, run with `LuaThread.run`. `wait(n)` / `waitUntil(fn)` yield the task (only the task itself, not a coroutine the script made); `ScriptEngine.tick()` resumes due tasks. Scripts can't `coroutine.resume` a task.
- **Budgets:** a debug count hook every 128 instructions checks the call's instruction count (1 M; start-up 10 M) and its deadline (50 ms; start-up 500 ms). `Interrupter` (one daemon thread per engine) raises the state's interrupt flag when the deadline passes inside a library call. Tick budget 2 ms for all packs: leftover tasks wait, the next tick starts with the first pack not reached; the tick budget never stops a pack.
- **A breach can't be caught:** the pack records it and interrupts the state; the interrupt handler answers SUSPEND (Cobalt unwinds every pcall/coroutine), or, inside pattern matching where it can't suspend, throws once and re-raises the flag. The state is dropped; the pack is `STOPPED` until `start()`.
- **Memory:** the string cap (`LengthLimit`, 1 MiB, in the patched Cobalt: `..`, `Buffer` (concat/format/gsub/…), `string.rep`, `string.pack`) tells `ScriptPack.onStringCap` (a breach for the pack running on this thread) before throwing, so nothing is allocated. An `OutOfMemoryError` inside a call is a MEMORY breach. `HeapWatchdog`: 2 readings in a row (after different GCs) ≥ 90 % of the heap stop every pack (WATCHDOG).
- **CPU inside library code** (no instructions run there) is guarded by size limits that are ordinary, catchable Lua errors: unpack/sort 100 k, move/insert/remove/concat 1 M, pattern depth 200 ("pattern too complex", C Lua's matchdepth), 1 000 live coroutines, 1 000 waiting tasks, `load` reader chunks ≤ 1 MiB. `table.sort` falls back to a Lua comparator for long strings (stoppable). Plain `string.find` uses KMP (patch 7).
- **Failures** (`Failure`: pack, kind ERROR/CPU/MEMORY/WATCHDOG, message, file, line, stack, stopped). File/line come from the message's `file:line:` prefix, else the first script frame of the traceback (not `[C]` or `[cakelua]`), else the task's own file (a tail call such as `return string.find(…)` leaves no frame; the line is then -1). The host never calls a script's `__tostring` (error objects are described by type). Script errors: 5 within 10 s stop the pack; an error while starting stops it.
- **`print`** goes to the pack's log (`ScriptPack.log()`, last 256 lines, and the engine's `LogSink`), 200 lines per tick, 4 096 chars per line.
- **`os`**: `os.time`/`os.date` from the engine's wall clock + zone (C `strftime` subset), `os.clock` = seconds since the engine started (monotonic).

## Build and test

- `JAVA_HOME="C:/Program Files/Java/jdk-25.0.4" ./gradlew build` → `build/libs/cakelua-0.1.0.jar` (= `cakelua-fabric-1.20.4-0.1.0.jar`). `./gradlew :core:test` = the engine tests only (~20 s). Results: `core/build/test-results/test/*.xml` (every failure the harness sees is printed as `[failure] …` in the XML's system-out).
- **Unit** (`core/src/test`): `HostilePackTest` (the hostile-pack suite: escapes, string-metatable tricks, string-cap bombs through every builder, endless loops in pcall/xpcall/coroutines/comparators/readers, backtracking patterns, recursion through metamethods and library callbacks, deep nesting in source, `__gc`, long-string compares, coroutine bombs, stopped packs), `NormalBehaviourTest` (waits, errors and locations, modules, print, os, budgets on a fake clock, heap watchdog), `SandboxEnvironmentTest` (exact globals and library contents), `EngineSelfTestTest`. Every test also checks a **bystander** pack keeps its own state.
- **The harness runs on a fake clock** (stands still unless a script calls `burn(ms)`), so only instruction counts stop work and a slow or cold JVM can't make tests flaky; attacks only wall time can stop use `Harness.realClock()`.
- **Mutation check** (2026-12-03): each guard was broken in a scratch copy and the suite re-run; all killed except two equivalent ones (table in `PROGRESS.md`). Redo it when the guards change.
- **Dev-client self-test** (Fabric 1.20.4; the lock dir `F:/cake-worktrees/.devclient.lock` first): `python tools/multiloader/smoke.py cakelua 1.20.4 fabric "--jvm=-Dcakelua.selftest=engine" "--done=cakelua self-test done"` (from the main repo root). Checks the relocated Cobalt under the game's class loader: Lua runs, sandbox, wait + tick, CPU stop, string-cap stop, other packs unharmed. **PASS 2026-12-03.**
- **The built jar** must contain `META-INF/cakelua/licenses/{cobalt-LICENSE, cobalt-LICENSE.doubles, cobalt-PATCHES.md}`, `LICENSE_cakelua`, `NOTICE_cakelua`, `io/github/harrythecake/cakelua/shadow/cobalt/**`, and nothing under `org/squiddev/` (CI checks this).

## Rules for changes

- Never patch Cobalt files that its build transforms (`@AutoUnwind`: `TableLib`, `OperationHelper`, the compiler); guard from `SafeLibraries` instead. Every patched line carries `// CakeLua:`; update `PATCHES.md`.
- A new global or library function = add it to `SafeLibraries.GLOBALS` **and** the written-out list in `SandboxEnvironmentTest`, plus a hostile test if it can allocate or loop inside Java.
- No setting may raise a limit (ADR 0016). Script packs are never loaded from server resource packs.
- Scripts never get the network, files outside their pack + storage, Java or reflection (Q4, Q10c).

## Status

M0 done 2026-12-03, committed `65317ad` (`cakelua/` whitelisted). The author accepted the M0 decisions 2026-12-03: limits stay (1 M instructions + 50 ms per call, 100 k sort/unpack; tuned in M2 on the low-tier PC), the tick budget only delays, a per-pack memory count comes in M2, the icon stays a placeholder. **M1 (script packs) in progress since 2026-12-03:** see `PROGRESS.md`. No repo/mirror (`HarrytheCake/CakeLua` only when the author says), not in the pack (joins with the first easter eggs, Q22).
