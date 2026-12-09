# CakeProbe: progress

Full reference: [`AGENTS.md`](AGENTS.md). Design: `docs/cakeprobe-design.md` (Q1–Q23, local). Decision: ADR 0024
(`docs/adr/0024-dev-tools-capture-locally-redacted.md`, local). **Licence: Apache-2.0.**

## State (2026-12-09, second agent)

- **0.1.0 built, Fabric 1.20.4 only.** Commits on `main` (nothing pushed): `eb21439` (whitelist, LICENSE, NOTICE,
  first hand-over), `22facd4` (kit + core + 31 unit tests), `23570ff` (common + Fabric + self-tests), then the docs
  commit (README, AGENTS.md, GLOSSARY.md, CI, commented `push_all` entry, this file).
- **Unit tests: 31 PASS** (8 classes: SNBT, redaction, item hash/summary/Monumenta, capture store, line + config +
  server keys, rate limit, command help, lang).
- **World self-test PASS 2026-12-09: 36/36** (`-Dcakeprobe.selftest=world`; frame time recording off 9.33 ms vs on
  8.93 ms, 0 reads while idle; 15 lines, all 8 sources). **Command self-test PASS: 11/11.**
- Icon: an original 16×16 pixel drawing (cake slice + magnifier) scaled to 64×64, made with PIL (replaces CakeSound's
  placeholder).
- **Jar in the test instance** (`Monumenta Cakedition 2.0.0Test/.minecraft/mods/cakeprobe-fabric-1.20.4-0.1.0.jar`,
  copied 2026-12-09 with the game closed; new mod, nothing replaced). Keys unbound.
- CI `.github/workflows/build.yml`: build + test + 30-day artifact, **no release job**. `tools/push_all.py`: CakeProbe
  entry **commented out** until the author creates `HarrytheCake/CakeProbe` (+ GitLab copy) and the remotes exist.
- Local docs written: ADR 0024, `docs/cakeprobe-design.md` status line. **Left for the main session:** CLAUDE.md table
  row (Apache-2.0, dev-only, 0.1.0 local, never in the pack, repo not created) + Next-session bullet, ROADMAP "Under
  the hood" entry (not edited here: other agents work on those files).
- Dev-client lock: taken and **released** (2026-12-09).

## Next

1. The author's look on Monumenta (AGENTS.md "How to try it on Monumenta"): UMM shard in `context.shard`, real
   Monumenta tags in `summary.monumenta` (the extraction is tolerant; adjust key names if Monumenta's differ), CIT
   sprites in `summary.model`, recording load in a busy place (rate limit 2000/min).
2. The author creates `HarrytheCake/CakeProbe`; then add remotes, uncomment the `push_all` entry, first push.
3. Later (design Q4, Q17, Q18): particle / mob / block capturers (each its own grilling), a viewer, icon PNGs.

## Decisions made while building (not in the brief)

- Item identity ignores the stack count; the first capture's count is kept in `summary.count`, sightings in `seen`.
- Only the first sighting's source and context are stored (later sightings bump `seen` / `lastSeen`).
- 4-int arrays are UUIDs everywhere except firework colours (privacy first).
- Own name any case, other names exact case (as CakeText's `PlayerNames`); names must look like Minecraft names
  (3–16 of `A-Za-z0-9_`).
- `summary.model` holds the resolved model; `model`/`baseModel` only when the baked model is in
  `ModelManager.bakedRegistry` (override and CIT models usually aren't: their sprites still show).
- Press captures aren't rate-limited; only recording is.
- The container memory (for `item container` from chat) is kept while not recording: a copy of the container's stacks
  when its contents arrive (no reads, no hashing).
- Times in lines are ISO-8601 UTC; the index stores epoch millis.
- No CakeConfighub config map (dev tool); the `cakeconfighub:reload` hook is there.
- ADR number 0024 (0021–0023 were taken by CakeConfighub-Maps and CakeCloud).

## Questions for the author

1. Redacting every 4-int array as `<uuid>` also blanks attribute-modifier UUIDs (they carry no personal data but are
   lost from `raw`). Kept that way (safer). OK, or keep `AttributeModifiers[].UUID`?
2. Player names that are neither in the tab list nor in the world at capture time stay in free text (lore, titles)
   unless they sit in a known name field (`author`, `SkullOwner`, …). Fine for a dev tool, or add a list of extra
   names to redact in the config?
