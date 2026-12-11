---
order: 10
---
# CakeMonu

Monumenta helpers that work together with the pack's other mods: UMM's ability icons on their own, and a quest helper. It only reads what your game already knows and sends nothing to the server.

## Ability icons

UMM shows your class's abilities in one bar. CakeMonu lets any of them have its own place on the HUD:

1. Open CakeMonu: `/cakemonu` or Mod Menu → CakeMonu.
2. Switch **Own place** on for an ability. Its icon leaves the bar, with the same cooldown, charges and timers as before.
3. **Edit HUD…** opens [CakeUI](ui.md)'s HUD editor: drag the icon where you want it and scroll over it to resize it.

In the HUD editor, right-click an ability icon (one with its own place or one still in UMM's bar) to open CakeMonu's settings at that ability. Each class keeps its own layout. **All back to the bar** undoes everything.

## Quests

`/cakemonu quests`, or **Quests…** in CakeMonu's screen, shows Monumenta's quests as a flowchart: a **Main story** tab and one tab per region, each quest linked to the quests it needs first. Drag to move, scroll to zoom, click a quest for its details. **List** shows every quest with a status filter, and the search box finds a quest by name, NPC, town or region. Whether a quest is done comes from your Monumenta advancements.

For a quest or one of its steps:
- **Coordinates to chat** writes the place into your chat (with CakeMap: **Track on the map**).
- **Track in HUD** shows a panel with an arrow and the distance to the place.
- **Wiki page** opens the quest's page on the Monumenta Wiki.
- **Stop all tracking** ends every quest tracking at once.

The quest list comes from the Monumenta Wiki (CC BY-SA 4.0).

## Commands

- `/cakemonu`: the ability icon settings
- `/cakemonu quests`: the quest flowchart
- `/cakemonu quests untrack`: stop all quest tracking
- `/cakemonu reload`, `/cakemonu help`
