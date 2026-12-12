# CakeBench

A benchmark mod for Minecraft: it measures client frame times, so a change to a modpack can be shown to make the game faster or slower. It is part of the Cake mod series made for the [Monumenta](https://www.playmonumenta.com/) Cakedition modpack, but it is **not** in the pack and has no releases. Build it yourself if you need it.

What it does:

- **Plan runs:** with a `config/cakebench/plan.json` (written by the driver script `tools/bench/bench.py` in [Monumenta-Cakedition](https://github.com/HarrytheCake/Monumenta-Cakedition)), it joins the server in the plan, goes through each scene (teleport, slow camera turn, warm-up, measurement), records every frame's time to CSV plus a `summary.json`, and quits. A `live` plan runs on a real server: it sends no chat and no commands and never moves. Without a plan the mod does nothing on its own.
- **Play recordings:** `/cakebench start [name]`, `stop`, `cancel`, `status`, `help` (a client command, never sent to the server) record frame times while you play, with GPU timers and a [spark](https://spark.lucko.me/) profile when spark is installed. Results go to `<game>/cakeseries/cakebench-results/play/` and a summary is shown in local chat.
- **GPU timers:** GL timestamp queries around the frame profiler's sections, read back a few frames later without stalling.
- **Bench server helper:** `/cbbot <name> <pos>` (operator level 2) adds a fake player for crowded test scenes.

Nothing is uploaded: everything stays in your game folder.

Versions: Minecraft 1.20.4, 1.21.1 and 26.1.2, Fabric (needs Fabric API) and NeoForge.

Build: `./gradlew build` with JDK 25 installed (each version compiles with its own Java: 17, 21, 25) → `build/libs/cakebench-<fabric|neoforge>-<mc>-<version>.jar`, plus `cakebench-<version>.jar` = the Fabric 1.20.4 jar. One version only: `./gradlew build -Pcake.versions=1.20.4`.

License: Apache-2.0 (see `LICENSE` and `NOTICE`).
