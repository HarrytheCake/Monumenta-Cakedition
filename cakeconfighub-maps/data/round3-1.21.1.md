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
| 98 | Falling Leaves (`fallingleaves`) | common `>=1.16 <2` (new): 1.x's `config/fallingleaves.json`, same seven ids as 2.x | fabric 1.16.4 (instance A yosbr) |
| 16 | Dynamic FPS (`dynamic_fps`) | fabric `>=3.7 <3.8` (new mod): idle time + per state frame cap, graphics reduction, toasts, GC, master volume | fabric 3.7.7 (instance A live file) |
| 66 | BetterF3 (`betterf3`) | fabric `>=11.0 <12` (new here): the bundled 1.20.4 map's ten ids + animationSpeed, fontScale, space_modules | fabric 11.0.3 (instance A yosbr) |
| 75 | Bobby (`bobby`) | fabric `>=5 <6` (new mod, `bobby.conf` read as properties) | fabric 5.2.4 (instance A yosbr) |
| 83 | Particle Core (`particle_core`) | fabric `>=0.2 <0.3` (new mod, map-level device-only) | fabric 0.2.4 (instance A live file) |
| 121 | AmbientSounds (`ambientsounds`) | common `>=6 <7`: the 1.20.1 map's four ids | fabric 6.1.4 (instance A yosbr), neoforge 6.1.6 (own NeoForge instance) |
| 854 | Applied Energistics 2 (`ae2`) | common `>=19.2 <19.3`: the 26.1.2 map's ids (same keys) | neoforge 19.2.17 (FTB StoneBlock 4), 19.2.18 (own NeoForge instance C) |
| - | Curios API (`curios`) | common `>=9.5 <10`: the 26.1.2 map's ids | neoforge 9.5.1 (own NeoForge instance) |
| - | Better Advanced Tooltips (`betteradvancedtooltips`) | common `>=2101 <2102`: the 26.1.2 map's ids | neoforge 2101.1.0-build.5 (FTB StoneBlock 4) |
| - | Just Enough Characters (`jecharacters`) | common `>=4.5 <4.6`: the 26.1.2 map's ids | neoforge 4.5.30 (own NeoForge instance) |
| - | GuideME (`guideme`) | common `>=21.1 <21.2`: the 26.1.2 map's ids | neoforge 21.1.14 (All the Mods 10: To the Sky), 21.1.19 (own NeoForge instance) |
| - | Mekanism (`mekanism`) | common `>=10.7 <10.8`: the 26.1.2 map's ids (`client.toml` only; never the balance files) | neoforge 10.7.16.82 (All the Mods 10: To the Sky), 10.7.19.85 (own NeoForge instance) |

## Left out (with reasons)

| Mod | Why |
|---|---|
| JEI 19.0-19.24 (first-wave gap) | Still no file: the instances have 19.25, 19.27, 19.44, 19.64 and 19.70 |
| More Culling `powderSnowCulling`, NEA `enableInWorldBookRendering`, Falling Leaves' extra keys | One sample only; left out rather than adding `singleIds` |
| Particle Core `turnOffPotionParticles` | Only `NONE` seen in any file; its other values need the settings screen |
| BetterF3 module lists, background colour | Lists; the colour is a packed ARGB int not seen elsewhere |
| Dynamic FPS per-category volumes (other than master) | Kept small; easy to add (`states.<state>.volume_multipliers.<category>`) |
| BetterF3 on NeoForge, Legendary Tooltips | FTB StoneBlock 4 has their files but not their jars (left over), so no version; the own NeoForge instance has BetterF3's jar but never wrote its file |

## Needs a throwaway run

(none yet)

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
  as is); `particle_core:reduceAllChance`, `reduceDecreasedChance`, `disableParticles`.

## Open questions

- Instance A's yosbr files as samples (see the top): fine, or only live files?
