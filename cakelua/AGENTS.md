# CakeLua: agent reference

Client-only mod (`cakelua`, package `io.github.harrythecake.cakelua`), **Apache-2.0** (keep `NOTICE`; changed files say so), started 2026-12-02 from the grilling in `../docs/cakelua-design.md` (Q1–Q40; local). Sandbox: ADR 0016; fair play: ADR 0017 (both in `../docs/adr/`, local). Terms: [`GLOSSARY.md`](GLOSSARY.md). Cake multiloader kit layout, **only Fabric 1.20.4** (`core/` + `1.20.4/common` + `1.20.4/fabric`), plus `cobalt/` (the patched Lua VM). Hand-over notes while a milestone is open: [`PROGRESS.md`](PROGRESS.md).

**Milestones** (design doc): **M0 engine** and **M1 script packs** (loader, manifest, permissions, storage, settings, pack list, `/cakelua`, annotations, example pack) = this code; M2 client API + strict/open modes; M3 CakeCinematic; M4 bridges. Each starts only on the author's go.

## Layout

```
cobalt/          Cobalt 0.9.10 (cc.tweaked:cobalt, MIT): the release jar + 4 patched upstream files + LengthLimit (new),
                 relocated to io.github.harrythecake.cakelua.shadow.cobalt → build/libs/cobalt-relocated.jar.
                 PATCHES.md = upstream commit, SHA-256s, patches 1–7, how to update.
core/  main:     CakeLua (ids, banner, API_VERSION = 1), CommandHelp (/cakelua lines, ADR 0015), EngineSelfTest, sandbox/:
                   ScriptEngine (all packs, tick budget, heap watchdog, budget watchdog thread; builder)
                   ScriptPack (one Lua state; tasks = coroutines; budgets, breaches, failures, log, cost)
                   SafeLibraries (the environment + Lua PRELUDE with the size guards), OsLibrary (time/clock/date)
                   Limits, Failure, Outcome, PackFiles, ModulePath, Clock, MemorySource/JvmMemorySource, HeapWatchdog,
                   Interrupter, LogSink; seams: ExportResolver (pack:module), LibraryInstaller (libraries per pack)
                 json/: Json5 reader (copied from CakeConfighub, + depth cap), JValue
                 packs/: Manifest + ManifestParser (cakelua.json5), Version/VersionRange, SettingDef, Permission,
                   PackPaths, PathPackFiles/ZipPackFiles, PackDiscovery, LoadOrder, PackConfig, Reason,
                   PackManager (Host seam; Entry + State), PackLibraries (M1 globals), PackEvents, CakeLuaLog
                 lib/: LuaData (Lua <-> plain data, JSON), PackStorage, PackSettings, PackLang
                 api/: ApiDocs (model of every global -> ../api/cakelua.lua + ../api/API.md; :core:generateApi)
       resources: assets/cakelua/icon.png (placeholder), assets/cakelua/lang/{en_us,zh_cn,zh_tw}.json
       test:     sandbox/{Harness, HostilePackTest, NormalBehaviourTest, SandboxEnvironmentTest}, EngineSelfTestTest,
                 packs/{ManifestTest, DiscoveryTest, PackManagerTest, ApiDocsTest}, LangTest
1.20.4/common/   client/: CakeLuaClient (the one PackManager, toasts, shared texts), CakeLuaCommand (/cakelua),
                 PackListScreen, PermissionScreen, PackSettingsScreen, PackDetailsScreen
1.20.4/fabric/   CakeLuaFabric (entrypoint: Host, start/tick/close, command; -Dcakelua.selftest=engine|packs),
                 PacksSelfTest, ModMenuIntegration; fabric.mod.json (needs Fabric API);
                 build.gradle embeds cobalt-relocated.jar into the mod jar
api/             generated: cakelua.lua (LuaLS ---@meta), API.md (reference). Never edit by hand.
examples/hello/  the example script pack (settings, storage, wait, exports, pack events, lang); not in the jar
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

## Script packs (M1)

- **Discovery** (`PackDiscovery`): mod jars' `cakelua/packs/<id>/` first (by mod id), then `<game>/cakelua/packs/` (folders and `.zip`, by name). **Never resource packs.** Same id twice: the first wins, the rest are listed as `duplicate`. Zips are read whole into memory (1 MiB per file, 16 MiB, 4 096 entries; one top folder is stripped). Paths: `PackPaths` safe segments only; no symlinks or junctions out.
- **Manifest** (`cakelua.json5`, at most 64 KiB): `id`, `name`, `version`, `authors`, `description`, `api` (at most `CakeLua.API_VERSION`), `requires: { mods: {id: range}, packs: {id: range} }`, `permissions` (`send` with a warning, `chat.read`, `storage`, `camera`, `screens`, `keys`), `settings` (switch/slider/choice/text). Errors name file:line; unknown keys are warnings (shown behind the details button).
- **On/off** (`PackConfig`, `config/cakelua/config.json5`: `enabled`, `disabled`, `allowed` permissions): mod packs and packs listed in the pack-owned `config/cakelua/defaults.json5` (`startOn`) start on; dropped-in packs start off. Turning on a pack with permissions goes through `PermissionScreen`; an update asking for more gives `NEEDS_PERMISSION` until allowed.
- **Running** (`PackManager`): `load()` = save storage, stop all, discover, order (`LoadOrder`: required mods/packs, versions, cycles; else `BLOCKED` with a `Reason`), one `ScriptEngine` with every running pack. `restart(id)`, `setOn(id, on)` (saves the config, then `load()`), `tick()` (pack events, engine tick, storage every 600 ticks, log every 20), `close()`. States: OFF, BROKEN, BLOCKED, NEEDS_PERMISSION, RUNNING, STOPPED.
- **M1 globals** (`PackLibraries`; full list in `api/API.md`): `cakelua` (`api`, `version`, `pack`, `hasPermission`), `settings` (`get`, `all`), `storage` (`global`, `server`; needs `storage`), `events` (`on`, `off`, `emit`; names `pack:event`, a pack emits only under its own id; delivered next tick, one task per listener, data copied). `require("pack:module")` only from `exports/` of a pack in `requires.packs` that is running. Lua error texts made in Java must be ASCII (Cobalt's `LuaError(String)` keeps only Latin-1).
- **Files:** `config/cakelua/settings/<pack>.json` (changed values only), `<game>/cakelua/storage/<pack>/global.json` + `server/<world_... | server_...>.json` (1 MiB in use, atomic writes), `logs/cakelua.log` (every failure, note and print; 8 MiB cap).
- **Game side** (`1.20.4/common/client`): packs start on `CLIENT_STARTED`, tick at `END_CLIENT_TICK`, save + stop on `CLIENT_STOPPING`. Server key: `world_<save folder>` in single player, `server_<address>` on a server, none in menus. Failures: one `SystemToast` per pack per 10 s (stops always show). `/cakelua` opens the list on the next tick; `reload`, `reload <pack>` (suggests ids), `help`. Mod Menu's Configure = the list. M2 adds the client API (next section).
- **Lang:** `core/src/main/resources/assets/cakelua/lang/` (en_us, zh_cn, zh_tw, same keys; `LangTest` checks keys, `%s` counts and that en_us reasons match `Reason.english()`).

## Client API (M2)

The author's nine answers (2026-12-08, "all yes") are in `PROGRESS.md`; the full reference is `api/API.md` (generated from `ApiDocs`).
- **Globals:** `client.*` (game) plus helpers `json`, `text`, `vec`, `time`, `i18n` (`HelperLibraries`, `ClientLibraries`; `PackLibraries.allGlobals()`). Core never imports Minecraft: everything goes through `game/GameView` (Fabric: `client/McGameView`; tests: `FakeGame`). Reads return fresh plain data.
- **Modes (ADR 0017):** `McGameView.modeNow()` = OPEN when this client runs the world (single player, also opened to LAN), else STRICT. Strict: blocks only within 64 and in line of sight (`Sight`: ray to the centre or a corner, answers kept 5 ticks, 128 new checks per tick), entities within 64 and in line of sight (eyes, centre or feet), invisible ones only when glowing; world drawings always depth-tested (`throughWalls` only in open mode).
- **Retained drawing:** `client.hud` (text/rect/bar/image/item, 9 anchors, 256 per pack) and `client.draw3d` (box/line/text, 512 per pack, ≤ 256 blocks away) are set up once and changed through handles; `HudRenderer` (Fabric `HudRenderCallback`, hidden with F1/F3) and `WorldDraw` (`WorldRenderEvents.LAST`) draw them without calling Lua. Images: the pack's own `assets/…png` (`PackImages`, ≤ 1024 px a side, ≤ 4 MiB).
- **Send gate (ADR 0012):** `client.send.chat/command` need `send` and work only inside a press (key handler, command handler, a screen button's onPress, an input's onSubmit; not after a `wait`), one per press. Chat lines from `client.chat.show` carry an orange "from a CakeLua script pack" tag.
- **Allowances per pack per tick:** 1024 block reads, 16 entity lists, 16 sounds, 64 particle calls, 8 messages (toast/chat/title/actionbar). Text: no click events, ≤ 256 nodes, depth 8, 32 768 chars.
- **Screens** (`screens`): `client.screen.open{…}` → `LuaScreen` (label/button/image/item/input, never pauses); typing = onChange task, Esc = onClose task.
- **Keys** (`keys`): `keys: [{id, name, default}]` in the manifest (≤ 16); `PackKeys.registerAll` registers them at client init from the packs found then (a pack added later needs a restart); names `cakelua.key.<pack>.<id>` / category `cakelua.category.<pack>`, made readable by `ClientLanguageMixin` (pack lang `key.<id>`, else the manifest name). Each click = a `key` press.
- **Commands:** `/cakelua run <pack> [words]` (press: `command` event with words + raw text); `/<pack>` for running packs with a `command` handler, registered with Fabric's command tree only when neither the server nor another client command has that name (re-checked on every command list). `/cakelua dev on|off` (`config/cakelua/dev.json5`): folder packs restart when a file changes (checked every second); `/cakelua eval <pack> <lua>` only in dev mode and open mode (`ScriptPack.eval`: expression first, then statements).
- **Game events** (`GameEvent`): tick, key/command (presses), join, leave, world_change, screen_open/close, death (`ClientPacketListenerMixin`), respawn; chat/title/actionbar need `chat.read` (Fabric message events + `GuiMixin`; scripts' own titles are skipped). Data is built only when a running pack listens.
- **Memory:** `MemoryCounter` walks each pack's globals/tasks every 40 ticks (20 000 values per tick, rough sizes); over 64 MiB stops that pack (MEMORY). The pack list shows ms per tick and MB.
- **Examples:** `examples/demo` (client API tour: HUD line, box on the looked-at block, menu with an input that sends on Enter, chat/title events, key + `/demo`) and `examples/bench` (sliders for math, HUD elements, boxes, block reads, entity lists, memory: for tuning limits, not for players).

## Build and test

- `JAVA_HOME="C:/Program Files/Java/jdk-25.0.4" ./gradlew build` → `build/libs/cakelua-0.1.0.jar` (= `cakelua-fabric-1.20.4-0.1.0.jar`). `./gradlew :core:test` = the core tests only (~30 s). After changing `ApiDocs` or `PackLibraries`: `./gradlew :core:generateApi` (`ApiDocsTest` fails while `api/` is stale). Results: `core/build/test-results/test/*.xml` (every failure the harness sees is printed as `[failure] …` in the XML's system-out).
- **Unit** (`core/src/test`): `HostilePackTest` (the hostile-pack suite: escapes, string-metatable tricks, string-cap bombs through every builder, endless loops in pcall/xpcall/coroutines/comparators/readers, backtracking patterns, recursion through metamethods and library callbacks, deep nesting in source, `__gc`, long-string compares, coroutine bombs, stopped packs), `NormalBehaviourTest` (waits, errors and locations, modules, print, os, budgets on a fake clock, heap watchdog), `SandboxEnvironmentTest` (exact globals and library contents), `EngineSelfTestTest`; M1: `ManifestTest`, `DiscoveryTest`, `PackManagerTest` (runs `examples/hello`), `ApiDocsTest`, `LangTest`; M2: `ClientApiTest` (client API on `FakeGame`: modes, allowances, handles, screens, the send gate, keys, memory count, helpers). Every test also checks a **bystander** pack keeps its own state.
- **The harness runs on a fake clock** (stands still unless a script calls `burn(ms)`), so only instruction counts stop work and a slow or cold JVM can't make tests flaky; attacks only wall time can stop use `Harness.realClock()`.
- **Mutation check** (2026-12-03): each guard was broken in a scratch copy and the suite re-run; all killed except two equivalent ones (table in `PROGRESS.md`). Redo it when the guards change.
- **Dev-client self-test** (Fabric 1.20.4; the lock dir `F:/cake-worktrees/.devclient.lock` first): `python tools/multiloader/smoke.py cakelua 1.20.4 fabric "--jvm=-Dcakelua.selftest=engine" "--done=cakelua self-test done"` (from the main repo root). Checks the relocated Cobalt under the game's class loader: Lua runs, sandbox, wait + tick, CPU stop, string-cap stop, other packs unharmed. **PASS 2026-12-03.**
- **Packs self-test** (M1, in a world): `python tools/multiloader/smoke.py cakelua 1.20.4 fabric --world=docs/multiloader/smoke-world "--jvm=-Dcakelua.selftest=packs" "--done=cakelua packs self-test done"`. `PacksSelfTest` copies `examples/hello` + four test packs into `run/cakelua/packs/`, then checks states, `/cakelua` + help, the four screens (screenshots `run/screenshots/cakelua-packs-<n>.png`), the permission flow, the settings file, `reload hello`, storage global + per world, pack events, `reload`, the toast; then removes the test packs. **30 checks PASS 2026-12-03.**
- **Client self-test** (M2, in a world): `python tools/multiloader/smoke.py cakelua 1.20.4 fabric --world=docs/multiloader/smoke-world "--jvm=-Dcakelua.selftest=client" "--done=cakelua client self-test done"`. `ClientSelfTest` copies `examples/demo`, `st-client` (key F7) and `list` (a server command every player has), builds a scene at y 200 (floor, wall at x 5, four pigs: visible, behind the wall, invisible, invisible + glowing), and checks keys in Controls + names, strict vs open reads (`McGameView.forced`), the send gate on a real key press, `/cakelua run`, `/demo` vs `/list`, the demo menu (typing, Enter sends, onClose), chat/title/death/respawn/screen events, dev mode + eval + reload on save, the memory count; screenshots `run/screenshots/cakelua-client-<n>.png`; then removes the test packs.
- **The built jar** must contain `META-INF/cakelua/licenses/{cobalt-LICENSE, cobalt-LICENSE.doubles, cobalt-PATCHES.md}`, `LICENSE_cakelua`, `NOTICE_cakelua`, `io/github/harrythecake/cakelua/shadow/cobalt/**`, and nothing under `org/squiddev/` (CI checks this).

## Rules for changes

- Never patch Cobalt files that its build transforms (`@AutoUnwind`: `TableLib`, `OperationHelper`, the compiler); guard from `SafeLibraries` instead. Every patched line carries `// CakeLua:`; update `PATCHES.md`.
- A new global or library function = add it to `SafeLibraries.GLOBALS` **and** the written-out list in `SandboxEnvironmentTest`, plus a hostile test if it can allocate or loop inside Java.
- No setting may raise a limit (ADR 0016). Script packs are never loaded from server resource packs.
- Scripts never get the network, files outside their pack + storage, Java or reflection (Q4, Q10c).

## Status

M0 done 2026-12-03 (`65317ad`); the author accepted its decisions (limits stay until M2's tuning on the low-tier PC, the tick budget only delays, a per-pack memory count comes in M2, the icon stays a placeholder). **M1 done 2026-12-03** (S1 `8900b46`, S2 `111a3df`, S3 `7347752`, S4 the Fabric side): its decisions and open questions are in `PROGRESS.md`. Needs the author's look in game (pack list, permissions, settings, details). No repo/mirror (`HarrytheCake/CakeLua` only when the author says), not in the pack (joins with the first easter eggs, Q22). **M2 built 2026-12-08** (client API + strict/open modes; `0ec68c3`, `db75759` + S4): 143 core tests and the client self-test (42 checks) PASS on Fabric 1.20.4; decisions in `PROGRESS.md`. Needs the author's game test (Monumenta = strict, single player = open; `examples/demo`). Next: M3 (CakeCinematic / camera) on the author's go; tuning limits with `examples/bench` on the low-tier PC.
