# AGENTS.md: guide for coding agents

You are adding or fixing **CakeConfighub config maps** in a data-only repo. Every map you write decides which file
CakeConfighub writes on players' PCs and which keys it changes. Be exact; when unsure whether a key is safe or what it
means, leave it out and say so in the PR.

Licence: CC0-1.0 for everything. Don't copy text from a mod's source beyond key names and enum values.

## Hard rules (the validator enforces them; don't work around them)

- `file` = plain relative path under `config/`, extension `.json .json5 .toml .properties .cfg .ini .txt .conf .css`, no `..`.
  Never `options.txt`, `servers.dat`, `saves/`, `resourcepacks/`, `shaderpacks/`, `mods/`, `.jar .dat .nbt`.
- No `type: "string"` / `"text"`. Text values → `type: "enum"` + `values` of plain words (`[A-Za-z0-9_.+-]{1,64}`).
  A setting that is really free text is **not mapped**.
- Never map a key holding: URL/link, chat or teleport command/format, file/folder path, server address/host/IP/port,
  player name/nickname/UUID, account/token/password, chat-link prompt, resource-pack/shader-pack list or name,
  audio/input device name, free display text (reload text, custom messages). `deniedKeyWords` in
  `tools/validator/rules.json5` catches most by name. A plain bool/number that trips it → add
  `{ id: "<ns>:<id>", why: "<what it is>" }` to `allowedKeys`; never add a key that really holds such a value.
- Nothing personal in maps or samples: paths, Windows/Unix user names, player names, UUIDs, server addresses, e-mails,
  URLs, `.zip` pack names, shader-pack names. Placeholders are no better: delete the line.
- **Preferences only.** No `<mod>-common.*` / `<mod>-server.*` file, nothing in `serverconfig/` / `defaultconfigs/`
  (unless `allowedFiles` lists it); a file on `gameplayFiles` (Mekanism's balance files...) needs map-level
  `gameplay: true`; a gameplay value in a preference file gets `gameplay: true` or is left out.
- **Namespace = the mod's id**: `shareAs: "<modid>"` unless the map id already is the mod id; one mod gives one
  namespace in every version's and loader's map (the validator checks both). The one exception: a **cross-mod id**
  (below, "Cross-mod ids"), only in a member mod's map.
- **Licences:** find keys only in config files and the mod's settings screen; never decompile, open or search a mod's
  jar. Copy no text the mod's author wrote (labels, tooltips, translation strings, comments). An all-rights-reserved or
  custom-licence mod's sample comes from an instance, never from its published default config.
- `hub: false` on every map you write. Say in the PR if you think a mod belongs on the hub page; a maintainer decides.
- Don't reuse a map id CakeConfighub bundles for the same Minecraft version (validator: "already bundles"). Use
  `<modid>-shared` + `shareAs: "<modid>"`.
- Don't edit `tools/validator/rules.json5`, the schema or the workflow except to add an `allowedKeys` / `singleIds`
  entry with a reason, unless the task says so.

## Layout

```
maps/<mc>/<part>/<id>.json5
samples/<mc>-<loader>-<modid>-<version>/_sample.json5
samples/<mc>-<loader>-<modid>-<version>/config/<path of the mod's file>
```

- `<mc>`: `1.20.1` (fabric, forge), `1.20.4` (fabric, neoforge), `1.21.1` (fabric, neoforge), `1.21.11` (fabric),
  `26.1.2` (fabric, neoforge). `targets` in `rules.json5` is the source of truth.
- `<part>`: `common` when every loader of that version uses the same file and keys; else the loader (`fabric`, `forge`,
  `neoforge`). A loader part's maps are added to `common`'s for that loader (CakeConfighub's jar for a loader merges
  common + loader resources). Example: Falling Leaves 1.20.1 is `forge/` (TOML) because Fabric's file is JSON.
- `<id>` = map id = file name without `.json5`, `[a-z0-9_.-]+`. Usually the mod id. Extra maps for other file layouts
  of the same mod: `<modid>-legacy` (older layout), `<modid>-<ver>` (e.g. `jei-152`), all with `shareAs: "<modid>"`.

## Map format reference (format 1)

```json5
// What the file is, which versions, what is not shared and why. "Samples: samples/<case>"
{
  format: 1,
  mod: "modid",                 // or ["modid", "forkid"]: any loaded applies the map
  versions: ">=1.5 <1.6",       // mod version range, see below
  file: "config/modid.json",
  type: "json",                 // json | json5 | toml | options | properties | ini | css
  hub: false,
  title: "Mod Name",
  shareAs: "modid",             // optional: namespace of setting ids (default: map id)
  device: true,                 // optional: every option device-only unless it says device: false
  options: [
    { key: "someSwitch", type: "bool" },
    { key: "render.distance", type: "int", min: 2, max: 32, device: true },
    { key: "mode", type: "enum", values: ["FAST", "FANCY"] },
    { key: "OldName", type: "bool", shareId: "newName" },
    { key: "style", type: "enum", values: ["replace_bugs", "icon"], rename: { replace_bugs: "replace" } },
    { key: "timerMs", type: "float", shareId: "timer_s", scale: 0.001 },
  ],
}
```

Top-level fields: `format` (1, required), `mod` (required), `versions` (required here), `file` (required), `type`
(required), `hub` (required here), `title`, `reload` (`auto` default, or `restart`), `share` (false = nothing shared),
`shareAs`, `group` (`vanilla` | `mods`), `device`, `keyAliases` (vanilla key bindings only; not for community maps),
and either `options` or `sections: [{ title, options }]`. Unknown fields are errors.

Option fields: `key` (required; a string, or a list of parts when a part contains a dot), `type` (required: `bool`,
`int`, `float`, `enum`, `colour`, `key`), `format` (key only, required there; see "Hotkeys" below), `min`, `max`,
`step`, `values` (enum: plain words, numbers, booleans, or `{ value, label }`), `default`, `label`, `colourAs`
(`string` = `"#RRGGBB"`, or `int`), `alpha`, and the sharing
fields `shareId`, `share` (false = never shared), `device`, `scale`, `offset`, `rename`, `invert` (bool only: this
file's switch means the opposite of the shared one; CakeConfighub 0.2.0+), `gameplay` (true = changes how the game
or a modpack plays, never shared; also map-level; CakeConfighub 0.2.0+).

**Preferences only.** A map is for a player's own preferences (look, controls, HUD, sounds). Never map a file that
holds gameplay or world settings: Forge/NeoForge's `<mod>-common.*` / `<mod>-server.*` (also with `_`), anything in
`serverconfig/` or `defaultconfigs/` (the validator refuses them unless `allowedFiles` in `rules.json5` lists the file
with a reason). A preference file that also has a gameplay value (an energy output, a recipe switch, a difficulty, a
drop rate) maps that option with `gameplay: true`, or leaves it out: one modpack's balance must never reach another
through a profile. The validator warns on keys that look like gameplay (`gameplayKeyWords`).

Keys per `type`:
- `json`, `json5`: dotted path through objects (`overlay.alpha`). A name with a dot in it: `key: ["plugins", "a.b"]`.
- `toml`: dotted path through tables (`light_sources.creeper` = `[light_sources]` → `creeper`).
- `options`: `key:value` lines (Xaero's old `.txt` files). Keys are flat.
- `properties`: `key=value` lines (also `key = value` `.cfg` files like Xaero's new profiles). Keys are flat.
- `ini`: `[section]` + `key=value`; the map key is `section.key`.
- `css` (EMI's `emi.css`, CakeConfighub 0.2.0+): `#section { key: value; }`; the map key is `section.key` (`ui.append-mod-id`).
  A quoted value is read without its quotes. A list value (`12, 100`) is never mapped.
In `options`/`properties`/`ini`/`css` every value is text: the map's `type` says how to read it (`true`, `12`, `0.5`).

**Versions:** space-separated conditions that must all hold: `>=v`, `>v`, `<=v`, `<v`, `=v`, bare `v` (exactly), or
`*`. `+build` is ignored (`2.15.2+1.20.4` = 2.15.2); `-x` marks a pre-release (lower than the release). Mods that
version as `<mc>-<x>` (No Chat Reports `1.20.1-v2.2.2`, Simple Voice Chat, Sound Physics Remastered, More Culling
0.24) get `versions: "*"` inside their Minecraft folder, with a comment saying why. Make ranges stop where the file
layout changes (`<25.3` / `>=25.3`) so two layouts never apply at once.

## Hotkeys (`type: "key"`, CakeConfighub 0.2.0+)

A hotkey a mod writes into **its own config file** is `type: "key"` with `format`. It is shared as Minecraft's key
name plus Ctrl/Shift/Alt, the same value vanilla key bindings use. Key bindings in `options.txt` (`key_key.*` lines:
JEI, AE2 and most mods) are shared by CakeConfighub already: never map them.

| `format` | The file holds | Example | Map `key` points at |
|---|---|---|---|
| `vanilla` | Minecraft's key name, no modifiers | `"key.keyboard.left.shift"` | the text |
| `malilib` | MaLiLib's list (MaLiLib, Litematica, Tweakeroo, their ports): GLFW key names, `BUTTON_1..8`, `""` = not bound | `"LEFT_CONTROL,M"` | the `keys` text (`Hotkeys.<name>.keys`, a toggle's `<name>.hotkey.keys`) |
| `rei` | REI's `{ keyCode, modifier }`; modifier bits Alt 1, Ctrl 2, Shift 4 (Cloth Config's `Modifier`) | `{ "keyCode": "key.keyboard.o", "modifier": 2 }` | the object (`basics.keyBindings.<name>`) |
| `emi` | EMI's text in `emi.css`: `ctrl`/`shift` words, then Minecraft's key name | `"ctrl shift key.mouse.left"` | `binds.<name>` |

- Use a format only where a **live sample** shows the mod writing that format. Another way of writing keys = a new
  format in CakeConfighub first (ask in an issue).
- Several keys held together (MaLiLib's `"M,A"`, `"RIGHT_CONTROL,G"`, `"LEFT_ALT,LEFT_CONTROL,S"`) are a **key list**:
  shared as CakeConfighub's `keys` value (2-8 keys in order) and written only in `malilib`. A list that is just
  `LEFT_CONTROL`/`LEFT_SHIFT`/`LEFT_ALT` (in that order) and one key is a key + modifiers instead and meets vanilla key
  bindings. The validator counts key-list sample values.
- A hotkey the shared value can't hold (MaLiLib text with spaces or a repeated key, more than 8 keys, a REI modifier
  bit above 4, EMI's Alt until a live file confirms it, an EMI action bound twice: the key written on two lines, i.e.
  two alternatives) stays each instance's own; the validator counts such sample values and accepts them.
  A sample value that isn't the format at all is an error.
- `default` (rarely needed) is Minecraft's key name with modifiers first: `"control+key.keyboard.g"`.
- Hotkeys that switch on automation (easy place, auto-anything) follow the same rule as their settings: not mapped.
- Not for `scale`/`offset`/`rename`/`invert`; `gameplay`, `device`, `share`, `shareId` work as for other options.

## Setting ids

`<shareAs or map id>:<shareId or key>`. Rules:
- Use the **newest layout's key** as the id. Older layouts give it via `shareId` (Xaero's old `minimap` →
  `display_minimap`; JEI 15.2's `advanced.GiveMode` → `cheating.giveMode`).
- When the first wave in CakeConfighub already names an id (Jade, JEI, Zoomify, Sodium...), use **its** ids.
- Same meaning, same unit, same type, or don't pair them. Units differ → `scale`/`offset` (shared = file × scale +
  offset; Xaero World Map's old ms timer uses `scale: 0.001` to meet the new seconds). Meaning inverted (`disableX` vs
  `enableX`) → pair them with `invert: true` on the opposite one (Falling Leaves' Forge `disableWind` → `windEnabled`).
- Enum values renamed between versions → `rename: { "<value in this file>": "<shared value>" }` in the older map.
- An id must appear in at least two samples of its namespace, else it's probably a typo. A setting only one mod
  version has goes into `singleIds` in `rules.json5` with a reason.

### Cross-mod ids

Mods that do the same job may share one neutral namespace for the settings and hotkeys that mean **exactly** the same
thing in each (CakeConfighub 0.2.0+, its `CrossMod` class; the validator reads the groups from there). The only group:
**`recipeviewer`** = EMI, REI (`roughlyenoughitems`), JEI, in that order of priority. A member's option gives such an id
with a full-id `shareId: "recipeviewer:<name>"`; no other mod's map may. Ids in use (see `data/recipe-viewers.md`):
`key.toggleOverlay`, `key.focusSearch`, `key.clearSearch`, `key.showRecipe`, `key.showUses`, `key.bookmark`,
`key.back`, `key.forward`, `key.copyRecipeId`, `ingredientList.maxColumns`, `ingredientList.maxRows`,
`tooltips.appendModName`. JEI's hotkeys are vanilla key bindings: CakeConfighub itself lists them under these ids.
- Same meaning, unit and type, or leave it in the mod's own namespace. Every member's option on an id needs the same
  type and the same device-only/gameplay choice (the validator checks); ranges may differ (a value outside one mod's
  range stays that instance's own).
- Never pair cheat, give or delete modes or hotkeys.
- Two members in one instance: the one first in the order leads; the others' copies stay the instance's own.
- A new group or member is a CakeConfighub change (a maintainer's), not a map change.

## Device-only and never shared

- **Device-only** (`device: true`, per option or map-level): anything that follows the PC's hardware: render/culling
  distances, LOD, batching, buffers, threads, cache sizes, update rates, GPU switches, audio gains/buffers. Speed mods
  (Sodium, ImmediatelyFast, More Culling, Entity Culling, Enhanced Block Entities, Distant Horizons graphics,
  LambDynamicLights) are map-level `device: true` with the few preferences marked `device: false`.
- **Shared** (default): look and behaviour preferences: HUD layout, colours, keys' behaviour, animations, which
  features are on.
- **Not mapped** (leave the key out): settings that make a mod act in the game for the player (auto dialogue skip,
  Litematica's easy place, auto-progress; maintainer 2026-12-10), debug switches, config/format versions, onboarding/"seen" flags, mute state,
  update-check timestamps, per-server or per-world data, profile names, lists of items/blocks/dimensions/mods, anything
  from the hard rules above. If a key must stay in the map for the hub, `share: false`.
- `rules.json5` holds globs (`deviceOnly`, `notDeviceOnly`, `neverShared`) that the validator checks; extend them when
  you add a mod with clear hardware settings.

## Samples

A sample is **the mod's own file**, written by the mod, so keys and value formats are real.

1. **Live files only** (maintainer, 2026-12-10): a file the mod itself wrote or rewrote in an instance that has actually
   run (it has `logs/` or `options.txt`). Never a shipped-defaults copy: `config/yosbr/`, ConfiguredDefaults or other
   default-config folders, `defaultconfigs/`, or a modpack's file in `config/` that is still byte-for-byte the shipped
   copy with the install timestamp (an instance that was never launched holds only such copies).
   Get the file, in this order: an instance where the mod already ran (read-only: copy, never edit in place); a
   throwaway instance with only the mod and its dependencies, started once, settings screen opened and saved; the mod's
   published default config from its source repository, **open-licence mods only** (record the source URL's project
   and the licence in `source`); never a file out of a mod's jar.
2. Copy to `samples/<mc>-<loader>-<modid>-<version>/config/<path>`. `<version>` = the mod's version with `+build`
   removed and `-` → `_` (`1.20.1-v2.2.2` → `1.20.1_v2.2.2`). Tell the version from the jar's **file name**, the
   instance's `mods/.index/*.pw.toml` or launcher metadata, or the mod list the loader writes at the top of the
   instance's `logs/latest.log` / `debug.log` (game output: take only the mod list, nothing else from the log).
3. Strip: comments, lists/arrays (item ids, dimensions, history), per-server/per-world tables, anything personal or
   external (see hard rules). Keep every value the maps read. Max 256 KiB per file.
4. Write `_sample.json5`:

```json5
// Where this sample comes from. CC0-1.0 like the rest of the repo.
{
  mc: "1.20.1",
  loader: "fabric",
  mod: "modid",
  version: "1.2.3+mc1.20.1",
  source: "Written by the mod itself in a test install; copied, comments and lists stripped.",
  missing: ["someKeyThisVersionLacks"],   // optional: map keys this mod version doesn't have
}
```

One sample per **mod version range × file layout** a map covers; more samples (other loaders, versions) are welcome.

## Running the checks

```sh
python tools/schema_check.py                                   # pip install jsonschema json5
python tools/validator/run.py --core <CakeConfighub checkout>  # the full validator (JDK 17+)
python tools/draft_map.py <sample file> --mod <id> --mc <mc> --loader <loader> --versions "<range>"  # a draft to finish
```

Read every `ERROR`. Typical fixes: "has no value in the sample" → wrong key/path, wrong `type` for the text, or the
version lacks it (`missing`); "meets no other sample" → `shareId` typo, or a real single id (`singleIds` + reason);
"must be device-only" → mark it or rethink; "looks like it holds..." → don't map it, or `allowedKeys` + reason if it is
truly a plain switch.

## Done checklist

- [ ] Map header comment: file, versions, what isn't shared and why, `// Samples: ...`.
- [ ] Hard rules hold; `hub: false`.
- [ ] Every option read in every sample of its map (or listed in `missing`).
- [ ] Ids meet across versions/loaders; single ids listed with reasons.
- [ ] Device-only/never-shared decisions follow the section above.
- [ ] `schema_check.py` and the validator: 0 errors.
- [ ] `data/top30.md` (or the next round's list) updated if you added a mod.
- [ ] No personal data in the diff (search it once more yourself).
