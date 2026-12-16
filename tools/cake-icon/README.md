# Cake series mod icons

Every Cake series mod's icon (`<mod>/core/src/main/resources/assets/<modid>/icon.png`) uses one simple design
(author, 2026-12-13). **Colour = category, symbol = mod.** All icons are in this style since 2026-12-13.

![CakeUI](../../cakeui/core/src/main/resources/assets/cakeui/icon.png)

[CakeConfighub](https://github.com/HarrytheCake/CakeConfighub) is maintained separately. Its gear uses `art/symbol.png` in that checkout and base colour `#2EAD77`. The batch generator only updates mods in this repo.

## The design

- **Background:** the mod's own base colour as a gentle diagonal gradient, lighter at the **top right**, darker at the
  **bottom left**. Only the base colour is chosen per mod; the two ends follow from it (same hue, lightness
  +0.069 / −0.064, saturation ×0.9 / ×1.09).
- **Symbol:** one simple, flat, white symbol in the centre: a book, a gear, a letter … Inside the 20–80 % box, clear
  of the badge (nothing where x and y are both over 75 %). Holes in it are real holes: the gradient shows through.
- **Badge:** a white rounded square with a "C" in the bottom right corner, the opening facing right. Its place and size
  are fixed as fractions of the icon size (`template.svg`, `render.py`), so it sits in the same spot on every icon.
  The "C" is cut out of the badge in the background's gradient. Never move, resize or recolour it.
- No outlines, shadows or text other than the "C".

## Categories (colour bands)

| Category | Band (hue) | Mods |
|---|---|---|
| Monumenta / pack-specific | red → orange, 0–24° | CakeMonu, CakeSound, CakeSnapshot, CakeText Translator + Collector |
| Library | green → teal, 134–168° | CakeUI, CakeLua, CakeConfighub, CakeCloud |
| General QoL | sky → blue, 196–238° | CakeChat, CakeWiki, CakeMap, CakeDisplay, CakeUpdater, CakeBook, CakeFixes |
| Content | violet → magenta, 282–298° (room to ~320°) | CakeCosmetic, CakeCinematic |
| Dev tools | near-grey | CakeProbe, CakeBench |
| Mod Menu "Cake series" group | strawberry 345°, between bands | the badge itself, enlarged |

Yellow/lime is left out: white reads badly on it. The exact colours and symbols are in `symbols.py` (`SET`).

## Making or changing an icon

1. In `symbols.py`: write the symbol as a function (percent coordinates, inside 20–80 %, nothing where x and y are
   both over 75 %) and add a `SET` line with the mod's icon path and a free shade inside its category's band.
2. Run `python tools/cake-icon/symbols.py --sheet <some>.png`. It rewrites every mod's `icon.png` and every
   `buildSrc/cake-series/icon.png` (the group icon, one copy per mod plus the kit), and draws a preview sheet.
3. Check the sheet at 32 px (Mod Menu's size): the symbol must still read.

`render.py` draws one icon from a base colour and a symbol PNG; `template.svg` shows the same numbers for hand
drawing (CakeConfighub's gear came from its own `art/icon.svg`). `render.py` and `template.svg` hold the same
numbers: change both together, then rerun `symbols.py`.
