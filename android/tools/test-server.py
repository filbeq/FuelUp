#!/usr/bin/env python3
"""Fake data server for debug builds: the published copy, MIMIT's two files and
GitHub's list of releases, with failures chosen on the PC. See DEVELOPMENT.md,
"Testing failed downloads" and "Update notice".

    tools/test-server.py --mimit data --copy out

--mimit: folder with MIMIT's two CSV files; --copy: folder with the stations.json
and meta.json the CLI built from them. Change the behaviour while it runs:

    curl 'http://127.0.0.1:8099/set?copy=empty&mimit=silent&copy_date=2026-12-13'

copy   ok | empty | sha | cut | 500 | baddate | schema | nometa
mimit  ok | 500 | silent | cut | baddate
copy_date, mimit_date   the data date each source claims (default: yesterday)
delay  seconds (0-25) before each data file starts, so there is time to use the
       app during a download; date checks stay fast. The app gives up after 30 s.
rate   KB/s for each data file (0 = as fast as possible), to watch the download's
       progress; e.g. rate=200 sends MIMIT's two files in ~20 s.
releases  ok | draft | noapk | badlink | badjson | 403 | 500 | silent
release   the newest version in the list (any text; default 0.10.0); the real
          0.3.1 always follows it

Each data request is printed, so a download made twice shows. Python stdlib only.
"""
import argparse
import datetime
import hashlib
import json
import pathlib
import re
import sys
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qsl, urlsplit

PRICES = "prezzo_alle_8.csv"
STATIONS = "anagrafica_impianti_attivi.csv"
MODES = {
    "copy": {"ok", "empty", "sha", "cut", "500", "baddate", "schema", "nometa"},
    "mimit": {"ok", "500", "silent", "cut", "baddate"},
    "releases": {"ok", "draft", "noapk", "badlink", "badjson", "403", "500", "silent"},
    "delay": {str(seconds) for seconds in range(26)},
}
NUMBERS = {"rate"}  # any whole number

yesterday = str(datetime.date.today() - datetime.timedelta(days=1))
state = {"copy": "ok", "mimit": "ok", "copy_date": yesterday, "mimit_date": yesterday, "delay": "0", "rate": "0",
         "releases": "ok", "release": "0.10.0"}


def copy_files(folder):
    """(meta.json, stations.json) for copy_date, with the checksum that matches."""
    date = state["copy_date"]
    stations = (folder / "stations.json").read_bytes()
    stations = re.sub(rb'"dataDate":"[0-9-]+"', f'"dataDate":"{date}"'.encode(), stations, count=1)
    meta = json.loads((folder / "meta.json").read_text())
    meta["dataDate"] = date
    meta["pricesAt"] = date + meta["pricesAt"][10:]
    meta["bytes"] = len(stations)
    meta["sha256"] = hashlib.sha256(stations).hexdigest()
    if state["copy"] == "baddate":
        meta["dataDate"] = "2026-13-45"
    if state["copy"] == "schema":
        meta["schemaVersion"] = 2
    return json.dumps(meta).encode(), stations


def release_list():
    """Like GitHub's answer, with the fields the app reads."""
    mode = state["releases"]

    def release(version, draft=False, apk=True, owner="filbeq"):
        names = [f"mapping-{version}.txt"] + ([f"FuelUp-{version}.apk"] if apk else [])
        return {
            "tag_name": f"v{version}",
            "html_url": f"https://github.com/{owner}/FuelUp/releases/tag/v{version}",
            "draft": draft,
            "prerelease": True,
            "assets": [{"name": name, "state": "uploaded"} for name in names],
        }

    newest = release(
        state["release"], draft=mode == "draft", apk=mode != "noapk", owner="someone-else" if mode == "badlink" else "filbeq"
    )
    return json.dumps([newest, release("0.3.1")]).encode()


class Handler(BaseHTTPRequestHandler):
    def do_GET(self):
        url = urlsplit(self.path)
        name = url.path.rsplit("/", 1)[-1]
        if name == "set":
            return self.change(dict(parse_qsl(url.query)))
        start = self.headers.get("Range")
        print(f"{datetime.datetime.now():%H:%M:%S} {name}{' (start)' if start else ''} {state}", flush=True)
        if name in ("meta.json", "stations.json"):
            return self.copy(name)
        if name in (PRICES, STATIONS):
            return self.mimit(name, start)
        if name == "releases":
            return self.releases()
        self.send_error(404)

    def change(self, changes):
        for key, value in changes.items():
            valid = value.isdigit() if key in NUMBERS else value in MODES.get(key, {value})
            if key not in state or not valid:
                return self.send_error(400, f"unknown {key}={value}")
        state.update(changes)
        print(f"--- {state}", flush=True)
        self.reply(json.dumps(state).encode() + b"\n")

    def copy(self, name):
        mode = state["copy"]
        meta, stations = copy_files(args.copy)
        if name == "meta.json":
            return self.close_silently() if mode == "nometa" else self.reply(meta)
        time.sleep(int(state["delay"]))
        if mode == "500":
            return self.send_error(500)
        if mode == "empty":
            return self.reply(b"")
        if mode == "sha":
            stations = stations[:-1] + b" "
        self.reply(stations, cut=mode == "cut", throttle=True)

    def mimit(self, name, start):
        mode = state["mimit"]
        if mode == "500":
            return self.send_error(500)
        if mode == "silent":
            return self.close_silently()
        date = "2026-13-45" if mode == "baddate" else state["mimit_date"]
        first_line = f"Estrazione del {date}".encode()
        body = re.sub(rb"^Estrazione del [0-9-]+", first_line, (args.mimit / name).read_bytes(), count=1)
        if start:
            return self.reply(body[: int(start.rsplit("-", 1)[1]) + 1], code=206)
        time.sleep(int(state["delay"]))
        self.reply(body, cut=mode == "cut", throttle=True)

    def releases(self):
        mode = state["releases"]
        if mode == "silent":
            return self.close_silently()
        if mode == "403":  # GitHub's limit on requests per IP address
            return self.reply(b'{"message":"API rate limit exceeded"}', code=403)
        if mode == "500":
            return self.send_error(500)
        self.reply(b"<html>" if mode == "badjson" else release_list())

    def reply(self, body, code=200, cut=False, throttle=False):
        self.send_response(code)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        sent = body[: len(body) // 2] if cut else body
        rate = int(state["rate"]) * 1024 if throttle else 0
        if rate:
            chunk = max(rate // 10, 1)  # ten pieces a second
            try:
                for start in range(0, len(sent), chunk):
                    self.wfile.write(sent[start : start + chunk])
                    self.wfile.flush()
                    time.sleep(0.1)
            except (BrokenPipeError, ConnectionResetError):  # the app stopped this file
                pass
        else:
            self.wfile.write(sent)
        self.close_connection = True

    def close_silently(self):
        """No answer at all, like MIMIT from abroad (but without the 10 s wait)."""
        self.close_connection = True

    def log_message(self, *_):
        pass


parser = argparse.ArgumentParser(description="Fake data server for FuelUp debug builds")
parser.add_argument("--copy", type=pathlib.Path, required=True)
parser.add_argument("--mimit", type=pathlib.Path, required=True)
parser.add_argument("--port", type=int, default=8099)
args = parser.parse_args()
for file in (args.copy / "meta.json", args.copy / "stations.json", args.mimit / PRICES, args.mimit / STATIONS):
    if not file.exists():
        sys.exit(f"missing {file}")
print(f"http://127.0.0.1:{args.port}/ {state}", flush=True)
ThreadingHTTPServer(("127.0.0.1", args.port), Handler).serve_forever()
