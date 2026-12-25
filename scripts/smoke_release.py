#!/usr/bin/env python3
"""Starts the minified release build on a connected emulator and uses it for a moment.

The shrinker can remove something that is only missed when the app runs, so building the
release is not enough. This goes through the first start, creates a wallet, stops the app,
starts it again and looks for the wallet: that covers dependency injection, navigation, the
encrypted database and its key. Then it changes the language, which builds the screen anew, and
makes sure that the app comes to rest. At the end it sets a password for backups: before the app
takes one, it tries all of its encryption.

Usage: python3 scripts/smoke_release.py app/build/outputs/apk/release/app-release.apk
"""
import subprocess
import sys

from emulator import (
    adb, android_version, close_app, comes_to_rest, install, look_for, prepare, print_log, set_language, start, tap,
    tap_field, type_text,
)


def main(apk):
    try:
        prepare()
        install(apk)
        adb("logcat", "-c")
        start()
        tap("Start")
        # The first wallet, which the first start creates. The wallets are at the end of Home
        look_for("Cash", scroll=True)
        tap("Add wallet", scroll=True)
        look_for("Wallet name")
        tap_field(0)
        type_text("Pocket")
        tap("Add wallet")
        # As it stands on Home. The form has the name as well, until the wallet is saved
        look_for("Pocket, Balance", scroll=True)
        print("Created a wallet. Restarting the app.")

        close_app()
        start()
        look_for("Pocket", scroll=True)
        print("The wallet is still there.")
        comes_to_rest()

        if android_version() >= 33:
            set_language("ar-EG")
            look_for("المحفظة الشخصية")
            comes_to_rest()
            set_language("")
            look_for("Personal Wallet")
            print("The language changes and changes back.")

        tap("Settings")
        tap("Backup and restore", scroll=True)
        tap("Lock backups with a password", scroll=True)
        # So that what was typed can be compared letter by letter
        tap("Show password")
        import emulator, time
        PW = "my-dog-eats-blue-socks"
        wrong = 0
        for n in range(60):
            dots = n % 2 == 1
            tap_field(0)
            if dots:
                tap("Hide password")
                tap_field(0)
            emulator.adb("shell", "input", "text", PW)
            time.sleep(0.7)
            if dots:
                tap("Show password")
                time.sleep(0.5)
            got = [x.get("text") for x in emulator.nodes() if x.get("class") == emulator.TEXT_FIELD][0]
            if got != PW:
                wrong += 1
                print(f"STRESS round {n} dots={dots}: {got!r}")
            tap_field(0)
            emulator.adb("shell", "input", "keyevent", "KEYCODE_MOVE_END", *["KEYCODE_DEL"] * (len(PW) + 6))
        print(f"STRESS {wrong} of 60 wrong", flush=True)
        for field in (0, 1):
            tap_field(field)
            type_text("my-dog-eats-blue-socks")
        tap("Turn on the lock", scroll=True)
        look_for("New backups are locked")
        print("Backups can be locked.")
        print("The release build works.")
        return 0
    except (RuntimeError, subprocess.TimeoutExpired) as error:
        print(f"::error::Release smoke test failed: {error}")
        print_log()
        return 1


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    sys.exit(main(sys.argv[1]))
