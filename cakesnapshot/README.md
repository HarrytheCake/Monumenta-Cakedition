# CakeSnapshot

See several screens at once, for [Monumenta](https://www.playmonumenta.com/). Part of [Monumenta Cakedition](https://github.com/HarrytheCake/Monumenta-Cakedition). Client only, Fabric, Minecraft 1.20.4. Needs Fabric API.

The server lets you have only one chest open at a time. CakeSnapshot shows the one you have open (the **live screen**) together with **snapshots** of the others in a **group**: shulker boxes in your ender chest or inventory, command screens such as `/ps`, your inventory. Click a snapshot to switch to it.

## Make a group

1. Open your inventory, ender chest or a command screen. At the top left press **+ Group** (or the pick-mode key).
2. Click shulker boxes to add them. **Add this screen** adds the screen you have open (inventory, ender chest, `/ps`, …). A click in pick mode never moves items.
3. Press **Done**. The group gets a tab at the top of every chest screen.

`/cakesnapshot` (or Mod Menu) lists your groups: rename, **Show on open** (the group appears by itself when one of its screens opens), members (a box can be found **by slot** or **by name**: by name covers every box with that name), order, delete. Keys for groups 1–9, show/hide and pick mode are in Controls → CakeSnapshot (unbound).

## Switching

A click on a snapshot opens that screen the way you would by hand: it closes the live screen, runs the command, or right-clicks the box. Boxes in your ender chest can be opened from anywhere while you carry a **Remnant of the Rose** (it opens your ender chest first). CakeSnapshot **only opens screens; it never moves items**, never clicks Lockbox, C.H.A.R.M. 2000, Omnilockbox or other special boxes, and does nothing unless you click or press a key.

## Files

`config/cakesnapshot/groups.json5` (your groups), `config/cakesnapshot/config.json5` (settings), `cakeseries/cakesnapshot/<server>/snapshots.json` (what you last saw; stays on your PC). `/cakesnapshot reload` reads the config files again.

## License

Apache-2.0 (see `LICENSE` and `NOTICE`).
