# CakeProbe glossary

Design: `docs/cakeprobe-design.md` (local). Decision: ADR 0024 (dev tools capture only locally, redacted).

- **Subject**: one thing CakeProbe captures, identified by the hash of its redacted data: an item now; a particle, mob or block later. Two stacks that differ only in count are one subject. _Avoid_: entry, record.
- **Kind**: what a subject is (`item`, `particle`, `mob`, `block`); one capturer and one `<kind>s.jsonl` file per kind. Only items have a capturer in v1.
- **Capture** (采集): the first sighting of a subject, written once as a line (format, kind, hash, source, firstSeen, lastSeen, seen, summary, context, raw). Later sightings only raise `seen` / `lastSeen`. _Avoid_: dump, snapshot (CakeSnapshot's word).
- **Sighting**: one time a subject was seen (a press or a packet); counted in `seen`.
- **Source**: where a capture came from: `hand`, `hovered`, `inventory`, `container` (presses), and while recording `inventory`, `container`, `ground`, `frame`, `equipment`, `chat`.
- **Press**: a capture the player asked for (key or `/cakeprobe item …`); works with recording off.
- **Recording** (记录): the mode that captures every new item the game receives, read only when item data arrives (packet handlers, chat), never per frame. Off until started; paused by the rate limit.
- **Rate limit**: more than `rateLimitPerMinute` (2000) new captures within a minute pauses recording, with a chat line.
- **Redaction** (脱敏): player names → `<player>`, UUIDs → `<uuid>`, skin signatures → `<signature>`, done before hashing and writing. _Avoid_: anonymisation (it isn't: item content stays).
- **Raw**: the redacted subject as canonical SNBT (Minecraft 1.20.4's own writing: keys sorted).
- **Summary**: the readable part of a line (id, count, name/lore as `{json, plain}`, CustomModelData, `monumenta`, `model`).
- **Resolved model**: the baked model vanilla's item renderer picks for the stack (after overrides and resource-pack mods such as CIT Resewn), with its sprite ids and particle sprite.
- **Context**: where and when the first sighting happened: server key, shard, dimension, container title (redacted), entity type and slot for gear, time.
- **Compaction**: rewriting the jsonl files so each line's `seen` / `lastSeen` are current (record stop, leaving, quitting).
- **Server key**: the folder name per server, the same as CakeMap's (`monumenta`, `mp_<host>`, `sp_<world folder>`).
