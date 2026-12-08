#!/usr/bin/env python3
# SPDX-License-Identifier: CC0-1.0
"""Which client mods do popular modpacks ship? Counts Modrinth modpacks only (CurseForge needs an API key).

For each Minecraft version CakeConfighub targets, takes the most-downloaded Modrinth modpacks that have a version for
it, reads that pack version's ``modrinth.index.json`` (only that one zip entry: with HTTP range requests when the CDN
allows them, else the whole .mrpack is downloaded into the scratch folder and only the index is opened; nothing from a
pack is ever run), maps every client-side mod file to its Modrinth project (``POST /version_files`` by SHA-1, else the
project id in a ``cdn.modrinth.com/data/<id>/`` URL) and counts in how many packs each project appears.

Writes ``data/popular-mods.json`` (every project seen, with counts and Modrinth's side/category data) and
``data/popular-mods.md`` (the client-relevant ones as a table). Python 3.9+, standard library only.

    python tools/popular_mods.py                       # 20 packs per Minecraft version, scratch in ./.scratch
    python tools/popular_mods.py --packs 30 --scratch D:/tmp/maps-scratch

Requests carry only the User-Agent ``cakeconfighub-maps-tools`` (no names, no tokens). Responses are cached in the
scratch folder, so a second run is cheap; delete it to start fresh.
"""
from __future__ import annotations

import argparse
import datetime as _dt
import hashlib
import json
import re
import struct
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
import zipfile
import zlib
from pathlib import Path

API = "https://api.modrinth.com/v2"
UA = "cakeconfighub-maps-tools"

# Minecraft versions and loaders CakeConfighub 0.2.0 targets
TARGETS = {
    "1.20.1": ["fabric", "forge"],
    "1.20.4": ["fabric", "neoforge"],
    "1.21.1": ["fabric", "neoforge"],
    "1.21.11": ["fabric"],
    "26.1.2": ["fabric", "neoforge"],
}

# A project whose only category is "library" isn't a player-facing mod. Libraries Modrinth also files under
# "utility" (so the category alone can't tell) are listed by slug. JEI, Jade, EMI carry "library" too but are
# player-facing, so a second category keeps them in.
LOADER_CATEGORIES = {"fabric", "forge", "neoforge", "quilt"}
KNOWN_LIBRARIES = {"yacl", "architectury-api", "fabric-language-kotlin", "searchables", "balm", "puzzles-lib",
                   "forge-config-api-port", "geckolib", "resourceful-lib", "kotlin-for-forge", "midnightlib",
                   "owo-lib", "playeranimator", "collective", "bookshelf-lib", "moonlight", "lithostitched",
                   "terrablender", "citadel", "curios", "trinkets", "iceberg", "prism-lib", "sodium-extra-api"}
WORLD_ONLY = {"worldgen"}


class Api:
    def __init__(self, scratch: Path):
        self.cache = scratch / "api-cache"
        self.cache.mkdir(parents=True, exist_ok=True)
        self.last = 0.0

    def _wait(self):
        # Modrinth allows 300 requests a minute; stay well below
        delta = time.time() - self.last
        if delta < 0.25:
            time.sleep(0.25 - delta)
        self.last = time.time()

    def request(self, method: str, url: str, body=None, headers=None, raw=False):
        h = {"User-Agent": UA}
        if headers:
            h.update(headers)
        data = None
        if body is not None:
            data = json.dumps(body).encode()
            h["Content-Type"] = "application/json"
        for attempt in range(5):
            self._wait()
            try:
                with urllib.request.urlopen(urllib.request.Request(url, data=data, headers=h, method=method), timeout=60) as r:
                    payload = r.read()
                    return (r.status, payload) if raw else json.loads(payload)
            except urllib.error.HTTPError as e:
                if e.code == 429 or e.code >= 500:
                    time.sleep(2 * (attempt + 1))
                    continue
                raise
            except (urllib.error.URLError, TimeoutError):
                time.sleep(2 * (attempt + 1))
        raise RuntimeError(f"{method} {url}: no answer after 5 tries")

    def get(self, path: str, **params):
        q = urllib.parse.urlencode({k: (json.dumps(v) if isinstance(v, (list, dict)) else v) for k, v in params.items()})
        url = f"{API}{path}" + (f"?{q}" if q else "")
        key = self.cache / (hashlib.sha1(url.encode()).hexdigest() + ".json")
        if key.exists():
            return json.loads(key.read_text("utf-8"))
        out = self.request("GET", url)
        key.write_text(json.dumps(out), "utf-8")
        return out

    def post(self, path: str, body):
        url = f"{API}{path}"
        key = self.cache / (hashlib.sha1((url + json.dumps(body, sort_keys=True)).encode()).hexdigest() + ".json")
        if key.exists():
            return json.loads(key.read_text("utf-8"))
        out = self.request("POST", url, body=body)
        key.write_text(json.dumps(out), "utf-8")
        return out


# --- reading modrinth.index.json out of a remote .mrpack ---------------------------------------------------------

def _range(api: Api, url: str, start: int, end: int):
    status, data = api.request("GET", url, headers={"Range": f"bytes={start}-{end}"}, raw=True)
    return status, data


def read_index_remote(api: Api, url: str, size: int):
    """The index entry through range requests, or None when the server sends whole files."""
    tail_len = min(size, 65536)
    status, tail = _range(api, url, size - tail_len, size - 1)
    if status != 206:
        return None
    eocd = tail.rfind(b"PK\x05\x06")
    if eocd < 0:
        return None
    cd_size, cd_offset = struct.unpack("<II", tail[eocd + 12:eocd + 20])
    if cd_offset >= size - tail_len:
        cd = tail[cd_offset - (size - tail_len):][:cd_size]
    else:
        status, cd = _range(api, url, cd_offset, cd_offset + cd_size - 1)
        if status != 206:
            return None
    pos = 0
    while pos + 46 <= len(cd) and cd[pos:pos + 4] == b"PK\x01\x02":
        method = struct.unpack("<H", cd[pos + 10:pos + 12])[0]
        csize, usize = struct.unpack("<II", cd[pos + 20:pos + 28])
        nlen, xlen, clen = struct.unpack("<HHH", cd[pos + 28:pos + 34])
        local = struct.unpack("<I", cd[pos + 42:pos + 46])[0]
        name = cd[pos + 46:pos + 46 + nlen].decode("utf-8", "replace")
        pos += 46 + nlen + xlen + clen
        if name != "modrinth.index.json":
            continue
        status, head = _range(api, url, local, local + 29)
        if status != 206:
            return None
        lnlen, lxlen = struct.unpack("<HH", head[26:30])
        start = local + 30 + lnlen + lxlen
        status, comp = _range(api, url, start, start + csize - 1)
        if status != 206:
            return None
        data = comp if method == 0 else zlib.decompress(comp, -15)
        return json.loads(data.decode("utf-8"))
    return None


def read_index_download(api: Api, url: str, folder: Path, name: str):
    """Fallback: the whole .mrpack into its own scratch folder; only the index entry is read."""
    folder.mkdir(parents=True, exist_ok=True)
    target = folder / name
    if not target.exists():
        status, data = api.request("GET", url, raw=True)
        target.write_bytes(data)
    with zipfile.ZipFile(target) as z:
        return json.loads(z.read("modrinth.index.json").decode("utf-8"))


def pack_index(api: Api, scratch: Path, version: dict):
    files = [f for f in version.get("files", []) if f["filename"].endswith(".mrpack")]
    if not files:
        return None
    f = next((x for x in files if x.get("primary")), files[0])
    cached = scratch / "indexes" / f"{f['hashes']['sha1']}.json"
    if cached.exists():
        return json.loads(cached.read_text("utf-8"))
    index = read_index_remote(api, f["url"], f["size"])
    if index is None:
        index = read_index_download(api, f["url"], scratch / "mrpacks" / f["hashes"]["sha1"], "pack.mrpack")
    cached.parent.mkdir(parents=True, exist_ok=True)
    cached.write_text(json.dumps(index), "utf-8")
    return index


# --- counting ----------------------------------------------------------------------------------------------------

CDN = re.compile(r"https://cdn\.modrinth\.com/data/([A-Za-z0-9]{8})/")


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--packs", type=int, default=20, help="packs per Minecraft version (default 20)")
    ap.add_argument("--scratch", default=".scratch", help="cache and download folder (default ./.scratch)")
    ap.add_argument("--out", default=str(Path(__file__).resolve().parent.parent / "data"), help="output folder")
    ap.add_argument("--table", type=int, default=120, help="rows in the Markdown table (default 120)")
    args = ap.parse_args(argv)
    scratch = Path(args.scratch).resolve()
    out = Path(args.out)
    api = Api(scratch)

    packs = []  # (mc, pack project, pack version, index)
    for mc, loaders in TARGETS.items():
        facets = [["project_type:modpack"], [f"versions:{mc}"], [f"categories:{l}" for l in loaders]]
        hits = api.get("/search", facets=facets, index="downloads", limit=min(100, args.packs))["hits"]
        for hit in hits[: args.packs]:
            versions = api.get(f"/project/{hit['project_id']}/version", game_versions=[mc], loaders=loaders)
            if not versions:
                continue
            v = versions[0]  # newest first
            try:
                index = pack_index(api, scratch, v)
            except Exception as e:  # a broken pack file is skipped, not fatal
                print(f"  {hit['slug']} {v['version_number']}: can't read the index ({e})", file=sys.stderr)
                continue
            if not index:
                continue
            loader = next((l for l in loaders if l in v.get("loaders", [])), (v.get("loaders") or ["?"])[0])
            packs.append({"mc": mc, "loader": loader, "slug": hit["slug"], "title": hit["title"], "project_id": hit["project_id"],
                          "downloads": hit["downloads"], "follows": hit["follows"], "version": v["version_number"],
                          "version_id": v["id"], "index": index})
            print(f"{mc:8} {loader:9} {hit['slug']} {v['version_number']} ({len(index.get('files', []))} files)")

    # every client-side mod file -> project id
    sha1_of = {}
    for p in packs:
        p["mods"] = []
        for f in p["index"].get("files", []):
            if not f["path"].startswith("mods/"):
                continue
            if (f.get("env") or {}).get("client") == "unsupported":
                continue
            sha1 = f.get("hashes", {}).get("sha1")
            p["mods"].append((sha1, f.get("downloads", [])))
            if sha1:
                sha1_of[sha1] = None
    hashes = list(sha1_of)
    for i in range(0, len(hashes), 500):
        found = api.post("/version_files", {"hashes": hashes[i:i + 500], "algorithm": "sha1"})
        for h, ver in found.items():
            sha1_of[h] = ver["project_id"]

    counts = {}  # project id -> {packs: set, per_mc: {mc: set}, loaders: set}
    unknown = 0
    for p in packs:
        seen = set()
        for sha1, urls in p["mods"]:
            pid = sha1_of.get(sha1)
            if pid is None:
                for u in urls:
                    m = CDN.match(u)
                    if m:
                        pid = m.group(1)
                        break
            if pid is None:
                unknown += 1
                continue
            if pid in seen:
                continue
            seen.add(pid)
            c = counts.setdefault(pid, {"packs": set(), "per_mc": {}, "loaders": set()})
            key = f"{p['slug']}@{p['mc']}"
            c["packs"].add(key)
            c["per_mc"].setdefault(p["mc"], set()).add(p["slug"])
            c["loaders"].add(p["loader"])

    ids = list(counts)
    projects = {}
    for i in range(0, len(ids), 100):
        for pr in api.get("/projects", ids=ids[i:i + 100]):
            projects[pr["id"]] = pr

    rows = []
    for pid, c in counts.items():
        pr = projects.get(pid, {})
        cats = sorted(set(pr.get("categories", [])) | set(pr.get("additional_categories", [])))
        client = pr.get("client_side", "unknown")
        reason = None
        if pr.get("project_type") != "mod":
            reason = f"type {pr.get('project_type')}"
        elif client == "unsupported":
            reason = "server-only"
        elif (cats and set(cats) - LOADER_CATEGORIES <= {"library"}) or pr.get("slug") in KNOWN_LIBRARIES:
            reason = "library"
        elif cats and set(cats) - LOADER_CATEGORIES <= WORLD_ONLY:
            reason = "worldgen only"
        rows.append({
            "project_id": pid, "slug": pr.get("slug"), "title": pr.get("title"),
            "packs": len(c["packs"]), "per_mc": {mc: len(s) for mc, s in sorted(c["per_mc"].items())},
            "loaders": sorted(c["loaders"]), "client_side": client, "server_side": pr.get("server_side"),
            "categories": cats, "downloads": pr.get("downloads"), "follows": pr.get("followers"),
            "client_relevant": reason is None, "excluded_because": reason,
        })
    rows.sort(key=lambda r: (-r["packs"], -(r["downloads"] or 0)))

    today = _dt.date.today().isoformat()
    out.mkdir(parents=True, exist_ok=True)
    doc = {
        "date": today, "source": "Modrinth API v2 (modpacks only; CurseForge packs are not counted)",
        "method": f"top {args.packs} modpacks by downloads per Minecraft version, newest pack version for that version; "
                  "client-side files under mods/ mapped to projects by SHA-1",
        "targets": TARGETS, "unmapped_files": unknown,
        "packs": [{k: p[k] for k in ("mc", "loader", "slug", "title", "version", "version_id", "downloads", "follows")}
                  | {"mods": len(p["mods"])} for p in packs],
        "mods": rows,
    }
    (out / "popular-mods.json").write_text(json.dumps(doc, indent=1, ensure_ascii=False) + "\n", "utf-8")

    mcs = list(TARGETS)
    lines = [f"# Popular client mods in Modrinth modpacks ({today})", "",
             f"Generated by `tools/popular_mods.py`: the top {args.packs} Modrinth modpacks by downloads for each of "
             f"{', '.join(mcs)} ({len(packs)} pack versions read), counting each client-side mod once per pack version. "
             "**CurseForge packs are not counted** (its API needs a key), so Forge-only mods that live mostly on "
             "CurseForge rank lower than they would there. Libraries, server-only and worldgen-only projects are left out "
             "of this table (they are in `popular-mods.json` with `excluded_because`).", "",
             "| # | Mod | Packs | " + " | ".join(mcs) + " | Loaders | Client | Categories |",
             "|---|---|---|" + "---|" * len(mcs) + "---|---|---|"]
    n = 0
    for r in rows:
        if not r["client_relevant"]:
            continue
        n += 1
        if n > args.table:
            break
        per = " | ".join(str(r["per_mc"].get(mc, "")) for mc in mcs)
        cats = ", ".join(c for c in r["categories"] if c not in LOADER_CATEGORIES)
        lines.append(f"| {n} | [{r['title']}](https://modrinth.com/mod/{r['slug']}) | {r['packs']} | {per} | {', '.join(r['loaders'])} | {r['client_side']} | {cats} |")
    lines += ["", "## Packs read", "", "| Minecraft | Loader | Pack | Version | Mods |", "|---|---|---|---|---|"]
    for p in packs:
        lines.append(f"| {p['mc']} | {p['loader']} | [{p['title']}](https://modrinth.com/modpack/{p['slug']}) | {p['version']} | {len(p['mods'])} |")
    (out / "popular-mods.md").write_text("\n".join(lines) + "\n", "utf-8")
    print(f"{len(packs)} pack versions, {len(rows)} projects ({sum(r['client_relevant'] for r in rows)} client-relevant), "
          f"{unknown} files not on Modrinth -> {out}")


if __name__ == "__main__":
    main()
