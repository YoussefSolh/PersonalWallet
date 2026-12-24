#!/usr/bin/env python3
"""Starts the minified release build on a connected emulator and uses it for a moment.

The shrinker can remove something that is only missed when the app runs, so building the
release is not enough. This goes through the first start, creates a wallet, stops the app,
starts it again and looks for the wallet: that covers dependency injection, navigation, the
encrypted database and its key.

Usage: python3 scripts/smoke_release.py app/build/outputs/apk/release/app-release.apk
"""
import subprocess
import sys

from emulator import adb, close_app, install, look_for, prepare, print_log, start, tap, tap_field, type_text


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
        # The title of the form says the same; the button is the last one with these words
        tap("Add wallet")
        look_for("Pocket", scroll=True)
        print("Created a wallet. Restarting the app.")

        close_app()
        start()
        look_for("Pocket", scroll=True)
        print("The wallet is still there. The release build works.")
        return 0
    except (RuntimeError, subprocess.TimeoutExpired) as error:
        print(f"::error::Release smoke test failed: {error}")
        print_log()
        return 1


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    sys.exit(main(sys.argv[1]))
