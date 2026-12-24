#!/usr/bin/env python3
"""Says what a release APK consists of and what a phone downloads of it, and fails above a limit.

An app grows a little with every library and every version, and nobody notices. People with
little room on their phone, or with a slow connection, do.

Google Play makes an APK for each kind of phone from the bundle, with the native code for its
processor only, and sends it compressed. So the download is counted here as everything but
the native code for other processors, compressed file by file. That comes close to what the
Play Console says; the APK itself is several times as large.

Usage: python3 scripts/app_size.py app-release.apk [--limit KILOBYTES]
       python3 scripts/app_size.py --self-test
"""
import re
import sys
import zipfile
import zlib

NATIVE = re.compile(r"lib/([^/]+)/")
# What nearly all phones have by now
PHONE = "arm64-v8a"
PARTS = [
    ("code", re.compile(r"classes\d*\.dex$")),
    ("texts, colors and layouts (table)", re.compile(r"resources\.arsc$")),
    ("resource files", re.compile(r"res/")),
    ("baseline profile", re.compile(r"assets/dexopt/")),
    ("assets", re.compile(r"assets/")),
    ("signature and notes of libraries", re.compile(r"")),
]


def part_of(name):
    native = NATIVE.match(name)
    return f"native code for {native[1]}" if native else next(part for part, pattern in PARTS if pattern.match(name))


def compressed(content):
    packer = zlib.compressobj(9, zlib.DEFLATED, -15)
    return len(packer.compress(content)) + len(packer.flush())


def measure(path):
    """Returns for each part its files, their size on the phone and what is sent of them, largest first."""
    parts = {}
    with zipfile.ZipFile(path) as apk:
        for entry in apk.infolist():
            files, size, sent = parts.get(part_of(entry.filename), (0, 0, 0))
            parts[part_of(entry.filename)] = (files + 1, size + entry.file_size, sent + compressed(apk.read(entry)))
    return dict(sorted(parts.items(), key=lambda part: -part[1][2]))


def download(parts):
    """What a usual phone gets: everything but the native code for other processors."""
    return sum(sent for part, (_, _, sent) in parts.items() if not part.startswith("native code") or part.endswith(PHONE))


def self_test():
    import io
    file = io.BytesIO()
    with zipfile.ZipFile(file, "w") as apk:
        for name in ("classes.dex", "classes2.dex", "lib/arm64-v8a/a.so", "lib/x86/a.so", "res/a.xml", "resources.arsc", "META-INF/x", "assets/dexopt/baseline.prof"):
            apk.writestr(name, bytes(1000))
    parts = measure(file)
    assert parts["code"][:2] == (2, 2000), parts
    assert parts["native code for x86"][0] == 1 and parts["baseline profile"][0] == 1, parts
    assert download(parts) == sum(sent for _, _, sent in parts.values()) * 7 // 8, parts
    print("Self-test passed.")


def main(arguments):
    if arguments == ["--self-test"]:
        self_test()
        return 0
    if len(arguments) not in (1, 3) or arguments[1:2] not in ([], ["--limit"]):
        sys.exit(__doc__)
    parts = measure(arguments[0])
    print(f"{'':42}{'files':>7}{'on the phone':>15}{'compressed':>13}   in KB")
    for part, (files, size, sent) in parts.items():
        print(f"{part:42}{files:7}{size / 1024:15,.0f}{sent / 1024:13,.0f}")
    size = download(parts) / 1024
    print(f"\nA phone downloads about {size:,.0f} KB.")
    if len(arguments) == 3 and size > int(arguments[2]):
        print(f"::error::That is more than the limit of {int(arguments[2]):,} KB. If it has to be, raise the limit in the workflow and say why.")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
