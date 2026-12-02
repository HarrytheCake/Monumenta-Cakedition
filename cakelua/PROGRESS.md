# CakeLua M0: progress notes (hand-over)

Started 2026-12-02 by the first M0 agent; taken over 2026-12-03 by a second agent after a usage limit. Written so another agent can take over from the files alone. Local only: `cakelua/` is **uncommitted and not on the root `.gitignore` whitelist** (leave it so until the author says). Nothing was pushed. The full reference is [`AGENTS.md`](AGENTS.md).

M0 scope (from the author's go, design `docs/cakelua-design.md` milestone M0, ADR 0016): engine only. That covers Cobalt bundled and patched, the sandbox, the CPU budget, the memory guard, failure reports and the hostile-pack suite. Tests are unit only (plus a short dev-client check that the jar loads). Not in M0: the script-pack loader, manifest and UI (M1), and the client API (M2).

## Build and test (exact commands)

```
cd cakelua
JAVA_HOME="C:/Program Files/Java/jdk-25.0.4" ./gradlew build          # everything: cobalt, core tests, common, fabric jar
JAVA_HOME="C:/Program Files/Java/jdk-25.0.4" ./gradlew :core:test      # the engine tests only (~20 s)
JAVA_HOME="C:/Program Files/Java/jdk-25.0.4" ./gradlew :cobalt:shadowJar   # the patched, relocated Cobalt only
```
Test results: `core/build/test-results/test/*.xml` (the harness prints every failure it sees as `[failure] …` in system-out).

## Done

- **Kit skeleton, licences, Cobalt 0.9.10 patched + relocated, core engine**: see `AGENTS.md` and `cobalt/PATCHES.md`.
- **Tests:** `HostilePackTest` (66), `NormalBehaviourTest` (29), `SandboxEnvironmentTest` (7), `EngineSelfTestTest` (1) = **103, all PASS** (2026-12-03; the 100 before the 3 new hostile tests passed 3 runs in a row).
- **Second agent, 2026-12-03:**
  - **Checked the suite isn't vacuous:** read every logged failure (kind, file, line, message all as intended), then a **mutation check** (scratch copy; `mutate.py` in that session's scratchpad): each guard broken one at a time, suite re-run. Results below.
  - **Flaky timing fixed:** the first mutation round showed tests failing under unrelated mutations (`finishedCoroutinesDoNotCount`, `unpackAndSortWorkUpToTheirLimits`, `hugeGsubIsRefused`): real work under the real 50 ms budget on a cold JVM. The harness now uses the **fake clock by default** (only instruction counts can run out); the 3 attacks only wall time can stop (backtracking patterns ×2, long-string sort) use `Harness.realClock()`.
  - **Environment test no longer circular:** `globalsAreExactlyTheSafeList` compares against a written-out list (it compared against `SafeLibraries.GLOBALS` itself); new `osAndMathHoldExactlyTheseNames`.
  - **Failure location after a tail call:** `return string.find(…)` / `return table.unpack(…)` left no script frame, so failures said "at ?". They now name the task's own file (line -1). Tests assert it (`hugeUnpackIsAnError`, `backtrackingPatternIsStoppedByTime`).
  - **Fabric module:** `CakeLuaFabric` (banner; `-Dcakelua.selftest=engine` runs `core/EngineSelfTest`: Lua runs, sandbox, wait + tick, CPU stop, string-cap stop, others unharmed), `fabric.mod.json`, `icon.png` (placeholder, generated).
  - `NOTICE`, `.github/workflows/build.yml` (CakeMonu's shape + a jar-content check), `AGENTS.md`, `README.md`.

## Mutation check (2026-12-03, round 2, fake-clock harness)

Each guard broken alone in a scratch copy, suite re-run; "killed" = tests failed for the right reason (messages read).

| Mutation | Killed by |
|---|---|
| keep `string.dump` | stringDumpIsGone, stringLibraryIsExactlyTheSafeList, EngineSelfTestTest |
| keep `setfenv`/`getfenv`/`loadstring` | fiveOneLeftovers…, globalsAreExactlyTheSafeList |
| no string-metatable decoy | stringMetatableIsProtected, packsCannotPoisonEachOther |
| no `os` replacement | 7 tests (os, globals, self-test) |
| string cap not a breach (`onStringCap` no-op) | 16 tests (every memory attack) |
| no instruction count | instructionBudgetIsPerCall (run filtered: endless loops would hang) |
| `Interrupter` never fires | both backtracking-pattern tests (time out) |
| interrupt handler only ever SUSPENDs | both backtracking-pattern tests (time out) |
| no pattern-depth check | tooDeepPattern… (StackOverflowError became an internal error) |
| scripts may resume tasks | scriptsCannotResumeTasks |
| no coroutine cap | wrappedCoroutineBombIsAnError |
| no unpack / move guard | hugeUnpack…, hugeMove…, tableShiftsAndSorts…, poisonedGlobals… |
| no 5-errors stop | fiveErrorsWithinTenSecondsStopThePack |
| heap watchdog never trips | both heap-watchdog tests |
| OOM treated as an internal error | both OOM tests |
| no cap in `..` / `Buffer` / `string.rep` (Cobalt patches 2, 3, 5) | 6 / 3 / 4 tests |
| `wait` allowed in a script's coroutine | waitInsideAScriptsOwnCoroutineIsAnError |
| host calls an error object's `__tostring` | hostNeverRunsAnErrorObjectsTostring |
| no task-file fallback | hugeUnpack…, backtrackingPatternIsStoppedByTime |
| no `load` reader cap | loadReaderBombIsRefused |
| **survived:** `load` passes the script's mode through | equivalent: Cobalt has no binary loader, so it refuses binary chunks itself; our check only gives the clearer message (defence in depth) |
| **survived:** no long-string `table.sort` fallback | equivalent for the tested attack: Cobalt's own sort was stopped in time anyway (why not checked; probably its comparisons see the interrupt flag). Fallback kept as defence in depth |

Round 1 (old real-clock harness) also showed tests failing under unrelated mutations: that was the timing flakiness fixed above.

**Extra attacks probed** (then kept as tests where useful): deep nesting in source (parens, tables, blocks, functions, `..` chains) is refused by Cobalt's parser ("more than 200 syntax levels", new test); `__gc` finalizers never run (new test); comparing 1 MiB strings in a loop stops on time (new test); `string.byte`/`utf8.codepoint` over 1 MiB, `string.unpack` with a 1 MiB format, `string.format('%q')` of a big string, gsub with a table, long-string table keys: all stop on the budget or the cap within ~80 ms. Suite now **103 tests** (HostilePackTest 66).

## Status: M0 done (2026-12-03)

Nothing half-done. Next = M1, only on the author's go (and the decisions below).

- **Dev-client self-test PASS** (Fabric 1.20.4, 2026-12-03): `python tools/multiloader/smoke.py cakelua 1.20.4 fabric "--jvm=-Dcakelua.selftest=engine" "--done=cakelua self-test done"` (lock dir taken and released): banner + 7 checks PASS, 0 error lines.
- Full `./gradlew build` PASS (2026-12-03); jar checked: `META-INF/cakelua/licenses/{cobalt-LICENSE, cobalt-LICENSE.doubles, cobalt-PATCHES.md}`, `LICENSE_cakelua`, `NOTICE_cakelua`, icon, relocated Cobalt with the patched classes (LengthLimit referenced from LuaString, Buffer, StringLib, StringPacker's buffer), nothing under `org/squiddev/`, Java 17 bytecode.

## Decisions taken in M0 (flag to the author)

- **Budget per call = instructions (1 M) AND wall time (50 ms).** Start-up gets 10 M / 500 ms. The design names only an instruction budget; time is added because library calls run no instructions.
- **The ~2 ms per-tick budget defers work; it doesn't stop packs.** Due tasks left over wait for the next tick, and the next tick starts with the first pack not reached. Stopping on the tick budget would punish whichever pack ran last.
- **`bit32` is included** (standard Lua 5.2, harmless). `math.mod` (5.1 alias of `fmod`) is left in: harmless.
- **Lua 5.1 leftovers are removed:** `setfenv`, `getfenv`, `loadstring`, the global `unpack`, `table.getn/maxn/foreach/foreachi`, `string.gfind`. Also `table.create` (a memory bomb). `collectgarbage` was never in Cobalt's base library.
- **No per-pack memory total.** Cobalt has no accounting, so the net is the string cap plus the global heap watchdog. The watchdog trips on 2 GC readings in a row ≥ 90 %, and an OOM inside a call is a MEMORY breach. A pack can still fill the heap with many tables of small strings within its budget per call; only the watchdog (all packs stop) catches that.
- **Size guards are ordinary (catchable) Lua errors, not breaches:** unpack 100 k, sort 100 k, move/insert/remove 1 M, concat 1 M, pattern depth 200 ("pattern too complex", like C Lua), coroutines alive 1 000, waiting tasks 1 000. Only the string cap, CPU, OOM and the watchdog stop a pack.
- **`table.sort` falls back to a Lua comparator** when comparing strings natively would be slow (long strings), so the budget can stop it.
- **`os.clock()`** is seconds since the engine started (monotonic), not process CPU time.
- **The Cobalt copy is relocated**, so it can never collide with CC: Tweaked's Cobalt.

## Open questions for the author

- Are the limit values right (50 ms per call, 1 M instructions, 100 k sort/unpack)? They're for a low-tier PC.
- Heap watchdog: 2 readings ≥ 90 % after GC. With G1, a young GC's reading still counts old garbage. This needs a check in the game (M2) on the low-tier bench instance.
- The icon is a generated placeholder (moon + cake slice).
