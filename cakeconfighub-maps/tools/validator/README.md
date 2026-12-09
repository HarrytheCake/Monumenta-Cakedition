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
- **`file`** is a plain relative path under `config/` ending in `.json/.json5/.toml/.properties/.cfg/.ini/.txt/.conf`
  (so never `options.txt`, `servers.dat`, `saves/`, `resourcepacks/`, `mods/`, `.jar/.dat/.nbt`), no `..`.
- **Preferences only**: a `<mod>-common.*` / `<mod>-server.*` file (also `_`) or one in `serverconfig/` /
  `defaultconfigs/` is refused unless `allowedFiles` lists it with a reason; `gameplay` is true or false; an option
  key matching `gameplayKeyWords` without `gameplay: true` (on it or the map) is a warning.
- **No free text**: `type: "string"`/`"text"` is refused; text values must be an `enum` with a `values` list, each value
  a short plain word (`[A-Za-z0-9_.+-]{1,64}`).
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
  reads a value from the sample file and converts it** (or is listed in `missing`).
- Setting ids follow `deviceOnly` / `notDeviceOnly` / `neverShared` in `rules.json5`.

Across samples:
- Every map is used by at least one sample.
- Every setting id appears in at least two samples of its namespace (so a typo in a `shareId` shows), unless listed in
  `singleIds` with a reason. A namespace whose samples are all on one Minecraft version gets a warning.

Exit code 1 on any `ERROR` line; `WARN` lines don't fail.

## Running it by hand (until the CLI jar exists)

You need JDK 17+ and a copy of CakeConfighub's `core` sources (branch `cakeconfighub-shared` or a 0.2.0 tag), plus
`slf4j-api` 2.x on the classpath.

```sh
# from a folder with: cakeconfighub-core/ (CakeConfighub's core/src/main/java) and slf4j-api-2.0.x.jar
find cakeconfighub-core <maps repo>/tools/validator/src -name '*.java' > sources.txt
javac --release 17 -encoding UTF-8 -cp slf4j-api-2.0.x.jar -d classes @sources.txt
java -cp "classes:slf4j-api-2.0.x.jar" io.github.harrythecake.cakeconfighub.maps.ValidateMaps \
  --repo <maps repo> --core <CakeConfighub checkout>
```

`--core` is a CakeConfighub checkout (or a copy with the same layout): the validator reads its bundled maps from
`<mc>/<part>/src/main/resources/assets/cakeconfighub/configmaps/` (for the id-collision check) and its samples from
`core/src/test/resources/modconfigs/` (so this repo's ids are checked against CakeConfighub's). Without `--core` those
two checks are skipped.

`python tools/schema_check.py` (needs `pip install jsonschema json5`) is the quick schema-only check CI runs today.
