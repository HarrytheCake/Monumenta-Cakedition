# Validator

`ValidateMaps` checks every map and sample in this repo with **CakeConfighub's own code**: the same JSON5/TOML/INI
parsers, `ConfigMaps.load`, `MapSettings.specs`, `ConfigFile.read` and `Convert.toShared` the mod runs in game. On top of
that it applies this repo's rules from [`rules.json5`](rules.json5). CC0-1.0, like the rest of the repo.

**Plan:** once CakeConfighub 0.2.0 (shared settings) is released, this source moves into CakeConfighub's build as a
small **CakeConfighub maps CLI jar** (core + its bundled maps + this class). The jar is attached to each CakeConfighub
release, and `.github/workflows/validate.yml` downloads it (the step is marked TODO there). Until then, run it by hand
as below. Never commit a built jar here.

## What it checks

Per map (`maps/<mc>/<part>/<id>.json5`):
- `<mc>/<part>` is a target in `rules.json5` (`part` = `common` or a loader of that version); the id is `[a-z0-9_.-]+`.
- CakeConfighub parses it with no problem; no unknown fields (top, section, option, choice), `format: 1`, explicit
  `hub` (`hub: true` gives a warning: the maintainer decides), `versions` present.
- **`file`** is a plain relative path under `config/` ending in `.json/.json5/.toml/.properties/.cfg/.ini/.txt/.conf/.css`
  (so never `options.txt`, `servers.dat`, `saves/`, `resourcepacks/`, `mods/`, `.jar/.dat/.nbt`), no `..`.
- **Preferences only**: a `<mod>-common.*` / `<mod>-server.*` file (also `_`) or one in `serverconfig/` /
  `defaultconfigs/` is refused unless `allowedFiles` lists it with a reason; a file on `gameplayFiles` needs map-level
  `gameplay: true`; `gameplay` is true or false; an option key matching `gameplayKeyWords` without `gameplay: true`
  (on it or the map) is a warning. Gameplay options are read against the samples too (the hub shows them).
- **Namespace**: `shareAs` (else the map id) must be one of the map's mod ids, and every map of a mod gives the same
  namespace (setting ids end up in players' profiles and can't be renamed later).
- **Cross-mod ids**: a full-id `shareId` outside the map's namespace must be in a group of CakeConfighub's `CrossMod`
  (`recipeviewer`) and the map's mod one of its members; every member's option on such an id has the same type and the
  same device-only/gameplay choice (checked over the samples, CakeConfighub's bundled maps included); the ids meet
  across the group's samples like a mod's own.
- **No free text**: `type: "string"`/`"text"` is refused; text values must be an `enum` with a `values` list, each value
  a short plain word (`[A-Za-z0-9_.+-]{1,64}`).
- **Hotkeys** (`type: "key"`): `format` must be one CakeConfighub knows (its parser reports it otherwise); `format` on
  another type is a problem.
- **Denied keys**: a key or `shareId` matching `deniedKeyWords` (URL, command, path, server, player, UUID, token,
  chat prompt, resource/shader pack, device name...) is refused unless its setting id is in `allowedKeys` with a reason.
- **Personal data**: map text (comments removed) and every sample file are searched for drive paths, home folders,
  e-mail addresses, UUIDs, IP addresses, URLs and `.zip` names.
- The map id doesn't reuse an id CakeConfighub bundles on the same Minecraft version and part (use another id and
  `shareAs`).

Per sample (`samples/<mc>-<loader>-<mod>-<version>/` with `_sample.json5`):
- The folder name matches `_sample.json5` (`version` with `+build` cut and `-` turned into `_`); files only under
  `config/`, at most 256 KiB each.
- The maps that apply (by Minecraft version, loader, mod id and version) give at least one setting; **every option
  reads a value from the sample file and converts it** (or is listed in `missing`). A hotkey whose sample value is a
  key list (several keys held together: MaLiLib's `"M,A"`) converts to a `keys` value and is counted; a real hotkey of
  its format that the shared value can't hold (EMI's action bound on two lines) is accepted and counted; one that isn't
  the format at all is an error.
- Setting ids follow `deviceOnly` / `notDeviceOnly` / `neverShared` in `rules.json5`.

Across samples:
- Every map is used by at least one sample.
- Every setting id appears in at least two samples of its namespace (so a typo in a `shareId` shows), unless listed in
  `singleIds` with a reason. A namespace whose samples are all on one Minecraft version gets a warning.

Exit code 1 on any `ERROR` line; `WARN` lines don't fail.

## Running it

```sh
python tools/validator/run.py --core <CakeConfighub checkout> [--repo .]
```

`run.py` compiles CakeConfighub's `core/src/main/java` and `tools/validator/src` with your JDK 17+ (`JAVA_HOME` or
`PATH`) into `tools/validator/build/` (git-ignored) and runs the validator. `slf4j-api` 2.0.17 comes from `--slf4j`,
the local Gradle cache, or Maven Central (sha256-checked). CI does the same against a pinned commit of
`HarrytheCake/CakeConfighub` (`CAKECONFIGHUB_REF` in `.github/workflows/validate.yml`; empty = CI only warns, until
CakeConfighub 0.2.0 is on the public repo). The checkout must have the shared-settings code, the hotkey type and
key lists (`configmap/KeyFormat.java` with `KeyList`, `shared/Value.java` with type `keys`: branch
`cakeconfighub-shared` from 2026-12-10, and `shared/CrossMod.java`: `aa5e763` or later, or 0.2.0+ once merged); an older checkout doesn't compile `ValidateMaps`.

`--core` is a CakeConfighub checkout (or a copy with the same layout): the validator reads its bundled maps from
`<mc>/<part>/src/main/resources/assets/cakeconfighub/configmaps/` (for the id-collision check) and its samples from
`core/src/test/resources/modconfigs/` (so this repo's ids are checked against CakeConfighub's). Without `--core` those
two checks are skipped.

`python tools/schema_check.py` (needs `pip install jsonschema json5`) is the quick schema-only check CI runs today.
