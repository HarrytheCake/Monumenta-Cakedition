# CakeText — agent reference

Two client-only mods, plus a shared library, for **Fabric and NeoForge** on Minecraft **1.20.4** and **26.1.2**, in one Gradle build (`caketext/`, the Cake multiloader kit with three mods in one build; Mojang names everywhere). 1.21.1 is **not built** (the user's choice, 2026-11-11). The Cakedition pack ships the Fabric 1.20.4 Translator.

| Mod folder | Mod id (Fabric / NeoForge) | Jars | What it does |
|---|---|---|---|
| `core/` | `caketext-core` / `caketext_core` (dev and tests only) | no jar of its own: each mod's jar carries a private, relocated copy (`io.github.harrythecake.caketext.<mod>.core`, since 0.4.0; see "Private core per jar"); never shipped alone (`cake_ship=false`) | text templates, strings files, game context, module API, settings screen base |
| `collector/` | `caketext-collector` / `caketext_collector` | `caketext-collector-<loader>-<mc>-<v>.jar`; `caketext-collector-<v>.jar` = Fabric 1.20.4 | records the text a server shows, with where it was seen, into local strings files |
| `translator/` | `caketext-translator` / `caketext_translator` | `caketext-translator-<loader>-<mc>-<v>.jar`; `caketext-translator-<v>.jar` = Fabric 1.20.4 | replaces server text with translations from strings files; strings no file has go to an engine (local opus-mt model, local LLM server, or an online service with the player's key) |

Either mod works alone, and any version of one works next to any version of the other (0.4.0+: each has its own core; 0.3.x bundled one shared core mod and the loader kept only the newest, so an old Collector next to a newer Translator crashed with `NoClassDefFoundError`). NeoForge mod ids can't contain `-`, hence `neoforge_mod_id` in each mod's `gradle.properties`; config files, lang keys, asset namespaces (`caketext_collector`, `caketext_translator`; core's keys are merged into both), commands and the Translator API are the same on every target.

Package root: `io.github.harrythecake.caketext`. Licenses: `translator/` Apache-2.0 (`translator/LICENSE` + `NOTICE`), `core/` and `collector/` Apache-2.0 since 2026-12-08 (root `LICENSE`, `collector/NOTICE`; up to 0.3.1 MIT); each jar carries `LICENSE_caketext-<module>` (the mod folder's own `LICENSE` first, else the root one), `LICENSE_caketext-core` and `NOTICE_caketext-<module>` (the mod folder's `NOTICE` + the kit's Cake series credits), and `fabric.mod.json` / `mods.toml` have a matching `license` field. Everything both mods write lives in `config/caketext/`.

## Layout

```
caketext/
├── settings.gradle, build.gradle, buildSrc/, gradlew, gradle/wrapper/   the kit, with its multi-mod extensions (below)
├── gradle.properties        cake_mods=core,collector,translator; mod_version, mod_group
├── gradle/caketext-{common,fabric,neoforge}.gradle   CakeText's own lines, applied by every part's build.gradle
├── core/ | collector/ | translator/      one mod each, laid out like a one-mod kit build:
│   ├── gradle.properties    mod_id, neoforge_mod_id, mod_name (core: cake_ship=false)
│   ├── core/                plain Java, no Minecraft imports (strings files, PO, exchanger, opus-mt engine, configs, lang, icons)
│   └── 1.20.4/, 26.1.2/     version.properties (from the kit) + common/ (Minecraft code, mixins, tests), fabric/, neoforge/
└── .github/workflows/build.yml
```

- Multi-mod build: the kit's `settings.gradle` includes `<mod>/core` and `<mod>/<mc>/<part>` for each `cake_mods` folder (projects like `:translator:1.20.4:fabric`); `cake-base`/`cake-core` read the mod folder's `gradle.properties`, give each mod its own Maven group and package the mod folder's `LICENSE`/`NOTICE`; `cake-neoforge` uses `neoforge_mod_id`; the root `build.gradle` leaves `cake_ship=false` mods out of `build/libs`. These extensions are **not in the Cakedition repo's kit** yet: re-running `apply_kit.py` on this folder overwrites them. To pick up a kit change, copy `kit/versions/<mc>.properties` → `<mod>/<mc>/version.properties` (all three mods) and merge kit file changes by hand.
- Collector and Translator `common` compile against `:core:<mc>:common`; their Fabric and NeoForge parts compile core's sources into the mod itself and relocate them in the shipped jar (`gradle/caketext-private-core.gradle`, below). The `:core:<mc>:<loader>` projects only run core's tests.
- Loader services: `core/core/.../platform/Platform` (config dir, mod loaded, entrypoints), implemented by `FabricPlatform` / `NeoForgePlatform` in `core/<mc>/<loader>` (`META-INF/services`, copied into each mod and renamed with the relocation).
- Loader entry classes (`CollectorFabric`/`CollectorNeoForge`, `TranslatorFabric`/`TranslatorNeoForge`) pass their events to the loader-neutral `CollectorMod` / `TranslatorMod` (`init()`, `onGameMessage`, `onTooltip`, `onScreenInit`, `onTick`, `onJoin`, `onDisconnect`); commands register through `CollectorCommands`/`TranslatorCommands.register(dispatcher, feedback)` on both loaders.

## Build and test

```bash
cd caketext
JAVA_HOME="C:/Program Files/Java/jdk-25.0.4" ./gradlew build                          # all four targets + tests; jars in build/libs/
JAVA_HOME="C:/Program Files/Java/jdk-25.0.4" ./gradlew build -Pcake.versions=1.20.4   # one Minecraft version (+ the core folders)
JAVA_HOME="C:/Program Files/Java/jdk-25.0.4" ./gradlew :translator:1.20.4:fabric:runClient -Pcake.versions=1.20.4   # dev client
```

Gradle 9.8 runs on JDK 25; 1.20.4 compiles with Java 17, 26.1.2 with Java 25 (toolchains). `build` also runs `checkShippedJar` on every shipped jar (private core present and relocated, no shared core, licences). `build/libs/` gets ten jars: collector and translator × fabric/neoforge × 1.20.4/26.1.2, plus `caketext-collector-<v>.jar` and `caketext-translator-<v>.jar` (copies of the Fabric 1.20.4 jars under the old names the pack and `packwiz_sync.py` use).

**Smoke test / self-test (dev client; Fabric 1.20.4 only, by the user's rule):** the Cakedition repo's `tools/multiloader/smoke.py` runs Gradle from the parent folder for this multi-mod build (task `:<mod>:<mc>:<loader>:runClient`). E.g. `smoke.py caketext/translator 1.20.4 fabric --world=<smoke world> --jvm=-Dcaketext.selftest=1 "--done=caketext translator self-test done"`, and the same with `caketext/collector` and `"--done=caketext collector self-test done"`. The self-test (`-Dcaketext.selftest=1`; 1.20.4 `common`, so NeoForge 1.20.4 has it too; not on 26.1.2) starts after the first join:
- Translator (`translator/SelfTest`): writes a made-up `translations/<lang>/selftest.json`, reloads, checks a dictionary hit, `TranslatorApi.translate` and that a chat line carries the translation; types `/caketranslator`, presses "Translation engine…" and "Where to translate…"; screenshots `caketext-selftest-{chat,translator,engine,surfaces}.png` in `run/screenshots/`; deletes its file; logs `caketext translator self-test done: N of 6 checks passed`.
- Collector (`collector/SelfTest`): types `/cakecollector status` (lines in chat and the log) and `/cakecollector`, presses "What to collect…"; screenshots `caketext-selftest-{collector-status,collector,sources}.png`; logs `caketext collector self-test done: N of 2 checks passed`. Records nothing (singleplayer is off by default).
- Helpers: `core/<mc>/common/.../core/dev/SelfTestKit` (nothing runs without the property).
- **Command self-tests** (Fabric 1.20.4, `<mod>/1.20.4/fabric/.../CommandSelfTest`, own switch so the tests above stay off): `smoke.py caketext/translator 1.20.4 fabric --world=<smoke world> "--jvm=-Dcaketext.translator.selftest=commands" "--done=caketext.translator command self-test done"` and the same with `collector` / `caketext.collector`: through Fabric's client dispatcher (never chat), the root registered and the old one gone, help (10 lines each) with every text translated, `reload` and `status` answer, bare opens the settings screen. **PASS 2026-11-26** (both), and mode `1` above PASS the same day (6/6, 2/2).

**Commands (0.4.0, the Cake command standard, Cakedition ADR 0015, 2026-11-26):** `/cttranslate` → **`/caketranslator`**, `/ctcollect` → **`/cakecollector`**, **no aliases** (author's choice); every subcommand unchanged under the new root; new `help` on both (core `CommandHelp` per mod = usage + lang key; common `HelpLines`; `caketext_<mod>.command.help.*` in en_us/zh_cn/zh_tw, checked by `CommandHelpTest`) and `reload` on the Collector. Bare = the settings screen. Client-side on all four targets (Fabric API client commands; NeoForge `RegisterClientCommandsEvent`). **Version 0.4.0** (root `gradle.properties`, all three mods; 0.3.1 is the released one, in the pack): not released; each jar carries its own core, so the two jars no longer have to be swapped together (an old 0.3.x jar next to a 0.4.0 one loads; see "Private core per jar"). The pack's guide pages naming the old commands change when it ships (list in the Cakedition repo's `docs/release-2.8.0/commands.md`).

**CI and releases:** `.github/workflows/build.yml` (GitHub only runs it in the standalone `HarrytheCake/CakeText` repo, where this folder is the root) builds and tests every push and pull request (JDK 17 + 25, Gradle on 25) and checks that all ten jars exist. A push to `main` whose `mod_version` has no `v<mod_version>` release yet publishes one with all ten jars (core is inside each) and their SHA-256. No built jar is committed anywhere. To release: bump `mod_version`, commit, `git subtree push --prefix=caketext caketext main` from the repo root, wait for the release, then (for the pack, which ships only the Translator, optional and off) `python tools/packwiz_sync.py github mods HarrytheCake/CakeText v<v> caketext-translator`, commit, `tools/push_all.py`.

## Multiloader status

All features exist on all four targets. "Tested" = what was run on 2026-11-11.

| Target | What works | Tested | Gaps / differences |
|---|---|---|---|
| Fabric 1.20.4 (the pack's) | everything; same mod ids, config files, keybinds (none), lang keys, Mod Menu screens as 0.3.1; commands renamed (0.4.0); Translator API v2; `caketext` modules implement the mod's own relocated `CakeTextModule` | build; unit tests (2026-12-09: core 2 + 14, collector 7 + 4, translator 5 (3 skipped) + 50 with 3 opt-in skipped, opus-mt reference skipped without its files); mixed old/new jar cases PASS 2026-12-09 ("Private core per jar"); smoke PASS on the title screen and in the smoke world with the self-test of both mods (translator 6/6, collector 2/2; screenshots: book icon on the chat line, settings, engine, surfaces, collector and sources screens as before) | `fabric.mod.json` requires `minecraft` exactly `1.20.4` (was `~1.20.4`; kit rule); no refmap (Loom remaps the mixin targets inside the classes) |
| NeoForge 1.20.4 | everything: `ClientChatReceivedEvent.System` (HIGHEST for the collector so it sees the original, LOW for the action-bar translation), `ItemTooltipEvent` (translator LOWEST, after the collector), client commands, settings under Mods → Config (`ConfigScreenHandler`) | build only (no game runs off Fabric 1.20.4, the user's rule); mixin targets checked with javap on NeoForge 20.4.251, incl. the scoreboard row lambda `lambda$displayScoreboardSidebar$2` | no Mod Menu; modules (`CakeTextModule`) come from `META-INF/services/io.github.harrythecake.caketext.<mod>.core.module.CakeTextModule` instead of the `caketext` entrypoint; UMM is Fabric-only, so no shard/area context. No chat buttons run client commands, so NeoForge 20.4's `sendUnsignedCommand` leak doesn't apply |
| Fabric 26.1.2 | everything (GUI `GuiGraphicsExtractor`/`extractRenderState`; nameplates at `getNameTag` in `EntityRenderer.extractRenderState`; boss bars in `BossHealthOverlay.extractRenderState`; chat `addMessage(…, GuiMessageSource, GuiMessageTag)`; marker font via `FontDescription.Resource`; screens opened from commands with `client.schedule`) | build; unit tests (same counts as 1.20.4) | tests that make `ItemStack`s bind item components first (`TestGame.bootStrap`; since 1.21.2 items get components only when registries load); no self-test; not run in game |
| NeoForge 26.1.2 | everything (`@Mod(dist = Dist.CLIENT)`, `IConfigScreenFactory`, `ClientTickEvent.Post`) | build only; mixin targets checked with javap on NeoForge 26.1.2.126 | as NeoForge 1.20.4; not run in game |
| 1.21.1 (both loaders) | — | — | not built (the user's choice, 2026-11-11) |

Plain tests (`<mod>/core/src/test`) run on plain JUnit. Tests in `<mod>/<mc>/common/src/test` run in that version's Fabric part, inside Fabric's class loader (`fabric-loader-junit`, client side), so mixins are applied; the `common` and `neoforge` parts run no tests. Model tests are skipped unless given files:

| Test | Needs | Proves |
|---|---|---|
| core `TextTemplateTest`, `StringsFileTest` | – | templates round-trip (numbers, names, styles, braces); raw/gzip files |
| core `ExchangerTest` | – | JSON ↔ PO round trip (scope ↔ msgctxt, comments ↔ contexts/counts), reading Crowdin-style PO (fuzzy, obsolete, continuation lines), Crowdin layout + `crowdin.yml`, folder converter, item filter patterns |
| translator `CrowdinAndTooltipTest` | – | a Crowdin `.po` in `translations/<lang>/` is used; item names untouched by default; signs/books/shulker boxes not translated |
| core `PlayerChatTest` | – | where a player's message starts (tags, rank, name, separator); server lines aren't player chat; styled split |
| translator `OnlineEngineTest` | – | exact Google / DeepL / Microsoft / LibreTranslate requests against a fake service on 127.0.0.1 (key in a header, DeepL free host, region, targets), 401/403 stops, 429 pauses, session character limit, `ServerEngine.isLocal` |
| translator `TooltipAltAndPartsTest` | – | Alt in tooltips both ways round and off; `translateParts` (kept parts move with the translation, numbers through `{~}`, misses, surface off) |
| translator `ServerEngineTest` | (real-server case: `caketext.serverUrl`, `caketext.serverModel`, `caketext.serverProtocol`) | exact Ollama raw / OpenAI requests, response parsing and clean-up, model/server checks |
| translator `MachineCacheTest` | – | machine results saved per engine and reloaded; another engine doesn't reuse them; player chat never reaches disk |
| translator `ChatLineTest` | – | chat display modes, hover cards, player chat keeps prefix/name, item-link hovers survive |
| collector `PrivacyFilterTest` | – | player-chat shapes are rejected, server messages kept |
| collector `TranslatorLinkTest` (plain) | – | the Collector's reflection link to `TranslatorApi.isTranslation`: API 2 answers, API 1 / no Translator / a failing check = never |
| translator `TranslatorApiTest` | – | API version 2; the service's output is a translation, the original and other objects aren't |
| `MixinsApplyTest` (both mods) | – | every mixin target and injection point resolves |
| translator `DictionaryTest` | – | scope priority, `box`, whitespace-forgiving lookup, human beats machine |
| translator `MachineTranslatorTest` | (real-model case: `caketext.workDir`) | template ↔ model mapping, fallbacks, icons, Chinese punctuation |
| translator `mt.OpusMtReferenceTest` | `caketext.hfModel`, `caketext.hfReference`, `caketext.workDir` | Java port vs Hugging Face |
| translator `ModelInstallTest` | `-Dcaketext.downloadTest=true` (the test downloads 312 MB, playing the player) | missing file → MISSING with the name; all files → check → convert → delete originals → load → translate |

`caketext.hfModel` = a downloaded `Helsinki-NLP/opus-mt-en-zh` folder (with `flax_model.msgpack`); `caketext.hfReference` = JSON from a Hugging Face script (token ids, greedy and 4-beam outputs per sentence); `caketext.workDir` = where converted models are cached. Pass them as `-D` options to `gradlew`.

## Core

- `template/TextTemplate`: a styled `Component` → template string, and a translated template → `Component` with the original styles and values.
  - `{~}` number (`\d+([.,]\d+)*`), `{n}` player name (names come from `PlayerNames`, the tab list + own name, and from the text's style: a player `SHOW_ENTITY` hover, a name-shaped insertion, or a `/msg|tell|w|whisper|m|pm|dm <name>` click; `TextTemplate.styleName`), `{c1}`… the Nth distinct style (only when a line has more than one), `{{` `}}` literal braces. Translations may use `{~2}`, `{n1}` to reorder.
  - `hasWords()`: a letter outside placeholders; lines without one are never collected or translated.
- `template/Translated`: weak identity set of `Component`s the translator produced. Each mod has its own copy, so the Collector asks the Translator through `TranslatorApi.isTranslation` (collector `TranslatorLink`, reflection; API 2) and skips those.
- `template/PlayerChat.bodyStart(line)`: index where a player's message starts, or -1. Checks, in order: a tab-list name with a separator; the `»` form (Monumenta); the vanilla `<name> ` form; whispers. A tab-list name with only tags/one rank word/icons before it and a separator after (`:` `»` `>` `|` `whispers to you:`), or any name in the vanilla `<name> ` and `From/To name: ` forms. NPC lines like `[Quest] Aledar: …` are not matched (NPC names aren't in the tab list).
- `TextTemplate` reads old-style `§` codes inside literal text as styles (a colour resets earlier § modifiers, `§r` returns to the component's style, unknown codes stay text). `itemStyles()` = styles with a SHOW_ITEM hover (chat item links).
- `PlayerNames.refresh` always includes the session's own name; both mods also refresh on JOIN.
- `template/TextUtil`: split a styled line at an index, add a hover where a run has none (item links keep theirs), recolour (fonts kept).
- `strings/StringsFile` + `StringEntry`: the one file format for both mods (below). `.json.gz` = same JSON gzipped; readers detect gzip by magic bytes.
- `context/GameContext`: surface, server (host, no port; `singleplayer`), dimension, shard, area, block pos. `matches(scope)` for scoped translations; unknown scope keys never match.
- `context/ContextRegistry`: extra context keys from modules (`shard`, `area`). A provider that throws is removed.
- `module/CakeTextModule`: entrypoint `caketext` in any mod's `fabric.mod.json` (NeoForge: `META-INF/services/<the interface's relocated name>`). Since 0.4.0 a module implements the copy of the mod it extends (`io.github.harrythecake.caketext.collector.core.module.CakeTextModule` or `…translator.core…`); `FabricPlatform.entrypoints` asks for `Object` and keeps only instances of its own copy, so another copy's (or a 0.3.x core's) entry is skipped. `registerContext()` (both mods) and `registerSources(TextSink)` (collector). `UmmModule` (built in, added by `Modules.active()` itself, no entrypoint): shard = `Locations.getShortShard()`, area = `UnofficialMonumentaModClient.locations.getLocation(x, z, shard)` of UMM 1.10, by reflection.
- `ui/OptionsScreen`: two-column settings screen with status lines, toggles, cycles and tooltips.

## Crowdin (Gettext PO) and the exchanger

- `strings/PoFile`: Gettext PO reader/writer (header, `#.` comments, `#:`, flags, `msgctxt`, multi-line strings, plural forms read as the first form, obsolete `#~` skipped).
- `strings/Exchanger`: our JSON ↔ PO.
  - `src`↔`msgid`, `dst`↔`msgstr` (fuzzy = not translated), `scope`↔`msgctxt` as sorted `key=value;…`.
  - `note`, `count`/`first`/`last`, `contexts`, `engine` ↔ `#.` lines in a fixed form (`note: …`, `seen N times, first …, last …`, `where: surface | server | dimension | shard | area | x y z`, `engine: …`), plus a `placeholders:` hint, which is ignored on read.
  - Header `Language` ↔ `lang`; `X-CakeText-Server/Source` ↔ `server`/`source`.
- **Crowdin layout** (`Exchanger.writeCrowdin`): `<dir>/en_us/<surface>.pot` + `<dir>/crowdin.yml`, written once and never overwritten. The yml uses source `/en_us/*.pot`, translation `/translations/%locale_with_underscore%/%file_name%.po`, and maps zh-CN → zh_cn, zh-TW → zh_tw. A string goes in the file of the surface it was first seen on, so it never moves; the order is first-seen, so new exports only add lines.
- **The collector's exports are Crowdin layout:** `exports/crowdin/<server>/`, manual (`/cakecollector export`) and auto (every 10 min / leave / quit, only when something changed). They always contain every string, because a Crowdin source missing a string drops it, translation and all. The old dated JSON exports and the "untranslated only" option are gone.
- **The translator reads `.po`** in `translations/<lang>/` (as Crowdin returns them) next to `.json`/`.json.gz`.
- **Exchanger, when needed:**
  - In game: drop files into `config/caketext/exchange/`, then run `/cakecollector exchange` or `/caketranslator exchange` (or the collector's button). Results go to `exchange/converted/`.
  - Command line: `./gradlew :core:core:exchange --args="<files or folders> --out <folder>"`.
  - Direction: `.json`/`.json.gz` → `<name>/<surface>.po` (`.pot` if nothing is translated); `.po`/`.pot` → `<name>.json`.
- The collector's own store (`collected/<server>.json.gz`) stays our JSON: it's the source everything is made from.

## Strings file format

```json
{ "format": "caketext/strings", "version": 1, "lang": "zh_cn", "source": "en_us", "server": "…",
  "entries": [
    { "src": "{c1}[Quest] {c2}Talk to {~} guards", "dst": "{c1}[任务] {c2}和 {~} 名守卫交谈" },
    { "src": "Back", "dst": "向后", "scope": { "surface": "nameplate", "box": "100 60 100 110 70 110" } }
  ] }
```

- Collector fields: `contexts` (up to `maxContexts` distinct places: surface, server, dimension, shard, area, `pos`), `count`, `first`, `last`. The translator ignores them.
- `scope` keys: `surface`, `server`, `dimension`, `shard`, `area` (exact, case-insensitive) and `box` (`x1 y1 z1 x2 y2 z2`, inclusive). All keys must match; most keys wins.
- `engine`: absent/`human` for people, else the model label. A flat `{"src": "dst"}` object is also accepted.

## Collector

- Sources: chat and action bar (Fabric `ALLOW_GAME`, NeoForge `ClientChatReceivedEvent.System` at HIGHEST: sees the original before any mod changes it), titles/subtitles (mixin, priority 900), item tooltips (default phase; NeoForge default priority), menu titles (non-translatable screen titles), and once a second: scoreboard sidebar (team slot first), boss bars, tab header/footer, nameplates + text displays within `nameplateRange`. Modules can add sources.
- Privacy: signed player chat is never read (only game messages); player names become `{n}`; `PrivacyFilter` drops chat lines shaped like a player talking (template patterns plus `PlayerChat.bodyStart` on the original); singleplayer is off by default. Nothing is uploaded. Names of players not in the tab list are caught when the server marks them (entity hover, insertion, /msg click); plain unmarked names of such players still get through (known gap). Monumenta player chat looks like `<lfg> [AB] Name » text` (channel, guild tag, name, »); speakers are mostly not in the tab list, so `PlayerChat` also matches that shape by itself. Lines containing Chinese characters are skipped (not English source: vanilla text in a Chinese game, other mods' messages). On load, `Store` purges stored lines that fail these checks (`PrivacyFilter.rejectStored`). An older build collected ~900 such lines in the test instance; the purge removes them.
- Auto-export (`autoExport`, default on): rewrites the Crowdin files in `exports/crowdin/<server>/` every `autoExportMinutes` (10), when leaving or switching servers and on quit, only if something new was recorded. Manual `/cakecollector export` writes the same files.
- `Store`: one entry per template; a repeat on the same surface within 5 s doesn't count; contexts merge by surface/server/dimension/shard/area/16-block cell (exact block for nameplates). Saved every `saveSeconds` and on disconnect/exit to `collected/<server>.json.gz`, atomically.
- Export (`/cakecollector export` or the button): the Crowdin layout in `exports/crowdin/<server>/` (see Crowdin above), every string, optionally without positions. Our JSON is available through the exchanger.
- Settings `collector.json`; screen via Mod Menu (NeoForge: Mods → Config) or `/cakecollector`. Commands: `settings`, `status`, `save`, `export`, `exchange`, `on`, `off`, `reload` (0.4.0: `CollectorConfig.load()` → `CollectorMod.setConfig`, after a hand edit), `help`.

## Translator

- `Dictionary`: every strings file under `translations/<lang>/` (recursive). Lookup: best matching scoped human entry → unscoped human → the same with whitespace collapsed → machine cache (`translations/<lang>/_machine/opus-mt-en-zh-int8.json.gz`).
- Where text is replaced:
  - chat: `ChatHudMixin` on `ChatComponent.addMessage(Component, MessageSignature, GuiMessageTag)` (26.1.2: `addMessage(Component, MessageSignature, GuiMessageSource, GuiMessageTag)`), which every chat line passes once (server text, player chat, signed or not; `refreshTrimmedMessage()` doesn't). `TranslationService.chatLine` decides:
    - player chat (`PlayerChat.bodyStart` ≥ 0, setting `playerChat`, default on): only the message part is translated (human dictionary, else the model); tags, rank and name are never sent. Results stay in memory (`MachineTranslator` chat cache, 1000 lines), never on disk. Display `playerChatDisplay`, default ORIGINAL.
    - a signed line that can't be split is left alone; everything else is server text, display `display`, default TRANSLATED.
    - Display modes in chat: TRANSLATED (hover the text → original), BOTH (translation, then the original in grey on the next line), ORIGINAL (hover → translation). The hover card names the source; it goes on every run without its own hover, and on the icon.
  - action bar (Fabric `MODIFY_GAME`, NeoForge `ClientChatReceivedEvent.System` at LOW; overlay only)
  - tooltips (Fabric: a phase after default; NeoForge: LOWEST priority; BOTH/ORIGINAL add the other version as a grey line; plus a footer line naming the sources)
  - titles/subtitles (`@ModifyVariable` on `setTitle`/`setSubtitle`)
  - scoreboard (`Objective.getDisplayName()` in `Gui.displayScoreboardSidebar`, `PlayerTeam.formatNameForTeam` in the row lambda: `method_55439` on Fabric 1.20.4, `lambda$displayScoreboardSidebar$2` on NeoForge 1.20.4, `lambda$displayScoreboardSidebar$1` on 26.1.2)
  - boss bars (`LerpingBossEvent.getName()` in `BossHealthOverlay.render`, 26.1.2 `extractRenderState`, at draw time)
  - nameplates (`EntityRenderer.renderNameTag`; 26.1.2 `getNameTag` in `extractRenderState`; players skipped)
  - text displays (`getText()` in `Display.TextDisplay.createInterpolatedTextRenderState`)
  - menu titles (Fabric `ScreenEvents.AFTER_INIT` / NeoForge `ScreenEvent.Init.Post` + `@Mutable` title accessor)
- Markers: a font `caketext_translator:icons` with `\uE100` (book = string translation) and `\uE101` (chip = model). Chat: icon in front. Other HUD text: icon after (no hover possible there). Setting `markers`: all / machine only / off; the hover on chat text stays either way. HUD text (scoreboard, titles, boss bars, nameplates, menus, action bar) shows the translation unless `display` is ORIGINAL.
- A miss is queued for the model if it's installed, enabled and the line looks English (Latin letters, no Han). Chat lines are swapped in place when the model finishes (`ChatComponent.allMessages` + `refreshTrimmedMessage()`); other surfaces re-render every frame, so they update by themselves; text displays only when re-created.
- **Alt in tooltips** (`tooltipAlt`): `ORIGINAL_ON_ALT` (default: translated per `display`, Alt held = the untranslated tooltip), `TRANSLATION_ON_ALT` (untranslated; Alt held = translated as TRANSLATED; nothing is queued for the engine until Alt is held, which saves an online service's characters), `OFF`. A grey hint line says what Alt does (only with `tooltipFooter`, never while Alt is held). `translateTooltip(stack, lines, alt)` is the testable overload.
- Item tooltips: the first line (item name) is not translated unless `translateItemNames` (default off). Items matching `ignoredItems` (`core/template/ItemFilter`, id globs, default `*sign`, `*book`, `*shulker_box`; edited in the Where-to-translate screen) are never translated. The collector still collects them (user's choice, 2026-10-27).
- Display settings: `chatDisplay` (server text in chat, default ORIGINAL), `playerChatDisplay` (default ORIGINAL), `display` (tooltips and HUD, default TRANSLATED; HUD shows nothing translated when ORIGINAL).
- Settings `translator.json` (language `zh_cn`/`zh_tw`, display, chat display, player chat on/off and its display, machine on/off, quality `best`/`fast`, markers, tooltip footer, per-surface). Screen via Mod Menu (NeoForge: Mods → Config) or `/caketranslator`. Commands: `status`, `reload`, `test <text>`, `cache clear`, `exchange`, `model folder`, `model install`, `model delete`.

### Engines (`TranslationEngine`)

Setting `engine`: `OPUS_MT` (built in, below), `SERVER` (`ServerEngine`, an LLM the player runs, e.g. Hunyuan-MT-7B in Ollama) or `ONLINE` (`OnlineEngine`, 0.3.0). All get the same chunks from `MachineTranslator` (stand-in numbers for placeholders) and all are checked by the same placeholder rules. `TranslationEngine.local()`: the engine runs on this PC or a private network; **player chat is only submitted when the active engine is local** (`TranslationService.playerChat`). The engine screen shows only the active engine's settings (OptionsScreen doesn't scroll) and rebuilds on a switch; key fields render as stars.

- `OnlineEngine` (user's request 2026-10-29), `onlineService`: `GOOGLE` (Cloud Translation v2, key in the `X-goog-api-key` header, target zh-CN/zh-TW), `DEEPL` (`DeepL-Auth-Key` header; keys ending `:fx` → api-free.deepl.com; ZH-HANS/ZH-HANT), `MICROSOFT` (v3, `Ocp-Apim-Subscription-Key` + optional `-Region` = `onlineRegion`; zh-Hans/zh-Hant), `LIBRETRANSLATE` (`onlineUrl`, key optional in the body). `onlineApiKey` lives only in `translator.json`. Never `local()`. Ready as soon as it's configured (no health check: asking costs requests). 401/403 → stopped until the settings change (`use`); 429/456 → paused 60 s; `onlineCharLimit` (default 200,000, 0 = none) characters per game session, then stopped. Requests/answers are static (`request`, `parse`) and tested against a fake service; **not tried against the real services** (needs the player's keys). Cache file `_machine/online-<service>.json.gz`.
- `ServerEngine.local()` = `isLocal(serverUrl)`: localhost, 127/8, 10/8, 172.16/12, 192.168/16, 169.254/16, ::1, fc/fd/fe80, `.local`. `serverApiKey` (OpenAI protocol only) is sent as `Authorization: Bearer` on the model check and on every request, so online OpenAI-compatible services work; such a URL isn't local, so no player chat.

- `ServerEngine`, protocol `OLLAMA` (default, `http://127.0.0.1:11434`): `/api/generate` with `raw: true` and the model's own chat format around the prompt (`serverRawTemplate`, default Hunyuan's `<|startoftext|>{prompt}<|extra_0|>` from its tokenizer_config), because Ollama doesn't know Hunyuan's template. `OPENAI`: `/v1/chat/completions` (llama.cpp `llama-server --jinja`, LM Studio), the server applies the template.
- Defaults from Tencent's model card: prompt `把下面的文本翻译成{language}，不要额外解释。\n\n{text}` ({language} = 中文 / 繁体中文), no system prompt, top_k 20, top_p 0.6, repetition penalty 1.05, temperature 0.7, stops `<|eos|>` `<|extra_0|>` `<|startoftext|>`. Default model `hf.co/mradermacher/Hunyuan-MT-7B-GGUF:Q4_K_M` (4.31 GB).
- Health check every 15 s until the server answers and lists the model, then every minute. `clean()` drops stop tokens, explanations on extra lines, bracketed asides (`（或译为…）`, `(or …)`, notes), the source's English echoed in brackets, and quote marks the source didn't have (`dropAsides`).
- An engine failure (server down, timeout) doesn't mark the line failed; it's retried when seen again. A bad output (placeholders lost) does.
- License: Hunyuan-MT is under the Tencent Hunyuan Community License (not valid in the EU, UK, South Korea). The mod never downloads or ships it; the tooltip says so.
- Live-tested 2026-10-27 with Ollama 0.40.11 + `hf.co/mradermacher/Hunyuan-MT-7B-GGUF:Q4_K_M` on an RTX 4060 Laptop (8 GB): 100% GPU, ~5.3 GB VRAM, ~46–52 tokens/s, 0.17–0.6 s per line warm (the first call after loading is slow). All placeholders kept; far better than opus-mt on game terms.
- Weakness: each colour run is translated alone, so a half sentence can come back wordy. For LLM engines, sending the whole line with `{cN}` markers (and checking they return) would give better context.

### Machine cache

`translations/<lang>/_machine/<engine id>.json.gz`, one per engine (`opus-mt-en-zh-int8`, `server-<model>`); only the active engine's is used, so switching to a better engine re-translates instead of reusing. Saved 30 s after the previous save while results come in, after 30 s without results, on reload, on leaving a server and on quitting. Player chat results stay in memory (1000 lines).

### Local model (`translator/mt`, pure Java, no native code)

- Model: `Helsinki-NLP/opus-mt-en-zh` (Apache-2.0), pinned revision `408d9bc4…`. **The mod downloads nothing (0.2.0+, for mod-site rules).** The engine screen has [Model download page] (`ModelManager.PAGE_URL`, the Hugging Face file list at the pinned revision), [Open model folder] (`importDir()` = `config/caketext/models/opus-mt-en-zh/`) and [Install from folder]; `/caketranslator model folder` opens the folder and prints the page as a link. The player downloads `config.json`, `vocab.json`, `source.spm`, `flax_model.msgpack` (312 MB) there. Install checks size + SHA-256 of each (state CHECKING; a missing file → MISSING with `model.incomplete` naming it; a wrong one → FAILED `model.bad_file`), converts to `models/opus-mt-en-zh-int8/model.ctm` (77 MB: int8 matrices with a scale per row, float biases/norms) + `source.spm`, and deletes the four originals (only those; a file Windows still has mapped is deleted on the next load, as is the `download/` folder of 0.1.0). Measured: check ~2.5 s, convert ~1 s, load ~0.2 s.
- `Msgpack` reads the Flax checkpoint (plain data, no pickle). `SentencePiece` parses the `.spm` protobuf and applies its precompiled `nmt_nfkc` charsmap (darts-clone trie) + unigram Viterbi. `Marian` = HF `MarianMTModel` (post-norm, swish, sinusoidal positions with sin|cos halves, scaled tied embeddings, `final_logits_bias`) with HF's greedy and beam search (log-softmax, pad banned, renormalized, length penalty 1, early_stopping false).
- Verified against transformers 4.49: tokenizer 16/16 identical ids; float32 weights 16/16 identical greedy **and** 4-beam token ids; int8 weights 13/16 identical outputs (the rest are synonyms).
- Speed (28-core desktop, 4 worker threads at min priority): `best` (int8 weights, float activations, 4 beams) ~0.6 s per line; `fast` (int8 activations too, greedy) ~0.08 s per line but rougher (e.g. "Back" → "后退( E)"). Heap ~110 MB once loaded.
- `MachineTranslator`: newest first, queue cap 300; bad outputs are not retried this session, engine errors are. Runs whose style is in the `keep` set (item links, unless `translateItemNames`) are copied unchanged. `clearCache()` (`/caketranslator cache clear`, engine screen button) drops the active engine's cache file. Machine entries whose source has `§` are ignored on load (made before § codes were styles). A template is split at `{cN}`; in each run `{~}`/`{n}` become stand-ins 7301, 7302… which must come back exactly once, otherwise the text between placeholders is translated separately. Private-use characters (resource-pack icons) are never sent. `ChineseText.tidy`: full-width punctuation next to Han, stray spaces removed.
- Model quality is limited: "Total Damage" → 损失总额, "[Quest]" → [查询]. That's why human strings always win and machine lines carry the chip icon.

### API for other mods (`api/TranslatorApi`, version 2; 1 = 0.3.0, 2 = 0.4.0)

Plain Java types only, so callers use reflection and don't depend on CakeText (CakeWiki's `CakeTextBridge`). Game thread. `version()`, `active(surface)`, `language()`, `changes()` (an `AtomicLong` in `TranslationService`, bumped on every engine result and on reload: poll it and redraw), `pending()`, `translate(surface, String[] parts, boolean[] keep)` → `Object[]` of Strings (translated text) and Integers (index of a kept part, wherever the translation puts it), or null = show the original (queued if the engine can take it). `TranslationService.translateParts` builds the template: kept parts → `{n}` (stand-ins, never sent to an engine), numbers → `{~}` (so `+12% Attack Speed` hits a human `+{~}% Attack Speed`), literals escaped; dictionary lookup with `GameContext.of(surface, null)`; style markers in a human `dst` are dropped. Surface `wiki` (`TranslatorConfig.WIKI`, in `SURFACES`, on by default, lang key `caketext.surface.wiki` in the translator's files). Wiki results go into the same machine cache as server text. Version 2 (0.4.0): `isTranslation(Object)` = did the Translator make this text object (identity, `Translated`); the Collector uses it.

## Private core per jar (0.4.0)

**Why:** up to 0.3.x both mods bundled the same nested `caketext-core` mod (Fabric `include`, NeoForge Jar-in-Jar) and the loader kept only the newest copy. An old Collector next to a new Translator then ran on a core it wasn't built for and crashed on join (`NoClassDefFoundError SelfTestKit`, 2026-11-23). Author's decision 2026-12-08 (option B): one folder/repo, one version, one CI run, but each shipped jar carries its own core.

**How** (`gradle/caketext-private-core.gradle`, applied by `caketext-fabric.gradle` / `caketext-neoforge.gradle` for `collector/` and `translator/`):
1. core's sources (`core/core`, `core/<mc>/common`, `core/<mc>/<loader>`) are compiled into the mod's own source set (no `include`/`jarJar`, no `caketext-core` dependency in `fabric.mod.json` / mods.toml; core's NeoForge `@Mod` class stays out); core's loader `META-INF/services` file is copied in.
2. `processResources`: core's lang keys are merged into `assets/caketext_<mod>/lang/*.json` (a key in both = build error; core's `modmenu.descriptionTranslation.*` dropped) and `assets/caketext_core/` is removed.
3. After the shipped jar is built (`remapJar` on Fabric 1.20.4, else `jar`), ASM rewrites every class, string constant, `META-INF/services` name/content, `fabric.mod.json`, mods.toml and mixin config from `io.github.harrythecake.caketext.core` to `io.github.harrythecake.caketext.<mod>.core`. The root `LICENSE` goes in as `LICENSE_caketext-core` (core stays MIT inside the Apache-2.0 Translator).
4. `checkShippedJar` (part of `check`, so of `build`) fails on any un-relocated core entry or reference, a nested jar, `assets/caketext_core`, a metadata line naming the core mod, or a missing relocated `CakeText`/`Platform`/`TextTemplate`, service file, licence or merged lang key.

Dev runs and tests use the un-relocated classes (one mod per run, nothing to clash with).

**Rules:**
- Lang keys stay global (`caketext.*`). Minecraft merges lang files across jars, so never change an existing core key's meaning (an old jar's text could show for it); add a new key instead.
- Each copy has its own static state (`Translated`, `PlayerNames`, `ContextRegistry`, `Modules`): each mod refreshes/registers what it needs itself. Anything one mod must learn from the other goes through a public API with plain Java types, called by reflection and version-checked (like `TranslatorApi.isTranslation`).
- Shared files: each mod owns its own files in `config/caketext/` (`collector.json`, `collected/`, `exports/` = Collector; `translator.json`, `translations/`, `models/` = Translator); `exchange/` is a player-driven in/out folder both can convert; the strings format (`caketext/strings` v1) is the contract between versions.
- Mixins: core has none; each mod's mixin config and mixin package are its own.
- Modules: see `module/CakeTextModule` above (a module targets one mod's copy).

**Mixed-version check (2026-12-09, Fabric 1.20.4):** an empty one-mod kit build ("harness") with the jars under test. In a dev run (`runClient`) Fabric remaps mods from intermediary at runtime, and the released **0.3.1 jars can't load that way at all, even alone** (their core's `OptionsScreen` has both `onClose` and `method_25419` → "Unfixable conflicts"; dev-only, a real install doesn't remap), so the old/new cases run in Loom's `ClientProductionRunTask` (intermediary, like a real install; `-Djava.awt.headless=true` keeps Fabric's error window from popping up). Results: new + new PASS (both command self-tests in dev, Collector command self-test in production; no API-1 line = the link found API 2); old Collector 0.3.1 + new Translator PASS (production, translator self-test 6/6); new Collector + old Translator 0.3.1 PASS (production, collector command self-test; logs "Translator API 1 has no isTranslation"); each new jar alone PASS (dev, self-tests 6/6 and 2/2). Known gap: a 0.3.x Translator marks its output in its own core, so a 0.4.0 Collector next to it can't skip its translations (it rarely sees them: chat is read before the Translator changes it).

## Invariants

- The collector must never store player chat or player names, and never upload anything.
- Player chat translations are never written to disk, and the prefix/name part of a player line is never sent to the model.
- The translator must never throw into the game: `TranslatorMod.translate` returns the original on any error.
- The translator downloads nothing. Its network use is the LLM server the player configures (default `127.0.0.1`) and, only when the player picks it and enters their own key, an online translation service (0.3.0).
- Player chat goes only to an engine whose `local()` is true (this PC or a private network), never to an online service.
- Mixins only touch client classes; text displays check `level().isClientSide`.

## Status (2026-10-27)

- Proven out of game: everything in the test table, including a real install from Hugging Face.
- **In-game test on Monumenta passed** (2026-10-27, test-plan steps 1–9: loading, Hunyuan, chat display/hover, UMM shard, Crowdin export, purge). It led to the privacy, § code, own-name, item-link and clean-up fixes now covered by the tests. Steps 10–11 (the exchanger, the machine cache without Ollama) also passed in game (user, 2026-11-11).
- Not built: remote sync of translation files (like the updater does for the pack), a shared translation repo. Other LLMs would work through the server engine with their own prompt/template.
