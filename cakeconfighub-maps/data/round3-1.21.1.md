# Round 3: Minecraft 1.21.1 (Fabric + NeoForge), 2026-12-10

Gathered only from the instances on the maintainer's PC (read-only copies, no game launched). Sample sources by name:
public modpacks (FTB StoneBlock 4, All the Mods 10: To the Sky and its updated copy), otherwise the maintainer's own
instances with the letters round 1-2 used ("own 1.21.1 Fabric instance B", "own 1.21.1 NeoForge instance" and "B";
"C" is new this round). Only files the mods wrote in a run of that instance count (author, 2026-12-10): own 1.21.1
Fabric instance A was never launched, so none of its files are samples (see "Author's answers").

## Author's answers (2026-12-10)

1. **Only live config files.** Fabric instance A has never been launched: its `config/yosbr/` files and its few
   `config/` files are pack defaults, not files the mods wrote there. Removed every 1.21.1 sample from it (20):
   AmbientSounds 6.1.4, Better Clouds 1.7.5, BetterF3 11.0.3, Bobby 5.2.4, Camera Utils 1.0.16, Chat Patches 210.6.6,
   Continuity 3.0.0, Dynamic FPS 3.7.7, Enhanced Block Entities 0.10.2, Entity Model Features 2.4.0, Entity Texture
   Features 6.2.9, Entity Culling 1.7.2, Falling Leaves 1.16.4, ImmediatelyFast 1.3.3, More Culling 1.0.2, Not Enough
   Animations 1.8.2, Particle Core 0.2.4, 3D Skin Layers 1.7.4 (round 1), Sodium Extra 0.6.0, Xaero's Minimap 24.6.1
   (round 1). Instance B's live `dynamic_fps.json` is `{}` (3 bytes, no keys), so it can't stand in.
   - Maps left with no sample removed: `common/` continuity, enhancedblockentities, entity_model_features,
     entity_texture_features, moreculling, notenoughanimations, skinlayers3d (round 1), xaerominimap-legacy (round 1);
     `fabric/` betterclouds, betterf3, bobby, camerautils, chatpatches, dynamic_fps, fallingleaves, particle_core
     (the `fabric/` folder is empty now).
   - Ranges back to what live samples prove: Entity Culling `>=1.10 <1.12` (1.10.2, 1.10.5), ImmediatelyFast
     `>=1.6 <1.7` (1.6.11, 1.6.12). AmbientSounds keeps `>=6 <7` with only the NeoForge 6.1.6 sample on 1.21.1.
   - The removed mods are listed under "Needs a throwaway run".
   - Other rounds: only `data/top30.md` still names "own 1.21.1 Fabric instance A" (3D Skin Layers, Xaero's Minimap
     rows); not edited here (see "For the main session"). The many 1.20.1 samples citing "own 1.20.1 Fabric instance
     A" are a different instance and were left alone.
2. **Mod ids confirmed** from the game logs (all NeoForge ids listed last round, and `dynamic_fps`). The logs' version
   strings replace the jar-name versions, and the `*` ranges become real ones where the versions order cleanly:
   - Cataclysm `>=3.3 <4` (samples renamed to 3.31, 3.33); Mowzie's Mobs `>=1.7 <1.9` (1.7.5, 1.8.2); Sophisticated
     Core `>=1.3 <1.5` (1.3.87, 1.4.44, 1.4.90); Emojiful `>=5.2 <5.3` (5.2.4).
   - Patchouli keeps `*`: its version is `1.21.1-92-NEOFORGE` / `1.21.1-93-NEOFORGE` (samples renamed to those), a
     `<mc>-<build>-<loader>` string a range can't order by build.
   - The FTB StoneBlock 4 Sophisticated Core sample is 1.4.90 (jar `1.21.1-1.4.90.2299` without its build number); the
     answer said "1.4.5", taken as this one.
3. **`hub: true`** on Toast Control (1.21.1), Create client (1.20.1 common, 1.21.1 neoforge) and AE2 client (1.20.1
   forge, 1.21.1 neoforge, 26.1.2 common): every version where they exist. Dynamic FPS has no map on any version now
   (see 1.), so its `hub: true` waits for a live sample. The validator's hub warning on these six maps is expected.
4. **Patchouli `disableAdvancementLocking`** stays out.

## Added or extended (1.21.1)

Rank = place in `data/popular-mods.json` (Modrinth packs only; "-" = not ranked, mostly CurseForge-only NeoForge mods).
Maps marked `neoforge` sit in `maps/1.21.1/neoforge/` because only NeoForge builds/files were seen.

| Rank | Mod | Maps (part, mod versions) | Samples (loader, version, source) |
|---|---|---|---|
| 121 | AmbientSounds (`ambientsounds`) | common `>=6 <7`: the 1.20.1 map's four ids | neoforge 6.1.6 (own NeoForge instance) |
| 854 | Applied Energistics 2 (`ae2`) | neoforge `>=19.2 <19.3`, `hub: true`: the 26.1.2 map's ids (same keys) | neoforge 19.2.17 (FTB StoneBlock 4), 19.2.18 (own NeoForge instance C) |
| - | Curios API (`curios`) | neoforge `>=9.5 <10`: the 26.1.2 map's ids | neoforge 9.5.1 (own NeoForge instance) |
| - | Better Advanced Tooltips (`betteradvancedtooltips`) | neoforge `>=2101 <2102`: the 26.1.2 map's ids | neoforge 2101.1.0-build.5 (FTB StoneBlock 4) |
| - | Just Enough Characters (`jecharacters`) | neoforge `>=4.5 <4.6`: the 26.1.2 map's ids | neoforge 4.5.30 (own NeoForge instance) |
| - | GuideME (`guideme`) | neoforge `>=21.1 <21.2`: the 26.1.2 map's ids | neoforge 21.1.14 (All the Mods 10: To the Sky), 21.1.19 (own NeoForge instance) |
| - | Mekanism (`mekanism`) | neoforge `>=10.7 <10.8`: the 26.1.2 map's ids (`client.toml` only; never the balance files) | neoforge 10.7.16.82 (All the Mods 10: To the Sky), 10.7.19.85 (own NeoForge instance) |
| 197 | Patchouli (`patchouli`) | neoforge `*` (versions are `<mc>-<build>-NEOFORGE`): text overflow mode, quick lookup | neoforge 1.21.1-92-NEOFORGE (All the Mods 10: To the Sky), 1.21.1-93-NEOFORGE (own NeoForge instance) |
| 1430 | Toast Control (`toastcontrol`) | neoforge `>=9.0 <10`, `hub: true`: blocked toast kinds + look | neoforge 9.0.1 (All the Mods 10: To the Sky) |
| 162 | Enchantment Descriptions (`enchdesc`) | neoforge `>=21.1 <21.2`: four switches (`<name>.value`) | neoforge 21.1.9 (All the Mods 10: To the Sky), 21.1.11 (FTB StoneBlock 4) |
| 278 | Overflowing Bars (`overflowingbars`) | common `>=21.1 <21.2` (Fuzs mod, same TOML on every loader) | neoforge 21.1.1 (FTB StoneBlock 4) |
| - | Pick Up Notifier (`pickupnotifier`) | common `>=21.1 <21.2` (Fuzs mod; the client file only) | neoforge 21.1.1 (FTB StoneBlock 4) |
| 454 | Advancement Plaques (`advancementplaques`) | neoforge `>=1.6 <1.7` | neoforge 1.6.8 (FTB StoneBlock 4) |
| 165 | Better Advancements (`betteradvancements`) | neoforge `>=0.4 <0.5` (colours as `#RRGGBB`) | neoforge 0.4.3.21 (FTB StoneBlock 4) |
| 268 | What Are They Up To (`watut`) | neoforge `>=1.2 <1.3` | neoforge 1.2.7 (FTB StoneBlock 4; All the Mods 10 has the same version) |
| 201 | Nature's Compass (`naturescompass`) | neoforge `>=3.0 <4` | neoforge 3.0.3 (All the Mods 10: To the Sky), 3.4.0 (own NeoForge instance) |
| 473 | Explorer's Compass (`explorerscompass`) | neoforge `>=3.0 <4` | neoforge 3.0.3 (All the Mods 10: To the Sky), 3.4.0 (own NeoForge instance) |
| - | Zume (`zume`) | common `>=1.2 <1.3` (one JSON5 file on every loader) | neoforge 1.2.0 (All the Mods 10: To the Sky), 1.2.1 (its updated copy) |
| 751 | Create (`create`) | neoforge `>=6.0 <6.1`, `hub: true`: client file only | neoforge 6.0.6 + 6.0.9 (the two All the Mods 10: To the Sky installs), 6.0.10 (FTB StoneBlock 4) |
| 187 | Smooth Swapping (`smoothswapping`) | neoforge `>=0.9 <1` | neoforge 0.9.3.2 (own NeoForge instance) |
| 180 | Better Ping Display (`betterpingdisplay`) | neoforge `>=1.1 <1.2`: the 1.20.1 Forge map's ids | neoforge 1.1 (own NeoForge instance) |
| 917 | Colorful Hearts (`colorfulhearts`) | neoforge `>=10.5 <10.6`: the two vanilla-hearts switches | neoforge 10.5.9 (own NeoForge instance) |
| - | Armor Points++ (`armorpointspp`) | neoforge `>=3.1.0-0 <3.2` | neoforge 3.1.7-beta1 (own NeoForge instance) |
| 483 | InventoryHUD+ (`inventoryhud`) | neoforge `>=3.4 <3.5` | neoforge 3.4.28 (own NeoForge instance) |
| - | More Overlays Updated (`moreoverlays`) | neoforge `>=1.24 <1.25`: light overlay, chunk bounds, search highlight (colours as packed RGB) | neoforge 1.24.2 (FTB StoneBlock 4; All the Mods 10 has the same version) |
| 563 | Extreme Sound Muffler (`extremesoundmuffler`) | neoforge `>=3.5 <4` (anchorRange missing in 3.51) | neoforge 3.51 (All the Mods 10: To the Sky), 3.56 (FTB StoneBlock 4) |
| - | L_Ender's Cataclysm (`cataclysm`) | neoforge `>=3.3 <4`: screen shake, boss camera/bar/music; `(on/off)` keys as key lists | neoforge 3.31 (own NeoForge instance), 3.33 (FTB StoneBlock 4) |
| - | Mowzie's Mobs (`mowziesmobs`) | neoforge `>=1.7 <1.9`: client file (camera shake, boss music, glow...) | neoforge 1.7.5 (own NeoForge instance B), 1.8.2 (own NeoForge instance) |
| - | Sophisticated Core (`sophisticatedcore`) | neoforge `>=1.3 <1.5`: sort buttons, button sound, Mouse Tweaks scrolling | neoforge 1.3.87 (All the Mods 10: To the Sky), 1.4.44 (own NeoForge instance), 1.4.90 (FTB StoneBlock 4) |
| - | Emojiful (`emojiful`) | neoforge `>=5.2 <5.3` | neoforge 5.2.4 (FTB StoneBlock 4) |

## Left out (with reasons)

| Mod | Why |
|---|---|
| JEI 19.0-19.24 (first-wave gap) | Still no file: the instances have 19.25, 19.27, 19.44, 19.64 and 19.70 |
| Just Zoom | `config/justzoom/config.txt` is `B:key = 'value';` lines, a format CakeConfighub can't read |
| Dark Mode Everywhere | Its file is a class black list plus button positions |
| AsyncParticles | Threading and batching internals (performance, like Ixeris) |
| Particle Effects | One on/off switch |
| Create's recipe-viewer search sync | A bool up to 6.0.9, an enum from 6.0.10: not one setting |
| Better Advancements `criteriaDetail`, Advancement Plaques colours, Armor Points++ text colours, Create overlay colours | Value lists unknown or a colour text format (`#AARRGGBB`, `0xRRGGBB`, packed ARGB) the maps don't read |
| Patchouli `disableAdvancementLocking` | Author, 2026-12-10: stays out |
| Farmer's Delight client | Two layouts on 1.21.1 (`[client]` + short keys in 1.2.9, top-level `enable*` keys in 1.3.x), but the jars are named `1.21.1-<x>`, so a version range can't split them safely. Needs the mod's real version string (game log / mods list) |
| Ponder (Create's guide scenes) | Its jar is nested in Create's, so no version from a file name |
| FeyTweaks | Sign/glow/beam culling: performance switches, not ranked |
| BetterF3 on NeoForge, Legendary Tooltips | FTB StoneBlock 4 has their files but not their jars (left over), so no version; the own NeoForge instance has BetterF3's jar but never wrote its file |

## Needs a throwaway run

Mods whose jar is in a 1.21.1 instance but never wrote a file there (no game launch this round):
- Fabric instance A (never launched; its pack-default files don't count): Dynamic FPS 3.7.7 (hub map wanted),
  Continuity 3.0.0, Entity Texture Features 6.2.9, Entity Model Features 2.4.0, More Culling 1.0.2, Not Enough
  Animations 1.8.2, Enhanced Block Entities 0.10.2, Falling Leaves 1.16.4, BetterF3 11.0.3, Bobby 5.2.4, Particle Core
  0.2.4, Camera Utils 1.0.16, Chat Patches 210.6.6, Better Clouds 1.7.5, Entity Culling 1.7.2, ImmediatelyFast 1.3.3,
  Sodium Extra 0.6.0 (the first-wave 1.21.1 gap is open again), 3D Skin Layers 1.7.4, Xaero's Minimap 24.6.1 (old
  `xaerominimap.txt` format), AmbientSounds 6.1.4 (Fabric), Capes 1.5.4, LambDynamicLights 3.1.4 (Fabric), Sound
  Physics Remastered 1.4.8 (Fabric), Xaero's World Map 1.39.2, Sounds 2.3.0, Chat Animation 1.0.6, Reese's Sodium
  Options 1.8.0, MidnightControls, Resourcify, Searchables. One run of that instance (or a copy) writes all of these.
- Own 1.21.1 Fabric instance B: Dynamic FPS 3.7.7 wrote only `{}` (no setting changed yet); a run with one setting
  changed in its screen would write the full file.
- Own NeoForge instance: BetterF3 11.0.3 (NeoForge build).
- No 1.21.1 instance has: Puzzle, More Chat History, FastQuit, Visuality, Simple Voice Chat, Chat Heads, Zoomify,
  JEI 19.0-19.24.

## For the main session

- **`data/top30.md` still names "own 1.21.1 Fabric instance A"** in the 3D Skin Layers row (`1.21.1 fabric >=1.7 <2`)
  and the Xaero's Minimap row (`1.21.1 fabric <25.3 (xaerominimap.txt)`). Both 1.21.1 Fabric maps and samples are gone
  (author's answer 1); the rows need those parts removed.
- **`hub: true` set in other versions' folders** (author's answer 3, outside this round's write area):
  `maps/1.20.1/common/create.json5`, `maps/1.20.1/forge/ae2.json5`, `maps/26.1.2/common/ae2.json5`.
- **Validator error not from this round:** `betterpingdisplay:pingTextFormatString meets no other sample of
  betterpingdisplay`. No map in this repo has that key, so it most likely comes from CakeConfighub's bundled 1.20.4 map, checked
  now that the 1.20.4 round added a Better Ping Display sample (`9aaeec8`); the 1.20.1 and 1.21.1 maps don't map the
  format text (a text, so on purpose). Fix: `singleIds` entry, or leave the bundled id out of the check.
- **Ids copied from the 26.1.2 agent's maps** (as of this round): `ae2`, `curios`, `betteradvancedtooltips`,
  `jecharacters`, `guideme`, `mekanism` 1.21.1 maps are those maps with versions/headers changed. If that agent changes
  an id, change it here too.
- `ambientsounds` 1.21.1 uses the 1.20.1 agent's four ids (`general.volume`, `general.useSoundMasterSource`,
  `general.playSoundWithOffset`, `general.scanStepAmount`).
- Gameplay-word warnings (expected, same as on 26.1.2): `betteradvancedtooltips:fuel_tooltip` (shows burn time in the
  tooltip), `mekanism:hud.renderMekaSuitEnergyBar` (a HUD bar).
- `deviceOnly` candidates: `ambientsounds:general.scanStepAmount`, `mekanism:rendering.berRange` (both already
  device-only in the maps).
- For the NeoForge mods new this round the ids are the file keys as written (TOML `section.key`); Cataclysm's keys keep
  `(on/off)` in the id (`cataclysm:client.ScreenShake(on/off)`).
- `notDeviceOnly` candidates: `toastcontrol:*` (preferences only).
- No `allowedKeys` / `singleIds` entries are needed for 1.21.1's own maps (expected warnings only: hub, gameplay words,
  "samples on one Minecraft version only").
- `schema_check.py` not run (Python `json5` module missing).

## Open questions

- None left from this round (all four answered 2026-12-10).
