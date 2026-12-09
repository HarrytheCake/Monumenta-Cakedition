# CakeLua: progress notes (hand-over)

Written so another agent can take over from the files alone. The full reference is [`AGENTS.md`](AGENTS.md); the design is `../docs/cakelua-design.md` (local), sandbox ADR 0016, fair play ADR 0017.

- **M0 (engine): done 2026-12-03**, committed `65317ad` (`cakelua/` is whitelisted). Notes kept below.
- **M1 (script packs): done 2026-12-03** on the author's go (S1-S4 below). Nothing pushed, ever; commits path-limited (`git commit -- cakelua`).
- **M2 (client API + strict/open modes): built 2026-12-08** on the author's go (via Discord): S1+S2 `0ec68c3`, S3 `db75759`, S4 in the commit after it. 143 core tests + client self-test 42 checks PASS (Fabric 1.20.4). Needs the author's game test (on Monumenta: strict mode, keys, the demo menu; in single player: open mode). Decisions to look at below.

## M2: author's answers (2026-12-08, "all yes" to the 9 recommendations)

1. Game API under `client.*` (`client.player`, `client.world`, `client.hud`, `client.draw3d`, `client.screen`, `client.sound`, `client.particles`, `client.chat`, `client.title`, `client.keys`, `client.send`); plain helpers as globals (`json`, `text`, `vec`, `time`, `i18n`, `events`). `world.*` stays free for the later world side.
2. Drawing is retained ("set up once, it stays"): HUD and 3D elements with handles (`h:set{}`, `h:remove()`); no Lua runs per frame. (So there is no `frame` event.)
3. Keys declared in `cakelua.json5` (`keys: [{id, name, default}]`, permission `keys`), registered at game start in vanilla Controls (category = pack name); a pack added later gets its keys after a restart.
4. Pack commands: `/<packid> ...` only when no server command (or other client command) has that name; `/cakelua run <pack> ...` always works.
5. Images from the pack's own `assets/` (HUD, screens) in M2; the pack's own sounds in M3 (CakeCinematic audio); M2 plays the game's sounds (incl. resource packs).
6. Per-pack memory count: estimate every ~2 s; over 64 MB stops only that pack; shown in the pack list.
7. Strict: entities in line of sight only, invisible ones hidden unless glowing, player names readable, block reads only for visible blocks.
8. Script text: colours, styles, hover; no click actions.
9. Dev mode: `/cakelua dev on|off`; packs reload on file save; `/cakelua eval <pack> <lua>` only in your own world (open mode).
Also: limits get tuned on the author's low-tier PC later with a bench pack (not blocking).

## M2 decisions (taken while building; **author 2026-12-09: per-tick limits "yes for now", one-press rule in open mode, LAN guest strict, terminal input as handler calls: all kept**)

- The one-press send rule holds in open mode too (ADR 0012 binds CakeLua everywhere; the world side can relax it later).
- `client.player`/`client.world` stay tables; their functions return nil without a world (`client.inWorld()`), instead of the design's "player and world are nil".
- Press events (`key`, `command`) and screen presses (button `onPress`, input `onSubmit`) run at once; every other event is a task at the next tick. A send is allowed only inside a press, once, not after a `wait`.
- Per-tick allowances per pack: 1024 block reads, 16 entity lists, 16 sounds, 64 particle calls, 8 messages (toast/chat.show/title). Entity radius: 64 strict, 128 open. Strict block reads within 64 blocks.
- Memory count: rough JVM sizes (tables, entries, strings, closures, prototypes, task stacks), walked 20 000 values per tick across packs, a pack's walk starts every 40 ticks. `Limits.packMemoryMax` = 64 MiB.
- Strict line of sight: blocks by a ray to the centre or any corner (128 new checks per tick, answers kept 5 ticks); entities by a ray to eyes, centre or feet. A block you can see only a sliver of counts as visible.
- `/<pack>` is registered for every pack found at join and hidden (Brigadier `requires`) while the pack has no `command` handler or the server's command list has that name. The server list is what this player may use: on a server where you can't use `/list`, a pack called `list` takes `/list` (a server command you can't use fails anyway); when the server later sends it (op), the server wins again.
- Open mode = this client runs the world (single player, also when opened to LAN for others). A LAN guest is strict.
- Chat lines from `client.chat.show` carry an orange tag ("From a CakeLua script pack" on hover), so a pack can't pass a line off as the server's.
- Script titles/action bar don't come back as `title`/`actionbar` events (a pack echoing them would loop).
- Keys of a pack added while the game runs appear after a restart (Minecraft reads key bindings once).
- Dev mode reload checks folder packs every second (newest file time); zips and mod packs aren't watched. `eval` tries the text as an expression first.
- S5 terminal: CC's look (51 × 19, 6 × 9 cells, CC's 16 colours and values, `blit` hex digits, both spellings) so CC programs port with few changes, but **no `os.pullEvent`**: input comes as handler calls (`onKey`/`onChar`/…), and a terminal lives only while its screen is open (closing it drops the grid; the example redraws a fresh one). Key names are words (`"enter"`, `"left"`, `"a"`), not CC's numeric `keys.*` codes. Handlers run at once in typing order, under one call's budget each; code typed into the example shell runs the same way, so an endless loop trips the CPU limit and stops the pack (⟳ restarts it). Enter (not its key repeat) and clicks are presses: the shell can send one chat line per Enter only if a pack declares `send` (the example doesn't).

## M2 slices

- [x] **S1+S2 core** (2026-12-08; `ClientApiTest` 13 + all 144 core tests PASS): `game/` (GameEvent, GameView + NONE, Mode, TextData, Props, HudElement, WorldElement, PackScreen, PackClient, ImagePath, ItemIds), `packs/` HelperLibraries (json, text, vec, time, i18n), ClientLibraries (`client`), KeyDef + manifest `keys`, PackEvents game events, PackManager (ticks, timers, `fire`, `press`, screen callbacks, send gate, `runningClients`), `sandbox/MemoryCounter` + Limits (packMemoryMax, memoryEveryTicks, memoryStepValues); ApiDocs + generated `api/`.
- [x] **S3 Fabric 1.20.4** (`db75759`): GameView on Minecraft (line-of-sight with a few-tick cache, mode from the integrated server), HUD + world renderers, PackScreen as a Minecraft screen, keys at init, `/<pack>` + `/cakelua run`, chat/title/actionbar/join/leave/world_change/screen/death/respawn events, images from pack assets, dev mode + `/cakelua eval`, pack list shows memory.
- [x] **S6** (added 2026-12-08, author: "unleash further, within run the emulator in Java"): `riscv` library, a RV32IM CPU in Java (`Rv32`, `RiscvLibrary`), see AGENTS. 156 core tests, client self-test 53 checks (a machine runs in the game) PASS. Decision to flag: this is the first library that does real work in Java for scripts (ADR 0016 bans Java *access*, not Java-written libraries); its CPU time is bounded by `run`'s slice and the call's time limit, its memory by a 16 MiB cap per pack; no permission because it reaches nothing. The shipped limits were **not** raised.
- [x] **S5** (added 2026-12-08, author: "as extra M2 slice, and try make one"): `terminal` widget + `screen:term(id)` (CC's term functions, `client.screen.colors`), keys/chars/paste/click/scroll to the script at once (Enter and clicks are presses), `examples/terminal` (Lua shell). Also fixed: pack screens were darkened twice (panel now drawn in `renderBackground`), bench's setting id `memoryMb` → `memory_mb` (`80bda33`; the pack failed to load) + a test that every example pack runs. 150 core tests, client self-test 49 checks PASS; screenshot looked at (palette colours, scrolled grid, input line). Then (author: `/terminal` didn't work on Monumenta; the server answered "Unknown command"): the self-test now turns the pack on after joining and sends `/terminal` the way chat does (works), and CakeLua says in chat once when the server's command list has a running pack's name (use `/cakelua run <pack>`); Lua 5.2 (not 5.3) noted in README, AGENTS and API.md. Client self-test 52 checks PASS. **Open (author 2026-12-09: "will try"):** the author's next try on Monumenta shows whether the server's list has `terminal` (the hint appears) or something else is wrong (no hint, still unknown).
- [x] **S4**: `examples/demo` (client API tour) + `examples/bench` (load sliders for tuning limits), `-Dcakelua.selftest=client` (`ClientSelfTest`, 42 checks PASS; how to run in `AGENTS.md`; screenshots looked at: HUD line + health bar, yellow box on the looked-at block, demo menu, sent line in chat), world lines drawn like vanilla's outline (lines shader with normals; the first try with debug lines showed only the corners), `/<pack>` via `requires` (Fabric builds client commands once per join, before the server's list), docs (AGENTS, CLAUDE.md), jar in the test instance.

## Author's answers to the M0 questions (2026-12-03)

1. Limits stay for now (1 M instructions + 50 ms per call; 100 k sort/unpack); tuned in M2 on the low-tier PC.
2. The 50 ms time limit per call stays.
3. The per-tick budget only delays work, never stops a pack.
4. No per-pack memory total in M0; M2 adds a per-pack memory count so only the pack at fault stops.
5. The generated icon stays as a placeholder.

## M1 plan (design milestone table: loader, manifest, permissions, dependencies, storage, settings, errors, pack list screen, `/cakelua`, annotation + reference generator, example pack; test = unit + self-test)

Slices, each committed when its tests pass:

- [x] **S1 core loading** (done 2026-12-03; `ManifestTest` 7 + `DiscoveryTest` 8 PASS): `json/` (JSON5 reader copied from CakeConfighub, same author, + depth/size caps), `packs/Manifest` (+ parser, errors with file:line), `Version`/`VersionRange`, `PathPackFiles` (folder, `.zip` via zipfs, mod jars; paths checked, no symlinks out, size caps), `PackDiscovery` (`<game>/cakelua/packs/` + mod jars' `cakelua/packs/<id>/`; never resource packs), `LoadOrder` (dependencies, versions, cycles), `PackConfig` (`config/cakelua/config.json5`).
- [x] **S2 core running** (done 2026-12-03; `PackManagerTest` 7 PASS, all 125 core tests PASS): `PackManager` (discover → order → engine; reload all / one; on/off), export resolver (`require("pack:module")` only for declared `requires.packs`), permissions (declared set; undeclared calls fail), pack events (`events.on/off/emit`, `pack:name` only, data copied), `storage` (global + server, ~1 MB, JSON in `<game>/cakelua/storage/`), `settings` (switch/slider/choice/text, `config/cakelua/settings/<pack>.json`), pack lang (`assets/lang/<code>.json`), `logs/cakelua.log`. Example pack `examples/hello/` loaded by a unit test.
- [x] **S3 API docs** (done 2026-12-03; `ApiDocsTest` 3 PASS): `api/ApiDocs` model of every global/library → generated `api/cakelua.lua` (LuaLS `---@meta`) + `api/API.md`; `./gradlew :core:generateApi`; a test checks the docs match the real globals and the files are current.
- [x] **S4 Fabric 1.20.4** (done 2026-12-03; `LangTest` 2 PASS, packs self-test 30 checks PASS, engine self-test PASS): start packs at client start, tick, flush storage, close; `/cakelua`, `/cakelua reload [pack]`, `/cakelua help`; pack list screen (on/off, ⟳, ⚙, permissions with ⚠ on `send`, cost, errors), permission screen once on turn-on, settings screen, error screen, toasts; Mod Menu; lang en_us/zh_cn/zh_tw; self-test `-Dcakelua.selftest=packs`.

## M1 status

- S1 done: `json/`, `packs/{Permission, Version, VersionRange, SettingDef, Manifest, ManifestParser, ManifestException, PackPaths, PathPackFiles, ZipPackFiles, Reason, PackDiscovery, LoadOrder, PackConfig}`. 
- S2 done: `lib/{LuaData, PackStorage, PackSettings, PackLang}`, `packs/{PackManager, PackLibraries, PackEvents, CakeLuaLog}`, `examples/hello/` (tests read it through `-Dcakelua.examples`). 
- S3 done: `api/ApiDocs` → `cakelua/api/cakelua.lua` + `cakelua/api/API.md` (`./gradlew :core:generateApi`); `ApiDocsTest` checks globals and every library member against a running pack and that the files are current.
- S4 done: core `CommandHelp` + lang en_us/zh_cn/zh_tw (68 keys) + `LangTest`; `1.20.4/common/client/` (`CakeLuaClient`, `CakeLuaCommand`, `PackListScreen`, `PermissionScreen`, `PackSettingsScreen`, `PackDetailsScreen`); Fabric `CakeLuaFabric` (Host, lifecycle, command), `ModMenuIntegration`, `PacksSelfTest` (`-Dcakelua.selftest=packs`, how to run in `AGENTS.md`). Screenshots looked at: list, permission, settings, details all readable at GUI scale 2; the toast covers the centred title of a screen while it shows (vanilla toast placement, left alone).
- All core tests PASS (130); `./gradlew build` PASS.

## M1 decisions (flag to the author)

- **Which packs start on:** a pack in a mod's jar, or listed by the modpack in `config/cakelua/defaults.json5` (`startOn: [...]`, a pack-owned file), starts on. A pack the player drops into `<game>/cakelua/packs/` starts **off**, so its permissions are shown before it runs. A pack the player turned on whose update asks for more permissions stays off until they allow them.
- **Duplicate ids:** the first found wins (mod jars by mod id, then the packs folder by file name); the others are listed with the reason.
- **Zips are read whole into memory** (caps: 1 MiB per file, 16 MiB in all, 4 096 entries), so the game never locks the file; a zip with one top folder holding the manifest uses that folder as the root.
- **Pack events are queued and delivered at the next tick** as one task per listener (`fn(data, fromPack)`), inside the tick budget; names must be `<pack>:<event>`, a pack emits only under its own id; limits 256 listeners per pack, 64 emits per pack per tick, 1 024 queued, 64 KiB data. Game events (`tick`, keys, …) are M2.
- **Storage:** values are plain data (nil, booleans, finite numbers, strings, tables with all-string keys or exactly 1..n), read raw (no metamethod runs), depth 32, 100 k values; keys 1–128 characters; the 1 MiB counts `storage.global` plus the `storage.server` in use (each server's file on its own); saved every 30 s, on reload and at close; a broken file is left alone and the pack starts empty. `storage.server` errors when no server or world is loaded (`storage.server.available()`).
- **Settings files** hold only changed values; hand edits are checked against the manifest (out-of-range sliders clamped, unknown choices → default).
- **M1 globals:** `cakelua` (`api`, `version`, `pack`, `hasPermission`), `settings`, `storage`, `events`. Lua error texts made in Java stay ASCII (Cobalt's `LuaError(String)` keeps only Latin-1).
- **Not in M1 (left for later):** dev mode (reload on save, `/cakelua eval`) and the scripts' `i18n` library (Q17, M2); a pack's own lang files are used by the pack list only.
- **Version ranges:** `*`, `>=`, `>`, `<=`, `<`, `=`/bare, `^`, `~`, space = and. Unknown manifest keys are warnings, not errors.

## Questions for the author

**Author's answer 2026-12-03: all five kept as built** (Q20–Q24 in the coordinator's list).

Each was decided the safe way so M1 could finish; say if one should change.

1. **Dropped-in packs start off** (the permission screen comes first); packs in a mod's jar and packs the modpack lists in `config/cakelua/defaults.json5` start on. OK?
2. **CakeLua now needs Fabric API** (client command, tick and start/stop events). The pack ships it; CakeConfighub-style "works without it" would cost a second code path. OK to require it?
3. **The example pack `examples/hello/` is not in the jar** (a pack in the jar would start on for every player). It stays in the repo for authors and the tests. OK?
4. **Settings are read live** (`settings.get` returns the current value each call); the settings screen says some packs read a value only when they start, so press Start again. OK, or should a change restart the pack by itself?
5. **The pack list shows time per tick only**; memory per pack comes with M2's per-pack memory count (your answer 4).

# M0 notes (done 2026-12-03)

Build and test commands are in `AGENTS.md`. Tests at M0: `HostilePackTest` (66), `NormalBehaviourTest` (29), `SandboxEnvironmentTest` (7), `EngineSelfTestTest` (1) = 103 PASS; dev-client engine self-test PASS.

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

Nothing half-done. M1 started 2026-12-03 (top of this file).

- **Dev-client self-test PASS** (Fabric 1.20.4, 2026-12-03): `python tools/multiloader/smoke.py cakelua 1.20.4 fabric "--jvm=-Dcakelua.selftest=engine" "--done=cakelua self-test done"` (lock dir taken and released): banner + 7 checks PASS, 0 error lines.
- Full `./gradlew build` PASS (2026-12-03); jar checked: `META-INF/cakelua/licenses/{cobalt-LICENSE, cobalt-LICENSE.doubles, cobalt-PATCHES.md}`, `LICENSE_cakelua`, `NOTICE_cakelua`, icon, relocated Cobalt with the patched classes (LengthLimit referenced from LuaString, Buffer, StringLib, StringPacker's buffer), nothing under `org/squiddev/`, Java 17 bytecode.

## Decisions taken in M0 (all accepted by the author 2026-12-03, see the top)

- **Budget per call = instructions (1 M) AND wall time (50 ms).** Start-up gets 10 M / 500 ms. The design names only an instruction budget; time is added because library calls run no instructions.
- **The ~2 ms per-tick budget defers work; it doesn't stop packs.** Due tasks left over wait for the next tick, and the next tick starts with the first pack not reached. Stopping on the tick budget would punish whichever pack ran last.
- **`bit32` is included** (standard Lua 5.2, harmless). `math.mod` (5.1 alias of `fmod`) is left in: harmless.
- **Lua 5.1 leftovers are removed:** `setfenv`, `getfenv`, `loadstring`, the global `unpack`, `table.getn/maxn/foreach/foreachi`, `string.gfind`. Also `table.create` (a memory bomb). `collectgarbage` was never in Cobalt's base library.
- **No per-pack memory total.** Cobalt has no accounting, so the net is the string cap plus the global heap watchdog. The watchdog trips on 2 GC readings in a row ≥ 90 %, and an OOM inside a call is a MEMORY breach. A pack can still fill the heap with many tables of small strings within its budget per call; only the watchdog (all packs stop) catches that.
- **Size guards are ordinary (catchable) Lua errors, not breaches:** unpack 100 k, sort 100 k, move/insert/remove 1 M, concat 1 M, pattern depth 200 ("pattern too complex", like C Lua), coroutines alive 1 000, waiting tasks 1 000. Only the string cap, CPU, OOM and the watchdog stop a pack.
- **`table.sort` falls back to a Lua comparator** when comparing strings natively would be slow (long strings), so the budget can stop it.
- **`os.clock()`** is seconds since the engine started (monotonic), not process CPU time.
- **The Cobalt copy is relocated**, so it can never collide with CC: Tweaked's Cobalt.

