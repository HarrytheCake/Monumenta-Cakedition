# Shared settings (CakeConfighub 0.2.0): progress notes

Branch `cakeconfighub-shared` (worktree `F:/cake-worktrees/cakeconfighub-shared`). Never push, never merge into `main`.
Design: the main folder's `docs/cakeconfighub-shared-settings-design.md`, ADR 0018 (amends 0011, 0014), `GLOSSARY.md`.
Reference for everything built: `AGENTS.md` "Shared settings". This file is for whoever takes over; delete it when 0.2.0 is merged.

## Status (2026-12-03)

| Milestone | State |
|---|---|
| **S1 core** | **Done** (`4fbb1d1`), 64 core tests PASS (41 old + 23 shared) |
| **S2 Fabric 1.20.4** | **Built** (`c7a6604` + the commit after it): key bindings, start/pull/exit syncs, page, commands, lang, self-test `shared`. Full six-target build OK. Dev-client self-tests: see "Self-test results" |
| S3 to S5 | not started (S3 = Forge in the kit + new targets + early hooks, on the author's go) |

## Commits on this branch

- `4fbb1d1` S1 core: profiles, folder storage, sync rule, API 2.
- `4e41d23` notes + the `minecraft-shared` share map.
- `c7a6604` S2: `SharedKeyAccess` (Amecs by reflection), `SharedSettingsClient` (first tick after loading, Pull now, exit, join, restore, live reloads), `SharedSettingsScreen` (4 tabs), `SharedCommands` (`/cakeconfighub sync|status`), hub button, Fabric hooks (preLaunch, CLIENT_STOPPING), map-level `device` (+ `sodium.json5`), `CommandHelp.SHARED_LINES` / `withShared()`, 83 lang keys × 3, `SharedSelfTest`.
- next commit: API `cakeFolder()` / `profileStorage()`, AGENTS.md, this file, self-test fixes (if any).

## Tests

- Core unit tests (`./gradlew :core:test -Pcake.versions=1.20.4`): 64, 0 failed. New since S1: `MapSettingsTest.mapLevelDeviceMakesEveryOptionDeviceOnlyUnlessTheOptionSaysOtherwise`; `CommandHelpTest` covers the shared lines and their translations.
- Full `./gradlew build` (six targets + unit tests): OK 2026-12-03.

### Self-test results

Pending (the 2026-12-03 run waits for the dev-client lock). If this line is still here, run them: AGENTS.md "Build, test, run" (shared A then B in fresh run folders; then modes 1, world, commands, list).

## CakeCloud hooks (what CakeCloud can use now)

- `CakeConfighubApi.API_VERSION` = 2 (read it by reflection: a compile-time constant is baked in).
- `registerStorage(id, label, Storages.Opener)`: another storage; the player picks it on the Profiles tab (only while shared settings are off in that instance); saved as `shared.json5` `storage`. A storage whose mod is missing is an error ("isn't installed"), never a silent fallback.
- `addSharedSettingsAction(modId, label, Runnable)`: a button in a row above the tabs of the Shared settings page; label = text or translation key; runs on the game thread; the page re-reads the profile after it. Self-tested (run A presses one).
- `requestPull()`: a Pull at the next client tick (only when the instance joined a profile). Self-tested (run B).
- `cakeFolder()`: this instance's Cake folder (property → picked → default). **Use it instead of guessing** (CakeCloud's `CakePaths` guessed a `shared.json5` key `sharedDir`; the real key is `folder`, and `-Dcakeconfighub.sharedDir` points at the **Cake folder**, not at `confighub/`).
- `profileStorage()`: the instance's storage (same lock as CakeConfighub).
- Formats CakeCloud asked about: `device.json5` = `{ id: "<random>" }` (made once, `FolderStorage.deviceId`); lock = OS `FileChannel.tryLock` on `confighub/profiles/<name>.lock`, wait up to 5 s, never stale after a crash. CakeCloud's own `ProfileFolder` (CREATE_NEW + 60 s stale) must not write profiles itself: it should go through `Storage.update`, or the two can race.
- **Not there (needs a decision):** an event when a sync finished (CakeCloud could upload right after an exit sync); a way for a storage to show "busy / offline" on the page other than throwing from `open`; a translated status line from a storage.

## What is left

- S2 polish (not blocking): the sync log, `/cakeconfighub status` lines and the summary after a sync are English (core strings); everything else on the page is translated. Never run with Amecs installed (the reflection path was checked against Amecs 1.6.3's jar with javap: `AmecsKeyModifiersApi.getBoundModifiers` returns the live `AmecsKeyModifierCombination`; Amecs saves modifiers inside `Options.save`).
- NeoForge 1.20.4 runs the same common code (its first tick syncs, the page is there) but has no early hook, exit hook or client command: S3.
- S3, S4, S5 as in the design.
- The bundled pack maps (sodium-extra, lambdynlights, EMF/ETF, …) share by default; only `sodium.json5` is device-only now. S4 reviews them.

## Open questions (for the author)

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
JAVA_HOME="C:/Program Files/Java/jdk-25.0.4" ./gradlew build                                # all six targets
# self-tests: AGENTS.md "Build, test, run" (modes 1, world, commands, list, shared A/B); take the dev-client lock first
```

Commits: path-limited (`git commit -- cakeconfighub`), identity `HarrytheCake <96984868+HarrytheCake@users.noreply.github.com>`.
