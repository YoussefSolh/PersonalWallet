"""Only for a test: runs the instrumented tests again and again, and reports every hang."""
import subprocess
import sys
import time

from emulator import PACKAGE, adb, install, prepare
from instrumented_tests import APKS, RUNNER, passed, what_hangs

prepare()
for apk in APKS:
    install(apk)
end = time.time() + 26 * 60
runs = hung = failed = 0
while time.time() < end and hung < 3:
    runs += 1
    start = time.time()
    adb("logcat", "-c")
    try:
        output = adb("shell", "am", "instrument", "-w", RUNNER, check=False, timeout=240)
        fine = passed(output)
        print(f"Round {runs}: {'fine' if fine else 'FAILED'} after {time.time() - start:.0f} s", flush=True)
        if not fine:
            failed += 1
            print(output[-6000:])
    except subprocess.TimeoutExpired as error:
        hung += 1
        print(f"Round {runs}: HANGS", flush=True)
        what_hangs(error.output)
        print("LOGCAT\n" + adb("logcat", "-d", check=False)[-9000:], flush=True)
        adb("shell", "am", "force-stop", PACKAGE, check=False)
print(f"HAMMER {runs} rounds, {hung} hung, {failed} failed")
sys.exit(1 if hung or failed else 0)
