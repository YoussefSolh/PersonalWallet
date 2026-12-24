#!/usr/bin/env python3
"""Opens a backup that is locked with a password, without the app and without Android.

What is inside is saved next to the backup: a .json file with all records, or a .zip archive with
the same file and the photos. With --unpack, the photos are saved as pictures as well. A backup in
a folder has them next to it, in "wallet-backup-photos". --unpack also takes a backup that is not
locked.

It asks for the password. Nobody can open the file without it, and this script can't either.
docs/BACKUP_FORMAT.md describes the files, for whoever wants to write a better tool.

Needs Python 3.8 and the package "cryptography": python3 -m pip install cryptography

Usage: python3 open_backup.py BACKUP [--unpack] [--keep-damaged]
       python3 scripts/open_backup.py --self-test
"""
import argparse
import base64
import contextlib
import getpass
import hashlib
import io
import json
import os
import pathlib
import sys
import tempfile
import unicodedata
import zipfile

try:
    from cryptography.exceptions import InvalidTag
    from cryptography.hazmat.primitives.ciphers.aead import AESGCM
    from cryptography.hazmat.primitives.hashes import SHA256
    from cryptography.hazmat.primitives.kdf.hkdf import HKDF
except ImportError:
    sys.exit('This script needs the package "cryptography". Get it with: python3 -m pip install cryptography')

MARK = b"locked wallet backup"
VERSION = 1
HEADER = 101
MAX_ROUNDS = 2_000_000
PIECE = 64 * 1024
TAG = 16
PHOTOS = "wallet-backup-photos"


class CannotOpen(Exception):
    """With a message for the user."""


class Damaged(CannotOpen):
    pass


def key_of_password(password, salt, rounds):
    """The same letters can be composed differently, and nobody sees spaces at the ends."""
    text = unicodedata.normalize("NFKC", password).strip(" ")
    return hashlib.pbkdf2_hmac("sha512", text.encode("utf-8"), salt, rounds, 32)


def read_header(file):
    header = file.read(HEADER)
    if not header.startswith(MARK):
        raise CannotOpen("This is not a locked backup. One without a password is a .json or .zip file, and opens as it is.")
    if len(header) > len(MARK) and header[20] > VERSION:
        raise CannotOpen("A newer version of the app has made this backup. Look for a newer version of this script.")
    rounds = int.from_bytes(header[21:25], "big")
    if len(header) < HEADER or header[20] != VERSION or not 1 <= rounds <= MAX_ROUNDS:
        raise Damaged("The beginning of the file is damaged.")
    return header


def content_key(header, password):
    rounds = int.from_bytes(header[21:25], "big")
    try:
        return AESGCM(key_of_password(password, header[25:41], rounds)).decrypt(header[41:53], header[53:101], header[:41])
    except InvalidTag:
        raise CannotOpen("The password is wrong, or the beginning of the file is damaged.") from None


def pieces(file, header, key):
    """Yields what is inside, piece by piece. Each one has been checked."""
    start = file.read(40)
    if len(start) < 40 or start[0] != 40:
        raise Damaged("The beginning of the file is damaged.")
    file_key = AESGCM(HKDF(SHA256(), length=32, salt=start[1:33], info=header).derive(key))
    piece, number = file.read(PIECE - len(start)), 0
    while True:
        following = file.read(PIECE)
        nonce = start[33:40] + number.to_bytes(4, "big") + (b"\0" if following else b"\1")
        try:
            yield file_key.decrypt(nonce, piece, None)
        except (InvalidTag, ValueError):
            raise Damaged("The file is damaged, or its end is missing.") from None
        if not following:
            return
        piece, number = following, number + 1


def unpack(backup, folder):
    """Saves the records and the photos of a backup that is not locked, or not any more."""
    if zipfile.is_zipfile(backup):
        with zipfile.ZipFile(backup) as files:
            save_photos(files.read("backup.json"), lambda name: files.read("photos/" + name), folder)
    else:
        photos = backup.parent / PHOTOS
        save_photos(backup.read_bytes(), lambda name: (photos / pathlib.PurePath(name).name).read_bytes(), folder)


def save_photos(records, read_photo, folder):
    """The keys of the photos are in the records."""
    try:
        photos = {photo["fileName"]: photo for photo in json.loads(records).get("attachments", [])}
    except (ValueError, AttributeError):
        raise CannotOpen("This is not a backup.") from None
    folder.mkdir()
    (folder / "backup.json").write_bytes(records)
    missing = 0
    for name, photo in photos.items():
        try:
            content = read_photo(name)
            picture = AESGCM(base64.b64decode(photo["fileKey"])).decrypt(content[1:13], content[13:], content[:1])
        except (KeyError, InvalidTag, ValueError, OSError):
            missing += 1
            continue
        # The name comes from the file, so nothing of it is used but letters and digits
        safe = "".join(c for c in name.split(".")[0] if c.isalnum())
        (folder / f"{safe}.jpg").write_bytes(picture)
    print(f"{len(photos) - missing} photos are in {folder}" + (f", {missing} are missing or damaged" if missing else ""))


def free(path):
    """A path that is not taken yet."""
    if path.exists():
        raise CannotOpen(f"{path} is there already. Move it away first.")
    return path


def open_backup(path, password, keep_damaged=False):
    """Returns the path of what was inside."""
    with open(path, "rb") as file:
        header = read_header(file)
        key = content_key(header, password)
        unfinished = free(path.with_name(path.name + ".part"))
        try:
            with open(unfinished, "xb") as out:
                try:
                    for piece in pieces(file, header, key):
                        out.write(piece)
                except Damaged as problem:
                    if not keep_damaged:
                        raise Damaged(f"{problem} With --keep-damaged you get everything before the damage.") from None
                    print(problem)
            with open(unfinished, "rb") as content:
                kind = ".zip" if content.read(2) == b"PK" else ".json"
            name = path.stem[: -len("-locked")] if path.stem.endswith("-locked") else path.stem
            target = free(path.with_name(name + kind))
            os.replace(unfinished, target)
        except BaseException:
            unfinished.unlink(missing_ok=True)
            raise
    print(f"Opened: {target}. This file is not locked, so take good care of it.")
    return target


def self_test():
    """Opens files that the app has written, which its own tests open too."""
    folder = pathlib.Path(__file__).resolve().parent.parent / "app/src/test/resources/locked"

    def inside(content, password):
        file = io.BytesIO(content)
        header = read_header(file)
        return b"".join(pieces(file, header, content_key(header, password)))

    def refuses(content, password, kind=CannotOpen):
        try:
            inside(content, password)
        except kind:
            return True
        return False

    short, long = (folder / name for name in ("version-1.backup", "version-1-long.backup"))
    assert inside(short.read_bytes(), "correct horse battery staple") == (folder / "backup.json").read_bytes()
    # Composed in another way than when the file was made, and with spaces at the ends
    password = unicodedata.normalize("NFD", " Ünï côdé – كلمة سر 🐢 ")
    content = long.read_bytes()
    assert inside(content, password) == b"0123456789" * 7000

    assert refuses(content, "another password")
    assert refuses(content[:-1], password, Damaged)
    assert refuses(content[: HEADER + PIECE], password, Damaged), "The second piece is missing"
    assert refuses(content + b"\0", password, Damaged)
    for position in (0, 20, 21, 25, 41, 60, 100, 101, 110, 135, 200, HEADER + PIECE, len(content) - 1):
        changed = bytearray(content)
        changed[position] ^= 0xFF
        assert refuses(bytes(changed), password), f"Byte {position}"

    with tempfile.TemporaryDirectory() as temporary:
        backup = pathlib.Path(temporary) / "wallet-backup.json"
        key, nonce = os.urandom(32), os.urandom(12)
        name = "0f" * 16 + ".photo"
        entries = [{"fileName": n, "fileKey": base64.b64encode(key).decode()} for n in (name, "gone.photo")]
        backup.write_text(json.dumps({"attachments": entries}))
        (backup.parent / PHOTOS).mkdir()
        (backup.parent / PHOTOS / name).write_bytes(b"\1" + nonce + AESGCM(key).encrypt(nonce, b"a picture", b"\1"))
        with contextlib.redirect_stdout(io.StringIO()) as said:
            unpack(backup, backup.with_suffix(""))
        assert "1 are missing" in said.getvalue()
        assert (backup.with_suffix("") / ("0f" * 16 + ".jpg")).read_bytes() == b"a picture"
    print("Locked backups of the app can be opened, and photos too.")


def main():
    parser = argparse.ArgumentParser(description="Opens a backup that is locked with a password.")
    parser.add_argument("backup", type=pathlib.Path, nargs="?")
    parser.add_argument("--unpack", action="store_true", help="also save the photos as pictures")
    parser.add_argument("--keep-damaged", action="store_true", help="keep what could be read of a damaged file")
    parser.add_argument("--self-test", action="store_true", help=argparse.SUPPRESS)
    options = parser.parse_args()
    if options.self_test:
        return self_test()
    if options.backup is None:
        parser.error("Which backup?")
    try:
        with open(options.backup, "rb") as file:
            is_locked = file.read(len(MARK)) == MARK
            file.seek(0)
            if is_locked or not options.unpack:
                read_header(file)
        target = open_backup(options.backup, getpass.getpass("Password: "), options.keep_damaged) if is_locked else options.backup
        if options.unpack:
            unpack(target, free(target.with_suffix("")))
    except zipfile.BadZipFile:
        sys.exit("The archive has no proper end, so it can't be unpacked here. The app can still restore what is in it.")
    except (CannotOpen, OSError) as problem:
        sys.exit(str(problem))


if __name__ == "__main__":
    main()
