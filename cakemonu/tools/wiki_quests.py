"""Builds CakeMonu's built-in Monumenta quest list from monumenta.wiki.gg (CC BY-SA 4.0).

    python tools/wiki_quests.py [--cache DIR] [-v]

Reads every page that uses {{Quest}} (the wiki's quest infobox) through the MediaWiki API: name, region,
town, starting NPC and its coordinates, related POI, prerequisites, rewards (infobox), length, difficulty
and the short description ({{QuestStart}}), and the steps: each {{Compass|text|n|m}} line is what the
game's quest compass says (n of m = alternatives of one step), with the first bracketed coordinates
written after it (the NPC's "Coordinates: [x, y, z]" or a spoiler's "at [x, y, z]") as the step's place.

Shared with CakeMap's waypoint builder (../cakemap/tools/wiki_waypoints.py, imported, so both read the
wiki the same way): REGIONS (region name -> shard), MAIN_QUESTS (the Quest Flowchart's coloured quests:
"main", in the flowchart's order), quest_key, and the quest-giver waypoint id, so CakeMonu can track
CakeMap's own built-in waypoint ("wiki:quest/<npc>/<x>,<z>").

Writes core/src/main/resources/assets/cakemonu/quests/quests.json, sorted by quest id; every quest keeps
its page title and revision id. The file is CC BY-SA 4.0 (the wiki's content); the rest of CakeMonu is
GPL-3.0-or-later. Polite: one request at a time, a pause after each, a generic User-Agent.
--cache DIR keeps the API answers there (for working on the parser without asking the wiki again).
"""
import hashlib
import json
import os
import re
import sys
import time
import urllib.parse
import urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, "..", "..", "cakemap", "tools"))
import wiki_waypoints as ww  # noqa: E402  (REGIONS, MAIN_QUESTS, quest_key, COORD, unlink, field)

UA = "cake-tools/1.0"
API = "https://monumenta.wiki.gg/api.php"
WIKI = "https://monumenta.wiki.gg/wiki/"
OUT = os.path.join(HERE, "..", "core", "src", "main", "resources", "assets", "cakemonu", "quests", "quests.json")
PAUSE = 1.0
BRACKETED = re.compile(r"[\[(]\s*(-?\d{1,5})\s*[, ]\s*(-?\d{1,3})\s*[, ]\s*(-?\d{1,5})\s*[\])]")
CACHE = None
VERBOSE = "-v" in sys.argv


def get(params):
    q = urllib.parse.urlencode({**params, "format": "json"})
    if CACHE:
        f = os.path.join(CACHE, hashlib.sha1(q.encode()).hexdigest() + ".json")
        if os.path.exists(f):
            with open(f, encoding="utf-8") as h:
                return json.load(h)
    req = urllib.request.Request(API + "?" + q, headers={"User-Agent": UA})
    with urllib.request.urlopen(req, timeout=60) as r:
        data = json.load(r)
    time.sleep(PAUSE)
    if CACHE:
        with open(f, "w", encoding="utf-8") as h:
            json.dump(data, h)
    return data


def embedded(template):
    titles, cont = [], {}
    while True:
        d = get({"action": "query", "list": "embeddedin", "eititle": template, "eilimit": "500", **cont})
        titles += [p["title"] for p in d["query"]["embeddedin"] if p["ns"] == 0]
        if "continue" not in d:
            return sorted(titles)
        cont = d["continue"]


def pages(titles):
    """{title: (wikitext, revid)} for these titles (40 per request)."""
    out = {}
    for i in range(0, len(titles), 40):
        batch = titles[i:i + 40]
        cont = {}
        while True:
            d = get({"action": "query", "prop": "revisions", "rvprop": "content|ids", "rvslots": "main",
                     "titles": "|".join(batch), **cont})
            for p in d["query"]["pages"].values():
                try:
                    rev = p["revisions"][0]
                    out[p["title"]] = (rev["slots"]["main"]["*"], rev["revid"])
                except (KeyError, IndexError):
                    pass
            if "continue" not in d:
                break
            cont = d["continue"]
    return out


def redirects(titles):
    """{asked title: page it redirects to} for the titles that are redirects."""
    out = {}
    titles = sorted(set(titles))
    for i in range(0, len(titles), 40):
        d = get({"action": "query", "redirects": "1", "titles": "|".join(titles[i:i + 40])})
        norm = {n["from"]: n["to"] for n in d["query"].get("normalized", [])}
        red = {r["from"]: r["to"] for r in d["query"].get("redirects", [])}
        for t in titles[i:i + 40]:
            k = norm.get(t, t)
            if k in red:
                out[t] = red[k]
    return out


# ---- wikitext ----

def templates(text, name):
    """Every {{name|...}} in text (balanced braces): (start, end, [positional and name=value parts])."""
    out = []
    for m in re.finditer(r"\{\{\s*" + re.escape(name) + r"\s*(?=[|}])", text, re.I):
        depth, i = 0, m.start()
        while i < len(text):
            if text.startswith("{{", i):
                depth += 1
                i += 2
            elif text.startswith("}}", i):
                depth -= 1
                i += 2
                if depth == 0:
                    break
            else:
                i += 1
        body = text[m.end():i - 2]
        out.append((m.start(), i, split_params(body)))
    return out


def split_params(body):
    """'|a|b=c' -> ['a', 'b=c'], ignoring | inside {{ }} and [[ ]]."""
    parts, depth, cur = [], 0, ""
    i = 0
    while i < len(body):
        two = body[i:i + 2]
        if two in ("{{", "[["):
            depth += 1
            cur += two
            i += 2
            continue
        if two in ("}}", "]]"):
            depth -= 1
            cur += two
            i += 2
            continue
        c = body[i]
        if c == "|" and depth == 0:
            parts.append(cur)
            cur = ""
        else:
            cur += c
        i += 1
    parts.append(cur)
    return parts[1:] if parts and parts[0].strip() == "" else parts


def named(params):
    out = {}
    for p in params:
        if "=" in p and re.match(r"\s*[\w ]+\s*=", p):
            k, v = p.split("=", 1)
            out[k.strip().lower()] = v.strip()
    return out


def positional(params):
    return [p for p in params if not ("=" in p and re.match(r"\s*[\w ]+\s*=", p))]


CURRENCY = {}


def load_currencies():
    """Template:$'s switch: alias -> the currency's full name (its link), so {{$|24|cxp}} reads "24 Concentrated Experience"."""
    t = get({"action": "parse", "page": "Template:$", "prop": "wikitext"})["parse"]["wikitext"]["*"]
    for m in re.finditer(r"(?m)^\|\s*([^=\n]+?)\s*=\s*(.+)$", t):
        aliases = [a.strip().lower() for a in m.group(1).split("|")]
        body = m.group(2)
        link = re.search(r"link=([^|\]]+)", body)
        first = re.search(r"\[\[(?!File:)([^|\]]+)", body)
        label = link.group(1) if link else first.group(1) if first else None
        if label:
            for a in aliases:
                CURRENCY.setdefault(a, label.strip())


def currency(params):
    pos = [p.strip() for p in positional(params)]
    if len(pos) >= 2:
        return pos[0] + " " + CURRENCY.get(pos[1].lower(), pos[1])
    if pos:
        return CURRENCY.get(pos[0].lower(), pos[0])
    return ""


def expand(text):
    """Replaces the templates quest pages use with their text, innermost first."""
    for _ in range(10):
        m = None
        for m in re.finditer(r"\{\{([^{}]*)\}\}", text):
            break
        if m is None:
            return text
        params = split_params("|" + m.group(1))
        name = params[0].strip().lower() if params else ""
        args = params[1:]
        pos = positional(args)
        if name in ("color", "colour"):
            rep = pos[1] if len(pos) > 1 else ""
        elif name == "$":
            rep = currency(args)
        elif name in ("questadvance", "!", "clear", "-"):
            rep = ""
        elif name.startswith("#") or name.startswith("uc:") or name.startswith("lc:"):
            rep = ""
        elif pos:
            rep = pos[-1] if name in ("tooltip", "abbr") else pos[0]
        else:
            rep = ""
        text = text[:m.start()] + rep + text[m.end():]
    return re.sub(r"\{\{[^{}]*\}\}", "", text)


def plain(text):
    """Wikitext -> one line of plain text."""
    t = re.sub(r"<!--.*?-->", "", text, flags=re.S)
    t = re.sub(r"<ref[^>]*/>", "", t)
    t = re.sub(r"<ref[^>]*>.*?</ref>", "", t, flags=re.S)
    t = expand(t)
    t = re.sub(r"\[\[(?:File|Image):[^\]]*\]\]", "", t, flags=re.I)
    t = re.sub(r"\[\[(?:[^|\]]*\|)?([^\]]*)\]\]", r"\1", t)
    t = re.sub(r"\[https?://\S+\s+([^\]]+)\]", r"\1", t)
    t = re.sub(r"\[https?://\S+\]", "", t)
    t = re.sub(r"<br\s*/?>", " ", t, flags=re.I)
    t = re.sub(r"<[^>]+>", "", t)
    t = t.replace("'''", "").replace("''", "")
    t = t.replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", '"')
    return re.sub(r"\s+", " ", t).strip()


def links(text):
    return [m.group(1).strip() for m in re.finditer(r"\[\[([^|\]#]+)(?:#[^|\]]*)?(?:\|[^\]]*)?\]\]", text)
            if not re.match(r"(File|Image|Category):", m.group(1), re.I)]


def lines(text):
    """A field's list: '* a' bullets, else <br>/newline-separated parts."""
    t = re.sub(r"<br\s*/?>", "\n", text, flags=re.I)
    items = [plain(re.sub(r"^\s*[*#:]+\s*", "", ln)) for ln in t.split("\n")]
    return [i for i in items if i]


def slug(title):
    s = re.sub(r"\(quest\)", "", title.lower())
    s = re.sub(r"[^a-z0-9]+", "-", s).strip("-")
    return s or "quest"


# ---- one quest page ----

def parse(title, text, revid):
    boxes = templates(text, "Quest")
    if not boxes:
        return None
    _, box_end, box_params = boxes[0]
    box = named(box_params)
    # CakeMap's quest-giver waypoint id, computed exactly as wiki_waypoints does
    m = re.search(r"\{\{\s*Quest\b(.*?)\}\}\s*\n", text, re.S)
    ww_box = m.group(1) if m else ""
    npc_ww = ww.unlink(ww.field(ww_box, "starting_npc_name"))
    c_ww = ww.COORD.search(ww.field(ww_box, "starting_npc_coordinates"))

    region = plain(box.get("region", ""))
    dim = ww.REGIONS.get(region)
    name = plain(box.get("title1", "")) or re.sub(r"\s*\(Quest\)$", "", title)
    q = {
        "id": slug(title),
        "name": name,
        "page": title,
        "revid": revid,
        "region": region,
    }
    if dim:
        q["dimension"] = dim
    town = plain(box.get("town", ""))
    if town:
        q["town"] = town
    giver_name = plain(box.get("starting_npc_name", ""))
    coords = ww.COORD.search(box.get("starting_npc_coordinates", ""))
    if giver_name or coords:
        giver = {"name": giver_name}
        if coords:
            giver.update({"x": int(coords[1]), "y": int(coords[2]), "z": int(coords[3])})
        if dim and npc_ww and c_ww:
            giver["cakemap"] = "wiki:quest/" + npc_ww + "/" + c_ww[1] + "," + c_ww[3]
        q["giver"] = giver
    poi = plain(box.get("related_poi", ""))
    if poi:
        q["relatedPoi"] = poi
    req = box.get("prerequisites", "")
    q["_prereqLinks"] = links(req)
    req_text = "; ".join(lines(req))
    if req_text and req_text.lower() not in ("none", "n/a", "-", "no"):
        q["requirements"] = req_text
    rewards = lines(box.get("rewards", ""))
    if rewards:
        q["rewards"] = rewards
    if box.get("spec", "").strip("| \n"):
        q["spec"] = True

    start = templates(text, "QuestStart")
    if start:
        pos = [plain(p) for p in positional(start[0][2])]
        if len(pos) > 1 and pos[1]:
            q["length"] = pos[1]
        if len(pos) > 2 and pos[2]:
            q["difficulty"] = pos[2]
        if len(pos) > 3 and pos[3]:
            q["description"] = pos[3]

    # steps: the compass lines in order; "n/m" lines with the same m are one step's alternatives
    compasses = [t for t in templates(text, "Compass") if t[0] > box_end]
    steps = []
    for i, (s, e, params) in enumerate(compasses):
        pos = positional(params)
        line = plain(pos[0]) if pos else ""
        if not line:
            continue
        n = int(pos[1]) if len(pos) > 1 and pos[1].strip().isdigit() else 0
        total = int(pos[2]) if len(pos) > 2 and pos[2].strip().isdigit() else 0
        after = text[e:compasses[i + 1][0] if i + 1 < len(compasses) else len(text)]
        place = None
        # the compass line's own coordinates ("Enter the portal [68 66 -3033]"), else the first ones after it
        c = BRACKETED.search(pos[0]) or BRACKETED.search(after)
        if c:
            place = {"x": int(c[1]), "y": int(c[2]), "z": int(c[3])}
            # a dialogue table's header "!Name<div …>Coordinates: [x, y, z]</div>" names the NPC
            row = c.string[c.string.rfind("\n", 0, c.start()) + 1:c.start()]
            head = re.match(r"\s*!\s*([^<!|\n]+?)\s*<div[^>]*>\s*Coordinates", row)
            if head:
                place["name"] = plain(head.group(1))
        if steps and n > 1 and total > 1 and steps[-1].get("_total") == total:
            steps[-1].setdefault("alternatives", []).append(line)
            if "place" not in steps[-1] and place:
                steps[-1]["place"] = place
            continue
        step = {"text": line, "_total": total}
        if place:
            step["place"] = place
        steps.append(step)
    for st in steps:
        st.pop("_total", None)
    if steps:
        q["steps"] = steps
    return q


def main():
    global CACHE
    args = sys.argv[1:]
    if "--cache" in args:
        CACHE = args[args.index("--cache") + 1]
        os.makedirs(CACHE, exist_ok=True)
    load_currencies()
    titles = embedded("Template:Quest")
    texts = pages(titles)
    quests = []
    for title in titles:
        if title not in texts:
            print("no text:", title)
            continue
        q = parse(title, *texts[title])
        if q:
            quests.append(q)

    # ids unique
    seen = {}
    for q in quests:
        base, n = q["id"], 2
        while q["id"] in seen:
            q["id"] = base + "-" + str(n)
            n += 1
        seen[q["id"]] = q

    # prerequisites: links to other quest pages (directly, by a loose name, or through a redirect)
    by_title = {q["page"]: q["id"] for q in quests}
    by_key = {}
    for q in quests:
        for k in (ww.quest_key(q["page"]), ww.quest_key(q["name"])):
            by_key.setdefault(k, q["id"])
    unknown = sorted({t for q in quests for t in q["_prereqLinks"] if t not in by_title and ww.quest_key(t) not in by_key})
    red = redirects(unknown) if unknown else {}
    not_quests = set()
    for q in quests:
        pre = []
        for t in q.pop("_prereqLinks"):
            t2 = red.get(t, t)
            pid = by_title.get(t) or by_title.get(t2) or by_key.get(ww.quest_key(t)) or by_key.get(ww.quest_key(t2))
            if pid and pid != q["id"] and pid not in pre:
                pre.append(pid)
            elif not pid:
                not_quests.add(t)
        if pre:
            q["prerequisites"] = pre

    # main chain: the flowchart's order; specialization trials are main without a place in it
    order = {}
    for i, name in enumerate(ww.MAIN_QUESTS):
        order.setdefault(ww.quest_key(name), i)
    matched = set()
    for q in quests:
        k = [ww.quest_key(q["name"]), ww.quest_key(q["page"])]
        idx = [order[x] for x in k if x in order]
        if idx:
            q["main"] = True
            q["mainOrder"] = min(idx)
            matched.update(x for x in k if x in order)
        elif q.get("spec"):
            q["main"] = True

    quests.sort(key=lambda q: q["id"])
    keyed = []
    for q in quests:
        ordered = {k: q[k] for k in ("id", "name", "page", "revid", "region", "dimension", "town", "giver", "relatedPoi",
                                     "prerequisites", "requirements", "length", "difficulty", "description", "main",
                                     "mainOrder", "spec", "steps", "rewards") if k in q}
        keyed.append(ordered)
    result = {
        "_source": "monumenta.wiki.gg, CC BY-SA 4.0 (https://creativecommons.org/licenses/by-sa/4.0/): the pages "
                   "using the Quest infobox, each at the revision given as \"revid\". Built by tools/wiki_quests.py on "
                   + time.strftime("%Y-%m-%d") + ".",
        "_license": "CC BY-SA 4.0: this file only; the rest of CakeMonu is GPL-3.0-or-later.",
        "format": 1,
        "wiki": WIKI,
        "read": time.strftime("%Y-%m-%d"),
        "regions": [{"name": n, "dimension": d} for n, d in ww.REGIONS.items()],
        "quests": keyed,
    }
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w", encoding="utf-8", newline="\n") as f:
        json.dump(result, f, ensure_ascii=False, indent="\t")
        f.write("\n")
    regions = {}
    for q in keyed:
        regions[q["region"]] = regions.get(q["region"], 0) + 1
    print("written", os.path.normpath(OUT), len(keyed), "quests;", "regions", regions,
          "; main", sum(1 for q in keyed if q.get("main")), "; with giver coordinates",
          sum(1 for q in keyed if "x" in q.get("giver", {})), "; steps", sum(len(q.get("steps", [])) for q in keyed))
    if VERBOSE:
        print("main quests with no quest page:", [n for n in ww.MAIN_QUESTS if ww.quest_key(n) not in matched])
        print("prerequisite links that aren't quests:", sorted(not_quests))


if __name__ == "__main__":
    main()
