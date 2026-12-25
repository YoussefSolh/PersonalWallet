#!/usr/bin/env python3
"""Gives the app its name, its application id, and the addresses and the name of its maker.

It changes gradle.properties, website/site.json, the name in the app's texts and the README, and
prints what is left to do by hand. Everything else takes the name from there. What stays as it is,
and why, is in docs/DECISIONS.md under "Name and application id".

Nothing is written when a value does not fit. It can be run again with other values, but the
application id can never change once the app is in Google Play.

Usage: python3 scripts/rename_app.py --name NAME --domain DOMAIN --mail MAIL --developer DEVELOPER
           [--application-id ID] [--repository ADDRESS] [--dry-run]
       python3 scripts/rename_app.py --self-test

Example: python3 scripts/rename_app.py --name "Tally" --domain tally.example --mail help@tally.example
             --developer "Sam Sample" --dry-run
"""
import argparse
import difflib
import importlib.util
import json
import pathlib
import re
import shutil
import subprocess
import sys
import tempfile
import unicodedata
import xml.etree.ElementTree as ElementTree
from xml.sax.saxutils import escape

ROOT = pathlib.Path(__file__).resolve().parent.parent
PROPERTIES = "gradle.properties"
SITE = "website/site.json"
README = "README.md"
TEXTS = "app/src/main/res"
NAME_LINE = re.compile(r'^[ \t]*<string name="app_name"[^>]*>(.*?)</string>[ \t]*\n', re.M)

# Where the code lies. This is no application id, although the first one was the same
CODE = "com.youssefsolh.personalwallet"
# Texts that mean the code and not the app, by file. Anything else that has to know the application id
# asks for it: BuildConfig.APPLICATION_ID or context.packageName in Kotlin, gradle.properties elsewhere
CODE_IN_QUOTES = {
    # The namespace, and the class that starts the tests
    "app/build.gradle.kts": 2,
    "baselineprofile/build.gradle.kts": 1,
    # CODE, for the names of activities and of the test runner
    "baselineprofile/src/main/java/com/youssefsolh/personalwallet/baselineprofile/TheApp.kt": 1,
    "scripts/emulator.py": 1,
    "scripts/rename_app.py": 1,
    # The first version had this id, and the update from it is tested with it
    "scripts/update_test.py": 1,
    # An action that only ever goes to a class of the app itself
    "app/src/main/java/com/youssefsolh/personalwallet/widget/WidgetDays.kt": 1,
    # Names of classes
    "app/src/androidTest/java/com/youssefsolh/personalwallet/MainThreadWatch.kt": 1,
    "app/src/test/java/com/youssefsolh/personalwallet/data/backup/AutoBackupSchedulerTest.kt": 1,
    "app/src/test/java/com/youssefsolh/personalwallet/longuse/LongUseTest.kt": 2,
}
# The past keeps its names, and these two scripts have invented ones for their own tests
NOT_SEARCHED = {"CHANGELOG.md", "LICENSE", "scripts/rename_app.py", "website/build.py"}

# Google Play: https://support.google.com/googleplay/android-developer/answer/9859152
LONGEST_NAME = 30
# About what a phone shows under an icon
SHORT_NAME = 12
DOMAIN = r"([a-z0-9]([a-z0-9-]*[a-z0-9])?\.)+[a-z][a-z0-9-]*[a-z0-9]"
# The pages can also be in a folder of a website that is there already
FOLDER = r"(/[a-z0-9]([a-z0-9-]*[a-z0-9])?)*"


class Problem(Exception):
    """Something the person who runs this script has to put right."""


def read(path):
    return path.read_text(encoding="utf-8")


# ---------------------------------------------------------------- the values

def default_id(domain):
    """tally.example becomes example.tally, and big-house.example/tally becomes example.big_house.tally."""
    host, *folders = domain.split("/")
    result = ".".join([*reversed(host.split(".")), *folders]).replace("-", "_")
    if re.search(r"(^|\.)[^a-z]", result):
        raise Problem(f"{result} can't be an application id, because each part has to begin with a letter. "
                      "Choose one yourself with --application-id")
    return result


def id_without_option(root, domain):
    """An id that was chosen once stays: with another one, the phones of the testers would get a second, empty app."""
    chosen = properties(root)["app.applicationId"]
    return default_id(domain) if chosen == CODE else chosen


def plain(name, application_id):
    """The name for files: small letters without accents, and no spaces. One in another script has none of these."""
    letters = unicodedata.normalize("NFKD", name).encode("ascii", "ignore").decode().lower().replace("'", "")
    # Half a name would be worse than none
    if sum(map(str.isalpha, letters)) * 2 < sum(unicodedata.category(char)[0] == "L" for char in name):
        letters = ""
    return re.sub(r"[^a-z0-9]+", "-", letters).strip("-") or application_id.rsplit(".", 1)[-1].replace("_", "-")


def problems_of(values):
    name, domain, mail, developer = (values[key] for key in ("name", "domain", "mail", "developer"))
    odd = sorted({char for char in name if unicodedata.category(char)[0] not in "LMN" and char not in " -&'’.+"})
    if odd:
        yield f"--name: {' '.join(map(repr, odd))} can't be in it. Letters, digits, spaces and - & ' . + can"
    if not any(unicodedata.category(char)[0] == "L" for char in name):
        yield "--name: it needs a letter"
    if name != " ".join(name.split()):
        yield "--name: there is a space too many"
    if len(name) > LONGEST_NAME:
        yield f"--name: {len(name)} characters, Google Play allows {LONGEST_NAME}"
    if not re.fullmatch(DOMAIN + FOLDER, domain):
        yield ("--domain: it should be like example.org or example.org/app, in small letters and without https:// "
               "(one with other letters in its form with xn--)")
    if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9._+-]*@" + DOMAIN, mail):
        yield "--mail: it should be like help@example.org"
    if not developer or developer != " ".join(developer.split()) or len(developer) > 50 or re.search(r"[\[\]<>\"\\]", developer):
        yield "--developer: the name that Google Play shows, at most 50 characters, without [ ] < > \" \\"
    application_id = values["application_id"]
    if not re.fullmatch(r"[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+", application_id) or len(application_id) > 100:
        yield ("--application-id: at least two parts with a point between them, such as org.example.app. "
               "Each begins with a letter; small letters, digits and _ are allowed, spaces are not")
    if re.match(r"(com\.example|com\.google|com\.android|android)(\.|$)", application_id):
        yield f"--application-id: {application_id} belongs to somebody else, or is only for examples"
    if values["repository"] and not re.fullmatch(r"https://[^\s\[\]\"\\]+[^/\s\[\]\"\\]", values["repository"]):
        yield "--repository: it should begin with https:// and not end with /"


# ---------------------------------------------------------------- the files

def names_in(root):
    """What the app is called now, by the folder of the texts."""
    names = {}
    for path in sorted((root / TEXTS).glob("values*/strings.xml")):
        for text in ElementTree.parse(path).iter("string"):
            if text.get("name") == "app_name":
                names[path.parent.name] = re.sub(r"\\(.)", r"\1", text.text)
    return names


def properties(root):
    return dict(re.findall(r"^(app\.\w+)=(.*)$", read(root / PROPERTIES), re.M))


def once(pattern, new, text, what):
    result, count = re.subn(pattern, lambda _: new, text, flags=re.M)
    if count != 1:
        raise Problem(f"{what} is there {count} times instead of once. Has the file changed? Then this script has to change too")
    return result


def plan(root, values):
    """The new content of every file that has to change."""
    new = {PROPERTIES: read(root / PROPERTIES)}
    settings = {
        "app.applicationId": values["application_id"], "app.plainName": plain(values["name"], values["application_id"]),
        "app.supportEmail": values["mail"], "app.website": f"https://{values['domain']}",
    }
    if values["repository"]:
        settings["app.sourceUrl"] = values["repository"]
    for key, value in settings.items():
        new[PROPERTIES] = once(rf"^{re.escape(key)}=.*$", f"{key}={value}", new[PROPERTIES], f"{key} in {PROPERTIES}")

    new[SITE] = json.dumps(new_site(root, values), ensure_ascii=False, indent=2) + "\n"

    # A name is the same in every language. Without a text of its own, a language takes the one in values
    for path in sorted((root / TEXTS).glob("values*/strings.xml")):
        text, file = read(path), path.relative_to(root).as_posix()
        if path.parent.name == "values":
            name = escape(values["name"]).replace("'", "\\'")
            line = f'    <string name="app_name" translatable="false">{name}</string>\n'
            new[file] = once(NAME_LINE.pattern, line, text, f"app_name in {file}")
        else:
            new[file] = NAME_LINE.sub("", text)

    new[README] = once(r"\A# .*$", f"# {values['name']}", read(root / README), f"The heading of {README}")
    return {file: text for file, text in new.items() if text != read(root / file)}


def new_site(root, values):
    site = json.loads(read(root / SITE))
    site.update({key: values[key] for key in ("name", "developer", "domain", "mail")})
    if values["repository"]:
        site["repository"] = values["repository"]
    return site


def store_titles(root, values):
    """Builds the texts for Google Play with the new name, which measures them. Returns a line for each language."""
    path = root / "website/build.py"
    spec = importlib.util.spec_from_file_location("website_build", path)
    build = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(build)
    with tempfile.TemporaryDirectory() as folder:
        try:
            return [line[:41].rstrip() for line in build.build_store(new_site(root, values), pathlib.Path(folder))]
        except build.Problem as problem:
            raise Problem(str(problem)) from None


def prepare(root, values):
    """Checks everything and returns the changes and the titles in the store. Writes nothing."""
    if found := list(problems_of(values)):
        raise Problem("\n".join(found))
    if json.loads(read(root / SITE))["play"] and values["application_id"] != properties(root)["app.applicationId"]:
        raise Problem(f"{SITE} says that the app is in Google Play. From then on its application id can't be changed: "
                      f"give --application-id {properties(root)['app.applicationId']}")
    return plan(root, values), store_titles(root, values)


def write(root, changes):
    for file, text in changes.items():
        (root / file).write_text(text, encoding="utf-8", newline="\n")


# ---------------------------------------------------------------- what is left

def tracked(root):
    listed = subprocess.run(["git", "-C", str(root), "ls-files", "-z"], capture_output=True, check=True).stdout
    return [file for file in listed.decode("utf-8").split("\0") if file and (root / file).is_file()]


def lines_of(root, files):
    for file in files:
        try:
            text = read(root / file)
        except UnicodeDecodeError:
            continue
        for number, line in enumerate(text.splitlines(), 1):
            yield file, number, line


def leftovers(root, files, words):
    """Places that still have one of these words, which are names or ids from before."""
    pattern = re.compile("|".join(rf"(?<!\w){re.escape(word)}(?!\w)" for word in sorted(words)))
    return [f"{file}:{number}: {line.strip()[:120]}" for file, number, line in lines_of(root, files)
            if file not in NOT_SEARCHED and pattern.search(line)]


def ids_in_quotes(root, files):
    """Places where a text names the package of the code, and none of the known ones."""
    found = {}
    for file, number, line in lines_of(root, files):
        if file.endswith((".kt", ".kts", ".py", ".xml", ".pro")):
            for _ in re.findall(rf'["\'][^"\']*{re.escape(CODE)}[^"\']*["\']', line):
                found.setdefault(file, []).append(f"{file}:{number}: {line.strip()[:120]}")
    return [place for file, places in found.items() if len(places) != CODE_IN_QUOTES.get(file, 0) for place in places]


def by_hand(values, root):
    application_id, site = values["application_id"], json.loads(read(root / SITE))
    steps = []
    if len(values["name"]) > SHORT_NAME:
        steps.append(f"Look at the name under the icon: with {len(values['name'])} characters many phones cut it off.")
    host = values["domain"].split("/")[0]
    if not values["mail"].endswith(("@" + host, "." + host)):
        steps.append(f"{values['mail']} is not on {host}. The address becomes public: is it really not your private one?")
    if not values["repository"]:
        steps.append("The address of the source code, once it is certain: app.sourceUrl in gradle.properties and "
                     "\"repository\" in website/site.json. --repository fills in both.")
    if "[" in site["date"]:
        steps.append("\"date\" in website/site.json, the day from which the privacy policy applies.")
    steps += [
        "Look through the changes with git diff, and commit them.",
        "The pictures of the screens have the old name: ./gradlew testDebugUnitTest -Proborazzi.test.record=true draws "
        "them again. Look at those that git shows as changed before you commit them. Those of the website and the store come from them.",
        f"Google Drive: new clients for {application_id}, and the new name on the permission screen (docs/play/google-cloud.md). "
        "Until then the app can't connect to Drive.",
        "If the repository gets a new address: the links in README.md, SECURITY.md and CHANGELOG.md.",
        "The letters in docs/play have [name], [app] and [application id], to be filled in when you send them.",
        "The copyright line in README.md names a person and not the app. It stays, unless you want it otherwise.",
        "Your own phone: Android takes this for another app and installs it next to the old one, empty.\n"
        "     a) In the old app: Settings > Backup and restore, save a backup to a file. If backups are locked, have the password ready.\n"
        "     b) Install the new app, choose \"I have a backup\" on its first screen, and open the file.\n"
        "     c) Compare the balances and look at a photo.\n"
        "     d) Settings are not in a backup: set the app lock, the language, reminders, the place for automatic backups and the widgets again.\n"
        "     e) Turn off the reminders and the automatic backups of the old app. Remove it when you are sure.",
    ]
    return steps


# ---------------------------------------------------------------- command line

def self_test():
    first = {"name": "Kesh & Sue's", "domain": "kesh-sue.example", "mail": "help@kesh-sue.example", "developer": "Sam Müller",
             "application_id": "example.kesh_sue", "repository": ""}
    second = {"name": "محفظتي 7", "domain": "big-house.example/wallet7", "mail": "help@big-house.example", "developer": "Sam",
              "application_id": "example.big_house.wallet7", "repository": "https://code.example/sam/wallet7"}

    assert default_id("my-app.co.example") == "example.co.my_app"
    assert default_id("big-house.example/wallet7") == "example.big_house.wallet7"
    assert plain("Kesh & Sue's", "x.y") == "kesh-sues" and plain("Crème", "x.y") == "creme"
    assert plain("محفظتي 7", "example.wallet_7") == plain("Кошелёк X", "example.wallet_7") == "wallet-7"
    for values in (first, second):
        assert not list(problems_of(values)), list(problems_of(values))
    for key, wrong in {
        "name": ["", " Kesh", "Ke  sh", "Kesh\n", "[App name]", "Kesh!", "<Kesh>", 'Ke"sh', "Kesh\\", "7", "★ Kesh", "K" * 31],
        "domain": ["https://kesh.example", "kesh", "Kesh.example", "kesh.example/", "kesh.example/Kesh", "kesh.example//kesh", "-kesh.example", "ke sh.example", "käsh.example"],
        "mail": ["kesh.example", "help@kesh", "help me@kesh.example", "help@[domain].example"],
        "developer": ["", "[Developer name]", "S" * 51, " Sam"],
        "application_id": ["kesh", "example.Kesh", "example.my app", "example.7kesh", "example.my-app", "example..kesh", "com.example.kesh", "com.android.kesh"],
        "repository": ["code.example/sam", "https://code.example/", "https://[owner]"],
    }.items():
        for value in wrong:
            assert any(problem.startswith("--" + key.replace("_", "-")) for problem in problems_of({**first, key: value})), (key, value)
    for refused in ("7kesh.example",):
        try:
            default_id(refused)
        except Problem:
            continue
        raise AssertionError(refused)

    files = [file for file in tracked(ROOT) if not file.endswith((".png", ".jar"))]
    before, before_plain = names_in(ROOT), properties(ROOT)["app.plainName"]
    with tempfile.TemporaryDirectory() as folder:
        root = pathlib.Path(folder) / "app"
        for file in files:
            (root / file).parent.mkdir(parents=True, exist_ok=True)
            shutil.copy(ROOT / file, root / file)
        # A real application id could stop the test, and so could one that is in the store
        (root / SITE).write_text(json.dumps({**json.loads(read(root / SITE)), "play": ""}), encoding="utf-8")

        for number, values in enumerate((first, second)):
            changes, titles = prepare(root, values)
            assert len(titles) == 10 and all(values["name"] in title for title in titles), titles
            write(root, changes)
            assert names_in(root) == {"values": values["name"]}
            found = properties(root)
            assert [found[f"app.{key}"] for key in ("applicationId", "supportEmail", "website", "sourceUrl")] \
                == [values["application_id"], values["mail"], f"https://{values['domain']}", values["repository"]
                    or properties(ROOT)["app.sourceUrl"]], found
            assert {**json.loads(read(root / SITE)), **{key: values[key] for key in ("name", "developer", "domain", "mail")}} \
                == json.loads(read(root / SITE))
            assert read(root / README).startswith(f"# {values['name']}\n")
            assert not prepare(root, values)[0], "The second time there is nothing left to do"
            assert id_without_option(root, "other.example") == values["application_id"], "Another domain must not change the id"
            assert by_hand(values, root)
            if number == 0:
                # A name of one word can be a word like any other
                old = {word for word in {*before.values(), before_plain} if re.search(r"[ -]", word)}
            else:
                old = {first["name"], "Kesh", "kesh-sues", first["domain"], first["application_id"]}
            old -= {values["name"], found["app.plainName"]}
            left = leftovers(root, files, old) if old else []
            assert not left, "The old name is still there. Take it from app_name, BuildConfig.PLAIN_NAME or gradle.properties:\n" + "\n".join(left)

        (root / SITE).write_text(json.dumps({**json.loads(read(root / SITE)), "play": "https://play.google.com/x"}), encoding="utf-8")
        prepare(root, {**second, "name": "Kesh"})
        try:
            prepare(root, first)
            raise AssertionError("The application id was changed after the release")
        except Problem as problem:
            assert second["application_id"] in str(problem)

    ids = ids_in_quotes(ROOT, files)
    assert not ids, ("A text has the package of the code in it. If it means the application id, take that from the system or from "
                     "gradle.properties. If it means the code, count it in CODE_IN_QUOTES:\n" + "\n".join(ids))
    print("Self-test passed.")


def main():
    parser = argparse.ArgumentParser(description="Gives the app its name, its application id and its addresses.")
    parser.add_argument("--name", help="the name of the app, the same in every language")
    parser.add_argument("--domain", help="such as example.org, or example.org/app for a folder of a website")
    parser.add_argument("--mail", help="for questions of the users; it becomes public")
    parser.add_argument("--developer", help="the name that Google Play shows")
    parser.add_argument("--application-id", help="without it, the domain backwards: org.example. Once chosen, it changes only with this option")
    parser.add_argument("--repository", default="", help="the address of the source code")
    parser.add_argument("--dry-run", action="store_true", help="show what would change, and change nothing")
    parser.add_argument("--self-test", action="store_true", help="test this script")
    options = parser.parse_args()
    # Windows would otherwise not know the letters of most languages when the output goes to a file
    sys.stdout.reconfigure(encoding="utf-8")
    if options.self_test:
        self_test()
        return 0
    values = {key: getattr(options, key) for key in ("name", "domain", "mail", "developer", "application_id", "repository")}
    if missing := [f"--{key}" for key in ("name", "domain", "mail", "developer") if values[key] is None]:
        parser.error(f"missing: {', '.join(missing)}")
    try:
        if values["application_id"] is None:
            values["application_id"] = id_without_option(ROOT, values["domain"])
        old = {*names_in(ROOT).values(), properties(ROOT)["app.plainName"], properties(ROOT)["app.applicationId"]} - {CODE}
        changes, titles = prepare(ROOT, values)
    except Problem as problem:
        print(problem, file=sys.stderr)
        return 1

    if options.dry_run:
        for file, text in changes.items():
            sys.stdout.writelines(difflib.unified_diff(
                read(ROOT / file).splitlines(True), text.splitlines(True), file, file, n=0))
        print("\nNothing was changed.")
    else:
        write(ROOT, changes)
        print("Changed: " + (", ".join(changes) or "nothing, everything was so already"))
    print(f"\nApplication id: {values['application_id']}. It can never be changed after the first release.")
    print("Titles in Google Play:\n  " + "\n  ".join(titles))
    still = leftovers(ROOT, tracked(ROOT), old - {values["name"], values["application_id"], plain(values["name"], values["application_id"])})
    if still and not options.dry_run:
        print("\nThese places have a word that was a name before. Look whether it is one there:\n  " + "\n  ".join(still[:40]))
    print("\nLeft to do by hand:")
    for number, step in enumerate(by_hand(values, ROOT), 1):
        print(f"{number:2}. {step}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
