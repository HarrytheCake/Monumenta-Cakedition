#!/usr/bin/env python3
# SPDX-License-Identifier: CC0-1.0
"""Which Minecraft versions and loaders do modpacks use? For choosing CakeConfighub's next targets.

Per (Minecraft release, loader) on Modrinth (public API, no key):
- ``packs``: modpacks listing that version + loader; ``active``: of those, updated in the last ``--active-days`` days;
- ``top100_downloads``: summed downloads of the 100 most-downloaded of them (where players actually are).
Plus the **trending** tally: the ``--trending`` most-downloaded modpacks among those updated in the last
``--active-days`` days, counted per version + loader they list.

The same on CurseForge when the environment variable ``CURSEFORGE_API_KEY`` is set (the author's own key; read from
the environment only, never printed or written, sent only to api.curseforge.com): ``packs`` = search total for the
version + loader, ``top50_downloads`` from the 50 most-downloaded, trending = CurseForge's own "Popularity" sort.

A pack that lists several versions counts for each. Writes ``data/version-survey.json`` and ``data/version-survey.md``.
Requests carry only the User-Agent ``cakeconfighub-maps-tools``. Python 3.9+, standard library only.

    python tools/version_survey.py [--min 1.7.10] [--active-days 180] [--trending 300]
"""
from __future__ import annotations

import argparse
import datetime as dt
import json
import os
import time
import urllib.parse
import urllib.request
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
UA = {"User-Agent": "cakeconfighub-maps-tools"}
MR = "https://api.modrinth.com/v2"
CF = "https://api.curseforge.com/v1"
MR_LOADERS = ["fabric", "forge", "neoforge", "quilt"]
CF_LOADERS = {"forge": 1, "fabric": 4, "quilt": 5, "neoforge": 6}
CF_LOADER_NAMES = {v: k for k, v in CF_LOADERS.items()}
TARGETS = {("1.20.1", "fabric"), ("1.20.1", "forge"), ("1.20.4", "fabric"), ("1.20.4", "neoforge"),
           ("1.21.1", "fabric"), ("1.21.1", "neoforge"), ("1.21.11", "fabric"), ("26.1.2", "fabric"),
           ("26.1.2", "neoforge")}


def get(url, headers=None, tries=4):
    for i in range(tries):
        try:
            req = urllib.request.Request(url, headers={**UA, **(headers or {})})
            with urllib.request.urlopen(req, timeout=60) as r:
                return json.load(r)
        except urllib.error.HTTPError as e:
            if e.code == 429 or e.code >= 500:
                time.sleep(5 * (i + 1))
                continue
            raise
        except urllib.error.URLError:
            time.sleep(5 * (i + 1))
    raise RuntimeError("giving up on " + url.split("?")[0])


def vkey(v):
    return tuple(int(x) if x.isdigit() else 0 for x in v.split("."))


# ------------------------------------------------------------------ Modrinth

def mr_search(facets, index="downloads", limit=100, offset=0):
    q = urllib.parse.urlencode({"facets": json.dumps(facets), "index": index, "limit": limit, "offset": offset})
    time.sleep(0.25)
    return get(f"{MR}/search?{q}")


def modrinth(versions, since, trending_n):
    rows = []
    for v in versions:
        for loader in MR_LOADERS:
            base = [["project_type:modpack"], [f"versions:{v}"], [f"categories:{loader}"]]
            top = mr_search(base)
            if top["total_hits"] == 0:
                continue
            active = mr_search(base + [[f"date_modified>{since}"]], limit=1)["total_hits"]
            rows.append({"mc": v, "loader": loader, "packs": top["total_hits"], "active": active,
                         "top100_downloads": sum(h["downloads"] for h in top["hits"])})
        print(f"modrinth {v}: done", flush=True)
    tally, seen = {}, 0
    offset = 0
    while seen < trending_n:
        page = mr_search([["project_type:modpack"], [f"date_modified>{since}"]], limit=100, offset=offset)
        if not page["hits"]:
            break
        for h in page["hits"][:trending_n - seen]:
            loaders = [c for c in h["categories"] if c in MR_LOADERS]
            pairs = [(v, loader) for v in h["versions"] for loader in loaders]
            for pair in pairs:
                n, w = tally.get(pair, (0, 0.0))
                tally[pair] = (n + 1, w + 1 / len(pairs))
            seen += 1
        offset += 100
    return rows, tally


# ------------------------------------------------------------------ CurseForge

def cf_get(path, params, key):
    time.sleep(0.25)
    return get(f"{CF}{path}?{urllib.parse.urlencode(params)}", {"x-api-key": key, "Accept": "application/json"})


def curseforge(versions, trending_n, key):
    rows = []
    for v in versions:
        for loader, lt in CF_LOADERS.items():
            r = cf_get("/mods/search", {"gameId": 432, "classId": 4471, "gameVersion": v, "modLoaderType": lt,
                                         "sortField": 6, "sortOrder": "desc", "pageSize": 50}, key)
            total = r["pagination"]["totalCount"]
            if total == 0:
                continue
            rows.append({"mc": v, "loader": loader, "packs": total,
                         "top50_downloads": int(sum(m["downloadCount"] for m in r["data"]))})
        print(f"curseforge {v}: done", flush=True)
    tally, idx = {}, 0
    while idx < trending_n:
        r = cf_get("/mods/search", {"gameId": 432, "classId": 4471, "sortField": 2, "sortOrder": "desc",
                                     "pageSize": 50, "index": idx}, key)
        if not r["data"]:
            break
        for m in r["data"][:trending_n - idx]:
            pairs = {(f["gameVersion"], CF_LOADER_NAMES.get(f.get("modLoader"))) for f in m.get("latestFilesIndexes", [])}
            pairs = [p for p in pairs if p[1]]
            for pair in pairs:
                n, w = tally.get(pair, (0, 0.0))
                tally[pair] = (n + 1, w + 1 / len(pairs))
        idx += 50
    return rows, tally


# ------------------------------------------------------------------ report

def table(rows, tally, dl_field, title, note):
    out = [f"## {title}", "", note, "",
           f"| # | Version | Loader | Trending (share) | Trending (packs) | Packs | {'Active' if rows and 'active' in rows[0] else ''} | Top downloads | Target |",
           "|---|---|---|---|---|---|---|---|---|"]
    for r in rows:
        r["trending"], r["trending_share"] = tally.get((r["mc"], r["loader"]), (0, 0.0))
    ranked = sorted(rows, key=lambda r: (r["trending_share"], r[dl_field]), reverse=True)
    for i, r in enumerate(ranked[:40], 1):
        out.append(f"| {i} | {r['mc']} | {r['loader']} | {r['trending_share']:.1f} | {r['trending']} | {r['packs']} | {r.get('active', '')} | "
                   f"{r[dl_field]:,} | {'✅' if (r['mc'], r['loader']) in TARGETS else ''} |")
    return out + [""]


def main():
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--min", default="1.7.10", help="oldest Minecraft release to count")
    ap.add_argument("--active-days", type=int, default=180)
    ap.add_argument("--trending", type=int, default=300)
    a = ap.parse_args()
    now = dt.datetime.now(dt.timezone.utc)
    since = (now - dt.timedelta(days=a.active_days)).strftime("%Y-%m-%dT%H:%M:%SZ")
    versions = [x["version"] for x in get(f"{MR}/tag/game_version")
                if x["version_type"] == "release" and vkey(x["version"]) >= vkey(a.min)]

    result = {"date": now.strftime("%Y-%m-%d"), "active_days": a.active_days, "trending": a.trending}
    mr_rows, mr_tally = modrinth(versions, since, a.trending)
    result["modrinth"] = {"rows": mr_rows, "trending": [[v, l, n, round(w, 2)] for (v, l), (n, w) in sorted(mr_tally.items())]}
    md = [f"# Modpacks per Minecraft version and loader ({result['date']})", "",
          "Generated by `tools/version_survey.py`, for choosing CakeConfighub's targets. **Trending** = how many of the "
          f"{a.trending} most-downloaded modpacks updated in the last {a.active_days} days (Modrinth) / CurseForge's "
          f"{a.trending} most popular modpacks list this version + loader. **Share** splits each of those packs into one vote "
          "over all the versions + loaders it lists (a pack for 12 versions gives each 1/12), so multi-version packs "
          "don't flood the ranking; the table is sorted by it. ✅ = CakeConfighub builds for it.", ""]
    md += table(mr_rows, mr_tally, "top100_downloads", "Modrinth",
                f"Packs = modpacks listing the version + loader; Active = of those, updated in the last {a.active_days} "
                "days; Top downloads = the 100 most-downloaded of them, summed.")
    key = os.environ.get("CURSEFORGE_API_KEY", "").strip()
    if key:
        cf_rows, cf_tally = curseforge(versions, a.trending, key)
        result["curseforge"] = {"rows": cf_rows, "trending": [[v, l, n, round(w, 2)] for (v, l), (n, w) in sorted(cf_tally.items())]}
        md += table(cf_rows, cf_tally, "top50_downloads", "CurseForge",
                    "Packs = search total for the version + loader; Top downloads = the 50 most-downloaded of them, summed.")
    else:
        md += ["## CurseForge", "", "Not counted: no `CURSEFORGE_API_KEY` in the environment.", ""]
    (REPO / "data").mkdir(exist_ok=True)
    (REPO / "data/version-survey.json").write_text(json.dumps(result, indent=1), encoding="utf-8")
    (REPO / "data/version-survey.md").write_text("\n".join(md), encoding="utf-8", newline="\n")
    print("wrote data/version-survey.json and data/version-survey.md")


if __name__ == "__main__":
    main()
