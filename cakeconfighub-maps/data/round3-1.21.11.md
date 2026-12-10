# Round 3: Minecraft 1.21.11 (Fabric), 2026-12-10

Gathered only from the one 1.21.11 instance on the maintainer's PC, **Wynncraft Plus** (a CurseForge modpack install,
Fabric 1.21.11, 95 mods; it has been run: `logs/` and `options.txt` exist). Files were copied read-only; no game was
started. Mod versions come from jar file names, checked against the loader's mod list at the top of `logs/latest.log`
(only the mod list was read).

**Live files only (author's rule, 2026-12-10).** The pack ships most of its config files twice: as CurseForge
overrides into `config/` and again through ConfiguredDefaults (`configureddefaults/config/`, copied into `config/`
when missing, like YOSBR). A live file counts as written by the mod in this install only when (a) it differs from the
ConfiguredDefaults copy and the game rewrote it after install (date after the install date), (b) the game re-saved it
after launch (later date, same content), or (c) there is no shipped copy and the mod created it after launch. A file
still carrying the install date (2026-11-04, the moment the pack was unpacked) is the pack's shipped copy and is **not**
used, even when it sits in the live `config/`. Each sample's `source` says which case it is.

## Added (1.21.11)

Rank = place in `data/popular-mods.md` ("-" = not ranked). All maps sit in `maps/1.21.11/common/` (1.21.11 has
only the Fabric target; the existing 1.21.11 maps are there too). All `hub: false`.

| Rank | Mod (namespace) | Map (mod versions) | Sample (version, live-file case) |
|---|---|---|---|
| 36 | Puzzle (`puzzle`) | `>=2 <3`, the 1.20.1 map's five ids | 2.3.0 (b) |
| 57 | Visuality (`visuality`) | `>=0.7 <0.8`, the 1.20.1 map's ids | 0.7.13+1.21.11 (b) |
| 111 | Euphoria Patches (`euphoria_patcher`) | `>=1.8 <2`, the 1.20.1 map's ids | 1.10.5-r5.9.3-fabric (a) |
| - | Extreme Sound Muffler (`extremesoundmuffler`) | `>=4 <5`, Fabric json5 layout as on 1.20.1 (ids via `shareId` onto the TOML ids) | 4.04 (jar; the loader says 4.4) (a) |
| - | ItemPhysic Lite (`itemphysiclite`) | `>=1.6 <1.7` (new mod): old rotation, rotate speed | 1.6.11 (b) |
| - | Raise Sound Limit Simplified (`rsls`) | `>=1.1 <1.2` (new mod), map-level device-only | 1.1.17 (a) |
| - | Wynn Mounts (`wynnmounts`) | `>=1.2 <1.3` (new mod, Wynncraft helper): highlight colour, training path, GUI scale | 1.2.0_0 (c) |
| - | Voices of Wynn (`wynnvp`) | `>=3.0 <3.1` (new mod, Wynncraft voice acting): plain audio settings | 3.0.0 (a), stripped to the mapped keys |

## Left out (with reasons)

| Mod | Why |
|---|---|
| Sodium, Sodium Extra, Iris (WynnIris), Zoomify, Mouse Tweaks | First wave; top30.md lists no open gap these files close (Mouse Tweaks' file is also the shipped copy) |
| CakeWiki | Our own mod |
| Language Reload | Fallback language list (as round 1); its file is the shipped copy anyway |
| Cubes Without Borders | Fullscreen mode + monitor: device settings, enums with one value seen, the monitor is a position text |
| Weather Changer | One enum (`mode`) with only `OFF` seen |
| Fabrishot | Screenshot folder/format (path), as round 1 |
| WynnDialogueSkip (`autoskipdialogue.json`) | Skips NPC dialogue by itself: acts in the game (like Litematica's easy place); ask the author |
| Wynn LOD Grabber | Download state, server address field |
| Wynntils | Its settings live in `wynntils/config/*.conf.json`, outside `config/`: the hard rules allow only `config/` files. (It also holds per-character and chat data.) |
| CreativeCore, MidnightLib, YACL, Fzzy Config, Forge Config API Port, Cloth Config | Libraries |
| ModernFix, FerriteCore, Lithium, VMP, ScalableLux, BadOptimizations, Krypton | Performance internals |
| Bobby, Chunks Fade In, Explosive Enhancement, Talk Balloons, Transition, TRender | Config files left by mods that aren't installed (no jar, no version) |

## Needs a throwaway run (or a session where the mod rewrites its file)

Jar in the instance, but the only file is the pack's shipped copy (install date) or there is no file:
- **Shipped copy only:** Particle Core 0.3.2 (`particle_core_config.toml`: new 0.3 layout with
  `turnOffPotionParticlesV2` list, `maxParticlesPerSheet`, `particleRenderDistanceMultiplier`, `asynchronousTicking`,
  `cullingBehavior`), Dynamic FPS 3.11.6 (`{}`), Wavey Capes 1.11.2, BetterGrassify 1.8.7, Dynamic Crosshair 9.11,
  Cool Rain 1.4.0, Particle Rain 4.0.2 (`particlerain/config.json`), Subtle Effects 1.14.0, Cleaner F3 1.3
  (`cleanerf3.json`; `cleanerdebug.json5` is an older layout the pack also ships), Resourcify 1.8.7, Weapon Master YDM
  4.4.4, Particular 1.3.2 (file is named `particular-common.toml`: needs an `allowedFiles` entry even with a real
  sample), Wynn Animated 0.1.4, Wynnventory 2.2.5, WynnVista 2.1.1.
- **No file at all:** AmbientSounds 6.3.5, AmbientEnvironment 27.0.0.1, Reese's Sodium Options 2.2.4, More Chat
  History 1.3.1, BetterF1 1.1, Searchables 1.0.4.
- Enums whose value lists need the settings screen: BetterGrassify `betterGrassMode` / `betterSnowMode`, Wavey Capes
  `windMode` / `capeStyle` / `capeMovement`, Resourcify `defaultService`, Particle Core `cullingBehavior`.

## For the main session

1. **`allowedKeys`** (the 1.21.11 validator errors, both plain switches):
   - `{ id: "puzzle:resourcepackSplashScreen", why: "a bool: let resource packs style the loading screen; holds no pack name" }`
     (the same error is open on 1.20.1's Puzzle map).
   - `{ id: "wynnmounts:showTrainingPath", why: "a bool: draw the mount training path; holds no path" }`.
2. **`deviceOnly`** candidates (already `device: true` in the maps): `rsls:*`, `wynnvp:voiceVolume`,
   `wynnvp:soundPhysicsRays`.
3. **Round-1 1.21.11 samples that fail the live-files rule** (not removed here; they were taken in round 1, decide
   there): these files in Wynncraft Plus are byte-identical to the ConfiguredDefaults copy and still carry the install
   date, so this install's mod never wrote them: `samples/1.21.11-fabric-capes-1.5.10` (`capes.json5`),
   `samples/1.21.11-fabric-modmenu-17.0.1` (`modmenu.json`), `samples/1.21.11-fabric-notenoughanimations-1.12.6`,
   `samples/1.21.11-fabric-skinlayers3d-1.11.3` (`skinlayers.json`), and
   `samples/1.21.11-fabric-entityculling-1.11.3` (`entityculling.json`: differs from the ConfiguredDefaults copy but
   carries the install date, so it is the CurseForge override copy). Each is the only 1.21.11 sample of its map, so
   removing them means removing or narrowing `maps/1.21.11/common/{capes,modmenu,notenoughanimations,skinlayers3d,entityculling}.json5`.
   The other round-1 samples (Continuity, Distant Horizons, EMF, ETF, Falling Leaves, ImmediatelyFast, More Culling,
   No Chat Reports) pass: rewritten or re-saved by the game on 2026-11-11.
4. Ids: every reused namespace keeps its existing ids (Puzzle, Visuality, Euphoria Patcher as on 1.20.1; Extreme Sound
   Muffler's Fabric keys share onto the TOML ids as on 1.20.1). New namespaces use the file keys as ids.
5. `schema_check.py` not run (Python `json5` module missing).

## Open questions for the author

- WynnDialogueSkip / Voices of Wynn's `autoProgress`: **stay out** (author, 2026-12-10): settings that make a mod act in the game for the player are never mapped, like Litematica's easy place.
- The round-1 samples in "For the main session" item 3: remove (and the five maps with them), or keep because the pack
  author's install wrote them?

## Progress (for a fresh agent)

- Done and committed: everything above (8 maps: 4 for mods already mapped on other versions, 4 new namespaces; 8 samples).
  Last pass over the instance done: the other files the game rewrote are first-wave (Sodium, Sodium Extra, Iris),
  performance internals (VMP, ScalableLux, ModernFix, FerriteCore), libraries, Fabric API's renderer file, or already
  mapped (Continuity, Distant Horizons, EMF, ETF, Falling Leaves, ImmediatelyFast, More Culling, No Chat Reports:
  same files as round 1, nothing new).
- Nothing half-done. What's left needs a game run (list above) or the author's answers.

## Final validator result

163 maps, 226 samples (whole repo, while other agents were working), 10 errors. **1.21.11 has 2 errors**, both the
`allowedKeys` cases in "For the main session" item 1; 4 warnings ("samples on one Minecraft version only" for
`itemphysiclite`, `rsls`, `wynnmounts`, `wynnvp`). The other 8 errors belong to other versions' folders.
