"""Only for a test: changes the language again and again, and looks closely at every hang."""
import re
import subprocess
import sys
import time

from emulator import PACKAGE, adb, install, prepare

APKS = ("app/build/outputs/apk/debug/app-debug.apk", "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk")
RUNNER = f"{PACKAGE}.test/{PACKAGE}.HiltTestRunner"


def quietly(*arguments, timeout=60):
    try:
        return adb(*arguments, check=False, timeout=timeout)
    except subprocess.TimeoutExpired as error:
        out = error.output or b""
        return (out.decode(errors="replace") if isinstance(out, bytes) else out) + "\n(TIMED OUT)"


def look_closely(output):
    out = output or b""
    print(out.decode(errors="replace") if isinstance(out, bytes) else out)
    print("--- NOTES OF THE APP\n" + "\n".join(quietly("logcat", "-d", "-s", "LOOK:*").splitlines()[-90:]))
    pid = quietly("shell", "pidof", PACKAGE).strip()
    dump = quietly("shell", "dumpsys", "activity", PACKAGE)
    print(f"--- DUMP, {len(dump.splitlines())} lines")
    keep = re.compile(r"ACTIVITY |mResumed|mStopped|mFinished|mDestroyed|ViewRoot|mAdded|Traversal|barrier|Barrier|Looper|Message |Total messages|mFirst|mWindowAttributes|mIsAmbient|Choreographer|Callback")
    print("\n".join([line[:230] for line in dump.splitlines() if keep.search(line)][:160]))
    print("--- WINDOWS")
    print("\n".join(line[:200] for line in quietly("shell", "dumpsys", "window", "windows").splitlines() if PACKAGE in line)[:3000])
    quietly("root")
    quietly("wait-for-device")
    for look in range(6):
        threads = quietly("shell", "debuggerd", "-j", pid)
        main = re.search(r'^"main".*?(?=\n\n)', threads, re.M | re.S)
        frames = [line.strip()[3:] for line in (main[0] if main else "").splitlines() if line.startswith("  at ")]
        print(f"--- MAIN THREAD, look {look + 1}\n" + "\n".join(frames[:34]))
    print("--- LOG OF THE APP\n" + "\n".join(line[:260] for line in quietly("logcat", "-d", "--pid", pid).splitlines()[-120:]))
    print("--- LOG OF THE SYSTEM\n" + "\n".join(
        line[:260] for line in quietly("logcat", "-d", "-s", "ActivityTaskManager:*", "ActivityManager:*", "WindowManager:*", "StartingSurfaceDrawer:*",
                                       "ShellStartingWindow:*").splitlines()[-60:]), flush=True)


prepare()
for apk in APKS:
    install(apk)
end = time.time() + 15 * 60
runs = hung = failed = 0
while time.time() < end and hung < 4 and runs < 50:
    runs += 1
    start = time.time()
    quietly("shell", "pm", "clear", PACKAGE)
    quietly("logcat", "-c")
    try:
        output = adb("shell", "am", "instrument", "-w", "-e", "class", f"{PACKAGE}.LanguageTest", RUNNER, check=False, timeout=75)
        fine = "OK (" in output
        print(f"Round {runs}: {'fine' if fine else 'FAILED'} after {time.time() - start:.0f} s", flush=True)
        if not fine:
            failed += 1
            print(output[-2500:])
    except subprocess.TimeoutExpired as error:
        hung += 1
        print(f"Round {runs}: HANGS", flush=True)
        if hung <= 2:
            look_closely(error.output)
        quietly("shell", "am", "force-stop", PACKAGE)
print(f"HAMMER {runs} rounds, {hung} hung, {failed} failed")
sys.exit(1 if hung or failed else 0)
