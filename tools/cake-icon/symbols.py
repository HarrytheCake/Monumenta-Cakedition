"""Cake series icons: every mod's symbol, its base colour, and the Mod Menu group icon (ADR 0028).

Colour = category (a band of the colour wheel), symbol = mod. Rebuild every icon in the repo:

  python tools/cake-icon/symbols.py              # writes each mod's icon.png + every buildSrc/cake-series/icon.png
  python tools/cake-icon/symbols.py --sheet X.png  # also a preview sheet (128 px + 32 px per icon)

A new mod: add a symbol function and a SET entry (pick a free shade inside its category's band), then run it.
Symbols use percent coordinates: inside 20..80, nothing where x > 75 and y > 75 (the badge).
"""
import argparse
import colorsys
import glob
import math
import os
import sys
import tempfile

from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(os.path.dirname(HERE))
sys.path.insert(0, HERE)
import render  # noqa: E402

N = 1024
U = N / 100  # one percent


def hx(h, s, l):
    return "#" + "".join("%02X" % round(c * 255) for c in colorsys.hls_to_rgb(h / 360, l, s))


class Mask:
    def __init__(self):
        self.im = Image.new("L", (N, N), 0)
        self.d = ImageDraw.Draw(self.im)

    def p(self, pts):
        return [(x * U, y * U) for x, y in pts]

    def poly(self, pts, v=255):
        self.d.polygon(self.p(pts), fill=v)

    def circle(self, cx, cy, r, v=255):
        self.d.ellipse(((cx - r) * U, (cy - r) * U, (cx + r) * U, (cy + r) * U), fill=v)

    def ring(self, cx, cy, r, w, v=255):
        self.d.ellipse(((cx - r) * U, (cy - r) * U, (cx + r) * U, (cy + r) * U), outline=v, width=round(w * U))

    def rect(self, x0, y0, x1, y1, r=0, v=255):
        self.d.rounded_rectangle((x0 * U, y0 * U, x1 * U, y1 * U), radius=r * U, fill=v)

    def line(self, pts, w, v=255, round_ends=True):
        self.d.line(self.p(pts), fill=v, width=round(w * U), joint="curve")
        if round_ends:
            for x, y in (pts[0], pts[-1]):
                self.circle(x, y, w / 2, v)

    def arc(self, cx, cy, r, a0, a1, w, v=255):
        o = r + w / 2
        self.d.arc(((cx - o) * U, (cy - o) * U, (cx + o) * U, (cy + o) * U), a0, a1, fill=v, width=round(w * U))

    def text(self, s, font, size, cx, cy, v=255):
        f = ImageFont.truetype(font, round(size * U))
        self.d.text((cx * U, cy * U), s, font=f, fill=v, anchor="mm")

    def rotate(self, deg):
        self.im = self.im.rotate(deg, resample=Image.BICUBIC, center=(N / 2, N / 2))
        self.d = ImageDraw.Draw(self.im)


# ---------- symbols (coordinates in percent; keep inside 20..80, nothing where x > 75 and y > 75) ----------

def sword(m):
    m.poly([(50, 12), (56, 21), (56, 62), (44, 62), (44, 21)])
    m.rect(32, 61, 68, 68, 2)
    m.rect(46.5, 67, 53.5, 81)
    m.circle(50, 84, 5)
    m.rotate(-45)


def notes(m):
    m.d.ellipse((27 * U, 63 * U, 43 * U, 75 * U), fill=255)
    m.d.ellipse((55 * U, 57 * U, 71 * U, 69 * U), fill=255)
    m.rect(37.5, 30, 43, 70)
    m.rect(65.5, 24, 71, 64)
    m.poly([(37.5, 30), (71, 24), (71, 34), (37.5, 40)])


def camera(m):
    m.rect(38, 25, 58, 36, 3)
    m.rect(20, 32, 80, 72, 7)
    m.circle(50, 52, 15, 0)
    m.circle(50, 52, 9)
    m.circle(71, 40, 3, 0)


def wen_a(m):
    m.text("文", "C:/Windows/Fonts/msyhbd.ttc", 34, 35, 50)
    m.text("A", "C:/Windows/Fonts/segoeuib.ttf", 36, 66, 50)


def funnel(m):
    m.poly([(22, 24), (78, 24), (57, 52), (43, 52)])
    m.rect(43, 50, 57, 70, 2)
    m.circle(50, 78, 3.5)


def refresh(m):
    cx, cy, r, w = 50, 50, 22, 9
    m.arc(cx, cy, r, 20, 150, w)
    m.arc(cx, cy, r, 200, 330, w)
    for end in (150, 330):  # arrowhead pointing on, clockwise
        t = math.radians(end)
        px, py = cx + r * math.cos(t), cy + r * math.sin(t)
        tx, ty = -math.sin(t), math.cos(t)
        nx, ny = math.cos(t), math.sin(t)
        m.poly([(px + tx * 12, py + ty * 12), (px + nx * 11, py + ny * 11), (px - nx * 11, py - ny * 11)])


def layout(m):
    m.rect(24, 24, 74, 35, 3)
    m.rect(24, 40, 43, 74, 3)
    m.rect(48, 40, 74, 74, 3)


def moon(m):
    m.circle(50, 50, 27)
    m.circle(62, 41, 22, 0)


def cloud(m):
    m.circle(38, 55, 13)
    m.circle(53, 45, 17)
    m.circle(67, 56, 11)
    m.rect(25, 52, 78, 68, 8)


def bubble(m):
    m.rect(20, 24, 80, 64, 13)
    m.poly([(30, 60), (46, 60), (28, 77)])


def letter_w(m):
    m.text("W", "C:/Windows/Fonts/segoeuib.ttf", 58, 50, 50)


def pin(m):
    m.circle(50, 40, 19)
    m.poly([(33, 48), (67, 48), (50, 79)])
    m.circle(50, 40, 7.5, 0)


def heart(m):
    m.circle(38, 40, 15)
    m.circle(62, 40, 15)
    m.poly([(24, 46), (50, 77), (76, 46), (50, 38)])


def book(m):
    m.rect(28, 21, 72, 67, 4)
    m.rect(34, 21, 37.5, 67, 0, 0)
    m.rect(46, 31, 64, 38, 1.5, 0)
    m.rect(31, 70, 72, 77, 2.5)


def wrench(m):
    m.circle(50, 27, 15)
    m.rect(44.5, 8, 55.5, 28, 0, 0)
    m.rect(44.5, 33, 55.5, 84, 5.5)
    m.rotate(-45)


def sparkle(m):
    def star(cx, cy, r, k):
        m.poly([(cx, cy - r), (cx + k, cy - k), (cx + r, cy), (cx + k, cy + k),
                (cx, cy + r), (cx - k, cy + k), (cx - r, cy), (cx - k, cy - k)])
    star(46, 54, 26, 6)
    star(72, 26, 9, 2.2)


def clapper(m):
    m.rect(24, 44, 76, 74, 3)
    m.poly([(23, 31), (73, 22), (75, 32), (25, 41)])
    for x in (33, 47, 61):  # stripes cut from the slate
        m.poly([(x, 30), (x + 6, 29), (x + 9, 37), (x + 3, 38)], 0)


def magnifier(m):
    m.ring(44, 44, 19, 8)
    m.line([(58, 58), (69, 69)], 11)


def stopwatch(m):
    m.ring(50, 55, 22, 8)
    m.rect(44, 20, 56, 27, 2)
    m.rect(47, 26, 53, 32)
    m.line([(50, 55), (50, 41)], 6)
    m.circle(50, 55, 5)


# ---------- the set: (category, name, icon path or None, symbol, base colour) ----------
# Bands: Monumenta 0-24 deg, Library 134-168, QoL 196-238, Content 282-298 (room to ~320), Dev = grey,
# group icon 345 (between bands). Yellow/lime is left out: white reads badly on it.
A = "core/src/main/resources/assets"
SET = [
    ("Monumenta / pack-specific", "CakeMonu", f"cakemonu/{A}/cakemonu/icon.png", sword, hx(0, .60, .48)),
    ("Monumenta / pack-specific", "CakeSound", f"cakesound/{A}/cakesound/icon.png", notes, hx(8, .62, .47)),
    ("Monumenta / pack-specific", "CakeSnapshot", f"cakesnapshot/{A}/cakesnapshot/icon.png", camera, hx(16, .66, .46)),
    ("Monumenta / pack-specific", "CakeText Translator", f"caketext/translator/{A}/caketext_translator/icon.png", wen_a, hx(24, .70, .46)),
    ("Monumenta / pack-specific", "CakeText Collector", f"caketext/collector/{A}/caketext_collector/icon.png", funnel, hx(24, .62, .36)),
    ("Library", "CakeUI", f"cakeui/{A}/cakeui/icon.png", layout, hx(134, .50, .42)),
    ("Library", "CakeLua", f"cakelua/{A}/cakelua/icon.png", moon, hx(144, .52, .40)),
    ("Library", "CakeConfighub", f"cakeconfighub/{A}/cakeconfighub/icon.png", "cakeconfighub/art/symbol.png", "#2EAD77"),
    ("Library", "CakeCloud", None, cloud, hx(168, .62, .38)),  # no jar icon yet: its client lives in CakeConfighub
    ("General QoL", "CakeChat", f"cakechat/{A}/cakechat/icon.png", bubble, hx(196, .70, .46)),
    ("General QoL", "CakeWiki", f"cakewiki/{A}/cakewiki/icon.png", letter_w, hx(203, .66, .44)),
    ("General QoL", "CakeMap", f"cakemap/{A}/cakemap/icon.png", pin, hx(210, .62, .46)),
    ("General QoL", "CakeDisplay", f"cakedisplay/{A}/cakedisplay/icon.png", heart, hx(217, .62, .50)),
    ("General QoL", "CakeUpdater", f"updater/{A}/cakeupdater/icon.png", refresh, hx(224, .60, .48)),
    ("General QoL", "CakeBook", f"cakebook/{A}/cakebook/icon.png", book, hx(231, .56, .46)),
    ("General QoL", "CakeFixes", f"cakefixes/{A}/cakefixes/icon.png", wrench, hx(238, .46, .48)),
    ("Content", "CakeCosmetic", f"cakecosmetic/{A}/cakecosmetic/icon.png", sparkle, hx(282, .55, .50)),
    ("Content", "CakeCinematic", None, clapper, hx(298, .50, .42)),  # mod not started
    ("Dev tools", "CakeProbe", f"cakeprobe/{A}/cakeprobe/icon.png", magnifier, hx(215, .08, .30)),
    ("Dev tools", "CakeBench", None, stopwatch, hx(215, .08, .36)),  # its fabric.mod.json names no icon
]
GROUP_BASE = "#DF587A"


def group_icon(base, size=128):
    big = size * render.SUPERSAMPLE
    tr, bl = render.stops(base)
    bg = render.gradient(big, tr, bl)
    white = Image.new("L", (big, big), 0)
    d = ImageDraw.Draw(white)
    k = 56 / render.BADGE_SIZE / 100  # badge scaled so it is 56 % wide, centred
    s = render.BADGE_SIZE * k
    x0 = (1 - s) / 2
    d.rounded_rectangle((x0 * big, x0 * big, (x0 + s) * big, (x0 + s) * big), radius=render.BADGE_RADIUS * k * big, fill=255)
    o = (render.C_RADIUS + render.C_STROKE / 2) * k * big
    c = big / 2
    d.arc((c - o, c - o, c + o, c + o), render.C_OPENING_DEG, 360 - render.C_OPENING_DEG, fill=0,
          width=round(render.C_STROKE * k * big))
    out = Image.composite(Image.new("RGB", (big, big), "white"), bg, white)
    return out.resize((size, size), Image.LANCZOS)


def icon_for(symbol, base):
    if isinstance(symbol, str):
        return render.render(base, os.path.join(REPO, symbol), 128)
    m = Mask()
    symbol(m)
    rgba = Image.new("RGBA", (N, N), (255, 255, 255, 0))
    rgba.putalpha(m.im)
    with tempfile.TemporaryDirectory() as tmp:
        path = os.path.join(tmp, "symbol.png")
        rgba.save(path)
        return render.render(base, path, 128)


def sheet(rows, out):
    CW, PAD = 200, 20
    cats = []
    for cat, name, base, icon in rows:
        if not cats or cats[-1][0] != cat:
            cats.append((cat, []))
        cats[-1][1].append((name, base, icon))
    W = PAD + max(len(r) for _, r in cats) * CW
    H = PAD + len(cats) * 256
    img = Image.new("RGB", (W, H), "#26282c")
    d = ImageDraw.Draw(img)
    f = ImageFont.truetype("C:/Windows/Fonts/segoeuib.ttf", 15)
    fs = ImageFont.truetype("C:/Windows/Fonts/seguisb.ttf", 13)
    y = PAD
    for cat, row in cats:
        d.text((PAD, y), cat, font=f, fill="#e8e8e8")
        y += 26
        for i, (name, base, icon) in enumerate(row):
            x = PAD + i * CW
            img.paste(icon, (x, y))
            img.paste(icon.resize((32, 32), Image.LANCZOS).resize((64, 64), Image.NEAREST), (x + 134, y))
            img.paste(icon.resize((32, 32), Image.LANCZOS), (x + 150, y + 80))
            d.text((x, y + 136), name, font=fs, fill="#d0d0d0")
            d.text((x, y + 154), base, font=fs, fill="#909090")
        y += 230
    img.save(out)


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--sheet", help="also write a preview sheet here")
    a = p.parse_args()
    rows = []
    for cat, name, path, symbol, base in SET:
        icon = icon_for(symbol, base)
        if path:
            icon.save(os.path.join(REPO, path), optimize=True)
            print("wrote", path)
        rows.append((cat, name, base, icon))
    g = group_icon(GROUP_BASE)
    for path in sorted(glob.glob(os.path.join(REPO, "**", "buildSrc", "cake-series", "icon.png"), recursive=True)):
        rel = os.path.relpath(path, REPO).replace(os.sep, "/")
        if rel.startswith(("pack/", ".minecraft/")) or "/build/" in rel:
            continue
        g.save(path, optimize=True)
        print("wrote", rel)
    rows.append(("Mod Menu group", "Cake series", GROUP_BASE, g))
    if a.sheet:
        sheet(rows, a.sheet)
        print("sheet", a.sheet)


if __name__ == "__main__":
    main()
