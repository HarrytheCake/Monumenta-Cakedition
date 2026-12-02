# CakeLua's changes to Cobalt

CakeLua runs scripts on [Cobalt](https://codeberg.org/cc-tweaked/Cobalt) (MIT, `licenses/cobalt-LICENSE`; its double-to-string code is BSD-3-Clause, `licenses/cobalt-LICENSE.doubles`).

- **Upstream:** `cc.tweaked:cobalt:0.9.10` from `https://maven.squiddev.cc`, tag `v0.9.10`, commit `730ce1e2fa7cdc1729ff30b3a7709e3787534d3f` (2026-11-12). Jar SHA-256 `9e7934b6ce1f5c1a6c1ab4d513ae6649f004632be7cf9f94298b05bb4ffa1796`, sources jar SHA-256 `2eab6ee210f3baa301cf819bceb61c5e833958f93a530b65662b604c63d1b46e`. Class files are Java 17 (major 61).
- **How:** the released jar is used as it is. The files below are copies of the release's sources (from its sources jar) with the marked changes; they are compiled against the released jar (`--release 17`) and replace those classes. Unchanged, these four files recompile to bytecode identical to the release (checked with `javap -c -p`, 2026-12-02), so no step of Cobalt's own build (the `@AutoUnwind` bytecode transform) is lost. Files that the transform touches (`TableLib`, `OperationHelper`, the compiler) are never patched; their dangerous parts are guarded from CakeLua's side instead (`core/…/sandbox/SafeLibraries.java`).
- **Relocated** to `io.github.harrythecake.cakelua.shadow.cobalt` (and `cc.tweaked.cobalt` → `io.github.harrythecake.cakelua.shadow.cobaltinternal`), so this patched copy can never be swapped with another mod's Cobalt (CC: Tweaked bundles one).
- Every changed line carries a `// CakeLua:` comment; every changed file says so in its header.

## Why

Cobalt has no memory limit ("we do not impose memory limits", CC: Tweaked). Concatenation builds ropes, so `s = s .. s` 31 times reaches 2 GB in about 30 instructions, and the bytes are allocated the first time the rope is read. CakeLua caps every string a script builds (ADR 0016) before anything is allocated.

CPU inside one library call can't be stopped by the budget (no instructions run there), so library code whose time grows faster than its input is fixed (7) or guarded from CakeLua's side (sort, unpack, move, insert, remove, concat, pattern depth: `SafeLibraries.java`).

## Changes

| # | File | Change |
|---|---|---|
| 1 | `org/squiddev/cobalt/LengthLimit.java` | **New.** The cap (default 1 MiB = 1 048 576 bytes) and a listener. Over the cap: the listener is told (CakeLua stops the running script pack), then a `LuaError` "string too long" is thrown, so nothing is allocated. |
| 2 | `org/squiddev/cobalt/LuaString.java` | `valueOfStrings` (every `..`): `LengthLimit.check(strLength)` before the rope or array is made; also catches the int overflow of two huge strings (negative length). |
| 3 | `org/squiddev/cobalt/Buffer.java` | `ensure`: new length computed as `long` and checked before growing (covers `table.concat`, `string.format`, `string.gsub`, `utf8.char`, …). |
| 4 | `org/squiddev/cobalt/Buffer.java` | `append(LuaString, int start, int srcLength)` reserved space for `length` (the buffer's own length) instead of `srcLength`: upstream bug (an `ArrayIndexOutOfBoundsException` when a slice is longer than what the buffer already holds), fixed. |
| 5 | `org/squiddev/cobalt/lib/StringLib.java` | `string.rep`: `LengthLimit.check(newLen)` before the array is allocated (upstream only refused > 2 GB). |
| 6 | `org/squiddev/cobalt/lib/StringPacker.java` | `string.pack`'s buffer: checked before growing. |
| 7 | `org/squiddev/cobalt/LuaString.java` | `indexOf(LuaString, int)` (plain `string.find`, and patterns without special characters) was a simple O(n·m) loop with no interrupt check: a 1 MiB string and a 512 KiB needle took minutes. Needles of 32 bytes or more now use Knuth-Morris-Pratt (O(n + m)). |

Updating Cobalt: take the new release's sources jar, re-apply these changes to the same four files, check that the unchanged files still recompile to the release's bytecode, run the hostile-pack suite (`core/src/test/…/sandbox/`).
