# CakeLua glossary

Design: `docs/cakelua-design.md` (local). Sandbox: ADR 0016; fair play: ADR 0017.

- **Script pack** (脚本包): a folder or `.zip` of Lua scripts, assets and a manifest that CakeLua runs; installed in `<game>/cakeseries/cakelua/packs/` or shipped inside a mod's jar, never taken from a server's resource pack. _Avoid_: pack (in this project "pack" is the Cakedition modpack), datapack (only as a comparison), addon, plugin.
- **Manifest**: a script pack's `cakelua.json5`: id, name, version, authors, description, API version, required mods and script packs, permissions, settings.
- **Pack list**: CakeLua's screen (`/cakelua`) where the player turns script packs on and off and sees each one's permissions, settings (⚙), cost and errors.
- **Lua state**: the separate Lua world each script pack runs in: its own globals, its own budget, nothing shared with other script packs.
- **Handler**: a function a script registers for an event (`events.on("tick", fn)`); CakeLua calls it on the game's client thread.
- **Wait**: a script pausing itself for some ticks or until a condition (`wait(20)`, `waitUntil(fn)`), built on Lua coroutines; nothing runs while it waits.
- **Pack event**: a named event one script pack emits for others (`events.emit("mypack:secret_found", data)`); the data is copied, never shared.
- **Exports**: the modules in a script pack's `exports/` folder that other script packs may `require("pack:module")`.
- **Permission**: a sensitive ability a script pack declares in its manifest (`send`, `chat.read`, `storage`, `camera`, `screens`, `keys`); calling an undeclared one fails.
- **Sandbox**: everything a script can't reach: Java, files outside its own script pack and storage, the network, other programs, `io` / `os` / `debug`, binary chunks.
- **Budget**: the time a script pack may use, per call and per tick for all script packs together (~2 ms).
- **Memory guard**: the cap on every string a script builds (~1 MB, in our patched Cobalt) plus the heap watchdog that stops every script pack when the game runs out of memory.
- **Limit breach**: going over the budget or the memory guard; the script pack is stopped at once.
- **Script error**: a Lua error in a handler; shown once, and 5 within 10 seconds stop the script pack.
- **Stopped**: a script pack that a limit breach or too many script errors switched off until ⟳ or `/cakelua reload`.
- **Cost**: a script pack's average time per tick and memory, shown in the pack list against the limits.
- **Storage**: a script pack's saved data: `storage.global` (everywhere) and `storage.server` (one per server address or single-player world), ~1 MB together.
- **Script pack settings**: options a manifest declares (switch, slider, choice, text), shown behind ⚙ and read with `settings.get`.
- **Strict mode** (严格模式): the rules on every server that isn't your own world: blocks and entities readable only in line of sight, drawing never through walls, the camera clipped to 8 blocks, the real view never turned. _Avoid_: profile (CakeConfighub's settings profile; this was "strict profile" until 2026-12-02), safe mode, server mode.
- **Open mode** (开放模式): your own world (also when opened to LAN, for the host only): anything the sandbox allows.
- **Send gate**: the only way a script reaches the server: one command or chat line as the direct result of the player's press on something the script set up (ADR 0012). _Avoid_: macro.
- **Client side**: scripts running on the player's PC (v1). **World side**: datapack-like scripts in the world's server (single-player or servers that install CakeLua); later, for the modpack series.
- **Bridge**: CakeLua's code that gives scripts another mod's features through that mod's public API, loaded only when the mod is installed (CakeCinematic, CakeUI, CakeMap, CakeBook, CakeWiki in v1).
- **Entrypoint**: the `cakelua` entrypoint through which any mod adds its own Lua library (CakeMonu's lives in CakeMonu).
- **API version**: the `api` number a manifest asks for; older ones keep working, a newer one than installed keeps the script pack off.
- **Dev mode**: script packs reload when a file is saved; `/cakelua eval` works (single-player only).
- **Annotation files**: LuaLS type files generated from the API so editors complete and check script code; the API reference comes from the same source.
