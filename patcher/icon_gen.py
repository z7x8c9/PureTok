"""PureTok icon generator (smooth Bezier note PNGs + adaptive vector recoloring)."""

from __future__ import annotations

import io
import re
import struct
from typing import Dict, List, Tuple
from PIL import Image, ImageDraw

BG_HEX = 0xFF0E1214
MINT_HEX = 0xFF2DD4BF
EMERALD_HEX = 0xFF059669

# Adaptive vector color replacement (res/a/apd.xml & res/a/ape.xml)
ADAPTIVE_COLOR_MAP: Dict[int, int] = {
    0xFF161823: BG_HEX,
    0xFF25F4EE: MINT_HEX,
    0xFFFE2C55: EMERALD_HEX,
}

# Exact sizes inside tiktok-48-1-3.apk mipmap/c
LEGACY_PNG_TARGETS: Dict[str, int] = {
    "res/ap/a.png": 56,
    "res/am/b.png": 84,
    "res/an/b.png": 112,
    "res/ao/b.png": 168,
    "res/aq/a.png": 224,
}

# Smooth 108x108 note silhouette paths extracted from TikTok's vector geometry (centered)
_MINT_PATHS = [
    "M48.8,48.9L48.8,46.8C48.16,46.85 47.51,46.8 46.7,46.8C38.82,46.8 32.3,53.31 32.3,61.2C32.3,66.23 34.76,70.57 38.6,73.2C36.09,70.61 34.6,67.13 34.7,63.3C34.6,55.43 40.94,48.99 48.8,48.9Z",
    "M49.75,69.9C53.26,69.9 55.51,67.07 55.7,63.6L55.7,32.1L61.1,32.1C60.98,31.35 60.91,30.68 60.8,30L53,30L53,61.5C52.92,65.07 50.02,67.9 46.4,67.8C45.36,67.9 44.32,67.63 43.4,67.2C44.6,68.81 46.25,69.9 48.5,69.9L49.75,69.9Z",
    "M72.2,42.9L72.2,41.1C69.99,41.11 67.93,40.44 66.2,39.3C67.74,41.09 69.83,42.38 72.2,42.9Z",
]
_EMERALD_PATHS = [
    "M66.2,39.3C64.53,37.37 63.51,34.85 63.5,32.1L61.4,32.1C61.96,35.11 63.73,37.69 66.2,39.3Z",
    "M46.4,54.9C42.75,54.76 39.8,57.72 39.8,61.5C39.8,63.89 41.23,66.09 43.4,67.2C42.55,66.11 42.08,64.79 42.2,63.3C42.08,59.71 45.03,56.75 48.8,56.7C49.34,56.75 49.99,56.86 50.6,57L50.6,48.9C49.96,48.95 49.32,48.9 48.8,48.9C48.54,48.9 48.43,48.91 48.2,48.9L48.2,55.2C47.7,54.87 47.06,54.76 46.4,54.9Z",
    "M72.2,48.6C68.18,48.72 64.07,47.42 61.1,45.3L61.1,61.2C60.96,69.2 54.71,75.7 46.7,75.6C43.55,75.7 40.67,74.73 38.3,73.2C40.97,75.92 44.76,77.7 49.1,77.7C57.02,77.7 63.57,71.2 63.5,63.3L63.5,47.1C66.68,49.41 70.49,50.72 74.6,50.7L74.6,42.9C73.81,42.84 73.03,42.76 72.2,42.6L72.2,48.6Z",
]
_WHITE_PATHS = [
    "M61.1,45.3C64.3,47.62 68.1,48.93 72.2,48.9L72.2,42.9C69.83,42.31 67.75,41.04 66.2,39.3C63.73,37.67 61.94,35.1 61.4,32.1L55.7,32.1L55.7,63.6C55.45,67.19 52.53,70.02 49.1,69.9C46.74,70.02 44.58,68.96 43.51,67.22C41.26,66.18 40,63.95 40.1,61.5C40,57.76 42.98,54.79 46.7,54.9C47.33,54.79 47.7,55.2 48.5,55.2L48.5,48.9C40.74,49.1 34.4,55.53 34.4,63.3C34.4,67.22 35.89,70.68 38.3,73.2C40.67,74.93 43.55,75.9 46.7,75.9C54.67,75.9 61.2,69.4 61.1,61.5L61.1,45.3Z",
]


def recolor_binary_xml_colors(data: bytes, mapping: Dict[int, int] = ADAPTIVE_COLOR_MAP) -> bytes:
    """Replace 32-bit ARGB color integers in compiled Android binary XML in-place."""
    buf = bytearray(data)
    for src, dst in mapping.items():
        old_le = struct.pack("<I", src)
        new_le = struct.pack("<I", dst)
        idx = 0
        while True:
            pos = buf.find(old_le, idx)
            if pos == -1:
                break
            buf[pos:pos + 4] = new_le
            idx = pos + 4
    return bytes(buf)


def _eval_svg_path(d: str, scale: float, ox: float, oy: float, steps: int = 24) -> List[Tuple[float, float]]:
    tokens = re.findall(r"[MLCZmlcz]|-?\d+(?:\.\d+)?", d)
    pts: List[Tuple[float, float]] = []
    i = 0
    cx, cy = 0.0, 0.0
    cmd = "M"
    while i < len(tokens):
        if tokens[i].isalpha():
            cmd = tokens[i]
            i += 1
            if cmd in ("Z", "z"):
                continue
        if cmd == "M":
            cx, cy = float(tokens[i]), float(tokens[i + 1])
            i += 2
            pts.append((ox + cx * scale, oy + cy * scale))
            cmd = "L"
        elif cmd == "L":
            cx, cy = float(tokens[i]), float(tokens[i + 1])
            i += 2
            pts.append((ox + cx * scale, oy + cy * scale))
        elif cmd == "C":
            x1, y1, x2, y2, x3, y3 = map(float, tokens[i:i + 6])
            i += 6
            x0, y0 = cx, cy
            for k in range(1, steps + 1):
                t = k / steps
                mt = 1.0 - t
                px = mt * mt * mt * x0 + 3 * mt * mt * t * x1 + 3 * mt * t * t * x2 + t * t * t * x3
                py = mt * mt * mt * y0 + 3 * mt * mt * t * y1 + 3 * mt * t * t * y2 + t * t * t * y3
                pts.append((ox + px * scale, oy + py * scale))
            cx, cy = x3, y3
    return pts


def render_icon_png(size: int) -> bytes:
    """Render a smooth 6x supersampled PureTok note icon PNG of size x size."""
    ss = 6
    px = size * ss
    img = Image.new("RGBA", (px, px), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)

    # Rounded squircle-style dark background (clean OLED surface)
    radius = int(px * 0.23)
    draw.rounded_rectangle([0, 0, px - 1, px - 1], radius=radius, fill=(14, 18, 20, 255))

    # Scale original 108x108 vector grid slightly larger (1.18x) centered cleanly
    s = (px / 108.0) * 1.18
    shift = -px * 0.09

    for d in _MINT_PATHS:
        draw.polygon(_eval_svg_path(d, s, shift, shift), fill=(45, 212, 191, 255))
    for d in _EMERALD_PATHS:
        draw.polygon(_eval_svg_path(d, s, shift, shift), fill=(5, 150, 105, 255))
    for d in _WHITE_PATHS:
        draw.polygon(_eval_svg_path(d, s, shift, shift), fill=(255, 255, 255, 255))

    out_img = img.resize((size, size), Image.Resampling.LANCZOS)
    buf = io.BytesIO()
    out_img.save(buf, format="PNG", optimize=True)
    return buf.getvalue()
