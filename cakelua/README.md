# CakeLua

Sandboxed Lua **script packs** for Minecraft: small bundles of Lua scripts that combine the game and other mods, a bit like a datapack for your own client. Part of [Monumenta Cakedition](https://github.com/HarrytheCake/Monumenta-Cakedition). Client only, Fabric, Minecraft 1.20.4.

**This version (0.1.0) is the engine only.** It loads, but it runs no script packs yet: the script-pack loader, the pack list (`/cakelua`) and the scripting API come in later versions.

## What the sandbox promises

A script pack can't read, send or harm anything outside the game. At worst it is stopped.

- **Nothing outside Lua:** no Java, no reflection, no `io`, no `debug`, no `package`, no `os` beyond `os.time`, `os.clock` and `os.date`, no binary chunks, no network, no other programs. `require` reaches only the script pack's own `scripts/` folder.
- **One Lua state per script pack:** its own globals and libraries. One pack can't change another's.
- **CPU budget:** each call gets 1 million Lua instructions and 50 ms. Waiting work (`wait(ticks)`, `waitUntil(fn)`) shares about 2 ms per game tick across all script packs; what doesn't fit waits for the next tick.
- **Memory guard:** no script can build a string longer than 1 MiB (checked before the memory is taken), and if the game's memory stays above 90 % after garbage collection, every script pack stops.
- A pack that goes over a limit is **stopped at once**, and CakeLua says which pack, file and line. `pcall`, coroutines and error handlers can't catch a stop. A script error (an ordinary Lua error) doesn't stop the pack, but 5 of them within 10 seconds do. No setting raises the limits.

## Lua version

Lua 5.2 on [Cobalt](https://codeberg.org/cc-tweaked/Cobalt) 0.9.10, with `bit32`, `utf8` and `string.pack`. Removed: `setfenv`, `getfenv`, `loadstring`, the global `unpack` (use `table.unpack`), `string.dump`, `table.getn`, `table.maxn`, `table.foreach`, `table.foreachi`. `print` writes to the script pack's log.

## License

Apache-2.0 (see `LICENSE` and `NOTICE`). If you share or change CakeLua, keep the `NOTICE` file and say what you changed. Script packs that only *use* CakeLua belong to their authors.

CakeLua bundles a changed copy of Cobalt (MIT; its number formatting is BSD-3-Clause), relocated so it can't clash with other mods. The changes are listed in `cobalt/PATCHES.md`; the licences are in the jar under `META-INF/cakelua/licenses/`.
