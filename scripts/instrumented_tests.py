#!/usr/bin/env python3
"""Installs the debug app and its instrumented tests on a connected emulator and runs them.

The same tests as "gradlew connectedDebugAndroidTest", which is the easier way on your own
machine. CI uses this because it can recover when the connection to an old emulator freezes
(see install in emulator.py). The tests run once: a failing test is a failure.

Usage: python3 scripts/instrumented_tests.py [-e class NAME]   (after assembleDebug assembleDebugAndroidTest)
"""
import os
import re
import subprocess
import sys

from emulator import PACKAGE, adb, install, prepare

APKS = (
    "app/build/outputs/apk/debug/app-debug.apk",
    "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk",
)
RUNNER = f"{PACKAGE}.test/{PACKAGE}.HiltTestRunner"
REPORTS = "app/build/reports/androidTests"
# In seconds. The slowest emulator needs about a quarter of it
LIMIT = 600


def passed(output):
    """The runner always exits with 0; only its last lines tell how it went."""
    summary = re.search(r"^OK \((\d+) tests?\)", output, re.MULTILINE)
    return summary is not None and int(summary[1]) > 0


def what_hangs(output):
    """Which test was running, and what each thread that has to do with the app was waiting for."""
    # What there is after a timeout is not decoded yet, whatever was asked for
    print(output.decode(errors="replace") if isinstance(output, bytes) else output)
    # Emulators allow it, phones don't. It is needed for looking into another process
    adb("root", check=False)
    adb("wait-for-device", check=False)
    pid = adb("shell", "pidof", PACKAGE, check=False).strip()
    threads = adb("shell", "debuggerd", "-j", pid, check=False) if pid else "The app is not running any more."
    ours = [thread for thread in threads.split("\n\n") if PACKAGE in thread or thread.startswith('"main"')]
    print("\n\n".join(ours) or threads[:4000])


def nodes_with_places():
    from emulator import nodes
    return [(n.get("text") or n.get("content-desc"), n.get("bounds")) for n in nodes() if n.get("text") or n.get("content-desc")]


def main():
    os.makedirs(REPORTS, exist_ok=True)
    try:
        prepare()
        for apk in APKS:
            install(apk)
        output, lost = "", 0
        for round in range(30):
            # As on a phone whose keyboard has not been used for a while: it takes its time to come
            keyboard = adb("shell", "settings", "get", "secure", "default_input_method", check=False).split("/")[0].strip()
            if round % 2 == 0:
                adb("shell", "am", "force-stop", keyboard, check=False)
            adb("shell", "pm", "clear", PACKAGE, check=False)
            adb("logcat", "-c")
            output = adb("shell", "am", "instrument", "-w", "-e", "class", f"{PACKAGE}.MainFlowTest", "-e", "race", "yes" if round < 4 else "no", RUNNER, check=False, timeout=LIMIT)
            notes = adb("logcat", "-d", "-v", "time", "-s", "Tour:I", check=False)
            print(f"=== round {round} {'race' if round < 4 else 'corrected'} {'fine' if passed(output) else 'LOST'}", flush=True)
            print("\n".join(line[6:18] + line.split("):", 1)[-1] for line in notes.splitlines() if "Tour" in line), flush=True)
            if not passed(output):
                lost += 1
                print(output)
        print(f"=== {lost} of 30 lost")
    except subprocess.TimeoutExpired as error:
        what_hangs(error.output)
        print(f"::error::A test hangs, or the emulator does: nothing was heard of it for {error.timeout} seconds")
        return 1
    except RuntimeError as error:
        print(f"::error::Instrumented tests did not run: {error}")
        return 1
    finally:
        with open(f"{REPORTS}/logcat.txt", "w", encoding="utf-8") as log:
            log.write(adb("logcat", "-d", check=False))

    print(output)
    with open(f"{REPORTS}/tests.txt", "w", encoding="utf-8") as report:
        report.write(output)
    for name in (PACKAGE, f"{PACKAGE}.test"):
        adb("uninstall", name, check=False)
    if passed(output):
        return 0
    print("::error::Instrumented tests failed. The log above says which and why.")
    return 1


if __name__ == "__main__":
    sys.exit(main())
