"""Generates the Travel Vibe logo SVGs.

The wordmark is built from single-weight strokes with round caps, like road
paint, so it needs no font and renders the same everywhere. The full stop at
the end is a location pin ("you are here").

Usage: python3 -I docs/logo/source/generate_svg.py  (writes into docs/logo/svg)
"""

from math import sqrt
from pathlib import Path

STROKE = 18                  # letter weight
HALF = STROKE / 2
R = 27                       # bowl radius (centerline)
BASE = 110                   # baseline (centerline)
BOWL_Y = BASE - R            # bowl center
X_TOP = BASE - 2 * R         # x-height (centerline)
ASC_TOP = 20                 # ascender top (centerline)
GAP = 9                      # visible space between letters
WORD_GAP = 30                # extra space between words
PIN_R = 17                   # pin head radius
TOP = ASC_TOP - HALF         # outer top of the wordmark
BOTTOM = BASE + HALF         # outer bottom (pin tip sits here too)
LINE_STEP = 106               # baseline distance in the stacked version

OUT = Path(__file__).resolve().parent.parent / "svg"


def ring(cx, cy, rad):
    return (f"M{cx + rad:g} {cy:g}A{rad:g} {rad:g} 0 1 1 {cx - rad:g} {cy:g}"
            f"A{rad:g} {rad:g} 0 1 1 {cx + rad:g} {cy:g}")


def disc(cx, cy, rad):
    return ring(cx, cy, rad) + "Z"


# Each letter: (left extent, right extent, strokes(x), fills(x)), relative to anchor x.
LETTERS = {
    "t": (-14, 17, lambda x: f"M{x:g} {ASC_TOP}V{BASE}M{x - 14:g} {X_TOP}H{x + 17:g}", None),
    "r": (0, 30, lambda x: (f"M{x:g} {BASE}V{X_TOP}M{x:g} {X_TOP + 24}"
                            f"A24 24 0 0 1 {x + 24:g} {X_TOP}H{x + 30:g}"), None),
    "a": (-R, R, lambda x: ring(x, BOWL_Y, R) + f"M{x + R:g} {X_TOP}V{BASE}", None),
    "v": (0, 50, lambda x: f"M{x:g} {X_TOP}L{x + 25:g} {BASE}L{x + 50:g} {X_TOP}", None),
    "e": (-R, R, lambda x: (f"M{x - R:g} {BOWL_Y - 3}H{x + R - 0.17:g}"
                            f"A{R} {R} 0 1 0 {x + R * 0.74:.2f} {BOWL_Y + R * 0.67:.2f}"), None),
    "l": (0, 0, lambda x: f"M{x:g} {ASC_TOP}V{BASE}", None),
    "i": (0, 0, lambda x: f"M{x:g} {X_TOP}V{BASE}", lambda x: disc(x, X_TOP - 26, 11)),
    "b": (0, 2 * R, lambda x: f"M{x:g} {ASC_TOP}V{BASE}" + ring(x + R, BOWL_Y, R), None),
}


def pin(cx):
    """Filled location pin with a hole; its tip sits on the baseline."""
    tip = BOTTOM
    dist = PIN_R * 2.05
    cy = tip - dist
    py = PIN_R * PIN_R / dist
    px = sqrt(PIN_R * PIN_R - py * py)
    return (f"M{cx:g} {tip:g}L{cx - px:.2f} {cy + py:.2f}"
            f"A{PIN_R} {PIN_R} 0 1 1 {cx + px:.2f} {cy + py:.2f}Z"
            + disc(cx, cy, 5))


def layout(text, with_pin=True):
    """Returns (strokes, fills, width) with the outer left edge at x=0."""
    strokes, fills = "", ""
    cursor = 0.0          # outer x where the next letter may start
    for ch in text:
        if ch == " ":
            cursor += WORD_GAP
            continue
        left, right, s_fn, f_fn = LETTERS[ch]
        anchor = cursor + HALF - left
        strokes += s_fn(anchor)
        if f_fn:
            fills += f_fn(anchor)
        cursor = anchor + right + HALF + GAP
    width = cursor - GAP
    if with_pin:
        cx = width + GAP + 3 + PIN_R
        fills += pin(cx)
        width = cx + PIN_R
    return strokes, fills, width


def group(strokes, fills, color, transform=""):
    tr = f' transform="{transform}"' if transform else ""
    out = f"<g{tr}>"
    if strokes:
        out += (f'<path d="{strokes}" fill="none" stroke="{color}" stroke-width="{STROKE}" '
                f'stroke-linecap="round" stroke-linejoin="round"/>')
    if fills:
        out += f'<path d="{fills}" fill="{color}" fill-rule="evenodd"/>'
    return out + "</g>"


def svg(view_w, view_h, body, bg=None, radius=0):
    rect = ""
    if bg:
        rx = f' rx="{radius:g}"' if radius else ""
        rect = f'<rect width="{view_w:g}" height="{view_h:g}"{rx} fill="{bg}"/>'
    return (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {view_w:g} {view_h:g}" '
            f'width="{view_w:g}" height="{view_h:g}" role="img" aria-label="Travel Vibe">'
            f'<title>Travel Vibe</title>{rect}{body}</svg>\n')


def wordmark(color, pad=6):
    strokes, fills, width = layout("travel vibe")
    height = BOTTOM - TOP
    body = group(strokes, fills, color, f"translate({pad} {pad - TOP:g})")
    return svg(round(width + 2 * pad), round(height + 2 * pad), body)


def centered(inner_svg_parts, block_w, block_h, size, scale):
    ox = (size - block_w * scale) / 2
    oy = (size - block_h * scale) / 2 - TOP * scale
    return f'<g transform="translate({ox:.2f} {oy:.2f}) scale({scale:g})">{inner_svg_parts}</g>'


def stacked(color, bg, size=512, radius=0, scale=1.12):
    """Two-line wordmark centered in a square (app icon)."""
    s1, f1, w1 = layout("travel", with_pin=False)
    s2, f2, w2 = layout("vibe")
    inner = group(s1, f1, color) + group(s2, f2, color, f"translate(0 {LINE_STEP})")
    block_w = max(w1, w2)
    block_h = BOTTOM - TOP + LINE_STEP
    return svg(size, size, centered(inner, block_w, block_h, size, scale), bg=bg, radius=radius)


def monogram(color, bg, size=200, radius=0, scale=1.05):
    """'tv' plus the pin, for favicons and very small icons."""
    strokes, fills, width = layout("tv")
    inner = group(strokes, fills, color)
    return svg(size, size, centered(inner, width, BOTTOM - TOP, size, scale), bg=bg, radius=radius)


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    files = {
        "wordmark-white.svg": wordmark("#fff"),
        "wordmark-black.svg": wordmark("#000"),
        "icon.svg": stacked("#fff", "#000", radius=112),
        "icon-square.svg": stacked("#fff", "#000"),
        "icon-maskable.svg": stacked("#fff", "#000", scale=1.0),
        "icon-light.svg": stacked("#000", "#fff", radius=112),
        "monogram.svg": monogram("#fff", "#000", radius=44),
        "monogram-square.svg": monogram("#fff", "#000"),
    }
    for name, content in files.items():
        (OUT / name).write_text(content, encoding="utf-8")
        print("wrote", OUT / name)


if __name__ == "__main__":
    main()
