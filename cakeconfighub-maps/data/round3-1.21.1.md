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

## Left out (with reasons)

| Mod | Why |
|---|---|
| JEI 19.0-19.24 (first-wave gap) | Still no file: the instances have 19.25, 19.27, 19.44, 19.64 and 19.70 |
| More Culling `powderSnowCulling`, NEA `enableInWorldBookRendering`, Falling Leaves' extra keys | One sample only; left out rather than adding `singleIds` |

## Needs a throwaway run

(none yet)

## For the main session

(none yet)

## Open questions

- Instance A's yosbr files as samples (see the top): fine, or only live files?
