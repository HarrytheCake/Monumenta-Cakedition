# CakeCloud prototype: progress (updated 2026-12-08)

Hand-over notes. Spec: `docs/cakecloud-design.md` (C1–C7, the author's answers Q12/Q14), ADR 0018 + `docs/cakeconfighub-shared-settings-design.md` (profile format). Full reference: `AGENTS.md`. The folder is committed and whitelisted (`65317ad`); the public mirror is `HarrytheCake/CakeCloud` (remote `cakecloud`, in `tools/push_all.py` TARGETS). Never push it yourself.

Rules:
- Work only in `cakecloud/`. Never edit CakeConfighub's code; what it lacks goes below.
- Never use the real `%APPDATA%/.cake`.
- Network only on 127.0.0.1.
- Dev-client lock `F:/cake-worktrees/.devclient.lock`: `mkdir` it before starting a client, remove it after.
- Stop every server you start.

## Author's answers (2026-12-03)

- **Q12:** sync **only on a press**, as an **extra on top of the local shared folder**. CakeCloud does **not** register itself as a CakeConfighub storage (`registerStorage` stays unused).
- **Q14:** switch to CakeConfighub's new public hooks. **Done** (below).

## Status at a glance

| Part | State |
|---|---|
| Kit scaffold (Fabric 1.20.4 only) + Apache-2.0 `LICENSE`/`NOTICE` | built |
| CakeConfighub link through **public hooks only** (`cakeFolder()`, `folderStorage()`, `Profile.replaceWith`, `addSharedSettingsAction`, `requestPull()`) | built 2026-12-03, against `cakeconfighub-shared` `2ce2db9` |
| `confighub-api/`: real mode (CakeConfighub core from git) / stub mode (`confighub-api/stub`, for CI) + `checkConfighubStub` | built; stub check PASS (10 classes) |
| Server (`server/`) | built, **ServerTest 15/15 PASS** |
| Protocol, JSON, merge, sync | built, **core tests 49/49 PASS** (ApiJsonTest 6, JsonDepthTest 3, HttpCloudLimitsTest 8, CloudDirTest 5, UntrustedTextTest 4, ProfileMergeTest 6, CakePathsTest 3, SyncTest 10, LangTest 4); stub mode runs 36 of them (SyncTest, CakePathsTest need the real CakeConfighub) |
| Lang en_us / zh_cn / zh_tw (42 keys each) | `LangTest` PASS |
| Fabric mod: screen, `/cakecloud`, Mod Menu, page button, self-test | built; dev client now runs **CakeConfighub's real Fabric mod** |
| Two-PC harness `tools/twopc_test.py` | **22 PASS, 0 FAIL** (2026-12-03, with the real CakeConfighub mod; in-game pcA 20, pcB 35, pcA2 18 checks, all PASS; smoke error lines 0). The first run had 2 FAIL: a test baseline (fixed) and the guiScale clamp below |
| CI `.github/workflows/build.yml` (mirror) | written, not run yet (runs on the first mirror push) |
| README.md / AGENTS.md | updated (README says plainly: prototype, server for local testing only) |

## Security fixes 2026-12-08

The real service will allow self-hosted servers (ADR 0022), so the client treats every answer as untrusted. The prototype stays loopback-only. Limits and rules are in `AGENTS.md` "Rules".

1. **JSON nesting limit:** `Json5` refuses more than 64 nested objects/lists with a `Json5Exception` (was a `StackOverflowError` on ~200 KB of `[`, which `catch (IOException | RuntimeException)` missed). The server answers 400 for it, and catches `StackOverflowError`/`OutOfMemoryError` per request as a backstop (500, exchange closed; before, the pool thread died and the request hung).
2. **Bounded answers:** `HttpCloud` reads at most `Api.MAX_MESSAGE` (256 KiB + 4 KiB, the server's request limit) with its own body subscriber: a longer answer (Content-Length or streamed) is cut off, `TOO_LARGE`. One call ends after 20 s in all (a slow sender can't hold a press). A list answer holds at most `Api.MAX_LIST` = 100 entries; bad kind/name/version or a text field over 1024 characters → `PROTOCOL`; the pairing token/account are checked (`Api.validToken`/`validAccount`).
3. **Token location:** `client.json` and `sync-state.json` now always live in the system's default Cake folder's `cloud/` (`%APPDATA%/.cake/cloud`), not in the Cake folder the player may have moved into a synced folder. `-Dcakecloud.dir` still overrides. One-time move from `<Cake folder>/cloud/` at client start, logged. The self-test now refuses to run without `-Dcakecloud.dir` and `-Dcakeconfighub.sharedDir`.
4. **Untrusted text:** the account label, server address and last-result args are cleaned (`Api.cleanText`: no `§` codes, control/format characters; ≤ 64 characters) and shown only as literal component args; `lastResult` shows only CakeCloud's own lang keys; server error codes are cleaned before the log.

Tests: core 29 → 49 (stub mode 16 → 36), server 14 → 15, all PASS; build PASS in real and stub mode. Dev-client `commands` self-test PASS (11 checks, incl. the new "own files in the -Dcakecloud.dir scratch folder"); two-PC test `tools/twopc_test.py` 22 PASS, 0 FAIL (real `%APPDATA%/.cake` never created).

Left for the author:
- If a Cake folder was already shared between PCs, every PC got the same `client.json` (and the migration moves whichever copy is there). After this update, pairing each PC again is the clean fix. Same root cause in CakeConfighub: `device.json5` (the device id) also sits in the Cake folder, so PCs sharing a Cake folder share one device id and their device-only values. That is CakeConfighub's file, not changed here.
- The protocol spec should state the client's limits (message size, list size, depth, field formats) once it is written for self-hosters.

## What changed on 2026-12-03 (third agent: public hooks + CI)

- **No more workarounds.** `Confighub.Linked` uses `CakeConfighubApi.folderStorage()` (was the internal `Storages.open("folder", …)`), and `ConfighubProfiles` writes a merged profile with `Profile.replaceWith` (was reflection on the package-private `unreadable`/`extra`). `CakeCloudClient` takes the Cake folder from `CakeConfighubApi.cakeFolder()` (`CakePaths.of`); `CakePaths.forGame` (same rules as `SharedDirs`) is only the fallback without CakeConfighub. `CakePaths` lost its `picked` field (it only fed `Storages.open`).
- **The dev client runs the real CakeConfighub mod.** `folderStorage()`/`cakeFolder()` need CakeConfighub's platform service, so its core classes alone no longer do. `confighub-api:buildConfighubMod` builds CakeConfighub's Fabric 1.20.4 jar from the same git ref (git archive of `cakeconfighub/` into `confighub-api/build/confighub-mod/<commit>/`, its own Gradle wrapper run with this Gradle's Java; never in its worktree); `runClient` copies it to `run/mods/cakeconfighub-dev.jar`.
- **Two-PC run 2026-12-03 (second run): 22/22 PASS.** Server on 127.0.0.1 (stopped afterwards), lock released. Logs and profiles in `%TEMP%/cakecloud-twopc/` (`A/pcA.log`, `B/pcB.log`, `A/pcA2.log`, `*/cake`, `server-data`).
- **Self-test, stronger:** every mode opens CakeConfighub's real Shared settings page and finds the "CakeCloud: Sync now" button. **pcB** now also joins "Main" in CakeConfighub ("use": A's FOV 95 applied), then a third "PC" puts `minecraft:fov` = 100 on the server, `/cakecloud sync` brings it, and **CakeConfighub's tick takes `requestPull()` and applies FOV 100 live** (was: only "the pull flag was set", which the real tick now consumes first). **pcA2** clicks the real page button (was: ran the action from the list). The harness checks FOV 100 in both profiles and `fov:0.75` in B's options.txt.

## CI (`.github/workflows/build.yml`) and why the stub

- Same shape as CakeMonu's: build + test on every push/PR; a push to `main` whose `mod_version` has no release publishes **`v<mod_version>`**, marked **pre-release** ("prototype"), with `cakecloud-<v>.jar`, `cakecloud-fabric-1.20.4-<v>.jar` and **`cakecloud-server-<v>.jar`** (the local test server, plain Java 17; it fit simply: `:server:jar` is already part of `build`). It fails if the mod jar carries any `cakeconfighub` class.
- **CakeConfighub 0.2.0 isn't released**, and the mirror has neither the `cakeconfighub-shared` branch nor CakeConfighub's sources (the CakeConfighub mirror only has 0.1.x). So CI builds with `-Pconfighub_stub=true`: `confighub-api/stub/src/main/java` holds only the members CakeCloud's main code uses (`CakeConfighubApi`'s five, `Storage`, `Profile` + `Entry`, `ProfileException`, `Group`, `Value` (+`Type`), `Storages.Action`/`actions()` for the self-test), with the real signatures and bodies that throw. The stub never reaches a jar (compile-only).
  - Guard: in the Cakedition repo, `checkConfighubStub` (part of `build`) compares every stub member with CakeConfighub's real classes (kind, superclass, fields, methods, constructors, `throws`); a mismatch fails the local build. Checked that it catches a changed return type.
  - In stub mode `SyncTest` and `CakePathsTest` aren't compiled (they need the real `FolderStorage`/`SharedDirs`); the other core tests and the server tests run.
  - When CakeConfighub 0.2.0 is released: point `confighub-api` at its release jar (or the CakeConfighub mirror's tag) and delete the stub.
- Locally checked: real mode build PASS; stub mode build PASS (jar entries identical to the real-mode jar, no `cakeconfighub` class inside); an unknown `-Pconfighub_ref` falls back to the stub with a warning.

## What CakeConfighub's API is still missing (as of `2ce2db9`)

Requests 1–4 and the "skip unchanged writes" half of 6 are **done** in CakeConfighub (see its `PROGRESS-shared.md` "CakeCloud hooks"). Left:

0. **Bug found by the two-PC test (CakeConfighub's sync rule, not an API gap): a value the game clamps on apply is pushed back as the instance's own change.** In the first run B's profile had `minecraft:guiScale` = 3. Joining applied it (`applied minecraft:guiScale: 0 -> 3`), but the dev window (854×480) allows GUI scale 2 at most, so the game kept 2. The next Pull (from CakeCloud's `requestPull()`) saw 2 ≠ base 3 and logged `put in minecraft:guiScale: 2` with the current time, so the shared value lost to a window-size clamp, and CakeCloud would carry that to every PC. Wanted: after a live apply, read the value back; if it differs, treat it as "doesn't fit here" (keep the profile's value, base = the profile's entry) instead of a change. The self-test now uses guiScale 2, which fits; logs of that run were in `%TEMP%/cakecloud-twopc/B/run/config/cakeconfighub/shared-log.txt` (replaced by the rerun).
1. **Profile deletions/renames don't travel** (its gap 5). A profile deleted or renamed on one PC comes back from the server on the next sync. Needs a tombstone that `FolderStorage.delete/rename` writes (`deleted: <time>` in the file, or `confighub/deleted.json5` with names + times) and an API to read it; CakeCloud would then delete the server document and the other PCs' copies.
2. **No "profiles changed / sync finished" event** (its gap 6a). CakeConfighub's page re-reads only on its own actions and tab changes, so after a CakeCloud sync from the page the rows show the new values only after a tab change. The same event after CakeConfighub's exit sync would let CakeCloud offer an upload right then (still a press).
3. Nice to have: `CakeConfighubApi.join(...)` or similar is **not** needed by CakeCloud itself (only its self-test uses `SharedSettingsClient.join` by reflection), so nothing to ask there.

## Known gaps (prototype)

- Two instances on one PC syncing at the same moment can race on `cloud/sync-state.json` (the profiles themselves are safe under CakeConfighub's lock). The worst case is an untimed part (groups, marks) going to the server's side.
- The server PUT happens while the profile's lock is held. That is fine on 127.0.0.1, but with a slow real server other games would wait up to CakeConfighub's 5 s lock timeout.
- Pairing codes live in server memory: restarting the server forgets unused codes. Tokens survive.
- The real service (host, Mojang session sign-in, TLS, personal-data rules, sharing with other players) is in the design's "Still open".

## Next (in order)

1. Author's look: start `server\run.cmd --pair "My PCs"`, install the jar with a CakeConfighub 0.2.0 build (the test instance has `cakeconfighub-0.2.0.jar`), pair, join a profile in CakeConfighub, Sync now on its page.
2. First mirror push (the author, through `push_all`): watch the CI run and the `v0.1.0` pre-release.
3. When CakeConfighub adds tombstones (gap 1 above), make deletions/renames travel.
4. When CakeConfighub 0.2.0 is released: build against its jar, drop the stub.

## Commands

- Build + all tests: `cd cakecloud && JAVA_HOME="C:/Program Files/Java/jdk-25.0.4" ./gradlew build` (add `-Pconfighub_stub=true` to build like CI).
- CakeConfighub's mod jar for the dev client: `./gradlew :confighub-api:buildConfighubMod` (runs by itself before `runClient`).
- Server only: `./gradlew :server:test`, run it: `server\run.cmd --pair "My PCs"` (data in `server/run-data/`, git-ignored).
- Two-PC test: `python cakecloud/tools/twopc_test.py` (from the main folder; waits for the dev-client lock; about 6 minutes).
- One self-test: `python tools/multiloader/smoke.py cakecloud 1.20.4 fabric --world=docs/multiloader/smoke-world "--done=cakecloud self-test done" --jvm=-Dcakecloud.selftest=commands --jvm=-Dcakeconfighub.sharedDir=<scratch> --jvm=-Dcakecloud.dir=<scratch>` (take the lock first).
