#!/usr/bin/env python3
"""Draws design/sheet.png: every sketch and the mark that was chosen, at 192, 72 and 48 pixels.

The three shapes are those launchers cut icons into. The last columns show the sketch in one
colour, as a themed icon and as a notification.
"""
import sys
import xml.etree.ElementTree as ElementTree

from PIL import Image, ImageDraw, ImageFont

sys.dont_write_bytecode = True  # Keeps Python's own files out of this folder
from make_icons import HERE, MARK, SHOWN, SMOOTH, brand_colour, draw, read_svg

PAPERS = ("#FFFFFF", "#121418")
SIZES = [(192, "circle"), (72, "circle"), (72, "squircle"), (72, "square"), (48, "circle"), (48, "squircle"), (48, "square")]
ROW, GAP, TEXT = 236, 12, 28


def shape(kind, size):
    """What a launcher leaves of an icon, as a mask."""
    large = size * SMOOTH
    mask = Image.new("L", (large, large), 0)
    pen = ImageDraw.Draw(mask)
    if kind == "circle":
        pen.ellipse((0, 0, large - 1, large - 1), fill=255)
    elif kind == "square":
        pen.rounded_rectangle((0, 0, large - 1, large - 1), radius=large // 12, fill=255)
    else:
        for y in range(large):
            across = (1 - abs(2 * (y + 0.5) / large - 1) ** 5) ** 0.2 * large / 2
            pen.line((large / 2 - across, y, large / 2 + across, y), fill=255)
    return mask.reduce(SMOOTH)


def icon(shapes, canvas, share, size, kind, ground, colour=None):
    """[share] is how much of the icon the drawing's canvas takes."""
    picture = Image.new("RGB", (size, size), ground)
    edge = size * (1 - share) / 2
    draw(picture, shapes, lambda x, y: (edge + x * size * share / canvas, edge + y * size * share / canvas), colour)
    return picture, shape(kind, size)


def main():
    brand = brand_colour()
    drawings = [(path, 1.0) for path in sorted((HERE / "sketches").glob("*.svg"))]
    drawings.append((HERE / "mark.svg", MARK / SHOWN))
    side = sum(size + GAP for size, _ in SIZES) + GAP
    sheet = Image.new("RGB", (2 * side + 190, ROW * len(drawings)), "#E3E5E9")
    pen = ImageDraw.Draw(sheet)
    font = ImageFont.load_default(size=15)
    for index, paper in enumerate(PAPERS):
        pen.rectangle((index * side, 0, (index + 1) * side - 1, sheet.height), fill=paper)

    for row, (path, share) in enumerate(drawings):
        shapes, canvas = read_svg(path)
        title = ElementTree.parse(path).getroot().findtext("{http://www.w3.org/2000/svg}title")
        top = row * ROW + TEXT
        pen.text((GAP, top - 21), title or "Chosen: the two halves of one coin on an even line", fill="#3A3F45", font=font)
        for index in range(len(PAPERS)):
            x = index * side + GAP
            for size, kind in SIZES:
                picture, mask = icon(shapes, canvas, share, size, kind, brand)
                sheet.paste(picture, (x, top + (192 - size) // 2), mask)
                x += size + GAP
        x = 2 * side + 14
        themed, mask = icon(shapes, canvas, share, 96, "circle", "#CFE8DB", "#0C3427")
        sheet.paste(themed, (x, top + 48), mask)
        small, _ = icon(shapes, canvas, 1.0 if share < 1 else 1.15, 24, "square", "#E3E5E9", "#1B1D20")
        sheet.paste(small, (x + 124, top + 84))
    sheet.quantize(128, dither=Image.Dither.NONE).save(HERE / "sheet.png", optimize=True)


if __name__ == "__main__":
    main()
