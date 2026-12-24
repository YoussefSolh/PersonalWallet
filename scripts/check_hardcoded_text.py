#!/usr/bin/env python3
"""Fails when Kotlin UI code contains text that belongs in res/values/strings.xml.

Looks at every string literal in presentation/ and MainActivity.kt. A literal is
reported when it reads like text for a person: several words, or a capitalised word.
Log messages, annotations and exception messages are never shown, so they are skipped.

To keep a literal that is not text for the user, end its line with the comment
"// not UI text".

Usage: python3 scripts/check_hardcoded_text.py [--self-test]
"""
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
SOURCE = ROOT / "app/src/main/java/com/youssefsolh/personalwallet"
ALLOW = "// not UI text"

# Calls whose strings go to developers, not to the user
DEVELOPER_CALL = re.compile(
    r"(\bLog\.[a-z]+|\brequire(NotNull)?|\bcheck(NotNull)?|\berror|\w*Exception|@\w+(\.\w+)*)\s*\($"
)
WORDS = re.compile(r"[^\W\d_]{2,}\s+[^\W\d_]{2,}")
CAPITALISED = re.compile(r"\b[A-Z][a-z]{2,}")
# Part of a sentence: "$count wallets", or a piece that is glued to another one
JOINED = re.compile(r"(^|\0)\s+[a-z]{2,}|[a-z]{2,}\s+(\0|$)")


def literals(source):
    """Yields (offset, text, enclosing call) for each string literal; a template becomes one \\0."""
    i, calls = 0, []
    n = len(source)
    while i < n:
        c = source[i]
        if source.startswith("//", i):
            i = source.find("\n", i)
            if i < 0:
                return
        elif source.startswith("/*", i):
            end = source.find("*/", i)
            i = n if end < 0 else end + 2
        elif c == "'":
            i += 4 if source[i + 1] == "\\" else 3
        elif c == '"':
            start = i
            text, i, nested = read_string(source, i)
            yield start, text, list(calls)
            for offset, code in nested:
                for inner, inner_text, inner_calls in literals(code):
                    yield offset + inner, inner_text, calls + inner_calls
        else:
            if c == "(":
                calls.append(source[max(0, i - 60): i + 1])
            elif c == ")" and calls:
                calls.pop()
            i += 1


def read_string(source, i):
    """Reads the literal starting at i. Returns its text, the offset after it, and the ${...} code in it."""
    raw = source.startswith('"""', i)
    quote = '"""' if raw else '"'
    i += len(quote)
    text, nested = [], []
    while i < len(source) and not source.startswith(quote, i):
        if not raw and source[i] == "\\":
            text.append(" " if source[i + 1] in "nt" else "")
            i += 2
        elif source.startswith("${", i):
            depth, start = 1, i + 2
            i = start
            while i < len(source) and depth:
                if source[i] == '"':
                    i = read_string(source, i)[1]
                    continue
                depth += {"{": 1, "}": -1}.get(source[i], 0)
                i += 1
            nested.append((start, source[start: i - 1]))
            text.append("\0")
        elif source[i] == "$" and re.match(r"[A-Za-z_]", source[i + 1: i + 2]):
            i += re.match(r"\$\w+", source[i:]).end()
            text.append("\0")
        else:
            text.append(source[i])
            i += 1
    return "".join(text), i + len(quote), nested


def is_ui_text(text):
    return bool(WORDS.search(text) or CAPITALISED.search(text) or JOINED.search(text))


def problems(source):
    lines = source.split("\n")
    for offset, text, calls in literals(source):
        line = source.count("\n", 0, offset)
        if not is_ui_text(text) or ALLOW in lines[line]:
            continue
        if any(DEVELOPER_CALL.search(call) for call in calls):
            continue
        # A tag for the log, such as: const val TAG = "LoginScreen"
        if re.search(r"\bTAG\s*=", lines[line]):
            continue
        yield line + 1, text.replace("\0", "$")


def self_test():
    found = {
        'Text("Add wallet")': 1,
        'Text(text = "Save")': 1,
        'Text("$count wallets")': 1,
        'Text(if (one) "wallet" else "wallets left")': 1,
        'Text("${if (a) "Yes" else "x"} ok")': 2,
        '// Text("Add wallet")\nval a = "b"': 0,
        'Log.w(TAG, "Loading wallets failed", e)': 0,
        'throw DomainException(X, "Not signed in")': 0,
        'private const val TAG = "LoginScreen"': 0,
        'Text(stringResource(R.string.action_ok))': 0,
        'val key = "title_$id"; val hex = "#FF5722"; val dot = " · "': 0,
        'val x = "Some words" // not UI text': 0,
        "val q = '\"'; Text(\"Add wallet\")": 1,
        'Text("""Raw text""")': 1,
    }
    for source, expected in found.items():
        got = list(problems(source))
        assert len(got) == expected, f"{source!r}: expected {expected}, got {got}"
    print("Self-test passed.")


def main():
    if "--self-test" in sys.argv:
        self_test()
        return 0
    files = sorted((SOURCE / "presentation").rglob("*.kt")) + [SOURCE / "MainActivity.kt"]
    if len(files) < 10:
        print(f"Only {len(files)} files found under {SOURCE}. Has the source moved?")
        return 1
    count = 0
    for path in files:
        for line, text in problems(path.read_text(encoding="utf-8")):
            count += 1
            print(f"{path.relative_to(ROOT)}:{line}: {text!r}")
    if count:
        print(f"\n{count} piece(s) of text in Kotlin code. Move them to app/src/main/res/values/strings.xml.")
        return 1
    print(f"No hardcoded UI text in {len(files)} files.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
