# Shared settings (CakeConfighub 0.2.0): progress notes

Branch `cakeconfighub-shared` (worktree `F:/cake-worktrees/cakeconfighub-shared`). Never push, never merge into `main`.
Design: the main folder's `docs/cakeconfighub-shared-settings-design.md`, ADR 0018 (amends 0011, 0014), `GLOSSARY.md`.
Reference for everything built: `AGENTS.md` "Shared settings". This file is for whoever takes over; delete it when 0.2.0 is merged.

## Status (2026-12-03)

| Milestone | State |
|---|---|
| **S1 core** | **Done** (`4fbb1d1`), 66 core tests PASS (41 old + 25 shared) |
| **S2 Fabric 1.20.4** | **Built** (`c7a6604` + the commit after it): key bindings, start/pull/exit syncs, page, commands, lang, self-test `shared`. Full six-target build OK. **Dev-client self-tests all PASS** (shared A/B, modes 1, world, commands, list) |
| **S3** | **Done 2026-12-03** (author's go 2026-12-03): Forge in the kit + Forge 1.20.1, Fabric 1.20.1, Fabric 1.21.11 (nine targets build, 70 core tests PASS); shared settings on every version; early hook on all loaders; exit sync on Forge/NeoForge; native modifiers; held values (CakeCloud's clamp bug). **Dev-client self-tests PASS**: Forge 1.20.1, NeoForge 1.21.1, both cross-version directions, Fabric 1.20.4 regression. See "S3 work log" and "Self-test results" |
| S4, S5 | not started (S5 now includes zh_cn/zh_tw for the sync log, `status` and summaries) |

## S3 work log (2026-12-03)

- `35a6f96`: kit Forge (`cake-forge.gradle`, ModDevGradle `legacyforge`; `cake-common` in MCP vanilla mode for 1.20.1), `versions/1.20.1.properties`; cakeconfighub `1.20.1/{common,fabric,forge}`; core `EarlyStart` (Fabric preLaunch → else common `OptionsMixin` before options.txt is read (before mod construction on Forge/NeoForge, checked in each version's Minecraft constructor) → else first-tick fallback `EarlyStart.late`); NeoForge 1.20.4 `GameShuttingDownEvent` exit sync; NeoForge/Forge platforms read `LoadingModList` before `ModList` exists; NeoForge 26.1.2 now finds mod-jar asset folders; vanilla maps per version + `VanillaMapsTest` (68 core tests PASS). Seven targets build.

- **CakeCloud's clamp bug** (two-PC test, 2026-12-03: GUI scale 3 from the profile was clamped to 2 in a small window and put back as this instance's change, overwriting 3 everywhere): fixed. `InstanceState.Base.held` = the value the game turned an applied value into here; `SyncEngine.noteHeld` marks it once the game has the value (first tick after the start run: options.txt saved with its old time kept, then `SharedSettings.afterGameLoaded`; after a live apply: `reloadVanilla` saves options.txt after `Options.load()`, `SharedSettings.sync` re-reads). A held value is no change of this instance's (never pushed, Pull/exit leave it); new mode `START` (the start run) tries the profile's value again each start; a newer profile value still arrives; a real change (another value) still goes in. Sync log line `held …`. Limit: a mod (not vanilla) that clamps in memory without rewriting its file is only seen when it saves. Tests `SyncEngineTest.aValueTheGameChangedOnApplyIsHeldNotPutIn`, `aHeldValueYieldsToANewerProfileValueAndSurvivesTheStateFile` (70 core tests PASS).
  Commit `1c7687e`.
- `9661c30`: shared settings on 1.21.1 (Fabric + NeoForge): the page, the syncs, `/cakeconfighub sync|status`, NeoForge exit sync (`GameShuttingDownEvent`); 1.21.1 common is now a copy of 1.20.4's shared code.
- `de2b68d`: shared settings on 26.1.2 (Fabric + NeoForge; `GuiGraphicsExtractor`, ARGB colours, 26.1 widgets, `resizeGui`); the self-test files are written by the start run on every loader. No `CommandSelfTest` on 26.1.2 (no Fabric client command API there).
- `9c3f46f`: Fabric 1.21.11 target (from 26.1.2's code with `GuiGraphics` names, `KeyBindingHelper`, `resizeDisplay`); vanilla maps for 1.21.11; new 1.21.11+ preferences `invertXMouse`, `rotateWithMinecart`, `saveChatDrafts`, `vignette`. **All nine targets build.**
- `031ee98`: native key modifiers on Forge/NeoForge (`KeyModifier`, one at most) through `SharedKeyAccess.useNativeModifiers`; Amecs stays the Fabric path. The shared self-test's misfit key is now Ctrl+Shift+left click (two modifiers fit nowhere without Amecs).
- the last S3 commit ("cakeconfighub S3 done"): found by the first Forge runs: Forge `mods.toml` `mandatory = true` (FML 47 refused `type = "required"`); Forge `pack.mcmeta` (else "Missing metadata in pack mod:cakeconfighub", no lang); the early hook moved from an INVOKE injection in the `Options` constructor to the **head of `Options.load()`** (Forge 1.20.1's Mixin 0.8.5 allows only RETURN in constructors: "Found @Inject targetting a constructor"; the first `load()` call is still the constructor's, before mod construction); 1.20.1 self-tests close vanilla's accessibility screen (shown on a fresh options.txt). CI checks the nine jars. Docs (AGENTS.md, kit README), self-test results.

### Kit changes outside `cakeconfighub/` (on this branch, `tools/multiloader/`)

- `kit/versions/1.20.1.properties` (new): Minecraft 1.20.1, Java 17, Fabric Loader 0.18.6, Fabric API 0.92.6+1.20.1, Mod Menu 7.2.2, Forge 1.20.1-47.4.10, `mcp_version`, `forge_*` ranges.
- `kit/buildSrc/src/main/groovy/cake-forge.gradle` (new): ModDevGradle `legacyforge`, run `client`, `reobfJar` → `<mod_id>-forge-<mc>-<v>.jar`, mixin refmap/manifest/annotation processor when `cake_mixins` is set.
- `cake-common.gradle`: `legacyForge { mcpVersion }` when a version has no `neo_form_version` (1.20.1).
- `kit/settings.gradle` + `kit/build.gradle`: part `forge` (included and shipped; jar task `remapJar ?: reobfJar ?: jar`).
- `apply_kit.py`: part `forge`. `smoke.py`: usage line names `forge`. `README.md`: Forge, 1.20.1, mods.toml `mandatory`.
- Checked: CakeFixes (a ported mod, scratch copy with the new kit applied) still configures and builds 1.20.4. Other mods get the new kit only when someone runs `apply_kit.py` on them after the merge.

## Commits on this branch

- `4fbb1d1` S1 core: profiles, folder storage, sync rule, API 2.
- `4e41d23` notes + the `minecraft-shared` share map.
- `c7a6604` S2: `SharedKeyAccess` (Amecs by reflection), `SharedSettingsClient` (first tick after loading, Pull now, exit, join, restore, live reloads), `SharedSettingsScreen` (4 tabs), `SharedCommands` (`/cakeconfighub sync|status`), hub button, Fabric hooks (preLaunch, CLIENT_STOPPING), map-level `device` (+ `sodium.json5`), `CommandHelp.SHARED_LINES` / `withShared()`, 83 lang keys × 3, `SharedSelfTest`.
- `0834d1e` API `cakeFolder()` / `profileStorage()`, AGENTS.md shared section, these notes.
- `90ad5ee` CakeCloud requests: `folderStorage()`, `Profile.replaceWith`, no-op updates don't write.
- the commit after it: page fixes from the screenshots, self-test results.

## Tests

- Core unit tests (`./gradlew :core:test -Pcake.versions=1.20.4`): 66, 0 failed. New since S1: `MapSettingsTest.mapLevelDeviceMakesEveryOptionDeviceOnlyUnlessTheOptionSaysOtherwise`, `ProfileTest.replaceWithCopiesEverythingButTheName`, `FolderStorageTest.anUpdateThatChangesNothingDoesNotWrite`; `CommandHelpTest` covers the shared lines and their translations.
- Full `./gradlew build` (six targets + unit tests): OK 2026-12-03 (after the last change too).

### Self-test results

- **2026-12-03, S3 (`smoke.py` verdict + every check line; lock taken; scratch `sharedDir`, never `%APPDATA%/.cake`): all PASS.**
  - Forge 1.20.1: mode `1` 7/7 (pack defaults through the early hook: log `CakeConfighub early start: options (before options.txt is read)`), shared A 12/12, shared B 17/17.
  - NeoForge 1.21.1: mode `1` 7/7 (with both hook versions), shared A 12/12, shared B 17/17.
  - **Cross-version two-run test**: A on Forge 1.20.1 → B on NeoForge 1.21.1 (12/12, 17/17: J + FOV 95 arrived live, Ctrl+Shift+click and sensitivity 5 kept out, `requestPull`, status, Turn off, Restore), and back: A on NeoForge 1.21.1 → B on Forge 1.20.1 (12/12, 17/17).
  - Fabric 1.20.4 regression on the final code: mode `1` 7/7, shared A 12/12, B 17/17 (start run from `preLaunch`).
  - Not run in a client: Fabric 1.20.1, Fabric 1.21.1, Fabric 1.21.11, NeoForge 1.20.4, Fabric/NeoForge 26.1.2 (build + unit tests). Modes world/commands/list were not rerun on 1.20.4 (their code didn't change).

- **2026-12-03, first run (build `90ad5ee`): shared A all PASS (12 checks), shared B all PASS (17 checks).** A: scratch folder, API storage registered, off before joining, join "put" (123 put, 114 shared + 9 device-only), profile holds keys + options, no game path in it, backup of options.txt, page lists 123 rows with the pin, API action button runs, exit sync put J and FOV 95, pinned key.sneak stayed out. B: off in the new instance, join "use" (2 applied, 2 kept: doesn't fit), J and FOV 95 live and in options.txt, pinned key.drop kept X, Shift+click and sensitivity 5 kept out with the reason in the log, `requestPull` brought key.chat = Y, status, Turn off keeps values, Restore put space/FOV 70 back live and left sharing off.
- Seen in B's log: Minecraft logs `Illegal option value  for options.audioDevice` on each live `Options.load()`. Vanilla quirk (its soundDevice check compares `s != ""` by identity, so the `""` read from the file fails once the game runs); the value stays `""`. Harmless, but the line shows up after every live apply of options.txt.
- Page fixes after looking at the screenshots (hints grey, search hint visible until typing, shorter instance-label text + tooltip, path shows its end, the Profiles hint moved into tooltips): second run below.
- **2026-12-03, second run (with the page fixes and the CakeCloud API additions): all six PASS** (`smoke.py` verdict + every check line): shared A 12/12, shared B 17/17, mode `1` (hub, pack defaults, save, reload hook, reset), mode `world` (key, `/cakeconfighub`, `reload`), mode `commands` (client command, help 6 lines translated, `reload`, `status`, `sync`, bare opens the hub), mode `list`. Screenshots looked right (Settings rows with Pin / This PC, Profiles tab, the API action row). The parked run folders were deleted afterwards (results are here).

## CakeCloud hooks

CakeCloud (prototype in the main folder's `cakecloud/`, its `PROGRESS.md` "What CakeConfighub's API is missing") syncs the **shared folder** itself on a press and then calls `requestPull()`; it chose **not** to use `registerStorage` (that would need the network at game start, and CakeCloud is Fabric 1.20.4 only). `registerStorage` stays in the API for later. Its six requests:

| # | Request | State |
|---|---|---|
| 1 | Public way to open the shared-folder storage + the resolved Cake folder | **Done**: `CakeConfighubApi.folderStorage()` (the shared folder in this instance's Cake folder, whatever storage is picked), `cakeFolder()`, and `profileStorage()` (the instance's picked storage). CakeCloud can drop its `Storages.open` call |
| 2 | Replace a whole profile's content inside `Storage.update` | **Done**: `Profile.replaceWith(Profile)` (everything but the name, a copy; `ProfileTest.replaceWithCopiesEverythingButTheName`). CakeCloud can drop its reflection in `ConfighubProfiles.copyInto` |
| 3 | The page shows `addSharedSettingsAction` buttons | **Done** (row above the tabs; label = text or translation key, so `cakecloud.action.sync` works); self-test run A presses one |
| 4 | A client tick takes `requestPull()` | **Done** (`SharedSettingsClient.tick`, every client tick, only when joined); self-test run B checks a value arrives |
| 5 | Profile deletions/renames don't travel | **Known gap, outside S1–S2.** A deleted profile comes back from CakeCloud's server on its next sync. Needs a decision: a tombstone (`deleted: <time>` in the profile file, or a `confighub/deleted.json5` list of names + times) that `FolderStorage.delete/rename` writes and CakeCloud reads |
| 6 | Nice to have: "profiles changed" listener; `update` that skips unchanged writes | Skip: **done** (`FolderStorage.update` writes only when the text changed; `FolderStorageTest.anUpdateThatChangesNothingDoesNotWrite`). Listener: **not built** (the page re-reads the profile after each action and on each tab change; an event when a sync finished would also let CakeCloud upload right after an exit sync) |

Other facts CakeCloud asked about: `API_VERSION` = 2 (read by reflection); `-Dcakeconfighub.sharedDir` = the Cake folder; picked folder = `shared.json5` `folder`; `device.json5` = `{ id: "<random>" }`; lock = OS `FileChannel.tryLock` on `confighub/profiles/<name>.lock`, wait up to 5 s, never stale after a crash (CakeCloud must write profiles only through `Storage.update`).

## What is left

- S2 polish (not blocking): the sync log, `/cakeconfighub status` lines and the summary after a sync are English (core strings); everything else on the page is translated. Never run with Amecs installed (the reflection path was checked against Amecs 1.6.3's jar with javap: `AmecsKeyModifiersApi.getBoundModifiers` returns the live `AmecsKeyModifierCombination`; Amecs saves modifiers inside `Options.save`).
- NeoForge 1.20.4 still has no client command (would need a client-command mixin); its early hook and exit sync exist since S3.
- S5: translate the sync log, `status` lines and sync summaries (zh_cn, zh_tw), the author's answer of 2026-12-03.
- S4 (first-wave mod maps) and S5 (translations, the author's real-instance test, release) as in the design.
- CakeCloud gaps 5 (profile deletions/renames don't travel: needs tombstones) and 6a (no "profiles changed" event, so the Shared settings page shows synced values only after a tab change): recorded, not built (see the table above).

## Questions for the author (S3)

**Author's answer 2026-12-03: all three kept as built** (Q25–Q27 in the coordinator's list), with the go for S4–S5.

Picked the safest option and went on; change on request:
1. **Early hook = a mixin on the `Options` constructor** (before options.txt is read; on Forge 1.20.1 and NeoForge 1.20.4/1.21.1 before any mod is constructed) rather than an FML early-loading service (a separate jar on the service layer). Fewer parts; the only gap is NeoForge 26.1.2, where mods may be constructed first (files are re-read on the first tick anyway).
2. **New 1.21.11+ vanilla options shared:** only the four plain preferences (`invertXMouse`, `rotateWithMinecart`, `saveChatDrafts`, `vignette`). `graphicsPreset` (replaces `graphicsMode`) is not mapped: it bundles several settings, and `graphicsMode` doesn't exist on 1.21.11+.
3. **Held values:** a player who sets exactly the clamped value on purpose (e.g. GUI scale 2 while the profile has 3 and the window only allows 2) isn't told apart from the clamp: it stays this PC's value and isn't pushed until it differs.
- The bundled pack maps (sodium-extra, lambdynlights, EMF/ETF, …) share by default; only `sodium.json5` is device-only now. S4 reviews them.

## Author's answers (2026-12-03)

**Second set (2026-12-03, through the coordinator):** (1) the sync log, `/cakeconfighub status` lines and sync summaries get **zh_cn and zh_tw translations in S5**, before the release; (2) **merge order** after the author's game tests: `cakeupdater-setup` → `cakeui-mixing` → `cakeconfighub-shared`.

**First set:**

All of the points below were **accepted as built** ("q1~q6 is all ok"): hand-made device-only marks stay in the profile; `sharedDir` and the picker point at the Cake folder; Restore turns sharing off; a renamed profile shows "missing" elsewhere until the rename/delete tombstones (with gap 5); bundled maps share by default; key times come from options.txt's save time. The Amecs rule (no keys shared without its API) stays as well. S3 still waits on the author's go.

## Former open questions (all accepted 2026-12-03)

- **Deviation:** device-only marks made by hand are stored in the **profile** (`deviceOnly`), not per instance. Two instances on one PC have to agree where the value lives, and another PC should know the setting is device-only.
- `-Dcakeconfighub.sharedDir` and the picker point at the **Cake folder** (it holds `device.json5` and `confighub/`), not at `confighub/` itself. A Cake folder carried between PCs (USB) carries its device id along with it.
- Renaming a profile in one instance leaves other instances joined to the old name with "the profile is missing" until they pick it again.
- After Restore, shared settings are turned off in the instance, so the restored values aren't pushed straight back.
- Existing bundled maps share by default (the design says hub:false maps share too). A pack default value written before a setting had a base is pushed as the instance's value.
- Key binding times: a key changed during a session is stamped with options.txt's time at the exit/Pull save (an upper bound), so it can beat a change another game made earlier in the same session.
- If Amecs is installed but its API can't be found, no key binding is shared at all (safer than putting G for Shift+G).

## Commands

```
cd F:/cake-worktrees/cakeconfighub-shared/cakeconfighub
JAVA_HOME="C:/Program Files/Java/jdk-25.0.4" ./gradlew :core:test -Pcake.versions=1.20.4   # unit tests
JAVA_HOME="C:/Program Files/Java/jdk-25.0.4" ./gradlew build                                # all nine targets
# self-tests: AGENTS.md "Build, test, run" (modes 1, world, commands, list, shared A/B); take the dev-client lock first
```

Commits: path-limited (`git commit -- cakeconfighub`), identity `HarrytheCake <96984868+HarrytheCake@users.noreply.github.com>`.
