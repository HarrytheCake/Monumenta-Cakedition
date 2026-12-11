# Cakedition Updater — agent reference

Client-only mod (`cakeupdater`, package `io.github.harrythecake.cakeupdater`) for **Fabric and NeoForge on Minecraft 1.20.4, 1.21.1 and 26.1.2** (Cake multiloader layout, see "Multiloader status"). The Cakedition pack ships the Fabric 1.20.4 jar. It does three things:

1. **Modpack updates (packwiz).** It tells the player in chat when the published packwiz pack has changed. When the player chooses, it runs packwiz-installer **after the game closes**, in a terminal window, and then asks the player to start the game again. It never restarts the game itself; that's a deliberate design decision.
2. **Resource pack updates (Modrinth).** It tells the player in a **separate** chat message when a newer version of an enabled Modrinth resource pack exists. On click, it downloads the new version and reloads resources **live**, with no restart.
3. **Backups (1.4.0+).** It saves the server list and configs from before every modpack update, however the update happened (this mod, Prism's pre-launch packwiz, or a launcher updating a `.mrpack`), and lets the player restore them from a chat message after the update, Mod Menu or `/cakeupdater backups`.

The mod ships inside the Monumenta Cakedition pack as `pack/mods/cakeupdater.pw.toml`, a metafile pointing at the jar on this repo's GitHub release (`HarrytheCake/CakeUpdater`, built by CI). No built jar is committed anywhere. Other modpacks can reuse it through its config file.

1.5.0 adds, on top of those three:
- **Urgent updates.** The published pack lists withdrawn versions in `config/cakeupdater/withdrawn.json`; an install on one gets a red notice with the reason on every join and a toast on the title screen. Never forced.
- **In-game changelog.** The pack ships `config/cakeupdater/changelog/<version>/<lang>.md`; the "Modpack updated" message shows what every version the update brought changed, with a [Changelog] screen.
- **Memory warning.** One chat warning when the game's max heap is outside 3–12 GB (configurable).

1.6.0 (user's request 2026-10-29, `docs/adr/0004`): **updates come from Modrinth first**, so they count as Modrinth downloads; then GitHub, then GitLab. The `.mrpack` carries the packwiz pack (`config/cakeupdater/packwiz/`, added by `tools/mrpack.py`), so the helper rebuilds it on disk and runs packwiz-installer as before. Also: the bootstrap runs with `--bootstrap-no-update` once `packwiz-installer.jar` exists, so an update needs no GitHub API call.

1.7.0 (user's request 2026-11-03; tested in game by the user the same day: import, icon, guide line): **import from another install** ("moving in", `MoveIn`): a join message offers it each start until turned off; the player picks their old `.minecraft` in the system's folder window and gets options.txt (whole), UMM's settings and locked slots, Monumenta Addons, Xaero's waypoints and map, new servers, and their ChatPlus setup converted for CakeChat (`ChatPlusImport`, moved here from CakeChat 0.3.0). Every replaced file goes into an "import" backup first. Also in 1.7.0: a **mod icon** (`assets/cakeupdater/icon.png`, 128 px pixel art: the family's layered cake on a brown tile with a green download badge) and the **guide line** (`GuideNotice`): on the first launch and once after every pack update, chat points to the pack guide's "Cakedition's own mods" chapter with [Open the guide] (`/cakebook open cakedition/cake/index`).

1.9.0 (2026-11-25, roadmap "GitLab"; released by CI 2026-12-10, GitHub + GitLab; in pack 2.9.0 as 1.9.1, 2026-12-12; `506b235`): `packwiz.github` = `first` / `last` / `never` puts GitHub's pack addresses first (as before), after GitLab, or leaves them out; with `last`/`never` the `.mrpack`'s large linked files come from GitLab's copy of the same commit too. On CakeConfighub ("Pack updates → Download from GitHub"). See "GitHub's place". Unit tests only (48 in all); no end-to-end run yet.

1.9.0 also (2026-12-07, author's request; **for a later pack release**, not 2.8.x): **Monumenta's music pack** from its own site (`files.playmonumenta.com`, not on Modrinth or CurseForge; the Official Monumenta Modpack bundles the zip in its `.mrpack`). A join message offers it while it's missing (until [Don't show again]), an update line shows while it's on and the server has another file, and `/cakeupdater music` gets it, updates it or turns it on. Downloaded only on a press, turned on above every pack, resources reload live. Fabric 1.20.4 only (other targets: core code, no wiring). See "Music pack". **Before the pack ships it: ask Monumenta** (our players' downloads would hit their file server; the pack is CC BY-SA 4.0, credits in its `CREDITS.txt`).

1.8.0 (2026-11-24, for pack 2.7.0; the user's game test of the 1.20.4 items OK 2026-11-24): the import folder window frees the cursor (`ImportPickScreen`), the import list is [✔]/[✘] per line (lines that replace a file the player has start unticked), Xaero folders are merged instead of replaced, auto backups every 30 minutes of play (incl. Xaero/CakeMap waypoint lists) and the backup-name fix. Also in it: `/cakeupdater reload` and the CakeConfighub config map + `cakeconfighub:reload` hook (inert without CakeConfighub). Picker screen, toggles and the tick hook are Fabric 1.20.4 only; the other targets have the core changes.

## Files

Cake multiloader layout (kit: `tools/multiloader/README.md` in the main repo; `settings.gradle`, `build.gradle`, `buildSrc/`, `gradlew*`, `gradle/` and `<mc>/version.properties` are the kit's: re-run `apply_kit.py`, don't edit them here). Mojang names everywhere.

```
updater/
├── gradle.properties       # mod_id, mod_name, mod_version, mod_group (+ Gradle memory settings)
├── .github/workflows/build.yml  # CI (active only in the standalone CakeUpdater repo); not yet updated for the multiloader build
├── core/                   # plain Java, no Minecraft or loader classes; compiled into every jar
│   ├── src/main/java/io/github/harrythecake/cakeupdater/
│   │   ├── platform/Platform.java, Services.java  # what the loader gives: game/config dir, mod loaded, mod version, mod file
│   │   ├── CakeUpdaterMod.java       # MOD_ID, LOGGER, gameDir(); minecraftVersion(), loader(), cakeditionTarget()
│   │   ├── CakeUpdaterPreLaunch.java # pre-launch tasks: leftover config restore / import, defaults (run(gameDir), once)
│   │   ├── Backups.java              # snapshot on close, update detection, restore, defaults, pruning
│   │   ├── Adoption.java             # .mrpack install's first update: packwiz.json from adoption.json
│   │   ├── Changelog.java            # changelog/<version>/<lang>.md: versions between two, language fallback, parse
│   │   ├── Withdrawn.java            # withdrawn.json next to the published pack.toml: is the installed version withdrawn?
│   │   ├── MemoryCheck.java          # max heap outside the configured range → warn once per setting
│   │   ├── MoveIn.java               # import from another install: scan, stage, apply after close / at pre-launch
│   │   ├── MusicPack.java            # music pack from a web address: find local copy, HEAD/compare, streamed download + checks
│   │   ├── ChatPlusImport.java       # ChatPlus setup → patch for CakeChat's config.json (Gson)
│   │   ├── GuideNotice.java          # first launch / after an update → the guide line, once per pack version
│   │   ├── Config.java               # config/cakeupdater/config.json5 (template + lenient Gson load)
│   │   ├── Net.java                  # shared HttpClient, User-Agent, GET/POST JSON helpers
│   │   ├── UpdateCheck.java          # modpack: is the published pack.toml newer than what is installed?
│   │   ├── MrpackPack.java           # rebuilds the packwiz pack from a .mrpack (run by Helper)
│   │   ├── HelperLauncher.java       # starts Helper in a terminal that outlives the game (per OS)
│   │   └── Helper.java               # standalone main(): waits for game exit, runs packwiz-installer
│   ├── src/main/resources/assets/cakeupdater/  # icon.png, lang/en_us|zh_cn|zh_tw.json (same keys; LangTest checks)
│   └── src/test/java/…       # JUnit 5: ChangelogTest, UrgentAndMemoryTest, ModrinthUpdateTest, MoveInTest, ChatPlusImportTest, GuideNoticeTest, LangTest
└── <mc>/                   # 1.20.4, 1.21.1, 26.1.2: one folder per Minecraft version
    ├── common/src/main/java/io/github/harrythecake/cakeupdater/
    │   ├── CakeUpdater.java          # client side for both loaders: init(), event hooks, command(), all chat text
    │   ├── ResourcePackUpdater.java  # resource packs: Modrinth lookup, download, swap, reload
    │   ├── MusicPacks.java           # 1.20.4 only: music pack offer/update line, /cakeupdater music, swap + reload
    │   ├── BackupsScreen.java        # backups list with restore buttons (Mod Menu / NeoForge Config / /cakeupdater backups)
    │   ├── ChangelogScreen.java      # scrollable changelog (/cakeupdater changelog, the [Changelog] button)
    │   └── SelfTest.java             # dev self-test (-Dcakeupdater.selftest=1), see Testing
    ├── fabric/               # CakeUpdaterFabric (client entrypoint: Fabric API events → CakeUpdater), FabricPreLaunch
    │                         # (preLaunch), ModMenuEntry, FabricPlatform, fabric.mod.json (depends on fabric-api)
    └── neoforge/             # CakeUpdaterNeoForge (@Mod: NeoForge events → CakeUpdater, config screen), EarlyStart
                              # (mixin config plugin = pre-launch), NeoForgePlatform, cakeupdater.neoforge.mixins.json,
                              # META-INF/mods.toml (1.20.4) / neoforge.mods.toml; 1.20.4 also mixin/ClientPacketListenerMixin
```

`Helper` must stay **plain Java**: no Minecraft, loader or Gson classes, and no references to other mod classes except `MrpackPack`. It runs in a separate JVM with only a temp copy of the mod jar on the classpath.

## Runtime flow

Event names below are Fabric API's; the NeoForge equivalents are in "Multiloader status".

### Modpack update
```
ClientPlayConnectionEvents.JOIN (every join)
 └─ UpdateCheck.runAsync(config.packwiz)     (background; the first source that answers wins)
     ├─ 1. Modrinth (packwiz.modrinth() set + pack-version.txt known):
     │     GET api.modrinth.com/v2/project/<p>/version?loaders=["<running loader>"]&game_versions=["<mc>"]
     │     → newest version_type "release" with a .mrpack primary file; available = Changelog.compare(it, installed) > 0;
     │       Result.mrpack = {versionId, url, sha512}, remoteHash = "modrinth:<versionId>"
     ├─ 2. each packwiz.packUrls() (packUrl, then fallbackUrls: GitHub, then GitLab): GET pack.toml
     │     ├─ packwiz.json exists → available = packFileHash.value != sha256(pack.toml)
     │     ├─ else pack-version.txt exists → available = its text != pack.toml `version`
     │     └─ else → not available (unknown install);  Result.packUrl = the address that answered
 │   └─ update available + pack-version.txt known → GET <pack.toml folder>/config/cakeupdater/withdrawn.json at each
 │      address in turn (404 / bad JSON everywhere = nothing withdrawn); installed version listed → urgent
 └─ chat: "[<prefix>] Modpack update available (a → b) [Click to update]"   (once per remote hash)
     urgent instead: red "Urgent update: version a was withdrawn. Please update to b." + the reason line, EVERY join
CLIENT_STARTED → the same check; urgent → SystemToast (PERIODIC_NOTIFICATION) on the TitleScreen, once per start
      └─ /cakeupdater            → two buttons:
           ├─ /cakeupdater onclose  → updateOnClose = true   (+ [Cancel] → /cakeupdater cancel)
           └─ /cakeupdater now      → updateOnClose = true; client.tell(disconnect + stop)
ClientLifecycleEvents.CLIENT_STOPPING
 └─ if updateOnClose → Adoption.adopt(gameDir)   (only if packwiz.json is missing and adoption.json exists; see below)
                     → HelperLauncher.launch(gameDir, latest.mrpack, packUrls (the one that answered first), language, prefix)
                       (on Windows a source with & ^ | < > % " is left out: it would pass through cmd)
      1. copy mod jar → %TEMP%/cakeupdater-helper-*.jar   (so the update can replace the real jar)
      2. Windows: cmd /c start "<prefix> Updater" java.exe -cp <copy> Helper <pid> <gameDir> <url> <lang> <prefix>
                  [--mrpack <url> <sha512>] [--fallback <url>]...
         macOS:   temp .command script → open -a Terminal <script>
         Linux:   temp .sh script → first terminal on PATH (see LINUX_TERMINALS); none / Flatpak → run headless
Helper.main
 1. wait for the game PID to exit (+2 s for Windows file locks)
 2. delete old cakeupdater-helper-* temp files
 3. .minecraft/packwiz-installer-bootstrap.jar missing → print where to get it, exit 1 (never downloaded)
 4. for each source until one finishes (exit 0), saying which in the window:
     a. Modrinth: download the .mrpack, check sha512, MrpackPack.rebuild into %TEMP%/cakeupdater-pack-* (see below)
        → <that folder>/pack.toml; the folder is deleted afterwards
     b. the pack.toml URL, then each --fallback
    java -jar packwiz-installer-bootstrap.jar [--bootstrap-no-update] -s client <pack.toml path or URL>
    (GUI mode: optional-mod dialog works; --bootstrap-no-update when packwiz-installer.jar is already there)
 5. print "Update finished! Start Minecraft again…" (or failure + exit code); wait for Enter
    no console → JOptionPane dialog instead
```

### GitHub's place (1.9.0, `packwiz.github`)
`Config.Packwiz.packUrls()` orders the addresses through `MrpackPack.orderByGitHub` (GitHub = github.com, *.github.com,
*githubusercontent.com, read from the text since linked file names may hold spaces). The helper gets `--github last|never`
(nothing for `first`), which `MrpackPack.rebuild` uses for `url:` lines: a raw.githubusercontent.com link
`/OWNER/REPO/REF/PATH` also has its copy at `gitlab.com/OWNER/REPO/-/raw/REF/PATH` (the pack is pushed to both, same
commits); each address is tried in order until one gives the right sha256. **What "never" can't avoid yet:** mod jars a
pack's metafiles link from GitHub releases (our own mods: until they're on Modrinth or another host, packwiz-installer
downloads them from GitHub), and packwiz-installer itself when `packwiz-installer.jar` is missing (the bootstrap fetches
it from GitHub). Unit tests: `GitHubPreferenceTest`. Not tried end to end yet (needs a pack release with linked files).

### Updating from the `.mrpack` (1.6.0+, `MrpackPack`)
`tools/mrpack.py` puts the packwiz pack in the `.mrpack` at `overrides/config/cakeupdater/packwiz/`: `pack.toml`, `index.toml`, every `*.pw.toml` at its pack path, and `files.tsv` = one line per other pack file: `<path>	<sha256>	mrpack:<zip entry>` (bundled override; preserve=true files are at their `config/cakeupdater/defaults/` entry) or `	url:<url>` (files over 1 MB, i.e. the Paperbox zips, linked from raw.githubusercontent.com at the commit that last changed them). `rebuild` writes the metadata and every file into the work folder, checking each against its sha256; a `url:` file the install already has with the right hash is copied from the game folder, so only changed ones are downloaded. Paths that would land outside the work folder are refused. packwiz-installer reads a local `pack.toml` path (checked 2026-10-29: plain path and `file:` URL both install fully). A `.mrpack` without `files.tsv` (built before 1.6.0) fails the Modrinth source, and the helper goes on to GitHub.

### Adoption (1.4.1+): a `.mrpack` install's first update

packwiz-installer only manages files listed in its own `packwiz.json`, which a `.mrpack` install doesn't have. Read in its source (`DownloadTask.kt`, `UpdateManager.kt`) and reproduced end to end on 2026-10-28, its first run there:
- leaves a jar the pack has since renamed (a mod update) and adds the new one: **two copies of a mod, Fabric won't start**;
- leaves mods the pack removed;
- opens the optional-mod window with the pack's defaults, and deletes an optional mod the player had on unless they tick it again.

So `tools/mrpack.py` ships `config/cakeupdater/adoption.json` = `{"files": {<index path>: <packwiz.json cachedFiles entry>}}` for every file the `.mrpack` installs: `hash` (the index's sha256), `linkedFileHash` + `cachedLocation` for metafiles, `isOptional` for optional ones (not `servers.dat`: the `.mrpack` puts it in defaults). `Adoption.adopt` writes `packwiz.json` from it: optional files are on (`optionValue: true`) when their file exists, else `{isOptional: true, optionValue: false}` (what packwiz-installer itself stores for an off option). **No `packFileHash`**, so `UpdateCheck.installedIdentity` stays `version:…` until packwiz-installer finishes and writes the hash; a failed update can't pass for a done one. Once `packwiz.json` exists, adoption never runs again.

### Backups (server list and configs)
```
CLIENT_STOPPING (every close, before the updater starts)
 └─ Backups.snapshot(): servers.dat + config/** → cakeupdater-backups/last-close/ (only changed files, by size + mtime;
    deleted files removed). Skipped: config/yosbr/, cakeupdater/pack-version.txt, cakeupdater/defaults/,
    caketext/models/, caketext/exports/ and *.sparkprofile (since 2026-11-12), and any file over 4 MB (caches such
    as mid/items.json).
onInitializeClient (every start)
 └─ Backups.detectUpdate(UpdateCheck.installedIdentity, pack-version.txt, keep)
     identity = "packwiz:<packwiz.json hash>" or "version:<pack-version.txt>"; kept in cakeupdater-backups/state.properties
     changed since the last start → last-close/ is moved to cakeupdater-backups/<yyyy-MM-dd_HH-mm-ss>/ (kind=update, from, to)
 └─ JOIN (once): chat "Modpack updated (a → b)…", then up to 5 changelog items (all versions after a up to b,
    newest first) + "…and N more", then [Changelog] [Restore server list] [Restore configs] [Backups]
    (the changelog rides on this message, so it needs backups.enabled; a → a, or an unknown b, shows none)
/cakeupdater restore servers <backup>  → copied back now (JoinMultiplayerScreen re-reads servers.dat when opened)
/cakeupdater restore configs <backup>  → cakeupdater-backups/restore-configs.txt + a shutdown hook: copied back after
                                        the game has closed and mods have saved; [Close Minecraft now] [Cancel]
CakeUpdaterPreLaunch                  → applies a restore the hook couldn't (crash/kill), then copies
                                        config/cakeupdater/defaults/** into the game folder where missing
```
- Every restore first saves the files it replaces in a `kind=restore` backup. Restoring configs only overwrites files the backup has.
- Pruning keeps the newest `backups.keep` of each kind, so restores never push out a pre-update backup.
- **Auto backups** (2026-11-12, user: "every 30 minutes of play"; Fabric 1.20.4 only so far, other targets have the core code but no tick hook): `END_CLIENT_TICK` → `CakeUpdater.onClientTick` counts ticks while `client.level != null && !client.isPaused()`; every `backups.autoMinutes` (default 30, 0 = off) `Backups.autoBackup()` runs on `Util.ioPool()` and makes a `kind=auto` backup of `autoFiles()`: servers.dat, config/** (the snapshot rules), options.txt, Xaero waypoint lists (`xaero/minimap/**/mw*.txt`, `XaeroWaypoints/**/mw*.txt`) and CakeMap `cakemap/**/waypoints.json`; never map tiles. Skipped when byte-identical to the newest auto backup. `backups.keepAuto` (default 6) are kept, pruned apart from `keep`. The tick count is saved in `state.properties` (`autoTicks`) on close, so short sessions add up. Restored like any backup (servers now, the rest after close, so waypoints come back too). Measured 2026-11-12: dev instance about 0.3 MB per backup, the test instance under 1 MB once spark profiles and CakeText exports are skipped. Unit tests `AutoBackupTest`; dev run with `autoMinutes: 1` made one after a minute (PASS).
- **Backup names** (fix 2026-11-12): within one second the suffix is above every name of that second still there (`freeBackupName`), and `list()` sorts with `BY_AGE` (`…_10` after `…_9`); before, a name freed by pruning was reused, sorted as older and pruned at once.
- The `.mrpack` (`tools/mrpack.py`) ships `servers.dat` as `config/cakeupdater/defaults/servers.dat`, so a launcher's update never replaces the player's list. packwiz keeps it at the root with `preserve = true`.
- The first start with 1.4.0 only records the pack; there's nothing to back up yet.

### Changelog files (1.5.0+)
`config/cakeupdater/changelog/<version>/<lang>.md`, shipped in the pack, every version's folder kept forever (a player who skips versions sees them all). Lines: `**Heading**` or `## Heading` → heading; `- item` / `* item` → item (only these appear in chat); anything else → plain text; `---` dropped; links become their text, `**` and backticks are removed. Versions sort by their numbers (`2.10.0` > `2.9.1`, `2.3.0-beta` < `2.3.0`). Language: the game's, then `zh_hk → zh_tw`, any `zh_* → zh_cn`, then `en_us`. The pack's CI (`.github/workflows/mrpack.yml`) puts `en_us.md` + `zh_cn.md` of the released version at the top of the GitHub release notes.

### Withdrawn versions (1.5.0+)
`config/cakeupdater/withdrawn.json`: `{"<version>": {"en_us": "<reason>", "zh_cn": "…", "zh_tw": "…"}}` (a plain string means English; `{}` means no reason). Always read from the **published** pack (the folder of `packwiz.packUrl`), never the local copy, so a version can be withdrawn after release. Urgent only when an update is available. Reason language: same fallback as the changelog, else any reason given.

### Memory warning (1.5.0+)
First join of each start: `Runtime.maxMemory()` in MB vs `memory.minGb` (with 5 % room: `-Xmx3G` reports a little under 3072 MB) and `memory.maxGb`; `0` = no limit. Warned values are kept in `config/cakeupdater/memory-warned.txt`, so the same setting warns once; back in range deletes it.

### Import from another install (1.7.0+, `MoveIn`, `ChatPlusImport`)
```
JOIN (first of each start) → MoveIn.takeDone: "Imported N files from <old>. What they replaced is in the backup of <date>. [Backups]"
                           else, unless config/cakeupdater/import-offer-off.txt or a staged import exists:
                           "Coming from another pack or launcher? …"  [Import from my old .minecraft] [Don't show again]
/cakeupdater import       → TinyFileDialogs.tinyfd_selectFolderDialog on its own daemon thread (LWJGL tinyfd ships with
                           Minecraft; starts in the launcher's instances folder; can open behind a fullscreen game)
                           1.20.4 only so far (2026-11-12, 1.8.0): next frame (the chat screen closes after the
                           command) ImportPickScreen opens (frees the cursor; no close button, Esc ignored; says Alt+Tab),
                           fullscreen is left, then the window opens; when it returns the screen closes and fullscreen
                           comes back. Why: in play the cursor was locked, and while the window is open Windows disables
                           the game (it owns the window when the game was in front), so Esc did nothing (a player's report).
                           Dev test: smoke.py --world + -Dcakeupdater.selftest=pick | pickfull (something outside closes
                           the window: Cancel, or a WM_CLOSE script); PASS both 2026-11-12. After leaving fullscreen the
                           window isn't in front (Alt+Tab, as the screen says).
                         → MoveIn.gameFolder: a picked instance folder → its .minecraft / minecraft; this install → refused
                         → MoveIn.scan: options.txt, config/unofficial-monumenta-mod.json, config/monumenta/lockedSlots.json,
                           config/fma.json, XaeroWaypoints/ XaeroWorldMap/ xaero/, servers.dat, and (CakeChat loaded +
                           ChatPlusImport.worthImporting) the newest config/chatplus/chatplus-v*.json
                         → chat list + [Import these] [Cancel]  (servers: only addresses we don't have, ignoring case)
                           1.20.4 (2026-11-12, 1.8.0): every line is a [✔]/[✘] toggle (/cakeupdater import toggle <n>);
                           starts ticked unless MoveIn.replaces (a file we already have: options.txt, UMM, locked slots,
                           fma, CakeChat's config for ChatPlus), which shows "(replaces yours)"; only ticked lines are
                           imported; nothing ticked = nothing happens. Other targets: still the whole list.
                         → Xaero (core, all targets since 2026-11-12): never replaced. mw*.txt waypoint lists under
                           XaeroWaypoints/ or xaero/minimap/ are merged (MoveIn.mergeWaypoints: ours unchanged, theirs added
                           when name + x,y,z is new, older sets: line gets their set names; ours saved in the import backup
                           first); other Xaero files are copied only where we have none; *.lock never. Why: a player's
                           waypoints were replaced by an old install's list (the import replaced whole files).
                           Dev test: -Dcakeupdater.selftest=importlist (PASS 2026-11-12).
/cakeupdater import confirm → Backups.newImportBackup(label) (kind=import, from = the old instance's folder name)
                           → servers: our servers.dat saved into it, new entries added now (ServerList + NbtIo)
                           → ChatPlus: ChatPlusImport.convert(setup, GUI height now) → patch + CakeChat keys
                           → cakeupdater-backups/import.json {source, backup, copy[], cakechat, keys}; offer turned off
                           → [Close Minecraft now] [Cancel]
shutdown hook (shared with config restores; after every mod saved) or, if that didn't run, CakeUpdaterPreLaunch
                         → MoveIn.apply: each copy path (files, or every file in a folder) → saved into the import backup
                           if ours exists (first copy only), then copied over; CakeChat's config.json merged with the
                           patch (objects key by key, windows replaced); ChatPlus keys set in options.txt
                           (key_key.cakechat.peek / .hide); import.json deleted last; import-done.properties for the join
/cakeupdater import cancel → import.json deleted (servers already added stay; the import backup has the old list)
/cakeupdater import off    → import-offer-off.txt
```
- **What and why** (user's choices 2026-11-03): the whole options.txt (video settings and resource packs too), UMM settings + locked slots, Monumenta Addons, Xaero's waypoints and map, server list (merge, never removes). ChatPlus's tabs replace CakeChat's (same rule as CakeChat's old import: only when the setup gives more than one All tab). The old install is only read.
- **Why after close:** Minecraft, UMM, Xaero and CakeChat keep these in memory and write them back (Xaero on world leave / exit, options.txt on change). Copying while running would be overwritten. The server list is the exception: Minecraft re-reads it whenever the multiplayer screen opens.
- **Import backups** hold files outside `config/` too (options.txt, Xaero). Restoring any backup now copies back every file in it except `backup.properties` and `servers.dat` (paths are checked to stay inside the game folder), so the screen's "Configs" button restores those too. Pruning keeps `backups.keep` per kind: update, restore, import.
- ChatPlus conversion rules (unchanged from CakeChat's M4): newest `chatplus-v<version>.json` by version number; 2.7+ rules in `settings[]` (several → `(?:a)|(?:b)`), 2.5 on the tab; match-all → `""`, anything else → `^(?:p)$`; invalid patterns skipped, `formatted: true` listed; windows from `renderer` (y = bottom edge from the top → `bottom` = GUI height − y, clamped), disabled windows skipped, none → CakeChat's stay; history, compact, timestamps, scroll, find; peek key (unless ChatPlus's default P) and hide key (no modifier). The patch uses CakeChat's `ChatConfig` field names: keep them in step.

### Guide line (1.7.0+, `GuideNotice`)
First join of each start (after the update and memory messages, before the import offer): `GuideNotice.check(gameDir, pack-version.txt, cakebook loaded)`. Shown only when CakeBook is installed **and** the pack ships `cakebook/books/cakedition/en_us/cake/index.md` (so another pack using this mod never sees it). `config/cakeupdater/guide-shown.txt` holds the version it was last shown for: missing → WELCOME ("Welcome to Monumenta Cakedition! …"), different → UPDATED ("The pack was updated. …"), same → nothing. The button runs CakeBook's client command `/cakebook open cakedition/cake/index`. An unknown version counts as "?".

### Resource pack update
```
JOIN → snapshot enabled pack names (render thread) → ResourcePackUpdater.check (background)
 1. sha1 of each enabled file/*.zip (cached by size + mtime)
 2. POST /v2/version_files {hashes, algorithm: sha1} → which zip is which Modrinth version
 3. per configured project: GET /v2/project/{p}, GET /v2/project/{p}/version?game_versions=[…]
    newest allowed version_type, by date_published; pending if newer than installed
 → chat per pack: "[<prefix>] Resource pack update: <title> a → b [Update resource pack]"   (once per pending set)
/cakeupdater resourcepacks → ResourcePackUpdater.apply
 1. download to resourcepacks/<file>.part, check sha512, move into place (skip if already present + valid)
 2. render thread: PackRepository.reload(); replace old "file/x.zip" with the new one AT THE SAME INDEX;
    setSelected(); options.updateResourcePacks(repository)  → saves options.txt + reloads
```
The old zip is **kept, disabled**. packwiz-installer manages that file: deleting it would make the installer download it again. The next pack release that bumps the metafile removes it.

### Music pack (1.9.0, `MusicPack` core + `MusicPacks` 1.20.4)
```
JOIN (first of each start, after the import offer; musicPack.enabled, an address, a plain .zip fileName)
 └─ background: local = resourcepacks/<fileName>, else the first zip whose pack.mcmeta description contains `match`
    (a copy got elsewhere, e.g. MonumentaMusicPack3.7.0.zip); missing + music-offer-off.txt → nothing;
    there but turned off → nothing (the player's choice)
    HEAD <url> → Remote {ETag, Last-Modified, Content-Length}
    status: MISSING | CURRENT | UPDATE
      config/cakeupdater/music-pack.json (what we downloaded: url, file, ETag, Last-Modified, size, our file's size+mtime)
      describes the local file → same ETag (else Last-Modified + size, else size) = CURRENT
      else (not ours) → same size as the server's = CURRENT (recorded as ours), else UPDATE
 → chat: MISSING "Monumenta's official music pack … (161 MB)" [Download music pack] [Don't show again]
         UPDATE  "Monumenta Music Pack update available (you have v3.9.0, … MB)" [Update music pack]
/cakeupdater music → the same check, then:
    MISSING/UPDATE → stream to resourcepacks/<fileName>.part (progress in the action bar every 5 %), check: size =
      Content-Length, a zip with pack.mcmeta (else deleted, red line)
      → the target is on (its zip is open: sounds stream from it; Windows can't replace it) → reload without it first
      → move .part over the target (retries up to 5 s) → reload with it at the same place (new: on top of the list);
        a copy with another name is turned off and left in the folder → record music-pack.json → "… is on" + volume tip
      → on failure the old copy goes back on
    CURRENT → "up to date", or turned on if it was off
/cakeupdater music off → music-offer-off.txt
```
- No hash is published, and Monumenta replaces the file at the same address on each release, so "newest" = the server's identity (ETag) compared with ours. The live server sends an ETag (nginx, `"<mtime>-<size>"`).
- The download is data, not code (same as resource-pack updates); only on a press. Monumenta's server gets one HEAD per start (the first join) while the offer or update line can show.
- Default address only while `packwiz` is Cakedition's (`Config.musicUrl()`); another modpack gets none unless it sets `musicPack.url`.
- `ResourcePackUpdater` now hashes enabled zips streamed (`UpdateCheck.hashFile`), all targets: it read whole files into memory (160 MB for this pack).
- Volume tip (from the Monumenta wiki): the music plays on the Jukebox/Note Blocks slider; turn Music down.

## Commands (client-side only, never sent to the server)

| Command | Effect |
|---|---|
| `/cakeupdater` | Show the two modpack update options (or "up to date"; or, without the bootstrap jar, [Open game folder] + [Download page]) |
| `/cakeupdater onclose` | Update after the player quits |
| `/cakeupdater now` | Disconnect cleanly, quit, then update |
| `/cakeupdater cancel` | Undo `onclose` |
| `/cakeupdater folder` | Open the game folder (where packwiz-installer-bootstrap.jar goes) |
| `/cakeupdater backups` | Open the backups screen |
| `/cakeupdater changelog` | Open the changelog of this start's update (else every shipped changelog) |
| `/cakeupdater restore servers <backup>` | Restore that backup's server list now |
| `/cakeupdater restore configs <backup>` | Restore that backup's configs when the game closes |
| `/cakeupdater restore cancel` | Cancel a pending config restore |
| `/cakeupdater quit` | Leave the world and quit (the button after scheduling a config restore) |
| `/cakeupdater resourcepacks` | Apply all pending resource pack updates |
| `/cakeupdater music` | Get Monumenta's music pack, or its new version, and turn it on (1.20.4 only) |
| `/cakeupdater music off` | Stop the join message offering it (1.20.4 only) |
| `/cakeupdater import` | Pick the old install's folder and list what can be imported |
| `/cakeupdater import confirm` | Add the new servers now; copy the rest when the game closes |
| `/cakeupdater import cancel` | Cancel a staged import |
| `/cakeupdater import off` | Stop the join message offering the import |
| `/cakeupdater import toggle <n>` | The import list's [✔]/[✘] buttons |
| `/cakeupdater reload` | Read `config/cakeupdater/config.json5` again (also CakeConfighub's `cakeconfighub:reload`) |
| `/cakeupdater help` | Title + one line per subcommand (core `CommandHelp`, common `HelpLines`; `cakeupdater.command.help.*`, en_us/zh_cn/zh_tw); text only, no buttons |

**Name (1.9.0, the Cake command standard, Cakedition ADR 0015, 2026-11-26):** `/cakeupdate` → `/cakeupdater`, **no alias** (author's choice). Every chat button, the NeoForge 1.20.4 `ClientPacketListenerMixin` check (`isOurs`), the self-tests and the lang texts use the new name. Old chat buttons don't outlive the game (chat history, CakeChat's too, is memory only), and the new name only arrives with an update, which needs a restart. Bare `/cakeupdater` keeps showing the update choices in chat (its main function; the backups screen stays Mod Menu's).

The chat buttons are run-command click events with these commands. `CakeUpdater.command()` builds the tree for either loader's client dispatcher (Fabric API's client commands; NeoForge's `RegisterClientCommandsEvent`), which catches them before they're sent to the server (on NeoForge 1.20.4 only with our `ClientPacketListenerMixin`, see Multiloader status). Command feedback goes straight into the chat window (what Fabric's `sendFeedback` does).

## Config: `config/cakeupdater/config.json5`

The mod writes it with comments on first launch (`Config.TEMPLATE`). Gson reads it leniently, so `//` and `/* */` comments are allowed but **trailing commas aren't**. Fields the file leaves out keep the defaults below.

| Key | Default | Meaning |
|---|---|---|
| `chatPrefix` | `"Cakedition"` | Chat prefix `[…]`; also the updater window title |
| `packwiz.enabled` | `true` | Modpack update check on/off |
| `packwiz.modrinthProject` | absent → Cakedition's `Yx4XUCFJ` when `packUrl` is Cakedition's, else none | Modrinth project to update from first (`""` = don't) |
| `packwiz.packUrl` | Cakedition `packwiz` branch `pack.toml` | Published pack.toml URL (after Modrinth) |
| `packwiz.fallbackUrls` | absent → Cakedition's GitLab copy when `packUrl` is Cakedition's, else none | More pack.toml addresses, in order |
| `packwiz.github` | `"first"` | GitHub's place among the pack addresses: `"first"` (as listed), `"last"` (GitLab and other hosts first), `"never"` (no GitHub address; the `.mrpack`'s linked large files come from the GitLab copy of the same commit). Modrinth stays first. Unknown values = `"first"`. (1.9.0, roadmap "GitLab") |
| `resourcePacks[]` | one entry for MonumentaRP | Modrinth packs to keep updated (`[]` = off) |
| `resourcePacks[].enabled` | `true` | |
| `resourcePacks[].modrinthProject` | `"Yj53Rs56"` | Project ID or slug |
| `resourcePacks[].gameVersions` | `[]` | `[]` = the running MC version |
| `resourcePacks[].versionTypes` | `["release"]` | Accepted Modrinth version types |
| `backups.enabled` | `true` | Snapshot on close + backup before updates |
| `backups.keep` | `5` | Backups kept per kind (update / restore) |
| `musicPack.enabled` | `true` | Music pack offer + update line (1.9.0; on CakeConfighub "Pack updates") |
| `musicPack.url` | absent → Monumenta's when `packUrl` is Cakedition's, else none | Its address (`""` = none) |
| `musicPack.fileName` | `"MonumentaMusicPack.zip"` | Its name in resourcepacks/ (plain `.zip` name, else the feature is off) |
| `musicPack.match` | `"Monumenta Music Pack"` | A zip whose pack description contains this counts as it |
| `musicPack.title` | `"Monumenta Music Pack"` | Its name in chat |
| `memory.enabled` | `true` | Memory warning on/off |
| `memory.minGb` / `memory.maxGb` | `3` / `12` | Warn outside this range (`0` = no limit) |
| `memory.guideUrl` | Cakedition install guide | Linked from the warning (`""` = no link) |

The "absent" defaults matter: config files written before 1.6.0 have neither key, and another modpack's config must not start checking Cakedition's Modrinth project. On Windows, `packUrl`, the fallbacks, the `.mrpack` URL and `chatPrefix` pass through `cmd /c start`, so they must not contain `& ^ | < > %`. On macOS and Linux everything is single-quoted (`HelperLauncher.shellQuote`).

## Translations

- In-game text: `Component.translatable("cakeupdater.…")`, with files in `assets/cakeupdater/lang/`. Each button key `k` has a tooltip key `k.hover`.
- **Invariant:** every language file has the same keys and the same number of `%s` in each value.
- The updater window can't use Minecraft's lang system, so `Helper.MESSAGES` holds its own en_us/zh_cn/zh_tw copies. The language comes from `client.options.languageCode`, which the mod passes in. zh_hk uses zh_tw, anything else falls back to en_us, and it also switches to en_us if the console charset can't encode the text.
- To add a language, add a lang JSON **and** a `Helper.MESSAGES` entry.

## Build

```bash
cd updater
JAVA_HOME="C:/Program Files/Java/jdk-25.0.4" ./gradlew build                          # every version and loader + tests
JAVA_HOME="C:/Program Files/Java/jdk-25.0.4" ./gradlew build -Pcake.versions=1.20.4   # one version (+ core)
```
Gradle runs on JDK 25; 1.20.4 compiles with Java 17, 1.21.1 with 21, 26.1.2 with 25. Jars in `build/libs/`: `cakeupdater-<fabric|neoforge>-<mc>-<mod_version>.jar` (6), plus `cakeupdater-<mod_version>.jar` = the Fabric 1.20.4 jar (the pack's file name). Dev client: `./gradlew :1.21.1:neoforge:runClient -Pcake.versions=1.21.1` (run folder `<mc>/<loader>/run/`).

**CI** (`.github/workflows/build.yml`, GitHub only runs it in the standalone `HarrytheCake/CakeUpdater` repo, where this folder is the root): the multiloader workflow since 1.8.0 (same as CakeUI's: JDK 17+21+25, Gradle on 25; checks all six jars + `cakeupdater-<mod_version>.jar`). A push to `main` whose `mod_version` has no `v<mod_version>` release yet creates that release with all seven jars attached and their SHA-256 in the notes. Pushing again with the same version builds but releases nothing.

To release inside the pack:
1. Bump `mod_version` and build/test locally.
2. Commit, then push this folder: `git subtree push --prefix=updater updater main` (from the repo root).
3. Wait for the CI release `v<mod_version>` (https://github.com/HarrytheCake/CakeUpdater/releases).
4. From the repo root: `python tools/packwiz_sync.py github mods HarrytheCake/CakeUpdater v<mod_version> cakeupdater` (the prefix picks `cakeupdater-<mod_version>.jar` from the seven jars). It downloads the release jar, writes `pack/mods/cakeupdater.pw.toml` with its sha512, and runs `refresh`.
5. Commit and push the pack (`tools/push_all.py`). The local `main` publishes to the remote `packwiz` branch.

The pack must only point at a release that already exists, which is why step 4 waits for CI.

## Invariants and gotchas

- **Threading:**
  - Network and hashing run on background threads (`CompletableFuture`).
  - Anything that touches the client (chat, `PackRepository`, options) goes through `client.tell` (26.1: `schedule`) or `client.submit`.
  - Read `getSelectedIds()` on the render thread, before going async.
- **Quitting from a command:** use `client.tell(...)` (always queued; on 26.1 `client.schedule(...)`: 26.1's `execute` runs at once on the render thread), not a direct call. Disconnecting inside the command handler breaks the connection mid-packet.
- **Temp jar copy:** Windows can't replace a jar a running JVM has open. Never run `Helper` from the real mod jar.
- **`java.exe`, not `javaw.exe`:** on Windows, `javaw` has no console. `HelperLauncher.consoleJava()` swaps it.
- **Java's `ProcessBuilder` starts children with no window (`CREATE_NO_WINDOW`).** That's why the Windows branch uses `cmd /c start`.
- **`packwiz.json` `packFileHash`** is exactly `sha256` of the `pack.toml` bytes (verified).
- **Modrinth** expects a project-identifying User-Agent (`Net.USER_AGENT`).
- **Pre-launch must not load Minecraft classes** (they'd load before mixins apply). `CakeUpdaterPreLaunch` (core) runs from Fabric's `FabricPreLaunch` and NeoForge's `EarlyStart` mixin plugin with the game folder passed in; it and `Backups` use their own slf4j logger and `CakeUpdaterMod.MOD_ID`; never `CakeUpdater` (common), `Services` or `Config` there.
- **Adoption is only as good as `adoption.json`:** it must describe exactly the `.mrpack` it ships in. A `.mrpack` without one (the 2.2.0 one, or another pack's) updates the old way, with the problems above.
- **Never restore `pack-version.txt`** or yosbr defaults: the update notice would come back and pack defaults would go stale (`Backups.SKIP`).
- **The mod downloads no code (1.3.0+).** It runs the `packwiz-installer-bootstrap.jar` a packwiz install already has in `.minecraft` (the launcher's pre-launch command needs it). Without it (e.g. a `.mrpack` install), `/cakeupdater`, `onclose` and `now` show [Open game folder] + [Download page] (`Helper.BOOTSTRAP_PAGE`) instead of updating, and `Helper` prints the same advice. Before 1.3.0 `Helper` downloaded bootstrap v0.0.3 itself; this was removed for mod-site rules. Its network use: the update check (Modrinth API, `pack.toml`, `withdrawn.json`), the `.mrpack` and the pack files it links (data, not code) when the player updates, and resource packs the player chooses to update.
- **Logging:** Minecraft's log format omits logger names, so search logs for message text ("Modpack update check", "Resource pack update", "Starting updater").

## Testing

Proven:
- Out of game:
  - update-check cases
  - config parsing (template and a creator's file)
  - the Modrinth check/download against the live API
  - the Windows `cmd /c start` launch with spaces and parentheses in paths
  - Helper end to end with exit code 0
  - the `sh` script quoting
- In game (Windows, Prism): the modpack "update now" flow and the resource pack 6.2.0 → 6.3.0 live swap.

- Adoption end to end (2026-10-28): a 2.2.1 `.mrpack` installed like a launcher does (Iris on, minimap off, a player's own jar, an edited `servers.dat`), then updated by the real bootstrap + packwiz-installer (window mode, as `Helper` runs it) from a locally served pack with the Cakedition Updater jar renamed, Log Begone removed and the version bumped. Without adoption: two Cakedition Updater jars, Log Begone left. With adoption: one jar, Log Begone deleted, Iris kept, minimap still off, the player's jar and server list untouched, no option window, `packFileHash` written.
- `Backups` out of game (2026-10-27, 41 checks in a fake game folder): snapshot skips, incremental sync and deletions, update detection once per change, server and config restore with safety backups, cancel, defaults only when missing, per-kind pruning.

- 1.5.0 out of game (2026-10-28, JUnit, 12 tests): version order, skipped versions newest first, unknown/same versions, zh_tw → zh_cn → en fallback, Markdown parsing, withdrawn lookup and reasons, memory range and warn-once.

- 1.6.0 (2026-10-29): JUnit 19 tests (7 new: config defaults only for Cakedition's own `packUrl`, Modrinth answer parsing and version order, the query URL, cmd-safe arguments, `.mrpack` rebuild with only changed linked files downloaded, refused bad hashes / unsafe paths / pre-1.6.0 pack files / a wrong download). **End to end** with the real helper, bootstrap and packwiz-installer (window mode): a 2.2.3 install (from GitHub at `62d9877`) updated from a locally served 2.3.0 `.mrpack` came out byte-identical to a clean 2.3.0 install, `packFileHash` included; with a wrong sha512 the helper fell back to the next pack.toml address and gave the same result. Not tried: the real Modrinth CDN (the first released pack after this does it), the in-game check against the real Modrinth API.

Not proven:
- the backups chat message, screen and restores in game (the user reported 2026-10-28 that the config backup works)
- 1.5.0 in game: urgent notice + toast, changelog lines + screen, memory warning
- the "update when I close" button
- Terminal.app on macOS
- Linux terminals and Flatpak

**Out-of-game harness:** the plain-Java classes are in `core/` now; run `core/build/classes/java/main` with Gson and SLF4J on the classpath (no Minecraft needed). Call package-private methods by reflection.

## Multiloader status

Ported 2026-11-04 (one build: Fabric + NeoForge × 1.20.4 / 1.21.1 / 26.1.2). Fabric 1.20.4 behaves as before (same mod id, config, commands, lang keys, files); only the entry class names in `fabric.mod.json` changed.

**How each Fabric hook is done on NeoForge** (`CakeUpdaterNeoForge`):

| Fabric | NeoForge | Difference |
|---|---|---|
| `preLaunch` entrypoint | `EarlyStart`, the plugin of `cakeupdater.neoforge.mixins.json` (`onLoad`); the mod constructor calls `CakeUpdaterPreLaunch.run` again (no-op if it ran) | Runs on the main thread before mods are constructed and before Minecraft reads options.txt, like preLaunch (checked: "Copied 1 default files" logged 3 s after launch, before mod construction) |
| `client` entrypoint | the `@Mod` constructor | |
| `CLIENT_STARTED` (start the urgent check) | `FMLClientSetupEvent` | Fires during the loading screen, a little earlier; the toast still waits for the title screen |
| `ScreenEvents.AFTER_INIT` | `ScreenEvent.Init.Post` | |
| `ClientPlayConnectionEvents.JOIN` | `ClientPlayerNetworkEvent.LoggingIn` | |
| `CLIENT_STOPPING` | `GameShuttingDownEvent` | Fired when the game is asked to stop (`Minecraft.stop()`), a frame before Fabric's; the world is still loaded in both |
| client command API | `RegisterClientCommandsEvent` | 1.20.4: NeoForge 20.4 runs client commands typed in chat but sends chat-button clicks (`sendUnsignedCommand`) to the server; `ClientPacketListenerMixin` (neoforge 1.20.4 only) runs `/cakeupdater…` clicks on the client. 21.1+ handles clicks itself |
| Mod Menu entry | `ConfigScreenHandler` (1.20.4) / `IConfigScreenFactory` (1.21+) → BackupsScreen | |
| `FabricLoader` (dirs, mod loaded/version, mod jar) | `FMLPaths`, `ModList` (`NeoForgePlatform`) | |

**Away from the Cakedition pack** (any NeoForge game, Fabric 1.21.1 / 26.1.2): `CakeUpdaterMod.cakeditionTarget()` is false, so with the default (Cakedition) pack addresses the modpack check is off: no pack.toml / Modrinth requests, no update offer (installing Cakedition there would put Fabric 1.20.4 mods into another game). A pack creator's own `packUrl` still works there; the Modrinth query asks for the running loader. Still active: backups on close (`cakeupdater-backups/`), the import offer on the first join of each start (until "Don't show again"), the memory warning, resource-pack updates for enabled Modrinth packs (MonumentaRP for the running version, if enabled), defaults from `config/cakeupdater/defaults/`. The guide line needs CakeBook and the pack's book, so it doesn't show. None of it writes outside the game folder.

| Target | Build + tests | Smoke (dev client, `--world` + `-Dcakeupdater.selftest=1`) | Gaps |
|---|---|---|---|
| 1.20.4 Fabric | ✓ (36 core tests, run once per build) | PASS: all chat messages, toast, both chat buttons ran on the client, screens in screenshots | none (this is the pack's jar) |
| 1.20.4 NeoForge | ✓ | PASS (same; the click mixin works) | pack check off (see above) |
| 1.21.1 Fabric | ✓ | PASS | pack check off |
| 1.21.1 NeoForge | ✓ | PASS; early hook checked | pack check off |
| 26.1.2 Fabric | ✓ | PASS (world upgraded to 26.1; clicks through `sendUnattendedCommand`) | pack check off |
| 26.1.2 NeoForge | ✓ | PASS (world upgraded to 26.1; clicks through `sendUnattendedCommand`) | pack check off |

Not tried on the new targets: the real update flow (`/cakeupdater now` → helper → packwiz-installer), resource-pack download, import, restores. They share the core code with Fabric 1.20.4; only the event wiring differs.

Per-version code differences in `common/`: 1.21.1 `GenericMessageScreen` (the dirt screen is gone); 26.1.2 `GuiGraphicsExtractor` / `extractRenderState` / `text` / `centeredText` with alpha colours, `ClickEvent.RunCommand` / `OpenUrl(URI)` / `HoverEvent.ShowText` records, `LocalPlayer.sendSystemMessage` instead of `displayClientMessage(…, false)`, `ChatComponent.addClientSystemMessage`, `Minecraft.disconnectFromWorld`, `getToastManager`, `CompoundTag.getListOrEmpty`, `net.minecraft.util.Util`, `schedule` instead of `tell` (not `execute`: it runs at once on the render thread).

## Testing (multiloader)

`python tools/multiloader/smoke.py updater <mc> <loader> --world=<1.20.4 world> --jvm=-Dcakeupdater.selftest=1 "--done=cakeupdater self-test done"` (set `PYTHONIOENCODING=utf-8` on Windows). The self-test (`SelfTest`, after the first join) shows every chat message with made-up versions 9.9.8 → 9.9.9 and the urgent toast, then opens a chat screen and clicks [Changelog] and [Backups] the way the chat screen does (26.1: what `Screen.clickCommandAction` does) and checks the screen opened, i.e. the click ran on the client and didn't go to the server. Log: `cakeupdater self-test done: 2 of 2 chat buttons ran on the client`; screenshots `run/screenshots/cakeupdater-selftest-{chat,ChangelogScreen,BackupsScreen}.png`. It never schedules an update; it writes a made-up `config/cakeupdater/changelog/9.9.9/en_us.md` and one "import" backup in the dev run folder only.

**Music pack self-test** (Fabric 1.20.4): serve two different music packs locally (a ThreadingHTTPServer), then `smoke.py updater 1.20.4 fabric --world=docs/multiloader/smoke-world "--jvm=-Dcakeupdater.selftest=music" "--jvm=-Dcakeupdater.selftest.musicUrl1=<url1>" "--jvm=-Dcakeupdater.selftest.musicUrl2=<url2>" "--done=cakeupdater music test done"`: offer → [Download] (on, size, record), address → second file → [Update] while the pack is on (swapped, same place, no `.part`), again (up to date, untouched), [Don't show again]. **PASS 4 of 4 on 2026-12-07** with the real 161 MB pack (v1) and a copy with one extra file (v2). Unit `MusicPackTest` (12: config defaults, safe names, finding a copy by description, status rules, record/offer files, streamed hash, HEAD + download + refusals against a local server). The author doesn't need to game-test it (2026-12-07). Help on 1.20.4 = `CommandHelp.linesWithMusic()` (19 lines).

**Command self-test** (Fabric 1.20.4, `fabric/CommandSelfTest`): `python tools/multiloader/smoke.py updater 1.20.4 fabric --world=docs/multiloader/smoke-world "--jvm=-Dcakeupdater.selftest=commands" "--done=cakeupdater command self-test done"` (`SelfTest` stays off in this mode): through Fabric's client dispatcher, `/cakeupdater` registered and `/cakeupdate` gone, help 17 lines + every text translated, `reload` and bare answer, `changelog` / `backups` open their screens. **PASS 2026-11-26**, and mode `1` (chat buttons with `/cakeupdater …` clicked, 2 of 2 ran on the client) PASS the same day. Unit `CommandHelpTest`.
