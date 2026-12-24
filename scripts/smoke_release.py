#!/usr/bin/env python3
"""Starts the minified release build on a connected emulator and uses it for a moment.

The shrinker can remove something that is only missed when the app runs, so building the
release is not enough. This goes through the first start, creates a wallet, stops the app,
starts it again and looks for the wallet: that covers dependency injection, navigation, the
encrypted database and its key.

Usage: python3 scripts/smoke_release.py app/build/outputs/apk/release/app-release.apk
"""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ElementTree

PACKAGE = "com.youssefsolh.personalwallet"
APP_NAME = "Personal Wallet"
TIMEOUT = 60
TRANSFER_TRIES = 3


def adb(*arguments, check=True, timeout=180):
    result = subprocess.run(["adb", *arguments], capture_output=True, text=True, errors="replace", timeout=timeout)
    if check and result.returncode != 0:
        raise RuntimeError(f"adb {' '.join(arguments)} failed: {result.stdout}{result.stderr}")
    return result.stdout


def nodes():
    """The elements on screen; empty while the screen is still moving."""
    adb("shell", "uiautomator", "dump", "/sdcard/window.xml", check=False)
    text = adb("shell", "cat", "/sdcard/window.xml", check=False)
    try:
        return list(ElementTree.fromstring(text[text.index("<"):]).iter("node"))
    except (ValueError, ElementTree.ParseError):
        return []


def labels():
    return [node.get(key) for node in nodes() for key in ("text", "content-desc") if node.get(key)]


def close_system_dialog():
    """Closes a dialog about another app that crashed or hangs, which covers this one.

    The old emulator images have apps of their own that do this. When the dialog is about
    this app, it is exactly what the test is looking for.
    """
    on_screen = nodes()
    texts = [node.get("text") or "" for node in on_screen]
    problem = next((t for t in texts if re.search(r"has stopped|keeps stopping|isn't responding", t)), None)
    if problem is None:
        return
    if APP_NAME in problem:
        raise RuntimeError(problem)
    print(f"Closing a dialog about another app: {problem}")
    for node in on_screen:
        if (node.get("text") or "").lower() in ("close app", "close", "ok"):
            left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
            adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))
            return
    adb("shell", "input", "keyevent", "KEYCODE_BACK")


def find(label):
    """Waits for an element whose text or description is, or starts with, the label."""
    deadline = time.time() + TIMEOUT
    while time.time() < deadline:
        # The last one: a button comes after a title with the same words
        for node in reversed(nodes()):
            if any((node.get(key) or "").startswith(label) for key in ("text", "content-desc")):
                left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
                if right > left and bottom > top:
                    return (left + right) // 2, (top + bottom) // 2
        close_system_dialog()
        time.sleep(1)
    raise RuntimeError(f"'{label}' did not appear. On screen: {labels()}")


def tap_first_field():
    """Text fields have their label in a separate element, so go by what they are."""
    deadline = time.time() + TIMEOUT
    while time.time() < deadline:
        for node in nodes():
            if node.get("class") == "android.widget.EditText":
                left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
                adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))
                return
        close_system_dialog()
        time.sleep(1)
    raise RuntimeError(f"No text field appeared. On screen: {labels()}")


def tap(label):
    x, y = find(label)
    adb("shell", "input", "tap", str(x), str(y))


def install(apk):
    """Copies an app to the emulator and installs it there.

    On Android 7 the connection to the emulator now and then freezes in the middle of a
    large transfer, whether adb or Gradle sends it, and the phone never sees the app. So
    the transfer gets three tries, each on a fresh connection. An app that did arrive and
    that the phone refuses gets no second try: that is a failure of the app.
    """
    remote = "/data/local/tmp/app-to-install.apk"
    for attempt in range(1, TRANSFER_TRIES + 1):
        try:
            adb("push", apk, remote, timeout=60)
            break
        except subprocess.TimeoutExpired:
            print(f"Copying {apk} stalled (try {attempt} of {TRANSFER_TRIES})", flush=True)
            if attempt == TRANSFER_TRIES:
                raise
            adb("reconnect", check=False, timeout=30)
            adb("wait-for-device", timeout=60)
    result = adb("shell", "pm", "install", "-r", "-t", remote, check=False)
    adb("shell", "rm", "-f", remote, check=False)
    if "Success" not in result:
        raise RuntimeError(f"{apk} was not installed: {result.strip()}")


def start():
    adb("shell", "am", "start", "-W", "-n", f"{PACKAGE}/.MainActivity")


def main(apk):
    try:
        # Google's check of installed apps can wait for an answer nobody gives here
        adb("shell", "settings", "put", "global", "package_verifier_enable", "0")
        adb("uninstall", PACKAGE, check=False)
        install(apk)
        adb("logcat", "-c")
        start()
        tap("Start")
        # The first wallet, which the first start creates
        find("Cash")
        tap("Add wallet")
        find("Wallet name")
        tap_first_field()
        adb("shell", "input", "text", "Pocket")
        # The keyboard may cover the button; Back closes only the keyboard
        if "mInputShown=true" in adb("shell", "dumpsys", "input_method"):
            adb("shell", "input", "keyevent", "KEYCODE_BACK")
        tap("Create wallet")
        find("Pocket")
        print("Created a wallet. Restarting the app.")

        adb("shell", "am", "force-stop", PACKAGE)
        start()
        find("Pocket")
        print("The wallet is still there. The release build works.")
        return 0
    except (RuntimeError, subprocess.TimeoutExpired) as error:
        print(f"::error::Release smoke test failed: {error}")
        log = adb("logcat", "-d", check=False)
        interesting = [line for line in log.split("\n") if "AndroidRuntime" in line or PACKAGE in line]
        print("\n".join(interesting[-120:]))
        return 1


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    sys.exit(main(sys.argv[1]))
