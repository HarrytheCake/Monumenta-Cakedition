# CakeProbe: hand-over (2026-12-08, first agent; stopped early because the usage limit was close)

The brief (the author's 23 grilling answers) is in the main session's CakeProbe task. `docs/cakeprobe-design.md` is NOT
written yet (see "Left"). **Licence: Apache-2.0** (the author changed it from MIT on 2026-12-08 mid-task): `LICENSE` =
copy of `cakesound/LICENSE`, `NOTICE` written; `fabric.mod.json` must say `"license": "Apache-2.0"`.

## State

- **Committed:** only the `.gitignore` whitelist line `!/cakeprobe/`, this file, `LICENSE`, `NOTICE`.
- **On disk, uncommitted, never compiled:** the kit (`apply_kit.py cakeprobe 1.20.4` ran: `settings.gradle`,
  `build.gradle`, `buildSrc/`, wrapper, `1.20.4/version.properties`, `core/build.gradle`, `1.20.4/{common,fabric}/build.gradle`),
  `gradle.properties` (mod_id cakeprobe, 0.1.0), `.gitignore`/`.gitattributes` (copied from cakesound), placeholder
  `core/src/main/resources/assets/cakeprobe/icon.png` (**CakeSound's icon, replace it**), and three core classes:
  - `core/.../nbt/Nbt.java`: plain-Java NBT tree (sealed: Compound, ListOf, Str, Num with Minecraft's suffix text, Arr B/I/L).
  - `core/.../nbt/Snbt.java`: writer = Minecraft 1.20.4 `StringTagVisitor` exactly (keys sorted, checked with javap;
    `quoteAndEscape`; `[B;1B]`, `[I;1]`, `[L;1L]`) + parser like `TagParser` (suffix typing, true/false → byte).
    Java 17 (core's release): no switch patterns, instanceof chains only.
  - `core/.../Redactor.java`: own name (case ignored) + tab-list names (exact case) → `<player>` in every string;
    `SkullOwner` string / `SkullOwner.Name`, `author` and other `NAME_KEYS` → `<player>`; int arrays of 4 → `<uuid>`
    (except `Colors`/`FadeColors`), `*UUIDMost/Least` → `<uuid>`, dashed + 32-hex UUID strings → `<uuid>`; skin texture
    `Value` (base64 JSON) decoded, redacted (+ `profileName`), re-encoded; `Signature` → `<signature>`.
- Build: not run. Tests: none written. Self-tests: none. Jar: **not** in the test instance.
- Dev-client lock `F:/cake-worktrees/.devclient.lock`: **not held** (never taken).
- Nothing in `tools/push_all.py`, CLAUDE.md table, ROADMAP, ADR, glossary, AGENTS.md, README yet.

## Left, in order

1. **Core** (package `io.github.harrythecake.cakeprobe`, plain Java, Gson is compile-only there; use
   `new GsonBuilder().disableHtmlEscaping()` everywhere or `<player>` becomes `\u003cplayer\u003e`):
   `Kind` (ITEM/PARTICLE/MOB/BLOCK → `items.jsonl`, `particles.jsonl`, …), `Source` (hand, hovered, inventory, container,
   ground, frame, equipment, chat), `ItemProbe` (hash = SHA-256 of `Snbt.write` of the redacted item **without `Count`**,
   first 32 hex; summary = id, count, display Name/Lore as `{json, plain}`, CustomModelData, `monumenta` when a
   `Monumenta` compound exists: tier/region/location + `Stock.Enchantments`, `Stock.Attributes`,
   `PlayerModified.Infusions`, `plain.display` name/lore, other top keys copied; tolerant, unknown stays in raw),
   `TextJson.plain` (JSON text → plain: text, translate/fallback, keybind, extra), `NbtJson` (tree → JSON),
   `Capture` + line JSON in this order: format, kind, hash, source, firstSeen, lastSeen, seen, summary, context, raw;
   `CaptureStore` (per `<game>/cakeprobe/<server>/`; jsonl lines written once at first sight; `index.json` holds
   per-hash `[seen, first, last]` + per-kind totals, rewritten when dirty at most every 30 s and on stop/leave/exit;
   **compaction** on record stop / leave / exit rewrites the jsonl with current seen/lastSeen; load = read jsonl,
   overlay index counts; synchronized, a `writeLock` for file work), `BackgroundWriter` (one daemon thread
   "CakeProbe writer", flush every `flushSeconds` = 3), `RateLimit` (sliding 60 s window, > 2000 new items → pause
   recording + chat line), `ProbeConfig` (`config/cakeprobe/config.json`: rateLimitPerMinute, flushSeconds, record
   switches per source), `ServerKeys` (copy of CakeMap's `WorldKeys.server/singleplayer/safe`: `monumenta`,
   `mp_<host>`, `sp_<world>`), `CommandHelp`, `platform/Platform` + `Services` (copy CakeSound's).
2. **Common 1.20.4**: `CakeProbe` (state; capture pipeline on the client thread: pre-check cache
   `(item id, CompoundTag)` → hash so a known stack only bumps its count; else `stack.save(new CompoundTag())` →
   `NbtConvert` → redact → hash → if new: summary + `ModelInfo` + context → store), `ModelInfo`
   (`ItemRenderer.getModel(stack, level, entity, 0)` vs `getItemModelShaper().getItemModel(stack)` → `override`;
   quads of null + 6 directions with `RandomSource.create(42)` → `sprite.contents().name()`; particle icon;
   `isCustomRenderer`; model id by reverse lookup of `ModelManager.bakedRegistry` (accessor; rebuild when the map
   instance changes), `Recorder` (hooks, first line `if (!recording) return`), context (server key, shard from UMM
   `Locations.getShortShard()` by reflection like `caketext/.../UmmModule.java`, else the dimension path; dimension,
   container title redacted, entity type + slot for equipment, time), `StatusScreen`, `HelpLines`, `ConfigReload`.
   Mixins (names checked with javap on 1.20.4): `ClientPacketListener` `handleContainerContent`,
   `handleContainerSetSlot`, `handleSetEntityData` (ItemEntity → ground, ItemFrame → frame), `handleSetEquipment`,
   all `@At("RETURN")` (they throw on the netty thread first, so RETURN only runs on the client thread);
   `AbstractContainerScreen.hoveredSlot` accessor (getter + setter for the self-test). Remember the last container's
   items (copied on its content packet, updated by set-slot) so `/cakeprobe item container` works from chat.
3. **Fabric**: entry (keys unbound: `key.cakeprobe.capture` "Capture hovered item" = hovered slot in a container
   screen, Shift = whole open container; outside screens = main hand, Shift = whole inventory;
   `key.cakeprobe.record` start/stop; in screens through `ScreenKeyboardEvents.afterKeyPress`), commands
   (bare = status screen via `mc.tell`; `item hand|inventory|container`, `record start|stop|status`, `open`,
   `reload`, `help`), chat via `ClientReceiveMessageEvents.GAME/CHAT` → walk `Component.visit` styles for
   `SHOW_ITEM`, JOIN/DISCONNECT/CLIENT_STOPPING (stop recording, flush, compact), `FabricPlatform`, `ModMenuEntry`,
   `CommandSelfTest` (copy CakeSound's), `SelfTest` (`-Dcakeprobe.selftest=world`, plan below). `fabric.mod.json`
   like CakeSound's (client, fabric-api, license Apache-2.0, `cakeconfighub:reload`). Lang en_us/zh_cn/zh_tw.
4. **Tests** (made-up data only; write UUIDs in UPPER case or split, the push_all personal-data scan matches
   lowercase dashed UUIDs): SNBT round trip, redaction (names, int-array + string UUIDs, skull owner incl. texture
   value, book author, own name any case), hash stable + Count ignored, store dedup/counts/compaction/reload, Monumenta
   extraction, line shape, rate limit, `CommandHelpTest`, `LangTest`.
5. **Self-test plan** (`smoke.py cakeprobe 1.20.4 fabric --world=docs/multiloader/smoke-world
   "--jvm=-Dcakeprobe.selftest=world" "--done=cakeprobe self-test done"`, take the lock dir first): platform at y 200,
   give made-up items (sword with lore "Forged for <own name>", CustomModelData 4242, a made-up `Monumenta` compound;
   player head with SkullOwner Name/Id/texture value; written book with author; paper with an upper-case UUID in lore),
   capture hand + inventory, chest with items → open with `gameMode.useItemOn` → container + hovered capture,
   `item container` from memory, frame times recording off vs on (120 frames each, HudRenderCallback), check the
   "items converted" counter doesn't move while idle (= no per-frame work), record + summon item / zombie with gear /
   armor stand / item frame / `tellraw` with a show_item hover, stop, then check the files (own name absent, `<player>`
   and `<uuid>` present, textures + CustomModelData + monumenta tier in the sword's line, every source present,
   index counts = lines). Then `=commands`.
6. CI `.github/workflows/build.yml` = CakeSound's **without the release job**; `tools/push_all.py` TARGETS entry for
   CakeProbe **commented out** (like CakeDisplay's); README (short, public), AGENTS.md (full + "how to try it on
   Monumenta"), GLOSSARY.md (subject, source, capture, recording, redaction, resolved model, kind).
7. Local docs: `docs/cakeprobe-design.md` (Q1–Q23 short), one ADR `docs/adr/0021-…` (0020 is the newest; check
   first): "Dev tools capture only locally, redacted, and captured server data is published only with the server's
   recorded OK"; CLAUDE.md table row (Apache-2.0, dev-only, 0.1.0 local, not in the pack, repo not created) + Next
   session bullet; ROADMAP "Under the hood" entry. Re-read those files right before editing, small exact edits only.
8. Jar `cakeprobe-fabric-1.20.4-0.1.0.jar` into the test instance's mods (game closed).

## Decisions made here (not in the brief)

- Item identity ignores the stack count; the first capture's count is kept in `summary.count`, sightings in `seen`.
- Only the first sighting's context is stored (later sightings bump seen/lastSeen).
- 4-int arrays are treated as UUIDs everywhere except firework colours (privacy first; attribute-modifier UUIDs
  become `<uuid>` too).
- Name keys list and the case rule (own name any case, others exact case, as CakeText's `PlayerNames`).
- The model goes in `summary.model` (kind-specific part of the line).

## Open questions for the author

- None blocking. Worth confirming later: is redacting every 4-int array OK (loses attribute UUIDs)?
