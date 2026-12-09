# Round 3: Minecraft 1.21.1 (Fabric + NeoForge), 2026-12-10

Gathered only from the instances on the maintainer's PC (read-only copies, no game launched). Sample sources by name:
public modpacks (FTB StoneBlock 4, All the Mods 10: To the Sky and its updated copy), otherwise the maintainer's own
instances with the letters round 1-2 used ("own 1.21.1 Fabric instance A/B", "own 1.21.1 NeoForge instance" and "B";
"C" is new this round). Mod versions come from jar file names only.

**Instance A's `config/yosbr/config/` files.** Fabric instance A ships its defaults through YOSBR; most of its mods'
files exist only there (the live `config/` has a handful). Those files were written by the mods (real keys and value
formats) in whoever built that instance, so they are used here as samples with the source saying so. The version is
the instance's jar; the file itself carries no version, so a file written by an older build would show as missing or
extra keys. Checked: ETF's file matches the 1.20.4 6.2.9 sample except one key, EBE's header date (mid-2024) fits its
0.10.2 jar. See "Open questions".

## Added or extended (1.21.1)

Rank = place in `data/popular-mods.json` (Modrinth packs only; "-" = not ranked, mostly CurseForge-only NeoForge mods).
Maps marked `neoforge` sit in `maps/1.21.1/neoforge/` because only NeoForge builds/files were seen.

| Rank | Mod | Maps (part, mod versions) | Samples (loader, version, source) |
|---|---|---|---|
| 5 | ImmediatelyFast (`immediatelyfast`) | common, widened `>=1.6 <1.7` → `>=1.3 <1.7` (1.3.3 has the same keys) | fabric 1.3.3 (instance A yosbr) |
| 7 | Entity Culling (`entityculling`) | common, widened `>=1.10 <1.12` → `>=1.7 <1.12` (captureRate, blockEntityFrustumCulling missing in 1.7.2) | fabric 1.7.2 (instance A yosbr) |
| 8 | Sodium Extra (first wave) | none here (CakeConfighub's bundled 1.21.1 map) | fabric 0.6.0 (instance A yosbr): the first real 0.6 file, every bundled key reads |
| 10 | More Culling (`moreculling`) | common `>=1.0 <1.1` (new): leaves mode `GAP` added to the values | fabric 1.0.2 (instance A yosbr) |
| 11 | Continuity (`continuity`) | common `>=3 <4` (new, = the 1.20.1 map) | fabric 3.0.0 (instance A yosbr) |
| 12 | Entity Texture Features (`entity_texture_features`) | common `>=6.2 <7` (new, the 1.20.4 6.2 map less one key) | fabric 6.2.9 (instance A yosbr) |
| 13 | Entity Model Features (`entity_model_features`) | common `>=2.4 <3` (new, the 1.20.4 3.0 ids less showReloadErrorToast) | fabric 2.4.0 (instance A yosbr) |
| 24 | Enhanced Block Entities (`enhancedblockentities`) | common `>=0.10 <0.11` (new, = the 1.20.4 map) | fabric 0.10.2 (instance A yosbr) |
| 31 | Not Enough Animations (`notenoughanimations`) | common `>=1.8 <1.9` (new, the keys 1.8.2 has) | fabric 1.8.2 (instance A yosbr) |
| 98 | Falling Leaves (`fallingleaves`) | fabric `>=1.16 <2` (new; Fabric part: the Forge build used a TOML file on 1.20.1, no NeoForge file seen here): 1.x's `config/fallingleaves.json`, same seven ids as 2.x | fabric 1.16.4 (instance A yosbr) |
| 16 | Dynamic FPS (`dynamic_fps`) | fabric `>=3.7 <3.8` (new mod): idle time + per state frame cap, graphics reduction, toasts, GC, master volume | fabric 3.7.7 (instance A live file) |
| 66 | BetterF3 (`betterf3`) | fabric `>=11.0 <12` (new here): the bundled 1.20.4 map's ten ids + animationSpeed, fontScale, space_modules | fabric 11.0.3 (instance A yosbr) |
| 75 | Bobby (`bobby`) | fabric `>=5 <6` (new mod, `bobby.conf` read as properties) | fabric 5.2.4 (instance A yosbr) |
| 83 | Particle Core (`particle_core`) | fabric `>=0.2 <0.3` (new mod, map-level device-only) | fabric 0.2.4 (instance A live file) |
| 121 | AmbientSounds (`ambientsounds`) | common `>=6 <7`: the 1.20.1 map's four ids | fabric 6.1.4 (instance A yosbr), neoforge 6.1.6 (own NeoForge instance) |
| 854 | Applied Energistics 2 (`ae2`) | neoforge `>=19.2 <19.3`: the 26.1.2 map's ids (same keys) | neoforge 19.2.17 (FTB StoneBlock 4), 19.2.18 (own NeoForge instance C) |
| - | Curios API (`curios`) | neoforge `>=9.5 <10`: the 26.1.2 map's ids | neoforge 9.5.1 (own NeoForge instance) |
| - | Better Advanced Tooltips (`betteradvancedtooltips`) | neoforge `>=2101 <2102`: the 26.1.2 map's ids | neoforge 2101.1.0-build.5 (FTB StoneBlock 4) |
| - | Just Enough Characters (`jecharacters`) | neoforge `>=4.5 <4.6`: the 26.1.2 map's ids | neoforge 4.5.30 (own NeoForge instance) |
| - | GuideME (`guideme`) | neoforge `>=21.1 <21.2`: the 26.1.2 map's ids | neoforge 21.1.14 (All the Mods 10: To the Sky), 21.1.19 (own NeoForge instance) |
| - | Mekanism (`mekanism`) | neoforge `>=10.7 <10.8`: the 26.1.2 map's ids (`client.toml` only; never the balance files) | neoforge 10.7.16.82 (All the Mods 10: To the Sky), 10.7.19.85 (own NeoForge instance) |
| 197 | Patchouli (`patchouli`) | neoforge `*` (versions are `<mc>-<build>`): text overflow mode, quick lookup | neoforge 1.21.1-92 (All the Mods 10: To the Sky), 1.21.1-93 (own NeoForge instance) |
| 1430 | Toast Control (`toastcontrol`) | neoforge `>=9.0 <10`: blocked toast kinds + look | neoforge 9.0.1 (All the Mods 10: To the Sky) |
| 162 | Enchantment Descriptions (`enchdesc`) | neoforge `>=21.1 <21.2`: four switches (`<name>.value`) | neoforge 21.1.9 (All the Mods 10: To the Sky), 21.1.11 (FTB StoneBlock 4) |
| 278 | Overflowing Bars (`overflowingbars`) | common `>=21.1 <21.2` (Fuzs mod, same TOML on every loader) | neoforge 21.1.1 (FTB StoneBlock 4) |
| - | Pick Up Notifier (`pickupnotifier`) | common `>=21.1 <21.2` (Fuzs mod; the client file only) | neoforge 21.1.1 (FTB StoneBlock 4) |
| 454 | Advancement Plaques (`advancementplaques`) | neoforge `>=1.6 <1.7` | neoforge 1.6.8 (FTB StoneBlock 4) |
| 165 | Better Advancements (`betteradvancements`) | neoforge `>=0.4 <0.5` (colours as `#RRGGBB`) | neoforge 0.4.3.21 (FTB StoneBlock 4) |
| 268 | What Are They Up To (`watut`) | neoforge `>=1.2 <1.3` | neoforge 1.2.7 (FTB StoneBlock 4; All the Mods 10 has the same version) |
| 201 | Nature's Compass (`naturescompass`) | neoforge `>=3.0 <4` | neoforge 3.0.3 (All the Mods 10: To the Sky), 3.4.0 (own NeoForge instance) |
| 473 | Explorer's Compass (`explorerscompass`) | neoforge `>=3.0 <4` | neoforge 3.0.3 (All the Mods 10: To the Sky), 3.4.0 (own NeoForge instance) |
| - | Zume (`zume`) | common `>=1.2 <1.3` (one JSON5 file on every loader) | neoforge 1.2.0 (All the Mods 10: To the Sky), 1.2.1 (its updated copy) |
| 751 | Create (`create`) | neoforge `>=6.0 <6.1`: client file only | neoforge 6.0.6 + 6.0.9 (the two All the Mods 10: To the Sky installs), 6.0.10 (FTB StoneBlock 4) |
| 187 | Smooth Swapping (`smoothswapping`) | neoforge `>=0.9 <1` | neoforge 0.9.3.2 (own NeoForge instance) |
| 180 | Better Ping Display (`betterpingdisplay`) | neoforge `>=1.1 <1.2`: the 1.20.1 Forge map's ids | neoforge 1.1 (own NeoForge instance) |
| 917 | Colorful Hearts (`colorfulhearts`) | neoforge `>=10.5 <10.6`: the two vanilla-hearts switches | neoforge 10.5.9 (own NeoForge instance) |
| - | Armor Points++ (`armorpointspp`) | neoforge `>=3.1.0-0 <3.2` | neoforge 3.1.7-beta1 (own NeoForge instance) |
| 483 | InventoryHUD+ (`inventoryhud`) | neoforge `>=3.4 <3.5` | neoforge 3.4.28 (own NeoForge instance) |
| 391 | Camera Utils (`camerautils`) | fabric `>=1.0 <1.1` | fabric 1.0.16 (instance A live file) |
| - | More Overlays Updated (`moreoverlays`) | neoforge `>=1.24 <1.25`: light overlay, chunk bounds, search highlight (colours as packed RGB) | neoforge 1.24.2 (FTB StoneBlock 4; All the Mods 10 has the same version) |
| 563 | Extreme Sound Muffler (`extremesoundmuffler`) | neoforge `>=3.5 <4` (anchorRange missing in 3.51) | neoforge 3.51 (All the Mods 10: To the Sky), 3.56 (FTB StoneBlock 4) |
| - | L_Ender's Cataclysm (`cataclysm`) | neoforge `*` (jars `<mc>-<x>`): screen shake, boss camera/bar/music; `(on/off)` keys as key lists | neoforge 1.21.1-3.31 (own NeoForge instance), 1.21.1-3.33 (FTB StoneBlock 4) |
| - | Mowzie's Mobs (`mowziesmobs`) | neoforge `*`: client file (camera shake, boss music, glow...) | neoforge 1.21.1-1.7.5 (own NeoForge instance B), 1.21.1-1.8.2 (own NeoForge instance) |
| - | Sophisticated Core (`sophisticatedcore`) | neoforge `*`: sort buttons, button sound, Mouse Tweaks scrolling | neoforge 1.21.1-1.3.87.1229 (All the Mods 10: To the Sky), 1.21.1-1.4.44.1923 (own NeoForge instance), 1.21.1-1.4.90.2299 (FTB StoneBlock 4) |
| - | Emojiful (`emojiful`) | neoforge `*` | neoforge 1.21-5.2.4 (FTB StoneBlock 4) |
| - | Chat Patches (`chatpatches`) | fabric `>=210 <211`: switches, numbers, colours; never the format texts | fabric 210.6.6 (instance A yosbr) |
| - | Better Clouds (`betterclouds`) | fabric `>=1.7 <1.8`: shape/movement/colour; GPU and distance settings device-only | fabric 1.7.5 (instance A live file) |

## Left out (with reasons)

| Mod | Why |
|---|---|
| JEI 19.0-19.24 (first-wave gap) | Still no file: the instances have 19.25, 19.27, 19.44, 19.64 and 19.70 |
| More Culling `powderSnowCulling`, NEA `enableInWorldBookRendering`, Falling Leaves' extra keys | One sample only; left out rather than adding `singleIds` |
| Particle Core `turnOffPotionParticles` | Only `NONE` seen in any file; its other values need the settings screen |
| BetterF3 module lists, background colour | Lists; the colour is a packed ARGB int not seen elsewhere |
| Dynamic FPS per-category volumes (other than master) | Kept small; easy to add (`states.<state>.volume_multipliers.<category>`) |
| Just Zoom | `config/justzoom/config.txt` is `B:key = 'value';` lines, a format CakeConfighub can't read |
| Dark Mode Everywhere | Its file is a class black list plus button positions |
| AsyncParticles | Threading and batching internals (performance, like Ixeris) |
| Particle Effects | One on/off switch |
| Create's recipe-viewer search sync | A bool up to 6.0.9, an enum from 6.0.10: not one setting |
| Better Advancements `criteriaDetail`, Advancement Plaques colours, Armor Points++ text colours, Create overlay colours | Value lists unknown or a colour text format (`#AARRGGBB`, `0xRRGGBB`, packed ARGB) the maps don't read |
| Farmer's Delight client | Two layouts on 1.21.1 (`[client]` + short keys in 1.2.9, top-level `enable*` keys in 1.3.x), but the jars are named `1.21.1-<x>`, so a version range can't split them safely. Needs the mod's real version string (Mod Menu / mods list) |
| Ponder (Create's guide scenes) | Its jar is nested in Create's, so no version from a file name |
| FeyTweaks | Sign/glow/beam culling: performance switches, not ranked |
| BetterF3 on NeoForge, Legendary Tooltips | FTB StoneBlock 4 has their files but not their jars (left over), so no version; the own NeoForge instance has BetterF3's jar but never wrote its file |

## Needs a throwaway run

Mods whose jar is in a 1.21.1 instance but never wrote a file (no game launch this round):
- Fabric instance A: Capes 1.5.4, LambDynamicLights 3.1.4 (Fabric), Sound Physics Remastered 1.4.8 (Fabric), Xaero's
  World Map 1.39.2, Sounds 2.3.0, Chat Animation 1.0.6, Reese's Sodium Options 1.8.0, MidnightControls, Resourcify,
  Searchables.
- Own NeoForge instance: BetterF3 11.0.3 (NeoForge build).
- No 1.21.1 instance has: Puzzle, More Chat History, FastQuit, Visuality, Simple Voice Chat, Chat Heads, Zoomify,
  JEI 19.0-19.24.

## For the main session

- **Ids copied from the 26.1.2 agent's uncommitted maps** (as of this round): `ae2`, `curios`, `betteradvancedtooltips`,
  `jecharacters`, `guideme`, `mekanism` 1.21.1 maps are those maps with versions/headers changed. If that agent changes
  an id, change it here too.
- `ambientsounds` 1.21.1 uses the 1.20.1 agent's four ids (`general.volume`, `general.useSoundMasterSource`,
  `general.playSoundWithOffset`, `general.scanStepAmount`).
- Gameplay-word warnings (expected, same as on 26.1.2): `betteradvancedtooltips:fuel_tooltip` (shows burn time in the
  tooltip), `mekanism:hud.renderMekaSuitEnergyBar` (a HUD bar).
- `deviceOnly` candidates: `bobby:max-render-distance`, `bobby:view-distance-overwrite`, `bobby:no-block-entities`,
  `particle_core:*`, `ambientsounds:general.scanStepAmount`, `mekanism:rendering.berRange` (all already device-only in
  the maps).
- New ids other versions should reuse: `dynamic_fps:idle_time`, `dynamic_fps:states.<hovered|unfocused|abandoned|invisible>.<frame_rate_target|graphics_state|show_toasts|run_garbage_collector|volume_multipliers.master>`;
  `betterf3:general.*` (bundled 1.20.4 ids + `animationSpeed`, `fontScale`, `space_modules`); `bobby:<key>` (file keys
  as is); `particle_core:reduceAllChance`, `reduceDecreasedChance`, `disableParticles`. For the NeoForge mods new
  this round the ids are the file keys as written (TOML `section.key`); Cataclysm's keys keep `(on/off)` in the id
  (`cataclysm:client.ScreenShake(on/off)`).
- `notDeviceOnly` candidates: `dynamic_fps:*`, `toastcontrol:*`, `chatpatches:*` (preferences only).
- No `allowedKeys` / `singleIds` entries are needed for 1.21.1: the validator shows 0 errors for 1.21.1 (2 expected
  gameplay-word warnings, plus "samples on one Minecraft version only" for the new mods).
- `schema_check.py` not run (Python `json5` module missing).

## Open questions

- Instance A's yosbr files as samples (see the top): fine, or only live files? 15 samples depend on it.
- Mod ids were taken from config file names and known mod ids, not checked in jars (licence rule). Worth a look in
  Mod Menu / the mods list for: `toastcontrol`, `extremesoundmuffler`, `advancementplaques`, `betteradvancements`,
  `armorpointspp`, `inventoryhud`, `smoothswapping`, `colorfulhearts`, `emojiful`, `cataclysm`, `mowziesmobs`,
  `sophisticatedcore`, `moreoverlays`, `camerautils`, `chatpatches`, `betterclouds`, `bobby`, `particle_core`,
  `dynamic_fps`.
- `*` ranges (Patchouli, Cataclysm, Mowzie's Mobs, Sophisticated Core, Emojiful): chosen because the jars carry the
  Minecraft version in front; a real version string would allow a proper range.
- Hub candidates (all `hub: false` here): Dynamic FPS, Toast Control, Create client, AE2 client.
