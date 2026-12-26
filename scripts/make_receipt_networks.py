#!/usr/bin/env python3
"""Makes the two files with which the app reads printed receipts: one for Latin letters and one for Arabic ones.

They are the line networks of Tesseract's "tessdata_fast", version 4.1.0, Apache License 2.0:
https://github.com/tesseract-ocr/tessdata_fast. A file there also holds dictionaries, which are most of its size and
which the app does not use. This script takes out the network, its letters and their codes, and changes nothing in them.

Usage: python3 scripts/make_receipt_networks.py FOLDER
       FOLDER holds the originals, fra.traineddata and Arabic.traineddata (from the folder "script" there).
       With --download they are fetched into it first.

The app reads a file only if it has the checksum that this script prints, see ReceiptNetworks.kt.
"""
import hashlib
import pathlib
import struct
import sys
import urllib.request

SOURCE = "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/4.1.0/"
ORIGINALS = {
    "latin": ("fra.traineddata", "", "ced037562e8c80c13122dece28dd477d399af80911a28791a66a63ac1e3445ca"),
    "arabic": ("Arabic.traineddata", "script/", "47c262ac4e843c024df87ffa1363b77a821a843c069c71ef7650f4d2ecfea1e8"),
}
TARGET = pathlib.Path(__file__).parent.parent / "app/src/receipts/assets/receipts"
# The parts of an original, by their place in its list
NETWORK, LETTERS, CODES = 17, 21, 22


def parts_of(data):
    count = struct.unpack_from("<i", data)[0]
    starts = struct.unpack_from(f"<{count}q", data, 4)
    ends = sorted(start for start in starts if start >= 0) + [len(data)]
    return {place: data[start:ends[ends.index(start) + 1]] for place, start in enumerate(starts) if start >= 0}


def letters_of(part):
    lines = part.decode("utf-8").split("\n")
    letters = [line.split(" ")[0] for line in lines[1:1 + int(lines[0])]]
    # The first one is called NULL and is the space
    return [" "] + letters[1:]


def codes_of(part):
    count, place, codes = struct.unpack_from("<I", part)[0], 4, []
    for _ in range(count):
        length = struct.unpack_from("<i", part, place + 1)[0]
        codes.append(struct.unpack_from(f"<{length}i", part, place + 5))
        place += 5 + 4 * length
    return codes


def make(data):
    parts = parts_of(data)
    letters, codes = letters_of(parts[LETTERS]), codes_of(parts[CODES])
    made = b"LINE\x01" + struct.pack("<H", len(letters))
    for letter in letters:
        made += struct.pack("B", len(letter.encode())) + letter.encode()
    made += struct.pack("<H", len(codes))
    for code in codes:
        made += struct.pack(f"<B{len(code)}H", len(code), *code)
    return made + parts[NETWORK]


def main():
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    folder = pathlib.Path(sys.argv[1])
    TARGET.mkdir(parents=True, exist_ok=True)
    for name, (original, place, checksum) in ORIGINALS.items():
        path = folder / original
        if "--download" in sys.argv:
            urllib.request.urlretrieve(SOURCE + place + original, path)
        data = path.read_bytes()
        if hashlib.sha256(data).hexdigest() != checksum:
            sys.exit(f"{path} is not the original from version 4.1.0")
        made = make(data)
        (TARGET / f"{name}.net").write_bytes(made)
        print(f"{name}: {len(made)} bytes, SHA-256 {hashlib.sha256(made).hexdigest()}")


if __name__ == "__main__":
    main()
