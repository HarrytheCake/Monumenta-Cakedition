# CakeCloud: agent reference

**Prototype** (design `docs/cakecloud-design.md`, decisions C1–C7; hand-over notes and status in `PROGRESS.md`). It syncs the player's own CakeConfighub profiles (ADR 0018, `docs/cakeconfighub-shared-settings-design.md`) through a CakeCloud server, **only on a press**. It is Apache-2.0. The folder is committed and whitelisted (`65317ad`); its public mirror is `HarrytheCake/CakeCloud` (remote `cakecloud`, in `tools/push_all.py` TARGETS), whose CI releases `v<mod_version>`. Never push yourself: the author pushes through `push_all`.

## Rules

- The server binds to **127.0.0.1 / ::1 only** (`CakeCloudServer.loopbackOnly`), and the client talks only to `http://<loopback>:<port>` (`Api.parseServer`). It uses plain HTTP; TLS waits for a real host. This is a **prototype limit**: the real service allows **self-hosting** (author, 2026-12-08, ADR 0022): an official host as the default, any `https://` server address accepted, a public protocol spec versioned by path (`/v1`), the server with each release. **Real service (ADR 0023, 2026-12-09, not built):** the server becomes one Go program (binary + Docker image; also built for Cloudflare Workers + R2 for the official host) replacing this Java server, with no database; CakeCloud **never makes a network call without a press** (permanent rule, keep it in every change). Design: `docs/cakecloud-design.md` "Real service" (local). Lift the limit only together with TLS + accounts; plain HTTP stays loopback-only. Don't design anything that assumes one official server.
- **Nothing is automatic.** There is no network at start. Pair, Sync now and Sign out are presses (C5).
- CakeCloud **never edits CakeConfighub's code** and never touches profile files itself. It reaches them through CakeConfighub's storage API (`confighub/`). Anything missing goes to `PROGRESS.md` under "What CakeConfighub's API is missing".
- **Never touch the real `%APPDATA%/.cake`** in tests. Use `-Dcakeconfighub.sharedDir=<scratch Cake folder>` and `-Dcakecloud.dir=<scratch>`, or temp folders in unit tests.
- **Never travels:** the profile's `device` part (device-only values) and pins (CakeConfighub keeps pins per instance, outside the profile). Device-only *marks* (`deviceOnly`) do travel, so other PCs know a setting is device-only.
- **A server's answers are untrusted** (servers may be self-hosted, ADR 0022), and so is any request the server reads. Limits (security fixes 2026-12-08):
  - JSON nests at most `Json5.MAX_DEPTH` = 64 levels; deeper is a `Json5Exception` (never a `StackOverflowError`). The server answers 400 for it, and catches `StackOverflowError`/`OutOfMemoryError` around each request as a backstop (500, exchange closed).
  - A message is at most `Api.MAX_MESSAGE` = 256 KiB + 4 KiB, both ways: the server refuses longer requests (413), `HttpCloud` stops reading a longer answer (by Content-Length, or as it arrives) and fails with `TOO_LARGE`. One call takes at most `HttpCloud.TOTAL` = 20 s, body included.
  - A `documents` list holds at most `Api.MAX_LIST` = 100 entries (= `MAX_DOCUMENTS`); an entry without a valid kind/name, a version that isn't a whole number ≥ 0, or a text field over `Api.MAX_FIELD` = 1024 characters makes the whole answer `PROTOCOL`.
  - Pairing: the token must match `Api.validToken` (16–256 b64token characters; it goes into a header), the account `Api.validAccount`; otherwise `PROTOCOL`. `CloudConfig.load` treats a stored token/account that fails these as not paired.
  - **Server text shown to the player** (account label, server address, args of the last result) goes through `Api.cleanText` (no `§` codes, control/format characters, separators, lone surrogates; at most `Api.MAX_SHOWN` = 64 characters) and into chat/screen only as `Component.literal` args (`CakeCloudClient.plain`). `lastResult` only shows CakeCloud's own lang keys. Server error codes are cleaned before they reach the log.
- Only Fabric 1.20.4 is built (kit layout kept). Dev clients take turns through `F:/cake-worktrees/.devclient.lock`.

## Layout

```
settings.gradle / build.gradle / gradle.properties / buildSrc/   Cake kit (copy), one version: 1.20.4
confighub-api/   CakeConfighub 0.2.0's API, compile-only (+ unit tests): its core from git, or stub/ in CI; never in cakecloud's jar
core/            plain Java: json/, protocol/Api, client/HttpCloud, local/ (CakePaths, CloudConfig, SyncState),
                 sync/ (ProfileMerge, Sync, LocalProfiles), confighub/ (Confighub, ConfighubProfiles), CloudService
server/          the test server (JDK HttpServer, no libraries); compiles core's json/ + protocol/ into its own jar
1.20.4/common/   mc/: CakeCloudClient (one worker thread), CloudScreen, HelpLines
1.20.4/fabric/   CakeCloudFabric, CakeCloudCommands (/cakecloud), ModMenuEntry, SelfTest
tools/twopc_test.py   the two-PC test (C7)
.github/workflows/build.yml   the mirror's CI: build (stub mode) + release v<mod_version> (mod jars + server jar)
```

## CakeConfighub link (`core/.../confighub/`)

- `Confighub` loads without CakeConfighub. It reads `CakeConfighubApi.API_VERSION` **by reflection**, because a compile-time constant would be baked in. It needs API ≥ 2 (CakeConfighub 0.2.0). Only its nested `Linked` class names CakeConfighub types.
- Only CakeConfighub's **public hooks** (author, 2026-12-03, Q14): `CakeConfighubApi.cakeFolder()`, `folderStorage()`, `addSharedSettingsAction`, `requestPull()`, and `Profile.replaceWith`. No internal class, no reflection on its fields. (The self-test alone reaches its page and `join` by reflection, to drive them like a player.)
- The Cake folder: `CakeConfighubApi.cakeFolder()` (`Confighub.cakeFolder()` → `CakePaths.of`). `CakePaths.forGame` resolves it the same way only when CakeConfighub 0.2.0 isn't installed.
- Profiles: `CakeConfighubApi.folderStorage()` (the shared folder in that Cake folder, whatever storage the instance picked), wrapped by `ConfighubProfiles implements LocalProfiles`. Profiles reach the merge as plain maps through `Profile.text()` / `Profile.read()`, so entries and fields a CakeConfighub can't read still travel unchanged.
  - Writes go through `Storage.update` (CakeConfighub's OS file lock, re-read, atomic write; it writes only when the text changed) with `Profile.replaceWith(merged)`, and `Storage.create` for a profile that is new here.
- "Sync now" on the Shared settings page: `CakeConfighubApi.addSharedSettingsAction("cakecloud", "cakecloud.action.sync", …)`, registered at client start (`CakeCloudClient.init`). Its answer shows as a toast, and in chat when in a world.
- After a sync that changed this PC's profiles: `CakeConfighubApi.requestPull()` on the render thread; CakeConfighub's client tick takes it and runs Pull now, so a joined instance gets the values live.
- **Press only, on top of the shared folder (author, 2026-12-03, Q12):** CakeCloud is an extra that syncs the local shared folder with the server on a press. **`registerStorage` is deliberately not used.** A storage the instance reads at game start would mean network at start (against C5). It would also need CakeCloud in every instance, and CakeCloud is Fabric 1.20.4 only. Instead CakeCloud syncs the shared folder that every instance already uses.
- `CakePaths.resolve` (fallback without CakeConfighub) finds the Cake folder exactly like `SharedDirs`: `-Dcakeconfighub.sharedDir`, then the instance's `config/cakeconfighub/shared.json5` `folder`, then the OS default. `CakePathsTest` checks that both agree.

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

CakeCloud's own files are per PC, so they are **never in the Cake folder** (the player may move that into OneDrive/Dropbox to share profiles, which would copy the token to every PC and the provider). They are always in the **system's default Cake folder's `cloud/`**: `%APPDATA%/.cake/cloud` (macOS `~/Library/Application Support/cake/cloud`, Linux `$XDG_DATA_HOME/cake/cloud` or `~/.local/share/cake/cloud`), whatever Cake folder CakeConfighub resolved (`CakePaths.cloudDir`). `-Dcakecloud.dir` overrides it (tests).

- `<cloud dir>/client.json`: server, token, account, label, paired. Every instance on the PC shares the pairing.
- `<cloud dir>/sync-state.json`: belongs to one server + account.
- **Migration** (`CakePaths.migrateOldCloudFiles`, at client start in `CakeCloudClient.service()`): before 2026-12-08 both files were in `<Cake folder>/cloud/`. If `client.json` is there and none is in the cloud dir, both files move once (sync state first; the emptied old folder is removed) and it is logged. An old `client.json` next to an existing new one is left alone with a warning. Never with `-Dcakecloud.dir` set.
- The device id comes from CakeConfighub's per-PC `device.json5` (`{ format: 1, id }`; since 2026-12-09 in the system's Cake folder, never a picked one: `CakePaths.deviceFile()` = CakeConfighub's `SharedDirs.deviceRoot`). Without CakeConfighub, `CakePaths.deviceId()` reads or makes the same file.

## Tests

- `./gradlew build` (JDK 25) builds everything and runs all unit tests.
  - `core`: `ApiJsonTest`, `JsonDepthTest`, `HttpCloudLimitsTest` (a hostile `HttpServer` on 127.0.0.1: long/chunked answers, deep JSON, list cap, odd fields, label), `CloudDirTest` (token stays put when the Cake folder moves, one-time migration, all in temp folders), `UntrustedTextTest`, `ProfileMergeTest`, `CakePathsTest` (agrees with `SharedDirs`), `SyncTest` (two Cake folders with the real `FolderStorage` + the real server in-process on a free port: travel both ways, newest wins, server down, revoked token, 409 race, groups/marks, unreadable entries, newer format, no CakeConfighub), `LangTest`.
  - `server`: `ServerTest` (pairing once, rate limit, tokens, 409, accounts apart, names, 413, deep JSON → 400, unpair, restart, one server per folder, Host check, loopback-only bind, console).
- Dev-client self-test: `-Dcakecloud.selftest=commands|pcA|pcB|pcA2` (see `SelfTest` javadoc), with `-Dcakecloud.testserver`, `-Dcakecloud.testcode`, `-Dcakeconfighub.sharedDir`, `-Dcakecloud.dir` (the last two are required: without them it fails at once, since CakeCloud's files would go to the real `%APPDATA%/.cake/cloud`). It needs a world (`--world=docs/multiloader/smoke-world`); done line `cakecloud self-test done: PASS|FAIL`. Every mode opens CakeConfighub's real Shared settings page and finds the "CakeCloud: Sync now" button; pcB joins "Main" and checks that a server-side change arrives live through `requestPull()`; pcA2 clicks the page's button.
- **The dev client runs CakeConfighub's real Fabric mod:** `runClient` first copies `confighub-api`'s `buildConfighubMod` output (CakeConfighub's Fabric 1.20.4 jar, built from the same git ref under `confighub-api/build/confighub-mod/<commit>/`, its own Gradle via its wrapper) to `1.20.4/fabric/run/mods/cakeconfighub-dev.jar`. CakeConfighub's core is no longer put on the dev classpath (`folderStorage()`/`cakeFolder()` need its platform service, i.e. the whole mod).
- **Two-PC test:** `python cakecloud/tools/twopc_test.py`. It starts the server, then runs three dev clients (pcA, pcB, pcA2), each with its own run folder, Cake folder and cloud folder, checks the files, stops the server and puts `1.20.4/fabric/run` back. Scratch: `%TEMP%/cakecloud-twopc` (no spaces allowed).
- **`confighub-api`** has two modes (`confighub-api/build.gradle`):
  - **real** (Cakedition repo): CakeConfighub's core from `git archive cakeconfighub-shared` (override: `-Pconfighub_ref=<branch|commit>`), built under `confighub-api/build/`; never runs Gradle in CakeConfighub's worktree. `checkConfighubStub` (part of `build`) checks every member of the stub against these real classes, so a CakeConfighub API change that breaks the stub fails the build here, not in the mirror's CI.
  - **stub** (`-Pconfighub_stub=true`, or automatically when the ref isn't found): `confighub-api/stub/src/main/java`, only the members CakeCloud's main code uses, with the real signatures and no bodies. `SyncTest` and `CakePathsTest` are left out (they need the real `FolderStorage`/`SharedDirs`). The mirror's CI builds this way. **When CakeCloud starts using another CakeConfighub member, add it to the stub** (the check tells you when it's missing or differs).
  - Switch to CakeConfighub 0.2.0's release jar once one exists, and drop the stub.

## i18n

`core/src/main/resources/assets/cakecloud/lang/{en_us,zh_cn,zh_tw}.json` all have the same keys. Every `CloudException.Reason` has `cakecloud.error.<reason>`, and `LangTest` checks both.
