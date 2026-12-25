#!/usr/bin/env python3
"""Installs the app over an older version on a connected emulator and looks for the old data.

Nobody may lose anything by updating. This enters a wallet in the older version, installs the
new one over it and looks for the wallet and its balance. That covers the key of the database,
every migration since then, and that the data still belongs to whoever opens the app. The second
start is with the key that the app makes of the old one after the first.

Both apps must be signed with the same key, as all debug builds of one computer are, and have the
application id of the first version: Android takes one with another id for another app. So build the new
one with -Papp.applicationId=com.youssefsolh.personalwallet, whatever gradle.properties says.

Usage: python3 scripts/update_test.py OLD.apk NEW.apk
"""
import subprocess
import sys
import time

import emulator
from emulator import adb, close_app, install, look_for, prepare, print_log, start, tap, tap_field, type_text

emulator.PACKAGE = "com.youssefsolh.personalwallet"
WALLET = "Pocket"
BALANCE = "12.50"
# Seconds until the app has done what it leaves for after the start
AFTER_THE_START = 15


def enter_wallet():
    """In the first version of the app, which only speaks English."""
    start()
    tap("Continue as Guest")
    tap("Add Wallet")
    look_for("Wallet Name")
    tap_field(0)
    type_text(WALLET)
    tap_field(1)
    type_text(BALANCE)
    tap("Create Wallet")
    look_for("Welcome")
    look_for(WALLET)
    close_app()


def find_wallet_again():
    start()
    # Right away: there is nothing to sign in to, and nothing to set up again. The total is on top of Home
    look_for(BALANCE, anywhere=True)
    look_for(WALLET, scroll=True)


def main(old_apk, new_apk):
    try:
        prepare()
        install(old_apk)
        adb("logcat", "-c")
        enter_wallet()
        print("Entered a wallet in the old version. Installing the new one over it.", flush=True)
        install(new_apk)
        find_wallet_again()
        print("The wallet and its balance are still there. Starting the app once more.", flush=True)
        time.sleep(AFTER_THE_START)
        close_app()
        find_wallet_again()
        print("They still are. The update works.")
        return 0
    except (RuntimeError, subprocess.TimeoutExpired) as error:
        print(f"::error::Update test failed: {error}")
        print_log()
        return 1


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    sys.exit(main(sys.argv[1], sys.argv[2]))
