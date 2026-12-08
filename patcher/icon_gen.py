"""PureTok icon generator (legacy PNGs + adaptive vector color recoloring)."""

from __future__ import annotations

import io
import struct
from typing import Dict
from PIL import Image, ImageDraw

BG_HEX = 0xFF0B1412
MINT_HEX = 0xFF34D399
EMERALD_HEX = 0xFF10B981

# Original TikTok adaptive icon colors -> PureTok emerald/mint palette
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


def recolor_binary_xml_colors(data: bytes, mapping: Dict[int, int] = ADAPTIVE_COLOR_MAP) -> bytes:
    """Replace 32-bit ARGB color integers in compiled Android binary XML in-place."""
    buf = bytearray(data)
    # In Android binary XML, Res_value for TYPE_INT_COLOR_* stores 4-byte little-endian ARGB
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


def _draw_note_layer(draw: ImageDraw.ImageDraw, s: float, dx: float, dy: float, color: tuple) -> None:
    """Draw a clean musical note glyph on a 108x108 coordinate grid scaled by s."""
    # Stem
    x0, y0, x1, y1 = (55.5 + dx) * s, (27.0 + dy) * s, (63.5 + dx) * s, (64.0 + dy) * s
    draw.rectangle([x0, y0, x1, y1], fill=color)
    # Note head (ring)
    cx, cy = (47.5 + dx) * s, (64.0 + dy) * s
    r_out = 16.0 * s
    r_in = 8.2 * s
    draw.ellipse([cx - r_out, cy - r_out, cx + r_out, cy + r_out], fill=color)
    draw.ellipse([cx - r_in, cy - r_in, cx + r_in, cy + r_in], fill=(11, 20, 18, 255))
    # Cut upper-left arc inside ring gap to match classic split-stem note look
    # Flag / hook at top right
    pts = [
        ((55.5 + dx) * s, (27.0 + dy) * s),
        ((63.5 + dx) * s, (27.0 + dy) * s),
        ((67.5 + dx) * s, (37.5 + dy) * s),
        ((77.5 + dx) * s, (42.5 + dy) * s),
        ((77.5 + dx) * s, (50.0 + dy) * s),
        ((65.5 + dx) * s, (45.0 + dy) * s),
        ((55.5 + dx) * s, (36.5 + dy) * s),
    ]
    draw.polygon(pts, fill=color)


def render_icon_png(size: int) -> bytes:
    """Render a crisp supersampled PureTok note icon PNG of size x size."""
    scale = 4
    px = size * scale
    s = px / 108.0
    img = Image.new("RGBA", (px, px), (11, 20, 18, 0))
    draw = ImageDraw.Draw(img)

    # Rounded square dark background (OLED friendly)
    radius = int(24.0 * s)
    draw.rounded_rectangle([0, 0, px - 1, px - 1], radius=radius, fill=(11, 20, 18, 255))

    # Subtle mint & emerald offset layers + crisp white note in front
    _draw_note_layer(draw, s, -2.4, -1.8, (52, 211, 153, 255))   # #34D399 mint
    _draw_note_layer(draw, s, 2.4, 1.8, (16, 185, 129, 255))     # #10B981 emerald
    # Re-fill center cutout cleanly before main white note
    cx, cy = 47.5 * s, 64.0 * s
    r_in = 8.2 * s
    draw.ellipse([cx - r_in, cy - r_in, cx + r_in, cy + r_in], fill=(11, 20, 18, 255))
    _draw_note_layer(draw, s, 0.0, 0.0, (255, 255, 255, 255))

    out_img = img.resize((size, size), Image.Resampling.LANCZOS)
    buf = io.BytesIO()
    out_img.save(buf, format="PNG", optimize=True)
    return buf.getvalue()
