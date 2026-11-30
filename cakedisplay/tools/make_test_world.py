"""Builds "CakeDisplay Test", a single-player world for trying CakeDisplay's health bars by hand (author, 2026-12-01).

A sky platform at y 200 (nothing of the terrain in the way) with every case in rows, each mob NoAI and a sign in front
saying what it tests. The world's datapack "cdtest" builds the arena when the world is first opened and gives:
    /function cdtest:reset   build everything again and go back to the start
    /function cdtest:hurt    every test mob loses 2 health (watch the bars change)
    /function cdtest:heal    every test mob back to full health
Creative mode, cheats on, noon forever, no mob spawning. Players' bars can't be tried here (single player has no
other players): use LAN or a server.

Run (Minecraft closed): python make_test_world.py <template world> <saves folder>
  template: any 1.20.4 world (the dev smoke world, docs/multiloader/smoke-world); its level.dat is edited: name,
  creative + cheats, spawn on the platform, the saved host player removed (you start fresh at the spawn).
"""
import json
import shutil
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import nbt  # noqa: E402  (tools/nbt.py)

TEMPLATE = Path(sys.argv[1])
SAVES = Path(sys.argv[2])
WORLD = SAVES / "CakeDisplay Test"

BASE = 'NoAI:1b,PersistenceRequired:1b,Silent:1b,Tags:["cdtest"{extra}]'
BARE = "ArmorItems:[{},{},{},{}],HandItems:[{},{}]"


def mob(kind, x, z, nbt_extra="", tags="", y=200):
    tag_extra = "".join(f',"{t}"' for t in tags.split(",") if t)
    data = BASE.format(extra=tag_extra) + ("," + nbt_extra if nbt_extra else "")
    return f"summon minecraft:{kind} {x + 0.5} {y} {z + 0.5} {{{data}}}"


def sign(x, z, *lines):
    msgs = [json.dumps(l) for l in (list(lines) + ["", "", "", ""])[:4]]
    text = ",".join("'" + m.replace("'", "\\'") + "'" for m in msgs)
    return f"setblock {x} 200 {z} minecraft:oak_sign[rotation=8]{{front_text:{{messages:[{text}]}}}}"


def name(text, color=None):
    j = {"text": text}
    if color:
        j["color"] = color
    return "CustomName:'" + json.dumps(j) + "'"


setup = [
    "# CakeDisplay test arena (made by cakedisplay/tools/make_test_world.py)",
    "gamerule doDaylightCycle false", "gamerule doWeatherCycle false", "gamerule doMobSpawning false",
    "gamerule mobGriefing false", "gamerule keepInventory true", "gamerule doFireTick false", "time set noon", "weather clear",
    "kill @e[tag=cdtest]",
    "fill -24 199 -12 16 199 66 minecraft:smooth_stone",
    "fill -24 200 -12 16 207 66 minecraft:air",
    "setworldspawn 0 200 -6",
    # the start: a few signs behind you with the functions
    sign(-3, -9, "CakeDisplay test", "look south:", "one row per case"),
    sign(-1, -9, "/function", "cdtest:hurt", "cdtest:heal", "cdtest:reset"),
    sign(1, -9, "/cakedisplay", "= settings", "Which mobs... =", "the new page"),
]
rows = []
# row 1: monsters with different health (husks and wither skeletons: they don't burn in the sun)
z = 4
rows += [
    sign(-10, z - 2, "Husk", "full health", "bar green"),
    mob("husk", -10, z, BARE),
    sign(-6, z - 2, "Husk", "8 / 20 health"),
    mob("husk", -6, z, BARE + ",Health:8f"),
    sign(-2, z - 2, "Husk", "absorption", "(servers don't", "send mobs' abs.)"),
    mob("husk", -2, z, BARE, "cdtest_abs"),
    sign(2, z - 2, "Creeper", "full health"),
    mob("creeper", 2, z),
    sign(6, z - 2, "Spider", "5 / 16 health"),
    mob("spider", 6, z, "Health:5f"),
    sign(10, z - 2, "Wither skeleton", "12 / 20 health"),
    mob("wither_skeleton", 10, z, BARE + ",Health:12f"),
]
# row 2: invisible mobs (the new rules) and a glowing one
z = 11
rows += [
    sign(-10, z - 2, "Invisible", "wears nothing", "= NO bar"),
    mob("husk", -10, z, BARE, "cdtest_inv"),
    sign(-6, z - 2, "Invisible", "+ iron helmet", "= bar,", "purple frame"),
    mob("husk", -6, z, 'ArmorItems:[{},{},{},{id:"minecraft:iron_helmet",Count:1b}],HandItems:[{},{}]', "cdtest_inv"),
    sign(-2, z - 2, "Invisible", "+ holds sword", "= bar,", "purple frame"),
    mob("husk", -2, z, 'ArmorItems:[{},{},{},{}],HandItems:[{id:"minecraft:iron_sword",Count:1b},{}]', "cdtest_inv"),
    sign(2, z - 2, "Invisible", "+ glowing", "= bar,", "purple frame"),
    mob("husk", 2, z, BARE + ",Glowing:1b", "cdtest_inv"),
    sign(6, z - 2, "Visible", "+ glowing", "= purple frame"),
    mob("husk", 6, z, BARE + ",Glowing:1b,Health:14f"),
    sign(10, z - 2, "Invisible", "wither skeleton", "+ bow = bar"),
    mob("wither_skeleton", 10, z, 'ArmorItems:[{},{},{},{}],HandItems:[{id:"minecraft:bow",Count:1b},{}]', "cdtest_inv"),
]
# row 3: kinds (switches Monsters / Neutral / Animals, armor stands)
z = 18
rows += [
    sign(-10, z - 2, "Wolf", "neutral"),
    mob("wolf", -10, z, "Health:4f"),
    sign(-6, z - 2, "Iron golem", "neutral"),
    mob("iron_golem", -6, z, "Health:60f"),
    sign(-2, z - 2, "Bee", "neutral"),
    mob("bee", -2, z, "NoGravity:1b", y=201),
    sign(2, z - 2, "Cow", "passive"),
    mob("cow", 2, z, "Health:6f"),
    sign(6, z - 2, "Villager", "passive"),
    mob("villager", 6, z),
    sign(10, z - 2, "Armor stand", "off by default"),
    mob("armor_stand", 10, z),
]
# row 4: names (the hide lists: types and names)
z = 25
rows += [
    sign(-10, z - 2, "Named", "Practice Decoy", "try names:", "*Decoy"),
    mob("husk", -10, z, BARE + "," + name("Practice Decoy")),
    sign(-6, z - 2, "Named", "Training Dummy", "try names:", "Training*"),
    mob("husk", -6, z, BARE + ",Health:11f," + name("Training Dummy")),
    sign(-2, z - 2, "Named, coloured", "Elite Guard"),
    mob("husk", -2, z, BARE + ",Health:15f," + name("Elite Guard", "gold")),
    sign(2, z - 2, "Named villager", "Shopkeeper", "try types:", "villager"),
    mob("villager", 2, z, name("Shopkeeper")),
    sign(6, z - 2, "Named", "Angry Spirit", "try names:", "*spirit*"),
    mob("husk", 6, z, BARE + "," + name("Angry Spirit", "light_purple")),
    sign(10, z - 2, "Named pig", "Bacon", "try types: pig"),
    mob("pig", 10, z, name("Bacon")),
]
# a husk behind a wall (no bar while you can't see it), and a boss
rows += [
    "fill 8 200 31 14 203 31 minecraft:stone_bricks",
    sign(11, 29, "Behind this wall:", "a husk", "= no bar until", "you see it"),
    mob("husk", 11, 34, BARE),
    sign(-4, 31, "Wither", "boss (switch:", "On bosses)", "NoAI"),
    mob("wither", -4, 36, "Invul:0,Health:200f"),
]
# distance: husks along the left edge (from the start point; default limit 32 blocks)
for dist, zz in ((20, -6), (30, 16), (40, 29), (50, 40), (70, 62)):
    rows += [sign(-20, zz - 2, "Husk", f"~{dist} blocks", "from the start"), mob("husk", -20, zz, BARE)]

setup += rows + [
    "effect give @e[tag=cdtest_abs] minecraft:absorption infinite 1 true",
    "effect give @e[tag=cdtest_inv] minecraft:invisibility infinite 0 true",
    "scoreboard players set #built cdtest 1",
    'tellraw @a [{"text":"CakeDisplay test arena built. ","color":"gold"},{"text":"/function cdtest:hurt | heal | reset","color":"yellow"}]',
]

FUNCTIONS = {
    "load": ["scoreboard objectives add cdtest dummy", "execute unless score #built cdtest matches 1 run function cdtest:setup"],
    "setup": setup,
    "reset": ["function cdtest:setup", "tp @s 0.5 200 -5.5 0 12"],
    "hurt": ["execute as @e[tag=cdtest,type=!minecraft:armor_stand] run damage @s 2",
             'tellraw @s {"text":"Every test mob lost 2 health.","color":"gray"}'],
    "heal": ["execute as @e[tag=cdtest] run data merge entity @s {Health:1000f}",
             'tellraw @s {"text":"Every test mob back to full health.","color":"gray"}'],
    "tick": ['execute as @a[tag=!cdtest_seen] run tellraw @s [{"text":"CakeDisplay test: ","color":"gold"},'
             '{"text":"look south, one row per case (signs). /function cdtest:hurt | heal | reset","color":"yellow"}]',
             "tag @a[tag=!cdtest_seen] add cdtest_seen"],
}

if WORLD.exists():
    sys.exit(f"{WORLD} exists already: move it away first")
shutil.copytree(TEMPLATE, WORLD, ignore=shutil.ignore_patterns("playerdata", "stats", "advancements", "level.dat_old", "session.lock"))
pack = WORLD / "datapacks" / "cdtest"
(pack / "data" / "cdtest" / "functions").mkdir(parents=True, exist_ok=True)
(pack / "pack.mcmeta").write_text(json.dumps({"pack": {"pack_format": 26, "description": "CakeDisplay test arena"}}, indent=2), encoding="utf-8")
for fn, lines in FUNCTIONS.items():
    (pack / "data" / "cdtest" / "functions" / f"{fn}.mcfunction").write_text("\n".join(lines) + "\n", encoding="utf-8")
tags = pack / "data" / "minecraft" / "tags" / "functions"
tags.mkdir(parents=True, exist_ok=True)
(tags / "load.json").write_text(json.dumps({"values": ["cdtest:load"]}), encoding="utf-8")
(tags / "tick.json").write_text(json.dumps({"values": ["cdtest:tick"]}), encoding="utf-8")

name_, root = nbt.load(WORLD / "level.dat")
d = root["Data"].value
d["LevelName"] = nbt.Tag(nbt.STRING, "CakeDisplay Test")
d["GameType"] = nbt.Tag(nbt.INT, 1)
d["allowCommands"] = nbt.Tag(nbt.BYTE, 1)
d["SpawnX"], d["SpawnY"], d["SpawnZ"] = nbt.Tag(nbt.INT, 0), nbt.Tag(nbt.INT, 200), nbt.Tag(nbt.INT, -6)
d["SpawnAngle"] = nbt.Tag(nbt.FLOAT, 0.0)
d["DayTime"] = nbt.Tag(nbt.LONG, 6000)
d["Difficulty"] = nbt.Tag(nbt.BYTE, 2)  # normal: peaceful would remove the monsters
# the single-player host: without this entry 1.20.4 puts a new player at 0 0 0 (inside the ground), so keep it but
# move it to the start, facing south, creative, nothing in the inventory
p = d["Player"].value
p["Pos"] = nbt.Tag(nbt.LIST, (nbt.DOUBLE, [0.5, 200.0, -5.5]))
p["Rotation"] = nbt.Tag(nbt.LIST, (nbt.FLOAT, [0.0, 12.0]))
p["Motion"] = nbt.Tag(nbt.LIST, (nbt.DOUBLE, [0.0, 0.0, 0.0]))
p["Dimension"] = nbt.Tag(nbt.STRING, "minecraft:overworld")
p["playerGameType"] = nbt.Tag(nbt.INT, 1)
p["Inventory"] = nbt.Tag(nbt.LIST, (nbt.COMPOUND, []))
p["EnderItems"] = nbt.Tag(nbt.LIST, (nbt.COMPOUND, []))
p["active_effects"] = nbt.Tag(nbt.LIST, (nbt.COMPOUND, []))
p["Health"] = nbt.Tag(nbt.FLOAT, 20.0)
p["FallDistance"] = nbt.Tag(nbt.FLOAT, 0.0)
for k in ("SpawnX", "SpawnY", "SpawnZ", "SpawnDimension", "SpawnForced", "SpawnAngle", "RootVehicle", "ActiveEffects"):
    p.pop(k, None)
ab = p["abilities"].value
for k in ("mayfly", "instabuild", "invulnerable"):
    ab[k] = nbt.Tag(nbt.BYTE, 1)
ab["flying"] = nbt.Tag(nbt.BYTE, 0)
nbt.save(WORLD / "level.dat", name_, root)
print("written", WORLD)
