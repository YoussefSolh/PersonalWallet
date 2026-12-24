#!/usr/bin/env python3
"""Temporary: locked backups in a real folder, on a real Android, with the finished app. The first phone makes them, a "new phone" restores them."""
import io
import pathlib
import re
import runpy
import struct
import subprocess
import time
import zlib

from emulator import (
    adb, android_version, close_app, install, labels, look_for, nodes, prepare, print_log, start, tap, tap_field, tap_middle, type_text,
)

FOLDER = "/sdcard/Documents"
PACKAGE = "com.youssefsolh.personalwallet"
PASSWORD = "my dog eats blue socks"
PASSWORD_LABEL = "Lock backups with a password"


def say(text):
    print(f"--- {text}", flush=True)


def typed(text):
    return text.replace(" ", "%s")


def lit():
    """How much of a screenshot is not black. A secure window is left out of it."""
    png = subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60).stdout
    data, at = b"", 8
    while at < len(png):
        size, kind = struct.unpack(">I4s", png[at:at + 8])
        if kind == b"IDAT":
            data += png[at + 8:at + 8 + size]
        at += size + 12
    if not data:
        return None
    raw = zlib.decompress(data)
    return round(1 - raw.count(0) / len(raw), 3)


def recents():
    """The preview among the recent apps."""
    adb("shell", "input", "keyevent", "KEYCODE_APP_SWITCH")
    time.sleep(4)
    share = lit()
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    time.sleep(2)
    start()
    time.sleep(2)
    return share


def names():
    return sorted(n for n in re.findall(r"wallet-backup-\S+", adb("shell", "ls", FOLDER, check=False)) if n != "wallet-backup-photos")


def wait_for_backups(count, seconds):
    deadline = time.time() + seconds
    while time.time() < deadline:
        found = [n for n in names() if not n.endswith(".unfinished")]
        if len(found) >= count:
            return found
        time.sleep(3)
    raise RuntimeError(f"No backup number {count} after {seconds} seconds: {names()}")


def check_locked(name):
    assert name.endswith(".backup"), name
    subprocess.run(["adb", "pull", f"{FOLDER}/{name}", "/tmp/locked.backup"], check=True, capture_output=True, timeout=60)
    content = pathlib.Path("/tmp/locked.backup").read_bytes()
    assert content.startswith(b"locked wallet backup"), content[:40]
    assert b"wallets" not in content and b"Pocket" not in content
    script = runpy.run_path("scripts/open_backup.py", run_name="opened")
    file = io.BytesIO(content)
    header = script["read_header"](file)
    records = b"".join(script["pieces"](file, header, script["content_key"](header, PASSWORD)))
    assert b'"Pocket"' in records, records[:200]
    print(f"{name}: {len(content)} bytes, opened on a computer: {len(records)} bytes of records", flush=True)


def choose_documents(is_done):
    """Android's own picker looks different in every version."""
    for step in range(30):
        time.sleep(2)
        texts = {}
        for n in nodes():
            for key in ("text", "content-desc"):
                if n.get(key):
                    texts.setdefault(n.get(key), n)
        print(f"Picker, step {step}: {list(texts)[:45]}", flush=True)
        if any(is_done(t) for t in texts):
            return

        def press(*wanted):
            for w in wanted:
                for t, n in texts.items():
                    if t.lower() == w.lower() and n.get("enabled") == "true":
                        print(f"  tap {t!r}")
                        tap_middle(n)
                        return True
            return False

        if press("Allow"):
            continue
        inside = any(re.search(r"^Files in Documents|^No items$", t) for t in texts)
        buttons = ("Use this folder", "Select", "Allow access to “Documents”", "Allow access to Documents")
        if inside and press(*buttons):
            continue
        if not inside and press("Documents"):
            time.sleep(2)
            texts = {n.get(key): n for n in nodes() for key in ("text", "content-desc") if n.get(key)}
            print(f"  now: {list(texts)[:30]}")
            press(*buttons)
            continue
        if press("Show roots", "More options", "Show internal storage"):
            continue
        print("  nothing to tap")
    raise RuntimeError(f"The picker did not work. On screen: {labels()}")


def restart():
    close_app()
    start()


def go_to_backups():
    tap("Settings")
    tap("Backup and restore", scroll=True)


def main(apk):
    try:
        prepare()
        install(apk)
        adb("shell", "mkdir", "-p", FOLDER, check=False)
        adb("shell", f"rm -rf {FOLDER}/wallet-backup*", check=False)
        adb("logcat", "-c")
        say("The first phone gets a password for backups")
        start()
        tap("Start")
        look_for("Cash", scroll=True)
        tap("Add wallet", scroll=True)
        look_for("Wallet name")
        tap_field(0)
        type_text("Pocket")
        tap("Add wallet")
        look_for("Pocket, Balance", scroll=True)
        restart()
        go_to_backups()
        look_for(PASSWORD_LABEL, scroll=True)
        print("Not black on the backup screen:", lit())
        tap(PASSWORD_LABEL, scroll=True)
        look_for("Turn on the lock", scroll=True)
        time.sleep(1)
        print("Not black on the page for the password:", lit(), "and among the recent apps:", recents())
        for field in (0, 1):
            tap_field(field)
            type_text(typed(PASSWORD))
        print("Password fields as other apps read them:", [n.get("text") for n in nodes() if n.get("class") == "android.widget.EditText"])
        begin = time.time()
        tap("Turn on the lock", scroll=True)
        look_for("New backups are locked")
        print(f"Locked after {time.time() - begin:.1f} s, with what it takes to look")
        adb("shell", "input", "keyevent", "KEYCODE_BACK")
        look_for("On. New backups can only be read", scroll=True)

        say("A backup in a folder")
        restart()
        go_to_backups()
        tap("Choose a folder", scroll=True)
        choose_documents(lambda t: t.startswith("Last backup: today"))
        first = wait_for_backups(1, 60)
        check_locked(first[-1])

        say("A new phone, a wrong password and the right one")
        adb("uninstall", PACKAGE, check=False)
        install(apk)
        start()
        tap("I have a backup")
        tap("Choose the folder")
        choose_documents(lambda t: t.startswith("Restore backup from"))
        tap("Restore backup from")
        look_for("This backup is locked")
        print("Not black with the question for the password:", lit())
        print(labels())
        tap_field(0)
        type_text("another%spassword")
        tap("Open")
        look_for("This password doesn")
        tap_field(0)
        adb("shell", "input", "keyevent", "KEYCODE_MOVE_END")
        adb("shell", "input", "keyevent", *["KEYCODE_DEL"] * 30)
        type_text(typed(PASSWORD))
        tap("Open")
        look_for("Your data is back")
        print(labels())
        tap("Every day")
        look_for("Pocket, Balance", scroll=True)

        say("New backups are locked there, too")
        restart()
        go_to_backups()
        look_for("On. New backups can only be read", scroll=True)
        found = wait_for_backups(1, 5)
        print(found)
        restart()
        tap("Add wallet", scroll=True)
        look_for("Wallet name")
        tap_field(0)
        type_text("Second")
        tap("Add wallet")
        look_for("Second, Balance", scroll=True)
        restart()
        go_to_backups()
        tap("Back up now", scroll=True)
        time.sleep(8)
        found = wait_for_backups(len(found), 5)
        check_locked(found[-1])
        assert all(n.endswith(".backup") for n in found), found
        print(found)
        say(f"All of it works on Android {android_version()}")
        return 0
    except (RuntimeError, AssertionError, subprocess.SubprocessError) as error:
        print(f"::error::The trial with a locked backup failed: {error!r}")
        print(labels())
        print(adb("shell", "ls", "-la", FOLDER, check=False))
        print_log()
        return 1
