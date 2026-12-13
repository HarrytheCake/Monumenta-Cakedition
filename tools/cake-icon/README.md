# Cake series mod icons

Every Cake series mod's icon (`<mod>/core/src/main/resources/assets/<modid>/icon.png`) uses one simple design
(author, 2026-12-13). First icon in this style: CakeConfighub (`cakeconfighub/art/`).

![CakeConfighub](../../cakeconfighub/core/src/main/resources/assets/cakeconfighub/icon.png)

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

## Making an icon

1. Copy `template.svg` to `<mod>/art/icon.svg`, set the gradient stops (print them with `render.py`) and draw the
   symbol in the `symbol` group. Coordinates are percent of the icon size (viewBox 0–100).
2. Export the symbol alone, white on transparent, on the full square canvas (1024 px is plenty) to
   `<mod>/art/symbol.png`.
3. Render the jar icon (128 px):

   ```
   python tools/cake-icon/render.py --base "#RRGGBB" --symbol <mod>/art/symbol.png --out <mod>/core/src/main/resources/assets/<modid>/icon.png
   ```

4. Check it at 32 px (Mod Menu's size): the symbol must still read.

`render.py` and `template.svg` hold the same numbers: change both together, and re-render every icon if you do.
