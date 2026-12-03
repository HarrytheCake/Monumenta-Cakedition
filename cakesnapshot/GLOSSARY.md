# CakeSnapshot glossary

- **Group**: a named, ordered set of members the player made, shown together in the group view; optional hotkey and trigger.
- **Member**: one screen in a group: a container item (a shulker box in the ender chest or inventory), a command screen (`/ps`, `/pa`, any command the player added) or the player's own inventory.
- **Live screen**: the one screen really open on the server (or the inventory screen); it works exactly as vanilla. A group view has at most one.
- **Snapshot**: what the client last saw of a member that isn't live, drawn like the real screen but dimmed, with its age; read-only (tooltips only). Kept on disk per server, never uploaded.
- **Group view**: the live screen with the group's snapshots tiled around it, scaled to fit.
- **Switch**: making a snapshot the live screen with one press: the screen changes it takes (close, inventory, portable ender item, the box, or the command), never an item move (ADR 0012).
- **Reachable**: a member that a switch can open from where the player is now (shulkers in the inventory, command screens and the inventory always; the ender chest and its shulkers while it is live or a portable ender item is carried).
- **Trigger**: a group's optional rule "show this group when <screen> opens"; it only shows the view, never opens anything.
- **Pick mode**: the mode in a live screen where clicks add shulkers (and "add this screen" adds the screen) to a group instead of moving items; sends nothing.
- **Find by slot / find by name**: how a container-item member is found again: its parent and slot (checked by item kind and colour; "moved" when something else is there), or its custom name (every box with that name is a tile of the member).
- **Never-click box**: a box CakeSnapshot never clicks and can't pick: Lockbox, C.H.A.R.M. 2000, Omnilockbox, "Carrier of …", locked boxes.
- **Lockout**: Monumenta's 10 ticks after a shulker opens in which another open is refused; the client holds a switch back instead of sending it.
- **Portable ender item**: an item whose right click in an inventory opens the ender chest (Monumenta's Remnant of the Rose); while carried, ender-chest members are reachable from anywhere.
- **One-press rule**: no item is ever moved for the player; one press may chain screen changes but nothing is sent without a press (ADR 0012, all Cake mods).
- **Search bar**: the text box on the group view's bar; slots whose item (or a box's content) matches every word get a red frame, in the live screen and in snapshots alike. Searching sends nothing.
- **Focus mode**: the search bar's second state (double click on it, like JEI's): the bar turns gold and every slot that doesn't match is greyed out.
