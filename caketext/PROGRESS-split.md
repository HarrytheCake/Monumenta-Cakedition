# DONE 2026-12-09: CakeText private core per jar (0.4.0)

**State:** finished and committed on `main` (path-limited, not pushed, no tag/release). Each shipped jar (Collector,
Translator; all four targets) carries its own core relocated to `io.github.harrythecake.caketext.<mod>.core`;
no nested `caketext-core` mod, no `caketext-core`/`caketext_core` dependency, core's lang keys merged into each
mod's lang files, `LICENSE_caketext-core` in both. `checkShippedJar` (in `build`) checks every shipped jar.
Code: `Modules.active()` adds the built-in `UmmModule` itself (core's `caketext` entrypoint removed);
`FabricPlatform.entrypoints` keeps only instances of its own copy's type; `TranslatorApi` v2 `isTranslation(Object)`
+ collector `TranslatorLink` (reflection) replace the shared `Translated` link; dead `CakeText.isTranslated` removed.
Docs: `AGENTS.md` ("Private core per jar" section, table, build, API v2, tests), `README.md`, CI text.

**Tests** (`./gradlew build`, all PASS) vs baseline: core/core 2 (=2), core 1.20.4 fabric 14 (=14), core 26.1.2
fabric 14 (=14), collector/core **7** (2 + 5 `TranslatorLinkTest`), collector 1.20.4 fabric 4 (=4), collector 26.1.2
fabric 4 (=4), translator/core 5, 3 skipped (=), translator 1.20.4 fabric **50**, 3 skipped (47 + 3
`TranslatorApiTest`), translator 26.1.2 fabric **50**, 3 skipped (47 + 3).

**Dev-client cases** (Fabric 1.20.4, empty one-mod kit "harness" in the agent's scratchpad; lock taken and
released): (4) each new jar alone, dev `runClient`: Translator self-test 6/6 PASS, Collector self-test 2/2 PASS.
(1) new + new: dev, both command self-tests PASS; production run, Collector command self-test PASS (no "API 1"
line, so the link found API 2). (2) old Collector 0.3.1 + new Translator: **dev run FAILS for a dev-only reason**:
Fabric remaps intermediary mods at runtime in dev and the released 0.3.1 jar can't be remapped at all, even alone
(old core `OptionsScreen` has `onClose` and `method_25419` → "Unfixable conflicts"; checked with 0.3.1 Collector
alone); it also opened Fabric's error window once (killed with the run). So cases 2-3 ran in Loom's
`ClientProductionRunTask` (intermediary, no remap, like a real install; `-Djava.awt.headless=true` = no error
window): (2) PASS, Translator self-test 6/6 with the old Collector + its nested core 0.3.1 loaded; (3) new Collector
+ old Translator 0.3.1 PASS, Collector command self-test, logs "Translator API 1 has no isTranslation".
Real v0.3.1 jars from the GitHub release, sha256 prefixes matched.

**Test instance:** CakeText jars swapped to the new 0.4.0 Fabric 1.20.4 jars (game was closed); the replaced
"0.3.1" jars are in the agent's scratchpad `testinstance-old-jars-2026-12-09-caketext/`. Note: 0.4.0 also renames
the commands (`/caketranslator`, `/cakecollector`).

**Left for the main session:** local `CLAUDE.md` CakeText bullet ("swap both jars together") + "Next session" line.

---

# CakeText private core per jar: hand-over (2026-12-08)

Task: each shipped jar (Collector, Translator) carries its own copy of `caketext-core`, relocated to
`io.github.harrythecake.caketext.<mod>.core`, so old/new jars can be mixed (author's decision 2026-12-08, option B,
in unreleased 0.4.0; one folder/repo, one version, one CI run). Stopped early (usage limit).

## State

- **Nothing committed except this file.** No source file changed yet.
- **Uncommitted:** `gradle/caketext-private-core.gradle` (new, written, **never run, not applied anywhere yet**, so the
  build is unchanged and still green). Kept out of the commit because it is untested.
- Baseline before any change (`./gradlew build`, all PASS): core/core 2, core 1.20.4 fabric 14, core 26.1.2 fabric 14,
  collector/core 2, collector 1.20.4 fabric 4, collector 26.1.2 fabric 4, translator/core 5 (3 skipped),
  translator 1.20.4 fabric 47 (3 skipped), translator 26.1.2 fabric 47 (3 skipped). Count script:
  `python <scratchpad>/count_tests.py caketext` (simple JUnit XML sum; rewrite if the scratchpad is gone).
- Dev-client cases 1–4: **not run.** Lock `F:/cake-worktrees/.devclient.lock`: **not held.** Test instance: **not touched.**
- Released 0.3.1 jars for cases 2–3: GitHub release v0.3.1 (curl
  `https://github.com/HarrytheCake/CakeText/releases/download/v0.3.1/caketext-{collector,translator}-0.3.1.jar`;
  sha256 collector `3858a819…81cf`, translator `8fb34172…4f39`). The test instance's "0.3.1" jars are local ports
  (other hashes): don't use them. 0.3.1's nested core has no `Platform`/`SelfTestKit`.

## Approach (decided)

`gradle/caketext-private-core.gradle`, applied from `caketext-fabric.gradle` / `caketext-neoforge.gradle` only when
`mod_dir.name != 'core'` (replacing today's `include` / `jarJar` / `namedElements` / NeoForge `mods { caketext_core }`):
1. core sources (`core/core`, `core/<mc>/common`, `core/<mc>/<loader>`) compiled into the mod's main source set;
   `CakeTextCoreNeoForge` excluded; core's loader `META-INF/services` copied in by `processResources`.
2. `processResources.doLast`: core lang keys merged into `assets/caketext_<mod>/lang/*.json` (Gson, mod wins, a key in
   both = build error, `modmenu.descriptionTranslation.*` dropped), `assets/caketext_core/` deleted. Keys stay global
   `caketext.*` (rule to document: never change an existing core key's meaning; Minecraft merges lang files across
   jars, so a key one jar lacks comes from the other).
3. `doLast` on the shipped jar task (`remapJar` on Fabric 1.20.4, else `jar`): in-place ASM `ClassRemapper`
   relocation of classes + string constants; renames/rewrites `META-INF/services/*`, `fabric.mod.json`, mods.toml,
   `*.mixins.json`. Root `LICENSE` added as `LICENSE_caketext-core` to both jars (Translator = Apache + core MIT).
   ASM 9.10.1 and Gson are on buildSrc's classpath through Loom (checked).
4. `checkShippedJar` (wired into `check`): no `io/github/harrythecake/caketext/core/` entries or byte references, no
   `META-INF/jars|jarjar`, no `assets/caketext_core`, no `caketext-core`/`caketext_core` in metadata, relocated
   `CakeText`/`Platform`/`TextTemplate` + service file + licences + merged lang present.
   Unverified: Groovy `super(Opcodes.ASM9)` on ASM 9.10's `Remapper`; whether Fabric 26.1.2 (non-remap Loom) has a
   `remapJar` (the script uses `findByName('remapJar') ?: jar`, like root `build.gradle`).

## Next steps (in order)

1. Apply the script in `gradle/caketext-fabric.gradle` and `caketext-neoforge.gradle` for collector/translator; drop
   the core `include`/`jarJar`/`implementation`/dev `mods` entry.
2. Metadata: remove `"caketext-core": "*"` from both mods' `fabric.mod.json` (1.20.4 + 26.1.2) and the
   `caketext_core` dependency block from their `mods.toml` / `neoforge.mods.toml`. No `breaks` on old jars (old+new
   must load). Remove the `caketext` UmmModule entrypoint from `core/<mc>/fabric/.../fabric.mod.json` (see 3).
3. Core code (1.20.4 + 26.1.2, identical files):
   - `Modules.active()`: add the built-in `UmmModule` directly (each copy its own), then entrypoint modules.
   - `FabricPlatform.entrypoints`: `getEntrypointContainers(name, Object.class)`, keep only `type.isInstance`
     (other copies' / old 0.3.x core's modules are skipped silently; a failing one logged). NeoForge's ServiceLoader
     is already per relocated type. Update `Platform`/`CakeTextModule` javadoc: a module implements the relocated
     interface of the mod it extends (`io.github.harrythecake.caketext.<mod>.core.module.CakeTextModule`).
   - Cross-mod link `Translated` (translator marks its output, collector skipped it) breaks with two copies:
     add `TranslatorApi.isTranslation(Object)` (API version 1 → 2, translator 1.20.4 + 26.1.2) and a collector
     `TranslatorLink` in `collector/core` (reflection on `io.github.harrythecake.caketext.translator.api.TranslatorApi`,
     version ≥ 2, else false; injectable class name for a unit test with fake v1/v2 classes); `CollectorMod.collect`
     uses it instead of `Translated.is`. Add a translator `TranslatorApiTest` (both versions).
   - `CakeText.isTranslated` is a dead hook (set by the translator, read by nobody): remove it + its setter in
     `TranslationService` (both versions).
4. `./gradlew build` (all targets): unit tests + `checkShippedJar`; inspect jars (`unzip -l`).
5. Dev-client cases on Fabric 1.20.4 (take the lock dir; another agent may hold it: wait): no mod project is neutral
   (each runClient loads its own unrelocated classes), so make a throwaway empty one-mod kit build in the scratchpad
   (copy caketext's wrapper/buildSrc/settings/build.gradle, `1.20.4/version.properties`, a `1.20.4/fabric` part with
   no sources) and put the jar combination in its `run/mods/` (Fabric remaps intermediary mods at runtime in dev).
   `smoke.py <harness> 1.20.4 fabric --world=docs/multiloader/smoke-world` plus `--jvm=-Dcaketext.selftest=1`
   `"--done=caketext translator self-test done"` / collector, and `-Dcaketext.<mod>.selftest=commands` (run one
   self-test per launch). Cases: (1) new+new, (2) old Collector 0.3.1 + new Translator, (3) new Collector + old
   Translator 0.3.1, (4) each new jar alone. Expect a WARN from old 0.3.1 core about the new UmmModule only if step 3's
   entrypoint removal is skipped.
6. Only if all four pass: swap the test instance's CakeText jars (game closed) to the new 0.4.0 Fabric 1.20.4 jars,
   old ones into `<scratchpad>/testinstance-old-jars-2026-12-08-caketext/`.
7. Docs: `AGENTS.md` (build section, table row for core, "Private core per jar" section: why/how/rules for
   resources, mixins (core has none; mod mixin configs already unique), shared files (each mod owns its files;
   `exchange/` is a player-driven in/out folder; strings format v1 is the contract), modules, `TranslatorApi` v2;
   remove "swap both jars together" from the 0.4.0 paragraph), `README.md` (check for swap advice), CI
   `.github/workflows/build.yml` (jar list still ten; optionally grep jars). Commit path-limited
   (`git commit -- caketext`), no push. Local `CLAUDE.md`: replace the CakeText "swap both jars together" sentence +
   "Next session" bullet (small exact edits).

## Open questions

- None blocking. Possible later: per-copy lang key prefixes if a core key's text ever has to change.
