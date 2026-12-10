# Contributing

Thanks for helping. A map tells CakeConfighub **which file on a player's PC to write and which keys to change**, so this
repo is strict. Read this page, then [`AGENTS.md`](AGENTS.md) for the full map format.

Everything you contribute is CC0-1.0 (see [`README.md`](README.md#licence)). Add yourself to [`CREDITS.md`](CREDITS.md)
if you like.

## Review

**Every pull request is reviewed by a maintainer by hand before it is merged. CI passing is not enough.** The validator
catches the common mistakes; a person checks what the keys really do in the mod, that nothing is shared that shouldn't
be, and that the sample is real. Changes to `tools/validator/rules.json5`, the schema or the workflow get the same
review, and a PR that loosens a rule needs a reason in its description.

## Security rules (enforced by the validator and the schema)

0. **Preferences only.** Maps share a player's own preferences (look, controls, HUD, sounds) between their
   instances. Never map a file that holds gameplay or world settings: `<mod>-common.*` and `<mod>-server.*` (also with
   `_`), anything in `serverconfig/` or `defaultconfigs/`. Each modpack balances those itself (a generator's energy
   output, recipes, difficulty), and a profile must never carry one pack's balance into another. The validator refuses
   such files unless `allowedFiles` in `tools/validator/rules.json5` lists the file **with a reason** (it really holds
   preferences). A gameplay value inside a preference file gets `gameplay: true` (never shared, the pack's value
   stays) or is left out; the validator warns on keys that look like one (`gameplayKeyWords`).
1. **Files only under `config/`.** A map's `file` is a plain relative path under `config/` ending in `.json`, `.json5`,
   `.toml`, `.properties`, `.cfg`, `.ini`, `.txt`, `.conf` or `.css` (EMI's `emi.css`). Never `options.txt`, `servers.dat`, anything in `saves/`,
   `resourcepacks/`, `shaderpacks/`, `mods/`, never a `.jar`, `.dat` or `.nbt`, never `..`.
2. **No free text.** `type: "string"` (or `"text"`) isn't accepted. A text setting must be an `enum` with a `values`
   list, each value a short plain word (`[A-Za-z0-9_.+-]`, at most 64). If a setting really is free text, leave it out
   (CakeConfighub has no `pattern` field yet). A mod's own hotkey is `type: "key"` with a `format` the sample proves
   (see [`AGENTS.md`](AGENTS.md#hotkeys-type-key-cakeconfighub-020)); CakeConfighub accepts only Minecraft's key names
   there, never free text.
3. **Never map** a key that holds a URL or link, a command (chat or teleport formats), a file or folder path, a server
   address, host, IP or port, a player name, nickname or UUID, an account, token or password, a chat-link prompt, a
   resource-pack or shader-pack list or name, or an audio/input device name. The validator refuses keys whose name
   suggests one (`deniedKeyWords` in `tools/validator/rules.json5`). If a plain switch trips it (Mod Menu's
   `hide_mod_links` is a true/false), add its setting id to `allowedKeys` **with a reason**; the reviewer checks it.
4. **Nothing personal** in maps or samples: no paths, user names, player names, UUIDs, server addresses, e-mails, URLs,
   shader-pack or resource-pack names. The validator searches for them, but you are the first check.
5. **Human review** for every PR (above).

## Respecting the mods' licences

Maps and samples describe a mod's **config file format** so CakeConfighub can read and write it; they never copy a
mod's code or its writing. Keep it that way:

- **Find keys only in config files and the mod's settings screen.** Never decompile a mod, never open or search its
  jar's classes or resources, never read its source for this unless its licence allows it. Some licences forbid even
  studying the code; this rule keeps every map clear of that.
- **Copy no text the mod's author wrote:** no labels, tooltips or translation strings in maps (a map's own `label` is
  written by you, in your words, or left out), and no comments in samples (strip them).
- **Samples from instances first.** For a mod that is all-rights-reserved or under a custom licence, use only a file the
  mod wrote in an instance, never its published default config from its repository. For an open-licence mod the
  published default is fine; name the licence in `_sample.json5`'s `source`.
- **A mod author can ask us to remove** their mod's maps and samples (open an issue, or reach the maintainer
  through their GitHub profile); we remove them, no questions asked. Mod authors can also ship their own map in their jar
  ([README → For mod authors](README.md#for-mod-authors)).

## Writing a map

1. **Get a real sample.** Install the mod, open its settings screen, change something and save, so the mod writes its
   whole file. Only a file the mod wrote in a game that ran: never a modpack's shipped default (`config/yosbr/`,
   default-config folders, or an untouched copy from a never-launched install). Copy the file into `samples/<mc>-<loader>-<modid>-<version>/config/<path>` (the path in the game folder;
   `<version>` without `+build`, `-` turned into `_`). Strip comments, lists (item ids, dimension lists, history) and
   anything personal; keep the values. Add `_sample.json5` (see [`AGENTS.md`](AGENTS.md#samples)).
2. **Write the map** in `maps/<mc>/common/<modid>.json5` (or `maps/<mc>/<loader>/` when that loader's file differs).
   Start from a draft: `python tools/draft_map.py <sample file> --mod <modid> --mc <mc> --loader <loader> --versions
   "<range>"` writes one with the repo's rules applied and a TODO on every line; then check each key in the mod's
   settings screen, add ranges, and delete what shouldn't be shared. Look at a similar map here too. Keep `hub: false`.
   The setting namespace is **the mod's own id** (`shareAs: "<modid>"`), the same in every version's and loader's map.
3. **Decide what's shared:** look and behaviour preferences are shared; video, performance and hardware settings are
   `device: true`; gameplay values (energy, recipes, difficulty, drop rates) are `gameplay: true` or left out; instance
   state, debug switches and config versions aren't mapped at all.
4. **Make ids meet:** when the same setting has another key on another version, give it a `shareId` so both maps give
   the same id. Enum values that were renamed get `rename`.
5. **Run the checks** (below) until there are no errors.

## Pull request checklist

- [ ] One mod per PR (a mod's maps for several versions together is fine).
- [ ] Every new or changed map has a real sample for each version range / file layout it covers, with `_sample.json5`.
- [ ] `file` is under `config/` and holds preferences (no `-common`/`-server` file, or an `allowedFiles` entry with a
      reason); no `type: "string"`; no denied keys (or an `allowedKeys` entry with a reason).
- [ ] Hotkeys: `type: "key"` + the `format` the sample shows; never a key binding from `options.txt`.
- [ ] Gameplay values are `gameplay: true` or not mapped; every `gameplayKeyWords` warning is answered in the PR.
- [ ] Video/performance/hardware options are device-only; debug, versions and instance state aren't mapped.
- [ ] `hub: false` (ask in the PR if you think the mod belongs on the hub page).
- [ ] Ids meet the same mod's other maps (`shareId` / `rename`), or new single ids are in `singleIds` with a reason.
- [ ] The namespace is the mod's id (`shareAs`), the same in all of the mod's maps. A cross-mod id
      (`recipeviewer:...`, AGENTS.md "Cross-mod ids") only for a member mod, and the PR says it was checked in game
      that both mods' settings do the same thing in the same unit.
- [ ] Keys found only in config files and the settings screen; no text copied from the mod (labels, tooltips,
      comments); an all-rights-reserved mod's sample comes from an instance.
- [ ] `python tools/schema_check.py` and `python tools/validator/run.py --core <CakeConfighub checkout>` pass with no
      `ERROR`.
- [ ] Nothing personal in the diff; the PR says which mod versions you tested the keys with.

## Mod authors

You can ship the map in your own jar instead; see [README → For mod authors](README.md#for-mod-authors). Your map
replaces ours.
