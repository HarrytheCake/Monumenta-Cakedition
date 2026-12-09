# Round 3: Minecraft 1.20.1 (Fabric + Forge), 2026-12-10

Only the instances on the maintainer's PC (read-only copies; no game launched this round). Sample sources: public
modpacks by name; the maintainer's other instances as in `top30.md` ("own 1.20.1 Fabric instance A", "own 1.20.1 Forge
instance A/B/C"), plus "own 1.20.1 NeoForge instance" (NeoForge 1.20.1 runs Forge jars, so its samples count as
`forge`). Versions come from the jar file names only.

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

Create's map follows the 1.21.1 one: the recipe-viewer search sync is left out, the train map colour theme is in with
the values seen there.
