#!/usr/bin/env python3
"""Fetches icons of the interface from Google's Material Symbols, rounded, in the one weight and size the app uses.

They are drawable resources called symbol_NAME, and symbol_NAME_filled for what is chosen. The names
are those of https://fonts.google.com/icons. Google's files contain many lines of no length, left
over from the font they are made from. Those are taken out: nothing that can be seen changes, and
the files are a third smaller.

Usage: python3 scripts/import_symbols.py NAME [NAME:filled ...]
       python3 scripts/import_symbols.py --self-test
"""
import pathlib
import re
import sys
import urllib.request

SOURCE = "https://raw.githubusercontent.com/google/material-design-icons/master/symbols/android/{0}/materialsymbolsrounded/{0}{1}_24px.xml"
DRAWABLES = pathlib.Path(__file__).resolve().parent.parent / "app/src/main/res/drawable"
VECTOR = """<?xml version="1.0" encoding="utf-8"?>
<!-- From Material Symbols by Google, Apache License 2.0. See scripts/import_symbols.py -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp"
    android:height="24dp"{0}
    android:viewportWidth="960"
    android:viewportHeight="960">
{1}
</vector>
"""
POINTS = {"M": 1, "L": 1, "Q": 2, "C": 3}


def without_empty_lines(path):
    """Leaves out each line that ends where it began, and each figure of which nothing is left."""
    rest = re.sub(r"[MLQCZ]|-?\d*\.?\d+|[\s,]+", "", path)
    if rest:
        raise ValueError(f"Unknown commands in a path: {rest[:20]}")
    result = ""
    for figure in re.findall(r"M[^M]*", path):
        here = start = None
        lines = ""
        for command, numbers in re.findall(r"([MLQCZ])([^MLQCZ]*)", figure):
            if command == "Z":
                lines += "Z" if lines else ""
                here = start
                continue
            values = re.findall(r"-?\d*\.?\d+", numbers)
            points = [tuple(values[i:i + 2]) for i in range(0, len(values), 2)]
            if len(points) != POINTS[command]:
                raise ValueError(f"Unexpected numbers after {command}: {numbers}")
            if command == "M":
                here = start = points[0]
            elif any(point != here for point in points):
                lines += command + " ".join(",".join(point) for point in points)
                here = points[-1]
        if lines.strip("Z"):
            result += "M" + ",".join(start) + lines
    return result


def convert(source):
    paths = "\n".join(
        f'    <path\n        android:fillColor="#FF000000"\n        android:pathData="{without_empty_lines(path)}" />'
        for path in re.findall(r'android:pathData="([^"]+)"', source)
    )
    if not paths or "fillType" in source or "<group" in source:
        raise ValueError("The file looks different from the others")
    mirrored = '\n    android:autoMirrored="true"' if 'autoMirrored="true"' in source else ""
    return VECTOR.format(mirrored, paths)


def self_test():
    assert without_empty_lines("M1,2L1,2L3,4Q3,4 3,4Q3,4 5,6L1,2ZM7,7L7,7Q7,7 7,7Z") == "M1,2L3,4Q3,4 5,6L1,2Z"
    assert without_empty_lines("M1,1L2,2ZL3,3Z") == "M1,1L2,2ZL3,3Z"
    print("Self-test passed.")


def main(arguments):
    if arguments == ["--self-test"]:
        self_test()
        return
    if not arguments:
        sys.exit(__doc__)
    for argument in arguments:
        name, _, style = argument.partition(":")
        with urllib.request.urlopen(SOURCE.format(name, "_fill1" if style else "")) as answer:
            source = answer.read().decode()
        (DRAWABLES / f"symbol_{name}{'_filled' if style else ''}.xml").write_text(convert(source))


if __name__ == "__main__":
    main(sys.argv[1:])
