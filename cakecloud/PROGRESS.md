# CakeCloud prototype: progress (updated 2026-12-03)

Hand-over notes. Spec: `docs/cakecloud-design.md` (C1–C7), ADR 0018 + `docs/cakeconfighub-shared-settings-design.md` (profile format). Full reference: `AGENTS.md`. The folder is **uncommitted and not on the `.gitignore` whitelist** (the author's call).

Rules:
- Work only in `cakecloud/`.
- Never use the real `%APPDATA%/.cake`.
- Network only on 127.0.0.1.
- Dev-client lock `F:/cake-worktrees/.devclient.lock`: `mkdir` it before starting a client, remove it after.
- Stop every server you start.

## Status at a glance

| Part | State |
|---|---|
| Kit scaffold (Fabric 1.20.4 only) + Apache-2.0 `LICENSE`/`NOTICE` | built |
| `confighub-api/`: CakeConfighub core from `git archive cakeconfighub-shared` (S1, `4e41d23`), compile-only | built |
| Server (`server/`) | built, **ServerTest 14/14 PASS**. Fixed a bug found by the tests: pairing codes were stored with their dash but looked up without it, so no code ever worked |
| Protocol, JSON, merge, sync over CakeConfighub's `Storage` | built, **core tests 29/29 PASS** (ApiJsonTest 6, ProfileMergeTest 6, CakePathsTest 3, SyncTest 10, LangTest 4) |
| Lang en_us / zh_cn / zh_tw (42 keys each) | `LangTest` PASS |
| Fabric mod: screen, `/cakecloud`, Mod Menu, page action, self-test | built; **self-test PASS in all three two-PC runs** |
| Two-PC harness `tools/twopc_test.py` | **21 PASS, 0 FAIL** (2026-12-03) |
| README.md / AGENTS.md | written |

### Two-PC run (dev clients)

Last run 2026-12-03: **21 PASS, 0 FAIL**. Logs and profiles are in `%TEMP%/cakecloud-twopc/` (`pcA.log`, `pcB.log`, `pcA2.log`, `A/cake`, `B/cake`, `server-data`). The server was stopped and the lock released.
- **pcA, 18 in-game checks PASS:** commands, translations, API 2 found, page action registered, pairs through the screen, fov 95 changed through CakeConfighub's storage, Sync now on the screen; the server has it with no device-only values.
- **pcB, 24 PASS:** its own Cake folder and device id; pairs; `/cakecloud sync` → fov 95 arrived; only B's device section; its own guiScale 3 reached the server; `requestPull` was called.
- **pcA2, 16 PASS:** "Sync now" pressed through CakeConfighub's page action list → guiScale 3 arrived on A; A's device section unchanged.
- **File checks afterwards:** both profiles hold both changes, each keeps only its own device section (render distance 10 / 6), the server's copy has no device part or device id, the server stores only token hashes.
- After the run, one line changed: a new profile's settings now count in "sent/received" (was 0). Unit tests rerun PASS; the two-PC test wasn't rerun for it.

## What changed on 2026-12-03 (second agent)

- CakeConfighub S1 (`4fbb1d1` + `4e41d23` on `cakeconfighub-shared`) **has a storage API**. CakeCloud now uses it, and its own profile-file code (`local/ProfileFolder`, which had its own lock, incompatible with CakeConfighub's OS file lock) is **deleted**.
- `CakePaths` now finds the Cake folder exactly as CakeConfighub's `SharedDirs` does:
  - `-Dcakeconfighub.sharedDir` = the Cake folder itself, not `confighub/`;
  - the picked folder comes from `shared.json5` key `folder`.
- The reflection probe `mc/ConfighubLink` is replaced by core `confighub/Confighub` (reflection only for `API_VERSION`) + `ConfighubProfiles`.
- **Design choice: no `registerStorage`.** CakeCloud syncs the shared folder (CakeConfighub's `folder` storage) on a press and then calls `requestPull()`. A registered storage would be read at game start, which means network at start (against C5). It would also need CakeCloud in every instance, and CakeCloud is Fabric 1.20.4 only. Recorded in `AGENTS.md`; flag it to the author.

## What CakeConfighub's API is missing (as of `4e41d23`)

These are needed by CakeCloud. Never edit CakeConfighub; these are requests for its S2+ agent.

1. **A public way to open the instance's shared-folder storage.**
   - CakeCloud uses `io.github.harrythecake.cakeconfighub.shared.Storages.open(Storages.FOLDER, <Cake folder>)`, which is outside the `api` package.
   - Wanted: `CakeConfighubApi.openStorage()` (the instance's storage) or `folderStorage()`, plus `cakeFolder()` (the resolved Cake folder) so CakeCloud needn't mirror `SharedDirs`.
2. **Replacing a profile's whole content inside `Storage.update`.**
   - `Profile.unreadable` / `Profile.extra` are package-private, so CakeCloud copies them by reflection (`ConfighubProfiles.copyInto`).
   - Wanted: `Profile.replaceWith(Profile)`, or a `Storage.update` that takes a `UnaryOperator<Profile>`.
3. **The Shared settings page (S2) must show `Storages.actions()`.** CakeCloud registers "CakeCloud: Sync now" (label key `cakecloud.action.sync`), but no page shows it yet.
4. **`requestPull()` must be taken by a tick (S2).** CakeCloud calls it after a sync that changed profiles; nothing takes it yet.
5. **Profile deletions/renames don't travel.** A deleted profile comes back from the server on the next sync. A tombstone (`deleted: <time>` or a list of deleted names in the Cake folder) would let CakeCloud delete it everywhere.
6. Nice to have: a "profiles changed" listener (so the page refreshes after a sync), and `Storage.update` that skips the write when nothing changed (today it always rewrites the file).

## Known gaps (prototype)

- Two instances on one PC syncing at the same moment can race on `cloud/sync-state.json` (the profiles themselves are safe under CakeConfighub's lock). The worst case is an untimed part (groups, marks) going to the server's side.
- The server PUT happens while the profile's lock is held. That is fine on 127.0.0.1, but with a slow real server other games would wait up to CakeConfighub's 5 s lock timeout.
- Pairing codes live in server memory: restarting the server forgets unused codes. Tokens survive.
- The real service (host, Mojang session sign-in, TLS, personal-data rules, sharing with other players) is in the design's "Still open".

## Next (in order)

1. When CakeConfighub S2 lands, rerun the two-PC test against the newer branch (`./gradlew build` picks up `cakeconfighub-shared` automatically; pin with `-Pconfighub_ref=`). Check the page shows the action, and that `requestPull` applies values in game.
2. Replace the reflection in `ConfighubProfiles.copyInto` and `Storages.open` once CakeConfighub offers items 1–2 above.
3. Author's look: start `server\run.cmd --pair "My PCs"`, install the jar with a CakeConfighub 0.2.0 build, pair, Sync now.

## Commands

- Build + all tests: `cd cakecloud && JAVA_HOME="C:/Program Files/Java/jdk-25.0.4" ./gradlew build`
- Server only: `./gradlew :server:test`, run it: `server\run.cmd --pair "My PCs"` (data in `server/run-data/`, git-ignored).
- Two-PC test: `python cakecloud/tools/twopc_test.py` (from the main folder; waits for the dev-client lock; about 5 minutes).
- One self-test: `python tools/multiloader/smoke.py cakecloud 1.20.4 fabric --world=docs/multiloader/smoke-world "--done=cakecloud self-test done" --jvm=-Dcakecloud.selftest=commands --jvm=-Dcakeconfighub.sharedDir=<scratch> --jvm=-Dcakecloud.dir=<scratch>` (take the lock first).
