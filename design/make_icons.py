#!/usr/bin/env python3
"""Makes every form of the app's mark from design/mark.svg.

Run it from anywhere after changing mark.svg or the colour "brand" in values/colors.xml:

    python3 design/make_icons.py

It writes the launcher icon (all layers, and pictures for Android 7), the notification symbol,
the mark on its tile for screens inside the app, the widget's preview and the store's pictures.
The start screen uses the launcher icon's front layer. Needs Pillow.
"""
import math
import pathlib
import re
import sys
import xml.etree.ElementTree as ElementTree

from PIL import Image, ImageDraw

HERE = pathlib.Path(__file__).resolve().parent
RES = HERE.parent / "app/src/main/res"

# An adaptive icon is 108dp wide and launchers show the middle 72dp. The mark's canvas takes 60dp of them.
ICON, SHOWN, MARK = 108, 72, 60
SMOOTH = 8  # Pictures are drawn this many times larger and then reduced

PNG_SIZES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}

ARGUMENTS = {"M": 2, "L": 2, "H": 1, "V": 1, "C": 6, "S": 4, "Q": 4, "T": 2, "A": 7, "Z": 0}
NUMBER = re.compile(r"[\s,]*([-+]?(?:\d+\.?\d*|\.\d+)(?:[eE][-+]?\d+)?)")
FLAG = re.compile(r"[\s,]*([01])")


# --- Reading the drawing

def parse_path(data):
    """Path data as a list of (command, numbers), with repeated commands written out."""
    commands, position, letter = [], 0, None
    while True:
        position += len(re.match(r"[\s,]*", data[position:]).group())
        if position >= len(data):
            return commands
        if data[position].isalpha():
            letter = data[position]
            position += 1
        elif letter in "Mm":
            letter = "L" if letter == "M" else "l"
        numbers = []
        for index in range(ARGUMENTS[letter.upper()]):
            # The two flags of an arc may be written without anything between them
            pattern = FLAG if letter in "Aa" and index in (3, 4) else NUMBER
            match = pattern.match(data, position)
            if match is None:
                sys.exit(f"Can't read the path at '{data[position:position + 20]}'")
            numbers.append(float(match.group(1)))
            position = match.end()
        commands.append((letter, numbers))


def read_svg(path):
    """The filled paths of a drawing as (colour, commands), and the width of its square canvas."""
    root = ElementTree.parse(path).getroot()
    left, top, width, height = map(float, root.get("viewBox").split())
    if (left, top) != (0, 0) or width != height:
        sys.exit("The drawing needs a square viewBox that starts at 0 0")
    shapes = []
    for element in root.iter():
        kind = element.tag.split("}")[-1] if isinstance(element.tag, str) else "comment"
        if kind in ("svg", "g", "title", "desc", "metadata", "comment"):
            if element.get("transform"):
                sys.exit("Transforms are not supported: export the drawing with them applied")
        elif kind == "path" and re.fullmatch(r"#[0-9A-Fa-f]{6}", element.get("fill", "")):
            shapes.append((element.get("fill").upper(), parse_path(element.get("d"))))
        else:
            sys.exit(f"<{kind}> is not supported: turn it into a path with a fill like #FFFFFF")
    return shapes, width


# --- Drawing it as a picture

def arc(x1, y1, rx, ry, turned, large, sweep, x2, y2):
    """Points on an elliptical arc, by the rules of the SVG standard."""
    phi = math.radians(turned)
    cos, sin = math.cos(phi), math.sin(phi)
    dx, dy = (x1 - x2) / 2, (y1 - y2) / 2
    x, y = cos * dx + sin * dy, -sin * dx + cos * dy
    stretch = max(1, math.sqrt((x / rx) ** 2 + (y / ry) ** 2))
    rx, ry = rx * stretch, ry * stretch
    rest = (rx * y) ** 2 + (ry * x) ** 2
    factor = math.sqrt(max(0, (rx * ry) ** 2 / rest - 1)) * (-1 if large == sweep else 1)
    cx, cy = factor * rx * y / ry, -factor * ry * x / rx
    start = math.atan2((y - cy) / ry, (x - cx) / rx)
    turn = math.atan2((-y - cy) / ry, (-x - cx) / rx) - start
    if sweep and turn < 0:
        turn += 2 * math.pi
    if not sweep and turn > 0:
        turn -= 2 * math.pi
    middle_x, middle_y = (x1 + x2) / 2, (y1 + y2) / 2
    for step in range(1, 65):
        angle = start + turn * step / 64
        px, py = rx * math.cos(angle) + cx, ry * math.sin(angle) + cy
        yield cos * px - sin * py + middle_x, sin * px + cos * py + middle_y


def outlines(commands):
    """The closed outlines of a path, with curves as short lines."""
    result, points = [], []
    x = y = 0.0
    curve = None  # The last control point, for commands that go on smoothly
    for letter, given in commands:
        kind, numbers = letter.upper(), list(given)
        if letter.islower():
            for index in range(len(numbers)):
                if kind == "A" and index < 5:
                    continue
                along_x = kind == "H" or (kind != "V" and (index - (5 if kind == "A" else 0)) % 2 == 0)
                numbers[index] += x if along_x else y
        if kind == "Z":
            if points:
                result.append(points)
                x, y = points[0]
            points = []
            continue
        if kind == "M":
            if len(points) > 2:
                result.append(points)
            points = []
        if not points and kind != "M":
            points = [(x, y)]
        last, curve = curve, None
        if kind == "A":
            points.extend(arc(x, y, *numbers))
        elif kind in "CSQT":
            smooth = (2 * x - last[0], 2 * y - last[1]) if last else (x, y)
            pairs = list(zip(numbers[::2], numbers[1::2]))
            if kind in "ST":
                pairs.insert(0, smooth)
            controls = [(x, y)] + pairs
            for step in range(1, 33):
                t, level = step / 32, controls
                while len(level) > 1:
                    level = [(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t) for a, b in zip(level, level[1:])]
                points.append(level[0])
            curve = controls[-2]
        elif kind == "H":
            points.append((numbers[0], y))
        elif kind == "V":
            points.append((x, numbers[0]))
        else:
            points.append((numbers[0], numbers[1]))
        x, y = points[-1]
    if len(points) > 2:
        result.append(points)
    return result


def coverage(commands, size, place):
    """A mask of [size] pixels for one path. [place] turns the drawing's units into parts of the picture."""
    large = (size[0] * SMOOTH, size[1] * SMOOTH)
    mask = Image.new("L", large, 0)
    pen = ImageDraw.Draw(mask)
    first = 0
    for index, points in enumerate(outlines(commands)):
        area = sum(a[0] * b[1] - b[0] * a[1] for a, b in zip(points, points[1:] + points[:1]))
        if index == 0:
            first = area
        # An outline that runs the other way round is a hole in the first one
        pen.polygon([tuple(v * SMOOTH for v in place(*p)) for p in points], fill=0 if area * first < 0 else 255)
    return mask.reduce(SMOOTH)


def draw(picture, shapes, place, colour=None):
    for fill, commands in shapes:
        picture.paste(colour or fill, (0, 0), coverage(commands, picture.size, place))


def rounded(width, height, radius):
    """A rounded rectangle as path commands."""
    r = min(radius, width / 2, height / 2)
    return parse_path(
        f"M{r},0 H{width - r} A{r},{r} 0 0 1 {width},{r} V{height - r} A{r},{r} 0 0 1 {width - r},{height} "
        f"H{r} A{r},{r} 0 0 1 0,{height - r} V{r} A{r},{r} 0 0 1 {r},0 Z"
    )


# --- The forms

def number(value):
    return f"{value:.4f}".rstrip("0").rstrip(".")


def android_path(commands):
    """Path data the way Android reads it on every version: always something between two numbers."""
    return " ".join(letter + ",".join(number(value) for value in numbers) for letter, numbers in commands)


def vector(name, size, parts, canvas=None):
    """Writes a vector drawable. [parts] are (left, top, scale, shapes)."""
    canvas = canvas or size
    lines = [
        '<?xml version="1.0" encoding="utf-8"?>',
        "<!-- Made by design/make_icons.py from design/mark.svg -->",
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
        f'    android:width="{number(size[0])}dp"',
        f'    android:height="{number(size[1])}dp"',
        f'    android:viewportWidth="{number(canvas[0])}"',
        f'    android:viewportHeight="{number(canvas[1])}">',
    ]
    for left, top, scale, shapes in parts:
        moved = (left, top, scale) != (0, 0, 1)
        if moved:
            lines += [
                "    <group",
                f'        android:scaleX="{number(scale)}"',
                f'        android:scaleY="{number(scale)}"',
                f'        android:translateX="{number(left)}"',
                f'        android:translateY="{number(top)}">',
            ]
        margin = "        " if moved else "    "
        for fill, commands in shapes:
            lines += [
                f"{margin}<path",
                f'{margin}    android:fillColor="{fill}"',
                f'{margin}    android:pathData="{android_path(commands)}" />',
            ]
        if moved:
            lines.append("    </group>")
    lines.append("</vector>")
    (RES / "drawable" / f"{name}.xml").write_text("\n".join(lines) + "\n", encoding="utf-8")


def legacy_icon(shapes, canvas, brand, size, is_round):
    """The whole icon as a picture, for launchers from before Android 8. It keeps a margin of its own."""
    picture = Image.new("RGBA", (size, size), brand + "00")
    margin = size / 24 if is_round else size / 12
    tile = size - 2 * margin
    plate = coverage(rounded(1, 1, 0.5 if is_round else 0.22), picture.size, lambda x, y: (margin + x * tile, margin + y * tile))
    picture.paste(brand, (0, 0), plate)
    left = margin + tile * (SHOWN - MARK) / 2 / SHOWN
    draw(picture, shapes, lambda x, y: (left + x * tile * MARK / SHOWN / canvas, left + y * tile * MARK / SHOWN / canvas))
    return picture


def mix(colour, other, share):
    """[share] of [other] in [colour]."""
    pairs = zip(bytes.fromhex(colour[1:]), bytes.fromhex(other[1:]))
    return "#" + "".join(f"{round(a + (b - a) * share):02X}" for a, b in pairs)


def store_pictures(shapes, canvas, brand):
    """The icon and the banner Google Play asks for. The banner says nothing, so one serves every language."""
    icon = Image.new("RGBA", (512, 512), brand)
    scale = 512 / SHOWN * MARK / canvas
    left = 512 * (SHOWN - MARK) / 2 / SHOWN
    draw(icon, shapes, lambda x, y: (left + x * scale, left + y * scale))
    icon.save(HERE / "store/icon.png", optimize=True)

    banner = Image.new("RGB", (1024, 500), brand)
    quiet = mix(brand, "#FFFFFF", 0.05)
    for middle_x, middle_y, width in ((-60, 472, 860), (1084, 28, 860)):
        s = width / canvas
        draw(banner, shapes, lambda x, y: (middle_x - width / 2 + x * s, middle_y - width / 2 + y * s), quiet)
    s = 300 / canvas
    draw(banner, shapes, lambda x, y: (512 - 150 + x * s, 250 - 150 + y * s))
    banner.save(HERE / "store/featureGraphic.png", optimize=True)


def brand_colour():
    colours = (RES / "values/colors.xml").read_text(encoding="utf-8")
    return re.search(r'<color name="brand">(#[0-9A-Fa-f]{6})</color>', colours).group(1).upper()


def main():
    shapes, canvas = read_svg(HERE / "mark.svg")
    brand = brand_colour()
    in_one_colour = [("#FFFFFF", commands) for _, commands in shapes]
    scale = MARK / canvas

    edge = (ICON - MARK) / 2
    vector("ic_launcher_foreground", (ICON, ICON), [(edge, edge, scale, shapes)])
    vector("ic_launcher_monochrome", (ICON, ICON), [(edge, edge, scale, in_one_colour)])
    vector("ic_notification", (24, 24), [(0, 0, 24 / canvas, in_one_colour)])

    edge = (SHOWN - MARK) / 2
    tile = [("@color/brand", rounded(SHOWN, SHOWN, 18))]
    vector("app_mark", (96, 96), [(0, 0, 1, tile), (edge, edge, scale, shapes)], canvas=(SHOWN, SHOWN))

    # Before Android 12 the list of widgets shows a picture. It has no words, so it fits every language
    card = [("@color/brand", rounded(180, 72, 20))]
    lines = [(16, 18, shapes[-1][0], 64, 8), (16, 34, shapes[0][0], 112, 18)]
    bars = [(left, top, 1, [(colour, rounded(width, height, height / 2))]) for left, top, colour, width, height in lines]
    vector("widget_preview", (180, 72), [(0, 0, 1, card)] + bars)

    for density, size in PNG_SIZES.items():
        folder = RES / f"mipmap-{density}"
        folder.mkdir(exist_ok=True)
        legacy_icon(shapes, canvas, brand, size, is_round=False).save(folder / "ic_launcher.png", optimize=True)
        legacy_icon(shapes, canvas, brand, size, is_round=True).save(folder / "ic_launcher_round.png", optimize=True)

    store_pictures(shapes, canvas, brand)
    print("Done. Look at the changes with git diff --stat before you commit them.")


if __name__ == "__main__":
    main()
