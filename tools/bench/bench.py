"""Unattended client-lag benchmarks for the pack (see docs/GLOSSARY.md: client lag, low tier, benchmark scene).

    python tools/bench/bench.py setup [--mrpack F]     # server + Carpet, bench JDK copy, "Cakedition Bench" instance
    python tools/bench/bench.py setup --mrpack F --instance NAME [--disable-override-mods]
                                                       # another pack as a base of its own (a set picks it: "base")
    python tools/bench/bench.py gpu igpu|default       # Windows GPU preference for the bench JDK only
    python tools/bench/bench.py batch <sets.json> [--repeats N] [--name NAME] [--gpu-timers]
                                                       # a set: base (instance), add (Modrinth version ids), jars (local
                                                       # paths), remove, copyFiles (from the repo), files, patch
                                                       # (single keys of a .json/.toml/.properties), options
    python tools/bench/bench.py report <batch name>    # docs/benchmarks/<batch name>.md
    python tools/bench/bench.py serve                  # the bench server alone, to look around by hand
    python tools/bench/bench.py play [folder]          # read a /cakebench start ... stop recording made while playing

A batch starts the local server, then for each mod set and repeat: resets the bench instance to the pack's mods and
configs, applies the set (mods added/removed, config files), launches it through Prism (which joins the server), and
waits for the CakeBench mod to write summary.json and quit. Everything downloaded or generated stays in
tools/bench/work/ (git-ignored); nothing here ships in the pack.

Synthetic scenes approximate Monumenta: they pick candidates, and the final set is confirmed on Monumenta itself.
"""
import argparse
import datetime
import hashlib
import json
import os
import pathlib
import re
import shutil
import statistics
import subprocess
import sys
import threading
import time
import urllib.request
import zipfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
BENCH = ROOT / "tools" / "bench"
WORK = BENCH / "work"
CACHE = WORK / "cache"
SERVER = WORK / "server"
RESULTS = WORK / "results"
JDK_SRC = pathlib.Path("C:/Program Files/Java/jdk-17")
JDK = WORK / "jdk17"
SERVER_JAVA = pathlib.Path("C:/Program Files/Java/jdk-21/bin/java.exe")
PRISM = ROOT.parents[1] / "prismlauncher.exe"
INSTANCE_NAME = "Cakedition Bench"  # our pack; another pack gets its own instance (setup --instance, a set's "base")


def instance_dir(name=INSTANCE_NAME):
    return ROOT.parent / name


def mc_dir(name=INSTANCE_NAME):
    return instance_dir(name) / ".minecraft"


def state_dir(name=INSTANCE_NAME):
    """The instance's mods/ + config/ + options.txt after priming: every run of that base starts from it."""
    if name == INSTANCE_NAME:
        return WORK / "instance-state"
    return WORK / ("instance-state-" + re.sub(r"[^a-z0-9]+", "-", name.lower()).strip("-"))

PORT = 25599
UA = {"User-Agent": "Monumenta-Cakedition bench (github.com/HarrytheCake/Monumenta-Cakedition)"}

MC_VERSION, LOADER, INSTALLER = "1.20.4", "0.18.6", "1.1.2"
SERVER_MODS = {  # Modrinth CDN, pinned; fake players come from CakeBench's /cbbot (Carpet's crash the 1.20.4 server)
    "fabric-api-0.97.3+1.20.4.jar": "https://cdn.modrinth.com/data/P7dR8mSH/versions/BPX6fK06/fabric-api-0.97.3%2B1.20.4.jar",
}
# Low tier: the client on 4 performance cores (one thread each), the server on the efficiency cores (i7-14700HX).
CLIENT_AFFINITY = 0x55
SERVER_AFFINITY = 0xFFF0000

# Scene spots: 2000 blocks apart, so no scene is in view of another.
SCENES = [
    {"name": "normal", "x": 0.5, "y": 123, "z": 0.5, "yaw": 0, "pitch": 15},
    {"name": "mobs", "x": 2000.5, "y": 127, "z": 0.5, "yaw": 0, "pitch": 25},
    {"name": "market", "x": 3994.5, "y": 125, "z": -11.5, "yaw": 90, "pitch": 15},  # east of the shelves
    {"name": "players", "x": 6000.5, "y": 125, "z": 0.5, "yaw": 0, "pitch": 20},
    {"name": "mixed", "x": 8000.5, "y": 127, "z": 0.5, "yaw": 0, "pitch": 25},
]


# --- helpers ---------------------------------------------------------------------------------------------------

def fetch(url):
    with urllib.request.urlopen(urllib.request.Request(url, headers=UA)) as r:
        return r.read()


def cached(url, name=None):
    CACHE.mkdir(parents=True, exist_ok=True)
    path = CACHE / (name or hashlib.sha256(url.encode()).hexdigest()[:24])
    if not path.exists():
        path.write_bytes(fetch(url))
    return path


def modrinth_version(version_id):
    v = json.loads(fetch(f"https://api.modrinth.com/v2/version/{version_id}"))
    f = next(f for f in v["files"] if f["primary"]) if any(f["primary"] for f in v["files"]) else v["files"][0]
    data = cached(f["url"], f["filename"]).read_bytes()
    if hashlib.sha512(data).hexdigest() != f["hashes"]["sha512"]:
        sys.exit(f"{f['filename']}: sha512 mismatch")
    return CACHE / f["filename"]


POWERSHELL = pathlib.Path(os.environ.get("SystemRoot", "C:/Windows")) / "System32/WindowsPowerShell/v1.0/powershell.exe"


def ps(command):
    return subprocess.run([str(POWERSHELL), "-NoProfile", "-Command", command], capture_output=True, text=True)


def set_affinity(pid, mask):
    ps(f"(Get-Process -Id {pid}).ProcessorAffinity = {mask}")


def game_pids():
    """javaw processes started from the bench JDK (so the dev and test instances are never touched)."""
    out = ps(f"Get-Process javaw -ErrorAction SilentlyContinue | Where-Object {{ $_.Path -like '{JDK}*' }} "
             f"| ForEach-Object {{ $_.Id }}").stdout
    return [int(x) for x in out.split()]


# --- setup -----------------------------------------------------------------------------------------------------

def setup_server():
    SERVER.mkdir(parents=True, exist_ok=True)
    jar = SERVER / "fabric-server-launch.jar"
    if not jar.exists():
        jar.write_bytes(fetch(f"https://meta.fabricmc.net/v2/versions/loader/{MC_VERSION}/{LOADER}/{INSTALLER}/server/jar"))
    if (SERVER / "mods").exists():
        shutil.rmtree(SERVER / "mods")
    (SERVER / "mods").mkdir()
    for name, url in SERVER_MODS.items():
        shutil.copy(cached(url, name), SERVER / "mods" / name)
    shutil.copy(bench_jar(), SERVER / "mods" / bench_jar().name)
    (SERVER / "eula.txt").write_text("eula=true\n")
    (SERVER / "server.properties").write_text("\n".join([
        f"server-port={PORT}", "server-ip=127.0.0.1", "online-mode=false", "enforce-secure-profile=false",
        "spawn-protection=0", "view-distance=12", "simulation-distance=12", "max-players=100",
        # spawn-animals/spawn-npcs=false would delete the scene's animals and villagers; doMobSpawning stops spawning
        "level-seed=cakedition-bench", "difficulty=easy", "spawn-monsters=true", "spawn-animals=true",
        "spawn-npcs=true", "allow-flight=true", "motd=Cakedition bench", "sync-chunk-writes=false",
        # Carpet looks up each fake player's profile from Mojang on the server thread; a slow lookup isn't a crash
        "max-tick-time=-1", ""]))
    write_datapack(SERVER / "world" / "datapacks" / "cakebench")


def write_datapack(dp):
    fn = dp / "data" / "cakebench" / "functions"
    fn.mkdir(parents=True, exist_ok=True)
    (dp / "pack.mcmeta").write_text(json.dumps({"pack": {"pack_format": 26, "description": "Cakedition bench scenes"}}))
    tags = dp / "data" / "minecraft" / "tags" / "functions"
    tags.mkdir(parents=True, exist_ok=True)
    (tags / "tick.json").write_text(json.dumps({"values": ["cakebench:tick"]}))

    mobs = ["zombie", "skeleton", "husk", "stray", "vindicator", "pillager", "piglin", "wither_skeleton"]
    armor = '[{id:"minecraft:iron_boots",Count:1b},{id:"minecraft:iron_leggings",Count:1b},' \
            '{id:"minecraft:iron_chestplate",Count:1b},{id:"minecraft:iron_helmet",Count:1b}]'

    def mob(kind, x, y, z, i):
        return (f'summon minecraft:{kind} {x} {y} {z} {{NoAI:1b,PersistenceRequired:1b,Silent:1b,Invulnerable:1b,Tags:["cb"],'
                f'CustomName:\'"Elite {kind.title()} {i}"\',CustomNameVisible:1b,ArmorItems:{armor},'
                f'HandItems:[{{id:"minecraft:iron_sword",Count:1b}},{{}}]}}')

    def sign(x, y, z, i, rotation=8):
        lines = [f"Shop #{i}", f"{(i * 7) % 64 + 1}x Hyper Item", f"{(i * 13) % 900 + 10} CXP", "Sold by Market"]
        msgs = ",".join("'" + json.dumps({"text": t}) + "'" for t in lines)
        return f"setblock {x} {y} {z} minecraft:oak_sign[rotation={rotation}]{{front_text:{{messages:[{msgs}]}}}}"

    # normal: a grass platform with a few animals, chests and signs, open to the terrain around it
    c = ["fill -15 120 -15 15 120 15 minecraft:grass_block", "fill -15 121 -15 15 130 15 minecraft:air"]
    animals = ["cow", "sheep", "pig", "chicken", "villager"]
    for i in range(20):
        x, z = -12 + (i % 5) * 6, -12 + (i // 5) * 6
        c.append(f"summon minecraft:{animals[i % 5]} {x} 121 {z} {{NoAI:1b,PersistenceRequired:1b,Silent:1b,Invulnerable:1b,Tags:[\"cb\"]}}")
    for i in range(15):
        c.append(f"setblock {-14 + i * 2} 121 14 minecraft:chest[facing=north]")
        c.append(sign(-14 + i * 2, 121, -14, i, 0))
    (fn / "build_normal.mcfunction").write_text("\n".join(c) + "\n")

    # mobs: 300 armored, named mobs in an arena with stone pillars (something for culling to hide behind)
    c = ["fill 1980 120 -20 2020 120 20 minecraft:stone_bricks", "fill 1980 121 -20 2020 135 20 minecraft:air"]
    for i in range(30):
        px, pz = 1983 + (i % 6) * 7, -17 + (i // 6) * 8
        c.append(f"fill {px} 121 {pz} {px + 1} 127 {pz + 1} minecraft:stone_bricks")
    n = 0
    for gx in range(20):
        for gz in range(15):
            x, z = 1981.5 + gx * 2, -17.5 + gz * 2.5
            c.append(mob(mobs[n % len(mobs)], x, 121, z, n))
            n += 1
    (fn / "build_mobs.mcfunction").write_text("\n".join(c) + "\n")

    # market: a closed, lit room with 600 barrels in shelves and 400 signs with text
    c = ["fill 3965 120 -35 4015 130 15 minecraft:air",
         "fill 3965 120 -35 4015 120 15 minecraft:polished_andesite",
         "fill 3965 121 -35 4015 128 -35 minecraft:stone_bricks", "fill 3965 121 15 4015 128 15 minecraft:stone_bricks",
         "fill 3965 121 -35 3965 128 15 minecraft:stone_bricks", "fill 4015 121 -35 4015 128 15 minecraft:stone_bricks",
         "fill 3965 129 -35 4015 129 15 minecraft:glowstone"]
    n = 0
    for row in range(10):
        z = -30 + row * 4
        c.append(f"fill 3970 121 {z} 3989 123 {z} minecraft:barrel[facing=up]")  # 20 x 3 = 60 barrels per row
        for i in range(20):
            c.append(sign(3970 + i, 124, z, n))  # one on top of each column
            c.append(sign(3970 + i, 121, z + 1, n + 1, 0))  # one in the aisle
            n += 2
    (fn / "build_market.mcfunction").write_text("\n".join(c) + "\n")

    # players: a platform for 50 fake players (spawned from the console by the driver; they don't persist)
    c = ["fill 5980 120 -20 6020 120 20 minecraft:smooth_stone", "fill 5980 121 -20 6020 135 20 minecraft:air"]
    (fn / "build_players.mcfunction").write_text("\n".join(c) + "\n")

    # mixed: smaller versions of mobs, market and players together, plus particles every tick
    c = ["fill 7980 120 -20 8020 120 20 minecraft:stone_bricks", "fill 7980 121 -20 8020 135 20 minecraft:air"]
    n = 0
    for gx in range(10):
        for gz in range(10):
            c.append(mob(mobs[n % len(mobs)], 7981.5 + gx * 2, 121, -17.5 + gz * 2, n))
            n += 1
    for row in range(5):
        z = 5 + row * 3
        c.append(f"fill 7982 121 {z} 8001 122 {z} minecraft:barrel[facing=up]")  # 40 barrels per row
        for i in range(15):
            c.append(sign(7982 + i, 123, z, 1000 + row * 15 + i))
            c.append(sign(7982 + i, 121, z + 1, 2000 + row * 15 + i, 0))
    (fn / "build_mixed.mcfunction").write_text("\n".join(c) + "\n")

    # entities in their own function, so a scene that lost them can be re-summoned without rebuilding it
    for build in list(fn.glob("build_*.mcfunction")):
        lines = build.read_text().splitlines()
        build.write_text("\n".join(l for l in lines if not l.startswith("summon ")) + "\n")
        summons = [l for l in lines if l.startswith("summon ")]
        if summons:
            (fn / build.name.replace("build_", "summon_")).write_text("\n".join(summons) + "\n")

    (fn / "tick.mcfunction").write_text(
        "execute if entity @a[x=7950,y=0,z=-50,dx=100,dy=300,dz=100] run particle minecraft:flame 8000 124 0 12 2 12 0.02 40 normal\n"
        "execute if entity @a[x=7950,y=0,z=-50,dx=100,dy=300,dz=100] run particle minecraft:crit 8000 124 0 12 2 12 0.2 30 normal\n"
        "execute if entity @a[x=7950,y=0,z=-50,dx=100,dy=300,dz=100] run particle minecraft:enchanted_hit 8000 124 0 12 2 12 0.2 30 normal\n")


def install_pack_file(mrpack, dest):
    """What a launcher does with a pack file: pack defaults (optional files off), then the overrides."""
    z = zipfile.ZipFile(mrpack)
    index = json.loads(z.read("modrinth.index.json"))
    for f in index["files"]:
        if f["env"]["client"] != "required":
            continue
        data = cached(f["downloads"][0], f["hashes"]["sha512"][:32]).read_bytes()
        if hashlib.sha512(data).hexdigest() != f["hashes"]["sha512"]:
            sys.exit(f"{f['path']}: sha512 mismatch")
        (dest / f["path"]).parent.mkdir(parents=True, exist_ok=True)
        (dest / f["path"]).write_bytes(data)
    for n in z.namelist():
        if n.startswith("overrides/") and not n.endswith("/"):
            p = dest / n[len("overrides/"):]
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_bytes(z.read(n))


def setup_instance(mrpack, name=INSTANCE_NAME, disable_override_mods=False):
    inst, mc = instance_dir(name), mc_dir(name)
    if inst.exists():
        shutil.rmtree(inst)
    mc.mkdir(parents=True)
    install_pack_file(mrpack, mc)
    z = zipfile.ZipFile(mrpack)
    if disable_override_mods:  # jars a pack bundles itself (not downloads): off, as a player could switch them off
        for n in z.namelist():
            if n.startswith("overrides/mods/") and n.endswith(".jar"):
                jar = mc / "mods" / n.rsplit("/", 1)[1]
                jar.replace(jar.with_name(jar.name + ".disabled"))
                print(f"  disabled {jar.name}")
    # the pack's own Fabric Loader version (ours is the dev instance's)
    loader = json.loads(z.read("modrinth.index.json"))["dependencies"].get("fabric-loader")
    components = json.loads((ROOT / "mmc-pack.json").read_text())
    for c in components["components"]:
        if c["uid"] == "net.fabricmc.fabric-loader" and loader:
            c["version"] = c["cachedVersion"] = loader
    (inst / "mmc-pack.json").write_text(json.dumps(components, indent=4))
    javaw = (JDK / "bin" / "javaw.exe").as_posix()
    (inst / "instance.cfg").write_text("\n".join([
        "[General]", "ConfigVersion=1.2", "InstanceType=OneSix", f"name={name}", "iconKey=default",
        "OverrideJavaLocation=true", f"JavaPath={javaw}", "OverrideMemory=true", "MinMemAlloc=2048", "MaxMemAlloc=4096",
        "OverrideConsole=true", "ShowConsole=false", "ShowConsoleOnError=false", "AutoCloseConsole=true",
        "OverrideGameTime=true", "ShowGameTime=false", "RecordGameTime=false", ""]))  # CakeBench joins by itself
    shutil.copy(bench_jar(), mc / "mods" / bench_jar().name)


def bench_jar():
    # cakebench-<version>.jar = the Fabric 1.20.4 build (the multiloader build also writes cakebench-<loader>-<mc>-*.jar)
    return sorted((BENCH / "mod" / "build" / "libs").glob("cakebench-[0-9]*.jar"))[-1]


def cmd_setup(args):
    # A running Prism forgets the instance once it's deleted and rebuilt, so `--launch` finds nothing.
    if "prismlauncher.exe" in subprocess.run(["tasklist"], capture_output=True, text=True).stdout.lower():
        sys.exit("Close Prism Launcher first: it loses track of the instance this rebuilds, so the priming launch fails.")
    if not JDK.exists():
        shutil.copytree(JDK_SRC, JDK)  # its own copy, so the GPU preference only hits the bench
    setup_server()
    # ours: build the current pack/ first (python tools/mrpack.py) and pass mrpack/Monumenta-Cakedition-<version>.mrpack
    mrpack = pathlib.Path(args.mrpack) if args.mrpack else cached(
        "https://github.com/HarrytheCake/Monumenta-Cakedition/releases/download/v2.2.2/Monumenta-Cakedition-2.2.2.mrpack",
        "Monumenta-Cakedition-2.2.2.mrpack")
    name, mc, state = args.instance, mc_dir(args.instance), state_dir(args.instance)
    setup_instance(mrpack, name, args.disable_override_mods)
    print(f"Instance '{name}' ready; restart Prism if it is open so it lists the instance.")
    # priming run: yosbr copies the shipped defaults in, mods write their configs; that state is every run's start
    with Server() as server:
        run_client(server, {"run": "prime" if name == INSTANCE_NAME else f"prime-{state.name}", "scenes": []},
                   timeout=600, instance=name)
    if state.exists():
        shutil.rmtree(state)
    for part in ["mods", "config"]:
        shutil.copytree(mc / part, state / part)
    opts = (mc / "options.txt").read_text(encoding="utf-8")
    # bench-wide options, the same for every pack: don't open the pause menu when another window takes focus, and no
    # FPS cap or vsync (a cap measures the cap, not the pack; ours ships 260 = unlimited, Deepa's pack ships 120)
    for line in ["pauseOnLostFocus:false", "maxFps:260", "enableVsync:false"]:
        opts = set_option(opts, line)
    (state / "options.txt").write_text(opts, encoding="utf-8")
    print(f"Primed; baseline state saved in {state}.")


def set_option(opts, line):
    """options.txt text with the line "key:value" set (replaced, or added if missing)."""
    key = line.split(":", 1)[0]
    if re.search(rf"^{re.escape(key)}:", opts, flags=re.M):
        return re.sub(rf"^{re.escape(key)}:.*$", lambda _: line, opts, flags=re.M)
    return opts.rstrip("\n") + "\n" + line + "\n"


def set_gpu(mode):
    """Windows' per-app GPU choice for the bench's own Java: igpu = the Intel GPU (low tier), dgpu = the NVIDIA one."""
    key = r"HKCU:\Software\Microsoft\DirectX\UserGpuPreferences"
    exe = str(JDK / "bin" / "javaw.exe").replace("/", "\\")
    if mode in ("igpu", "dgpu"):
        r = ps(f"New-Item -Path '{key}' -Force | Out-Null; "
               f"Set-ItemProperty -Path '{key}' -Name '{exe}' -Value 'GpuPreference={1 if mode == 'igpu' else 2};'")
    else:
        r = ps(f"Remove-ItemProperty -Path '{key}' -Name '{exe}' -ErrorAction SilentlyContinue")
    print(r.stdout or r.stderr or f"GPU preference for {exe}: {mode}")


def cmd_gpu(args):
    set_gpu(args.mode)


# --- server ----------------------------------------------------------------------------------------------------

class Server:
    def __init__(self):
        self.proc = None
        self.lines = []
        self.joined = threading.Event()

    def __enter__(self):
        self.proc = subprocess.Popen([str(SERVER_JAVA), "-Xmx3G", "-jar", "fabric-server-launch.jar", "nogui"],
                                     cwd=SERVER, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                                     stderr=subprocess.STDOUT, text=True, encoding="utf-8", errors="replace")
        try:
            return self._start()
        except BaseException:
            self.proc.kill()  # never leave the server running behind a failed start
            raise

    def _start(self):
        set_affinity(self.proc.pid, SERVER_AFFINITY)
        threading.Thread(target=self._read, daemon=True).start()
        self.wait_for(r"Done \(", 600)
        built = (SERVER / "world" / "cakebench-built").exists()
        for c in ["gamerule doDaylightCycle false", "gamerule doWeatherCycle false", "gamerule doMobSpawning false",
                  "gamerule sendCommandFeedback false", "gamerule doFireTick false", "gamerule randomTickSpeed 0",
                  "gamerule mobGriefing false", "gamerule doPatrolSpawning false", "gamerule doTraderSpawning false",
                  "gamerule doInsomnia false", "gamerule fallDamage false", "time set noon", "weather clear", "datapack enable \"file/cakebench\""]:
            self.send(c)
        for s in SCENES:
            x, z = int(s["x"]), int(s["z"])
            self.send(f"forceload add {x - 40} {z - 40} {x + 40} {z + 40}")
            # a build into chunks that aren't loaded yet fails silently, so wait until the whole area is
            for cx, cz in [(x - 40, z - 40), (x + 40, z + 40), (x - 40, z + 40), (x + 40, z - 40)]:
                self.wait_until(f"execute if loaded {cx} 120 {cz}", 300)
            if not built:
                self.send(f"function cakebench:build_{s['name']}")
                time.sleep(2)
        time.sleep(5)  # entity storage loads after the chunk itself
        self.summon_missing()
        self.verify()
        (SERVER / "world" / "cakebench-built").write_text("built\n")
        self.spawn_bots()
        return self

    def wait_until(self, test, timeout):
        """Repeat an `execute if ...` test on the console until it passes."""
        end = time.time() + timeout
        while time.time() < end:
            if self.test(test) is not None:
                return
            time.sleep(1)
        sys.exit(f"server: '{test}' never passed")

    def test(self, test):
        """Run an `execute if ...` test; returns the count when it passes, else None."""
        mark = len(self.lines)
        self.send(test)
        end = time.time() + 5
        while time.time() < end:
            for line in self.lines[mark:]:
                m = re.search(r"Test passed(?:, count: (\d+))?", line)
                if m:
                    return int(m.group(1) or 1)
                if "Test failed" in line:
                    return None
            time.sleep(0.1)
        return None

    # scene -> (box corner x, z) and how many entities it holds (60 x 40 x 60 box from y=110)
    ENTITIES = {"normal": ((-30, -30), 20), "mobs": ((1970, -30), 300), "mixed": ((7970, -30), 100)}

    def count(self, scene):
        (x, z), _ = self.ENTITIES[scene]
        return self.test(f"execute if entity @e[tag=cb,x={x},y=110,z={z},dx=60,dy=40,dz=60]") or 0

    def summon_missing(self):
        """Summoned entities can be lost while a chunk's entity storage is still loading; put back what's missing."""
        for scene, ((x, z), want) in self.ENTITIES.items():
            for _ in range(3):
                if self.count(scene) == want:
                    break
                self.send(f"kill @e[tag=cb,x={x},y=110,z={z},dx=60,dy=40,dz=60]")
                self.send(f"function cakebench:summon_{scene}")
                time.sleep(3)

    def verify(self):
        """Every scene must hold what it was built with; stop rather than measure a half-built scene."""
        problems = []
        for scene, (_, want) in self.ENTITIES.items():
            got = self.count(scene)
            print(f"  scene check: {scene} entities {got}/{want}")
            if got != want:
                problems.append(f"{scene}: {got} entities instead of {want}")
        for pos, block in [("3970 121 -30", "barrel"), ("3989 123 6", "barrel"), ("3989 124 6", "oak_sign"),
                           ("3970 121 7", "oak_sign"), ("1983 127 -17", "stone_bricks"), ("8001 122 17", "barrel"),
                           ("-14 121 14", "chest"), ("6020 120 20", "smooth_stone")]:
            if self.test(f"execute if block {pos} minecraft:{block}") is None:
                problems.append(f"no {block} at {pos}")
        if problems:
            sys.exit("bench world is incomplete (delete tools/bench/work/server/world and run setup):\n  "
                     + "\n  ".join(problems))

    def spawn_bots(self):
        armor = ["diamond_helmet", "diamond_chestplate", "netherite_leggings", "iron_boots"]
        slots = ["armor.head", "armor.chest", "armor.legs", "armor.feet"]
        # names no real account has, so Carpet keeps them as written and gives them default skins
        bots = [(f"zzCakeBench{i:02d}", 5981 + (i % 10) * 4, -17 + (i // 10) * 8) for i in range(50)]
        bots += [(f"zzCakeMixed{i:02d}", 8005 + (i % 5) * 3, -18 + (i // 5) * 3) for i in range(25)]
        for name, x, z in bots:
            self.send(f"cbbot {name} {x} 121 {z}")
        self.wait_for(rf"{bots[-1][0]}\[[^\]]*\] logged in", 60)
        for name, _, _ in bots:
            for slot, item in zip(slots, armor):
                self.send(f"item replace entity {name} {slot} with minecraft:{item}")
            self.send(f"item replace entity {name} weapon.mainhand with minecraft:diamond_sword")

    def _read(self):
        for line in self.proc.stdout:
            self.lines.append(line.rstrip())
            # fake players log in from "[embedded]"; the bench client from a socket address like "/127.0.0.1:50123"
            m = re.search(r"\]: (\w+)\[([^\]]*)\] logged in with entity id", line)
            if m and m.group(2).startswith("/"):
                self.send(f"op {m.group(1)}")
                self.send(f"gamemode spectator {m.group(1)}")
                self.joined.set()

    def wait_for(self, pattern, timeout, fatal=True):
        end = time.time() + timeout
        while time.time() < end:
            self.check()
            if any(re.search(pattern, l, re.I) for l in self.lines[-200:]):
                return True
            time.sleep(0.5)
        if fatal:
            sys.exit(f"server: no '{pattern}' after {timeout}s")
        print(f"  server: no '{pattern}' after {timeout}s, going on")
        return False

    def check(self):
        if self.proc.poll() is not None:
            sys.exit("the bench server stopped; see tools/bench/work/server/logs/latest.log")

    def send(self, command):
        self.proc.stdin.write(command + "\n")
        self.proc.stdin.flush()

    def __exit__(self, *exc):
        self.send("stop")
        try:
            self.proc.wait(120)
        except subprocess.TimeoutExpired:
            self.proc.kill()


# --- runs ------------------------------------------------------------------------------------------------------

def reset_instance(mod_set):
    """The set's base pack (its "base" instance, default ours) as primed, then the set's changes."""
    mc, state = mc_dir(mod_set.get("base", INSTANCE_NAME)), state_dir(mod_set.get("base", INSTANCE_NAME))
    if not state.exists():
        sys.exit(f"set {mod_set['name']}: base '{mod_set.get('base', INSTANCE_NAME)}' isn't set up "
                 f"(bench.py setup --mrpack <file> --instance <name>)")
    for part in ["mods", "config"]:
        if (mc / part).exists():
            shutil.rmtree(mc / part)
        shutil.copytree(state / part, mc / part)
    shutil.copy(state / "options.txt", mc / "options.txt")
    for old in (mc / "mods").glob("cakebench-*.jar"):  # the newest CakeBench build, not the one primed with
        old.unlink()
    shutil.copy(bench_jar(), mc / "mods" / bench_jar().name)
    for prefix in mod_set.get("remove", []):
        hits = [p for p in (mc / "mods").glob("*.jar") if p.name.lower().startswith(prefix.lower())]
        if not hits:
            sys.exit(f"set {mod_set['name']}: no jar starts with '{prefix}'")
        for p in hits:
            p.unlink()
    for version_id in mod_set.get("add", []):
        jar = modrinth_version(version_id)
        shutil.copy(jar, mc / "mods" / jar.name)
    for rel in mod_set.get("jars", []):  # local builds (our mods before they are released), relative to the repo
        jar = ROOT / rel
        if not jar.is_file():
            sys.exit(f"set {mod_set['name']}: {rel} not found (build it first)")
        shutil.copy(jar, mc / "mods" / jar.name)
    for rel, src in mod_set.get("copyFiles", {}).items():  # files taken from the repo, e.g. our shipped Sodium options
        p = mc / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy(ROOT / src, p)
    for rel, content in mod_set.get("files", {}).items():
        p = mc / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(content if isinstance(content, str) else json.dumps(content, indent=2), encoding="utf-8")
    for rel, changes in mod_set.get("patch", {}).items():  # single keys in a primed config, e.g. one Sodium option
        p = mc / rel
        if not p.is_file():
            sys.exit(f"set {mod_set['name']}: patch: {rel} isn't in the primed instance")
        try:
            p.write_text(patch_text(p.name, p.read_text(encoding="utf-8"), changes), encoding="utf-8")
        except ValueError as e:
            sys.exit(f"set {mod_set['name']}: patch {rel}: {e}")
    opts = (mc / "options.txt").read_text(encoding="utf-8")
    for line in mod_set.get("options", []):  # options.txt lines, e.g. "renderDistance:8"
        opts = set_option(opts, line)
    (mc / "options.txt").write_text(opts, encoding="utf-8")


def patch_text(name, text, changes):
    """A config's text with some keys set ({"a.b": value}: a dotted path = nested JSON objects / a TOML table + key).
    .json is re-written (indent 2); .toml and .properties change only the value on the key's line. A key that isn't
    there is an error for .toml (its table layout is the mod's) and is added for .json and .properties."""
    if name.endswith(".json"):
        root = json.loads(text)
        for path, value in changes.items():
            node, parts = root, path.split(".")
            for part in parts[:-1]:
                node = node.setdefault(part, {})
                if not isinstance(node, dict):
                    raise ValueError(f"{path}: {part} isn't an object")
            node[parts[-1]] = value
        return json.dumps(root, indent=2) + "\n"
    if name.endswith(".toml"):
        lines = text.split("\n")
        for path, value in changes.items():
            table, key = path.rsplit(".", 1) if "." in path else ("", path)
            current, hit = "", None
            for i, line in enumerate(lines):
                header = re.match(r"\s*\[([^\[\]]+)\]\s*$", line)
                if header:
                    current = header.group(1).strip()
                elif current == table and re.match(rf"\s*{re.escape(key)}\s*=", line):
                    hit = i
                    break
            if hit is None:
                raise ValueError(f"{path}: no such key")
            indent = re.match(r"[ \t]*", lines[hit]).group(0)
            end = "\r" if lines[hit].endswith("\r") else ""
            lines[hit] = f"{indent}{key} = {json.dumps(value)}{end}"  # TOML writes booleans, numbers, "strings" like JSON
        return "\n".join(lines)
    if name.endswith(".properties"):
        for path, value in changes.items():
            raw = str(value).lower() if isinstance(value, bool) else str(value)
            if re.search(rf"^{re.escape(path)}\s*=", text, flags=re.M):
                text = re.sub(rf"^{re.escape(path)}\s*=.*$", lambda _: f"{path}={raw}", text, flags=re.M)
            else:
                text = text.rstrip("\n") + f"\n{path}={raw}\n"
        return text
    raise ValueError("only .json, .toml and .properties can be patched (use files or copyFiles for the rest)")


def run_client(server, plan, timeout, instance=INSTANCE_NAME):
    out_dir = RESULTS / plan.get("batch", "setup")
    plan = {"out": str(out_dir), "server": f"127.0.0.1:{PORT}", "settleSeconds": 15, "warmupSeconds": 10, "measureSeconds": 30,
            "turnDegreesPerSecond": 6, **plan}
    mc = mc_dir(instance)
    (mc / "config" / "cakebench").mkdir(parents=True, exist_ok=True)
    (mc / "config" / "cakebench" / "plan.json").write_text(json.dumps(plan, indent=2))
    summary = out_dir / plan["run"] / "summary.json"
    if summary.exists():
        summary.unlink()
    if server:
        server.joined.clear()
    subprocess.Popen([str(PRISM), "--launch", instance])
    end, pinned = time.time() + timeout, set()
    while time.time() < end:
        if server and server.proc.poll() is not None:
            for pid in game_pids():
                ps(f"Stop-Process -Id {pid} -Force")
            server.check()
        for pid in game_pids():
            if pid not in pinned:
                set_affinity(pid, CLIENT_AFFINITY)
                pinned.add(pid)
        if summary.exists() and not game_pids():
            return json.loads(summary.read_text())
        time.sleep(2)
    for pid in game_pids():
        ps(f"Stop-Process -Id {pid} -Force")
    print(f"  {plan['run']}: timed out after {timeout}s")
    return None


def cmd_batch(args):
    sets = json.loads(pathlib.Path(args.sets).read_text(encoding="utf-8"))
    batch = args.name or f"{datetime.date.today().isoformat()}-{pathlib.Path(args.sets).stem}"
    measure, warmup = sets.get("measureSeconds", 30), sets.get("warmupSeconds", 10)
    # per-phase GPU/CPU time: a breakdown batch of its own, since the queries cost a little FPS
    gpu_timers = args.gpu_timers or sets.get("gpuTimers", False)
    spark = args.spark or sets.get("spark", False)
    per_run = 90 + len(SCENES) * (warmup + measure)
    # a cool laptop boosts harder: the first run of a batch only warms it up and isn't reported
    all_sets = [{"name": "_warmup", "why": "warms the laptop up; not reported"}] + sets["sets"]
    repeats = {s["name"]: s.get("repeats", args.repeats) for s in all_sets}  # a set may ask for more
    total = sum(repeats.values()) * per_run
    print(f"Batch {batch}: {len(all_sets)} sets, {sum(repeats.values())} runs, about {total / 3600:.1f} h")
    # "interleave": A B C A B C instead of A A A B B B, so a slow drift (heat, background load) hits every set alike
    if sets.get("interleave"):
        order = [(all_sets[0], 1)] + [(s, r) for r in range(1, max(repeats.values()) + 1)
                                      for s in all_sets[1:] if r <= repeats[s["name"]]]
    else:
        order = [(s, r) for s in all_sets for r in range(1, repeats[s["name"]] + 1)]
    with Server() as server:
        for s, r in order:
            run = f"{s['name']}#{r}"
            if (RESULTS / batch / run / "summary.json").exists():
                continue  # resume a stopped batch
            reset_instance(s)
            power = power_state()
            print(f"  {run} ({power}) ...", flush=True)
            result = run_client(server, {"batch": batch, "run": run, "scenes": SCENES, "measureSeconds": measure,
                                         "warmupSeconds": warmup, "gpuTimers": gpu_timers, "spark": spark,
                                         "notes": {"set": s, "power": power, "gpuTimers": gpu_timers,
                                                   "spark": spark}},
                                timeout=per_run + 300, instance=s.get("base", INSTANCE_NAME))
            if result:
                print("   ", {k: v["avgFps"] for k, v in result["scenes"].items()},
                      *(["FLAGGED: " + "; ".join(flags(result))] if flags(result) else []))
    print(f"Done. python tools/bench/bench.py report {batch}")


def cmd_live(args):
    """Runs on a real server (e.g. the Monumenta Market): no local server, no commands; the character stays where it
    logged out and only turns the camera. Per GPU tier: a discarded warm-up run, then the sets in turn (A B A B), so
    the live scene's changes (players coming and going) hit every set alike. Leaves the GPU preference on igpu."""
    sets = json.loads(pathlib.Path(args.sets).read_text(encoding="utf-8"))
    batch = args.name or f"{datetime.date.today().isoformat()}-live-{pathlib.Path(args.sets).stem}"
    settle, warmup, measure = args.settle, args.warmup, args.measure
    per_run = 90 + settle + warmup + measure
    tiers = args.tiers.split(",")
    order = ([] if args.no_warmup_run else [(sets["sets"][0], "_warmup", 1)]) + \
        [(s, s["name"], r) for r in range(1, args.repeats + 1) for s in sets["sets"]]
    per_run += 30 if args.spark else 0  # spark saves the profile before the game quits
    print(f"Live batch {batch} on {args.server}: {len(tiers)} tiers x {len(order)} runs, "
          f"about {len(tiers) * len(order) * per_run / 60:.0f} min")
    try:
        for tier in tiers:
            set_gpu(tier)
            for s, name, r in order:
                run = f"_{tier}-warmup#1" if name == "_warmup" else f"{tier}-{name}#{r}"
                if (RESULTS / batch / run / "summary.json").exists():
                    continue  # resume a stopped batch
                reset_instance(s)
                power = power_state()
                print(f"  {run} ({power}) ...", flush=True)
                result = run_client(None, {"batch": batch, "run": run, "server": args.server, "live": True,
                                           "scenes": [{"name": "market", "x": 0, "y": 0, "z": 0, "yaw": 0, "pitch": 0}],
                                           "settleSeconds": settle, "warmupSeconds": warmup, "measureSeconds": measure,
                                           "gpuTimers": args.gpu_timers, "spark": args.spark,
                                           "notes": {"set": s, "tier": tier, "power": power,
                                                     "gpuTimers": args.gpu_timers, "spark": args.spark}},
                                    timeout=per_run + 300, instance=s.get("base", INSTANCE_NAME))
                if result:
                    m = result["scenes"].get("market", {})
                    print(f"    {result['renderer']}: avg {m.get('avgFps')} FPS, 1% low {m.get('onePercentLowFps')}, "
                          f"{m.get('playersNearby')} players near, at {m.get('position')} in {m.get('dimension')}",
                          *(["FLAGGED: " + "; ".join(flags(result))] if flags(result) else []))
    finally:
        set_gpu("igpu")
    print(f"Done. python tools/bench/bench.py report {batch}")


def cmd_serve(args):
    """The bench server with every scene and fake player, for looking around by hand; stops when work/stop exists."""
    stop = WORK / "stop"
    stop.unlink(missing_ok=True)
    with Server():
        print(f"Bench server up on 127.0.0.1:{PORT}. Scenes (use /tp in game):")
        for s in SCENES:
            print(f"  {s['name']}: /tp @s {s['x']} {s['y']} {s['z']} {s['yaw']} {s['pitch']}")
        print(f"Create {stop} to stop it.", flush=True)
        while not stop.exists():
            time.sleep(2)
    stop.unlink(missing_ok=True)


def power_state():
    """'AC 100%' or 'battery 63%': a laptop on battery throttles, so such runs aren't comparable."""
    out = ps("Add-Type -AssemblyName System.Windows.Forms; $p = [System.Windows.Forms.SystemInformation]::PowerStatus; "
             "\"$($p.PowerLineStatus) $([int]($p.BatteryLifePercent * 100))\"").stdout.split()
    if len(out) < 2:
        return "unknown"
    return f"{'AC' if out[0] == 'Online' else 'battery'} {out[1]}%"


def flags(result):
    """Reasons a run can't be compared with the others."""
    out = []
    power = result.get("notes", {}).get("power", "")
    if power and not power.startswith("AC"):
        out.append(f"power: {power}")
    for name, sc in result["scenes"].items():
        if sc.get("unfocusedFrames") or sc.get("minimizedFrames"):
            out.append(f"{name}: window unfocused {sc.get('unfocusedFrames', 0)} / minimized "
                       f"{sc.get('minimizedFrames', 0)} of {sc['frames']} frames")
    return out


# --- report ----------------------------------------------------------------------------------------------------

def cmd_report(args):
    base = RESULTS / args.batch
    runs, flagged = {}, []
    for summary in sorted(base.glob("*/summary.json")):
        s = json.loads(summary.read_text())
        if s["run"].startswith("_"):
            continue
        if flags(s):
            flagged.append((s["run"], flags(s)))
            continue  # left out of the medians
        runs.setdefault(s["run"].split("#")[0], []).append(s)
    if not runs:
        sys.exit(f"no results in {base}")
    first = next(iter(runs.values()))[0]
    found = {sc for rs in runs.values() for r in rs for sc in r["scenes"]}
    scenes = [s["name"] for s in SCENES if s["name"] in found] + sorted(found - {s["name"] for s in SCENES})
    live = any(r["notes"].get("tier") for rs in runs.values() for r in rs)

    def baseline_of(name):  # "dgpu-fo-settings" is compared with "dgpu-baseline"
        tier = name.split("-", 1)[0] + "-" if name.startswith(("igpu-", "dgpu-")) else ""
        return None if name == tier + "baseline" else runs.get(tier + "baseline")

    def med(rs, scene, key):
        vals = [r["scenes"][scene][key] for r in rs if scene in r["scenes"]]
        return statistics.median(vals) if vals else None

    lines = [f"# Benchmark {args.batch}", "",
             f"- Renderer: {first['renderer']} ({first['glVersion']})",
             f"- Java {first['java']}, heap {first['maxHeapMB']} MB, {first['cpus']} CPUs visible to the game",
             f"- Render distance {first['renderDistance']}, graphics {first['graphics']}, max FPS {first['maxFps']}",
             ("- Live server (`bench.py live`): the character stands still and only turns; medians over repeats; "
              if live else "- Scenes are synthetic (tools/bench/bench.py); medians over repeats; ")
             + "1% low = average FPS of the slowest 1% of frames.", ""]
    if live:
        lines += ["| Set | GPU | players nearby (per run) | position |", "|---|---|---|---|"]
        for name, rs in runs.items():
            m = [r["scenes"].get("market", {}) for r in rs]
            lines.append(f"| {name} | {rs[0]['renderer']} | {', '.join(str(x.get('playersNearby')) for x in m)} | "
                         f"{m[0].get('position')} ({m[0].get('dimension')}) |")
        lines.append("")
    for key, title in [("avgFps", "Average FPS"), ("onePercentLowFps", "1% low FPS"), ("maxFrameMs", "Worst frame (ms)")]:
        lines += [f"## {title}", "", "| Set | runs | " + " | ".join(scenes) + " |",
                  "|---|---|" + "---|" * len(scenes)]
        for name, rs in runs.items():
            cells = []
            for sc in scenes:
                v = med(rs, sc, key)
                cell = "–" if v is None else f"{v:g}"
                baseline = baseline_of(name)
                if baseline and v is not None and key != "maxFrameMs":
                    b = med(baseline, sc, key)
                    if b:
                        cell += f" ({(v - b) / b * 100:+.0f}%)"
                cells.append(cell)
            lines.append(f"| {name} | {len(rs)} | " + " | ".join(cells) + " |")
        lines.append("")
    lines += gpu_report(runs, scenes)
    if flagged:
        lines += ["## Left out", ""] + [f"- {run}: {'; '.join(why)}" for run, why in flagged] + [""]
    lines += ["## Sets", ""]
    for name, rs in runs.items():
        s = rs[0]["notes"].get("set", {})
        lines.append(f"- **{name}**: {s.get('why', '')} "
                     f"{'add ' + ', '.join(s['add']) if s.get('add') else ''} "
                     f"{'remove ' + ', '.join(s['remove']) if s.get('remove') else ''}".rstrip())
    out = ROOT / "docs" / "benchmarks" / f"{args.batch}.md"
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(out.relative_to(ROOT).as_posix())


def cmd_play(args):
    """A recording made while playing (CakeBench 0.5.0+: /cakebench start [name] ... /cakebench stop): frame times,
    the costliest render phases and, if spark was installed, where the render thread's CPU time went by mod.
    The folder is a recording, or anything above one (an instance's .minecraft): then the newest recording in it."""
    folder = pathlib.Path(args.folder) if args.folder else ROOT / ".minecraft"
    if not (folder / "summary.json").exists():
        found = sorted(folder.glob("**/cakebench-results/play/*/summary.json")) + sorted(folder.glob("play/*/summary.json")) + sorted(folder.glob("*/summary.json"))
        if not found:
            sys.exit(f"no recording under {folder} (looked for cakebench-results/play/*/summary.json)")
        folder = max(found, key=lambda f: f.stat().st_mtime).parent
    s = json.loads((folder / "summary.json").read_text(encoding="utf-8"))
    r = s["scenes"]["play"]
    print(f"{folder.name}: {r['seconds']} s on {s['renderer']}, Java {s['java']}, heap {s['maxHeapMB']} MB, "
          f"render distance {s['renderDistance']}")
    print(f"  avg {r['avgFps']} FPS, 1% low {r['onePercentLowFps']}, median frame {r['medianFrameMs']} ms, "
          f"worst {r['maxFrameMs']} ms, {r['framesOver100ms']} frames over 100 ms")
    where = f"; ended at {r['position']} in {r['dimension']} with {r['playersNearby']} players near" if 'position' in r else ""
    print(f"  GC {r['gcCount']}x / {r['gcMillis']} ms, heap peak {r['heapPeakMB']} MB{where}")
    noted = [f"{r[k]} {what}" for k, what in [("unfocusedFrames", "unfocused"), ("minimizedFrames", "minimized"),
                                              ("screenFrames", "with a menu open")] if r.get(k)]
    if noted:
        print(f"  of {r['frames']} frames: " + ", ".join(noted))
    phases = r.get("gpu", {}).get("phases", {})
    if phases:
        print(f"\nRender phases, ms per frame (GPU / CPU; the larger one is what that phase costs):")
        for name, v in sorted(phases.items(), key=lambda kv: -max(kv[1]["gpuMs"], kv[1]["cpuMs"]))[:args.top]:
            print(f"  {v['gpuMs']:7.2f} / {v['cpuMs']:7.2f}  {name}")
        g = r["gpu"]
        print(f"  ({g['framesRead']} frames read back, {g['framesDropped']} dropped)")
    profile = folder / "play.sparkprofile"
    if profile.exists():
        import sparkprofile
        threads, class_sources, method_sources = sparkprofile.read(str(profile))
        match = [t for t in threads if t["name"] == args.thread]
        if not match:
            print(f"\nspark: no thread '{args.thread}'; threads: {', '.join(t['name'] for t in threads)}")
            return
        total, by_mod, by_method = sparkprofile.breakdown(match[0], class_sources, method_sources)
        print(f"\nspark, {args.thread}: {total / 1000:.1f} s sampled. By mod (self time):")
        for mod, ms in sorted(by_mod.items(), key=lambda kv: -kv[1])[:args.top]:
            print(f"  {ms / total * 100:5.1f}%  {mod}")
        print("Top methods (self time):")
        for m, ms in sorted(by_method.items(), key=lambda kv: -kv[1])[:args.top]:
            print(f"  {ms / total * 100:5.1f}%  {m}")
    else:
        print("\n(no spark profile in this recording)")


def gpu_report(runs, scenes, rows=15):
    """Per scene: the phases with the most GPU time, 'GPU / CPU' ms per frame for each set (medians over repeats)."""
    if not any("gpu" in sc for rs in runs.values() for r in rs for sc in r["scenes"].values()):
        return []
    lines = ["## Time per render phase (GPU timers)", "",
             "> These runs had GPU timer queries on, so their FPS isn't comparable with timed batches. Each cell is",
             "> GPU / CPU ms per frame. A GPU interval also holds time the GPU spent waiting for the CPU: GPU well",
             "> above CPU means the phase is GPU-bound; about equal means the GPU kept up. Approximate on Intel.", ""]
    for sc in scenes:
        def phase(rs, name, key):
            vals = [r["scenes"][sc]["gpu"]["phases"][name][key] for r in rs
                    if "gpu" in r["scenes"].get(sc, {}) and name in r["scenes"][sc]["gpu"]["phases"]]
            return statistics.median(vals) if vals else None
        names = {n for rs in runs.values() for r in rs for n in r["scenes"].get(sc, {}).get("gpu", {}).get("phases", {})}
        if not names:
            continue
        order = sorted(names, key=lambda n: -max(phase(rs, n, "gpuMs") or 0 for rs in runs.values()))[:rows]
        lines += [f"### {sc}", "", "| Phase | " + " | ".join(runs) + " |", "|---|" + "---|" * len(runs)]
        for n in order:
            cells = []
            for rs in runs.values():
                g, c = phase(rs, n, "gpuMs"), phase(rs, n, "cpuMs")
                cells.append("–" if g is None else f"{g:.2f} / {c:.2f}")
            lines.append(f"| `{n}` | " + " | ".join(cells) + " |")
        dropped = sum(r["scenes"][sc]["gpu"]["framesDropped"] for rs in runs.values() for r in rs if "gpu" in r["scenes"].get(sc, {}))
        read = sum(r["scenes"][sc]["gpu"]["framesRead"] for rs in runs.values() for r in rs if "gpu" in r["scenes"].get(sc, {}))
        lines += ["", f"{read} frames read back, {dropped} dropped (results late, or too many sections in one frame).", ""]
    return lines


def main():
    p = argparse.ArgumentParser()
    sub = p.add_subparsers(dest="cmd", required=True)
    s = sub.add_parser("setup")
    s.add_argument("--mrpack")
    s.add_argument("--instance", default=INSTANCE_NAME, help="Prism instance to build (another pack: its own name)")
    s.add_argument("--disable-override-mods", action="store_true",
                   help="switch off the jars the pack file bundles in overrides/mods (not downloads)")
    g = sub.add_parser("gpu")
    g.add_argument("mode", choices=["igpu", "dgpu", "default"])
    b = sub.add_parser("batch")
    b.add_argument("sets")
    b.add_argument("--repeats", type=int, default=1)
    b.add_argument("--name")
    b.add_argument("--gpu-timers", action="store_true", help="per-phase GPU/CPU time (CakeBench GpuTimer)")
    b.add_argument("--spark", action="store_true", help="a spark CPU profile per scene (saved, never uploaded)")
    lv = sub.add_parser("live", help="runs on a real server: no commands, the camera only turns")
    lv.add_argument("sets")
    lv.add_argument("--server", default="server.playmonumenta.com")
    lv.add_argument("--tiers", default="igpu,dgpu", help="igpu = low tier (Intel), dgpu = high tier (NVIDIA)")
    lv.add_argument("--repeats", type=int, default=2)
    lv.add_argument("--settle", type=int, default=40, help="seconds after joining before the warm-up")
    lv.add_argument("--warmup", type=int, default=15)
    lv.add_argument("--measure", type=int, default=60)
    lv.add_argument("--name")
    lv.add_argument("--gpu-timers", action="store_true", help="breakdown run: per-phase GPU/CPU time")
    lv.add_argument("--spark", action="store_true", help="breakdown run: a spark CPU profile (saved, never uploaded)")
    lv.add_argument("--no-warmup-run", action="store_true", help="skip the discarded first run (breakdown runs)")
    sub.add_parser("serve")
    r = sub.add_parser("report")
    r.add_argument("batch")
    pl = sub.add_parser("play", help="read a recording made while playing (/cakebench start ... stop)")
    pl.add_argument("folder", nargs="?", help="a recording, or a folder above one (default: the dev instance)")
    pl.add_argument("--thread", default="Render thread")
    pl.add_argument("--top", type=int, default=15)
    args = p.parse_args()
    {"setup": cmd_setup, "gpu": cmd_gpu, "batch": cmd_batch, "live": cmd_live, "serve": cmd_serve,
     "report": cmd_report, "play": cmd_play}[args.cmd](args)


if __name__ == "__main__":
    main()
