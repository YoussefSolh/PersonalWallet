#!/usr/bin/env python3
"""Installs the debug app and its instrumented tests on a connected emulator and runs them.

The same tests as "gradlew connectedDebugAndroidTest", which is the easier way on your own
machine. CI uses this because it can recover when the connection to an old emulator freezes
(see install in smoke_release.py). The tests run once: a failing test is a failure.

Usage: python3 scripts/instrumented_tests.py   (after assembleDebug assembleDebugAndroidTest)
"""
import os
import re
import subprocess
import sys

from smoke_release import PACKAGE, adb, install

APKS = (
    "app/build/outputs/apk/debug/app-debug.apk",
    "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk",
)
RUNNER = f"{PACKAGE}.test/{PACKAGE}.HiltTestRunner"
REPORTS = "app/build/reports/androidTests"


def passed(output):
    """The runner always exits with 0; only its last lines tell how it went."""
    summary = re.search(r"^OK \((\d+) tests?\)", output, re.MULTILINE)
    return summary is not None and int(summary[1]) > 0


def main():
    os.makedirs(REPORTS, exist_ok=True)
    try:
        adb("shell", "settings", "put", "global", "package_verifier_enable", "0")
        for name in (PACKAGE, f"{PACKAGE}.test"):
            adb("uninstall", name, check=False)
        for apk in APKS:
            install(apk)
        adb("logcat", "-c")
        output = adb("shell", "am", "instrument", "-w", RUNNER, check=False, timeout=900)
    except (RuntimeError, subprocess.TimeoutExpired) as error:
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
