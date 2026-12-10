# Round 3: Minecraft 1.20.4 (Fabric), 2026-12-10

Only the instances on the maintainer's PC (read-only copies, no game launched). 1.20.4 NeoForge has no instance here.
Every 1.20.4 instance is Fabric. Mod versions come from jar file names and the "Loading N mods" list in each install's
`logs/latest.log` (game output).

**Live files only (author's rule, 2026-12-10).** A sample must be a file the mod wrote in an install that really ran:
never `config/yosbr/` or another shipped-defaults copy. Several instances (the Cakedition ones, Deepa Lite, own
instance B) also keep the shipped defaults in `config/yosbr/config/`, and YOSBR copies them into `config/` on first
start, so a live file can still be an untouched shipped copy. Test used here: the live file's timestamp is later than
the install/copy time (the mod rewrote it during a run), or the file has no copy in `yosbr/` and differs from it.
Files with the install timestamp (Deepa Lite: all at 2026-11-18 22:01; the Cakedition dev instance: 2025-01-26 21:38,
the same time as its yosbr copy) were not used.

Sources by name: "Monumenta Cakedition" = the author's dev instance (this repo's `.minecraft/`) or test instance;
"own 1.20.4 Fabric instance B" = Cakedition Lite (round 1's B); "Deepa Lite 1.2.1" = the maintainer's copy of that
public modpack with extra mods (round 1 called this install "own 1.20.4 Fabric instance"). The instance "Monumenta
Cakedition" (without "(1)") last ran on 1.19.4 and fails to start on 1.20.4 (mixed jars): not used. The instances
"1.20.4" and "1.20.4fabric c2me" have only CakeConfighub/CakeCloud and e4mc.

All maps are in `maps/1.20.4/fabric/` (Fabric-only evidence; move to `common/` once a NeoForge sample shows the same
file), `hub: false`.

## Added (1.20.4)

| Rank | Mod (namespace) | Map (mod versions) | Sample (version, source) |
|---|---|---|---|
| 46 | FastQuit (`fastquit`) | `fastquit` `>=3 <4`, the 1.20.1 map's four ids | 3.0.0, Deepa Lite |
| 66 | BetterF3 (`betterf3`) | `betterf3-shared` `>=9.0 <9.1` (`shareAs`; CakeConfighub bundles `betterf3`): animationSpeed, fontScale, space_modules with the 1.21.1 map's ids | 9.0.2, Monumenta Cakedition (test instance; no yosbr copy) |
| 67 | Particle Core (`particle_core`) | `particle_core` `>=0.2 <0.3`, the 1.21.1 map's ids, map-level device-only | 0.2.5, Monumenta Cakedition (dev; no yosbr copy) |
| 70 | Roughly Enough Items (`roughlyenoughitems`) | `roughlyenoughitems` `>=14.1 <14.2`: 39 bools/numbers; async/threads/caches device-only; no enums (one value each seen) | 14.1.786, Deepa Lite (rewritten 2026-12-09) |
| 84 | Gamma Utils (`gammautils`) | `gammautils` `>=1.7 <1.8`: 14 options | 1.7.19, own 1.20.4 Fabric instance B (differs from its yosbr copy) |
| (j345) | Legendary Tooltips (`legendarytooltips`) | `legendarytooltips` `>=1.4 <1.5`: the nine visual options (render_item_model's values from the file's own comment) | 1.4.5, Deepa Lite (differs from its yosbr copy) |
| (j574) | FeyTweaks (`feytweaks`) | `feytweaks` `*` (versions `<mc>-<x>`), map-level device-only: 14 options | 1.20.4-1.2.8, own 1.20.4 Fabric instance B (no yosbr copy) |
| (j639) | ClickThrough Plus (`clickthrough`) | `clickthrough` `>=3 <4`: onlycontainers, sneaktodye | 3.5.0, Deepa Lite (rewritten 2026-12-09) |
| (j271) | AdvancementInfo (`advancementinfo`) | `advancementinfo` `*` (versions `<mc>-fabric<api>-<x>`): two RGB int colours, margins, width | 1.20.4-fabric0.91.2-1.4, Monumenta Cakedition (dev; rewritten 2026-11-23) |
| - | No Night Vision Flickering (`nnvf`) | `nnvf` `>=0.1 <0.2`: three options | 0.1.5, own 1.20.4 Fabric instance B (no yosbr copy) |
| - | No Death Animations Plus (`nodeathanimationsplus`) | `nodeathanimationsplus` `>=1.0 <1.1`: three options | 1.0, Deepa Lite (rewritten 2026-12-09) |

Also a sample for CakeConfighub's bundled 1.20.4 map: **Better Ping Display** 1.1.1 (dev, rewritten 2026-11-23), so its
ids meet the 1.20.1 Forge and 1.21.1 NeoForge maps.

Ranks from `popular-mods.md`; "(jN)" = place N in `popular-mods.json`; "-" = in neither.
Counts: 11 new maps, no existing map changed, 12 new samples. Commits `9aaeec8e` (batch 1) and `cc076d2d` (batch 2).

## Left out (with reasons)

| Mod | Why |
|---|---|
| Sodium, Iris, Sodium Extra, Zoomify, AppleSkin, Mouse Tweaks; Cake* mods | First wave / the author's own maps |
| AsteorBar, Highlighter, TslatEntityStatus, ShulkerBoxTooltip, LambDynamicLights, UMM | CakeConfighub bundles 1.20.4 maps; no other version maps them, so a sample checks nothing across versions (Deepa's ShulkerBoxTooltip file is a shipped copy anyway) |
| Monumenta Addons (`mma`, `fma.json`) | The pack ships its own map (`config/cakeconfighub/configmaps/mma.json5`); the author's call |
| Monumentum | Monumenta-only helper in one install; colours as `"R,G,B,A"` text (no colour format for it), keys with quotes and slashes |
| Projectile Weapon Timer | Its mod id is the template's `modid` (seen in the log's mod list): no usable namespace |
| ItemBorders | Its `itemborders-common.toml` in Deepa Lite starts with stray braces (broken file) and is a `-common` file |
| Kerria, Jasione, ThreadTweak, AsyncLogger, Ixeris, Nvidium, C2ME, Lithium, ModernFix, FerriteCore, VMP, Experimental Performance, Faster Random, Packet Fixer, Model Gap Fix | Performance internals |
| CraftPresence | Server addresses, player names, free texts |
| AttributeFix | Attribute caps (gameplay) |
| Language Reload, Log Begone, Sounds Be Gone! | Lists only |
| FancyMenu / Drippy Loading Screen | Menu layouts (state), as round 1 |
| Chat Utils | Only a chat history file |
| Boosted Brightness | Numbered brightness slots ("1", "2", "selected"): state more than a setting |
| e4mc | Networking, as round 1 |
| Files whose mod is gone (Cakedition Lite: Dynamic FPS, Falling Leaves, Visuality, Presence Footsteps, ...) | No jar, so no version |

## Needs a throwaway run

Mods installed here whose only files are shipped copies (never rewritten by the mod) or that never wrote a file. A
throwaway install with the mod, its settings screen opened and saved, gives a sample. Keys already looked at (from
the shipped copies; ids = the key paths):
- **Wavey Capes 1.10** (rank 101): `gravity`, `heightMultiplier`, `straveMultiplier` (ints); `windMode`, `capeStyle`,
  `capeMovement` need their value lists from the settings screen.
- **Chat Patches 8.0-alpha.8**: bools, `*Color` ("#RRGGBB" text), `compactDistance`, `chatMaxMessages`, `chatWidth`,
  `chatHeight`, `chatShift`; never the format strings, date patterns or `contextReplyFormat` (a command).
- **Extreme Sound Muffler 3.45** (Fabric json5): the 1.20.1 Fabric map's ids minus `maxAnchorRange` (this version's
  file has no anchor range).
- **Crosshair Tweaks 1.2**, **Enhanced Attack Indicator 1.0** (`weaponCoolDownImportance` needs its values),
  **Better Night Vision 1.0**, **Advancement Screenshot 4.7**, **Keymap 0.9 beta**: small bool/number files.
- **ClickThrough (gbl) 0.4.1** (the Cakedition pack's, same mod id `clickthrough`, versions `1.20.4-fabric0.91.2-0.4.1`):
  a `clickthrough-legacy` map with `<3`, keys `["clickthrough.config.sneaktodye", "value"]` and
  `["clickthrough.config.onlycontainers", "value"]` meeting the Plus ids. Every copy on this PC has the shipped
  timestamp.
- **Dynamic FPS 3.11** (rank 16): Deepa Lite's file is `{}`.
- **Reese's Sodium Options 1.7**, **More Chat History 1.3**, **Searchables**, **Dark Loading Screen**, **Fast IP Ping**,
  **Better Advancements (Fabric 0.4.2)**, **Edgeless Chat Screen**: no file written.
- **REI enums** (theme, panel/search-field places, search modes, ordering, cheat style): value lists from the screen.

## For the main session

1. **`allowedKeys`**: `{ id: "fastquit:allowMultipleServers", why: "a bool: allow more than one integrated server to
   save in the background; holds no address" }` (also needed by the 1.20.1 map).
2. **`allowedFiles`**: `{ file: "config/legendarytooltips-common.toml", why: "Legendary Tooltips is client-only; its
   'common' file holds tooltip looks (separator, shadow, shine, item model), checked in Deepa Lite 1.4.5" }`.
3. **`singleIds`**: `{ id: "betterpingdisplay:pingTextFormatString", why: "CakeConfighub's bundled 1.20.4 map reads the
   ping text format (a string with a pattern); community maps can't map strings, so no other version gives it" }`.
4. **Gameplay-word warning to accept**: `roughlyenoughitems:functionality.disableRecipeBook` (hides the vanilla recipe
   book button; a UI choice).
5. **`deviceOnly` candidates** (already device-only in the maps): `particle_core:*`, `feytweaks:*`,
   `roughlyenoughitems:advanced.search.async*`, `roughlyenoughitems:advanced.miscellaneous.registerRecipesInAnotherThread`,
   `roughlyenoughitems:advanced.miscellaneous.*Rendering`, `roughlyenoughitems:advanced.miscellaneous.cachingDisplayLookup`,
   `fastquit:backgroundPriority`.
6. **Ids for other versions** (new namespaces): `roughlyenoughitems:<section path>.<key>` as in the file
   (`basics.*`, `appearance.*`, `functionality.*`, `advanced.<group>.*`); `gammautils:<key>` and
   `gammautils:advancedOptions.<key>`; `legendarytooltips:client.visual_options.<key>` (the same TOML on Forge 1.20.1,
   e.g. Create 2 Mekanism: Sky Edition 2, if its live file was rewritten); `feytweaks:<key>`; `nnvf:<KEY>`;
   `advancementinfo:<key>`, `advancementinfo:infoWidth.<key>`; `clickthrough:onlycontainers`, `clickthrough:sneaktodye`;
   `nodeathanimationsplus:<key>`. Reused: `fastquit` (1.20.1), `particle_core` and `betterf3` (1.21.1).
7. **Earlier rounds' 1.20.4 samples that look like shipped copies** (the new live-files rule; not changed here, they
   are round 1-2 commits): from Deepa Lite (all with its install timestamp 2026-11-18 22:01, equal to its yosbr copy)
   `1.20.4-fabric-notenoughanimations-1.12.4`, `1.20.4-fabric-entityculling-1.10.5`, `1.20.4-fabric-citresewn-1.1.5`;
   from the dev instance (timestamp 2025-01-26 21:38, the same as its yosbr copy) `1.20.4-fabric-capes-1.5.3`,
   `1.20.4-fabric-citresewn-1.1.4`, `1.20.4-fabric-modmenu-9.2.0`. If they go: the 1.20.4 maps for Not Enough
   Animations, Capes, CIT Resewn and Mod Menu have no other 1.20.4 sample (Entity Culling keeps 1.11.3); no live
   replacement exists on this PC. The other dev/test samples were rewritten later or have no yosbr copy.
8. The 1.21.1 BetterF3 map and sample are gone from the working tree (the 1.21.1 agent's live-files clean-up), so the
   three `betterf3-shared` ids (taken from that map: `general.animationSpeed`, `general.fontScale`,
   `general.space_modules`) meet nothing for now; a later 1.21.1 map should reuse them. The 1.21.1 Particle Core sample is gone too; the
   1.20.4 `particle_core` map keeps that map's three ids.

## Validator

Last run (2026-12-10, after `cc076d2d`): 163 maps, 226 samples, 10 errors; the 1.20.4 ones are exactly items 1-3
above (`fastquit:allowMultipleServers`, the Legendary Tooltips file, `betterpingdisplay:pingTextFormatString`).
`tools/schema_check.py` not run (Python `json5` module missing).

## Open questions for the author

- Earlier rounds' shipped-copy samples (item 7): drop them and the four maps they alone carry, or keep until a
  throwaway run replaces them?
- Legendary Tooltips' `-common` file: OK to allow (it is client-only)?
- ClickThrough Plus and the older ClickThrough share the id `clickthrough` and one namespace: fine?
