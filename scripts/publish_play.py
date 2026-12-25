#!/usr/bin/env python3
"""Uploads a signed bundle to a test in Google Play and gives it to the testers there.

"Release build" on GitHub runs it. There is no key for Google anywhere: GitHub confirms with a token that
lasts a few minutes which repository and which environment is asking, and Google lets only this one in
(scripts/play_access.sh sets that up). It knows the internal and the closed test and nothing else. What goes
on from there to all people is decided by a person in the Play Console.

Usage: python3 scripts/publish_play.py BUNDLE --name 0.5.0 [--mapping FILE] [--to internal|closed] [--status completed|draft]
"""
import argparse
import json
import os
import pathlib
import re
import sys
import tempfile
import threading
import urllib.error
import urllib.parse
import urllib.request
from http.server import BaseHTTPRequestHandler, HTTPServer

ROOT = pathlib.Path(__file__).resolve().parent.parent
TEXTS = ROOT / "store/metadata/android"
# Google's names for the tests: https://developers.google.com/android-publisher/tracks
TRACKS = {"internal": "internal", "closed": "alpha"}
LONGEST_NOTE = 500
SCOPE = "https://www.googleapis.com/auth/androidpublisher"
HOSTS = {
    "sts": "https://sts.googleapis.com",
    "iam": "https://iamcredentials.googleapis.com",
    "play": "https://androidpublisher.googleapis.com",
}


class Problem(Exception):
    """Something the person who releases has to put right."""


def call(method, url, token=None, body=None, kind="application/json", timeout=300):
    data = json.dumps(body).encode() if isinstance(body, dict) else body
    request = urllib.request.Request(url, data=data, method=method)
    if data is not None:
        request.add_header("Content-Type", kind)
    if token:
        request.add_header("Authorization", f"Bearer {token}")
    try:
        with urllib.request.urlopen(request, timeout=timeout) as answer:
            return json.loads(answer.read() or b"{}")
    except urllib.error.HTTPError as error:
        text = error.read().decode(errors="replace")
        try:
            said = json.loads(text)
            said = said.get("error_description") or said["error"]["message"]
        except (ValueError, KeyError, TypeError, AttributeError):
            said = text[:500]
        raise Problem(f"{urllib.parse.urlsplit(url).hostname} answered {error.code}: {said}") from None
    except urllib.error.URLError as error:
        raise Problem(f"{urllib.parse.urlsplit(url).hostname} can't be reached: {error.reason}") from None


def needed(name, meaning):
    if value := os.environ.get(name, "").strip():
        return value
    raise Problem(f"{name} is missing: {meaning}")


def sign_in():
    """Exchanges GitHub's word for a token of Google that can do one thing, and only for ten minutes."""
    provider = needed("PLAY_PROVIDER", "scripts/play_access.sh prints it")
    account = needed("PLAY_SERVICE_ACCOUNT", "scripts/play_access.sh prints it")
    asks = needed("ACTIONS_ID_TOKEN_REQUEST_URL", "the job needs the permission id-token: write")
    word = needed("ACTIONS_ID_TOKEN_REQUEST_TOKEN", "the job needs the permission id-token: write")
    audience = urllib.parse.quote(f"https://iam.googleapis.com/{provider}", safe="")
    github = call("GET", f"{asks}&audience={audience}", word)["value"]
    first = call("POST", f"{HOSTS['sts']}/v1/token", body={
        "grantType": "urn:ietf:params:oauth:grant-type:token-exchange",
        "requestedTokenType": "urn:ietf:params:oauth:token-type:access_token",
        "subjectTokenType": "urn:ietf:params:oauth:token-type:jwt",
        "audience": f"//iam.googleapis.com/{provider}",
        "scope": "https://www.googleapis.com/auth/cloud-platform",
        "subjectToken": github,
    })["access_token"]
    return call("POST", f"{HOSTS['iam']}/v1/projects/-/serviceAccounts/{account}:generateAccessToken", first,
                {"scope": [SCOPE], "lifetime": "600s"})["accessToken"]


def notes():
    """What's new, in every language of the store page."""
    found = []
    for file in sorted(TEXTS.glob("*/changelogs/default.txt")):
        text = file.read_text(encoding="utf-8").strip()
        if not 0 < len(text) <= LONGEST_NOTE:
            raise Problem(f"{file.relative_to(ROOT)}: {len(text)} characters, allowed are 1 to {LONGEST_NOTE}")
        found.append({"language": file.parent.parent.name, "text": text})
    if not found:
        raise Problem(f"There are no texts in {TEXTS.relative_to(ROOT)}")
    return found


def publish(token, package, bundle, name, mapping=None, to="internal", status="completed"):
    """All of it is one edit: Google takes over everything at the end, or nothing."""
    app = f"/androidpublisher/v3/applications/{package}/edits"
    base, upload = HOSTS["play"] + app, f"{HOSTS['play']}/upload{app}"
    edit = call("POST", base, token, {})["id"]
    code = call("POST", f"{upload}/{edit}/bundles?uploadType=media", token, bundle.read_bytes(),
                "application/octet-stream", timeout=900)["versionCode"]
    if mapping:
        call("POST", f"{upload}/{edit}/apks/{code}/deobfuscationFiles/proguard?uploadType=media", token,
             mapping.read_bytes(), "application/octet-stream", timeout=900)

    def give(status):
        release = {"name": name, "versionCodes": [str(code)], "status": status, "releaseNotes": notes()}
        call("PUT", f"{base}/{edit}/tracks/{TRACKS[to]}", token, {"track": TRACKS[to], "releases": [release]})
        call("POST", f"{base}/{edit}:commit", token)

    try:
        give(status)
        if status == "draft":
            return f"{name} ({code}) is in the {to} test as a draft. Start it in the Play Console."
    except Problem as problem:
        # Until the forms of a new app are filled in, Google takes only drafts
        if status == "draft" or "draft" not in str(problem).lower():
            raise
        give("draft")
        return (f"{name} ({code}) is in the {to} test as a draft, because the app itself is still a draft at Google. "
                "Open it in the Play Console and press the button that starts it.")
    return f"{name} ({code}) is on its way to the testers of the {to} test."


# ---------------------------------------------------------------- command line

class Pretended(BaseHTTPRequestHandler):
    """GitHub and Google for the self-test."""
    is_draft, seen = False, []

    def answer(self):
        body = self.rfile.read(int(self.headers.get("Content-Length") or 0))
        path = self.path
        Pretended.seen.append((self.command, path, self.headers.get("Authorization"), body))
        status, result = 200, {}
        if path.startswith("/github"):
            result = {"value": "word of github"}
        elif path == "/v1/token":
            result = {"access_token": "first"}
        elif path.endswith(":generateAccessToken"):
            result = {"accessToken": "second"}
        elif path.endswith("/edits"):
            result = {"id": "7"}
        elif "/bundles" in path:
            result = {"versionCode": 41}
        elif path.endswith(":commit") and Pretended.is_draft and b'"completed"' in Pretended.seen[-2][3]:
            status, result = 400, {"error": {"message": "Only releases with status draft may be created on draft app."}}
        elif "/refused/" in path:
            status, result = 403, {"error": {"message": "The caller does not have permission"}}
        data = json.dumps(result).encode()
        self.send_response(status)
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    do_GET = do_POST = do_PUT = answer

    def log_message(self, *_):
        pass


def self_test():
    server = HTTPServer(("127.0.0.1", 0), Pretended)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    here = f"http://127.0.0.1:{server.server_port}"
    HOSTS.update(dict.fromkeys(HOSTS, here))
    os.environ.update({
        "PLAY_PROVIDER": "projects/1/locations/global/workloadIdentityPools/github/providers/github",
        "PLAY_SERVICE_ACCOUNT": "publisher@example.iam.gserviceaccount.com",
        "ACTIONS_ID_TOKEN_REQUEST_URL": f"{here}/github?v=1", "ACTIONS_ID_TOKEN_REQUEST_TOKEN": "asks",
    })
    token = sign_in()
    assert token == "second"
    assert b'"word of github"' in Pretended.seen[1][3] and Pretended.seen[2][2] == "Bearer first"
    assert json.loads(Pretended.seen[2][3])["scope"] == [SCOPE]

    with tempfile.TemporaryDirectory() as folder:
        bundle, mapping = pathlib.Path(folder, "a.aab"), pathlib.Path(folder, "mapping.txt")
        bundle.write_bytes(b"bundle")
        mapping.write_bytes(b"names")
        for is_draft in (False, True):
            Pretended.is_draft, Pretended.seen = is_draft, []
            said = publish(token, "org.example", bundle, "1.2.3", mapping)
            assert ("as a draft" in said) == is_draft, said
            assert all(sent[2] == "Bearer second" for sent in Pretended.seen)
            assert [sent[3] for sent in Pretended.seen if "/upload/" in sent[1]] == [b"bundle", b"names"]
            changed = [json.loads(sent[3]) for sent in Pretended.seen if sent[0] == "PUT"]
            assert [change["releases"][0]["status"] for change in changed] == ["completed", "draft"][:len(changed)]
            assert len(changed) == 1 + is_draft and all(change["track"] == "internal" for change in changed)
            assert len(changed[0]["releases"][0]["releaseNotes"]) == 10
            assert Pretended.seen[-1][1].endswith("/edits/7:commit")
        Pretended.is_draft, Pretended.seen = False, []
        assert "as a draft" in publish(token, "org.example", bundle, "1.2.3", to="closed", status="draft")
        track, = [sent for sent in Pretended.seen if sent[0] == "PUT"]
        assert track[1].endswith("/tracks/alpha") and json.loads(track[3])["releases"][0]["status"] == "draft"
        try:
            call("GET", f"{here}/refused/x", token)
            raise AssertionError("A refusal was not noticed")
        except Problem as problem:
            assert "does not have permission" in str(problem) and "second" not in str(problem)
    server.shutdown()
    print("Self-test passed.")


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("bundle", nargs="?", type=pathlib.Path, help="the signed .aab file")
    parser.add_argument("--name", help="the version, as the testers see it")
    parser.add_argument("--mapping", type=pathlib.Path, help="mapping.txt, which makes crash reports readable")
    parser.add_argument("--to", choices=TRACKS, default="internal", help="which test gets it")
    parser.add_argument("--status", choices=("completed", "draft"), default="completed", help="give it to them, or leave a draft")
    parser.add_argument("--self-test", action="store_true", help="test this script, without Google")
    options = parser.parse_args()
    if options.self_test:
        self_test()
        return 0
    if not (options.bundle and options.name):
        parser.error("a bundle and --name are needed")
    package = re.search(r"^app\.applicationId=(\S+)", (ROOT / "gradle.properties").read_text(encoding="utf-8"), re.M)[1]
    try:
        print(publish(sign_in(), package, options.bundle, options.name, options.mapping, options.to, options.status))
    except Problem as problem:
        print(f"::error::{problem}")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
