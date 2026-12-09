# CakeConfighub Maps

Community **config maps** for [CakeConfighub](https://github.com/HarrytheCake/CakeConfighub), a Minecraft client mod
that lets players edit other mods' settings in one place and (from 0.2.0) **share settings** between their own
instances and Minecraft versions through named profiles.

A config map is a small JSON5 file that tells CakeConfighub where a mod keeps its settings, which keys mean what, and
how a setting is called on other versions. This repo holds maps for popular client mods that don't ship their own,
plus a real config file (a **sample**) for each map so the map can be tested.

This repo is **data only**: no mod code. CakeConfighub copies these maps into its jar at each release.

## Licence

Everything here (maps, samples, schema, tools, docs) is **CC0-1.0**: public domain, no attribution needed. See
[`LICENSE`](LICENSE). By sending a pull request you agree that your contribution is CC0-1.0 too.
[`CREDITS.md`](CREDITS.md) still lists who helped, because that's nice.

The samples are config files the mods themselves wrote (values only, comments and lists stripped); the mods' own
licences don't cover a player's settings file. Where a sample comes from a mod's published default config instead
(open-licence mods only), `_sample.json5` says so and names the licence. Maps only describe file formats: keys are
found in config files and settings screens, never by decompiling or opening a mod's jar, and no text the mod's author
wrote (labels, tooltips, comments) is copied ([`CONTRIBUTING.md`](CONTRIBUTING.md#respecting-the-mods-licences)).

**Mod authors:** if you want your mod's maps and samples removed, open an issue (or write to the maintainer); we remove
them, no questions asked.

## Layout

```
maps/<mc>/<part>/<id>.json5     a map; <mc> = 1.20.1, 1.20.4, 1.21.1, 1.21.11, 26.1.2
                                <part> = common (every loader of that version) or fabric / forge / neoforge
samples/<mc>-<loader>-<mod>-<version>/
        _sample.json5           where the sample comes from (mc, loader, mod, version, source)
        config/...              the mod's own file(s), at their path in the game folder
schema/configmap.schema.json    JSON Schema for maps (this repo's stricter rules)
tools/validator/                the validator (CakeConfighub's own parsers + this repo's rules) and rules.json5
tools/validator/run.py          builds and runs the validator against a CakeConfighub checkout (CI pins one)
tools/schema_check.py           quick schema-only check
tools/draft_map.py              a draft map from a real config file, for a person to finish
tools/version_survey.py         modpacks per Minecraft version + loader (Modrinth; CurseForge with a key) → data/version-survey.*
tools/popular_mods.py           ranks client mods by how many popular Modrinth modpacks use them
data/popular-mods.{json,md}     its output; data/top30.md = which mods this repo maps and why
```

## What CakeConfighub does with a map

- **Setting id** = `<shareAs or map id>:<shareId or key>`. Two maps that give the same id **meet**: a player who sets it
  on one instance gets it on the others. That is how a setting crosses Minecraft versions, loaders and mod versions
  whose files differ (`shareId` and `rename` translate keys and values).
- **Device-only** settings (video, performance, audio hardware) stay on each PC; the rest follow the player.
- `hub: false` maps are **share maps**: only shared settings use them, the hub's settings page doesn't list them. All
  maps here start as share maps; listing a mod on the hub page is the maintainer's decision.
- CakeConfighub never writes a file a map doesn't name, and only the keys the map lists.

## For mod authors

You don't need this repo, and you don't need CakeConfighub as a dependency:

1. Put a map for your mod in **your own jar** at `assets/<your modid>/configmaps/<your modid>.json5` (same format as
   here; [`AGENTS.md`](AGENTS.md) is the full reference, the schema checks it in your editor).
2. That's it. If CakeConfighub is installed it reads it; if not, the file is ignored.

**Your map wins over ours.** A mod's own map replaces a map with the same id from CakeConfighub, so call yours
`<your modid>.json5`. When you ship one, open an issue here and we drop ours (or keep it only for your older versions,
with a `versions` range that stops where yours starts).

Optional: give CakeConfighub a reload hook (`"cakeconfighub:reload"` in your mod metadata, see CakeConfighub's README)
so edits apply without a restart.

## Contributing

Read [`CONTRIBUTING.md`](CONTRIBUTING.md). In short: one mod per PR, a real sample for every map, the validator must
pass, and **a maintainer reviews every PR by hand**: maps decide which files and keys CakeConfighub writes on players'
PCs, so a green CI run is never enough.

Coding agents: read [`AGENTS.md`](AGENTS.md) first.

## Popularity data

`python tools/popular_mods.py` reads the top 20 Modrinth modpacks per target version (Modrinth API, no key, no
personal data) and counts the client-side mods in them. **CurseForge packs are not counted** (its API needs a key), so
Forge mods that live mostly on CurseForge rank lower than they would there. Results: `data/popular-mods.md`.

## Map fields that need CakeConfighub 0.2.0

- `invert: true` (bool options): the file's switch means the opposite of the shared one (Falling Leaves' Forge
  `disableWind` meets the Fabric `windEnabled`).
- `gameplay: true` (map or option): the setting changes how the game or a modpack plays (energy output, recipes,
  difficulty). It is never shared or pulled, the pack's own value always stays, and the hub marks it.
- CakeConfighub 0.2.0 also has a `pattern` field for text options, but this repo still refuses free text
  (`type: "string"`): use `enum` with `values`.
