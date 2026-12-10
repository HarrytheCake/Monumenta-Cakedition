# Recipe viewers: JEI, REI and EMI (2026-12-10)

Three separate mods do the same job. Each has its own namespace today (`jei:` in CakeConfighub's bundled first-wave
maps and the repo's `jei-152`, `roughlyenoughitems:` 1.20.4, `emi:` 1.20.1 Forge), so a choice made in one never
reaches another. This page lists which settings and hotkeys mean exactly the same thing and could share one setting id,
and what would have to change for that. Key names come from the live
files on the maintainer's PC (`config/jei/client/default/jei-client.ini`, `options.txt` `key_key.jei.*` lines,
`config/roughlyenoughitems/config.json5`, `config/emi.css`); no text from the mods.

## Built (2026-12-10, author's answer E4)

The hotkey part and the same-type settings below are built: CakeConfighub's `CrossMod` (namespace `recipeviewer`,
members EMI → REI → JEI in priority order), a `KeySettings` alias table for JEI's nine key bindings, full-id `shareId`s
in the REI and EMI maps here and in JEI's maps (the repo's `jei-152`, CakeConfighub's bundled ones), and validator
checks (namespace only for members; members agree on type and device-only/gameplay; ids meet across the group).
Ids: `key.toggleOverlay`, `key.focusSearch`, `key.clearSearch`, `key.showRecipe`, `key.showUses`, `key.bookmark`,
`key.back`, `key.forward`, `key.copyRecipeId`, `ingredientList.maxColumns`, `ingredientList.maxRows` (JEI + REI),
`tooltips.appendModName` (REI + EMI). Rule 3 below is option (a): the member first in the order leads, the others'
copies stay the instance's own, no log line. Not built: the value tables (rule 5), the "likely the same" recipe-screen
height, the enum search modes (REI's third value unknown). **Not checked in game yet** (no instance has two viewers'
hotkeys changed and synced); JEI's `showRecipe2` / `showUses2` stay plain key bindings.

## EMI maps in this repo

`maps/1.20.1/forge/emi.json5` (EMI 1.1.22-1.1.24, `type: "css"`, samples from Create 2 Mekanism: Sky Edition 2
(1.1.22) and Star Technology CE (1.1.24)). No live `emi.css` exists on the PC for any other target: Enigmatica 9
Expert's is EMI 1.0.30 on 1.19.2 (not a CakeConfighub target); no Fabric 1.20.1, 1.20.4, 1.21.1, 1.21.11 or 26.1.2
instance has EMI.

| Shared | Device-only | Hotkeys (`type: "key"`, `format: "emi"`) |
|---|---|---|
| `general.search-tooltip-by-default`, `general.search-mod-name-by-default`, `general.search-tags-by-default`, `ui.show-hover-overlay`, `ui.append-mod-id`, `ui.append-item-mod-id`, `ui.miscraft-prevention`, `ui.center-search-bar`, `ui.show-cost-per-batch`, `ui.recipe-default-button`, `ui.recipe-tree-button`, `ui.recipe-fill-button`, `ui.recipe-screenshot-button`, `ui.recipe-screenshot-scale` | `ui.use-batched-renderer`, `ui.maximum-recipe-screen-height`, `ui.minimum-recipe-screen-width`, `ui.vertical-margin` | `toggle-visibility`, `focus-search`, `clear-search`, `view-recipes`, `view-uses`, `favorite`, `default-stack`, `view-stack-tree`, `view-tree`, `back`, `forward`, `craft-one`, `craft-all`, `craft-one-to-inventory`, `craft-all-to-inventory`, `craft-one-to-cursor`, `show-craft`, `copy-recipe-id` |

Not mapped: `cheat-mode`, `cheat-*` hotkeys, `delete-cursor-stack` (give or delete items), `hide-stack`,
`hide-stack-by-id` (index editing), `enabled` (on/off state a hotkey toggles), `#dev` (debug), the sidebar lists, and
all enums (value lists unknown: only one or two values of each in the files). `view-recipes` / `view-uses` are bound
twice in every live file, so they stay each instance's own until a player binds one key.

**Needs a throwaway run** (EMI 1.1.x, settings screen): every enum's value list (`help-level`, `index-source`,
`search-sidebar`, `recipe-book-action`, `effect-location`, `fluid-unit`, `search-sidebar-focus`,
`empty-search-sidebar-focus`, `emi-config-button-visibility`, `recipe-tree-button-visibility`, `workstation-location`,
`*-sidebar-header`, `*-sidebar-theme`); a hotkey with Alt (EMI's word for it); a Fabric 1.20.1 / NeoForge 1.21.1 file
to move the map to `common/` or add one.

## Cross-viewer proposal

### Same meaning, same unit, same type: could share one id

Hotkeys are all the same shared value (Minecraft's key name + Ctrl/Shift/Alt), so the type always fits; the question
is only the meaning.

| Action | JEI (`options.txt` key binding; id `minecraft:key.jei.*`) | REI 14.1 (`basics.keyBindings.*`) | EMI 1.1 (`binds.*`) |
|---|---|---|---|
| Show/hide the viewer | `key.jei.toggleOverlay` | `hideKeybind` | `toggle-visibility` |
| Focus the search bar | `key.jei.focusSearch` | `focusSearchFieldKeybind` | `focus-search` |
| Clear the search bar | `key.jei.clearSearchBar` | none | `clear-search` |
| Show recipes | `key.jei.showRecipe` (+ `showRecipe2`) | `recipeKeybind` | `view-recipes` (two binds in one key) |
| Show uses | `key.jei.showUses` (+ `showUses2`) | `usageKeybind` | `view-uses` (two binds in one key) |
| Bookmark / favorite | `key.jei.bookmark` | `favoriteKeybind` | `favorite` |
| Back | `key.jei.recipeBack` | `previousScreenKeybind` | `back` |
| Forward | `key.jei.recipeForward` | none | `forward` |
| Copy the recipe id | `key.jei.copy.recipe.id` | `copyRecipeIdentifierKeybind` | `copy-recipe-id` |

Settings:

| Meaning | JEI | REI 14.1 | EMI 1.1 | Note |
|---|---|---|---|---|
| Mod name on the viewer's tooltips (bool) | none (a format text, not mapped) | `advanced.tooltips.appendModNames` | `ui.append-mod-id` | REI + EMI pair |
| Ingredient list: most columns / rows (int, entries) | `ingredientList.maxColumns` / `maxRows` | `appearance.horizontalEntriesBoundariesColumns` / `verticalEntriesBoundariesRows` | none (`right-sidebar-size: 12, 100` is a two-number list) | JEI + REI; JEI's minimum is 2 columns, REI's 1: a 1 wouldn't fit JEI (kept) |
| Search by mod / tag / tooltip (enum) | `search.modNameSearchMode` / `tagSearchMode` / `tooltipSearchMode` (`ENABLED`, `REQUIRE_PREFIX`, `DISABLED`) | `advanced.search.modSearch` / `tagSearch` / `tooltipSearch` (`ALWAYS`, `PREFIX` seen) | see below | JEI + REI through `rename` once REI's third value is confirmed (throwaway run) |

**Likely the same, check in game first:** recipe screen height in GUI pixels: JEI `recipes.recipeGuiHeight`, REI
`advanced.layout.maxRecipesPageHeight`, EMI `ui.maximum-recipe-screen-height` (all "the most the recipe screen grows
to", but whether each counts its frame the same way is unknown; EMI's map marks it device-only, JEI's and REI's share
it: the three would have to agree). JEI's `key.jei.transferRecipeGui` / `maxTransferRecipeGui` and EMI's `craft-one` /
`craft-all` both move a recipe's ingredients (one / as many as possible), but JEI's work in its recipe screen and
EMI's on any stack with a recipe.

### Same idea, different type: can't share without a value table

- EMI's `search-*-by-default` bools vs JEI/REI's three-value enums: `true` = `ENABLED`/`ALWAYS`, `false` =
  `REQUIRE_PREFIX`/`PREFIX`; `DISABLED`/`NEVER` has no EMI value (lossy).
- Centered search bar: EMI bool `ui.center-search-bar`, JEI enum `search.centerSearch` (`STANDARD`, `CENTERED`: a
  lossless bool pair), REI enum `appearance.layout.searchFieldLocation` (`CENTER` + side places: lossy).
- Status effects: EMI enum `ui.effect-location` (not mapped) vs REI bool `functionality.leftSideMobEffects` (lossy).
- Recipe-book button: EMI enum `ui.recipe-book-action` vs REI bool `functionality.disableRecipeBook` (different
  meaning: what the button does vs whether it shows).
- Give/cheat mode: JEI's first-wave map shares `cheating.giveMode` (where cheated items go); REI's and EMI's cheat
  settings aren't mapped (they give items). Never pair these.

### No counterpart

EMI: hover overlay, batched renderer, miscraft prevention, cost per batch, recipe-screen buttons, screenshot scale,
recipe trees. REI: favorites on/off, reduce motion, rainbow, compact tabs, inventory highlighting. JEI: bookmark
layout and alignments, drag delay, smooth scroll.

### What the rules would need

1. **A cross-mod namespace.** Today the namespace must be one of the map's own mod ids (AGENTS.md "Hard rules";
   the validator checks it). Proposal: `rules.json5` gets `crossMod: { recipeviewer: { mods: ["jei",
   "roughlyenoughitems", "emi"], ids: [ ... ] } }`, and an option in a member's map may give a full-id
   `shareId: "recipeviewer:<id>"` (CakeConfighub already reads a `shareId` with ":" as a whole id) only for a listed id.
   Alternative without a new namespace: REI/EMI point at JEI's existing ids (`shareId: "jei:ingredientList.maxRows"`):
   less to build, but it ties two mods to a third one's names.
2. **JEI's hotkeys are vanilla key bindings**, shared by CakeConfighub's `KeySettings` as `minecraft:key.jei.*`, not
   through a map. Meeting them needs a bundled alias table in CakeConfighub (`key.jei.showRecipe` ↔ the cross-mod id);
   community maps can't set `keyAliases`.
3. **Two viewers in one instance.** Star Technology CE runs EMI with JEI installed (EMI loads JEI's plugins), so both
   maps (and JEI's key bindings) would give the same id in one instance; today CakeConfighub keeps the first and logs
   "the first is used". It needs a rule: e.g. a fixed order (EMI, then REI, then JEI: the one that draws its overlay)
   and the others skipped without a log line, or write every file and read only the first.
4. **The group must agree** on `device`, `gameplay`, ranges and value lists (validator check across the members);
   "meets in two samples" counts across the group.
5. **Value tables** only if the different-type pairs are wanted: a map field turning a bool into two enum values
   (`boolAs: { true: "CENTERED", false: "STANDARD" }`), with lossy values kept as "doesn't fit". Recommended: start
   with the hotkeys and the same-type settings above, no value tables.
6. **Docs:** AGENTS.md "Setting ids" and "Hard rules" would name the exception; CONTRIBUTING's review list would ask
   for a check in game of every pair (same action, same unit).
