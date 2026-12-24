#!/usr/bin/env python3
"""Temporary: backups in a real folder, on a real Android. The first phone makes them, a "new phone" restores them."""
import re
import subprocess
import time

from emulator import (
    adb, android_version, close_app, find, install, labels, look_for, nodes, prepare, print_log, start, tap, tap_field, tap_middle, type_text,
)

FOLDER = "/sdcard/Documents"
PACKAGE = "com.youssefsolh.personalwallet"


def say(text):
    print(f"--- {text}", flush=True)


def files(what=""):
    listing = adb("shell", "ls", "-la", FOLDER, check=False)
    print(f"In the folder {what}:\n{listing}", flush=True)
    return sorted(re.findall(r"wallet-backup-\S+", listing))


def check_files():
    names = [n for n in files() if n != "wallet-backup-photos"]
    assert names, "No backup in the folder"
    for name in names:
        assert re.fullmatch(r"wallet-backup-\d{4}-\d\d-\d\dT\d{6}Z-[0-9a-f]{8}-\d+\.json", name), name
        size = int(adb("shell", "stat", "-c", "%s", f"{FOLDER}/{name}").strip())
        assert size == int(re.search(r"-(\d+)\.json$", name)[1]), (name, size)
        content = adb("shell", "cat", f"{FOLDER}/{name}")
        assert '"wallets"' in content and content.rstrip().endswith("}"), content[:200]
    return names


def wait_for_backups(count, seconds):
    deadline = time.time() + seconds
    while time.time() < deadline:
        names = [n for n in re.findall(r"wallet-backup-\S+", adb("shell", "ls", FOLDER, check=False)) if n.endswith(".json")]
        if len(names) >= count:
            return check_files()
        time.sleep(3)
    files()
    raise RuntimeError(f"No backup number {count} after {seconds} seconds")


def choose(folder, is_done):
    """"Documents", or None for all of the phone's storage. Android's own picker looks different in every version."""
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
        buttons = ("Use this folder", "Select")
        # Folders that are only at the top of the storage
        is_top = "DCIM" in texts or "Alarms" in texts
        if is_top:
            if press(*(buttons if folder is None else (folder,))):
                continue
        elif folder in texts and press(*buttons):
            continue
        storage = next((t for t in texts if re.search(r"^(Android SDK|sdk_|Internal)", t)), None)
        if storage and not is_top and press(storage):
            continue
        if press("Show roots", "Show internal storage"):
            continue
        print("  nothing to tap")
    raise RuntimeError(f"The picker did not work. On screen: {labels()}")


def add_wallet(name):
    tap("Add wallet", scroll=True)
    look_for("Wallet name")
    tap_field(0)
    type_text(name)
    tap("Add wallet")
    look_for(f"{name}, Balance", scroll=True)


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
        adb("shell", f"rm -rf {FOLDER}/wallet-backup* /sdcard/wallet-backup*", check=False)
        adb("logcat", "-c")
        say("The first phone")
        start()
        tap("Start")
        look_for("Cash", scroll=True)
        add_wallet("Pocket")
        restart()
        go_to_backups()
        look_for("There is no backup yet")
        tap("Choose a folder")
        if android_version() < 30:
            say("All of the phone's storage, which newer versions refuse")
            choose(None, lambda t: t.startswith("Last backup: today"))
            print(labels())
            look_for("Internal", anywhere=True)
            print("At the top of the storage:", re.findall(r"wallet-backup\S+", adb("shell", "ls", "/sdcard")))
            tap("Choose another folder", scroll=True)
        choose("Documents", lambda t: t.startswith("Last backup: today") and "Documents" in t)
        time.sleep(5)
        print("On the backup screen:", labels())
        first = check_files()
        assert len(first) == 1, "The backup by hand and the first automatic one made two"

        say("Again, without a change")
        tap("Back up now", scroll=True)
        time.sleep(4)
        print(labels())
        assert check_files() == first, "A second backup without a change"

        say("The folder is gone")
        adb("shell", "mv", FOLDER, FOLDER + "2")
        tap("Back up now", scroll=True)
        look_for("The folder can't be found", scroll=True)
        print(labels())
        adb("shell", "rm", "-rf", FOLDER, check=False)
        adb("shell", "mv", FOLDER + "2", FOLDER)
        assert check_files() == first

        say("After a new start of the app the permission is still there, and a change makes a new backup")
        restart()
        add_wallet("Second")
        restart()
        go_to_backups()
        look_for("Last backup: today")
        tap("Back up now", scroll=True)
        wait_for_backups(2, 30)

        say("Two days later, without anybody asking for it")
        restart()
        add_wallet("Third")
        close_app()
        print("Root:", adb("root", check=False))
        adb("wait-for-device")
        if "0" == adb("shell", "id", "-u", check=False).strip():
            adb("shell", "settings", "put", "global", "auto_time", "0")
            now = int(adb("shell", "date", "+%s").strip())
            later = time.strftime("%m%d%H%M%Y.%S", time.gmtime(now + 2 * 86400))
            print("Time:", adb("shell", "date", "-u", later, check=False))
            start()
            names = wait_for_backups(3, 240)
            print("Made by itself:", names)
        else:
            print("This emulator has no root, so the time stays")
        print("Workers:", *re.findall(r"WM-WorkerWrapper: .*", adb("logcat", "-d", check=False)), sep="\n  ")

        say("A new phone")
        newest = check_files()[-1]
        adb("uninstall", PACKAGE, check=False)
        install(apk)
        start()
        tap("I have a backup")
        tap("Choose the folder")
        choose("Documents", lambda t: t.startswith("Restore backup from"))
        print(labels())
        look_for("From another device")
        tap("Restore backup from")
        look_for("Your data is back")
        print(labels())
        tap("Every day")
        look_for("Pocket", scroll=True)
        look_for("Cash", scroll=True)
        print("On Home:", labels())
        assert newest in check_files()

        say("It goes on there with the same folder")
        add_wallet("Fourth")
        restart()
        go_to_backups()
        look_for("Last backup: ")
        tap("Back up now", scroll=True)
        time.sleep(6)
        print(labels())
        names = check_files()
        assert len({n.split("-")[5] for n in names}) == 2, "There are not backups of two phones"

        say("Restoring on a phone with data asks first")
        tap("Choose a backup", scroll=True)
        tap("Restore backup from")
        look_for("Restore this backup?")
        print(labels())
        tap("Restore")
        look_for("Your data is back")
        tap("OK")
        time.sleep(3)
        print(labels())

        say(f"All of it works on Android {android_version()}")
        return 0
    except (RuntimeError, AssertionError, subprocess.TimeoutExpired) as error:
        print(f"::error::The trial with a folder failed: {error!r}")
        print(labels())
        files("at the end")
        print_log()
        return 1
