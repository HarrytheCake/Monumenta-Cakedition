# CakeCloud: agent reference

**Prototype** (design `docs/cakecloud-design.md`, decisions C1–C7; hand-over notes and status in `PROGRESS.md`). It syncs the player's own CakeConfighub profiles (ADR 0018, `docs/cakeconfighub-shared-settings-design.md`) through a CakeCloud server, **only on a press**. It is Apache-2.0, and its folder is **not committed and not on the `.gitignore` whitelist** (the author decides). Never push.

## Rules

- The server binds to **127.0.0.1 / ::1 only** (`CakeCloudServer.loopbackOnly`), and the client talks only to `http://<loopback>:<port>` (`Api.parseServer`). It uses plain HTTP; TLS waits for a real host.
- **Nothing is automatic.** There is no network at start. Pair, Sync now and Sign out are presses (C5).
- CakeCloud **never edits CakeConfighub's code** and never touches profile files itself. It reaches them through CakeConfighub's storage API (`confighub/`). Anything missing goes to `PROGRESS.md` under "What CakeConfighub's API is missing".
- **Never touch the real `%APPDATA%/.cake`** in tests. Use `-Dcakeconfighub.sharedDir=<scratch Cake folder>` and `-Dcakecloud.dir=<scratch>`, or temp folders in unit tests.
- **Never travels:** the profile's `device` part (device-only values) and pins (CakeConfighub keeps pins per instance, outside the profile). Device-only *marks* (`deviceOnly`) do travel, so other PCs know a setting is device-only.
- Only Fabric 1.20.4 is built (kit layout kept). Dev clients take turns through `F:/cake-worktrees/.devclient.lock`.

## Layout

```
settings.gradle / build.gradle / gradle.properties / buildSrc/   Cake kit (copy), one version: 1.20.4
confighub-api/   CakeConfighub's core from git (compile-only + tests + dev-client runtime; never in cakecloud's jar)
core/            plain Java: json/, protocol/Api, client/HttpCloud, local/ (CakePaths, CloudConfig, SyncState),
                 sync/ (ProfileMerge, Sync, LocalProfiles), confighub/ (Confighub, ConfighubProfiles), CloudService
server/          the test server (JDK HttpServer, no libraries); compiles core's json/ + protocol/ into its own jar
1.20.4/common/   mc/: CakeCloudClient (one worker thread), CloudScreen, HelpLines
1.20.4/fabric/   CakeCloudFabric, CakeCloudCommands (/cakecloud), ModMenuEntry, SelfTest
tools/twopc_test.py   the two-PC test (C7)
```

## CakeConfighub link (`core/.../confighub/`)

- `Confighub` loads without CakeConfighub. It reads `CakeConfighubApi.API_VERSION` **by reflection**, because a compile-time constant would be baked in. It needs API ≥ 2 (CakeConfighub 0.2.0). Only its nested `Linked` class names CakeConfighub types.
- Profiles: `Storages.open("folder", <Cake folder>)` → CakeConfighub's `FolderStorage`, wrapped by `ConfighubProfiles implements LocalProfiles`. Profiles reach the merge as plain maps through `Profile.text()` / `Profile.read()`, so entries and fields a CakeConfighub can't read still travel unchanged.
  - Writes go through `Storage.update` (CakeConfighub's OS file lock, re-read, atomic write) and `Storage.create` for a profile that is new here.
  - `Profile.unreadable` / `extra` are package-private, so `copyInto` sets them **by reflection** (missing hook, see PROGRESS).
- "Sync now" on the Shared settings page: `CakeConfighubApi.addSharedSettingsAction("cakecloud", "cakecloud.action.sync", …)`, registered at client start (`CakeCloudClient.init`). Its answer shows as a toast, and in chat when in a world.
- After a sync that changed this PC's profiles: `CakeConfighubApi.requestPull()` on the render thread, so CakeConfighub applies the values at its next tick.
- **`registerStorage` is deliberately not used.** A storage the instance reads at game start would mean network at start (against C5). It would also need CakeCloud in every instance, and CakeCloud is Fabric 1.20.4 only. Instead CakeCloud syncs the shared folder that every instance already uses.
- `CakePaths` finds the Cake folder exactly like `SharedDirs`: `-Dcakeconfighub.sharedDir`, then the instance's `config/cakeconfighub/shared.json5` `folder`, then the OS default. `CakePathsTest` checks that both agree.

## Sync (`sync/`)

- `Sync.run` lists the server's documents first (server down → nothing changed locally). Then for each profile on either side:
  1. GET the server copy.
  2. Under CakeConfighub's lock: merge, and PUT with the version read if the server's copy differs.
  3. Write locally if this PC's copy differs.
  - On a 409 the update throws, so nothing is written, then it re-reads and re-merges, up to 5 times. A profile another game made at the same moment (`LocalProfiles.Raced`) also retries.
  - Sync state (`<cloud dir>/sync-state.json`: server version and part hashes) is recorded only after the local write.
- `ProfileMerge`:
  - **Settings:** newest `changed` per setting id wins. On equal times the larger canonical JSON wins, the same on every PC.
  - **Untimed parts** (`name`, `groups`, `deviceOnly`, unknown fields): three-way via the last sync's hashes. Only this PC changed it → this PC's. Otherwise → the server's.
  - `device` and `pins` never go up; this PC's `device` is kept as it was.
  - A newer `format` is refused (`NEWER_FORMAT`).
- Deletions and renames of profiles don't travel (no tombstones yet).
- Document kind `confighub.profile`, one document per profile name. The server's limits are in `Api`.

## Server (`server/`)

- `CakeCloudServer` (`main` + console), `Handler` (`/v1` routes; peer and `Host` must be loopback; body ≤ 256 KiB + 4 KiB; 10 wrong pairing codes a minute → 429), `Store` (`accounts.json` with SHA-256 token hashes, `docs/<account>/<kind>/<hex name>.json`, `server.lock` = one server per data folder; pairing codes in memory, one use, 10 min, stored normalized).
- Protocol in `Api`'s javadoc: `hello`, `pair`, `me`, `unpair`, `documents` list/get/put (base version, 409)/delete.
- Start: `server\run.cmd --pair "My PCs"` or `./gradlew :server:run --args="--pair 'My PCs'"`. Tests: `--port 0 --port-file F --codes-file F --no-console`.

## Client files

- `<Cake folder>/cloud/client.json`: server, token, account, label, paired. It is per PC; every instance on the PC shares the pairing.
- `<Cake folder>/cloud/sync-state.json`: belongs to one server + account.
- The device id comes from CakeConfighub's `<Cake folder>/device.json5` (`{ format: 1, id }`). Without CakeConfighub, `CakePaths.deviceId()` reads or makes the same file.

## Tests

- `./gradlew build` (JDK 25) builds everything and runs all unit tests.
  - `core`: `ApiJsonTest`, `ProfileMergeTest`, `CakePathsTest` (agrees with `SharedDirs`), `SyncTest` (two Cake folders with the real `FolderStorage` + the real server in-process on a free port: travel both ways, newest wins, server down, revoked token, 409 race, groups/marks, unreadable entries, newer format, no CakeConfighub), `LangTest`.
  - `server`: `ServerTest` (pairing once, rate limit, tokens, 409, accounts apart, names, 413, unpair, restart, one server per folder, Host check, loopback-only bind, console).
- Dev-client self-test: `-Dcakecloud.selftest=commands|pcA|pcB|pcA2` (see `SelfTest` javadoc), with `-Dcakecloud.testserver`, `-Dcakecloud.testcode`, `-Dcakeconfighub.sharedDir`, `-Dcakecloud.dir`. It needs a world (`--world=docs/multiloader/smoke-world`); done line `cakecloud self-test done: PASS|FAIL`.
- **Two-PC test:** `python cakecloud/tools/twopc_test.py`. It starts the server, then runs three dev clients (pcA, pcB, pcA2), each with its own run folder, Cake folder and cloud folder, checks the files, stops the server and puts `1.20.4/fabric/run` back. Scratch: `%TEMP%/cakecloud-twopc` (no spaces allowed).
- **`confighub-api`** takes CakeConfighub's core from `git archive cakeconfighub-shared` (override: `-Pconfighub_ref=<branch|commit>`) and builds it under `confighub-api/build/`. It never runs Gradle in CakeConfighub's worktree. Switch to CakeConfighub 0.2.0's release jar once one exists.

## i18n

`core/src/main/resources/assets/cakecloud/lang/{en_us,zh_cn,zh_tw}.json` all have the same keys. Every `CloudException.Reason` has `cakecloud.error.<reason>`, and `LangTest` checks both.
