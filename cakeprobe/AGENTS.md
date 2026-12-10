# CakeProbe: agent reference

Dev-only client mod (`cakeprobe`, package `io.github.harrythecake.cakeprobe`), **Apache-2.0** (`LICENSE` + `NOTICE`). Built 2026-12-08/09 from the grilling in `../docs/cakeprobe-design.md` (Q1–Q23, local) and ADR 0024 (`../docs/adr/0024-dev-tools-capture-locally-redacted.md`, local). Terms: [`GLOSSARY.md`](GLOSSARY.md). Cake multiloader kit layout, **only Fabric 1.20.4** (`core/` + `1.20.4/common` + `1.20.4/fabric`). **Never in the Cakedition pack, no releases** (CI builds + tests only). Never sends a command, chat line or packet; never uploads.

## What it does

- **Presses** (work with recording off): key `key.cakeprobe.capture` (unbound) = in a container screen the hovered slot (`AbstractContainerScreenAccessor.hoveredSlot`), with Shift the screen's own slots (non-`Inventory` slots; the player's inventory screen = whole inventory); outside screens the main hand, with Shift the whole inventory (41 slots). In screens the keys come through Fabric's `ScreenKeyboardEvents.afterKeyPress` (registered in `ScreenEvents.AFTER_INIT` for `AbstractContainerScreen`). Commands `/cakeprobe item hand|inventory|container`: `container` with no container screen open uses the **container memory** (the last container's non-player slots, copied on its content packet, updated by set-slot packets; kept while not recording; cleared on leave). One chat line per press: "N captured, M new → items.jsonl" (click = `OPEN_FILE`; the press also queues a flush so the file exists).
- **Recording** (`key.cakeprobe.record` / `record start|stop|status`): `common/mixin/ClientPacketListenerMixin` at `RETURN` of `handleContainerContent`, `handleContainerSetSlot`, `handleSetEntityData`, `handleSetEquipment` (each handler throws on the netty thread first, so RETURN runs only on the client thread after vanilla applied the packet) → `Recorder`, whose first line returns while recording is off. Sources: container packets → `container` (non-player slots) / `inventory` (player slots, container 0, -1 cursor, -2); entity data with an `ItemStack` value → `ground` (`ItemEntity`) / `frame` (`ItemFrame`); equipment → `equipment` (entity type + slot); chat (`ClientReceiveMessageEvents.GAME` + `CHAT`) → every `SHOW_ITEM` hover found by `Component.visit` → `chat`. Per-source switches in config. **Rate limit** (`core/RateLimit`, sliding 60 s): more than `rateLimitPerMinute` (2000) new recorded captures → recording off + red chat line.
- **Pipeline** (`common/CakeProbe.capture`, client thread): cache `(item id, CompoundTag)` → hash (LRU 4096; the key holds a copy of the tag) so a known stack only bumps its count; else `stack.save` → `NbtConvert` (Minecraft tags → core `Nbt`, numbers keep Minecraft's text) → `Redactor` → `ItemProbe.hash` (SHA-256 of `Snbt.write` without `Count`, first 32 hex); a new hash gets `ItemProbe.summary` + `ModelInfo` + context and is offered to the store. `converted` counts full reads (the self-test checks it stays still while idle).
- **Redaction** (`core/Redactor`): own name (`mc.getUser().getName()`, case ignored) + tab-list and world player names (exact case) → `<player>` in every string; `SkullOwner` string/`Name`, `author` and other `NAME_KEYS` → `<player>` even for unknown names; int arrays of 4 → `<uuid>` (except `Colors`/`FadeColors` and an item's `AttributeModifiers[].UUID`, kept: modifier ids, no personal data; author 2026-12-09), `*UUIDMost/Least` → `<uuid>`, dashed and 32-hex UUID strings → `<uuid>`; skin texture `Value` decoded, redacted (+ `profileName`), re-encoded (URL kept); `Signature` → `<signature>`. Rebuilt only when the names change; a rebuild clears the hash cache.
- **Resolved model** (`common/ModelInfo`): `ItemRenderer.getModel(stack, level, player, 0)` vs `getItemModelShaper().getItemModel(stack)` → `override`; `model`/`baseModel` ids by reverse lookup of `ModelManager.bakedRegistry` (`ModelManagerAccessor`; identity map rebuilt when the map instance changes; null for models not in the registry, e.g. override or CIT models); `sprites` = quad sprites of all faces (`RandomSource.create(42)`), `particle`, `customRenderer`. No CIT Resewn code or API.
- **Context**: `server` (key), `shard` (UMM's `Locations.getShortShard()` by reflection in `Umm`, else the dimension path), `dimension`, `container` (title, redacted), `entity`, `slot`, `time`. Only the first sighting's context is kept.
- **Store** (`core/CaptureStore`, one per server key, opened on join, closed + compacted on leave): `<game>/cakeseries/cakeprobe/<server>/items.jsonl` (+ later `particles|mobs|blocks.jsonl`) and `index.json` (`kinds.<kind>.captures|sightings`, `seen.<kind>.<hash> = [seen, firstMillis, lastMillis]`). New lines appended by `flush` (the `BackgroundWriter` daemon "CakeProbe writer", every `flushSeconds` = 3); the index rewritten when dirty, at most every 30 s unless forced; **compaction** (record stop, leave, quit) rewrites stale lines' `seen`/`lastSeen` through a `.tmp` + atomic move. `load` reads lines, then lays the index's newer counts over them. Lock order: `writeLock` then the store's monitor.
- **Line** (`core/Capture`, Gson without HTML escaping everywhere, `core/Json`): `format` (1), `kind`, `hash`, `source`, `firstSeen`, `lastSeen` (ISO-8601 UTC), `seen`, `summary` (id, count, `name`/`lore` as `{json, plain}`, `customModelData`, `monumenta` {tier, region, location, enchantments, attributes, infusions, plainName, plainLore, stockOther, other}, `model`), `context`, `raw` (redacted SNBT).
- **Screen** (`common/StatusScreen`, bare `/cakeprobe`, Mod Menu): server, recording on/off, captures + sightings per kind, items read this session; Start/Stop recording, Open folder, Done.
- **Commands** (ADR 0015): bare, `item hand|inventory|container`, `record start|stop|status`, `open` (opens the folder in Explorer), `reload`, `help` (core `CommandHelp`, common `HelpLines`).
- **Files:** `config/cakeprobe/config.json` (`rateLimitPerMinute` 2000 (0 = none), `flushSeconds` 3, `record.{inventory,container,ground,frame,equipment,chat}` all true; written with defaults when missing, bad values fixed), `<game>/cakeseries/cakeprobe/<server>/`. `cakeconfighub:reload` → `ConfigReload` (no config map: dev tool).
- Lang en_us / zh_cn / zh_tw with the same keys (`LangTest`).

## Files

```
core/            plain Java: nbt/Nbt + nbt/Snbt, Redactor, ItemProbe, TextJson, NbtJson, Capture, CaptureStore,
                 BackgroundWriter, RateLimit, ProbeConfig, ServerKeys, Kind, Source, Json, CommandHelp, platform/;
                 resources = lang, icon; 8 test classes (31 tests)
1.20.4/common/   CakeProbe (state + pipeline + presses), Recorder, NbtConvert, ModelInfo, Umm, StatusScreen,
                 HelpLines, ConfigReload; mixins ClientPacketListenerMixin, AbstractContainerScreenAccessor,
                 ModelManagerAccessor
1.20.4/fabric/   CakeProbeFabric (keys, screen keys, chat, join/leave/stop, commands), FabricPlatform, ModMenuEntry,
                 SelfTest (=world), CommandSelfTest (=commands); fabric.mod.json
```

## Build and test

- `JAVA_HOME="C:/Program Files/Java/jdk-25.0.4" ./gradlew build` → `build/libs/cakeprobe-fabric-1.20.4-<v>.jar` (+ `cakeprobe-<v>.jar`). 31 unit tests (SNBT, redaction, item hash/summary/Monumenta, store dedup/compaction/reload/index, line shape, rate limit, config, server keys, help, lang). Test data is made up; test UUIDs are written in upper case (the push scan looks for lower-case dashed ones).
- World self-test (take `F:/cake-worktrees/.devclient.lock` first; fresh `1.20.4/fabric/run/`): `python tools/multiloader/smoke.py cakeprobe 1.20.4 fabric --world=docs/multiloader/smoke-world "--jvm=-Dcakeprobe.selftest=world" "--done=cakeprobe self-test done"`; full PASS/FAIL lines in `1.20.4/fabric/run/logs/latest.log`. Platform at y 200, made-up items, nothing read while off, hand/inventory, chest opened with `gameMode.useItemOn` → hovered + container + memory, frame times off vs on + no reads while idle, recording catches give/ground/frame/zombie/armor stand/tellraw show_item, files checked (no own name / owner / author / UUID; `<player>`, `<uuid>`; sword line; every source; index = lines). **PASS 2026-12-09: 36/36** (frame time off 9.33 ms, on 8.93 ms).
- Command self-test: `-Dcakeprobe.selftest=commands`, `--done=cakeprobe command self-test done`: root registered, help translated + 11 lines, reload / record status|start|stop / item hand|inventory|container answer, bare opens the screen (`open` left out: Explorer). **PASS 2026-12-09: 11/11.**

## How to try it on Monumenta

1. Build, put `cakeprobe-fabric-1.20.4-<v>.jar` in the test instance's `mods/` (game closed). Bind the two keys under Controls → CakeProbe.
2. Join Monumenta. Hover an item in a chest or your inventory and press the capture key (Shift = the whole container); or `/cakeprobe item hand`. The chat line links `items.jsonl`.
3. `/cakeprobe record start`, play a while (open containers, look at item frames, see other players' gear, item links in chat), `/cakeprobe record stop`. `/cakeprobe` shows the counts; `/cakeprobe open` opens `cakeprobe/monumenta/`.
4. Check a few lines: `summary.monumenta` should hold tier/region/location and stats; `summary.model.sprites` the textures the pack's CIT picks. Anything Monumenta-specific not pulled out is still in `raw`.
5. **Never publish what you captured** (repo, wiki, jar, guide) until Monumenta's OK for it is recorded (ADR 0024, CLAUDE.md Rules).

## Status

- 0.1.0 built 2026-12-09 (first agent 2026-12-08: NBT/SNBT/Redactor; second agent: the rest). Self-tests PASS; **needs the author's look on Monumenta** (UMM shard, real Monumenta tags, CIT sprites, recording load in a busy place).
- Repo `HarrytheCake/CakeProbe` not created yet: the `push_all` entry is commented out; CI (`.github/workflows/build.yml`) builds and tests, keeps the jars as a 30-day artifact, never releases.
- Later (design Q4, Q17, Q18): particle / mob / block capturers (each its own short grilling), a viewer, icon PNGs.
