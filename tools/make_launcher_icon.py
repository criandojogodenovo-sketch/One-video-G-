#!/usr/bin/env python3
"""Flame Editor — official launcher icon generator (RONDA 5, PONTO 7).

Takes the official image (fox on a black background) AS IS — it is only
scaled (LANCZOS) and masked, never redrawn — and writes, for every density:

  mipmap-<dpi>/ic_launcher.png             legacy square launcher icon (48 dp)
  mipmap-<dpi>/ic_launcher_round.png       the same, clipped to a circle (48 dp)
  mipmap-<dpi>/ic_launcher_background.png  adaptive background, solid black (108 dp)
  mipmap-<dpi>/ic_launcher_foreground.png  adaptive foreground: the image scaled
                                           into the SAFE ZONE (central 66 dp of 108 dp)
  mipmap-<dpi>/ic_launcher_monochrome.png  themed-icon mask (108 dp): alpha from the
                                           image's non-black pixels, white fill

Usage: make_launcher_icon.py <source.png> <app/src/main/res>
"""
import sys
from pathlib import Path

from PIL import Image, ImageDraw

DENSITIES = {"mdpi": 1.0, "hdpi": 1.5, "xhdpi": 2.0, "xxhdpi": 3.0, "xxxhdpi": 4.0}
LEGACY_DP = 48
ADAPTIVE_DP = 108
SAFE_ZONE_DP = 66          # Android adaptive-icon safe zone (central circle)


def scaled(image: Image.Image, px: int) -> Image.Image:
    return image.resize((px, px), Image.LANCZOS)


def circle_mask(px: int) -> Image.Image:
    # 4x supersampled circle for a smooth edge
    mask = Image.new("L", (px * 4, px * 4), 0)
    ImageDraw.Draw(mask).ellipse((0, 0, px * 4 - 1, px * 4 - 1), fill=255)
    return mask.resize((px, px), Image.LANCZOS)


def monochrome(image: Image.Image) -> Image.Image:
    """White where the source is not black (soft ramp on the max channel)."""
    rgb = image.convert("RGB")
    out = Image.new("RGBA", rgb.size, (255, 255, 255, 0))
    px = rgb.load()
    op = out.load()
    lo, hi = 24, 96
    for y in range(rgb.height):
        for x in range(rgb.width):
            r, g, b = px[x, y]
            m = max(r, g, b)
            if m <= lo:
                continue
            a = 255 if m >= hi else int(255 * (m - lo) / (hi - lo))
            op[x, y] = (255, 255, 255, a)
    return out


def fox_extent(image: Image.Image) -> tuple[float, tuple[int, int, int, int]]:
    """(radius of the non-black pixels around the centre / half the width,
    bounding box of the non-black pixels with an 8% margin) — measured on
    the source, so the fox (not the image's black margins) fills the zones."""
    rgb = image.convert("RGB")
    w, h = rgb.size
    px = rgb.load()
    min_x, min_y, max_x, max_y = w, h, -1, -1
    max_dist = 0.0
    cx, cy = (w - 1) / 2.0, (h - 1) / 2.0
    for y in range(h):
        for x in range(w):
            r, g, b = px[x, y]
            if max(r, g, b) > 40:
                min_x, min_y = min(min_x, x), min(min_y, y)
                max_x, max_y = max(max_x, x), max(max_y, y)
                max_dist = max(max_dist, ((x - cx) ** 2 + (y - cy) ** 2) ** 0.5)
    bw, bh = max_x - min_x + 1, max_y - min_y + 1
    side = int(max(bw, bh) * 1.16)          # 8% margin on each side
    ox, oy = (min_x + max_x) // 2, (min_y + max_y) // 2
    box = (max(0, ox - side // 2), max(0, oy - side // 2),
           min(w, ox + side // 2), min(h, oy + side // 2))
    return max_dist / (w / 2.0), box


def main(source: str, res: str) -> None:
    src = Image.open(source).convert("RGB")
    if src.width != src.height:
        raise SystemExit("the official image must be square")
    extent_ratio, crop_box = fox_extent(src)
    res_path = Path(res)
    for dpi, scale in DENSITIES.items():
        folder = res_path / f"mipmap-{dpi}"
        folder.mkdir(parents=True, exist_ok=True)
        legacy_px = int(round(LEGACY_DP * scale))
        adapt_px = int(round(ADAPTIVE_DP * scale))
        safe_px = int(round(SAFE_ZONE_DP * scale))
        # The image width that makes the FOX span exactly the safe zone
        # (the image keeps its black margins; only its scale changes).
        safe_image_px = int(round(safe_px / extent_ratio))

        # Legacy square: the fox (cropped to its bounding box + margin) at 48 dp.
        legacy_src = scaled(src.crop(crop_box), legacy_px * 4)
        legacy_src.resize((legacy_px, legacy_px), Image.LANCZOS).convert("RGBA").save(
            folder / "ic_launcher.png"
        )
        # Round: the same, clipped to the inscribed circle.
        round_icon = legacy_src.resize((legacy_px, legacy_px), Image.LANCZOS).convert("RGBA")
        round_icon.putalpha(circle_mask(legacy_px))
        round_icon.save(folder / "ic_launcher_round.png")

        # Adaptive background: the image's own background colour (black).
        bg = Image.new("RGBA", (adapt_px, adapt_px), (0, 0, 0, 255))
        bg.save(folder / "ic_launcher_background.png")

        # Adaptive foreground: the WHOLE official image, scaled so the fox
        # spans the safe zone (central 66 dp of the 108 dp canvas), centred.
        fg = Image.new("RGBA", (adapt_px, adapt_px), (0, 0, 0, 0))
        safe = scaled(src, safe_image_px).convert("RGBA")
        off = (adapt_px - safe_image_px) // 2
        fg.paste(safe, (off, off))
        fg.save(folder / "ic_launcher_foreground.png")

        # Monochrome (themed) icon: the mask of the same safe-zone placement.
        mask = monochrome(safe)
        mono = Image.new("RGBA", (adapt_px, adapt_px), (255, 255, 255, 0))
        mono.paste(mask, (off, off), mask.getchannel("A"))
        mono.save(folder / "ic_launcher_monochrome.png")
        print(f"{dpi}: {legacy_px}px legacy, {adapt_px}px adaptive, "
              f"image {safe_image_px}px so the fox spans the {safe_px}px safe zone")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit(__doc__)
    main(sys.argv[1], sys.argv[2])
