#!/usr/bin/env python3
# SPDX-License-Identifier: CC0-1.0
"""Write a DRAFT map from a real config file, for a person to review. Never a finished map.

    python tools/draft_map.py <game folder>/config/<file> --mod <modid> --mc 1.20.1 --loader forge --versions ">=6.0"
                              [--file config/<path as in the game folder>] [--out maps/<mc>/<part>/<modid>.json5]

What it does (rules from tools/validator/rules.json5, the same the validator enforces):
- refuses a file that holds gameplay/world settings by name (``-common``/``-server``, ``serverconfig/``,
  ``defaultconfigs/``) unless ``allowedFiles`` lists it; a file on ``gameplayFiles`` becomes a ``gameplay: true`` map;
- one option per true/false, whole number or decimal value (``bool``/``int``/``float``); text values, lists and
  tables of lists are left out with a comment (a fixed choice becomes an ``enum`` by hand, free text is never mapped);
- leaves out keys matching ``deniedKeyWords`` (URLs, commands, paths, servers, names...) with a comment;
- marks keys matching ``gameplayKeyWords`` ``gameplay: true`` with a CHECK comment;
- marks ids matching ``deviceOnly`` ``device: true`` and leaves out ``neverShared`` ones.

It never guesses ranges, labels or device-only choices beyond the rules: every option has a TODO for a person, who
checks each key in the mod's own settings screen (never inside the mod's jar: CONTRIBUTING.md). Formats: json, json5,
toml, properties (also ``key = value`` .cfg), options (``key:value`` .txt), ini, css (EMI's ``emi.css``: quoted
values are hotkeys, mapped by hand as ``type: "key", format: "emi"``). Python 3.9+, standard library only.
"""
from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
GAMEPLAY_FILE = re.compile(r"(?:.*/)?(?:serverconfig|defaultconfigs)/.*|.*[-_](?:common|server)\.[A-Za-z0-9]+")
FILE = re.compile(r"config/(?:[A-Za-z0-9_.-]+/)*[A-Za-z0-9_.-]+\.(json|json5|toml|properties|cfg|ini|txt|conf|css)")


# ------------------------------------------------------------------ a small JSON5 reader (rules.json5, json5 configs)

class J5:
    def __init__(self, text: str):
        self.s, self.i = text, 0

    def ws(self):
        s = self.s
        while self.i < len(s):
            c = s[self.i]
            if c in " \t\r\n﻿":
                self.i += 1
            elif s.startswith("//", self.i):
                j = s.find("\n", self.i)
                self.i = len(s) if j < 0 else j
            elif s.startswith("/*", self.i):
                j = s.find("*/", self.i + 2)
                self.i = len(s) if j < 0 else j + 2
            else:
                break

    def value(self):
        self.ws()
        c = self.s[self.i]
        if c == "{":
            self.i += 1
            out = {}
            while True:
                self.ws()
                if self.s[self.i] == "}":
                    self.i += 1
                    return out
                k = self.key()
                self.ws()
                assert self.s[self.i] == ":", f"':' expected at {self.i}"
                self.i += 1
                out[k] = self.value()
                self.ws()
                if self.s[self.i] == ",":
                    self.i += 1
        if c == "[":
            self.i += 1
            out = []
            while True:
                self.ws()
                if self.s[self.i] == "]":
                    self.i += 1
                    return out
                out.append(self.value())
                self.ws()
                if self.s[self.i] == ",":
                    self.i += 1
        if c in "\"'":
            return self.string()
        m = re.compile(r"[^,\]\}\s]+").match(self.s, self.i)
        word = m.group(0)
        self.i = m.end()
        if word in ("true", "false"):
            return word == "true"
        if word == "null":
            return None
        try:
            return int(word, 0) if re.fullmatch(r"[+-]?(0x[0-9a-fA-F]+|\d+)", word) else float(word)
        except ValueError:
            return word

    def key(self):
        if self.s[self.i] in "\"'":
            return self.string()
        m = re.compile(r"[A-Za-z0-9_$\-.]+").match(self.s, self.i)
        self.i = m.end()
        return m.group(0)

    def string(self):
        q = self.s[self.i]
        self.i += 1
        out = []
        while self.s[self.i] != q:
            c = self.s[self.i]
            if c == "\\":
                n = self.s[self.i + 1]
                if n == "u":
                    out.append(chr(int(self.s[self.i + 2:self.i + 6], 16)))
                    self.i += 6
                    continue
                out.append({"n": "\n", "t": "\t", "r": "\r", "b": "\b", "f": "\f"}.get(n, n))
                self.i += 2
                continue
            out.append(c)
            self.i += 1
        self.i += 1
        return "".join(out)


def json5(text: str):
    return J5(text).value()


# ------------------------------------------------------------------ config readers → [(path parts, value or SKIP reason)]

def walk_tree(tree, prefix=()):
    for k, v in tree.items():
        p = prefix + (str(k),)
        if isinstance(v, dict):
            yield from walk_tree(v, p)
        else:
            yield p, v


def toml_value(text: str):
    t = text.strip()
    if t in ("true", "false"):
        return t == "true"
    if t.startswith(("\"", "'")):
        return json5(t) if t[0] == "\"" else t[1:-1]
    if t.startswith(("[", "{")):
        return ("list",)
    if re.fullmatch(r"[+-]?\d[\d_]*", t):
        return int(t.replace("_", ""))
    if re.fullmatch(r"[+-]?(\d[\d_]*)?(\.\d[\d_]*)?([eE][+-]?\d+)?|[+-]?(inf|nan)", t):
        return float(t.replace("_", ""))
    return ("text",)


def split_toml_key(k: str):
    parts, cur, q = [], "", None
    for c in k.strip():
        if q:
            if c == q:
                q = None
            else:
                cur += c
        elif c in "\"'":
            q = c
        elif c == ".":
            parts.append(cur.strip())
            cur = ""
        else:
            cur += c
    parts.append(cur.strip())
    return parts


def read_toml(text: str):
    table, in_array_table, depth = [], False, 0
    for raw in text.splitlines():
        line = raw.strip()
        if depth:  # inside a multi-line array
            depth += line.count("[") - line.count("]")
            continue
        if not line or line.startswith("#"):
            continue
        if line.startswith("[["):
            in_array_table = True
            table = split_toml_key(line.strip("[] "))
            yield table, ("list",)
            continue
        if line.startswith("["):
            in_array_table = False
            table = split_toml_key(line.split("#")[0].strip()[1:-1])
            continue
        if in_array_table or "=" not in line:
            continue
        k, v = line.split("=", 1)
        v = v.strip()
        if v.startswith("[") and v.count("[") > v.count("]"):
            depth = v.count("[") - v.count("]")
        if not v.startswith(("\"", "'")):
            v = v.split("#")[0]
        yield table + split_toml_key(k), toml_value(v)


def text_value(t: str):
    t = t.strip()
    if t in ("true", "false"):
        return t == "true"
    if re.fullmatch(r"[+-]?\d+", t):
        return int(t)
    if re.fullmatch(r"[+-]?\d*\.\d+([eE][+-]?\d+)?", t):
        return float(t)
    return ("text",)


def read_flat(text: str, sep: str):
    for raw in text.splitlines():
        line = raw.strip()
        if not line or line[0] in "#!;" or sep not in line:
            continue
        k, v = line.split(sep, 1)
        yield [k.strip()], text_value(v)


def read_ini(text: str):
    section = ""
    for raw in text.splitlines():
        line = raw.strip()
        if not line or line[0] in "#;":
            continue
        if line.startswith("[") and line.endswith("]"):
            section = line[1:-1].strip()
            continue
        if "=" in line:
            k, v = line.split("=", 1)
            yield [(section + "." if section else "") + k.strip()], text_value(v)


def read_css(text: str):
    """EMI's emi.css: #section { key: value; } blocks, /* */ comments; keys are section.key. A quoted value is text."""
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    for m in re.finditer(r"#([A-Za-z0-9_.-]+)\s*\{([^{}]*)\}", text):
        for d in re.finditer(r"([A-Za-z0-9_.-]+)\s*:\s*(\"[^\"\n]*\"|[^;\n]*);", m.group(2)):
            v = d.group(2).strip()
            yield [m.group(1) + "." + d.group(1)], ("text",) if v.startswith("\"") or "," in v else text_value(v)


# ------------------------------------------------------------------ main

def globs(entries, field="id"):
    out = []
    for e in entries or []:
        g = e.get(field) if isinstance(e, dict) else e
        out.append(re.compile(".*".join(re.escape(p) for p in g.split("*"))))
    return out


def ids(entries, field="id"):
    return {e.get(field) if isinstance(e, dict) else e for e in entries or []}


def q(s: str) -> str:
    return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""


def main():
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("config", help="the real config file (copy it out of the instance first; this only reads it)")
    ap.add_argument("--mod", required=True, help="the mod's id (also the setting namespace)")
    ap.add_argument("--mc", required=True)
    ap.add_argument("--loader", required=True, choices=["fabric", "forge", "neoforge", "common"])
    ap.add_argument("--versions", required=True, help="the mod versions this layout fits, e.g. \">=6.0\"")
    ap.add_argument("--file", help="its path in the game folder (default: from 'config/' in the given path)")
    ap.add_argument("--type", choices=["json", "json5", "toml", "properties", "options", "ini", "css"])
    ap.add_argument("--out", help="write here instead of stdout (never overwrites)")
    a = ap.parse_args()

    src = Path(a.config)
    rel = a.file
    if not rel and "config/" in src.as_posix():
        rel = src.as_posix()[src.as_posix().rfind("config/"):]
    if not rel or not FILE.fullmatch(rel) or ".." in rel:
        sys.exit("give --file config/<path>: only files under config/ with a config extension can be mapped")
    rules = json5((REPO / "tools/validator/rules.json5").read_text(encoding="utf-8"))
    if GAMEPLAY_FILE.fullmatch(rel) and rel not in ids(rules.get("allowedFiles"), "file"):
        sys.exit(f"refused: {rel} holds gameplay or world settings (-common/-server, serverconfig/, defaultconfigs/);"
                 " maps are for player preferences only (CONTRIBUTING.md rule 0)")
    map_gameplay = any(p.fullmatch(rel) for p in globs(rules.get("gameplayFiles"), "file"))
    denied = re.compile("|".join(rules["deniedKeyWords"]), re.I)
    gameplay_words = re.compile("|".join(rules.get("gameplayKeyWords") or ["(?!x)x"]), re.I)
    allowed = ids(rules.get("allowedKeys"))
    device_only, never = globs(rules.get("deviceOnly")), globs(rules.get("neverShared"))

    ext = rel.rsplit(".", 1)[1]
    kind = a.type or {"json": "json", "json5": "json5", "toml": "toml", "properties": "properties", "cfg": "properties",
                      "txt": "options", "ini": "ini", "conf": "properties", "css": "css"}[ext]
    text = src.read_text(encoding="utf-8", errors="replace")
    if kind in ("json", "json5"):
        entries = list(walk_tree(json5(text)))
    elif kind == "toml":
        entries = list(read_toml(text))
    elif kind == "ini":
        entries = list(read_ini(text))
    elif kind == "css":
        entries = list(read_css(text))
    else:
        entries = list(read_flat(text, ":" if kind == "options" else "="))

    lines, mapped = [], 0
    for path, v in entries:
        key = ".".join(path)
        key_js = q(key) if not any("." in p for p in path) or kind in ("properties", "options", "ini", "css") else \
            "[" + ", ".join(q(p) for p in path) + "]"
        sid = a.mod + ":" + key
        if isinstance(v, list) or v == ("list",):
            lines.append(f"    // SKIPPED {key}: a list or table of lists (never mapped)")
            continue
        if isinstance(v, str) or v == ("text",) or v is None:
            lines.append(f"    // SKIPPED {key}: text value; a fixed choice can be an enum with its values by hand,"
                         " free text is never mapped")
            continue
        if sid not in allowed and denied.search(key):
            lines.append(f"    // SKIPPED {key}: the key looks like a URL, command, path, server, name or device (never map it)")
            continue
        if any(p.fullmatch(sid) for p in never):
            lines.append(f"    // SKIPPED {key}: never shared (neverShared in rules.json5)")
            continue
        t = "bool" if isinstance(v, bool) else "int" if isinstance(v, int) else "float"
        extra, notes = "", ["TODO check in the mod's settings screen"]
        if t != "bool":
            notes.append("add min/max")
        if not map_gameplay and gameplay_words.search(key):
            extra += ", gameplay: true"
            notes.insert(0, "CHECK looks like gameplay (never shared); drop the mark only if it is a player's preference")
        elif not map_gameplay and any(p.fullmatch(sid) for p in device_only):
            extra += ", device: true"
        lines.append(f"    {{ key: {key_js}, type: {q(t)}{extra} }},  // {'; '.join(notes)} (now {json_lit(v)})")
        mapped += 1

    out = [f"// DRAFT from tools/draft_map.py ({src.name}); review every line before a PR (CONTRIBUTING.md). CC0-1.0.",
           "{", "  format: 1,", f"  mod: {q(a.mod)},", f"  shareAs: {q(a.mod)},", f"  versions: {q(a.versions)},",
           f"  file: {q(rel)},", f"  type: {q(kind)},", "  hub: false,"]
    if map_gameplay:
        out.append("  gameplay: true,  // gameplayFiles in rules.json5: this file holds a modpack's balance")
    out += ["  options: ["] + lines + ["  ],", "}", ""]
    result = "\n".join(out)
    if a.out:
        dest = Path(a.out)
        if dest.exists():
            sys.exit(f"{dest} exists; not overwritten")
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_text(result, encoding="utf-8", newline="\n")
        print(f"{dest}: {mapped} option(s) drafted, {len(lines) - mapped} left out; now review it", file=sys.stderr)
    else:
        sys.stdout.write(result)
        print(f"{mapped} option(s) drafted, {len(lines) - mapped} left out; now review it", file=sys.stderr)


def json_lit(v):
    return "true" if v is True else "false" if v is False else repr(v)


if __name__ == "__main__":
    main()
