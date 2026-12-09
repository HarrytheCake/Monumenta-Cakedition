# Round 3: Minecraft 26.1.2 (2026-12-10)

Gathered from the two 26.1.2 instances on the maintainer's PC, both **NeoForge** (no Fabric 26.1.2 instance exists):
the TeaCon 2026 modpack install (161 jars) and the maintainer's own small 26.1.2 NeoForge instance (13 jars). Files
were copied read-only; no game was started. **Mod versions come from the game's own mod list in each install's
`logs/debug.log`** ("Mod List:" block written by NeoForge at start): the TeaCon pack has no `.pw.toml` files on disk
(its updater keeps only hashes), and five of its jars have hashed names. That log is a new version source next to the
ones AGENTS.md names; it is the game's output, not jar contents. Every sample here is a file the mod itself wrote:
files the TeaCon pack ships (listed in its updater state) were not used as samples.

All maps `hub: false`. Setting ids = the key path in the file (TOML `table.key`, JSON `a.b`), since 26.1.2 is the
newest layout for every mod here.

## Added

| Rank | Mod (namespace) | Map (part, mod versions) | Sample source |
|---|---|---|---|
| 11 | Continuity (`continuity`) | `neoforge/continuity` `>=3 <4` (NeoContinuity port, same mod id and file; no `custom_block_layers` in its file) | TeaCon 2026 |
| 77 | MaLiLib (`malilib`) via MaFgLib | `neoforge/mafglib` `>=0.5 <0.6`, `mod: ["malilib", "mafglib"]`, `shareAs: "malilib"` | own 26.1.2 NeoForge instance |
| 88 | Litematica (`litematica`) via Forgematica | `neoforge/forgematica` `>=0.5 <0.6`, `mod: ["litematica", "forgematica"]`, `shareAs: "litematica"` (89 options) | own 26.1.2 NeoForge instance |
| (j213) | Just Enough Characters (`jecharacters`) | `common/jecharacters` `>=4.6 <4.7` | TeaCon 2026 |
| (j316) | Curios API (`curios`) | `common/curios` `>=15.0.0-0 <16` (the sample is a 15.0.0 pre-release) | TeaCon 2026 |
| (j752) | Modern UI (`modernui`) | `common/modernui` (client.toml) + `common/modernui-text` (text.toml, `shareAs`) `>=3.13 <3.14` | TeaCon 2026 |
| (j854) | Applied Energistics 2 (`ae2`) | `common/ae2` (ae2-client.toml) `>=26.1 <26.2` | TeaCon 2026 |
| - | Mekanism (`mekanism`) | `common/mekanism` (Mekanism/client.toml) `>=10.8 <10.9` | TeaCon 2026 |
| - | Mekanism: Additions (`mekanismadditions`) | `common/mekanismadditions` (Mekanism/additions-client.toml, 1 option) `>=10.8 <10.9` | TeaCon 2026 |
| - | Mekanism: Tools (`mekanismtools`) | `common/mekanismtools` (Mekanism/tools-client.toml, 1 option) `>=10.8 <10.9` | TeaCon 2026 |
| - | GuideME (`guideme`) | `common/guideme` `>=26.1 <26.2` | TeaCon 2026 |
| - | Better Advanced Tooltips (`betteradvancedtooltips`) | `common/betteradvancedtooltips` `>=2601 <2602` | own 26.1.2 NeoForge instance |
| - | Minecraft Transit Railway (`mtr`) via NeoMTR | `neoforge/mtr` `>=300 <301` (NeoMTR numbers its versions 300.x; same mod id `mtr`) | TeaCon 2026 |
| - | Crock Pot (`crockpot`) | `common/crockpot` `>=0.1 <0.2` | TeaCon 2026 |
| - | AnvilCraft (`anvilcraft`) | `common/anvilcraft` `>=1.6 <1.7` | TeaCon 2026 |

Ranks from `popular-mods.md`; "(jN)" = place N in `popular-mods.json`, which also counts libraries (Curios is marked one there); "-" = in neither (Modrinth packs only).
16 new maps (Modern UI has two), no existing map changed, 15 new samples. Version ranges stop at the next minor version because no other version of these mods was seen;
widen them when a second sample shows the same layout.

Map-part choices: `common` for mods that exist only on NeoForge for 26.1.2 (AE2, Curios, Mekanism, GuideME, Modern
UI, JECh, Better Advanced Tooltips, Crock Pot, AnvilCraft) as round 1 did for NeoForge-only samples; `neoforge` for
ports whose Fabric original may differ (Continuity, MaLiLib, Litematica, MTR).

## Left out

| Mod | Why |
|---|---|
| Jade, JEI, Iris, Sodium, AppleSkin (+ JEI's MezzConfig) | CakeConfighub's first wave; Jade 26 is already mapped; JEI 29 / Sodium 0.9 / Iris 1.11 aren't gaps top30.md lists |
| Distant Horizons | The TeaCon pack has DH 3.2.0-b as an optional flavour that was **off**: the mod never ran. Its `DistantHorizons.toml` is a partial file the pack ships, not a file DH wrote |
| ShulkerBoxTooltip 5.3 | Installed in the own instance but no file written |
| Ecliptic Seasons | Its client file is shipped by the TeaCon pack (not the mod's own) and mixes rendering, debug and frozen-water world behaviour |
| Carry On, Patchouli | Config files left with no jar loaded (no version) |
| Kiwi, MiniEffects | YAML config (CakeConfighub doesn't read YAML) |
| WorldEditCUI, Middle Key Ping | Colours stored as `#RRGGBBAA` (CakeConfighub reads `#RRGGBB` / `#AARRGGBB`); few other switches |
| LowDragLib2, YACL, Placeholder API, Cloth Config, Resourceful Config | Libraries (LDLib2's file is font-rendering internals) |
| spark | Profiler, no preferences worth carrying |
| NeoForge (`neoforge-client.toml`) | The loader's own file, not a mod map |
| x3d map, AleeveAtlas (minimap mods), Channel, ChatBox, Momentum, Parkour, SimplePathFinder, Skyward Dive, SuperPipeSlide, AAA Particles, Ageratum, Anisum, Bai Hao, BSF3 Lite, Extra Interaction, Let Me See See, ManAbove, Mine the Spire, OLRU, Yuushya, DelicacyWorld, MadParticle and other TeaCon 2026 entries | Event mods found only in this one modpack (0.x / 1.0.0 jam builds); their ids would only ever meet themselves. Some of their files are also pack-shipped (Channel, MadParticle, Momentum, Parkour, nebw). Easy to add later if the author wants them (x3d map and AleeveAtlas are the most useful: minimaps) |
| Every `*-common.toml` / `*-server.toml` | Gameplay/world files |

## Needs a throwaway run

- **Fabric 26.1.2: everything** (no instance). In particular Fabric Continuity 26.1.2 (expected to have
  `custom_block_layers`: a `maps/26.1.2/fabric/continuity.json5`), Fabric MaLiLib / Litematica (should reuse the ids
  of `neoforge/mafglib` and `neoforge/forgematica`, see below), Mod Menu, ImmediatelyFast, Entity Culling, More
  Culling, ETF/EMF, No Chat Reports, etc. for 26.1.2.
- **NeoForge 26.1.2:** Distant Horizons 3.2 (turn the flavour on or a plain install), ShulkerBoxTooltip 5.3 (open its
  settings once), Mouse Tweaks (first-wave gap), and the round-1 mods that have NeoForge 26.1.2 builds (ImmediatelyFast,
  Entity Culling, More Culling, ETF/EMF, No Chat Reports, Sound Physics Remastered, Xaero's).

## For the main session

1. **`allowedKeys`** (the only 26.1.2 validator error):
   `{ id: "litematica:Visuals.ghostBlockAlpha", why: "a float: opacity of the ghost (schematic) blocks; 'host' inside 'ghost' trips the server word" }`
2. **`deviceOnly`** globs (these options are already `device: true` in the maps; the globs keep later maps honest):
   `"ae2:terminals.terminalMargin"`, `"mekanism:sounds.baseVolume"`, `"mekanism:rendering.berRange"`,
   `"mekanism:rendering.particle.radiationParticle*"`, `"mekanism:qio.slots*"`, `"modernui:screen.framerateInactive"`,
   `"modernui:screen.masterVolume*"`, `"modernui:general.dingVolume"`, `"modernui:general.windowMode"`,
   `"modernui:text.antiAliasing"`, `"modernui:text.allowSDFTextIn2D"`, `"modernui:text.computeDeviceFontSize"`,
   `"modernui:text.useTextShadersInWorld"`, `"mtr:hide_translucent_parts"`, `"mtr:dynamic_texture_resolution"`,
   `"mtr:train_render_distance_ratio"`, `"anvilcraft:heliostats_render_distance"`, `"anvilcraft:ground_heave_particle_*"`,
   `"anvilcraft:gravitational_lens.max_hole_count"`, `"litematica:Visuals.enableSchematicOverlayCulling.enabled"`,
   `"litematica:Visuals.renderAOModernEnable.enabled"`, `"litematica:Visuals.renderEnableTranslucentResorting"`,
   `"litematica:InfoOverlays.verifierErrorHilightMaxPositions"`.
3. **Gameplay-word warnings to accept** (display switches, not balance): `betteradvancedtooltips:fuel_tooltip` (shows
   burn time in tooltips), `mekanism:hud.renderMekaSuitEnergyBar` (HUD bar), `mekanismtools:displayDurabilityTooltips`
   (tooltip line).
4. **Ids for other versions** (new namespaces; a map on another version must reuse these exactly):
   - `litematica`: `Colors.<name>` (colour, `#AARRGGBB`), `Generic.<name>`, `InfoOverlays.<name>`, `Visuals.<name>` for
     plain values, `Visuals.<name>.enabled` for MaLiLib "toggle" settings (`{ enabled, hotkey }`). These are Fabric
     Litematica's own key paths (Forgematica writes the same `litematica.json`), so a Fabric map needs no `shareId`.
     The mod list `["litematica", "forgematica"]` + `shareAs: "litematica"` is how the port joins Fabric's namespace;
     a Fabric map should use `mod: "litematica"` (map id `litematica`, no `shareAs` needed).
   - `malilib`: `Generic.actionbarHudTicks`, `Generic.enableActionbarMessages.enabled`,
     `Generic.enableConfigSwitcher.enabled`, `Generic.enableLargeBarrelPreview.enabled`, `Generic.inGameMessageTimeout`
     (same scheme as Litematica).
   - `continuity`: unchanged (`connected_textures`, `emissive_textures`).
   - `mtr`: the `mtr.json` keys; `"dynamic texture resolution"` (key with spaces) shares as
     `dynamic_texture_resolution`. Fabric MTR builds (4.x) on other versions: check their `mtr.json` against these.
   - `modernui`: `screen.*`, `tooltip.*`, `general.*`, `view.*`, `font.useColorEmoji` (client.toml) and `text.*`
     (text.toml, map `modernui-text`). Older Modern UI (1.20.1/1.21.1) keeps the same TOML tables as far as known;
     unchecked.
   - `ae2`, `curios`, `mekanism`, `mekanismadditions`, `mekanismtools`, `jecharacters`, `guideme`,
     `betteradvancedtooltips`, `crockpot`, `anvilcraft`: plain TOML key paths. Mekanism 10.4 (1.20.1) and 10.7
     (1.21.1) are worth a sample next: Mekanism's client.toml moved keys between major versions, so older maps will
     need `shareId`s onto these ids.
5. No `singleIds` needed. After the 1.21.1 agent's commit `0ecb335` (same ids), `ae2`, `curios`, `jecharacters`,
   `guideme`, `betteradvancedtooltips` and `mekanism` meet a 1.21.1 sample with no error; the other 8 new namespaces
   have one sample each, which the validator only warns about ("samples on one Minecraft version only").
   Final validator run: 107 maps, 140 samples, 4 errors, of which only `litematica:Visuals.ghostBlockAlpha` (item 1)
   is 26.1.2's; the other three are 1.20.1 maps' `allowedKeys` cases.
6. `CREDITS.md` "Sources": TeaCon 2026 (modpack) as a sample source, if sources are listed there by name.
7. `top30.md` "Still open": the 26.1.2 line can say Continuity is now sampled on NeoForge; Fabric 26.1.2 still has no
   instance.

## Author's answers (2026-12-10)

- Litematica's easy place and the other world-acting settings: **stay left out**.
- Forgematica / MaFgLib sharing Litematica's / MaLiLib's namespace through a mod list: **OK**.
- TeaCon 2026 jam mods: **no maps**.
- Mod versions from the loader's mod list in `logs/debug.log` / `latest.log`: **allowed** (now in AGENTS.md "Samples").

## Open questions for the author (asked; answers above)

- Are the TeaCon 2026 jam mods (x3d map, AleeveAtlas, ChatBox, ...) worth maps? Left out for now (one pack only).
- Forgematica / MaFgLib share Litematica's / MaLiLib's namespace through a mod list (like Sodium/Embeddium). OK, or
  keep the ports in their own namespaces?
- Version ranges are minor-level only (`>=10.8 <10.9` ...); fine to widen once a second version is sampled.
- Easy-place and the other Litematica settings that act on worlds (paste, fill, commands) are left out on purpose;
  say if easy place should travel between instances.
