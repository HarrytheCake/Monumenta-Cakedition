# CakeLua

Sandboxed Lua **script packs** for Minecraft: small bundles of Lua scripts that combine the game and other mods, a bit like a datapack for your own client. Part of [Monumenta Cakedition](https://github.com/HarrytheCake/Monumenta-Cakedition). Client only, Fabric, Minecraft 1.20.4.

**This version (0.1.0, not released yet)** runs script packs with a client API: scripts read the player and the world, draw on the HUD and in the world, open their own screens (with ComputerCraft-style terminals), add key bindings and `/<pack>` commands, hear chat, title and death events, and can run RISC-V computers. They also keep settings and saved data, wait, talk to each other with pack events and share modules.

- **Fair play:** on a server (**strict mode**) a script only sees what you could see yourself (line of sight), its world drawings never show through walls, and it can send at most one chat line or command per key press, button or Enter. In your own single-player world (**open mode**) the line-of-sight check is off. The one-send-per-press rule holds everywhere.
- **Terminals:** a screen widget like ComputerCraft's: a grid of characters with 16 colours, driven with CC's `term` functions, that gets your keys, typing, pastes and clicks.
- **RISC-V computers (`riscv`):** a RV32IM CPU written in Java that scripts load programs into and run in short slices (about 13 million instructions per second at 2 ms a tick); `ecall` hands control back to the script.
- **Examples:** [`hello`](examples/hello/) (settings, storage, events), [`demo`](examples/demo/) (a tour of the client API), [`terminal`](examples/terminal/) (a Lua shell in a terminal, `/terminal`), [`bench`](examples/bench/) (load to measure what packs cost).

## Script packs

- **Where they come from:** `<game>/cakeseries/cakelua/packs/` (a folder or a `.zip`) or a mod's jar (`cakelua/packs/<id>/`). Never from a server's resource pack.
- **`/cakelua`** (or Mod Menu) opens the pack list: each pack's name, version, state, what it asks for and how much time it uses, with buttons to turn it on or off, change its settings (⚙), start it again (⟳) and see its errors and log (☰). `/cakelua reload` loads every pack again, `/cakelua reload <pack>` starts one again, `/cakelua help` lists the commands.
- **A pack you drop in starts off.** Turning it on shows what it asks for first (for example "save its own data"); an update that asks for more shows it again.
- **What a pack is:** a `cakelua.json5` manifest (id, name, version, API version, required mods and packs, permissions, settings), `scripts/main.lua` (runs when the pack starts) and its other modules, `exports/` (modules other packs may `require("pack:module")`) and `assets/lang/<language>.json` (its names in the pack list). Start from the example pack in [`examples/hello/`](examples/hello/).
- **For pack authors:** every function is in [`api/API.md`](api/API.md); [`api/cakelua.lua`](api/cakelua.lua) gives editors with the Lua language server (LuaLS) completion and checks. Errors and `print` go to the pack's page in the list and to `logs/cakelua.log`.
- **Files:** settings in `config/cakelua/settings/<pack>.json`, which packs are on in `config/cakelua/config.json5`, saved data in `<game>/cakeseries/cakelua/storage/<pack>/` (`global.json` plus one file per server or world, up to 1 MiB in use).

## What the sandbox promises

A script pack can't read, send or harm anything outside the game. At worst it is stopped.

- **Nothing outside Lua:** no Java, no reflection, no `io`, no `debug`, no `package`, no `os` beyond `os.time`, `os.clock` and `os.date`, no binary chunks, no network, no other programs. `require` reaches only the script pack's own `scripts/` folder.
- **One Lua state per script pack:** its own globals and libraries. One pack can't change another's.
- **CPU budget:** each call gets 1 million Lua instructions and 50 ms (a RISC-V machine's `run` always stops in time, at most 20 ms, and a pack may have 16 machines with 16 MiB of memory together). Waiting work (`wait(ticks)`, `waitUntil(fn)`) shares about 2 ms per game tick across all script packs; what doesn't fit waits for the next tick.
- **Memory guard:** no script can build a string longer than 1 MiB (checked before the memory is taken), and if the game's memory stays above 90 % after garbage collection, every script pack stops.
- A pack that goes over a limit is **stopped at once**, and CakeLua says which pack, file and line. `pcall`, coroutines and error handlers can't catch a stop. A script error (an ordinary Lua error) doesn't stop the pack, but 5 of them within 10 seconds do. No setting raises the limits.

## Lua version

Lua 5.2 on [Cobalt](https://codeberg.org/cc-tweaked/Cobalt) 0.9.10 (the Lua that CC: Tweaked uses), with `bit32`, `utf8` and `string.pack`. It is **not Lua 5.3**: no `//` (use `math.floor(a / b)`), no bitwise operators `&` `|` `~` `<<` `>>` (use `bit32`), and every number is a double (no integer type, no `math.type`). Removed: `setfenv`, `getfenv`, `loadstring`, the global `unpack` (use `table.unpack`), `string.dump`, `table.getn`, `table.maxn`, `table.foreach`, `table.foreachi`. `print` writes to the script pack's log.

## License

Apache-2.0 (see `LICENSE` and `NOTICE`). If you share or change CakeLua, keep the `NOTICE` file and say what you changed. Script packs that only *use* CakeLua belong to their authors.

CakeLua bundles a changed copy of Cobalt (MIT; its number formatting is BSD-3-Clause), relocated so it can't clash with other mods. The changes are listed in `cobalt/PATCHES.md`; the licences are in the jar under `META-INF/cakelua/licenses/`.
