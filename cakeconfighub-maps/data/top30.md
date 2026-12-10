# Round 1: the top 30 client mods (2026-12-08)

Picked from `data/popular-mods.md` (rank = place among client-relevant mods in the top 20 Modrinth modpacks per target
version; CurseForge packs not counted). A mod is in when players change its settings and would want them on every
instance: preferences, or hardware settings worth keeping per PC. Pure performance internals, libraries and mods
without settings are out.

**30 mods = the 8 of CakeConfighub's first wave + 22 new ones here.** "Sample sources" are the installs that wrote the
sample files (read-only copies, values only): public modpacks by name, the maintainer's other instances as
"own <version> <loader> instance".

## Round 3 (2026-12-10)

One agent per Minecraft version, instances on the maintainer's PC only, no game launches; details per version in
[`round3-1.20.1.md`](round3-1.20.1.md), [`round3-1.20.4.md`](round3-1.20.4.md), [`round3-1.21.1.md`](round3-1.21.1.md),
[`round3-1.21.11.md`](round3-1.21.11.md), [`round3-26.1.2.md`](round3-26.1.2.md) (added mods, left out, needs a throwaway
run). Validator after the round: 154 maps, 215 samples, 0 errors.

**Live-files rule (maintainer, 2026-12-10)** applied to every round: samples only from files the mod wrote in an
instance that ran (AGENTS.md "Samples"). Removed as shipped copies: all 20 samples of "own 1.21.1 Fabric instance A"
(never launched; also round 1's 3D Skin Layers 1.7.4 and Xaero's Minimap 24.6.1 there), and round 1-2's 1.20.4 Capes 1.5.3,
CIT Resewn 1.1.4 + 1.1.5, Entity Culling 1.10.5, Mod Menu 9.2.0, Not Enough Animations 1.12.4 and 1.21.11 Capes 1.5.10,
Entity Culling 1.11.3, Mod Menu 17.0.1, Not Enough Animations 1.12.6, 3D Skin Layers 1.11.3. Maps left without a sample
went with them (1.20.4: capes, citresewn, modmenu, notenoughanimations; 1.21.11: capes, entityculling, modmenu,
notenoughanimations, skinlayers3d; 1.21.1: see its notes); they come back with a throwaway run. **The tables below are
as of round 2**: where a row names a removed map or sample, the paragraph above wins.

Other answers that day: `hub: true` for Toast Control, Create (client) and AE2 (client) (Dynamic FPS too once it has a
live sample); ports may share the original's namespace through a mod list (Forgematica/MaFgLib); Litematica's easy place
and other world-acting settings, Patchouli's `disableAdvancementLocking` and TeaCon 2026's jam mods stay out; mod
versions may come from the loader's mod list in the game log; `legendarytooltips-common.toml` allowed (client-only).

## CakeConfighub's first wave (maps live in CakeConfighub for now)

| Rank | Mod | Where | Filled here |
|---|---|---|---|
| 2 | Sodium (+ Embeddium) | CakeConfighub 0.2.0 share maps, all targets | |
| 3 | Iris (+ Oculus) | CakeConfighub 0.2.0 | |
| 8 | Sodium Extra | CakeConfighub 0.2.0 | (still no real 0.6 sample: no instance has its file) |
| 14 | Zoomify | CakeConfighub 0.2.0 | (2.12-2.13 still open: no instance has them) |
| 33 | AppleSkin | CakeConfighub 0.2.0 | |
| 53 | Mouse Tweaks | CakeConfighub 0.2.0 | (26.1.2 still open: no instance has it) |
| 61 | Jade | CakeConfighub 0.2.0 (Jade 11 on 1.20.1, 15 on 1.21.1) | **Jade 26 on 26.1.2** (`maps/26.1.2/common/jade.json5`; ids meet the first wave's through `shareId`) |
| 93 | JEI | CakeConfighub 0.2.0 (15.20+, MezzConfig layout) | **JEI 15.0-15.19 on 1.20.1** (`maps/1.20.1/common/jei-152.json5`, `shareAs: "jei"`); 19.0-19.24 still open |

Also here for CakeConfighub's bundled 1.20.4 pack-default maps: `entity_texture_features-shared` and
`entity_model_features-shared` (the rest of those mods' options, `shareAs`), and samples for ETF 7.0, EMF 3.0 and
LambDynamicLights 2.3 so their ids are checked against the other versions.

## New in this repo (22)

| Rank | Mod | Maps (Minecraft, loaders of the samples, mod versions) | Sample sources |
|---|---|---|---|
| 4 | Mod Menu (`modmenu`) | 1.20.1 fabric `>=7 <8`; 1.20.4 fabric `>=9 <10`; 1.21.1 fabric `>=11 <12`; 1.21.11 fabric `>=17 <18` | Monumenta Cakedition, Wynncraft Plus, own 1.20.1 Fabric instance A, own 1.21.1 Fabric instance B |
| 5 | ImmediatelyFast (`immediatelyfast`) | 1.20.1 fabric/forge `>=1.5 <1.6`; 1.20.4 fabric `>=1.5 <1.6`; 1.21.1 neoforge `>=1.6 <1.7`; 1.21.11 fabric `>=1.14 <1.15` | Monumenta Cakedition, Wynncraft Plus, FTB StoneBlock 4, own 1.20.1 Fabric instance A, own 1.20.1 Forge instance B, own 1.20.4 Fabric instance, own 1.21.1 NeoForge instance |
| 7 | Entity Culling (`entityculling`) | 1.20.1 fabric/forge `>=1.8 <1.12`; 1.20.4 fabric `>=1.10 <1.12`; 1.21.1 neoforge `>=1.10 <1.12`; 1.21.11 fabric `>=1.11 <1.12` | Monumenta Cakedition, Star Technology (CE and two older releases), All the Mods 9 Expert, FTB StoneBlock 4, Wynncraft Plus, own 1.20.1 Fabric instance A, own 1.20.4 Fabric instance, own 1.21.1 NeoForge instance |
| 10 | More Culling (`moreculling`) | 1.20.1 fabric `*`; 1.20.4 fabric `*`; 1.21.11 fabric `>=1.6 <2` | Monumenta Cakedition, Wynncraft Plus, own 1.20.1 Fabric instance A |
| 11 | Continuity (`continuity`) | 1.20.1 fabric `>=3 <4`; 1.21.11 fabric `>=3 <4` | Wynncraft Plus, own 1.20.1 Fabric instance A |
| 12 | Entity Texture Features (`entity_texture_features`) | 1.20.1 fabric `>=4.5 <5`; 1.20.4 fabric `>=6.2 <7` (`entity_texture_features-6`) and `>=7.0 <7.1`; 1.21.11 fabric `>=7.2 <8` | Monumenta Cakedition, Wynncraft Plus, a plain Fabric 1.20.1 instance, own 1.20.4 Fabric instances (unlettered and B) |
| 13 | Entity Model Features (`entity_model_features`) | 1.20.4 fabric `>=3.0 <3.1`; 1.21.11 fabric `>=3.3 <4` | Monumenta Cakedition, Wynncraft Plus, own 1.20.4 Fabric instance |
| 18 | No Chat Reports (`nochatreports`) | 1.20.1 fabric/forge `*`; 1.21.1 fabric/neoforge `*`; 1.21.11 fabric `*` | All the Mods 9 Expert, Wynncraft Plus, own 1.20.1 Fabric instance A, own 1.21.1 Fabric instance B, own 1.21.1 NeoForge instance |
| 22 | LambDynamicLights (`lambdynlights`) | 1.20.1 fabric `>=4 <5`; 1.21.1 neoforge `>=4 <5` | own 1.20.1 Fabric instance A, own 1.21.1 NeoForge instance |
| 24 | Enhanced Block Entities (`enhancedblockentities`) | 1.20.1 fabric `>=0.9 <0.10`; 1.20.4 fabric `>=0.10 <0.11` | Monumenta Cakedition, own 1.20.1 Fabric instance A |
| 25 | Capes (`capes`) | 1.20.4 fabric `>=1.5 <1.6`; 1.21.11 fabric `>=1.5 <1.6` | Monumenta Cakedition, Wynncraft Plus |
| 31 | Not Enough Animations (`notenoughanimations`) | 1.20.1 fabric/forge `>=1.10 <1.12`; 1.20.4 fabric `>=1.12 <1.13`; 1.21.11 fabric `>=1.12 <2` | Wynncraft Plus, own 1.20.1 Fabric instance A, own 1.20.1 Forge instance A, own 1.20.4 Fabric instance |
| 38 | CIT Resewn (`citresewn`) | 1.20.4 fabric `>=1.1 <1.2`; 1.20.1 fabric `>=1.2 <1.3` | Monumenta Cakedition, own 1.20.1 Fabric instance A, own 1.20.4 Fabric instance |
| 43 | Xaero's Minimap (+ Fair-Play) (`xaerominimap`) | 1.20.1 fabric `>=25.3`; 1.21.1 neoforge `>=25.3`; 1.20.1 forge `<25.3` (xaerominimap.txt); 1.20.4 fabric `<25.3` (xaerominimap.txt); 1.21.1 fabric `<25.3` (xaerominimap.txt) | own 1.20.1 Fabric instance A, own 1.20.1 Forge instance A, own 1.20.4 Fabric instance, own 1.21.1 Fabric instance A, own 1.21.1 NeoForge instances (unlettered and B) |
| 44 | Xaero's World Map (`xaeroworldmap`) | 1.20.1 fabric `>=1.40`; 1.21.1 neoforge `>=1.40`; 1.20.1 forge `<1.40` (xaeroworldmap.txt); 1.20.4 fabric `<1.40` (xaeroworldmap.txt) | Monumenta Cakedition, own 1.20.1 Fabric instance A, own 1.20.1 Forge instance A, own 1.21.1 NeoForge instances (unlettered and B) |
| 45 | Remove Reloading Screen (`rrls`) | 1.20.1 fabric `>=4 <5`; 1.20.4 fabric `>=4 <5` | Monumenta Cakedition, own 1.20.1 Fabric instance A |
| 47 | Simple Voice Chat (`voicechat`) | 1.20.1 fabric/forge `*` | own 1.20.1 Fabric instance A, own 1.20.1 Forge instance A |
| 49 | Chat Heads (`chat_heads`) | 1.20.1 fabric/forge `>=0.13 <1` | own 1.20.1 Fabric instance A, own 1.20.1 Forge instance A |
| 52 | 3D Skin Layers (`skinlayers3d`) | 1.20.1 fabric/forge `>=1.9 <2`; 1.21.1 fabric `>=1.7 <2`; 1.21.11 fabric `>=1.11 <2` | Wynncraft Plus, own 1.20.1 Fabric instance A, own 1.20.1 Forge instances A and C, own 1.21.1 Fabric instance A |
| 54 | Sound Physics Remastered (`sound_physics_remastered`) | 1.20.1 fabric `*`; 1.21.1 neoforge `*` | All the Mods 10: To the Sky, own 1.20.1 Fabric instance A |
| 81 | Distant Horizons (`distanthorizons`) | 1.21.1 fabric `>=2.2 <2.3`; 1.21.11 fabric `>=3.3 <3.4` | Wynncraft Plus, own 1.21.1 Fabric instance B |
| 98 | Falling Leaves (`fallingleaves`) | 1.20.1 forge `>=2 <3` (fallingleaves-client.toml); 1.21.11 fabric `>=2 <3` (fallingleaves2.json) | Wynncraft Plus, own 1.20.1 Forge instance B |

## Left out (ranked above Falling Leaves)

| Rank | Mod | Why |
|---|---|---|
| 1, 6, 15, 17, 20, 26, 30, 32, 35, 60 | FerriteCore, Lithium, ModernFix, C2ME, Indium, BadOptimizations, Very Many Players, Krypton, Debugify, MixinTrace | No player settings: performance or mixin switches with nothing to carry between instances |
| 9 | Reese's Sodium Options | No instance had its file (it writes one only after a change); next round with a throwaway run |
| 16 | Dynamic FPS | Writes only changed values: every file seen was `{}`; next round with a throwaway run that changes them |
| 19, 34 | Text Placeholder API, Fzzy Config | Libraries |
| 21 | Language Reload | Its only setting is a list of fallback languages |
| 23, 27, 28, 29, 48 | OptiGUI, Model Gap Fix, Cubes Without Borders, Polytone, Animatica | No or almost no options |
| 36 | Puzzle | Mostly a settings screen for other mods; its few own switches next round |
| 37 | More Chat History | A single number; next round |
| 39, 51 | Sodium Shadowy Path Blocks, Nuit | No instance had them (no sample) |
| 40 | Ixeris | Performance internals |
| 41 | FancyMenu | Menu layouts (state, not settings) |
| 42 | Fabrishot | Screenshot folder and format: a path |
| 46, 57 | FastQuit, Visuality | A few switches each; next round |
| 50 | e4mc | Networking (LAN to the internet), not a preference |
| 55 | Controlling | No settings of its own worth sharing |
| 56 | Packet Fixer | Network size limits; a server-compat setting, not a preference |
| 58 | YOSBR | No settings |
| 59 | Crash Assistant | Not mapped (its licence forbids studying it) |
| 66 | BetterF3 | CakeConfighub bundles a 1.20.4 map; the rest of its file is module lists |
| 73 | Controlify | Per-controller state keyed by controller ids |
| 87 | EMI | Mapped 2026-12-10 after this round: `css` file type in CakeConfighub 0.2.0, `maps/1.20.1/forge/emi.json5`; see [`recipe-viewers.md`](recipe-viewers.md) |
| 94 | ShulkerBoxTooltip | CakeConfighub bundles a 1.20.4 map; other versions next round |

Mods ranked 62-98 not named above weren't reviewed one by one: the 30 were full.

## Still open (next round)

- First-wave gaps with no sample anywhere: Mouse Tweaks 26.1.2, Sodium 0.7, Zoomify 2.12-2.13, JEI 19.0-19.24, Sodium
  Extra 0.6.
- Only one Minecraft version sampled: Simple Voice Chat, Chat Heads (1.20.1). Ids are checked only across loaders and
  mod versions there.
- 26.1.2 has one map here (Jade): the maintainer's only 26.1.2 instance had just Continuity of the 22, and its
  version string was unresolved (`${version}`), so that sample was dropped. 26.1.2 samples need throwaway installs.
- Round 2 (2026-12-09, more versions from the maintainer's other instances): every instance on a target version was
  checked. Still no file anywhere for: 1.20.4 NeoForge and 26.1.2 Fabric (no instances); 1.21.1 Fabric for most of the
  22 (one modpack has the jars but never wrote their files); 26.1.2 for all but Jade (the one modpack's jars have
  hashed names, so their versions can't be told); Simple Voice Chat and Chat Heads beyond 1.20.1; Reese's Sodium
  Options and Dynamic FPS (no written files). Skipped: Entity Model Features 1.0 (1.20.1; its six keys are debug or
  compatibility switches that meet no other version), an ImmediatelyFast 1.2 file in a 1.20.1 instance (its jar is a
  1.20.4 build), and files left behind by removed mods (no jar, so no version).
- `singleIds` still lists the four CIT Resewn 1.1 ids; a second 1.1 sample (1.1.5) now gives them too, so those entries
  can go at the next rules review.
