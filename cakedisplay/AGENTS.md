# CakeDisplay: agent reference

Client-only mod (`cakedisplay`, package `io.github.harrythecake.cakedisplay`, Apache-2.0 since 2026-12-08: `LICENSE` + `NOTICE`, never released under MIT) for **Fabric 1.20.4** only (new
work is Fabric 1.20.4 only, ADR 0009 as amended 2026-11-24; the Cake multiloader kit layout is kept for later ports).
Started 2026-11-24 at the user's request ("make the replacement of asteorbar … call it CakeDisplay").

## What and why (user's answers, 2026-11-24)

- **Replaces AsteorBar's mob health bars only.** The pack ships AsteorBar with its own HUD overlay off
  (`overlayLayoutStyle: 0`), so players only see its bars over mobs and players. The player's own bars stay vanilla
  (CakeUI's HUD editor presets cover restyling them).
- **Same look and behaviour as the pack's AsteorBar settings** (`pack/config/yosbr/config/asteorbar.json5`, entity
  section): bar + "health/max" text, colour from green (full) to red (empty), absorption as a yellow frame + number,
  32 blocks, players and bosses on, armor stands off, full-health mobs shown, hidden behind walls and for invisible
  mobs. The `Config` defaults carry those values.
- **Cheaper:** AsteorBar cost 3–6 % of the render thread in the bench's mob scenes (`docs/benchmarks/2026-11-24-profile-ours.md`,
  Cakedition repo): a line-of-sight raycast per mob per frame, `String.format` per mob per frame, its own draw calls.
  CakeDisplay: wall check every `SIGHT_TICKS` = 5 ticks per mob (spread by entity id), text built only when health
  changes (`HealthText`), bars recorded during entity rendering and drawn after all entities in two batches
  (`HealthBars.flush`: all quads in one `RenderType.textBackground()` buffer, then all texts).
- **Joins the pack only after the user's game test on Monumenta** (whichever release is next); AsteorBar stays until then.
- **AsteorBar is All-Rights-Reserved: none of its code is used**, not even from its decompiled classes. Its look was
  matched from screenshots (see "Matching the look").

## Layout

```
core/src/main/java/…/cakedisplay/   no Minecraft classes (unit-tested)
  CakeDisplay        MOD_ID, LOGGER, live Config
  Config             config/cakedisplay/config.json5 (Gson lenient read; write() with comments; needsRewrite adds new keys)
  Look               the bar's look: TEMPLATES (classic, slim, bold, segmented, numbers) or "custom" = the file's size/colours
  BarRules           who gets a bar (Target record → show), health/absorption fractions
  HealthText         per-entity text cache ("15/20", absorption number apart), forget(olderThan)
  BarColors          "#AARRGGBB" parsing, alpha override (health + absorption colours only), lerp, shade
  ConfigReload       "cakeconfighub:reload" hook
  platform/          Platform (loader, configDir, isModLoaded) + Services (META-INF/services)
  design/            Design (the design file: parse/write, JSON5 trailing commas), Designs (fromLook: styles as designs),
                     MobValues (the mob.* names, sample mobs for the editor)
core/src/main/resources/assets/cakedisplay/  lang en_us/zh_cn/zh_tw (same keys), icon.png, configmaps/cakedisplay.json5
1.20.4/common/…   HealthBars (record + flush + wall-check cache + Iris shadow-pass check + per-mob design cache),
                  SettingsScreen, SelfTestAccess, mixin/LivingEntityRendererMixin (TAIL of render(T, float, float,
                  PoseStack, MultiBufferSource, int))
  design/          CakeUILink (CakeUI 0.5+ there? by reflection), ActiveDesign (which file, load, save), Built (one mob's
                   quads/images/texts), DesignProgram (interface), DesignRenderer, DesignImages (PNG → texture),
                   DesignEditorScreen; only CakeUIDesigns (compiler + hooks) and CakeDisplayCakeUIPlugin touch CakeUI
1.20.4/fabric/…   CakeDisplayFabric (config, WorldRenderEvents.AFTER_ENTITIES → flush, /cakedisplay [edit|reload|help]),
                  FabricPlatform, ModMenuEntry, SelfTest, DesignTest; fabric.mod.json (depends fabric-api; "cakeui"
                  entrypoint; suggests cakeui >=0.5.0)
gradle/cakedisplay.gradle   CakeUI compile-only (+ in dev runs), from its GitHub release or -Pcakeui_dir
```

Build: `JAVA_HOME="C:/Program Files/Java/jdk-25.0.4" ./gradlew build -Pcakeui_dir=../cakeui/build/libs` →
`build/libs/cakedisplay-<v>.jar` (= the Fabric 1.20.4 jar under the short name) and `cakedisplay-fabric-1.20.4-<v>.jar`.
**`-Pcakeui_dir` is needed until CakeUI 0.5.0 is released** (`cakeui_version=0.5.0` in `gradle.properties`; without the
property Gradle fetches `cakeui-<loader>-1.20.4-0.5.0.jar` from CakeUI's GitHub releases, which don't have it yet). So
the mirror's CI (`.github/workflows/build.yml`, releases `v<mod_version>` on a push to `main`) **fails until CakeUI
v0.5.0 is out**: release CakeUI first. The repo `HarrytheCake/CakeDisplay` doesn't exist yet; the `push_all` TARGETS
entry is commented out until it does.

## Drawing

- Recorded per entity (`HealthBars.render`, from the mixin): skipped when `BarRules.show` says no (disabled, you,
  invisible to you, dead, armor stand / player / boss switches, beyond `maxDistance` from the camera, full-health
  switches) or the cached wall check says hidden; else a `Pending` (reused objects, max 4096 per frame) gets the full
  matrix: entity origin → `translate(0, bbHeight + offsetY, 0)` → camera orientation → `scale(-s, -s, s)` (as vanilla's
  name tags: x mirrored, y down; units = bar pixels).
- `flush` (Fabric `AFTER_ENTITIES`, the event's consumers or the main buffer source): per bar, back to front one bar
  pixel apart in z (positive z = away from the camera; steps of 0.01 fell below depth precision and hid the text):
  frame (half of `borderWidth`, own alpha), absorption frame (all of `borderWidth`, yellow, as long as the absorption
  share), empty part (own alpha), health fill (colour by fraction, top ×0.85 / bottom ×1.15 shading). The bar sits
  `BAR_RAISE` = 1 bar pixel above the text line. Then the texts: "health/max" centred, absorption number yellow at the
  left, `textScale` 0.8 at `textOffsetY` −2.75. Full-bright light (readable in dark dungeons).
- Iris: no bars in its shadow pass (`IrisApi.isRenderingShadowPass` by reflection).
- Fire on burning mobs is drawn after the entity, so it covers the bar (vanilla order; AsteorBar the same).
- **Absorption of mobs is never sent to clients** (only players'). On a server only players can show it. In single
  player AsteorBar's own server mixin syncs it, which is why the dev run with AsteorBar's jar shows mob absorption.

## Styles and height (user's request after the first look, 2026-11-24; still 0.1.0, never released)

- `style` picks a template from `Look.TEMPLATES`; `custom` (or an unknown id) draws with the file's size and colour
  settings, whose defaults equal `classic`, so a new file looks the same either way. Templates ignore those settings.
  - **classic**: the pack's AsteorBar look (below). **slim**: 60 × 2 px line, opaque colours, small number above.
  - **bold**: boss-bar-like, solid red on dark red in a black frame, lighter at the top. **segmented**: classic cut into
    ten parts (the fill in pieces with 1-pixel gaps; notches drawn on top let the absorption frame through, since translucent quads are re-sorted), number above. **numbers**: no bar, the text coloured by health (green →
    yellow → red, `Look.textColor`) on a name-tag-like box, absorption as yellow "+N" after it; always shows its text.
- `offsetY` (blocks above the head, −1 to 2 in 0.05 steps on the slider) is the player's with every style.
- Settings screen: style button + height slider, a preview strip with three samples (hurt, full, absorption) drawn by
  the same `HealthBars.drawQuads`/`drawTexts` as in the world (`drawPreview`: z flipped, since larger z is nearer on
  screens), then the switches. CakeConfighub map: `style` (enum with labels) and `offsetY` (float) added.
- To add a template: one block in `Look`'s static init + its id in `STYLES`, lang keys `cakedisplay.style.<id>` and
  `.tooltip` (3 languages), the map's enum values.

## Designs with CakeUI (user's request 2026-11-25; answers: layout + visual editor, CakeUI optional, rules by kind, same batching)

- **Needs CakeUI 0.5+ (API version 5) at runtime, optional.** `design/CakeUILink.ready()` reads `CakeUIApi.VERSION` by
  reflection (the constant would be inlined), so CakeDisplay runs alone and next to the pack's CakeUI 0.4.0 as if CakeUI
  weren't there. Only `CakeUIDesigns`, `CakeDisplayCakeUIPlugin` (the `cakeui` entrypoint) and the self-test's
  `DesignTest` touch CakeUI classes. Build: `-Pcakeui_dir=../cakeui/build/libs` (0.5.0 not released; `gradle/cakedisplay.gradle`
  compiles against it, dev runs include it unless `-Pcakedisplay_without_cakeui=true`).
- **Style `cakeui`** ("CakeUI design", offered only when ready): the player's `config/cakedisplay/design.json5`, else the
  active CakeUI layout's `cakedisplay/bar.json5`, else Classic as a design (`ActiveDesign`). Without CakeUI the style
  falls back to Classic (`Look.of`).
- **Format** (core `design/Design`, unit-tested; CakeUI's vocabulary): `{ format: 1, scale: 0.015, elements: [ … ] }`,
  element types `rect` (color, colorBottom), `bar` (value 0–1, color, colorBottom, background, segments), `text`
  (text template, color, scale, align left/center/right of x, background box), `image` (src = PNG next to the design
  file, color tint); all have name, x, y, width, height, visible ("show when"). Every property except name/src/align is
  an expression in CakeUI's language (colours `#RRGGBBAA`, `mix()`, `?:`); text is a template (`{mob.healthText}`,
  `= expr`, `§` codes work). Units = bar pixels, (0, 0) above the head, y down. Draw order: elements in list order
  (later over earlier) for rects/bars/text backgrounds, then images, then texts (always on top). JSON5 trailing
  commas are stripped before Gson.
- **Names** (core `design/MobValues`, also the editor's list): mob.health, maxHealth, absorption, healthFraction,
  absorptionFraction, healthText, absorptionText, isPlayer, isBoss, isHostile, hasName, name, nameColor, type, distance,
  hurt; every other name is one of CakeUI's game values.
- **Cost (same batching):** `HealthBars.design` keeps a `Built` (quads, images, texts in bar pixels) per entity and
  builds it again only when health/max/absorption/hurt/custom name/showText or the program changes; a design that uses
  mob.distance or any CakeUI game value is built every frame (the editor says so). Drawing: all mobs' quads through
  `RenderType.gui()` (translucent, not re-sorted, so the list order holds), images (`RenderType.text(texture)`), then
  texts; mobs sorted far to near. `RenderType.create` isn't reachable from a subclass in 1.20.4, hence gui().
- **`Designs.fromLook`** turns each built-in style into a design (frame rect, absorption bar, health bar with the empty
  part as its background and shaded top/bottom colours via `mix`, texts), so the editor starts from any style.
- **Editor** (`DesignEditorScreen`): opened from CakeUI's HUD editor toolbar ("Health bars…", `CakeUIApi.addEditorLink`),
  CakeDisplay's settings ("Edit design…") or `/cakedisplay edit`. Left: parts (top = drawn last), + Box/Bar/Text/Image,
  ↑ ↓ copy delete. Middle: the sample mob's bar zoomed (same `DesignRenderer` as the world, z flipped), a head shape
  and the origin; click picks, drag moves (half bar pixels), the corner resizes, arrows nudge (Shift 5); only plain
  numbers can be dragged. Right: the part's properties (bad ones red, the problem as tooltip). Top: start from a
  style/the layout's/my saved + Load, sample (hurt, full, absorption, player, named), "Names" list (click inserts into
  the focused field), in CakeUI dev mode "Saving: layout / my design". Bottom: Done (saves, switches the style to
  `cakeui`), Cancel, Undo (Ctrl+Z), Delete mine. CakeUI reloads re-read the design (`CakeUIApi.onReload`).

## Which mobs (user's request 2026-12-01, after the game test "works good")

- **Invisible mobs** (Monumenta's invisible mobs still fight you): a bar when the mob wears armor or holds an item
  (`showInvisibleWithGear`, `HealthBars.hasGear`: what vanilla still draws on an invisible mob) or glows
  (`showInvisibleGlowing`, `isCurrentlyGlowing()`); both on by default. Invisible with nothing showing: still no bar.
- **Marked colour** (`markSpecial` on, `markColor` "#FFC080FF" lavender, file only): bars of invisible or glowing mobs
  get that frame (`BarColors.marked`: frame + the numbers style's box at most 0x88 alpha). Designs: `mob.marked`,
  `mob.markColor`, `mob.isInvisible`, `mob.isGlowing`, `mob.kind`; `Designs.fromLook` frames use
  `mob.marked ? mob.markColor : …` (numbers: `alpha(mob.markColor, 0.53)`); the design cache rebuilds on
  hurt/invisible/glowing/marked changes (`Built` flags). Editor sample 6 = "invisible, glowing".
- **Kinds** (`BarRules.Kind`, `HealthBars.kind`): player, boss, armor stand, then `Enemy` = hostile (endermen and
  zombified piglins count as hostile), `NeutralMob` = neutral, else passive; switches `showOnHostile/Neutral/Passive`.
- **Distance per kind**: `maxDistancePlayers`, `maxDistanceBosses` (0 = `maxDistance`).
- **Hide lists, types and names apart** (author, 2026-12-01: "separate the entity type and entity name for easier
  configuration"): `hideTypes` (`minecraft:villager` or `villager`) and `hideNames` (plain custom names, case ignored,
  `*` at the start/end) in the file; core `HideList(types, names)`; answers cached per name (core) and per entity while
  its name component is the same object (`HealthBars.HIDDEN`, cleared every 5 s). A file with the old single
  `hideList` is split once (`HideList.splitOld`: lower-case id-looking entries = types, the rest names) and written
  back as the two lists. On the page: two fields side by side, each with a **+** that adds the mob in the crosshair
  (its type, or its name; the world keeps picking while the screen is open); entries that aren't a known entity type
  turn the field red with "Not an entity type: …" under it.
- **Settings**: players/bosses/armor stands moved off the main page; **"Which mobs…"** (`MobsScreen`, edits the main
  screen's copy, saved by its Done) holds the 9 switches, the two distances and the hide list. CakeConfighub map: the
  new switches and distances (not markColor/hideList).
- Tests: `CoreTest` 15 (new: invisible, kinds + distances, hide list + file round trip). Self-test scene adds an
  invisible husk with a helmet (bar, purple frame), an invisible glowing husk (bar), a husk named "Practice Decoy" with
  `*Decoy` on the in-memory hide list (no bar), and shoots `cakedisplay-settings-mobs.png`; **PASS 2026-12-01**
  (husks get `ArmorItems:[{},{},{},{}]` so a random spawn helmet can't change the result).

## Test world (2026-12-01, author's request)

`tools/make_test_world.py <template world> <saves folder>` (with `tools/nbt.py`, a minimal level.dat editor) makes
**"CakeDisplay Test"**: a copy of a 1.20.4 world (the dev smoke world) with level.dat set to creative + cheats, normal
difficulty, the start at 0 200 -6 facing south (the host player entry moved there with an empty inventory: without it
1.20.4 put a fresh player at 0 0 0 underground), and a datapack `cdtest` that builds a sky arena at y 200 on first
open (`#minecraft:load`, guarded by the score `#built cdtest`): rows of NoAI mobs with a sign in front of each:
monsters with different health (husks and wither skeletons, which don't burn), invisible ones (nothing worn = no bar,
helmet, sword, glowing, a glowing visible one), kinds (wolf, iron golem, bee, cow, villager, armor stand), named mobs
for the hide lists (Practice Decoy, Training Dummy, gold Elite Guard, villager Shopkeeper, Angry Spirit, pig Bacon), a
husk behind a wall, a NoAI Wither, and husks at about 20/30/40/50/70 blocks. Functions `cdtest:hurt` (every test mob
-2), `cdtest:heal`, `cdtest:reset`. Checked in the dev client 2026-12-01 (`-Dcakedisplay.selftest=shot`: two
screenshots of the world as it is, nothing else). Installed in the test instance's saves. Players' bars need LAN or a
server.

## Matching the look (2026-11-24)

Same scene twice in the dev client (`-Dcakedisplay.selftest=reference` = CakeDisplay off, AsteorBar 1.5.3's jar in
`1.20.4/fabric/run/mods/` with the pack's `asteorbar.json5` in `run/config/`; then `=world` with AsteorBar's
`enableHealthBar` false), screenshots compared pixel by pixel: same text rows and columns, same health colour on the
damaged bar (44, 87, 22), position within one screen row, mean difference 6.35 of 765 per pixel over the bar area.
What that found: `alpha` replaces only the health and absorption colours' alpha; the frame is about 1 bar pixel; the
health fill is shaded top to bottom; absorption is a frame + number, not a fill.

## Tests

- Unit (core): `CoreTest`, 12 tests (rules, fractions, number format incl. Monumenta's big numbers, text cache,
  colours, config round trip and upgrade, styles and height saved, text colour by health, design file round trip,
  Classic as a design, design problems).
- **Self-test** (dev client, Fabric 1.20.4), from the Cakedition repo root:
  `python tools/multiloader/smoke.py cakedisplay 1.20.4 fabric --world=docs/multiloader/smoke-world "--jvm=-Dcakedisplay.selftest=world" "--done=CakeDisplay self-test done"`.
- **Command** (the Cake command standard, Cakedition ADR 0015, 2026-11-26): `/cakedisplay` (settings), `edit` (design editor, CakeUI 0.5+), `reload`, `help` (core `CommandHelp` = usage + lang key per line, common `HelpLines`, `cakedisplay.command.help.*` in all three languages, `CommandHelpTest`). Command self-test `-Dcakedisplay.selftest=commands` (`fabric/CommandSelfTest`; `SelfTest` stays off), with `GRADLE_OPTS="-Dorg.gradle.project.cakeui_dir=../cakeui/build/libs"` and `"--done=cakedisplay command self-test done"`: root registered, help 5 lines + every text translated, `reload` answers, bare opens the settings. **PASS 2026-11-26.**
  Builds a platform at y 200 with commands (made-up mobs: damaged husk, full husk, husk with absorption, invisible husk,
  skeleton behind a wall, armor stand; husks because zombies burn and their health changes), checks which got a bar,
  that no text was built in 20 unchanged ticks, the wall-check count, the time per bar, and shoots
  `run/screenshots/cakedisplay-selftest.png`; then every style in the scene (`cakedisplay-style-<id>.png`), the classic
  bar at height 0.8 (`cakedisplay-offset.png`) and the settings screen per style (`cakedisplay-settings-<id>.png`).
  The self-test turns off pause-on-lost-focus (a background window stopped it at the pause menu). With CakeUI 0.5 in
  the dev run `DesignTest` adds: Classic as a
  design (`cakedisplay-design-classic.png`, compare with `-style-classic`), a made-up design with rules
  (`-design-custom`), no builds for unchanged mobs, the editor (`-editor`, a drag, `-editor-moved`, Done saves),
  CakeUI's HUD editor with the "Health bars…" button (`-hudeditor`) which opens the editor. smoke.py can't pass Gradle
  properties, so give them through `GRADLE_OPTS` (an `ORG_GRADLE_PROJECT_cakeui_dir` environment variable doesn't work
  here: Python on Windows upper-cases environment names):
  `GRADLE_OPTS="-Dorg.gradle.project.cakeui_dir=../cakeui/build/libs" python tools/multiloader/smoke.py cakedisplay …`;
  add `-Dorg.gradle.project.cakedisplay_without_cakeui=true` to run without CakeUI (designs reported as skipped).
  **2026-11-25: 36 checks PASS with CakeUI 0.5, 22 PASS without CakeUI**; 16 wall checks in 20 ticks for 6 mobs,
  ~30–40 µs per bar in the dev client with 3 bars (includes the type switches per frame, so it falls with more mobs;
  the bench's 300-mob scene is the real measure). Classic as a design vs the built-in Classic: the same picture (the
  scene moved slightly between the shots).

## Status and next

- 0.1.0 (never released; commits `a26ae7a` bars, `29fee43` styles + height, `2c33146` CakeUI designs + editor), all
  self-tests PASS. **In the test instance since 2026-11-25** with `cakeui-0.5.0.jar` (the old `cakeui-0.4.0.jar` and the
  styles-only CakeDisplay jar are in that session's scratchpad `testinstance-old-jars-2026-11-25/`); AsteorBar's own
  mob bars are off there (`enableHealthBar` false). **Next: the user's game test on Monumenta** (bars on mobs and
  players, dungeons, bosses, dark places, Iris on/off, the six styles, the height slider, the editor and a design of
  their own, Iris with a design: designs draw through `RenderType.gui()`), and a bench run against AsteorBar (set
  `tools/bench/sets/cakedisplay.json`; needs the laptop idle).
- Releasing with designs needs CakeUI v0.5.0 released first (see Build).
- Pack, after the game test: `packwiz_sync github mods HarrytheCake/CakeDisplay v0.1.0 cakedisplay`; remove AsteorBar
  from the dev instance (Prism) and `from-instance`; its yosbr `asteorbar.json5` and CakeConfighub's bundled AsteorBar
  map become unused; `config/cakedisplay/` not shipped (the mod writes its defaults); a changelog line.
