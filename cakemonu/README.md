# CakeMonu

Monumenta helpers that bridge other mods, for [Monumenta](https://www.playmonumenta.com/). Part of [Monumenta Cakedition](https://github.com/HarrytheCake/Monumenta-Cakedition). Client only, Fabric, Minecraft 1.20.4. Needs Fabric API.

## Ability icons on their own (Unofficial Monumenta Mod)

The [Unofficial Monumenta Mod](https://modrinth.com/mod/unofficial-monumenta-mod) (UMM) shows your class's abilities as one row or column of icons. With CakeMonu, any of those icons can have **its own place and size** on the HUD, for example your most important cooldown big and next to the crosshair, the rest in UMM's bar.

- Open CakeMonu's settings (Mod Menu → CakeMonu, or `/cakemonu`) and switch **Own place** on for an ability. Its icon leaves UMM's bar and sits next to it.
- Press **Edit HUD…** to open [CakeUI](https://github.com/HarrytheCake/CakeUI)'s HUD editor (CakeUI 0.3.0 or newer): drag the icon to move it, drag its corner or scroll to resize it, then Done.
- UMM still draws every icon, so cooldowns, charges, the off-cooldown flash, duration bars and silence look exactly as in UMM's bar, and UMM's own settings (icon size, text, show only on cooldown, …) still apply.
- Places are saved per ability, so each class has its own layout. Abilities of another class keep their place for when you switch back.
- **All back to the bar** puts every icon back.

Without CakeUI, icons with their own place stay where CakeMonu put them (next to UMM's bar); you can still change them in the file below.

CakeMonu changes how UMM's ability bar is drawn, so it only does that for UMM versions it was checked against (now: **UMM 1.10**). With any other UMM version it leaves UMM's bar as it is and says so in its settings.

## Monumenta quests

Every Monumenta quest from the [Monumenta Wiki](https://monumenta.wiki.gg/) (180 quests, read 2026-11-25) is built into CakeMonu: where it starts (the quest giver, town and coordinates), what it needs first, its steps as the quest compass says them, and its rewards. CakeMonu works offline and sends nothing; your own progress comes from your advancements on the server.

- `/cakemonu quests` (or **Quests…** in CakeMonu's settings) opens the **quest flowchart**: a tab for the main story and one per region; each quest is a box coloured by its status, with lines from the quests it needs. Click a quest for its details on the right; every quest before it lights up in gold, what it unlocks in aqua. Small boxes on the left are quests from another region (a click opens them there). Drag to move, scroll to zoom, type in the search box and press Enter to jump. **List** shows every quest as a list instead (search, filter by status).
- Each quest shows ✔ done, ○ available (everything it needs is done), ✖ locked (something it needs isn't done) or ? unknown (CakeMonu can't tell yet).
- One press on a quest: **Track on the map** makes the giver (or a step's place) [CakeMap](https://github.com/HarrytheCake/CakeMap)'s tracked waypoint; without CakeMap it writes the coordinates into your chat. **Track in HUD** (with [CakeUI](https://github.com/HarrytheCake/CakeUI)) shows a small tracker with the quest, the place, the distance and an arrow; move it in CakeUI's HUD editor. **Wiki page** opens the quest in [CakeWiki](https://github.com/HarrytheCake/CakeWiki). **Stop all tracking** stops the HUD tracker and removes the place a quest put on CakeMap (your own waypoints stay).
- Layout makers: the tracker's state is in CakeUI game values `cakemonu.quest.tracked`, `.name`, `.target`, `.region`, `.status`, `.step`, `.x`, `.y`, `.z`, `.sameWorld`, `.distance`, `.direction`.
- `/cakemonu advancements` writes every advancement your client knows to `cakeseries/cakemonu/advancements-<date>.json` in the game folder (to find which advancements mark quests) and, from it, suggested quest ↔ advancement pairs to `cakemonu/quest-matches-<date>.json`; `/cakemonu quests match <file>` does the second part again for an older file.

## Commands

Client-side only (never sent to the server). `/cakemonu help` lists them in chat.

| Command | Does |
|---|---|
| `/cakemonu` | UMM ability icon settings |
| `/cakemonu reload` | reads the ability icon places again |
| `/cakemonu quests` | the quest flowchart |
| `/cakemonu quests list` | the quest list |
| `/cakemonu quests untrack` | stops all quest tracking (HUD tracker and map) |
| `/cakemonu quests match <file>` | quest match suggestions from an older advancement file |
| `/cakemonu advancements` | every advancement your client knows to a file, plus quest match suggestions |
| `/cakemonu help` | this list |

**Wiki page** runs CakeWiki's own command: `/cakewiki page monumenta:<page>` (CakeWiki 0.4.0+), or `/wiki monumenta:<page>` with an older CakeWiki.

Quest names, steps and rewards are from the Monumenta Wiki under [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/); every quest page links its wiki page. Everything is shown, like on the wiki (spoilers included).

## Files

`config/cakemonu/ability-icons.json` (your own layout):

```json
{
  "format": 1,
  "icons": {
    "mage/magma shield": { "anchorX": 0.5, "anchorY": 1.0, "x": -60, "y": -70, "size": 0 }
  }
}
```

`config/cakemonu/quest-tracker.json` (your HUD quest tracker: which quest and place it follows, where the panel sits).

The key in `ability-icons.json` is UMM's ability id (class/ability, lower case). `anchorX`/`anchorY` (0, 0.5 or 1) pick the screen corner, edge or centre the icon keeps its distance to; `x`/`y` are that distance in GUI pixels; `size` 0 = UMM's icon size. `/cakemonu reload` reads the file again.

## License

GPL-3.0-or-later (see `LICENSE`), except `assets/cakemonu/quests/quests.json`, which is the Monumenta Wiki's content under CC BY-SA 4.0. CakeMonu is GPL-3.0-or-later, because CakeMonu hooks into the Unofficial Monumenta Mod's code, which is GPL-3.0. UMM is by Njol and contributors; CakeMonu contains none of its code and doesn't ship it.
