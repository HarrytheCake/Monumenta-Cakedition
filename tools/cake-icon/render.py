"""Render a Cake series mod icon (PNG) in the series style.

Style (author, 2026-12-13; template.svg shows the same numbers):
  - square, background = a gentle diagonal gradient of the mod's base colour,
    lighter at the top right, darker at the bottom left (same hue; lightness
    +0.069 / -0.064, saturation x0.9 / x1.09);
  - one simple white symbol (a book, a gear, a letter ...) centred, inside the
    20-80 box and clear of the badge;
  - a white rounded-square badge with a "C" bottom right, always at the same
    relative place. The "C" is cut out, so the gradient shows through it.

All positions are fractions of the icon size, so every icon has the badge in the same spot.

Usage:
  python tools/cake-icon/render.py --base "#2EAD77" --symbol <mod>/art/symbol.png --out <icon.png> [--size 128]

--symbol is a white-on-transparent PNG of the symbol alone, drawn on the full icon canvas
(any square size; it is scaled to --size). Only its alpha is used.
"""
import argparse
import colorsys

from PIL import Image, ImageDraw

# Relative geometry (fractions of the icon size). Keep in step with template.svg.
BADGE_X = 396 / 512          # left and top edge of the badge
BADGE_SIZE = 80 / 512
BADGE_RADIUS = 20 / 512
C_CENTRE = BADGE_X + BADGE_SIZE / 2
C_RADIUS = 18 / 512          # centre line of the stroke
C_STROKE = 9 / 512
C_OPENING_DEG = 40           # the gap faces right, +-40 degrees
LIGHTEN, DARKEN = 0.069, 0.064    # lightness change at the two corners
SAT_LIGHT, SAT_DARK = 0.9, 1.09   # saturation factor at the two corners
SUPERSAMPLE = 8


def stops(base):
    r, g, b = (int(base[i:i + 2], 16) / 255 for i in (1, 3, 5))
    h, l, s = colorsys.rgb_to_hls(r, g, b)

    def rgb(light, sat):
        clamp = lambda v: min(max(v, 0), 1)
        return tuple(round(c * 255) for c in colorsys.hls_to_rgb(h, clamp(light), clamp(sat)))

    return rgb(l + LIGHTEN, s * SAT_LIGHT), rgb(l - DARKEN, s * SAT_DARK)


def gradient(size, top_right, bottom_left):
    """t = 0 at the top right corner, 1 at the bottom left (same as the SVG's linearGradient)."""
    diag = Image.new("L", (size, size))
    px = diag.load()
    for y in range(size):
        for x in range(size):
            px[x, y] = round(((size - 1 - x) + y) / (2 * (size - 1)) * 255)
    return Image.composite(Image.new("RGB", (size, size), bottom_left),
                           Image.new("RGB", (size, size), top_right), diag)


def render(base, symbol_path, size):
    big = size * SUPERSAMPLE
    top_right, bottom_left = stops(base)
    bg = gradient(big, top_right, bottom_left)

    white = Image.new("L", (big, big), 0)
    symbol = Image.open(symbol_path).convert("RGBA").getchannel("A").resize((big, big), Image.LANCZOS)
    white.paste(255, (0, 0), symbol)

    d = ImageDraw.Draw(white)
    x0, x1 = BADGE_X * big, (BADGE_X + BADGE_SIZE) * big
    d.rounded_rectangle((x0, x0, x1, x1), radius=BADGE_RADIUS * big, fill=255)
    c, outer = C_CENTRE * big, (C_RADIUS + C_STROKE / 2) * big
    d.arc((c - outer, c - outer, c + outer, c + outer), C_OPENING_DEG, 360 - C_OPENING_DEG,
          fill=0, width=round(C_STROKE * big))

    out = Image.composite(Image.new("RGB", (big, big), "white"), bg, white)
    return out.resize((size, size), Image.LANCZOS)


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--base", required=True, help="the mod's base colour, #RRGGBB")
    p.add_argument("--symbol", required=True, help="white-on-transparent symbol PNG, full canvas")
    p.add_argument("--out", required=True)
    p.add_argument("--size", type=int, default=128)
    a = p.parse_args()
    render(a.base, a.symbol, a.size).save(a.out, optimize=True)
    tr, bl = stops(a.base)
    print(f"{a.out}: {a.size}px, gradient #{bytes(tr).hex().upper()} -> #{bytes(bl).hex().upper()}")


if __name__ == "__main__":
    main()
