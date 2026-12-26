"""What the scripts that try the app on a connected emulator have in common."""
import pathlib
import re
import subprocess
import time
import xml.etree.ElementTree as ElementTree

ROOT = pathlib.Path(__file__).resolve().parent.parent
# What Android knows the app by, and where its code lies, which is part of the names of its screens
PACKAGE = re.search(r"^app\.applicationId=(\S+)", (ROOT / "gradle.properties").read_text(encoding="utf-8"), re.M)[1]
CODE = "com.youssefsolh.personalwallet"
APP_NAME = next(text.text.replace("\\", "") for text in ElementTree.parse(ROOT / "app/src/main/res/values/strings.xml").iter("string")
                if text.get("name") == "app_name")
TIMEOUT = 60
TRANSFER_TRIES = 3
# What a field for a password shows for each letter
DOT = "\u2022"
TYPING_TRIES = 3
TEXT_FIELD = "android.widget.EditText"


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
        root = ElementTree.fromstring(text[text.index("<"):])
    except (ValueError, ElementTree.ParseError):
        return []
    mark_buttons(root)
    return list(root.iter("node"))


def mark_buttons(node, inside=False):
    """The text of a button is an element of its own, inside of the one that can be tapped."""
    inside = inside or node.get("clickable") == "true"
    node.set("button", "yes" if inside else "no")
    for child in node:
        mark_buttons(child, inside)


def labels():
    return [node.get(key) for node in nodes() for key in ("text", "content-desc") if node.get(key)]


def bounds(node):
    return map(int, re.findall(r"\d+", node.get("bounds")))


def is_visible(node):
    left, top, right, bottom = bounds(node)
    return right > left and bottom > top


def tap_middle(node):
    left, top, right, bottom = bounds(node)
    adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))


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
            tap_middle(node)
            return
    adb("shell", "input", "keyevent", "KEYCODE_BACK")


def find(*wanted, anywhere=False, button=False):
    """What look_for waits for, if it is on the screen right now. With button, words that can't be tapped don't count."""
    # A button before a title with the same words, wherever that stands. Otherwise the last one
    for node in sorted(reversed(nodes()), key=lambda node: node.get("button") != "yes"):
        if not is_visible(node) or (button and node.get("button") != "yes"):
            continue
        for label in wanted:
            for text in (node.get("text") or "", node.get("content-desc") or ""):
                if text.startswith(label) or (anywhere and label in text):
                    return label, node
    return None


def look_for(*wanted, anywhere=False, scroll=False, button=False):
    """Waits for an element whose text or description begins with one of the labels, or contains it.

    With scroll it goes down a list that can be longer than the screen. Returns the label and the element.
    """
    deadline = time.time() + TIMEOUT
    while time.time() < deadline:
        found = find(*wanted, anywhere=anywhere, button=button)
        if found:
            return found
        close_system_dialog()
        if scroll:
            scroll_down()
        time.sleep(1)
    raise RuntimeError(f"'{' or '.join(wanted)}' did not appear. On screen: {labels()}")


def scroll_down():
    """By a third of the screen, so that nothing is passed over."""
    width, height = map(int, re.findall(r"(\d+)x(\d+)", adb("shell", "wm", "size"))[-1])
    middle = str(width // 2)
    adb("shell", "input", "swipe", middle, str(height * 2 // 3), middle, str(height // 3), "500")


def tap_field(index):
    """Text fields have their label in a separate element, so go by what they are and by their order."""
    deadline = time.time() + TIMEOUT
    while time.time() < deadline:
        fields = [node for node in nodes() if node.get("class") == TEXT_FIELD]
        if len(fields) > index:
            tap_middle(fields[index])
            return
        close_system_dialog()
        time.sleep(1)
    raise RuntimeError(f"Text field {index + 1} did not appear. On screen: {labels()}")


def tap(label, scroll=False, button=False):
    tap_middle(look_for(label, scroll=scroll, button=button)[1])


def holds(field, text):
    """Whether it is in the field letter by letter. One that shows dots can only be compared by its length."""
    shown = field.get("text") or ""
    if shown and set(shown) == {DOT}:
        return field.get("focused") == "true" and len(shown) == len(text)
    return text in shown and (field.get("password") != "true" or field.get("focused") == "true")


def is_typed(text):
    """Whether the field that is being typed into has it now or in a moment."""
    deadline = time.time() + 5
    while time.time() < deadline:
        fields = [node for node in nodes() if node.get("class") == TEXT_FIELD]
        # Another field can have the same words, as with a password that is typed twice
        if any(holds(field, text) for field in [field for field in fields if field.get("focused") == "true"] or fields):
            return True
        time.sleep(0.5)
    return False


def type_text(text):
    """Into the field that was tapped. An emulator that is busy can swallow the first key, so this looks what arrived.

    The keyboard may cover the next button; Back closes only the keyboard.
    """
    for _ in range(TYPING_TRIES):
        adb("shell", "input", "text", text)
        if is_typed(text):
            break
        print(f"Typed {text!r}, but the fields have {[node.get('text') for node in nodes() if node.get('class') == TEXT_FIELD]}. Again.")
        adb("shell", "input", "keyevent", "KEYCODE_MOVE_END", *["KEYCODE_DEL"] * len(text))
    else:
        raise RuntimeError(f"'{text}' could not be typed. On screen: {labels()}")
    if "mInputShown=true" in adb("shell", "dumpsys", "input_method"):
        adb("shell", "input", "keyevent", "KEYCODE_BACK")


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
    adb("shell", "am", "start", "-W", "-n", f"{PACKAGE}/{CODE}.MainActivity")


def android_version():
    return int(adb("shell", "getprop", "ro.build.version.sdk"))


def set_language(tag):
    """As in the system's settings, from Android 13 on. Without a tag the app follows the device again."""
    adb("shell", "cmd", "locale", "set-app-locales", PACKAGE, "--user", "0", "--locales", tag)


def computed():
    """How long the app has computed so far, in hundredths of a second."""
    pid = adb("shell", "pidof", PACKAGE).split()[0]
    # The name of the process stands in brackets and may contain blanks
    fields = adb("shell", "cat", f"/proc/{pid}/stat").rsplit(")", 1)[1].split()
    return int(fields[11]) + int(fields[12])


def comes_to_rest():
    """While nothing happens, the app must have nothing to do: drawing the same screen again and again empties the battery."""
    share = 1.0
    for _ in range(6):
        time.sleep(2)
        before = computed()
        time.sleep(3)
        share = (computed() - before) / 300
        if share < 0.1:
            return
    raise RuntimeError(f"Nothing happens, but the app keeps {share:.0%} of a processor busy. On screen: {labels()}")


def close_app():
    """As when Android needs the memory: the app has no say in it."""
    adb("shell", "am", "force-stop", PACKAGE)


def load():
    """How much of the time the phone has computed for since it started, and how much there was, and the free memory in MB."""
    numbers = [int(number) for number in adb("shell", "head", "-n", "1", "/proc/stat").split()[1:9]]
    memory = dict(re.findall(r"^(\w+):\s+(\d+)", adb("shell", "cat", "/proc/meminfo"), re.M))
    idle = numbers[3] + numbers[4]
    # Android 7 does not have the first of the two yet
    return sum(numbers) - idle, sum(numbers), int(memory.get("MemAvailable") or memory.get("MemFree", 0)) // 1024


def let_it_settle(limit=180):
    """A phone that has just started sets up dozens of apps at once. Android 16 with 4 GB once ran out of memory over it
    and closed the app before the first test. So wait until it is calm, but not for ever: some never are."""
    end, calm = time.monotonic() + limit, 0
    busy, total, free = load()
    while calm < 3 and time.monotonic() < end:
        time.sleep(3)
        before = busy, total
        busy, total, free = load()
        share = (busy - before[0]) / max(1, total - before[1])
        calm = calm + 1 if share < 0.3 else 0
    print(f"The emulator is {'calm' if calm == 3 else 'still busy'}, {free} MB of memory are free", flush=True)


def prepare():
    """Takes away what an earlier run has left."""
    # Google's check of installed apps can wait for an answer nobody gives here
    adb("shell", "settings", "put", "global", "package_verifier_enable", "0")
    for name in (PACKAGE, f"{PACKAGE}.test"):
        adb("uninstall", name, check=False)
    let_it_settle()


def print_log():
    """What the phone wrote about the app, for when a test has failed."""
    lines = adb("logcat", "-d", check=False).split("\n")
    # Looking at the screen starts a program of its own each time, which writes several lines about itself
    print("\n".join([line for line in lines if " E AndroidRuntime" in line or PACKAGE in line or CODE in line][-300:]))
