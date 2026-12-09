# CakeDisplay

Health bars over mobs and players, for Minecraft 1.20.4 (Fabric). Made for the
[Monumenta Cakedition](https://modrinth.com/modpack/monucake) modpack, but works anywhere.

- A bar over each mob within 32 blocks, coloured from green to red as its health drops, with the health in numbers.
- Players and bosses too; armor stands not. Full-health mobs are shown (can be turned off).
- Absorption shows as a yellow frame and number. Servers only send it for players, so mobs on a server never show it.
- No bar for mobs behind a wall, or for invisible mobs, unless they wear armor, hold something or glow (then the bar
  gets a purple frame: on Monumenta such mobs still fight you).
- Cheap in crowded places: the wall check runs every 5 ticks per mob instead of every frame, the text is rebuilt only
  when the health changes, and all bars are drawn together after the mobs (two batches per frame).

## Styles

Five looks to pick from, with a live preview in the settings: **Classic** (green to red, numbers on the bar),
**Slim** (thin line, small number above), **Bold** (solid red in a black frame), **Segmented** (ten parts),
**Numbers only** (no bar, coloured numbers). **Custom** uses your own size and colours from the config file.
The **Height** slider moves the bars up or down, with every style.

## Your own design (with CakeUI)

With [CakeUI](https://github.com/HarrytheCake/CakeUI) 0.5 or newer, the style **CakeUI design** and an editor appear
(Mod Menu → CakeDisplay → Edit design…, CakeUI's HUD editor → Health bars…, or `/cakedisplay edit`): start from any
style, drag and resize the parts on a sample mob, add boxes, bars, texts and images, and give each part a colour and a
"show when" rule in CakeUI's expression language (`mob.isPlayer`, `mob.absorption > 0`,
`mix(#800000, #008000, mob.healthFraction)`). Your design is saved in `config/cakedisplay/design.json5`; a CakeUI layout
can ship one as `cakedisplay/bar.json5`. Designs are worked out only when a mob's health changes, so they stay cheap.

## Settings

Mod Menu → CakeDisplay, or `/cakedisplay`. **Which mobs…** has the switches for monsters, neutral mobs, animals,
players, bosses and armor stands, the invisible/glowing rules and the purple frame, own distances for players and bosses,
and two lists of mobs that never get a bar: **types** (`villager`, `minecraft:armor_stand`) and **names** (`*Decoy`,
`Training*`, case ignored; `*` at the start or end matches any text). The **+** next to each list adds the mob in your
crosshair. `/cakedisplay reload` reads `config/cakedisplay/config.json5` again; `/cakedisplay help` lists the commands (all client-side, never sent to the server).
The custom style's size and colours are in that file. With [CakeConfighub](https://github.com/HarrytheCake/CakeConfighub)
installed, its switches are there too.

Needs Fabric API. Running it next to another mob health bar mod draws two bars.

**Trying it out:** `tools/make_test_world.py` builds a single-player world, "CakeDisplay Test", with every case on a
sky platform (NoAI mobs, a sign in front of each) and `/function cdtest:hurt`, `cdtest:heal`, `cdtest:reset`.

## License

Apache-2.0 (see `LICENSE` and `NOTICE`). Written from scratch; no other health bar mod's code is used.
