#!/usr/bin/env python3
"""Builds the website and the texts for Google Play from their templates.

The name of the app, its maker and all addresses are in website/site.json and nowhere else.
The templates say {{name}}, {{mail}} and so on. {{app:settings_backup}} stands for that text of
the app in the language of the page, so that the help calls a button what the app calls it.

Usage: python3 website/build.py              a preview; what is not chosen yet stays in [brackets]
       python3 website/build.py --release    the real thing; fails while anything is in [brackets]
       python3 website/build.py --self-test

Writes the pages to website/build/ and the texts for Google Play to store/build/.
"""
import argparse
import datetime
import html
import html.parser
import json
import pathlib
import re
import shutil
import struct
import sys
import tempfile
import unicodedata
import xml.etree.ElementTree
import zlib

ROOT = pathlib.Path(__file__).resolve().parent.parent
WEBSITE = ROOT / "website"
STORE = ROOT / "store"
APP_TEXTS = ROOT / "app/src/main/res"
SCREENSHOTS = ROOT / "app/src/test/screenshots"

PAGES = ["home", "support", "privacy", "terms"]
# This language is at the top of the site, every other one in a folder of its own
MAIN_LANGUAGE = "en"
# The text is there at once. With its pictures, a page may take six seconds on a slow mobile
# connection (400 kbit/s), not more
PAGE_LIMIT = 300_000
# Reference pictures of long screens are cut to the shape of a phone
PICTURE_HEIGHT = 1600

# How many characters Google Play allows:
# https://support.google.com/googleplay/android-developer/answer/9859152
# and, for what is new in a version, https://support.google.com/googleplay/android-developer/answer/9859348
STORE_LIMITS = {
    "title.txt": 30,
    "short_description.txt": 80,
    "full_description.txt": 4000,
    "changelogs/default.txt": 500,
}
# A headline has to fit on two lines in a fifth of the picture. Google recommends up to 140
# characters for the description of a picture:
# https://support.google.com/googleplay/android-developer/answer/9866151
HEADLINE_LIMIT = 40
ALT_LIMIT = 140

PLACEHOLDER = re.compile(r"\{\{(.+?)\}\}", re.S)


class Problem(Exception):
    """Something the person who runs this script has to put right."""


def read(path):
    return path.read_text(encoding="utf-8")


def write(path, text):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding="utf-8", newline="\n")


# ---------------------------------------------------------------- site.json

def unchosen(site):
    """The fields that still hold an example value."""
    return [key for key, value in site.items() if "[" in value or "]" in value]


def check_site(site):
    problems = [f"{key} is still to be chosen: {site[key]}" for key in unchosen(site)]
    rules = {
        "name": (r"\S(.*\S)?", "the name of the app"),
        "developer": (r"\S(.*\S)?", "the name Google Play shows as the developer"),
        "domain": (r"([a-z0-9-]+\.)+[a-z]{2,}(/[a-z0-9-]+)*",
                   "a domain such as example.org, or a folder of one such as example.org/app, without https://"),
        "mail": (r"[^@\s]+@([a-z0-9-]+\.)+[a-z]{2,}", "a mail address"),
        "repository": (r"https://\S+[^/\s]", "an address that starts with https://"),
        "date": (r"\d{4}-\d\d-\d\d", "a date such as 2027-01-14"),
        "play": (r"(https://play\.google\.com/store/apps/details\?id=[\w.]+)?",
                 "the address in Google Play, or nothing while the app is being tested"),
    }
    if missing := rules.keys() - site.keys():
        problems.append(f"missing: {', '.join(sorted(missing))}")
    for key, (pattern, meaning) in rules.items():
        if key in site and key not in unchosen(site) and not re.fullmatch(pattern, site[key]):
            problems.append(f"{key} should be {meaning}, not {site[key]!r}")
    if re.fullmatch(r"\d{4}-\d\d-\d\d", site.get("date", "")):
        try:
            datetime.date.fromisoformat(site["date"])
        except ValueError:
            problems.append(f"date is not a day of the calendar: {site['date']}")
    if problems:
        raise Problem("website/site.json is not ready:\n  " + "\n  ".join(problems))


# ---------------------------------------------------------------- templates

def render(template, value):
    """Replaces every {{key}} by value(key, in_tag).

    in_tag is true inside an HTML tag, as in <a href="{{repository}}">, where no other tag may be.
    """
    def one(match):
        before = template[: match.start()]
        return value(match.group(1), before.rfind("<") > before.rfind(">"))

    return PLACEHOLDER.sub(one, template)


def app_texts(folder):
    """All texts of the app in one language, as a person reads them."""
    texts = {}
    for path in sorted((APP_TEXTS / folder).glob("*.xml")):
        for element in xml.etree.ElementTree.parse(path).getroot().iter("string"):
            text = "".join(element.itertext())
            texts[element.get("name")] = re.sub(r"\\(.)", r"\1", text)
    if not texts:
        raise Problem(f"No texts of the app in {folder}")
    return texts


class Language:
    """One language of the website, with everything its templates can ask for."""

    def __init__(self, code, site):
        self.code = code
        self.folder = "" if code == MAIN_LANGUAGE else f"{code}/"
        self.root = "../" if self.folder else ""
        self.source = WEBSITE / "pages" / code
        self.frame = json.loads(read(self.source / "page.json"))
        self.app = app_texts(self.frame["app_texts"])
        self.pictures = set()
        self.values = {key: (html.escape(value), f"<bdi>{html.escape(value)}</bdi>")
                       for key, value in site.items() if key != "play"}
        mail = html.escape(site["mail"])
        self.values["mail"] = (mail, f'<a href="mailto:{mail}"><bdi>{mail}</bdi></a>')
        day = html.escape(self.day(site["date"]))
        self.values["date"] = (day, f'<time datetime="{html.escape(site["date"])}">{day}</time>')
        self.values["play"] = (None, self.play(site["play"]))

    def play(self, address):
        if not address:
            return html.escape(self.frame["play_testing"])
        return f'<a class="get" href="{html.escape(address)}">{html.escape(self.frame["play_ready"])}</a>'

    def day(self, date):
        """The date as people write it, or the example value while no date is chosen."""
        if not re.fullmatch(r"\d{4}-\d\d-\d\d", date):
            return date
        year, month, day = date.split("-")
        text = self.frame["date"].format(
            day=int(day), month=self.frame["months"][int(month) - 1], year=year)
        return text.translate(str.maketrans("0123456789", self.frame["digits"]))

    def value(self, key, in_tag):
        kind, _, rest = key.partition(":")
        if kind == "app":
            text = self.app.get(rest)
            if text is None or "%" in text:
                raise Problem(f"{self.source.name}: the app has no plain text called {rest!r} (any more)")
            return html.escape(text) if in_tag else f"<b>{html.escape(text)}</b>"
        if kind == "picture":
            name, _, description = rest.partition(":")
            return self.picture(name, description.strip())
        if key not in self.values or (in_tag and self.values[key][0] is None):
            raise Problem(f"{self.source.name}: nothing is known about {{{{{key}}}}}")
        return self.values[key][0 if in_tag else 1]

    def plain(self, text):
        """A text of page.json for a place that takes no tags."""
        return html.escape(render(text, lambda key, _: html.unescape(self.value(key, True))))

    def picture(self, name, description):
        """The reference picture of a screen, in this language and in the dark if there are such."""
        light = SCREENSHOTS / f"{name}_{self.code}.png"
        dark = SCREENSHOTS / f"{name}_{self.code}_dark.png"
        if not light.exists():
            light, dark = SCREENSHOTS / f"{name}_light.png", SCREENSHOTS / f"{name}_dark.png"
        if not light.exists():
            raise Problem(f"{self.source.name}: there is no picture {light.relative_to(ROOT)}")
        if not description:
            raise Problem(f"{self.source.name}: the picture {name} has no description")
        self.pictures.add(light)
        width, height = picture_size(light)
        attributes = (f'src="{self.root}pictures/{light.name}" width="{width}" height="{height}" '
                      f'loading="lazy" alt="{html.escape(description)}"')
        if not dark.exists():
            return f'<img class="bright" {attributes}>'
        self.pictures.add(dark)
        return (f'<picture><source media="(prefers-color-scheme: dark)" '
                f'srcset="{self.root}pictures/{dark.name}"><img {attributes}></picture>')


# ---------------------------------------------------------------- pictures

def chunks(png):
    offset = 8
    while offset < len(png):
        length, kind = struct.unpack(">I4s", png[offset: offset + 8])
        yield kind, png[offset + 8: offset + 8 + length]
        offset += length + 12


def picture_size(path):
    width, height = struct.unpack(">II", path.read_bytes()[16:24])
    return width, min(height, PICTURE_HEIGHT)


def cut(png, limit):
    """The PNG without the rows below the limit, and without anything that is not the picture.

    A row is stored as its difference from the row above, so the first ones can stay as they are.
    """
    parts = {b"IHDR": b"", b"IDAT": b"", b"PLTE": b"", b"tRNS": b""}
    for kind, data in chunks(png):
        if kind in parts:
            parts[kind] += data
    width, height, depth, colour, _, _, interlaced = struct.unpack(">IIBBBBB", parts[b"IHDR"])
    if interlaced:
        raise Problem("An interlaced picture can't be cut")
    height = min(height, limit)
    channels = {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}[colour]
    row = 1 + (width * channels * depth + 7) // 8
    parts[b"IHDR"] = struct.pack(">IIBBBBB", width, height, depth, colour, 0, 0, 0)
    parts[b"IDAT"] = zlib.compress(zlib.decompress(parts[b"IDAT"])[: row * height], 9)
    result = png[:8]
    for kind in (b"IHDR", b"PLTE", b"tRNS", b"IDAT", b"IEND"):
        data = parts.get(kind, b"")
        if data or kind == b"IEND":
            result += struct.pack(">I", len(data)) + kind + data
            result += struct.pack(">I", zlib.crc32(kind + data))
    return result


# ---------------------------------------------------------------- pages

def file_name(page):
    return "index.html" if page == "home" else f"{page}.html"


def web_address(site, language, page):
    file = "" if page == "home" else file_name(page)
    return html.escape(f"https://{site['domain']}/{language.folder}{file}")


def build_page(site, language, languages, page, release):
    frame, texts = language.frame, language.frame["pages"]
    head = [f'<link rel="canonical" href="{web_address(site, language, page)}">']
    menu, others = [], []
    for name in PAGES:
        here = ' aria-current="page"' if name == page else ""
        menu.append(f'<li><a href="{file_name(name)}"{here}>{html.escape(texts[name]["menu"])}</a></li>')
    for other in languages:
        head.append(f'<link rel="alternate" hreflang="{other.code}" href="{web_address(site, other, page)}">')
        if other is not language:
            others.append(f'<li><a href="{language.root}{other.folder}{file_name(page)}" lang="{other.code}" '
                          f'hreflang="{other.code}" dir="{other.frame["direction"]}">'
                          f'{html.escape(other.frame["language"])}</a></li>')
    notice = ""
    if not release:
        head.append('<meta name="robots" content="noindex">')
        notice = '<p class="notice" lang="en" dir="ltr">Preview. Do not put this online.</p>'
    content = read(language.source / f"{page}.html").strip()
    parts = {
        "lang": language.code,
        "dir": frame["direction"],
        "root": language.root,
        "page": page,
        "title": language.plain(texts[page]["title"]),
        "description": language.plain(texts[page]["description"]),
        "head": "\n".join(head),
        "notice": notice,
        "menu": "\n".join(menu),
        "languages": "\n".join(others),
        "content": render(content, language.value),
        "footer": render(html.escape(frame["footer"]), language.value),
    }
    parts.update({key: html.escape(frame[key]) for key in ("skip", "menu_label", "languages_label", "marks")})

    def value(key, in_tag):
        return parts[key] if key in parts else language.value(key, in_tag)

    text = render(read(WEBSITE / "layout.html"), value)
    return re.sub(r"\n{2,}", "\n", text)


class PageCheck(html.parser.HTMLParser):
    """Reads a finished page and collects what a browser or a screen reader would stumble over."""

    VOID = {"meta", "link", "img", "source", "br", "hr"}
    FORBIDDEN = {"script", "style", "iframe", "object", "embed", "form", "video", "audio", "base"}

    def __init__(self, text):
        super().__init__()
        self.open, self.ids, self.links, self.files = [], set(), [], set()
        self.headings, self.problems = [], []
        self.feed(text)
        self.close()
        if self.open:
            self.problems.append(f"not closed: {self.open}")
        if self.headings.count(1) != 1:
            self.problems.append("a page needs exactly one h1")
        if any(level > before + 1 for before, level in zip(self.headings, self.headings[1:])):
            self.problems.append(f"a heading level is left out: {self.headings}")

    def handle_starttag(self, tag, attributes):
        found = dict(attributes)
        if tag in self.FORBIDDEN or any(name.startswith("on") for name in found):
            self.problems.append(f"<{tag}> with a script or from elsewhere does not belong here")
        if tag not in self.VOID:
            self.open.append(tag)
        if re.fullmatch("h[1-6]", tag):
            self.headings.append(int(tag[1]))
        if name := found.get("id"):
            if name in self.ids:
                self.problems.append(f"the id {name} is there twice")
            self.ids.add(name)
        if tag == "a":
            self.links.append(found.get("href", ""))
        elif tag == "link" and found.get("rel") in ("stylesheet", "icon"):
            self.files.add(found["href"])
        elif tag in ("img", "source"):
            self.files.add(found.get("src") or found.get("srcset"))
        if tag == "img" and not (found.get("alt") and found.get("width") and found.get("height")):
            self.problems.append(f"a picture without description or size: {found.get('src')}")

    def handle_endtag(self, tag):
        if not self.open or self.open.pop() != tag:
            self.problems.append(f"</{tag}> closes something else, line {self.getpos()[0]}")


def check_pages(folder):
    """Follows every link and measures every page. Returns the weight of each in bytes."""
    checked = {path: PageCheck(read(path)) for path in sorted(folder.rglob("*.html"))}
    problems, weights = [], {}
    for path, page in checked.items():
        problems += [f"{path.relative_to(folder)}: {problem}" for problem in page.problems]
        for link in page.links:
            if link.startswith(("https://", "mailto:")):
                continue
            target, _, anchor = link.partition("#")
            to = (path.parent / target).resolve() if target else path
            if to not in checked or (anchor and anchor not in checked[to].ids):
                problems.append(f"{path.relative_to(folder)}: the link {link!r} leads nowhere")
        weight = path.stat().st_size
        for file in page.files:
            if file.startswith("data:"):
                continue
            if not (path.parent / file).is_file():
                problems.append(f"{path.relative_to(folder)}: loads {file!r}, which is not here")
            # A browser loads the light picture or the dark one, not both
            elif not file.endswith("_dark.png"):
                weight += (path.parent / file).stat().st_size
        weights[path.relative_to(folder)] = weight
        if weight > PAGE_LIMIT:
            problems.append(f"{path.relative_to(folder)}: {weight:,} bytes, the limit is {PAGE_LIMIT:,}")
    if re.search(r"url\(|@import", read(folder / "style.css")):
        problems.append("style.css: loads something; the pages promise that they load nothing")
    if problems:
        raise Problem("The pages are not in order:\n  " + "\n  ".join(problems))
    return weights


def build_website(site, folder, release):
    codes = sorted((path.name for path in (WEBSITE / "pages").iterdir() if path.is_dir()),
                   key=lambda code: (code != MAIN_LANGUAGE, code))
    languages = [Language(code, site) for code in codes]
    for language in languages:
        for page in PAGES:
            write(folder / language.folder / file_name(page),
                  build_page(site, language, languages, page, release))
    shutil.copy(WEBSITE / "style.css", folder)
    (folder / "pictures").mkdir()
    for picture in set().union(*(language.pictures for language in languages)):
        (folder / "pictures" / picture.name).write_bytes(cut(picture.read_bytes(), PICTURE_HEIGHT))
    # GitHub Pages forgets the domain when a new version of the pages comes without this file,
    # and without the other one it treats the pages as templates of its own
    (folder / ".nojekyll").touch()
    # A folder of another website has nothing to tell GitHub
    if release and "/" not in site["domain"]:
        write(folder / "CNAME", site["domain"] + "\n")
    return check_pages(folder)


# ---------------------------------------------------------------- Google Play

def unsuitable(text):
    """What Google's rules for store texts and our own do not want to see in a text."""
    # Google wants the sign ™ next to the first "Google Drive", but no other symbols
    found = {char for char in text.replace("™", "") if unicodedata.category(char) == "So" or char in "!！¡"}
    found |= {word for word in re.findall(r"[^\W\d_]{4,}", text) if word.isupper()}
    return sorted(found)


def fitting(titles, limit):
    """The first title that is short enough. A template lists them from the best to the shortest."""
    for title in titles:
        if len(title) <= limit:
            return title
    raise Problem(f"The name is too long for Google Play, which allows {limit} characters: {titles[-1]}")


def build_store(site, folder):
    """Writes the texts for Google Play and returns what to know about them, one line each."""
    listing = json.loads(read(STORE / "pictures.json"))
    locales = listing["locales"]
    config = xml.etree.ElementTree.parse(APP_TEXTS / "xml/locales_config.xml").getroot()
    app = {element.get("{http://schemas.android.com/apk/res/android}name") for element in config}
    if odd := app ^ locales.keys():
        raise Problem(f"Languages of the app without a store page, or the reverse: {sorted(odd)}")

    def value(key, _):
        if key not in ("name", "mail", "domain", "repository"):
            raise Problem(f"store: nothing is known about {{{{{key}}}}}")
        return site[key]

    problems, lines = [], []
    for locale in locales.values():
        texts = {}
        for name, limit in STORE_LIMITS.items():
            file = pathlib.Path("metadata/android") / locale / name
            text = render(read(STORE / file).strip(), value)
            if name == "title.txt":
                text = fitting(text.split("\n"), limit)
            where = f"{locale}/{name}"
            if not 0 < len(text) <= limit:
                problems.append(f"{where}: {len(text)} characters, allowed are 1 to {limit}")
            if name == "short_description.txt" and "\n" in text:
                problems.append(f"{where}: has to be one line")
            if found := unsuitable(text.replace(site["name"], "")):
                problems.append(f"{where}: {' '.join(found)} does not belong in a store text")
            write(folder / file, text + "\n")
            texts[name] = text
        # The pictures are drawn by a test and not changed here
        images = pathlib.Path("metadata/android") / locale / "images"
        if (STORE / images).is_dir():
            shutil.copytree(STORE / images, folder / images)
        lengths = ", ".join(f"{name.split('.')[0].split('/')[0].split('_')[0]} {len(text)}"
                            for name, text in texts.items())
        lines.append(f"{locale:7} {texts['title.txt']:32} {lengths}")
    problems += picture_problems(listing)
    if problems:
        raise Problem("The texts for Google Play are not in order:\n  " + "\n  ".join(problems))
    return lines


def picture_problems(listing):
    """Checks the headlines and descriptions of the pictures that a test will draw."""
    locales = set(listing["locales"].values())
    for picture in listing["screenshots"]["pictures"]:
        for kind, limit in (("headline", HEADLINE_LIMIT), ("alt", ALT_LIMIT)):
            texts, where = picture[kind], f"pictures.json, {picture['id']}, {kind}"
            if odd := texts.keys() ^ locales:
                yield f"{where}: missing or not a language of the store page: {sorted(odd)}"
            for locale, text in texts.items():
                if not 0 < len(text) <= limit:
                    yield f"{where}, {locale}: {len(text)} characters, allowed are 1 to {limit}"
                if found := unsuitable(text):
                    yield f"{where}, {locale}: {' '.join(found)} does not belong in a store text"


# ---------------------------------------------------------------- command line

def build(site, website, store, release):
    """Builds both. Returns the weights of the pages and the lines about the store texts."""
    if release:
        check_site(site)
    for folder in (website, store):
        if folder.exists():
            shutil.rmtree(folder)
        folder.mkdir(parents=True)
    result = build_website(site, website, release), build_store(site, store)
    if release:
        for path in [*website.rglob("*.html"), *store.rglob("*.txt")]:
            if re.search(r"\{\{|\}\}|\[[^\]]*\]", read(path)):
                raise Problem(f"{path.name} still holds a placeholder")
    return result


def self_test():
    example = json.loads(read(WEBSITE / "site.json"))
    real = {
        "name": "Tally & Co", "developer": "Sam <Sample>", "domain": "tally.test",
        "mail": "help@tally.test", "repository": "https://github.com/sample/tally",
        "date": "2027-01-04", "play": "",
    }

    def refused(action, *arguments):
        try:
            action(*arguments)
        except Problem as problem:
            return str(problem)
        raise AssertionError(f"{action.__name__} accepted {arguments}")

    assert unchosen({"name": "[App name]", "mail": "help@[domain].example", "play": ""}) == ["name", "mail"]
    check_site(real)
    for key, wrong in {"name": "[App name]", "domain": "https://tally.test", "mail": "help",
                       "repository": "github.com/x", "date": "2027-02-30", "play": "https://x.org"}.items():
        assert key in refused(check_site, {**real, key: wrong}), key
    assert "play" in refused(check_site, {key: value for key, value in real.items() if key != "play"})

    language = Language("en", real)
    assert render('<a href="{{mail}}">{{name}}</a>', language.value) \
        == '<a href="help@tally.test"><bdi>Tally &amp; Co</bdi></a>'
    assert language.day("2027-01-04") == "4 January 2027"
    assert Language("ar", real).day("2027-01-04") == "٤ يناير ٢٠٢٧"
    assert "app has no" in refused(language.value, "app:no_such_text", False)
    assert "nothing is known" in refused(language.value, "nmae", False)
    assert "no picture" in refused(language.value, "picture:no_such_screen:Text", False)
    assert "no description" in refused(language.value, "picture:reports:", False)

    assert fitting(["Tally: Expense tracker for all", "Tally"], 30) == "Tally: Expense tracker for all"
    assert fitting(["Tally: Expense tracker for you all", "Tally"], 30) == "Tally"
    refused(fitting, ["x" * 31], 30)
    assert unsuitable("Free GPL-3.0 app, PIN, Drive™") == []
    assert unsuitable("BEST app ★!") == ["!", "BEST", "★"]

    broken = "<h1>a</h1><h3 id='a'>b</h3><p id='a'><img src='x'></b><script src='https://x'></script><ul>"
    assert len(PageCheck(broken).problems) == 6, PageCheck(broken).problems
    assert not PageCheck("<h1>a</h1><h2>b</h2><p>c<br></p>").problems

    # A picture of 1 x 3 grey dots, cut to two rows
    rows = zlib.compress(b"\0\x10\0\x20\0\x30")
    png = b"\x89PNG\r\n\x1a\n"
    for kind, data in ((b"IHDR", struct.pack(">IIBBBBB", 1, 3, 8, 0, 0, 0, 0)), (b"tEXt", b"a\0b"),
                       (b"IDAT", rows), (b"IEND", b"")):
        png += struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
    small = dict(chunks(cut(png, 2)))
    assert struct.unpack(">II", small[b"IHDR"][:8]) == (1, 2) and b"tEXt" not in small
    assert zlib.decompress(small[b"IDAT"]) == b"\0\x10\0\x20"

    with tempfile.TemporaryDirectory() as name:
        folder = pathlib.Path(name)
        if unchosen(example):
            message = refused(build, example, folder / "a", folder / "b", True)
            assert all(key in message for key in unchosen(example)), message
            assert not (folder / "a").exists()
        build(example, folder / "a", folder / "b", False)
        assert "Do not put this online" in read(folder / "a/index.html")
        build(real, folder / "a", folder / "b", True)
        page = read(folder / "a/ar/privacy.html")
        assert "Do not put this online" not in page and 'dir="rtl"' in page and "٤ يناير ٢٠٢٧" in page
        assert read(folder / "a/CNAME") == "tally.test\n"
        address_in_play = "https://play.google.com/store/apps/details?id=test.tally"
        build({**real, "play": address_in_play}, folder / "a", folder / "b", True)
        assert address_in_play in read(folder / "a/index.html")
    print("Self-test passed.")


def main():
    parser = argparse.ArgumentParser(description="Builds the website and the texts for Google Play.")
    parser.add_argument("--release", action="store_true",
                        help="fail while a value in site.json is still to be chosen")
    parser.add_argument("--self-test", action="store_true", help="test this script")
    options = parser.parse_args()
    # Windows would otherwise not know the letters of most languages when the output goes to a file
    sys.stdout.reconfigure(encoding="utf-8")
    if options.self_test:
        self_test()
        return 0
    try:
        site = json.loads(read(WEBSITE / "site.json"))
        weights, store = build(site, WEBSITE / "build", STORE / "build", options.release)
    except (Problem, FileNotFoundError) as problem:
        print(problem, file=sys.stderr)
        return 1
    for path, weight in weights.items():
        print(f"{str(path):18} {weight / 1000:4.0f} kB")
    print("\n".join(["", *store, ""]))
    if options.release:
        print("Ready: website/build/ and store/build/metadata/android/")
    else:
        print("A preview is in website/build/index.html. Still to be chosen in website/site.json: "
              + (", ".join(unchosen(site)) or "nothing; run again with --release"))
    return 0


if __name__ == "__main__":
    sys.exit(main())
