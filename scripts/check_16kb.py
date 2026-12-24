#!/usr/bin/env python3
"""Fails when a native library in an APK or app bundle can't run with 16 KB memory pages.

Some new phones use memory pages of 16 KB instead of 4 KB. An app whose native libraries
are not laid out for that may crash there, and Google Play refuses its updates. The app has
no native code of its own, but some of its libraries do (the encrypted database, for one),
so any library update can bring the problem in.

These are the checks from https://developer.android.com/guide/practices/page-sizes:
  - In an APK, uncompressed libraries start at a multiple of 16 KB (zipalign -c -P 16).
  - A bundle asks for the same in the APKs that Google Play makes from it.
  - In each 64-bit library, the parts that are loaded into memory (LOAD segments) are
    aligned to 16 KB, and the part that becomes read-only after loading (GNU_RELRO) doesn't
    share a page with data that is still written to. 32-bit phones have no 16 KB pages.

Usage: python3 scripts/check_16kb.py app-release.apk app-release.aab
       python3 scripts/check_16kb.py --self-test
"""
import os
import pathlib
import re
import struct
import subprocess
import sys
import zipfile

PAGE = 16 * 1024
LIBRARY = re.compile(r"(^|/)lib/(arm64-v8a|x86_64)/[^/]+\.so$")
PT_LOAD, PT_GNU_RELRO = 1, 0x6474E552
# BundleConfig.proto of bundletool: optimizations (2) > uncompress_native_libraries (2) > alignment (2)
BUNDLE_ALIGNMENT = (2, 2, 2)
PAGE_ALIGNMENT_16K = 2


def segments(name, library):
    """Returns (type, address, size in memory, alignment) of each segment of a 64-bit ELF file."""
    if library[:6] != b"\x7fELF\x02\x01":
        raise ValueError(f"{name} is not a 64-bit library")
    start, = struct.unpack_from("<Q", library, 32)
    size, count = struct.unpack_from("<HH", library, 54)
    found = []
    for header in range(start, start + size * count, size):
        kind, _, _, address, _, _, memory, align = struct.unpack_from("<IIQQQQQQ", library, header)
        found.append((kind, address, memory, align))
    return found


def segment_problems(found):
    loads = [segment for segment in found if segment[0] == PT_LOAD]
    if not loads:
        yield "has no LOAD segment"
    smallest = min((align for *_, align in loads), default=PAGE)
    if smallest < PAGE:
        yield f"is aligned to {smallest} bytes only"
    for _, address, memory, _ in (segment for segment in found if segment[0] == PT_GNU_RELRO):
        # Only whole pages can be made read-only, so whatever else is on the last one is hit too
        end = address + memory
        page_end = (end + PAGE - 1) // PAGE * PAGE
        if any(max(start, end) < min(start + length, page_end) for _, start, length, _ in loads):
            yield "has writable data on a page that becomes read-only (GNU_RELRO)"


def varint(data, i):
    value = shift = 0
    while True:
        value |= (data[i] & 0x7F) << shift
        shift += 7
        i += 1
        if data[i - 1] < 0x80:
            return value, i


def protobuf_field(message, path):
    """Reads one number from a protocol buffer by its field numbers; 0, the default, if it isn't set."""
    i, value = 0, 0
    while i < len(message):
        key, i = varint(message, i)
        kind = key & 7
        if kind == 0:
            content, i = varint(message, i)
        else:
            length, i = varint(message, i) if kind == 2 else ({1: 8, 5: 4}[kind], i)
            content = message[i: i + length]
            i += length
        if key >> 3 == path[0]:
            value = content if len(path) == 1 else protobuf_field(content, path[1:])
    return value


def zipalign():
    """The newest one: older build tools can't check for 16 KB."""
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or ""
    tools = [path for path in pathlib.Path(sdk, "build-tools").glob("*/zipalign*")
             if re.fullmatch(r"\d+(\.\d+)*", path.parent.name)]
    if not tools:
        raise ValueError("no Android build tools found; is ANDROID_HOME set?")
    return str(max(tools, key=lambda path: [int(part) for part in path.parent.name.split(".")]))


def problems(path):
    with zipfile.ZipFile(path) as archive:
        names = archive.namelist()
        for name in filter(LIBRARY.search, names):
            for problem in segment_problems(segments(name, archive.read(name))):
                yield f"{name} {problem}"
        if "BundleConfig.pb" in names:
            if protobuf_field(archive.read("BundleConfig.pb"), BUNDLE_ALIGNMENT) != PAGE_ALIGNMENT_16K:
                yield "the bundle doesn't ask for native libraries at multiples of 16 KB"
            return
    result = subprocess.run([zipalign(), "-c", "-P", "16", "-v", "4", path], capture_output=True, text=True)
    if result.returncode:
        bad = [line.strip() for line in result.stdout.splitlines() if "BAD" in line]
        yield "zipalign: " + ("; ".join(bad) or result.stderr.strip() or "not aligned")


def self_test():
    # The first four are the examples on Google's page, the next one is how the linker of
    # Android's NDK does it: it rounds RELRO up past the end of its segment
    big, small = (PT_LOAD, 0, 0xCFAF0, PAGE), (PT_LOAD, 0, 0x680, PAGE)
    examples = {
        "shares a page": ([big, (PT_LOAD, 0xDFAF0, 0x4510, PAGE), (PT_GNU_RELRO, 0xDFAF0, 0x1510, 1)], 1),
        "ends on a page": ([big, (PT_LOAD, 0xDFAF0, 0x3510, PAGE), (PT_GNU_RELRO, 0xDFAF0, 0x510, 1)], 0),
        "no RELRO": ([small, (PT_LOAD, 0x4680, 0x1D8, PAGE)], 0),
        "RELRO alone": ([small, (PT_LOAD, 0x4680, 0x980, PAGE), (PT_GNU_RELRO, 0x4680, 0x980, 1)], 0),
        "rounded up": ([small, (PT_LOAD, 0x51C0, 0x268, PAGE), (PT_LOAD, 0x9428, 1, PAGE),
                        (PT_GNU_RELRO, 0x51C0, 0xE40, 1)], 0),
        "next one too close": ([small, (PT_LOAD, 0x51C0, 0x268, PAGE), (PT_LOAD, 0x6428, 1, PAGE),
                                (PT_GNU_RELRO, 0x51C0, 0xE40, 1)], 1),
        "4 KB": ([(PT_LOAD, 0, 0x1000, 0x1000)], 1),
        "64 KB": ([(PT_LOAD, 0, 0x1000, 0x10000)], 0),
        "empty": ([], 1),
    }
    for name, (found, expected) in examples.items():
        got = list(segment_problems(found))
        assert len(got) == expected, f"{name}: expected {expected}, got {got}"

    header = b"\x7fELF\x02\x01" + bytes(26) + struct.pack("<Q", 64) + bytes(14) + struct.pack("<HH", 56, 1) + bytes(6)
    library = header + struct.pack("<IIQQQQQQ", PT_LOAD, 5, 0, 0x4680, 0, 7, 9, PAGE)
    got = segments("test", library)
    assert got == [(PT_LOAD, 0x4680, 9, PAGE)], got

    for config, expected in {
        b"\x12\x06\x12\x04\x08\x01\x10\x02": 2,
        b"\x0a\x03\x12\x01x\x12\x08\x0a\x00\x12\x04\x10\x01\x08\x01": 1,
        b"\x12\x04\x12\x02\x08\x01": 0,
        b"": 0,
    }.items():
        got = protobuf_field(config, BUNDLE_ALIGNMENT)
        assert got == expected, f"{config!r}: expected {expected}, got {got}"
    print("Self-test passed.")


def main(arguments):
    if arguments == ["--self-test"]:
        self_test()
        return 0
    if not arguments:
        sys.exit(__doc__)
    failed = False
    for path in arguments:
        try:
            found = list(problems(path))
        except (OSError, ValueError, struct.error, zipfile.BadZipFile) as error:
            found = [str(error)]
        for problem in found:
            print(f"::error::{path}: {problem}")
        if not found:
            print(f"{path}: works with 16 KB memory pages.")
        failed = failed or bool(found)
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
