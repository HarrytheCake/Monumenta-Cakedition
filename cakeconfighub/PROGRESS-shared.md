# Shared settings (CakeConfighub 0.2.0): progress notes

Branch `cakeconfighub-shared` (worktree `F:/cake-worktrees/cakeconfighub-shared`). Never push, never merge into `main`.
Design: the main folder's `docs/cakeconfighub-shared-settings-design.md`, ADR 0018 (amends 0011, 0014), `GLOSSARY.md`.
This file is for whoever takes over; delete it when 0.2.0 is merged.

## Status (2026-12-02)

| Milestone | State |
|---|---|
| **S1 core** | **Done, committed `4fbb1d1`, unit tests PASS** (63 core tests: 41 old + 22 new, 0 failed) |
| **S2 Fabric 1.20.4** | **Started**: the share map `minecraft-shared.json5` is written (not run yet). Everything else in S2 is still to do (list below) |
| S3 to S5 | not started (S3 = Forge in the kit + new targets, on the parent's go) |

### S1 tests (core, `./gradlew :core:test -Pcake.versions=1.20.4`), all PASS

- `shared.ProfileTest`: everyValueTypeRoundTrips, unknownPartsAreKept, newerFormatIsRefused, newestWinsPerSetting, valuesCompareByMeaning
- `shared.FolderStorageTest`: createListReadRenameDelete, badNamesAreRefused, deviceIdIsMadeOnceAndKept, aFailedChangeWritesNothingAndFreesTheLock, **concurrentGamesMergePerSetting** (6 storage objects on threads × 15 locked updates; nothing lost, newest wins, no temp files left), unreadableProfileIsReportedNotOverwritten
- `shared.SyncEngineTest`: aChangeInOneInstanceReachesTheOther, newestChangeWinsWhenBothChanged, anOlderChangeHereYieldsToANewerProfileValue, aPutThatLostToAConcurrentWriteIsLoggedAndTheWinnerArrivesNextTime, pinsAndSwitchedOffGroupsAreLeftAlone, aValueThatDoesNotFitStaysOutAndIsNotRetried, deviceOnlySettingsStayPerDevice, joinUseAppliesEverythingAndJoinPutOverridesNewerValues, exitNeverApplies, unknownIdsStayInTheProfile, aMissingProfileIsAProblemNotACrash
- `shared.MapSettingsTest`: idsGroupsAndShareSwitches, valuesAreReadAsSharedValues, applyingConvertsBackAndSavesEachFileOnce, badShareFieldsAreProblems, packDefaultsLeaveSharedSettingsAlone, keyBindingsWithAliasesAndModifiers
- `shared.SharedFilesTest`: cakeFolderOrder, instanceStateRoundTrips, backupsAndRestore, exportLeavesOutDeviceOnlyAndImportMakesANewProfile, storagesCanBeAddedButNotTheFolder
- The old tests (ConfigDocTest, ConfigMapTest, HubModelTest, PackDefaultsTest, CommandHelpTest) still pass.
- Not run yet after S1: the full six-target `./gradlew build` (only `:core` was built). The version parts use no changed signature except the private `ConfigMap` constructor, so they should still compile. Check it.

## What S1 built (core, package `io.github.harrythecake.cakeconfighub.shared`)

- `Value`: bool / number / text / key (`Value.Key(key, modifiers)`, modifiers sorted from alt/control/shift) / colour (`"#RRGGBB"` or `"#AARRGGBB"`). Numbers compare within 1e-9.
- `Profile` (format 1): `name`, `groups {keys, vanilla, mods}`, `deviceOnly {id: bool}` (marks made by hand), `settings {id: {type, value, changed, by}}`, `device {deviceId: {id: entry}}`. It keeps entries it can't read and unknown top-level fields. `put` = newest wins (a tie goes to the newcomer).
- `Storage` (interface): describe, list, read, update(name, Consumer) (lock, re-read, change, atomic write), create, rename, delete, deviceId. `Storage.nameProblem`.
- `FolderStorage(root)`: `root` is the **Cake folder** (`device.json5` + `confighub/profiles/<name>.json5` + `<name>.lock`). The lock is an OS `FileChannel.tryLock` on the .lock file, waiting up to 5 s, so a crash never leaves a stale lock. Writes go to a tmp file plus ATOMIC_MOVE, with retries on Windows AccessDenied.
- `SharedDirs`: `-Dcakeconfighub.sharedDir` → picked folder (instance state) → `%APPDATA%/.cake` / `~/Library/Application Support/cake` / `$XDG_DATA_HOME/cake` or `~/.local/share/cake`.
- `InstanceState` (`config/cakeconfighub/shared.json5`): enabled, profile, storage id, label, folder, joined {as, at}, pins, lastSync, lastSummary, synced {id: {type, value, seen}}. `synced` holds the **bases**.
- `SyncEngine.run(mode, storage, state, sides, now, by)`, with modes FULL (start, Pull now), PUSH_ONLY (exit), JOIN_USE, JOIN_PUT. The rule is in the class javadoc. A value that doesn't fit sets its base to (own value, the profile time seen), so it isn't retried until the profile changes (Q16).
- `LocalSettings` (list / apply / finish). Its implementations:
  - `MapSettings`: config maps. Id = `<shareAs or map id>:<shareId or key>`. Two maps on one file share one `ConfigFile`. A `Reloader` is passed in; null means preLaunch.
  - `KeySettings` + `KeySettings.KeyAccess`: the loader part implements it. `maxModifiers` is 0 without Amecs, 1 on Forge/NeoForge, 3 with Amecs.
- `Convert`: an option's typed value ↔ shared value, through scale/offset, rename and alpha. `Fit.why` says why a value doesn't fit.
- `Backups`: `config/cakeconfighub/backups/<stamp>-<reason>/` plus `backup.json5`. Keeps 10; `restore` puts the files back.
- `ProfileTransfer`: the export leaves out the device part, entries that are device-only (by mark or default), the marks and `by`. Import always makes a new profile; `freeName` gives "Main (2)".
- `Storages`: the registry ("folder" built in) plus page actions.
- `SharedSettings` (facade, uses `Services.PLATFORM`):
  - paths: state, `shared-log.txt` (newest 400 lines), backups;
  - `label()` / `by()`;
  - `specs()` / `files(reloader)` / `keyAliases()`;
  - `preLaunch()`: FULL over the files when joined. It also records options.txt's mtime for the keys;
  - `sync(mode, sides, why)`, `join`, `leave`, `restore` (turns shared settings off afterwards);
  - profile management, group switches, `setDeviceOnly`, `setPinned`, export/import;
  - `status()`, `rows(sides)`, `requestPull` / `takePullRequest`.
- `ConfigMap` additions:
  - map-level: `share`, `shareAs`, `group` (vanilla|mods), `keyAliases`;
  - option-level (`ConfigMap.Share`): `shareId`, `share`, `device`, `scale`, `offset`, `rename`. Bad values are reported as problems.
  - `ConfigDoc.number` / `quoted` are now public.
- `PackDefaults.apply(..., Keep)`. `ConfigHub.applyPackDefaults` passes `SharedSettings.packDefaultsKeep()`, which keeps an option when the instance is joined, the option is shared, and its id has a base and isn't pinned.

## API for CakeCloud (core `api/CakeConfighubApi`, API_VERSION 2): done, in `4fbb1d1`

- `registerStorage(String id, String label, Storages.Opener open)`. `Opener.open(String pickedFolder) throws ProfileException` returns a `Storage`. The rules are in the javadoc: lock per profile in `update`, read again, keep profiles self-contained. An instance picks a storage by id in `shared.json5` (`storage`). If that storage's mod is missing, `Storages.open` throws "isn't installed".
- `addSharedSettingsAction(String modId, String label, Runnable action)`: a button on the Shared settings page. It runs on the game thread. The page itself is S2 and not built yet, so nothing shows it so far.
- `requestPull()`: a Pull at the next tick. The tick hook is S2 and not wired yet.

## S2: what is left (in order)

1. `1.20.4/common`: a `KeyAccess` over `Minecraft.options.keyMappings`.
   - Amecs is read by reflection: `de.siphalor.amecs.api.KeyBindingUtils.getBoundModifiers(KeyMapping)` returns `KeyModifiers` with `getAlt/getControl/getShift` and `setAlt/...`.
   - `InputConstants.getKey(String)` throws for an unknown name, so that becomes "doesn't fit".
   - `save()` = `KeyMapping.resetMapping()` + `options.save()`.
2. `1.20.4/common` `SharedSettingsClient`:
   - first tick: FULL over [files(live), keys]; save options.txt first only if it doesn't exist yet;
   - `takePullRequest` on each tick;
   - Pull now: `options.save()`, then FULL;
   - exit: `options.save()`, then PUSH_ONLY over [files(null), keys];
   - join: `options.save()`, then `SharedSettings.join(..., files.existingFiles())`;
   - restore followed by a live reload.
   - The live `Reloader` for "minecraft": remember guiScale and language, run `options.load()`, then resize the display and/or `languageManager.setSelected` + `reloadResourcePacks`, then `broadcastOptions`. `Options.load` calls `OptionInstance.set`, so the vanilla callbacks run (vsync, fullscreen, volumes, …). For other mods: `ConfigReloads.reload(modId)`, else "restart needed".
3. Fabric hooks:
   - `CakeConfighubPreLaunch` calls `SharedSettings.preLaunch()` after `ConfigHub.applyPackDefaults()`;
   - `FabricApiHooks.tick` calls `SharedSettingsClient.tick`;
   - exit is `ClientLifecycleEvents.CLIENT_STOPPING`, already in `fabric-lifecycle-events-v1`.
   - Without Fabric API there is no tick, so key bindings aren't shared; log that.
4. Pages:
   - `SharedSettingsScreen`, opened by a button on `ConfigHubScreen`'s first screen. It has: on/off; join with a direction; profile picker (new, rename, duplicate, delete, import/export with a tinyfd dialog); group switches; last sync + Pull now; a searchable list with pin and device-only toggles; backups/Restore; the sync log; the Cake-folder picker (tinyfd, as in CakeUpdater); a label box; API actions.
   - The 1.21.1 and 26.1.2 hub screens get no button until S3.
5. Commands:
   - `/cakeconfighub sync` (pull now) and `/cakeconfighub status`;
   - put them in core `CommandHelp` as a separate `SHARED_LINES` list, so 1.21.1 and 26.1.2 help stays right until S3;
   - update `HelpLines` (1.20.4), `CommandHelpTest` and `fabric/CommandSelfTest` (its line count).
6. Lang: en_us, zh_cn, zh_tw with the same keys (core `assets/cakeconfighub/lang`).
7. Self-test `-Dcakeconfighub.selftest=shared` (exclude it from `SELF_TEST_FILES`). It uses two runs that share one scratch `sharedDir` under the worktree's `build/`:
   - **Run A** (phase A): joins "put", changes a key binding, an option, a pin and a value that doesn't fit, then pushes;
   - **Run B** (fresh run folder, phase B): joins "use", then checks the values arrived, the pin stayed and the bad value was kept out.
   - The run folder is fixed at `1.20.4/fabric/run`: move it aside between the runs and restore it afterwards.
   - **Dev-client lock:** `mkdir F:/cake-worktrees/.devclient.lock` (retry every 30 s while it exists), and remove it when the client exits, also on failure.
   - The existing modes 1, world, commands and list must still PASS.
8. Possibly a map-level `device: true` default, so `sodium.json5` (Sodium's video settings, Q15) is device-only. Until that exists, the bundled pack maps (sodium, sodium-extra, lambdynlights, EMF/ETF, …) share by default; S4 reviews them.
9. `AGENTS.md` sections (shared settings, the map fields, the self-test), then commit, then the full build of all six targets.

## Open questions (for the author)

- **Deviation:** device-only marks made by hand are stored in the **profile** (`deviceOnly`), not per instance. Two instances on one PC have to agree where the value lives, and another PC should know the setting is device-only.
- `-Dcakeconfighub.sharedDir` and the picker point at the **Cake folder** (it holds `device.json5` and `confighub/`), not at `confighub/` itself. A Cake folder carried between PCs (USB) carries its device id along with it.
- Renaming a profile in one instance leaves other instances joined to the old name with "no profile" until they pick it again.
- After Restore, shared settings are turned off in the instance, so the restored values aren't pushed straight back.
- Existing bundled maps share by default (the design says hub:false maps share too). A pack default value written before a setting had a base is pushed as the instance's value.

## Commands

```
cd F:/cake-worktrees/cakeconfighub-shared/cakeconfighub
JAVA_HOME="C:/Program Files/Java/jdk-25.0.4" ./gradlew :core:test -Pcake.versions=1.20.4   # S1 unit tests
JAVA_HOME="C:/Program Files/Java/jdk-25.0.4" ./gradlew build                                # all six targets
python ../tools/multiloader/smoke.py cakeconfighub 1.20.4 fabric "--jvm=-Dcakeconfighub.selftest=1" "--done=CakeConfighub self-test done"
```

Commits: path-limited (`git commit -- cakeconfighub/`), identity `HarrytheCake <96984868+HarrytheCake@users.noreply.github.com>`.
