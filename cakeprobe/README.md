# CakeProbe

A developer tool for Minecraft 1.20.4 (Fabric): it captures the items your client sees and writes them to local files, so you can study them while making mods, resource packs or guides. It is part of the Cake mod series made for the [Monumenta](https://www.playmonumenta.com/) Cakedition modpack, but it is **not** in the pack and has no releases. Build it yourself if you need it.

What it captures:

- **On a key press or command:** the slot under the mouse in a container, the item in your hand, your whole inventory, or the open container (also the last container you had open, from chat).
- **While recording** (off until you start it): every new item the game receives: container contents, your inventory, items on the ground, items in item frames, gear on mobs and other players, and item links in chat. An item seen again only counts a sighting.

Each item becomes one line of `<game>/cakeseries/cakeprobe/<server>/items.jsonl` with its full NBT (as SNBT), a readable summary (id, count, name and lore as JSON and plain text, CustomModelData, Monumenta's item tags when the item has them), the model the game renders it with (including resource-pack overrides) and where it was seen. `index.json` holds the counts.

Privacy: before anything is hashed or written, every player name becomes `<player>` and every UUID becomes `<uuid>` (your own name, names from the tab list and nearby players, skull owners and their skin data, book authors). Nothing is uploaded, and CakeProbe never sends anything to the server. Data you capture on a server is that server's content: publish it only with the server's permission.

Commands: `/cakeprobe` (status screen), `/cakeprobe item hand|inventory|container`, `/cakeprobe record start|stop|status`, `/cakeprobe open`, `/cakeprobe reload`, `/cakeprobe help`. Keys (Controls → CakeProbe, unbound): capture hovered item (Shift: the whole container or inventory), start/stop recording. Settings: `config/cakeprobe/config.json`.

Build: `./gradlew build` with JDK 25 installed (the mod compiles for Java 17) → `build/libs/cakeprobe-fabric-1.20.4-<version>.jar`. Requires Fabric API.

License: Apache-2.0 (see `LICENSE` and `NOTICE`).
