# CakeDisplay

Health bars over mobs and players, for Minecraft 1.20.4 (Fabric). Made for the
[Monumenta Cakedition](https://modrinth.com/modpack/monucake) modpack, but works anywhere.

- A bar over each mob within 32 blocks, coloured from green to red as its health drops, with the health in numbers.
- Players and bosses too; armor stands not. Full-health mobs are shown (can be turned off).
- Absorption shows as a yellow frame and number. Servers only send it for players, so mobs on a server never show it.
- No bar for invisible mobs or for mobs behind a wall.
- Cheap in crowded places: the wall check runs every 5 ticks per mob instead of every frame, the text is rebuilt only
  when the health changes, and all bars are drawn together after the mobs (two batches per frame).

## Settings

Mod Menu → CakeDisplay, or `/cakedisplay`. `/cakedisplay reload` reads `config/cakedisplay/config.json5` again.
Size, place and colours are in that file. With [CakeConfighub](https://github.com/HarrytheCake/CakeConfighub)
installed, its switches are there too.

Needs Fabric API. Running it next to another mob health bar mod draws two bars.

## License

MIT. Written from scratch; no other health bar mod's code is used.
