# Round 3: Minecraft 1.20.1 (Fabric + Forge), 2026-12-10

Only the instances on the maintainer's PC (read-only copies; no game launched this round). Sample sources: public
modpacks by name; the maintainer's other instances as in `top30.md` ("own 1.20.1 Fabric instance A", "own 1.20.1 Forge
instance A/B/C"), plus "own 1.20.1 NeoForge instance" (NeoForge 1.20.1 runs Forge jars, so its samples count as
`forge`). Versions come from the jar file names only.

Every sample is a copy of a live config file (the `config/` folder the mod reads); none comes from a `config/yosbr/`,
`defaultconfigs/` or other shipped-defaults folder (checked again on 2026-12-10 against the author's new rule).

## Gaps in existing maps

| Mod | Change | Sample sources |
|---|---|---|
| Entity Texture Features | new map `entity_texture_features-6` (`>=6.2 <7`, `shareAs`; same keys and ids as 6.2/7.0 on 1.20.4) | own 1.20.1 NeoForge instance (6.2.9 Forge) |
| Entity Model Features | new map `entity_model_features` (`>=2.4 <3`; the ten 3.0 keys of 1.20.4's map, same ids) | own 1.20.1 NeoForge instance (2.4.1 Forge) |
| Sound Physics Remastered | second sample (Forge 1.4.13; every key of the map) | own 1.20.1 NeoForge instance |
| Simple Voice Chat | third sample (Forge 2.5.35; six newer switches listed as `missing`) | own 1.20.1 NeoForge instance |

## New mods

| Rank | Mod (namespace) | Maps (part, mod versions) | Sample sources |
|---|---|---|---|
| 36 | Puzzle (`puzzle`) | `fabric/puzzle` `>=2 <3` | own 1.20.1 Fabric instance A (2.2.0) |
| 46 | FastQuit (`fastquit`) | `common/fastquit` `>=3 <4` | own 1.20.1 Fabric instance A (3.0.0), own 1.20.1 Forge instance B (3.0.1) |
| 57 | Visuality (`visuality`) | `fabric/visuality` `>=0.7 <0.8` | own 1.20.1 Fabric instance A (0.7.1) |
| 68 | Presence Footsteps (`presencefootsteps`) | `fabric/presencefootsteps` `>=1.10 <1.11` | own 1.20.1 Fabric instance A (1.10.1) |
| 95 | AmbientSounds (`ambientsounds`) | `fabric/ambientsounds` `>=6 <7` (general section only) | own 1.20.1 Fabric instance A (6.3.4) |
| 111 | Euphoria Patches (`euphoria_patcher`) | `common/euphoria_patcher` `>=1.8 <2` (TOML); `common/euphoria_patcher-legacy` `>=1.6 <1.7` (properties) | own 1.20.1 Fabric instance A (1.8.6), All the Mods 9 Expert (1.10.5), Create 2 Mekanism: Sky Edition 2 (1.6.5) |
| 115 | Sodium Dynamic Lights (`sodiumdynamiclights`) | `forge/sodiumdynamiclights` `>=1.0 <1.1` (map-level device-only) | Create 2 Mekanism: Sky Edition 2 (1.0.10) |
| - | Better Ping Display (`betterpingdisplay`) | `forge/betterpingdisplay` `>=1.1 <1.2` (Forge TOML; ids = CakeConfighub's bundled 1.20.4 map through `shareId`) | Create 2 Mekanism: Sky Edition 2 (1.1) |
| - | FPS Reducer (`fpsreducer`) | `forge/fpsreducer` `>=2.5 <2.6` | Star Technology CE (2.5.1), Create 2 Mekanism: Sky Edition 2 (2.5) |
| - | Applied Energistics 2 (`ae2`) | `forge/ae2` `>=15.4 <16` (`config/ae2/client.json`; ids = the 1.21.1/26.1.2 maps' TOML ids through `shareId`, terminal style renamed to upper case) | Create 2 Mekanism: Sky Edition 2 (15.4.5), own 1.20.1 Forge instance B (15.4.8), own 1.20.1 Forge instance C (15.4.10), All the Mods 9 Expert (15.4.12), Star Technology CE (15.5.4-uelm) |
| - | Mekanism (`mekanism`) | `forge/mekanism` `>=10.4 <10.5` (ids = the 1.21.1/26.1.2 maps' through `shareId`) | Create 2 Mekanism: Sky Edition 2 (10.4.15), All the Mods 9 Expert (10.4.16) |
| - | Curios API (`curios`) | `forge/curios` `>=5.2.0-0 <6` (same keys and ids as 1.21.1/26.1.2) | Star Technology CE (5.14.1), TeaCon 2023 (5.2.0-beta.3) |
| - | Better Advancements (`betteradvancements`) | `forge/betteradvancements` `>=0.4 <1` | Create 2 Mekanism: Sky Edition 2 (0.4.2.10), own 1.20.1 Forge instance A (0.4.2.25), All the Mods 9 Expert (0.6.0.73) |
| - | Patchouli (`patchouli`) | `forge/patchouli` `*` (TOML); `fabric/patchouli-json5` `*` (JSON5, same key names) | TeaCon 2023 (81), own 1.20.1 Forge instance A (84.1), Star Technology CE (85), own 1.20.1 Fabric instance A (85 Fabric) |
| - | Sophisticated Core (`sophisticatedcore`) | `common/sophisticatedcore` `*` | Create 2 Mekanism: Sky Edition 2 (1.2.69), All the Mods 9 Expert (1.5.26), own 1.20.1 Fabric instance A (Fabric port 1.2.7.14) |
| - | Configured (`configured`) | `common/configured` `>=2 <3` | Star Technology CE (2.2.3 Forge), own 1.20.1 Fabric instance A (2.2.3 Fabric) |
| - | Create (`create`) | `common/create` `>=6.0 <7` (keys both loaders have) | Create 2 Mekanism: Sky Edition 2 (6.0.6), Star Technology CE (6.0.8), own 1.20.1 Fabric instance A (Create Fabric 6.0.8.1) |
| - | Extreme Sound Muffler (`extremesoundmuffler`) | `forge/extremesoundmuffler` `>=3.4 <4` (TOML); `fabric/extremesoundmuffler-json5` `>=3.5 <4` (JSON5, ids through `shareId`) | Star Technology (3.49.1), Star Technology CE (3.51), own 1.20.1 Fabric instance A (3.51 Fabric) |
| - | Enchantment Descriptions (`enchdesc`) | `common/enchdesc` `>=17.1 <17.2` (flat keys; the four switches meet 1.21.1's ids through `shareId`) | Create 2 Mekanism: Sky Edition 2 (17.1.19 Forge), own 1.20.1 Fabric instance A (17.1.21 Fabric) |
| - | What Are They Up To (`watut`) | `common/watut` `>=1.2 <1.3` (same keys and ids as 1.21.1) | Create 2 Mekanism: Sky Edition 2 (1.2.3 Forge), own 1.20.1 Fabric instance A (1.2.3 Fabric) |
| - | Nature's Compass (`naturescompass`) | `forge/naturescompass` `>=1.11 <2` (same as 1.21.1); `fabric/naturescompass-json` `>=2 <3` (client section only, `shareId`) | own 1.20.1 Forge instance A (1.11.2), All the Mods 9 Expert (1.12.0), own 1.20.1 Fabric instance A (2.6.0 Fabric) |
| - | Explorer's Compass (`explorerscompass`) | `forge/explorerscompass` `>=1.3 <2` (same as 1.21.1); `fabric/explorerscompass-json` `>=2 <3` (client section only, `shareId`) | own 1.20.1 Forge instance A (1.3.3), own 1.20.1 Fabric instance A (2.6.0 Fabric) |
| - | InventoryHUD+ (`inventoryhud`) | `forge/inventoryhud` `>=3.4 <3.5` (same keys and ids as 1.21.1) | own 1.20.1 Forge instance A (3.4.26) |
| - | Armor Points++ (`armorpointspp`) | `forge/armorpointspp` `>=3.1 <3.2` (same keys and ids as 1.21.1) | own 1.20.1 Forge instance B (3.1.1) |
| - | Colorful Hearts (`colorfulhearts`) | `forge/colorfulhearts` `>=4.3 <4.4` (same keys and ids as 10.5 on 1.21.1) | All the Mods 9 Expert (4.3.16) |
| - | Pick Up Notifier (`pickupnotifier`) | `forge/pickupnotifier` `>=8.0 <8.1` (same keys and ids as 21.1 on 1.21.1) | Create 2 Mekanism: Sky Edition 2 (8.0.0) |
| - | Just Enough Characters (`jecharacters`) | `forge/jecharacters` `>=4.5 <4.7` (`config/jecharacters.toml` on 1.20.1; same keys and ids as the `-client.toml` of 1.21.1/26.1.2) | own 1.20.1 Forge instance A (4.5.16), own 1.20.1 Forge instance C (4.6.3) |
| - | Crock Pot (`crockpot`) | `forge/crockpot` `*` (same keys and ids as 26.1.2) | own 1.20.1 Forge instance A (1.20.1-1.1.1-release), TeaCon 2023 (1.0.0, no food-values switch) |
| - | Particle Core (`particle_core`) | `forge/particle_core` `>=0.2 <0.3` (map-level device-only; same as 1.21.1's Fabric map) | own 1.20.1 Forge instance B (0.2.6) |
| - | GuideME (`guideme`) | `forge/guideme` `>=20.1 <20.2` (same keys and ids as 1.21.1/26.1.2) | own 1.20.1 NeoForge instance (20.1.11), All the Mods 9 Expert (20.1.15) |
| - | Modern UI (`modernui`) | `forge/modernui` + `forge/modernui-text` `>=3.12 <3.13` (same keys and ids as 3.13 on 26.1.2; 3.12 lacks three blur/volume switches) | own 1.20.1 Forge instance C (3.12.0.1) |

Create's map follows the 1.21.1 one: the recipe-viewer search sync is left out, the train map colour theme is in with
the values seen there.

Totals: 39 new maps, 2 maps changed (Sound Physics Remastered, Simple Voice Chat: sample lines), 65 new samples.

## Left out

| Mod | Why |
|---|---|
| Reese's Sodium Options, More Chat History, Better Mount HUD, ShulkerBoxTooltip (1.20.1), Dynamic FPS, BetterF3 (1.20.1) | no written config file in any 1.20.1 instance (see "Needs a throwaway run") |
| Gamma Utils | the mod id can't be confirmed from the jar name (`gammautils`? `gamma-utils`?) without opening the jar |
| Farmer's Delight | two layouts (`client.*` in 1.2.x, flat `enable*` in 1.3+) and the jars don't show which version string the mod reports, so the split can't be placed safely |
| InventoryHUD+ (Fabric) | `config/inventoryhud.json` has snake_case keys that don't pair one to one with the Forge build's keys |
| Advancement Plaques, Toast Control, Legendary Tooltips, Inventory Essentials, Durability Tooltip, Client Tweaks | client preferences, but the files are named `*-common.toml` (refused by the validator without an `allowedFiles` entry) |
| Construction Wand (Fabric `.conf`, HOCON), Mouse Wheelie (`.hjson`), Kiwi / Icterine (YAML) | file formats the maps can't read |
| Modern UI 3.8 (TeaCon 2023) | an older layout; only one sample, so no second map for it |
| AE2 15.5.4-uelm (a fork in Star Technology CE) | its extra keys (`controllerAnimation`, `maxPinnedRows`, `enableFancyTooltips`) belong to the fork, not AE2; the sample reads only the shared keys |
| AE2 `PowerUnit`, Sodium Dynamic Lights `mode` / `tnt` / `creeper` | values not provable from the files seen (one value each) |
| FastQuit `showSavingTime` | its value list wasn't provable from the files |
| Ponder, Flywheel, Subtle Effects, Travelers Titles, Tooltip Overhaul, Detail Armor Bar, Smooth Scroll and other small client mods in the Forge packs | not reached this round (time); next round |

## Needs a throwaway run

No game was launched. These mods are in a 1.20.1 instance but no file with their settings was written there; a short
throwaway launch (open the mod's settings screen once) would write it:

- Particle Rain (Fabric): three files in the instance; which one the beta build reads can't be told without a run.
- Reese's Sodium Options, More Chat History, Better Mount HUD, ShulkerBoxTooltip, Dynamic FPS, BetterF3 (1.20.1 builds).

## For the main session

**`allowedKeys` in `tools/validator/rules.json5`** (the validator's only 1.20.1 errors; all plain values whose names
contain a denied word):

- `presencefootsteps:hostileEntitiesVolume`: a volume slider (0–100); "host" in "hostile".
- `puzzle:resourcepackSplashScreen`: a switch for using the resource pack's splash screen; "pack" in the name.
- `fastquit:allowMultipleServers`: a switch (quit to the menu while a world still saves); "server" in the name.
- `configured:includeFoldersInSearch`: a switch for the settings-screen search; "folder" in the name.

**`deviceOnly`:** none needed (Sodium Dynamic Lights and Particle Core are map-level `device: true` already).

**`singleIds`:** none needed this round (the validator raised no "meets no other sample" error for 1.20.1). Ids only
1.20.1 has, in case another version later needs them listed: `ae2:tooltips.enableGuideHotkey`,
`mekanism:client.holidays`, `enchdesc:indentSize`, `euphoria_patcher:advanced.doEmbedShaderSettingsInScreenshots`,
`euphoria_patcher:advanced.extraDimensionShaderCacheSize`, `betteradvancements:colorWholeCriteriaText`,
`betteradvancements:criteriaRotationSpeed`.

**New namespaces with samples on 1.20.1 only** (validator warning; other versions should reuse these ids):
`puzzle` (`enablePuzzleButton`, `resourcepackSplashScreen`, `unlimitedRotations`, `biggerModels`, `disableBlend`),
`fastquit`, `visuality`, `presencefootsteps`, `euphoria_patcher` (`display.*`, `advanced.*`; the 1.6 properties map
meets them through `shareId`), `sodiumdynamiclights`, `fpsreducer` (`general.*`, `extra.allowOneFps`), `configured`
(`forceConfiguredMenu`, `includeFoldersInSearch`). `sophisticatedcore` and `extremesoundmuffler` (`general.*`,
`inventory_button.*`, `Anchors.*`) now also have 1.21.1 maps by the other round-3 agent: check the ids match when
reconciling.

**Ids that meet other versions through `shareId`** (check while reconciling): Better Ping Display (Forge TOML → the
bundled 1.20.4 map's ids), AE2 (`client.json` → the 1.21.1/26.1.2 TOML ids; terminal style renamed to upper case),
Mekanism (flat keys → `accessibility.*` / `sounds.*` / `rendering.*` / `hud.*` / `qio.*`), Enchantment Descriptions
(four switches → 1.21.1's `*.value` ids), the Fabric JSON5/JSON maps of Patchouli, Extreme Sound Muffler, Nature's
Compass and Explorer's Compass (→ the Forge ids), Euphoria Patches 1.6 (→ 1.8+ ids).

**Mod ids taken from file and config names, not checked in jar metadata** (licence rule): `euphoria_patcher`,
`fpsreducer`, `sodiumdynamiclights`, `puzzle`, `visuality`, `crockpot`, `modernui`.

**`allowedFiles` candidates** (client preferences in `*-common.toml`, if the main session wants them): Advancement
Plaques, Toast Control, Legendary Tooltips, Inventory Essentials, Durability Tooltip, Client Tweaks.

`tools/schema_check.py` wasn't run (Python's `json5` module is missing on this PC).

## Open questions

1. Several 1.20.1 jars are named `<mc>-<version>` or carry `-release` (Crock Pot, Patchouli, Sophisticated Core).
   Those maps use `versions: "*"` (one layout on 1.20.1). If the loader's mod list shows the real version strings,
   ranges can replace `*` later.
2. Gamma Utils' mod id (see Left out).
3. Whether Farmer's Delight's two client layouts are worth two maps once a game log shows its version string.
