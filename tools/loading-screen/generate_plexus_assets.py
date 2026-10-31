"""Generates Plexus Mod Loader's loading screen pixel art (the spinning gold cube of the Plexus logo).

Run from the repository root with Pillow installed:

    python -I tools/loading-screen/generate_plexus_assets.py

It writes, all original artwork of this repository:
  - plexus-bridge-forge/src/main/resources/dev/plexusmodloader/compat/forge/earlyscreen/
      neoforge_spinner.png  151 x 3584: 28 frames of 151 x 128, in place of NeoForge's running fox
      neoforge_icon.png     100 x 100: the early window's icon
      forge_spinner.png     128 x 4096: 32 frames of 128 x 128, in place of Forge's anvil
      forge_logo.png        589 x 94: the cube and PLEXUS, in place of Forge's logo
  - plexus-game-v26_*/src/main/resources/dev/plexusmodloader/game/layer/v26_*/client/plexus_cube.png
      32 x 768: 24 frames of 32 x 32 for the in-game loading overlay
  - plexus-early-window/src/main/resources/dev/plexusmodloader/earlywindow/
      plexus_cube.png         the same sheet, for Plexus Mod Loader's own early loading window
      plexus_icon.png         100 x 100: that window's icon (the same as neoforge_icon.png)

The cube turns a quarter around its vertical axis per loop, so the last frame leads into the first.
"""

import math
import pathlib
import sys

from PIL import Image, ImageDraw

ROOT = pathlib.Path(__file__).resolve().parents[2]
EARLY = ROOT / "plexus-bridge-forge/src/main/resources/dev/plexusmodloader/compat/forge/earlyscreen"
LAYER_VERSIONS = ["v26_1", "v26_2", "v26_3"]
EARLY_WINDOW = ROOT / "plexus-early-window/src/main/resources/dev/plexusmodloader/earlywindow"

# The Plexus logo's golds (site/static/img/logo.svg).
EDGE_FRONT = (255, 193, 7, 255)
EDGE_TOP = (255, 224, 130, 255)
EDGE_BACK = (176, 120, 0, 150)
FACE_TOP = (255, 213, 79, 110)
FACE_LEFT = (245, 183, 0, 70)
FACE_RIGHT = (230, 149, 0, 90)


def cube_frame(size, angle, extent=0.245):
    """One frame, size x size pixels, of the cube turned by angle radians around its vertical axis.

    extent is half the cube's edge as a share of size.
    """
    image = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    half = 1.0
    corners = [(x, y, z) for x in (-half, half) for y in (-half, half) for z in (-half, half)]
    tilt = math.radians(30)
    scale = size * extent
    projected = []
    for x, y, z in corners:
        # Around the vertical axis, then tipped towards the viewer.
        rx = x * math.cos(angle) - z * math.sin(angle)
        rz = x * math.sin(angle) + z * math.cos(angle)
        ry = y * math.cos(tilt) - rz * math.sin(tilt)
        depth = y * math.sin(tilt) + rz * math.cos(tilt)
        projected.append((size / 2 + rx * scale, size / 2 - ry * scale + size * 0.02, depth))
    # Corner i has x = bit 2, y = bit 1, z = bit 0 (0: -1, 1: +1).
    sides = [[0, 1, 3, 2], [4, 5, 7, 6], [0, 2, 6, 4], [1, 3, 7, 5]]
    top = [2, 3, 7, 6]
    bottom = [0, 1, 5, 4]
    draw = ImageDraw.Draw(image, "RGBA")
    # A side is seen when its centre is nearer the viewer than the cube's centre.
    seen = sorted(
        (sum(projected[i][2] for i in face) / 4, face)
        for face in sides
        if sum(projected[i][2] for i in face) / 4 > 0
    )
    shades = [FACE_LEFT, FACE_RIGHT]
    for n, (_, face) in enumerate(seen):
        draw.polygon([projected[i][:2] for i in face], fill=shades[n % 2])
    draw.polygon([projected[i][:2] for i in top], fill=FACE_TOP)
    edges = set()
    for face in sides + [top, bottom]:
        for a, b in zip(face, face[1:] + face[:1]):
            edges.add(tuple(sorted((a, b))))
    width = max(1, round(size / 16))
    for a, b in sorted(edges, key=lambda e: projected[e[0]][2] + projected[e[1]][2]):
        hidden = (projected[a][2] + projected[b][2]) / 2 < -0.05
        top_edge = corners[a][1] > 0 and corners[b][1] > 0
        colour = EDGE_BACK if hidden else (EDGE_TOP if top_edge else EDGE_FRONT)
        draw.line([projected[a][:2], projected[b][:2]], fill=colour, width=max(1, width - 1) if hidden else width)
    return image


def frames(size, count):
    return [cube_frame(size, (math.pi / 2) * i / count) for i in range(count)]


def scaled(image, factor):
    return image.resize((image.width * factor, image.height * factor), Image.NEAREST)


def sheet(cells, cell_width, cell_height, factor):
    out = Image.new("RGBA", (cell_width, cell_height * len(cells)), (0, 0, 0, 0))
    for i, cell in enumerate(cells):
        big = scaled(cell, factor)
        x = (cell_width - big.width) // 2
        y = cell_height * i + (cell_height - big.height) // 2
        out.alpha_composite(big, (x, y))
    return out


# A 5 x 7 pixel font for the letters of PLEXUS.
GLYPHS = {
    "P": ["1111.", "1...1", "1...1", "1111.", "1....", "1....", "1...."],
    "O": [".111.", "1...1", "1...1", "1...1", "1...1", "1...1", ".111."],
    "L": ["1....", "1....", "1....", "1....", "1....", "1....", "11111"],
    "Y": ["1...1", "1...1", ".1.1.", "..1..", "..1..", "..1..", "..1.."],
}


def word(text, pixel, colour, shadow):
    letter_width = 5 * pixel
    gap = pixel
    width = len(text) * letter_width + (len(text) - 1) * gap + pixel
    image = Image.new("RGBA", (width, 7 * pixel + pixel), (0, 0, 0, 0))
    draw = ImageDraw.Draw(image)
    for offset, fill in ((pixel, shadow), (0, colour)):
        for n, letter in enumerate(text):
            for row, line in enumerate(GLYPHS[letter]):
                for column, bit in enumerate(line):
                    if bit == "1":
                        x = n * (letter_width + gap) + column * pixel + offset
                        y = row * pixel + offset
                        draw.rectangle([x, y, x + pixel - 1, y + pixel - 1], fill=fill)
    return image


def icon(size):
    image = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    draw = ImageDraw.Draw(image)
    draw.ellipse([1, 1, size - 2, size - 2], fill=(21, 18, 40, 255), outline=(61, 52, 104, 255), width=3)
    cube = scaled(cube_frame(32, math.radians(45), 0.2), 3)
    image.alpha_composite(cube, ((size - cube.width) // 2, (size - cube.height) // 2))
    return image


def main():
    EARLY.mkdir(parents=True, exist_ok=True)
    sheet(frames(32, 28), 151, 128, 3).save(EARLY / "neoforge_spinner.png", optimize=True)
    sheet(frames(32, 32), 128, 128, 3).save(EARLY / "forge_spinner.png", optimize=True)
    icon(100).save(EARLY / "neoforge_icon.png", optimize=True)

    logo = Image.new("RGBA", (589, 94), (0, 0, 0, 0))
    cube = scaled(cube_frame(47, math.radians(45), 0.28), 2)
    text = word("PLEXUS", 11, (255, 255, 255, 255), (120, 20, 26, 255))
    total = cube.width + 24 + text.width
    x = (logo.width - total) // 2
    logo.alpha_composite(cube, (x, (logo.height - cube.height) // 2))
    logo.alpha_composite(text, (x + cube.width + 24, (logo.height - text.height) // 2))
    logo.save(EARLY / "forge_logo.png", optimize=True)

    overlay = sheet(frames(32, 24), 32, 32, 1)
    for version in LAYER_VERSIONS:
        target = ROOT / f"plexus-game-{version}/src/main/resources/dev/plexusmodloader/game/layer/{version}/client"
        target.mkdir(parents=True, exist_ok=True)
        overlay.save(target / "plexus_cube.png", optimize=True)
    EARLY_WINDOW.mkdir(parents=True, exist_ok=True)
    overlay.save(EARLY_WINDOW / "plexus_cube.png", optimize=True)
    icon(100).save(EARLY_WINDOW / "plexus_icon.png", optimize=True)

    if len(sys.argv) > 1:
        preview = pathlib.Path(sys.argv[1])
        preview.mkdir(parents=True, exist_ok=True)
        row = Image.new("RGBA", (128 * 8, 128), (239, 50, 61, 255))
        for i, frame in enumerate(frames(32, 32)[::4]):
            row.alpha_composite(scaled(frame, 4), (i * 128, 0))
        row.save(preview / "spin_preview.png")
        logo_bg = Image.new("RGBA", logo.size, (239, 50, 61, 255))
        logo_bg.alpha_composite(logo)
        logo_bg.save(preview / "logo_preview.png")
        icon_bg = Image.new("RGBA", (100, 100), (90, 90, 90, 255))
        icon_bg.alpha_composite(icon(100))
        icon_bg.save(preview / "icon_preview.png")


if __name__ == "__main__":
    main()
