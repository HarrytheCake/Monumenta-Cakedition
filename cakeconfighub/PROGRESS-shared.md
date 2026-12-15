# Shared settings (CakeConfighub 0.2.0): progress notes

Branch `cakeconfighub-shared` (worktree `F:/cake-worktrees/cakeconfighub-shared`). Never push, never merge into `main`.
Design: the main folder's `docs/cakeconfighub-shared-settings-design.md`, ADR 0018 (amends 0011, 0014), `GLOSSARY.md`.
Reference for everything built: `AGENTS.md` "Shared settings". This file is for whoever takes over; delete it when 0.2.0 is merged.

## Account keys + share links (2026-12-10, author's choice after Mojang refused the Worker)

Built in the main session (`45aedd0` core + commands, `7033412` screens; server `cakecloud-real` `8f3c38a`). Reference:
`AGENTS.md` "Cloud" (first bullet "Account keys + share links"). Author's answers: key = letters + digits only, shown in
groups with dashes (dashes/spaces/case ignored when typed); each PC keeps a copy and can always show it; Minecraft
sign-in kept for self-hosters; share links now: a friend's copy ("<name> (shared)"), updatable from the link until
revoked, one per slot, ending with the account.
- Tests: 242 core tests (`AccountKeyTest` 6: formats, `SharedLinks`, names, the whole flow against the real Go server);
  cloud self-test 82/82 en_us + zh_cn (Fabric 1.20.4); ten jars build. Old-look targets (seven): build only.
- Found by the self-test and fixed: `Message.toString()` carried the key (now `copy=<hidden>`); a copy took the
  owner's `name` on every update.
- Test instance: `cakeconfighub-0.2.0.jar` = the `7033412` Fabric 1.20.4 build (previous one in that session's
  scratchpad `testinstance-old-jars-2026-12-10-keys/`).
- **Deployed 2026-12-10** (author asked; Worker version `f2276279`, `check --new-account` 75/75 PASS). Was: refused at first; the author runs
  `npx wrangler deploy` in `cakecloud/server/worker`, then `cakecloud-server check --new-account <worker URL>`). Until
  then the Worker still runs the old server: Make a new account answers with an unknown-path error there.
- Open for the author: none of the answers above changed; wording of the new strings (en/zh) on a look.

## Recipe viewers: JEI-family sharing (2026-12-10, author's answer E4: "do it after the subagent finishes")

Started by a subagent that stopped before committing (uncommitted `CrossMod` + five core files found 2026-12-10),
finished in the main session. No game launch, no push. Reference: `AGENTS.md` "Cross-mod ids"; plan and pairs: the maps
repo's `data/recipe-viewers.md` (section "Built").
- Core: `shared/CrossMod` (group `recipeviewer` = EMI → REI → JEI, JEI key-binding alias table, `keysLedByMaps`),
  `MapSettings.specs` (members only, the higher rank leads, `modsOf`), `KeySettings` (cross-mod aliases, led-by-maps
  set, group Mods, folders), `ConfigMap` (a map's `keyAliases` value may not hold ":"), `SharedSettings.keysLedByMaps()`
  (reads the maps quietly: `specs()` already logs their problems), `SettingTree.crossModFolders`.
- Every target's `SharedSettingsClient.keys` passes `keysLedByMaps()`; the 1.20.4 screen names the folder
  (`cakeconfighub.ui.tree.crossmod.recipeviewer`, en/zh_cn/zh_tw). The other seven targets' old screens show the
  namespace as it is (`recipeviewer`).
- JEI's six bundled maps: `ingredientList.maxRows`/`maxColumns` → `recipeviewer:` ids (setting ids change: fine, 0.2.0
  isn't released). `ModMapsTest` accepts a member's cross-mod ids.
- Maps repo (main): REI + EMI maps' shareIds, `jei-152`, schema pattern, validator checks, AGENTS/CONTRIBUTING/README.
- Tests: 236 core tests (new `CrossModTest`, 8), ten jars build. Not run in game; no Fabric self-test (no rendering,
  screen layout or mixin change beyond a folder title).
- **Author's answers 2026-12-10: R1, R2, R3 all yes** (kept as built).
- Former questions (R1-R3):
  - R1. Priority EMI → REI → JEI where two run together (EMI draws the overlay when it runs on top of JEI). OK?
  - R2. JEI's `showRecipe2` / `showUses2` (second bindings) stay plain key bindings, and EMI's `view-recipes` /
    `view-uses` bound on two lines stay each instance's own. OK?
  - R3. Folder name "Recipe viewers (JEI, REI, EMI)" / 配方查看器 / 配方檢視器. OK?

## EMI (2026-12-10, author's go via Discord, question K5)

Built by a subagent while the author was away (no game launch, no push). Core: new file type **`css`** (`configmap/CssDoc`,
`Format.CSS`) for EMI's `config/emi.css` and hotkey format **`emi`** (`KeyFormat.EMI`); `ConfigDoc.Repeated` (a key
written more than once); `ConfigMap` refuses a css option key that isn't `section.key`. Tests: `CssDocTest` (doc, limits,
map options, every bind text in the live files round-tripped), `EmiMapTest` (sync through `MapSettings`); core 226 tests
pass, all ten jars build. Maps repo: `css` in schema/validator/draft_map, `maps/1.20.1/forge/emi.json5` + two samples,
`data/recipe-viewers.md` (cross-viewer proposal, not built). Not run in game.

**Format learned only from live files** (read-only): EMI 1.1.22 (Create 2 Mekanism: Sky Edition 2, MCSummer, two Star
Technology copies), 1.1.24 (Star Technology CE, Star Technology(1)), 1.0.30 on 1.19.2 (Enigmatica 9 Expert; its
`defaultconfigs/` copy not used). Each was rewritten by EMI during a logged game start (file time inside the session
of `logs/latest.log`; E9E's live copy has keys its shipped `defaultconfigs/` copy lacks). CRLF, a tab before each
declaration, a `/** */` comment above each; values bare (`true`, `256`, `12, 100`, `lookup-history 2`) or quoted
(binds); `view-recipes` / `view-uses` written twice (key + mouse button).

**Decisions (subagent; the author may overrule):**
1. **Untyped like ini**: values are raw text; a quoted value reads without quotes and keeps its quotes when written; a
   new key copies the section's quoting (binds quoted) and goes before the section's `}`.
2. **Strict reader**: anything unknown (selector without `#`, nested `{`, missing `;`, unclosed comment/quote, `//`
   comments, comments inside a declaration) makes the file unreadable, so CakeConfighub leaves it alone. Limits: 1 MiB,
   10 000 declarations, names 128, values 4096 characters, no nesting.
3. **A key written twice** reads as `ConfigDoc.Repeated`: for a key option in format `emi` it is a combo (kept, never
   written; `set` refuses it), for every other option unreadable. So EMI's `view-recipes` (R + left click) stays each
   instance's own until a player binds one key.
4. **`emi` format**: `ctrl`, `shift` (order `ctrl shift`, one space) + Minecraft's key name; only text written back
   exactly is a key (so `shift ctrl x`, double spaces = combo). `alt` isn't in a live file: combo, Alt values not
   written (as REI's unconfirmed bits). Other words = not the format (BAD).
5. **Map** (Forge 1.20.1 only, `>=1.1.22 <1.2`; no other target has a live file): preferences shared; batched renderer
   and the recipe screen's pixel sizes device-only; not mapped: cheat mode + cheat binds + delete-cursor-stack (items),
   hide-stack binds (index editing), `enabled` (toggled by a hotkey), `#dev`, list values, and every enum (value lists
   not known from the files: same rule as REI's map). Details in the map's header.

**Author's answers (Discord, 2026-12-10, "ye do that" = the recommendations):** E1 wait: EMI's enums stay unmapped
until a throwaway EMI run shows their full value lists; E2 keep the recipe-screen pixel sizes device-only; E3 OK: the
craft-* hotkeys stay mapped as preferences (only the key choice is shared). E4 yes: built (section "Recipe viewers"
once done). E5 Fzzy Config left out (= K5).

**Former questions (answered above):**
- E1. Enums: map EMI's enums with only the values seen in live files (a value outside the list reads as unreadable),
  or wait for a throwaway EMI run to read the full lists from its settings screen (recommended; same as REI)?
- E2. Recipe-screen height/width/margin marked device-only (they follow the window); JEI's first-wave
  `recipes.recipeGuiHeight` is shared. Keep EMI's device-only?
- E3. EMI's craft-* binds move ingredients on a press (like JEI's transfer keys): mapped as preferences. OK?
- E4. Cross-viewer sharing (JEI/REI/EMI, `cakeconfighub-maps/data/recipe-viewers.md`): build the hotkey part (needs a
  neutral namespace, a `KeySettings` alias table for JEI's key bindings, and a rule for two viewers in one instance)?
- E5. Fzzy Config `keybinds.toml` (K5): not built. Not trivial: each key is a TOML table with `ctrl`/`shift`/`alt` as
  `"default"`/true/false (a "don't care" state the shared key value has no way to say), `type` keyboard/mouse and a
  short key name (`page.up`); only its config screen's navigation keys. Recommended: leave out.

## Key lists (2026-12-10, author's answer K1: combined keys "shall be saved and shared")

Built by a subagent while the author was away (no game launch, no push). Core only: `KeyFormat` (`Hotkey` = `Combo` |
`KeyList`, `ofKeys`, `hotkey(text)`, `MAX_KEYS` 8), `Value` type `keys`, `Convert`, `ConfigMap` (read/toFile/allows take
list text), `Limits`, `KeySettings` (refuses a list), three lang keys per language; 1.20.4 screens show a list as
"M + A". Tests: `KeyFormatTest.keyLists` + the MaLiLib tests (every live MaLiLib list from the author's PC now round-trips
as a key list), `KeyMapTest` (lists read, written, travelling A → B through a profile, profile entries, caps, a key
binding refusing a list). Reference: `AGENTS.md` "Key lists".

**Decisions (subagent; the author may overrule):**
1. **One normalisation rule** (`KeyFormat.ofKeys`): a list that is exactly left Ctrl, Shift, Alt (those present, in that
   order: MaLiLib's own write order) and then one key *is* that key + modifiers, a `key` value; so every hotkey that met
   vanilla key bindings before still does, both ways. Every other list (another modifier order, a right-hand modifier,
   two plain keys) is a `keys` value and meets only other key lists: MaLiLib cares about the order keys are held in, so
   "LEFT_ALT,LEFT_CONTROL,S" isn't Ctrl+Alt+S.
2. **New value type `keys`** (an ordered list of Minecraft's key names), not an extra field on `key`: an older build
   would read `{ key, modifiers, keys }` as a plain key and write the wrong hotkey. Older 0.2.0 test builds keep a
   `keys` entry untouched (unknown type), with one gap: a build whose instance has the same setting as a single key sees
   "no entry" and puts its own value over it. Only test builds are affected (0.2.0 isn't released).
3. **Lossless or untouched, as before:** a MaLiLib text is a KEY only when it is written back exactly (no spaces, no
   repeats, at most 8 keys); anything else stays a combo, the player's own. Only `malilib` writes a list; the other
   formats and vanilla key bindings refuse it (logged, the instance keeps its own).
4. **EMI's two-line binds stay per instance** (`view-recipes` = R *or* left click: alternatives, not keys held
   together). A clean way would need a second value type ("one of these binds"); not built. Recommended: wait until a
   player asks.
5. **Caps:** 8 keys per list (`KeyFormat.MAX_KEYS` = `Limits.KEY_LIST`), key names 64 characters (as for `key`), a
   profile entry with more than 64 items isn't read at all (kept, `Limits.KEY_LIST_READ`).
6. **K2 now** ("default combos never overwritten", kept): with K1 a MaLiLib "M,A" is a shareable value like any other, so
   newest wins for it (an instance still on Litematica's default "M,A" takes the "Ctrl+M" chosen elsewhere when that is
   newer, and the other way round). K2's rule now covers only what still can't be held (EMI's two-line binds, a REI bit
   it doesn't know, MaLiLib text with spaces/repeats/over 8 keys).

**Questions for the author:**
- KL1. Decision 6: is it OK that a hotkey still on its default "M,A" now takes part in newest-wins (it's a value like
  any other), or should a mod's *default* combo keep K2's old "never written over" treatment (would need the map to know
  each default)? Recommended: as built.
- KL2. Hub: a key list is typed as `key.keyboard.m,key.keyboard.a` in the text box (no capture widget, as K4). OK?

## REI Alt/Shift bits (2026-12-10, author's answer K3)

`KeyFormat.REI` knows all three bits of Cloth Config's `Modifier` (REI's public source; only the constants were read):
ALT 1, CONTROL 2, SHIFT 4, OR-ed into a short. So Alt+X, Shift+X, Ctrl+Shift+X (and Alt+Ctrl+Shift) are read, shared and
written; round trips in `KeyFormatTest.reiFormat`, `KeyMapTest` writes Alt+Shift+H as `modifier: 5`. A bit above 4 (a
newer REI) is still a combo (kept per instance); a negative, non-whole or over-a-short number is BAD. Not run in game.

## Key type (2026-12-10, branch `cakeconfighub-keymap`)

Author's idea (CLAUDE.md "Not built, idea: a `type: "key"` map field"), built by a subagent while the author was away
(Discord request: no game launch, no push). Branch `cakeconfighub-keymap` from `cakeconfighub-shared` `0fbaae6`,
worktree `F:/cake-worktrees/cakeconfighub-keymap`. Only map loading, value conversion and sync changed (core
`configmap/KeyFormat` (new), `ConfigMap`, `ConfigFile`, `shared/Convert`, `shared/MapSettings`, three lang keys per
language); **no screen code**, so merging next to the Cloud-screens work touches different files. Reference:
`AGENTS.md` "Mods' own hotkeys"; glossary "Hotkey format".

**Built:** option `type: "key"` with `format` = `vanilla` | `malilib` | `rei`. Core tests 215 (13 new: `KeyFormatTest`,
`KeyMapTest`), all ten jars build. Not run in game (no game launches; hub and sync code paths are unit-tested only).

**Decisions (made by the subagent; the author may overrule any):**
1. **No new value type.** A mod's hotkey is shared as the existing `key` value (Minecraft's key name + sorted
   alt/control/shift), the one vanilla key bindings use; profiles stay format 1 and older 0.2.0 test builds read them.
2. **Canonical text** `control+key.keyboard.g` is a key option's typed value (hub text box, pack defaults, a map's
   `default`), parsed by `KeyFormat.canonical`. Only Minecraft's own key names (InputConstants' list: keyboard keys,
   mouse buttons 1-8, `key.keyboard.unknown` = not bound, never with modifiers) are accepted, so an untrusted profile
   can't hand REI/Shulker Box Tooltip a name they would throw on. String caps: a file's key text over 256 characters
   isn't read; profile key names/modifiers keep `Limits.KEY_CHARS` (64).
3. **Lossless or untouched.** A file value is KEY (written back exactly as it was read), COMBO (a real hotkey of the
   format the canonical form can't hold) or BAD (not the format). A present COMBO/BAD value is **the player's own**:
   `MapSettings.list` leaves the setting out (nothing into the profile, nothing written over it, no sync-log line
   every start), `apply` refuses it (`fit.keyKept`). A missing value is listed like any option (profile value added).
4. **A profile value the format can't write isn't written** (`fit.keyFormat`: e.g. Alt+G for `rei`, any modifier for
   `vanilla`); an unknown key name doesn't fit (`fit.noKey`, existing key).
5. **MaLiLib:** GLFW's key names without `GLFW_KEY_` (`LEFT_CONTROL`, `PAGE_UP`, `KP_MULTIPLY`, `COMMA`, `1`, `F3`),
   mouse `BUTTON_1` = left, `BUTTON_2` = right (Litematica's easy-place use key), `BUTTON_3` = middle, `BUTTON_4..8` =
   `key.mouse.4..8`; "" = not bound. Written LEFT_CONTROL, LEFT_SHIFT, LEFT_ALT (that order, as the live
   "LEFT_CONTROL,LEFT_ALT,S"), then the key. **Only left-hand modifiers** count (MaLiLib tells left from right; vanilla
   and Amecs don't): "RIGHT_CONTROL,G" is a combo. A modifier key alone ("LEFT_ALT", "RIGHT_CONTROL") is a plain key.
   Names checked in live files: digits, letters, F3, F8, COMMA, UP, PAGE_UP/DOWN, KP_MULTIPLY, KP_SUBTRACT,
   LEFT_ALT/CONTROL/SHIFT, RIGHT_CONTROL, BUTTON_1-3; the rest follow GLFW's names unverified (LEFT_SUPER, WORLD_1/2,
   MENU, KP_ADD, BUTTON_4+).
6. **REI:** `{ keyCode: "<key name>", modifier: <bits> }` under the option's key (`KeyFormat.Fields`; the map key
   points at the object, `ConfigFile` reads/writes `keyCode` + `modifier`). Bit 2 = Ctrl is proven (live hideKeybind
   O + 2 = REI's Ctrl+O default). ~~Alt/Shift bits are not proven~~ **Done 2026-12-10 (K3):** alt 1, shift 4 from
   Cloth Config's `Modifier` (section "REI Alt/Shift bits" below). `useNativeKeybinds: true` makes REI use vanilla key bindings, which `KeySettings` shares anyway.
7. **JEI and AE2 need nothing:** their hotkeys are vanilla `KeyMapping`s in options.txt (checked: `key_key.jei.*` /
   `key_key.ae2.*` lines in MCSummer and 1.20.1(1); their config files hold none).
8. Bundled maps unchanged (Shulker Box Tooltip's `controls.*Key.code` is the `vanilla` format, but the only file on
   this PC (Deepa Lite) is the install-time copy, not a live one).

**Maps repo (`cakeconfighub-maps/` on main):** REI 1.20.4 map + 10 hotkeys + `useNativeKeybinds` (sample's
`basics.keyBindings` added from the same live Deepa Lite file), Forgematica 26.1.2 + 99 hotkeys (`Hotkeys.*.keys`
except easy place, and each mapped toggle's `.hotkey.keys`), MaFgLib 26.1.2 + 4; schema (`type: "key"`, `format`),
validator (`format` field; a sample's COMBO value is fine and counted, BAD is an error), `allowedKeys` for
`litematica:Hotkeys.invertGhostBlockRenderState.keys` ("host" in "ghost"), AGENTS.md/CONTRIBUTING/validator README.
Validator against this branch: 154 maps / 215 samples / 0 errors (14 combo values counted).
**Validator note:** the frozen `F:/cake-worktrees/maps-validator-core` (`81b7c5c`) can no longer compile the updated
`ValidateMaps` (no `KeyFormat`) and would refuse `type: "key"`: move it to this branch's head (or a later merge) before
the next map round; CI's `CAKECONFIGHUB_REF` must name a commit with `KeyFormat`. `tools/schema_check.py` not run
(Python `jsonschema`/`json5` modules missing).

**Author's answers (Discord, 2026-12-10):** K1 combined keys ("M,A") **shall be shared**: build the ordered key-list value. K2 keep (default combos never overwritten). K3 option (b), settled from REI's public source: Cloth Config's `Modifier` (LGPL-3.0, from Amecs; REI is MIT; only the constants taken) = ALT 1, CONTROL 2, SHIFT 4, OR-ed into a short; matches the live file's Ctrl = 2 (read on cloth-config `v8`, the 1.20.4-era branch is gone from GitHub). K4 yes (text box for now). K5 EMI yes (built, section "EMI"), Fzzy Config skipped (= E5). JEI-family sharing (= E4): yes, build after the EMI job ("record as plan, do it after the subagent finishes").

**Former questions (answered above):**
- K1. Two plain keys (MaLiLib's "M,A", most of Litematica's defaults) aren't shared. A later `keys` value type (an
  ordered key list; older builds keep an entry with an unknown type untouched) could carry them. Recommended: wait
  until a player asks.
- K2. Decision 3 means an instance whose hotkey is still a default combo ("M,A") never receives the Ctrl+M the player
  chose in another instance. Alternative: write over combos like other option kinds write over unreadable values.
  Recommended: keep (the rule given for this job: "never written, kept as the player's own").
- K3. REI's Alt (1?) and Shift (4?) bits: a throwaway REI 14.1 run with Alt+X and Shift+X set in its screen, then one
  line in `KeyFormat.REI` `KNOWN_BITS`.
- K4. Hub: a key option shows a text box with the canonical text (no key-capture widget; screens untouched on
  purpose). Every key option so far is in a `hub: false` map, so no player sees it. A capture button later?
- K5. (EMI built 2026-12-10: section "EMI" above.) More formats seen on this PC, not built: EMI `config/emi.css` (`"ctrl key.keyboard.o"`, easy, but `.css` is no
  file type of CakeConfighub or the maps repo), Fzzy Config `keybinds.toml` (ctrl/shift/alt as "default"/true/false +
  type + key in a table). Maps not written yet although live files exist: Tweakeroo (1.20.1 Fabric), TweakerGE /
  Forgematica / MaFgLib (1.20.1 Forge, KumoOTagayasu).

## Cloud merge (2026-12-09/10, ADR 0025)

The CakeCloud client (branch `cakecloud-real`, head `2d06c4f`, folder `cakecloud/`) moves into CakeConfighub;
CakeCloud = the Go server only (stays in `cakecloud/server/` on its branch, not copied here). Author's decisions 1-11
in the main folder's CLAUDE.md bullet "CakeCloud client merged into CakeConfighub".

**Status 2026-12-10 (main session):** merge done and reviewed (screenshots looked at: en signed in, zh_cn signed out,
no cut text). Fabric 1.20.4 jar from `66a4629` is in the author's test instance as `cakeconfighub-0.2.0.jar` (not in
`1.20.4(1)`). Waiting for: the author's look at the Cloud tab, answers to Q-C1..Q-C6 below, then the real Mojang
sign-in against the Worker (type its address into the field: `OFFICIAL_SERVER` is empty) and
`cakecloud-server check --token`.

**Done**
1. Core (package `cloud`): Api, HttpCloud, Gzip, CloudException, CloudConfig, SyncState, Files2, ProfileMerge, Sync,
   LocalProfiles, StorageProfiles (was ConfighubProfiles), CloudService (keys `cakeconfighub.cloud.*`, old
   `cakecloud.*` keys in a saved last result mapped over), `CloudPaths` (was CakePaths), `Cloud` (facade: pack switch,
   lazy service, one press at a time on a daemon thread, answers on the game thread through `Cloud.Game`),
   `CloudChat` (core of `/cakeconfighub cloud …`). `json/Json.java` (CakeCloud's Map/List JSON on CakeConfighub's
   Json5, depth 64). `SharedChat.button` public + `confirmLater`; `SharedSettings.cloudOn()` = picked storage isn't
   the folder **or** `Cloud.signedIn()` (This PC column, Q3); `CommandHelp.CLOUD_LINES` + `withCloud`. 499 lang keys
   in all three languages. Tests: the 10 CakeCloud client test classes moved (CloudDirTest/CloudLangTest rewritten,
   NoConfighub test dropped), `core/build.gradle` `buildGoServer` (source `-Pcakecloud_server_dir`, else
   `../cakecloud/server`, else the `cakecloud-real` worktree; skipped without source or Go; Go must be on PATH:
   `export PATH="/c/Program Files/Go/bin:$PATH"`). Core: 202 tests, 0 skipped with Go.

2. Per version (all five common folders): `CloudGlue` (`Cloud.Game`: render-thread execute, Mojang session via
   authlib joinServer (1.20.1: GameProfile; 1.21.11/26.1.2: `services().sessionService()`, `net.minecraft.util.Util`),
   link via ConfirmLinkScreen), installed from `CakeConfighubClient`'s static block; `cloud` subtree in
   `SharedChatCommands` (same file everywhere, only when `Cloud.enabled()`); `HelpLines` with `withCloud` while on;
   Fabric `"breaks": {"cakecloud": "*"}`, NeoForge `type = "incompatible"` (not Forge 1.20.1). All nine compile.

3. 1.20.4 UI (`SharedSettingsScreen`, Fabric + NeoForge): tab order Settings, Profiles, **Cloud**, Backups, Sync log
   (Cloud left out while the pack switch is off; usable before the first join). Signed out: hint, Server field + Save,
   "Official server" link only when `Api.OFFICIAL_SERVER` is set, green Sign in with Minecraft (greyed without a saved
   server), the sign-in note, quiet "Use a pairing code…" link → code field + Pair. Signed in: cyan square + "Signed in
   as X on Y", green Sync now top right (where Pull now sits on Settings), last sync · slots · kept until (or the last
   answer / Working…), the profile rows in a panel (tick icon button, name ★, state, Replace cycle button when waiting),
   bottom row Web page (aqua) / Sign out / Delete account… (red, ConfirmScreen). Settings tab footer: green "Cloud: Sync
   now" while signed in. Presses greyed while one runs (tick() rebuilds when busy flips). Legend: "New settings follow
   their folder" moves to its own line under the boxes when it doesn't fit (the unused `.short` key dropped).
   `CloudService.lastSync()` added. Compiles on all nine.

4. Tests (2026-12-10). `./gradlew build` all nine targets OK (jars in `build/libs/` from `66a4629`, 12:54). Core 202
   tests, 0 skipped with Go on PATH. New Fabric 1.20.4 self-test `cloud` (`CloudSelfTest`): starts the Go server itself
   (`serve --pairing`, 127.0.0.1, data in the scratch folder), walks the Cloud tab and `/cakeconfighub cloud …` through
   the real command tree; 47/47 PASS in en_us and zh_cn. Older modes all PASS: 1 (7), world (3), commands (54, two new
   cloud checks), list, shared A 17 / B 29 / C 10, ui en 25 / zh_cn 25. Screenshots (en + zh_cn, signed out, pairing,
   signed in, synced, Settings footer, deleted): `build/cloud-screenshots/`. Fixes from them: list panel drawn under
   the row buttons (it dimmed the ticks), shots taken a few ticks after a change, times shown as "ago" and kept-until
   as a day (`CloudService.shownTime/shownDay`), zh hint without spaces around the number (wraps cleanly).
5. Docs: ADR 0025 + amended-by notes on 0018/0022/0023 (main folder `docs/adr/`, local), AGENTS.md "Cloud", README
   (players + pack makers), GLOSSARY (Cloud, Pack switch, Signed in, Slot, Tick; Storage reworded), main-folder
   `docs/ROADMAP.md` + `docs/cakeconfighub-ui-redesign.md` status lines. Modrinth "External system interactions" ON
   for CakeConfighub (in ADR 0025 + AGENTS.md).

Commits: `bbdd977` core, `b410c29` commands/glue/metadata, `8c6676e` Cloud tab, `96df3f6` progress, `1ac5da4` cloud
self-test + fixes, `66a4629` command self-test, then the docs commit.

**Next (after the author)**
- The author's look at the Cloud tab (screenshots) and answers to Q-C1..Q-C4.
- A real "Sign in with Minecraft" needs a server address: type the temporary Worker address on the Cloud tab (the
  self-test never contacts it), then `cakecloud-server check --token`. `OFFICIAL_SERVER` stays empty until the
  custom domain + rate limiting.
- Test instance / `1.20.4(1)`: not touched by this job; the coordinator swaps the Fabric 1.20.4 jar in if wanted.
- Pack later: `cloud.json5` with `enabled: false` → `PACK_OWNED`; CakeConfighub changelog line.
- Cloud tab on the seven other targets: **built 2026-12-10** (next section). A standalone `cakecloud` jar next to
  CakeConfighub is refused by Fabric/NeoForge metadata (not tried in game).

### Cloud tab on the other seven targets (2026-12-10)

Main session's request via Discord (author away: only prompt-free work, nothing run in game). Forge 1.20.1, Fabric
1.20.1, Fabric/NeoForge 1.21.1, Fabric 1.21.11, Fabric/NeoForge 26.1.2 had only `/cakeconfighub cloud …`; now their
Shared settings page has the Cloud tab too. Reference: AGENTS.md "Cloud" → "Cloud tab on the other seven targets".

- **Approach:** added to each version's **old** `SharedSettingsScreen` (four common folders, one identical block; the UI
  redesign stays 1.20.4 only: porting it = `CakeWidgets` + `SettingTreeList` + the new hub/mod pages, ~1500 lines per
  version with that version's render API, far bigger than this job). Plain vanilla buttons, no tints or icons.
- **Behaviour = 1.20.4's:** signed out = hint, Server + Save, Official server (only when set), Sign in with Minecraft
  (greyed without a saved server), sign-in note, "Use a pairing code…" → code + Pair; signed in = "Signed in as X on
  Y" + Sync now, profile rows (tick button, name ★, state, Replace when every slot is taken), Web page / Sign out /
  Delete account… (asks). Presses greyed while one runs; local presses (tick, Replace, Save) at once, server presses
  in the background. The line under the title shows Working… / the last answer / last sync · slots · kept until.
  "Cloud: Sync now" sits in the row above the tabs on the Settings tab while signed in (where other mods' actions go).
- **Layout choices:** five tab buttons get narrower (50 wide + Done 50) while Cloud is there; four as before when the
  pack switched the cloud off. The tab switch now clears the last message (as on 1.20.4).
- **This PC:** these pages always had a per-row All PCs/This PC button, so nothing to show once signed in.
- **Forge 1.20.1:** the page is a client screen, so its buttons act locally like every other page button there; only
  chat buttons are SUGGEST-only on Forge 1.20.1 (unchanged).
- **Tests:** `CloudLangTest.everyKeyTheCodeUsesExists` now reads every version's common code (was 1.20.4 only). No new
  lang keys (the tab reuses 1.20.4's). Full `./gradlew build` (JDK 25, Go on PATH) 2026-12-10 from `d7913ce`: all ten
  jars build, core 202 tests, 0 failed, 0 skipped (the jars in `build/libs/` are now from this build).
- **Not run in game (build + unit tests only):** the Cloud tab and the Settings tab's "Cloud: Sync now" on all seven
  targets: layout at small GUI sizes and in zh_cn/zh_tw (tab buttons 48 px wide, the hint wrapping), sign-in, pairing,
  Sync now, ticks, Replace, Web page (ConfirmLinkScreen back to the page), Sign out, Delete account, busy greying.
  No cloud self-test mode on these versions (1.20.4's `CloudSelfTest` drives 1.20.4's widgets).
- **Author's answers (2026-12-10, via Discord: "Both ok"):** (Q-C7) these versions keep the Cloud tab in the old
  look rather than the redesign: OK. (Q-C8) the signed-in tick is a small button showing ✔ or nothing (no icon sprites
  on these versions): OK.

**Decisions made here (not in the brief)**
- Pack switch = `config/cakeconfighub/cloud.json5` `{ enabled: false }`; missing file/key = on (**off since 2026-12-16**,
  `Cloud.DEFAULT_ON`, until the author's cloud test); unreadable or not true/false = off; `-Dcakeconfighub.cloud=true|false` overrides; read once per game.
- Cloud files in `<deviceRoot>/cloud` (= `%APPDATA%/.cake/cloud`, where standalone CakeCloud kept them since
  2026-12-08, so a sign-in carries over; in dev runs with `-Dcakeconfighub.sharedDir` the scratch folder's `cloud/`);
  `-Dcakeconfighub.cloudDir` moves them (tests); the old `-Dcakecloud.dir` is gone. One-time move from
  `<Cake folder>/cloud/` kept.
- The cloud syncs the shared folder's profiles of this instance's Cake folder (as CakeCloud did).
- Bare `/cakeconfighub cloud` = status with buttons on every version (doesn't open the tab, so commands-only targets
  behave the same). Extra subcommands `server`, `pair`, `tick`/`untick`, `replace` so commands-only targets can do
  everything. Status/slots buttons RUN; everything that changes something SUGGEST; delete = [Confirm].
- Forge 1.20.1 declares no incompatibility (FML 47 has no such type and there never was a Forge CakeCloud jar).
- API_VERSION stays 3; `addSharedSettingsAction` stays.
- Lock order: `Cloud.signedIn()` reads `client.json` without the service lock (the SharedSettings lock may be held);
  `CloudService.config/overview/status/lastResult` are unsynchronized for the same reason.

**Questions for the author (Cloud merge)**
- Q-C1 Tab order: Settings, Profiles, **Cloud**, Backups, Sync log (Cloud next to Profiles, usable before the first
  join so a new PC can sign in and fetch profiles). OK, or Cloud last?
- Q-C2 The slot count in the signed-out hint ("keeps up to %s of your profiles") shows 3 until the first Sync now
  tells the real number (the official server's limit). OK?
- Q-C3 Pack switch file `config/cakeconfighub/cloud.json5` `{ enabled: false }` (pack-owned, ADR 0007): goes on
  `PACK_OWNED` in `tools/packwiz_sync.py` when CakeConfighub 0.2.0 ships. A file that can't be read = off. OK?
- Q-C4 Bare `/cakeconfighub cloud` shows status + buttons in chat (doesn't open the tab), the same on every version.
- Q-C5 Extra subcommands beyond the brief (`server`, `pair`, `tick`/`untick`, `replace`) so commands-only targets can
  do everything the tab does. Keep them?
- Q-C6 The cloud tab's tick/Replace/Save presses are local (no network) and run at once; only server presses go to the
  background and grey the page. OK?

## UI redesign (2026-12-09)

Author approved the mockups 2026-12-09 ("looks good now"; spec `docs/cakeconfighub-ui-redesign.md` in the main folder,
mockups Main/FirstTime/Hub/ModPage drawn at GUI scale 2). **Built for Fabric/NeoForge 1.20.4 only** (`1.20.4/common`);
the other seven targets keep the old screens but build and pass the unit tests with the core changes. Commits:
`6f3dd09` (core model + tests + lang), `03078f7` (screens, widgets, icons, `UiSelfTest`), the docs commit after it.
Reference: AGENTS.md "Screens and entry points", "Shared settings" (Page, New settings follow their folder), "UI self-test".

**What's built:** hub (sharing strip + Shared settings…, search over mods and setting labels, one row per mod with
icon / letter tile, state line, "◆ n from the pack", Shared / This PC / Stays here, reasons for greyed mods, Done);
mod page (the tree with sections as folders and each option's control, Reset only where the value differs, ◆ / ⚔ / *,
legend, Reset this mod / Cancel / Save green; no box column and one quiet line while sharing is off); Shared settings
page (tabs on top, Join tab while off, joined Settings tab with status + Pull now, search + Open all / Close all, the
tree, legend, Turn off sharing… red + Done; Profiles / Backups / Sync log). Widgets: vanilla button sprites tinted at
runtime (no copy of Mojang's art), five small icons drawn for the mod, vanilla tab buttons (Enter/Space too).

**New settings follow their folder: storage.** One sorted id list `seen` in this instance's `shared.json5` (every
setting id the instance has listed; written only when non-empty). Rule (`SettingTree.follow`, applied by
`SharedSettings.followFolders` before every non-join sync and on each refresh of the page): an id not in `seen` is
pinned when the nearest folder above it that has seen settings has all of them pinned; otherwise it travels. A side
with no seen id at all (state files from before this change, a side met for the first time) is only recorded, so an
upgrade pins nothing; a join marks everything listed as seen. Cost: one id per setting (~130 ids for vanilla + keys).
Possible different rule (question 2 below): a new setting in a **dashed** folder could follow the majority instead of
travelling.

**This PC column signal** (`SettingTree.showThisPc`, `SharedSettings.marks().showThisPc`): shown when the profile has a
device part from **another device id** (every PC that syncs writes one for the device-only video options, so a second
PC shows up after its first sync; an unreadable part counts), or **any hand device-only mark** (so a mark made once
never hides), or **cloud on** (`shared.json5` storage isn't the folder, or an `addSharedSettingsAction` from a mod id
starting with `cakecloud`). CakeCloud's pairing state itself isn't visible to CakeConfighub (question 3).

**Different from the mockups, and why:**
- Key bindings are split by the game's categories (Movement, Inventory, …), one level more than the mockup (35+ keys
  in one folder were hard to scan; the box works the same on each level). Key bindings come first under Minecraft.
- Only the top folders (Minecraft, Mods) start open on the Shared settings page; the mod page opens every section.
- The profile's three group switches moved to the Profiles tab (joined only); folders of a switched-off group are
  greyed with "its group is off in the profile".
- Backups and Sync log are greyed only while the instance **never** joined (after Turn off they stay usable, because
  Restore is how a player undoes a join).
- Turn off sharing… asks first (ConfirmScreen). Boxes and This PC marks on a **mod page** wait for Save (the page's
  other changes do too); on the Shared settings page they apply at once (as Pin did).
- API action buttons (CakeCloud's Sync now) sit in the footer between Turn off and Done (the old row above the tabs
  is gone).
- Join list rows say "changed 10 min ago, n setting(s)"; the mockup's "used by 4 instances" isn't known (instances
  aren't recorded in a profile).
- Hub state line for Minecraft is "23 setting(s), 2 changed by you" (the mockup listed its groups).
- The list background: a dark panel on the Shared page and Join list (as in the mockups), vanilla 1.20.4's dark list
  on the hub and mod page.
- Profiles / Backups / Sync log tabs kept their old content and positions (moved under the tab bar).

**Open points / questions for the author:**
1. Key binding categories as subfolders: **keep** (author 2026-12-09).
2. New setting in a dashed folder: travels (built) or follow the majority?
3. This PC column with CakeCloud: shown as soon as CakeCloud is installed (its page action), or only once paired?
   CakeConfighub can't see pairing today; CakeCloud would have to tell it (API).
4. "Don't offer this again" keeps the page open and turns into "Offer sharing again in this instance" (reversible),
   rather than closing the page.

**Tests:** core 143 (+ `SettingTreeTest` 11: tree/order, tri-state, folder click, This PC column rule incl. unreadable
parts, follow rule, `followFolders` through `SharedSettings` with the state file round trip, old state files).
Fabric 1.20.4 dev client (fresh `-Dcakeconfighub.sharedDir` scratch folders, `pauseOnLostFocus:false` in the run's
options.txt, or a world run stalls behind the pause menu): mode 1 7/7, `world` 3/3, `commands` 52/52, `list` PASS,
shared A 17/17, B 29/29 (zh_cn), C 10/10, new `ui` 25/25 in en_us and in zh_cn (nine screenshots each:
`cakeconfighub-ui-<lang>-1-first-open` … `-9-join-after-leaving`, in the run folder's `screenshots/`). Full
`./gradlew build` (JDK 25): all ten jars, core 143 tests pass. Other targets: build + unit tests only (old screens).
Needs the author's look in game (wording too: "Use “Main”'s settings here" reads a bit odd in English).

## device.json5 per PC (author's answer 2026-12-09)

Open question (1) from the 2026-12-08 hand-over answered **yes**: `device.json5` (device id + favorite) now lives in
the system's Cake folder (`%APPDATA%/.cake`), never in a picked (maybe cloud-synced) Cake folder. `SharedDirs.deviceRoot`
(`-Dcakeconfighub.deviceDir` → the `-Dcakeconfighub.sharedDir` folder → the system's default), `DeviceFile.forCake` +
`claimFrom` (one-time atomic claim of an old file in the Cake folder; the second PC sharing it makes a new id),
`FolderStorage.of(resolved)` / `FolderStorage(root, deviceRoot)`. CakeCloud's fallback `CakePaths.deviceFile()` follows
the same rule (main). Core tests 115 (4 new in `DeviceFileTest`).

## Chat commands (2026-12-09)

Author's request: everything the Shared settings page does to join or leave a profile, from chat too, with clickable
buttons; the screens stay the main interface. Logic in core (`shared/SharedChat`, `shared/ChatReply`: lines as parts,
so unit tests see keys, names and buttons), the same `SharedChatCommands` + per-version `ChatLines` renderer in every
version's common code. Reference: AGENTS.md "Shared settings" → Commands.

- **New:** `use <profile>` (all versions now, was 1.20.4 only), `put <profile>` (a new name asks first with [Confirm]),
  `off`, `favorite [<profile>]`, `profile new|delete <profile>` (delete asks), `restore [<number>]` (list of the 5
  newest backups, then [Restore] → asks), `confirm <id>` (hidden from help; 6-character id, one press, 60 s, max 16
  open), `shared` (all versions). Answers carry [Open page] / [Status] / [Turn off…] / profile-list buttons.
- **Buttons:** RUN_COMMAND only for confirm, page, status and lists; anything that changes settings is SUGGEST_COMMAND
  (the player presses Enter). Mode per loader: RUN on Fabric (Fabric API's dispatcher has the root) and NeoForge
  1.21.1/26.1.2; **SUGGEST only on Forge 1.20.1** (it doesn't patch `sendUnsignedCommand`, a clicked RUN would reach
  the server); no buttons while the command isn't registered. Names: Brigadier-quoted, a name with `§`/control
  characters gets no button and isn't suggested, shown names through `SafeText` (80 chars).
- **Never to the server:** half-typed commands run bare; text after a subcommand that takes nothing is ours; on
  Forge/NeoForge a catch-all argument answers unknown subcommands (their handler would send them). Fabric leaves those
  to Fabric API ("Incorrect argument", local): a catch-all beside the literals logged 15 Brigadier "Ambiguity"
  warnings per join.
- **Joins** go through the page's own `SharedSettingsClient.join` on the next client tick (`CakeConfighubClient.later`),
  so backups, live apply and the restart note are the page's. 1.20.4's `JoinOfferClient.use` now goes through
  `SharedChat` too.
- **Left out** (page only): rename, duplicate, pins, groups, device-only marks, Export…/Import…, storage/Cake folder
  choice, label; the join offer stays Fabric 1.20.4 (porting = `JoinOfferClient` ~200 lines with the new click API on
  1.21.11/26.1.2, the page's ★ Make favorite parts ~50 lines per version, the command check per loader, SUGGEST on
  Forge 1.20.1).
- **Tests:** core 133 (new `SharedChatTest` 16: every key used exists in en_us/zh_cn/zh_tw with the right argument
  count; `CommandHelpTest` updated). Fabric 1.20.4 dev client: `commands` 52 checks PASS (server trap 0, control 1, no
  Ambiguity line), shared A 17/17, B 29/29, C 10/10, mode 1 7/7. Other eight targets: build + unit tests only.
  Screenshots checked (in that session's scratchpad).
- **For the author:** `put` into an existing profile joins without asking (like the page) but a new name asks (the page
  doesn't); delete and restore ask; Fabric shows its own "Incorrect argument" for an unknown subcommand; the other
  versions' pages have no ★ Make favorite button (`favorite <profile>` works there); Chinese wording (配置档案 / 設定檔案).

## Security fixes 2026-12-08: HAND-OVER

Author-approved fixes for untrusted profile content (another player's export, a synced folder, later a CakeCloud server). **Code for all four fixes is done and committed in `554e1fb`** (111 core tests PASS, was 101; full `./gradlew build`, nine targets, OK); self-tests PASS 2026-12-09 (below).

| Fix | State |
|---|---|
| 1 nested JSON | Done (`554e1fb`): `Json5.MAX_DEPTH` = 64 (normal `Json5Exception`); `JsonDoc` (other mods' files) 256; `Profile.read` turns any error into `ProfileException`; `StackOverflowError`/`OutOfMemoryError` caught in `EarlyStart.run/late`, `ConfigHub.applyPackDefaults`, `SharedSettings.preLaunch/afterGameLoaded/sync/join/importProfile/status/rows`, `JoinOffer.info`/`pickFavorite`, every version's `SharedSettingsClient.exit`, 1.20.4 `JoinOfferClient`; text `Limits.errorText` → new keys `cakeconfighub.log.error.tooDeep/tooBig` (en_us/zh_cn/zh_tw). A broken profile is a problem in the sync log and `status`; never written (update/rename/join read it first and stop) |
| 2 size caps | Done: one place `shared/Limits.java`: profile 1 MiB (file and `Profile.read` text, so CakeCloud's path too), import 1 MiB, device.json5 64 KiB, shared.json5 2 MiB (`Limits.read` refuses before reading, `Limits.TooBig`, key `cakeconfighub.log.tooBig`); 5000 settings per profile (shared + device parts + kept-for-newer entries; `cakeconfighub.log.tooManySettings`); text values > 256 chars and key names/modifiers > 64 → misfit in `SyncEngine.apply` (`cakeconfighub.log.fit.tooLong`), never handed to a side. Long values/`by` cut to 80 chars in log lines (`SafeText.clip`) |
| 3 free text | Done: map format `pattern` on string options (Java regex, whole value, compiled at map load; a map whose pattern doesn't compile or isn't text is refused; on another kind = a problem, map kept). Default from a profile for a string option without `pattern`: `[A-Za-z0-9_.:-]{1,64}` (`ConfigMap.DEFAULT_SHARED_TEXT`, `Option.takesSharedText`; hub and pack defaults not limited by it). Enums (values read from the mods' jars with javap): JEI search modes / alignments / give mode / MezzConfig `centerSearch`, Jade 11 + 15 modes (15 adds `FALLBACK`, `INLINE`), Zoomify transitions + behaviours (lowercase), Sodium 0.8/0.9 defer/quad-splitting/pixel filtering, Sodium Extra overlay corner/text contrast (incl. the 1.20.4 bundled map, missed by the grep because it uses `"type": "string"`), Iris/Oculus `colorSpace`. Patterns: `lang` `[a-z]{2,4}(_[a-z0-9]{2,4})?` (the task's `[a-z]{2,3}_…` would lock out vanilla's `enws`, `esan`, `tok`, …: all 147 codes in the asset indexes match), `soundDevice` (quoted, no control chars/§, ≤ 250), Jade `activeTheme` (resource location), BetterPingDisplay `pingTextFormatString` (exactly one `%d`, it goes to String.format). `ModMapsTest` now round-trips every sample value through `Convert.fromShared` and requires a pattern on every bundled string option |
| 4 § codes | Done: `shared/SafeText` (§x codes, C0/DEL/C1 controls, bidi controls); `JoinOffer.display` delegates; every `SharedText.tr` argument that isn't a number, every `SharedSettings.log` line and `logTail`; `/cakeconfighub sync|status` chat lines; the page's header/message line, backup rows, value column, tooltip `by`, profile pickers (all five versions); 1.20.4 `use` suggestions skip names with codes |

**Finished 2026-12-09** (main session): phase C self-test added (`HostileSelfTestFiles` + `SharedSelfTest.tickC`, written by the previous agent, one broken string literal fixed). Fabric 1.20.4 dev-client self-tests, each in a fresh run folder: shared A 17/17, B 29/29, **C 10/10** (own scratch folder), `commands` 27 PASS 0 FAIL, mode `1` 7/7. The real `%APPDATA%/.cake` was not created; run/scratch folders deleted, lock released. AGENTS.md documents phase C. Nothing left for the security fixes except the author's real-instance test (with the S4-S5 checklist below).

**Format/API changes** (for CakeCloud and the maps repo): new optional map option field `pattern` (format stays 1; older CakeConfighub ignores it). New public core classes `shared.Limits`, `shared.SafeText`; `Profile.settingCount()`; `ConfigMap.Option.pattern` / `takesSharedText`, `ConfigMap.DEFAULT_SHARED_TEXT`. No existing signature changed. `Profile.read` now refuses text over 1 MiB / over 5000 settings (ProfileException), which CakeCloud's server copies would hit too. The maps repo (refuses `type: "string"`; enum values `[A-Za-z0-9_.+-]{1,64}`): all first-wave mode options are enums now and fit that rule; the patterns left are `lang`, `soundDevice`, Jade `activeTheme` (has `:` and `/`) and BetterPingDisplay's format string.

## Status (2026-12-08)

| Milestone | State |
|---|---|
| **S1 core** | **Done** (`4fbb1d1`), 66 core tests PASS (41 old + 25 shared) |
| **S2 Fabric 1.20.4** | **Built** (`c7a6604` + the commit after it): key bindings, start/pull/exit syncs, page, commands, lang, self-test `shared`. Full six-target build OK. **Dev-client self-tests all PASS** (shared A/B, modes 1, world, commands, list) |
| **S3** | **Done 2026-12-03** (author's go 2026-12-03): Forge in the kit + Forge 1.20.1, Fabric 1.20.1, Fabric 1.21.11 (nine targets build, 70 core tests PASS); shared settings on every version; early hook on all loaders; exit sync on Forge/NeoForge; native modifiers; held values (CakeCloud's clamp bug). **Dev-client self-tests PASS**: Forge 1.20.1, NeoForge 1.21.1, both cross-version directions, Fabric 1.20.4 regression. See "S3 work log" and "Self-test results" |
| **S4 first-wave maps** | **Done 2026-12-04** (`876c1f2` ini format, `db1c3f3` maps + `ModMapsTest`): Sodium/Embeddium, Sodium Extra, Iris/Oculus, Mouse Tweaks, AppleSkin, JEI, Jade, Zoomify for the author's versions (table in "S4 work log"); 1.20.4 bundled maps reviewed. 78 core tests, nine targets build |
| **S5 (buildable part)** | **Done 2026-12-04** (`c232b78`): sync log, `/cakeconfighub status`, summaries and misfit reasons in en_us/zh_cn/zh_tw (93 keys). 84 core tests, nine targets build, Fabric 1.20.4 self-tests shared A/B (zh_tw, then zh_cn) + `commands` (zh_cn) PASS. **Left for the author:** the real-instance test ("Author test checklist" below), then release |
| **Join offer** | **Done 2026-12-08** (author's request, details left to us; `ce6cd0d`): chat offer on the first join, favorite profile, `/cakeconfighub use|offer|shared`, API 3. Fabric 1.20.4 only (logic in core). 101 core tests, nine targets build, self-tests shared A 17/17, B 29/29, commands all PASS, mode 1 7/7. See "Join offer work log" |
| **Chat commands** | **Done 2026-12-09** (author's request): `use`, `put`, `off`, `favorite`, `profile new|delete`, `restore`, `confirm`, `shared` on every target with client commands, buttons (SUGGEST only on Forge 1.20.1). 133 core tests, nine targets build, Fabric 1.20.4 commands 52 + shared A/B/C + mode 1 PASS. See "Chat commands (2026-12-09)" |

## Join offer work log (2026-12-08)

**What:** a player who installs the pack fresh while profiles already exist in the shared folder never heard of shared settings (they start off, and the only way in was the page). Now, about 2 s after the **first world/server join of each game start**, a local chat line (never sent):

> [CakeConfighub] Shared settings: you have saved profiles on this PC. [Use favorite profile Main] [Choose a profile…] [Don't show again]

- **When:** this instance never joined a profile (`shared.json5` `enabled` false **and** `joinedAs` empty), the instance's storage lists ≥ 1 profile, the offer isn't off here (`shared.json5` `joinOffer: false`), no mod held it this start (`CakeConfighubApi.holdJoinOffer()`), and `/cakeconfighub` is a registered **client** command at that moment. Each start until the player uses a profile or presses Don't show again.
- **Buttons** (hover text on each): Use = `/cakeconfighub use "<favorite>"` (the page's own "use" join: backup, live apply, log; summary in chat; dropped when there is no favorite); Choose = `/cakeconfighub shared` (Shared settings page, Settings tab = the join part, favorite picked: `SharedSettingsScreen.forJoining`); Don't show again = `/cakeconfighub offer off` (one-line confirmation saying where shared settings are).
- **Favorite profile** (new term): `device.json5` `favorite` in the Cake folder (`DeviceFile`; old files without it load; unknown fields kept; an unreadable file is never written over, so the device id can't change). Set on every join (any instance, either direction), by "★ Make favorite" on the Profiles tab (pickers show ★; a line shows "Favorite: ★ X" or "(newest; none picked)"), follows a rename through CakeConfighub. Pick: the only profile → it; stored one (case ignored) → it; else the most recently changed (`Profile.lastChanged`: newest entry incl. every device part); else none.
- **Commands** (help lines in core `CommandHelp.OFFER_LINES`, help = `withOffer()`; Fabric 1.20.4 only, the other versions keep `withShared()`): `/cakeconfighub use <profile>` (rest of the line = the name; a Brigadier quoted string or plain; case ignored; refuses while shared settings are on here: turn off on the page first; suggests profiles), `/cakeconfighub offer [off|on]`, `/cakeconfighub shared`. **`/cakeconfighub offer test`** (author 2026-12-09): the fresh-install line on request, with a note why it would or wouldn't show on its own; command self-test 28 checks PASS (only the "would show" note seen in game; the reasons note not yet). **`shared` is a third new subcommand** the task didn't name: [Choose a profile…] needs a command to open the page. No clashes with existing subcommands.
- **API 3:** `CakeConfighubApi.joinOffer()` → `JoinOffer.Info(wouldShow, favorite, profileCount, offerOff, instanceJoined, held, problem)`; `holdJoinOffer()` (this start only, nothing saved; no effect once the line was shown, so call it before the first join's ~2 s pass, e.g. at client start). **For the `cakeupdater-setup` branch (not changed here):** its first-launch setup screen can call `holdJoinOffer()` when it offers shared settings itself and read `joinOffer()` to decide whether to offer it (`wouldShow`, `favorite`, `profileCount`), by reflection if CakeUpdater keeps CakeConfighub optional (`API_VERSION` ≥ 3).
- **Security (main session's review, 2026-12-08):** (1) the line shows only while `/cakeconfighub` is a registered client command (`JoinOffer.setCommandCheck`, Fabric: Fabric API's active client dispatcher has the root), checked when the offer is checked: otherwise a RUN_COMMAND click would send the command line, profile name included, to the server. The commands self-test clicks the three buttons through `Screen.handleComponentClicked` in a real world with a trap command `cakeconfighub` on the integrated server: 0 reached it (a control command sent on purpose was counted, so the trap works). Bare `use`/`offer` answer locally (a half-typed command never falls through to the server). (2) Profile names are untrusted (files may come from another PC or a cloud): the Use command Brigadier-quotes the name (`\` and `"` escaped; unit test with spaces, non-ASCII, `;`, quotes, backslash), a name a click can't carry unchanged (section sign, control characters: Minecraft strips them) drops the Use button, and every profile name shown in chat or on the page by this feature is `Component.literal(JoinOffer.display(name))` (formatting codes and control characters removed).
- **Author's answers 2026-12-09:** (a) OK, (b) OK, (c) OK, (d) OK, (e) yes, (f) yes: already done by the security fixes (`SharedText.tr` arguments, every log line and `logTail`, `status`/`sync` chat lines, the page's header/message line all go through `SafeText`), so nothing left.
- **Decisions to look at (author, now answered above):** (a) "never joined" = also not after Turn off / Restore (`joinedAs` kept): a player who used a profile here and turned it off isn't asked again. (b) The check runs once per start at the first join; if no profile exists then, the line doesn't come later that start. (c) `use` refuses while shared settings are on (switching profiles stays a page action, like the page). (d) The line waits ~2 s (40 ticks) after the player is in the world so server join messages don't bury it. (e) The offer reads the instance's storage; with a CakeCloud storage picked it lists that storage's profiles; the favorite is still in the Cake folder's `device.json5`. (f) Other strings shown elsewhere (`status`, the sync log, the Settings-tab status line) still show names as before (not sanitized; out of this feature's scope).
- **Tests:** core `JoinOfferTest` (12: each condition, storage problem, offer-off persistence in `shared.json5` incl. old files, favorite pick + fallbacks, device file then newest profile, `lastChanged` over device parts, rename moves the favorite, quoting/unquoting with spaces, non-ASCII, `;`, quotes, backslash, display stripping, a section-sign name drops the Use button) and `DeviceFileTest` (5: old file without favorite, round trip keeping id and unknown fields, missing file makes nothing on read, unreadable file never written over, no write when unchanged); `CommandHelpTest` covers `OFFER_LINES`. **101 core tests, 0 failed**; full `./gradlew build` (nine targets) OK.
- **Self-tests 2026-12-08 (Fabric 1.20.4, dev-client lock, scratch Cake folders under `build/`, fresh run folder each):** shared A **17/17 PASS** (favorite set by join, no offer when joined, rename moves it, deleted favorite falls back, Make favorite on the page), shared B **29/29 PASS** (offer would show with favorite SelfTest via the fallback, line with three buttons + hover + translated, offer off/on, no offer without the client command, Use button's command joins SelfTest, no offer after, hold), `commands` (with `--world`) **all PASS** (help 9 lines, every new subcommand, the real first-join line for "Self Test 测试", clicks: Don't show again / Use (joined, favorite) / Choose (page), server trap 0, control 1), mode `1` **7/7 PASS**. The real `%APPDATA%/.cake` was checked afterwards: still not created. Run folders and scratch folders deleted. Screenshots looked right (offer line wraps in chat; Profiles tab ★ + favorite line).
- **Left:** the author's game test (on Monumenta: the line on the first join after a fresh install with an existing profile; the three buttons; Chinese wording of the line); NeoForge/Forge/other Fabric versions have no join offer (on request; NeoForge 1.20.4 would also need its client command).

## S4 work log (2026-12-04)

New format **`ini`** (JEI's `jei-client.ini`: `[section]` + `key = value`, values untyped like properties, path = `section.key`; a key that isn't there yet is added at the end of its section, a new section at the end of the file; `IniDoc`, `ConfigDocTest`). All new maps are **`hub: false`** (sharing only; the hub page lists only what it listed before). Setting ids = `<map id>:<key>` unless `shareId`; maps for another file layout use `shareAs` so ids meet.

| Mod | Map id(s) | Versions | Notes |
|---|---|---|---|
| Sodium / Embeddium | `sodium`; `embeddium` (`embeddium-options.json`, shareAs sodium); `sodium-0.8` (1.21.1, shareAs sodium) | 1.20.1 Sodium 0.5 + Embeddium 0.3; 1.20.4 (existing map); 1.21.1 Sodium 0.6, 0.8 + Embeddium 1.x; 1.21.11 Sodium 0.8; 26.1.2 Sodium 0.9 | **map-level device-only** (video settings follow the PC); Embeddium extras (quad normals, compact vertex, translucent sorting, render-pass optimisation) under `sodium:` too |
| Sodium Extra | `sodium-extra` (mod list incl. `embeddium_extra`) | 1.20.1 0.5, 1.20.4 (reviewed), 1.21.1 0.6 (no sample: only keys in both 0.5 and 0.9), 1.21.11 0.9 | animation/particle/detail/render toggles + FPS/coords overlay, toasts, instant sneak **shared**; `use_adaptive_sync`, `reduce_resolution_on_mac`, `cloud_distance` (1.20.4) device-only |
| Iris / Oculus | `iris` (`iris.properties`); `oculus` (shareAs iris) | 1.20.1, 1.20.4, 1.21.1, 1.21.11, 26.1.2 (Iris >=1.6 <2) | map device-only; `enableShaders` **not shared**; `shaderPack` **not mapped**; `disableUpdateMessage` shared |
| Mouse Tweaks | `mousetweaks` (`MouseTweaks.cfg`) | 1.20.1, 1.20.4, 1.21.1, 1.21.11 (>=2.20 <3) | 7 options, enum ordinals checked in the 2.30 jar; `Debug` not mapped |
| AppleSkin | `appleskin`, **loader parts**: Fabric `appleskin.json5`, Forge/NeoForge `appleskin-client.toml` (`client.*`, shareId = bare key) | 1.20.1 Fabric + Forge (2.5), 1.21.1 NeoForge (3.x), 26.1.2 NeoForge (3.x, no debug option) | Forge's `showFoodStatsInDebugOverlay` meets Fabric's `showFoodDebugInfo` |
| JEI | `jei` (`config/jei/client/default/jei-client.ini`); `jei-legacy` (`config/jei/jei-client.ini`, shareAs jei); `jei-1520` (15.20's capitalised layout) | 1.20.1 15.20, 15.59-15.61, >=15.62; 1.21.1 19.25-19.54, >=19.55; 26.1.2 29.x | cutoffs = JEI's "Migrate JEI configuration to MezzConfig" (15.62.0.214, 19.55.0.431); 26.1.2's `identifierSearchMode` meets `search.resourceLocationSearchMode` |
| Jade | `jade` (`jade/jade.json`) | 1.20.1 (11.x), 1.21.1 (15.x) | 11.x `reachDistance` meets `general.extendedReach`; enums as strings |
| Zoomify | `zoomify`; 1.20.4 `zoomify-shared` + `zoomify-2.14` (shareAs zoomify); 1.20.1 `zoomify-legacy` (2.11 keys, shareIds) | 1.20.1 2.11 + >=2.15, 1.20.4 2.14 + >=2.15, 1.21.11 >=2.15 | 22 options; 2.11's key behaviour 0/1 renamed to hold/toggle |

**1.20.4 bundled maps reviewed:** `sodium-extra.json5` (cloud distance + adaptive sync + Mac resolution device-only, sun/moon and the extra-settings options added for sharing), `lambdynlights.json5` and `entity_model_features.json5` map-level device-only, `entity_texture_features.json5` emissive block entities device-only.

**Tests:** `ModMapsTest` (6 tests) reads 48 real config samples taken read-only from the author's instances (`core/src/test/resources/modconfigs/<mc>-<loader>-<mod>-<version>/`; comments, shader-pack names and per-particle lists stripped, nothing personal): every bundled map parses (common + each loader part), every sample is read by its map with a value for every option, ids meet across versions/loaders (each id from >= 2 maps unless listed as single-version, each mod on >= 2 Minecraft versions), video maps device-only and instance state (`enableShaders`) not shared, Zoomify's old key behaviour meets the new name, no personal data in any map.

## S5 work log (2026-12-04)

- Core `shared/SharedText`: reads `assets/cakeconfighub/lang/<code>.json` itself (core has no Minecraft I18n, and the start sync runs before the game loads languages). Language: the running game's (`SharedSettingsClient` sets a supplier: `LanguageManager.getSelected()`), before that options.txt's `lang:` (options.txt alone can't follow a live change: the sync keeps that file's time); missing key falls back to en_us, then the key. Positional `%1$s` works (Chinese word order).
- Everything that ends up in `shared-log.txt`, `/cakeconfighub status`, the page's summary line and the misfit reasons goes through 93 `cakeconfighub.log.*` keys (SyncEngine, SharedSettings, Convert, KeySettings, MapSettings, EarlyStart, and the five versions' SharedKeyAccess / SharedSettingsClient / SharedSettingsScreen). en_us = the old English word for word (the existing tests still compare it). The log tab colours a line red if it has "problem" or the current language's word for it.
- Each log line stays in the language it was written in. During a join that brings `minecraft:lang` along, the lines before the live language switch are in the old language and the summary in the new one (seen in self-test B: zh_cn lines, zh_tw summary).
- `SharedTextTest` (6): same keys and same arguments in all three files (whole file, not only the log keys), every pattern formats, every `cakeconfighub.log.*` key used by core and 1.20.4 common exists, English = old text, summary follows the language (en/zh_cn/zh_tw/unknown = en), positional arguments, fallbacks.
- Shared self-test: the "log says why" check now looks for the misfit lines themselves (any language), plus a new check "status in the game's language".
- **Self-tests 2026-12-04 (Fabric 1.20.4, dev-client lock, scratch Cake folder):** shared A in **zh_tw** all PASS, shared B started in **zh_cn** all PASS (the profile's `lang` zh_tw arrived live; status then in zh_tw), `commands` in zh_cn all PASS (help, `status` "本实例未开启", `sync`, `reload`). An earlier pair (A en_us, B zh_cn) also PASS. The real `%APPDATA%/.cake` was checked afterwards: not created. Run folders and the scratch folder deleted.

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
- S3: `35a6f96`..`b712927` (see S3 work log), `5a8c844` author's answers.
- `876c1f2` S4: `ini` format. `db1c3f3` S4: first-wave share maps + `ModMapsTest` + 48 samples.
- `c232b78` S5: translations (`SharedText`, 93 keys x 3, `SharedTextTest`).
- the commit after it: these notes, AGENTS.md, GLOSSARY.md.
- `ce6cd0d` join offer (core `JoinOffer`, `DeviceFile`, Fabric 1.20.4 `JoinOfferClient`, commands, page, API 3, tests); the commit after it: these notes, AGENTS.md, GLOSSARY.md.

## Tests

- Core unit tests (`./gradlew :core:test -Pcake.versions=1.20.4`): **101, 0 failed (2026-12-08, join offer: + `JoinOfferTest` 12, `DeviceFileTest` 5)**; 84 on 2026-12-04 (70 after S3, + `ConfigDocTest` ini 2, `ModMapsTest` 6, `SharedTextTest` 6). After S2: 66. New since S1: `MapSettingsTest.mapLevelDeviceMakesEveryOptionDeviceOnlyUnlessTheOptionSaysOtherwise`, `ProfileTest.replaceWithCopiesEverythingButTheName`, `FolderStorageTest.anUpdateThatChangesNothingDoesNotWrite`; `CommandHelpTest` covers the shared lines and their translations.
- Full `./gradlew build` (nine targets + unit tests): OK 2026-12-04 after S5.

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

- S2 polish: the sync log, `status` lines and summaries were English: translated in S5. Never run with Amecs installed (the reflection path was checked against Amecs 1.6.3's jar with javap: `AmecsKeyModifiersApi.getBoundModifiers` returns the live `AmecsKeyModifierCombination`; Amecs saves modifiers inside `Options.save`).
- NeoForge 1.20.4 still has no client command (would need a client-command mixin); its early hook and exit sync exist since S3.
- S5's author parts: the real-instance test (checklist below), then the release (merge order `cakeupdater-setup` -> `cakeui-mixing` -> `cakeconfighub-shared`; before merging, `git checkout -- cakeconfighub/GLOSSARY.md` in the main folder). Agents put no jar into any real instance and released nothing.
- Strings still English: `ProfileException` messages from `FolderStorage`/`Storages` (file and lock errors, shown after the translated "problem:"), the backup reason inside the "restored" line (`join SelfTest`).
- CakeCloud gaps 5 (profile deletions/renames don't travel: needs tombstones) and 6a (no "profiles changed" event, so the Shared settings page shows synced values only after a tab change): recorded, not built (see the table above).

## Real-instance test 2026-12-16

Round A (Cakedition copy: welcome, picker, review, imports) and Round B (Forge 1.20.1 / Fabric 1.20.4 / NeoForge 1.21.1 through one profile, old page layout off 1.20.4) passed. **Round C (CakeCloud account-key sign-in) put off** by the author: the cloud ships **off** in 0.2.0 (`Cloud.DEFAULT_ON = false`); run Round C with `-Dcakeconfighub.cloud=true` before turning it back on.

## Fix after the author's real-instance test (found 2026-12-16; **done 2026-12-16**, the author retests in the copies)

Done: (1) `Welcome.joinedHere` (+2 `WelcomeTest` cases); (2) the favorite line moved into the Make favorite button ("★ Favorite" greyed + tooltip), the instance-name hint clipped, the profile button's scrolling is vanilla (left); UI self-test step 10 checks no overlap with a long name (en_us + zh_cn 29/29), shared A 18/18 + B 30/30, welcome 25/25; (3) the author chose the **folder name** (works in every launcher): no change.


1. **Welcome marks itself done for a missing profile.** An instance whose `shared.json5` names a profile that isn't in the current storage (copied instance, moved shared folder) counts as `instanceJoined`, so the welcome stays quiet and `shouldMarkDone` writes `welcome: "done"` to `device.json5` for good. Fix: joined-but-profile-missing = not joined (`Welcome.info` / `JoinOffer.instanceJoined` with the storage's names), never mark done then; test in `WelcomeTest`.
2. **Profiles tab, 1.20.4, Round A screenshot (en_us, GUI scale 2, long profile name "Monumenta Cakedition 2.0.0Test(1)"):**
   - the yellow favourite line beside "Make favorite" draws two texts over each other ("Favorite: ★ …" and another "… Monumenta Cakedition 2.0.0Te…"): one text, clipped or scrolled to the box;
   - "This instance's name" field: the default name runs past the field's right edge;
   - the profile button scrolls its label so "Pro" of "Profile:" is cut ("file: ★ Monumenta Cakedition 2"): check it's vanilla scrolling, else keep the label prefix;
   - check the same rows in zh_cn/zh_tw and at GUI scale 3 after the fix (self-test screenshot with a long profile name).
3. (Note, not a bug yet) the default instance name is the folder name `Monumenta Cakedition 2.0.0Test(1)`, not Prism's display name "…(dupe)" from `instance.cfg` `name=`: ask the author whether to prefer Prism's name.

## Author test checklist (S4-S5)

**Plan for automating it (author, 2026-12-09: "option 2", not now; start only on the author's go):**
1. Opus 5.5, high effort, once: build a real-instance self-test mode (e.g. `-Dcakeconfighub.selftest=instance`, with a
   scratch `-Dcakeconfighub.sharedDir`): join a scratch profile ("put" in the first instance, "use" in the others),
   record each mapped mod's values before and after, check device-only settings stayed, write a report file
   (`cakeconfighub-instance-report.json` + a short PASS/FAIL summary line), then turn shared settings off and restore.
2. A Sonnet 5.5 subagent at medium effort runs it across Prism **copies** of the five instances below (copy, swap the
   jar, set JVM args, launch in order, collect the reports). It greps PASS/FAIL lines and compares only the keys the maps
   list, never reads whole logs or config files, and sends back a short summary.
3. Opus reviews the summary and looks into only what looks off. Reusable before each release.
The author still checks the screens and the Chinese wording in game once.

Jars are in `F:/cake-worktrees/cakeconfighub-shared/cakeconfighub/build/libs/` (rebuilt 2026-12-09 from `ce33888`: join offer, security fixes, per-PC `device.json5`, `invert`). **Test in a Prism copy of each instance** (right click, Copy), so a real world's settings stay as they are. Close the game before swapping jars, and remove any older `cakeconfighub-*.jar` from the copy's `mods/`.

| Instance (copy of) | Jar | Has (for S4) |
|---|---|---|
| Monumenta Cakedition 2.0.0Test (Fabric 1.20.4) | `cakeconfighub-fabric-1.20.4-0.2.0.jar` (replaces the 0.2.0 jar from 2026-12-03; this one is the real test instance, it already has a 0.2.0 jar) | Sodium 0.5, Sodium Extra, Iris, Mouse Tweaks, AppleSkin, Zoomify 2.15 |
| Homestead (Fabric 1.20.1) | `cakeconfighub-fabric-1.20.1-0.2.0.jar` | Sodium 0.5, Sodium Extra, Iris, AppleSkin (json5), Jade 11, Zoomify 2.15 |
| Star Technology CE (Forge 1.20.1) | `cakeconfighub-forge-1.20.1-0.2.0.jar` | Embeddium 0.3, Oculus, Jade 11, JEI 15.75 |
| ATPfixed (NeoForge 1.21.1) | `cakeconfighub-neoforge-1.21.1-0.2.0.jar` | Sodium 0.8, Mouse Tweaks, AppleSkin (toml), Jade 15, JEI 19.70 |
| Wynncraft Plus (Fabric 1.21.11) | `cakeconfighub-fabric-1.21.11-0.2.0.jar` | Sodium 0.8, Sodium Extra 0.9, Iris, Mouse Tweaks, Zoomify |

**Small-scope run first (suggested 2026-12-09, waiting for the author):** three copies, three loaders: Star Technology CE
(Forge 1.20.1) new profile "Test" + put, change a Jade/JEI option, close → Cakedition test copy (Fabric 1.20.4), never
joined, so the join offer line shows ~2 s after joining a world → [Use favorite profile Test], change Mouse Tweaks /
Zoomify + one key, close → ATPfixed copy (NeoForge 1.21.1) join with use: the Jade/JEI and Mouse Tweaks changes arrive,
video settings stay. Open choices: community maps into `config/cakeconfighub/configmaps/` or first-wave only; who copies
(Prism recommended); test profile in the real Cake folder, deleted afterwards.

What to try, in order:
1. **Cakedition test (1.20.4):** Config hub, Shared settings, Profiles: new profile "Test", Join with "put this instance's settings into the profile". *Expect:* the summary "N put into Test"; the Settings tab lists Minecraft options and keys, and now also Sodium Extra / Iris / Mouse Tweaks / AppleSkin / Zoomify rows; Sodium and Iris rows show **This PC only**.
2. In that game change a few: Mouse Tweaks wheel tweak off, Zoomify zoom speed, AppleSkin saturation overlay off, Sodium Extra "show FPS" on, one key binding. Close the game (exit sync).
3. **Homestead copy (Fabric 1.20.1):** join "Test" with "use the profile's settings here". *Expect:* those Mouse Tweaks / Zoomify / AppleSkin / Sodium Extra / key values arrive (check in Mod Menu or the mods' screens); Sodium video settings and Iris stay as that instance had them (device-only: shared per PC only). Values that don't fit are under "kept" in the Sync log tab, with a reason.
4. **Star Technology copy (Forge 1.20.1):** join "Test" with "use". Change Jade's extended reach or a JEI search option, close. Then the **ATPfixed copy (NeoForge 1.21.1)**: join with "use". *Expect:* the Jade/JEI change arrives there (JEI moved its file in 19.55; the maps know both places). Embeddium/Sodium video settings never overwrite anything.
5. **Wynncraft Plus copy (1.21.11):** join "use". *Expect:* Mouse Tweaks / Zoomify / Sodium Extra preferences from the others.
6. **Language:** in any copy switch the game to 简体中文 or 繁體中文, then `/cakeconfighub status` and Pull now. *Expect:* status lines, the summary after Pull now and new Sync log lines in that language; older log lines stay in the language they were written in. `lang` itself is a shared vanilla option, so the other copies switch language at their next sync (pin it to keep one).
7. Afterwards in each copy: Shared settings, Turn off (values stay), or Backups, Restore the join backup. Delete the "Test" profile on the Profiles tab when done (profiles live in `%APPDATA%/.cake/confighub/profiles/`).

Report: anything that arrived where it shouldn't (video/shader settings above all), a missing mod row, a value a mod only showed after a restart (expected for some; the summary says "some changes take effect after a restart"), and the wording of the Chinese lines.

## Questions for the author (S4-S5)

**Author's answer 2026-12-04: all eight kept as built** ("all yes": new maps stay `hub: false`, Iris as is, Sodium Extra split, 1.20.4 LambDynamicLights/EMF/ETF-emissive device-only, missing versions added when an instance has them, log lines keep their language, storage/lock texts stay English, `minecraft:lang` shared (pin it per instance)).

Picked the safest option and went on; each can change on request:
1. **New mod maps are `hub: false`** (sharing only: the hub page doesn't list Sodium Extra 1.21.11, JEI, Jade, ... as editable). *Recommendation:* keep until your real-instance test; `hub: true` later is one line per map.
2. **Iris:** `enableShaders` not shared, `shaderPack` not mapped (a shader name means nothing on a PC that lacks it; shaders on/off is a per-PC performance choice); the rest of Iris is device-only. *Recommendation:* keep.
3. **Sodium Extra split:** animation, particle, detail and render toggles + overlay/toast/sneak options **shared** (like vanilla's particles option); `use_adaptive_sync`, `reduce_resolution_on_mac`, `cloud_distance` (1.20.4) device-only. *Recommendation:* keep; name any toggle that should follow the PC instead.
4. **1.20.4 bundled maps now device-only:** LambDynamicLights (whole map), EMF (whole map), ETF emissive block entities: cost/quality choices tied to the hardware. Pack defaults are unaffected (device-only only changes how sharing stores them). *Recommendation:* keep.
5. **Not covered (no map, nothing shared):** JEI 15.21-15.58 (1.20.1) and 19.0-19.24 (1.21.1), Sodium 0.7, Zoomify 2.12-2.13, Jade on 1.20.4/1.21.11/26.1.2, Mouse Tweaks on 26.1.2 (none of your instances had them). The Sodium Extra 0.6 map (1.21.1) has no real sample: only keys present in both 0.5 and 0.9. *Recommendation:* add when an instance with them shows up (one map file + a sample under `core/src/test/resources/modconfigs/`).
6. **Log language:** each line keeps the language it was written in (the file isn't re-translated); a sync that brings `minecraft:lang` along switches language partway through its own lines. *Recommendation:* keep (re-translating would mean storing keys + arguments instead of text).
7. **Still English:** storage/lock error messages from `FolderStorage` and the backup reason inside the "restored" line. *Recommendation:* leave (rare, technical, after a translated "问题：").
8. **`minecraft:lang` is shared** (S1's vanilla map), so joining a profile can switch another instance's language. *Recommendation:* keep; pin it where an instance should keep its own.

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
- `-Dcakeconfighub.sharedDir` and the picker point at the **Cake folder** (it holds `confighub/`), not at `confighub/` itself. **Since 2026-12-09 (author) `device.json5` is per PC** (system Cake folder, `SharedDirs.deviceRoot`; `-Dcakeconfighub.sharedDir` still keeps it in that folder for tests), so a Cake folder carried or synced between PCs no longer carries a device id; an old one in a picked folder is claimed once (`DeviceFile.claimFrom`).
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
