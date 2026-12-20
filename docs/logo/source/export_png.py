"""Exports the logo SVGs to PNG (and favicon.ico) in many sizes.

Needs macOS (AppKit renders the SVG). Usage, from the repository root:
    python3 -I docs/logo/source/export_png.py
"""

import re
import struct
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SVG = ROOT / "svg"
PNG = ROOT / "png"

ICONS = {
    "icon.svg": [1024, 512, 256, 128, 64],              # rounded, for docs and sharing
    "icon-square.svg": [1024, 512, 192, 180, 167, 152, 120],  # PWA / apple-touch-icon (system rounds it)
    "icon-maskable.svg": [512, 192],                    # PWA "purpose": "maskable"
    "icon-light.svg": [512, 256],
    "monogram.svg": [256, 128, 64],
    "monogram-square.svg": [64, 48, 32, 16],            # favicons
}
FOOTER_HEIGHTS = [16, 20, 24, 32, 48, 64]              # rendered at 1x, 2x and 3x
ICO_SIZES = [16, 32, 48]


def build_renderer(tmp):
    out = Path(tmp) / "render"
    subprocess.run(["swiftc", "-O", str(Path(__file__).with_name("render_png.swift")), "-o", str(out)],
                   check=True)
    return out


def ratio(svg_file):
    w, h = map(float, re.search(r'viewBox="0 0 ([\d.]+) ([\d.]+)"', svg_file.read_text()).groups())
    return w / h


def render(renderer, src, dst, width, height):
    dst.parent.mkdir(parents=True, exist_ok=True)
    subprocess.run([str(renderer), str(src), str(dst), str(width), str(height)], check=True)


def write_ico(pngs, dst):
    header = struct.pack("<HHH", 0, 1, len(pngs))
    entries, blobs, offset = b"", b"", 6 + 16 * len(pngs)
    for size, path in pngs:
        data = path.read_bytes()
        entries += struct.pack("<BBBBHHII", size % 256, size % 256, 0, 0, 1, 32, len(data), offset)
        blobs += data
        offset += len(data)
    dst.write_bytes(header + entries + blobs)


def main():
    with tempfile.TemporaryDirectory() as tmp:
        renderer = build_renderer(tmp)
        for name, sizes in ICONS.items():
            for size in sizes:
                render(renderer, SVG / name, PNG / "icons" / f"{Path(name).stem}-{size}.png", size, size)
        for color in ("white", "black"):
            src = SVG / f"wordmark-{color}.svg"
            r = ratio(src)
            for h in FOOTER_HEIGHTS:
                for scale in (1, 2, 3):
                    suffix = "" if scale == 1 else f"@{scale}x"
                    dst = PNG / "footer" / f"wordmark-{color}-{h}{suffix}.png"
                    render(renderer, src, dst, round(h * r * scale), h * scale)
    write_ico([(s, PNG / "icons" / f"monogram-square-{s}.png") for s in ICO_SIZES], ROOT / "favicon.ico")
    print("done:", sum(1 for _ in PNG.rglob("*.png")), "PNG files + favicon.ico")


if __name__ == "__main__":
    main()
