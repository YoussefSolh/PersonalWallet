"""Only for a test, without any test tool inside the app: changes the language 40 times from outside, as the
system's settings do, and looks whether the app answers and how busy it is while nothing happens."""
import subprocess
import sys
import time

from emulator import PACKAGE, adb, install, look_for, nodes, prepare, start, tap

LANGUAGES = [("ar-EG", "المحفظة الشخصية"), ("id-ID", "Dompet Pribadi"), ("fr-FR", None), ("", "Personal Wallet")]


def pid():
    return adb("shell", "pidof", PACKAGE, check=False).strip()


def ticks():
    """Hundredths of a second that the app has computed so far."""
    stat = adb("shell", "cat", f"/proc/{pid()}/stat", check=False)
    fields = stat.rsplit(")", 1)[-1].split()
    return int(fields[11]) + int(fields[12]) if len(fields) > 12 else -1


def texts():
    return [node.get("text") or node.get("content-desc") or "" for node in nodes()]


prepare()
install("app/build/outputs/apk/debug/app-debug.apk")
adb("logcat", "-c")
start()
tap("Start")
look_for("Personal Wallet")
print("Set up", flush=True)
bad = rounds = 0
end = time.time() + 16 * 60
seen = {}
while time.time() < end and rounds < 60 and bad < 6:
    tag, title = LANGUAGES[rounds % len(LANGUAGES)]
    rounds += 1
    # Every third time while the app is in the background, as when it is done in the system's settings
    behind = rounds % 3 == 0
    if behind:
        adb("shell", "input", "keyevent", "KEYCODE_HOME")
        time.sleep(1)
    adb("shell", "cmd", "locale", "set-app-locales", PACKAGE, "--user", "0", "--locales", tag, check=False)
    began = time.time()
    if behind:
        start()
    shown = None
    while time.time() - began < 25:
        now = texts()
        if now and (title is None or any(title == text for text in now)):
            shown = time.time() - began
            break
        time.sleep(0.5)
    time.sleep(3)
    before = ticks()
    time.sleep(4)
    busy = ticks() - before
    # Does it still answer? The gear opens the settings, Back leads home again
    answered = False
    gear = [node for node in nodes() if node.get("content-desc") and node.get("clickable") == "true"][:1]
    before_tap = texts()
    if gear:
        left, top, right, bottom = map(int, __import__("re").findall(r"\d+", gear[0].get("bounds")))
        adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))
        time.sleep(1.5)
        answered = texts() != before_tap
        adb("shell", "input", "keyevent", "KEYCODE_BACK")
        time.sleep(1)
    fine = shown is not None and busy < 60 and answered
    bad += not fine
    print(f"Round {rounds} {tag or 'phone'}{' from behind' if behind else ''}: shown after {shown and round(shown, 1)} s, "
          f"busy {busy} of 400 while nothing happens, answers: {answered}{'' if fine else '   <<<<<<<<'}", flush=True)
    if not fine:
        print("On screen: " + " | ".join(before_tap)[:700])
        print("\n".join(line[:230] for line in adb("shell", "dumpsys", "activity", PACKAGE, check=False, timeout=60).splitlines()
                        if any(word in line for word in ("ViewRoot", "Traversal", "arrier", "Message ", "Looper", "ACTIVITY", "mResumed")))[:5000], flush=True)
        if not pid():
            start()
print(adb("logcat", "-d", "-s", "AndroidRuntime:E", "ActivityManager:E", check=False)[-3000:])
print(f"HAMMER {rounds} rounds, {bad} bad")
sys.exit(1 if bad else 0)
