"""Where a thread's CPU time went, from a spark profile saved with --save-to-file (read locally, never uploaded).

    python tools/bench/sparkprofile.py <file.sparkprofile> [--thread "Render thread"] [--top 15] [--json]
                                       [--by-class] [--keep-libraries] [--mappings <yarn mappings.jar|.tiny>] [--raw-names]

Self time (time in a method itself, not in what it calls) is credited to the mod of the deepest frame on its stack
that spark attributes to a mod (its class or method sources); time with no mod frame above it is "minecraft/java".
The format is spark's SamplerData protobuf; the field numbers come from spark 1.10's generated classes.

Names: a Fabric game runs with intermediary names (net.minecraft.class_918.method_1710). They are shown with Yarn's
names when a Yarn v2 mappings file is found (--mappings, else the newest 1.20.4 Yarn in Gradle's Loom or module cache);
--raw-names keeps them as they are.

--by-class: self time per class instead of per method. Library frames (java.*, LWJGL, fastutil, JOML, Guava, …) have
their self time charged to the nearest caller that isn't a library, so "GL32C.nglMultiDrawElementsBaseVertex" shows up
as the game or mod class that drew; --keep-libraries turns that off. The method list is charged the same way with
--by-class.
"""
import glob
import os
import zipfile
import argparse
import json
import struct
import sys

LIBRARIES = ("java.", "javax.", "jdk.", "sun.", "com.sun.", "org.lwjgl.", "it.unimi.dsi.fastutil.", "com.google.",
             "org.joml.", "org.apache.", "io.netty.", "kotlin.", "com.mojang.datafixers.", "com.mojang.serialization.",
             "org.slf4j.", "ca.weblite.", "oshi.", "com.sun.jna.")


def is_library(cls):
    return cls.startswith(LIBRARIES)


def find_mappings(mc="1.20.4"):
    """The newest Yarn v2 mappings for this Minecraft version in Gradle's caches, or None."""
    home = os.path.expanduser("~/.gradle/caches")
    found = glob.glob(os.path.join(home, "fabric-loom", mc, f"net.fabricmc.yarn.*{mc}+build.*-v2", "mappings.jar"))
    found += glob.glob(os.path.join(home, "modules-2", "files-2.1", "net.fabricmc", "yarn", f"{mc}+build.*", "*",
                                    f"yarn-{mc}+build.*-v2.jar"))

    def build(path):
        tail = path.split("+build.", 1)[1]
        digits = "".join(ch for ch in tail.split("-")[0].split("/")[0].split("\\")[0] if ch.isdigit())
        return int(digits or 0)
    return max(found, key=build) if found else None


def load_mappings(path):
    """intermediary → Yarn names: ({class: name}, {method: name}) from a tiny v2 file or a jar holding one."""
    if path.endswith(".jar"):
        with zipfile.ZipFile(path) as z:
            text = z.read("mappings/mappings.tiny").decode("utf-8")
    else:
        text = open(path, encoding="utf-8").read()
    lines = text.splitlines()
    head = lines[0].split("\t")
    if head[:2] != ["tiny", "2"]:
        raise ValueError(f"{path}: not a tiny v2 file")
    spaces = head[3:]
    src, dst = spaces.index("intermediary"), spaces.index("named")
    classes, methods = {}, {}
    for line in lines[1:]:
        cols = line.split("\t")
        if cols[0] == "c":
            classes[cols[1 + src].replace("/", ".")] = cols[1 + dst].replace("/", ".")
        elif len(cols) > 2 and cols[0] == "" and cols[1] == "m":
            # \tm\t<desc>\t<names…>; intermediary method names are unique across classes
            methods[cols[3 + src]] = cols[3 + dst]
    return classes, methods


def renamer(mappings):
    if not mappings:
        return lambda cls, method: (cls, method)
    classes, methods = mappings

    def rename(cls, method):
        outer, _, inner = cls.partition("$")
        name = classes.get(cls) or (classes.get(outer, outer) + ("$" + inner if inner else ""))
        return name, methods.get(method, method)
    return rename


def fields(buf):
    """(field number, wire type, value) for each field of one protobuf message."""
    i, n = 0, len(buf)
    while i < n:
        key, i = varint(buf, i)
        num, wire = key >> 3, key & 7
        if wire == 0:
            value, i = varint(buf, i)
        elif wire == 1:
            value, i = buf[i:i + 8], i + 8
        elif wire == 2:
            size, i = varint(buf, i)
            value, i = buf[i:i + size], i + size
        elif wire == 5:
            value, i = buf[i:i + 4], i + 4
        else:
            raise ValueError(f"unsupported wire type {wire}")
        yield num, wire, value


def varint(buf, i):
    shift = result = 0
    while True:
        b = buf[i]
        i += 1
        result |= (b & 0x7F) << shift
        if b < 0x80:
            return result, i
        shift += 7


def doubles(wire, value):
    if wire == 1:
        return [struct.unpack("<d", value)[0]]
    return list(struct.unpack(f"<{len(value) // 8}d", value))


def ints(wire, value):
    if wire == 0:
        return [value]
    out, i = [], 0
    while i < len(value):
        v, i = varint(value, i)
        out.append(v)
    return out


def string_map(value):
    key = val = ""
    for num, _, v in fields(value):
        if num == 1:
            key = v.decode("utf-8", "replace")
        elif num == 2:
            val = v.decode("utf-8", "replace")
    return key, val


def node(buf):
    n = {"class": "", "method": "", "desc": "", "times": [], "refs": []}
    for num, wire, v in fields(buf):
        if num == 3:
            n["class"] = v.decode("utf-8", "replace")
        elif num == 4:
            n["method"] = v.decode("utf-8", "replace")
        elif num == 7:
            n["desc"] = v.decode("utf-8", "replace")
        elif num == 8:
            n["times"] += doubles(wire, v)
        elif num == 9:
            n["refs"] += ints(wire, v)
    n["time"] = sum(n["times"])
    return n


def read(path):
    data = open(path, "rb").read()
    threads, class_sources, method_sources = [], {}, {}
    for num, _, v in fields(data):
        if num == 2:
            t = {"name": "", "nodes": [], "roots": [], "times": []}
            for tn, tw, tv in fields(v):
                if tn == 1:
                    t["name"] = tv.decode("utf-8", "replace")
                elif tn == 3:
                    t["nodes"].append(node(tv))
                elif tn == 4:
                    t["times"] += doubles(tw, tv)
                elif tn == 5:
                    t["roots"] += ints(tw, tv)
            threads.append(t)
        elif num == 3:
            k, val = string_map(v)
            class_sources[k] = val
        elif num == 4:
            k, val = string_map(v)
            method_sources[k] = val
    return threads, class_sources, method_sources


def breakdown(thread, class_sources, method_sources, rename=None, charge_libraries=False):
    """Self time by mod, by method and by class. With charge_libraries, a library frame's self time goes to its
    nearest non-library caller (for the method and class lists; the mod list is the same either way)."""
    rename = rename or (lambda c, m: (c, m))
    nodes, total = thread["nodes"], sum(thread["times"]) or sum(thread["nodes"][r]["time"] for r in thread["roots"])
    by_mod, by_method, by_class = {}, {}, {}

    def source(n):
        return (method_sources.get(f"{n['class']};{n['method']};{n['desc']}")
                or method_sources.get(f"{n['class']};{n['method']}")
                or class_sources.get(n["class"]))

    stack = [(r, None, None) for r in thread["roots"]]
    while stack:
        idx, inherited, owner = stack.pop()
        n = nodes[idx]
        mod = source(n) or inherited
        here = n if not (charge_libraries and is_library(n["class"])) or owner is None else owner
        if not is_library(n["class"]):
            owner = n
        child_time = sum(nodes[c]["time"] for c in n["refs"])
        self_time = max(0.0, n["time"] - child_time)
        if self_time:
            key = mod or "minecraft/java"
            by_mod[key] = by_mod.get(key, 0) + self_time
            cls, method = rename(here["class"], here["method"])
            m = f"{cls}.{method}"
            by_method[m] = by_method.get(m, 0) + self_time
            by_class[cls] = by_class.get(cls, 0) + self_time
        stack.extend((c, mod, owner) for c in n["refs"])
    return total, by_mod, by_method, by_class


def main():
    p = argparse.ArgumentParser()
    p.add_argument("file")
    p.add_argument("--thread", default="Render thread")
    p.add_argument("--top", type=int, default=15)
    p.add_argument("--json", action="store_true")
    p.add_argument("--by-class", action="store_true", help="self time per class, library time charged to its caller")
    p.add_argument("--keep-libraries", action="store_true", help="with --by-class: don't charge library time to callers")
    p.add_argument("--mappings", help="Yarn v2 mappings (.jar or .tiny); default: found in Gradle's caches")
    p.add_argument("--raw-names", action="store_true", help="keep intermediary names")
    a = p.parse_args()
    threads, class_sources, method_sources = read(a.file)
    match = [t for t in threads if t["name"] == a.thread]
    if not match:
        sys.exit(f"no thread '{a.thread}'; threads: {', '.join(t['name'] for t in threads)}")
    mappings = None
    if not a.raw_names:
        path = a.mappings or find_mappings()
        if path:
            mappings = load_mappings(path)
        elif a.mappings is None:
            print("(no Yarn mappings found in Gradle's caches: names stay intermediary)", file=sys.stderr)
    charge = a.by_class and not a.keep_libraries
    total, by_mod, by_method, by_class = breakdown(match[0], class_sources, method_sources, renamer(mappings), charge)
    mods = sorted(by_mod.items(), key=lambda kv: -kv[1])
    methods = sorted(by_method.items(), key=lambda kv: -kv[1])[:a.top]
    classes = sorted(by_class.items(), key=lambda kv: -kv[1])[:a.top]
    if a.json:
        out = {"thread": a.thread, "totalMs": total, "mods": dict(mods), "methods": dict(methods)}
        if a.by_class:
            out["classes"] = dict(classes)
        print(json.dumps(out))
        return
    print(f"{a.thread}: {total / 1000:.1f} s sampled")
    print("\nBy mod (self time):")
    for mod, ms in mods[:a.top]:
        print(f"  {ms / total * 100:5.1f}%  {mod}")
    if a.by_class:
        how = "library time charged to its caller" if charge else "libraries kept apart"
        print(f"\nTop classes (self time, {how}):")
        for c, ms in classes:
            print(f"  {ms / total * 100:5.1f}%  {c}")
    print("\nTop methods (self time" + (", library time charged to its caller" if charge else "") + "):")
    for m, ms in methods:
        print(f"  {ms / total * 100:5.1f}%  {m}")


if __name__ == "__main__":
    main()
