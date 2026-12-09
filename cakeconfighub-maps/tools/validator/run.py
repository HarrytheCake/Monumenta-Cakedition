#!/usr/bin/env python3
"""Build and run the validator against a CakeConfighub source checkout. CC0-1.0.

    python tools/validator/run.py --core <CakeConfighub folder> [--repo .] [--slf4j <slf4j-api-2.0.17.jar>]

<CakeConfighub folder> is the root of the CakeConfighub repo (it has core/src/main/java and the per-version maps
under <mc>/<part>/src/main/resources/assets/cakeconfighub/configmaps/). CI checks out a pinned commit of
HarrytheCake/CakeConfighub there (.github/workflows/validate.yml). Needs JDK 17+ (javac + java on PATH or JAVA_HOME).

slf4j-api (CakeConfighub's core logs through it) is taken from --slf4j, else from the local Gradle cache, else
downloaded from Maven Central and checked against its sha256. Everything built goes to tools/validator/build/
(git-ignored). Exit code = the validator's (1 on any ERROR).
"""
import argparse
import hashlib
import os
import shutil
import subprocess
import sys
import urllib.request
from pathlib import Path

SLF4J = "slf4j-api-2.0.17.jar"
SLF4J_URL = "https://repo1.maven.org/maven2/org/slf4j/slf4j-api/2.0.17/" + SLF4J
SLF4J_SHA256 = "7b751d952061954d5abfed7181c1f645d336091b679891591d63329c622eb832"


def tool(name):
    home = os.environ.get("JAVA_HOME")
    if home:
        for ext in ("", ".exe"):
            p = Path(home, "bin", name + ext)
            if p.exists():
                return str(p)
    found = shutil.which(name)
    if not found:
        sys.exit(f"{name} not found: install JDK 17+ or set JAVA_HOME")
    return found


def sha256(path):
    return hashlib.sha256(Path(path).read_bytes()).hexdigest()


def slf4j(build, given):
    if given:
        return Path(given)
    cache = Path.home() / ".gradle/caches/modules-2/files-2.1/org.slf4j/slf4j-api/2.0.17"
    for p in sorted(cache.glob("*/" + SLF4J)) if cache.exists() else []:
        if sha256(p) == SLF4J_SHA256:
            return p
    target = build / SLF4J
    if not target.exists() or sha256(target) != SLF4J_SHA256:
        print("downloading " + SLF4J_URL)
        with urllib.request.urlopen(SLF4J_URL, timeout=60) as r:
            data = r.read()
        if hashlib.sha256(data).hexdigest() != SLF4J_SHA256:
            sys.exit(SLF4J + ": sha256 doesn't match; not used")
        target.write_bytes(data)
    return target


def main():
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--core", required=True, help="CakeConfighub repo root")
    ap.add_argument("--repo", default=".", help="this maps repo (default: .)")
    ap.add_argument("--slf4j", help="path to " + SLF4J)
    a = ap.parse_args()
    repo = Path(a.repo).resolve()
    core = Path(a.core).resolve()
    core_src = core / "core/src/main/java"
    if not core_src.is_dir():
        sys.exit(f"{core_src} doesn't exist: --core must be the CakeConfighub repo root")
    build = repo / "tools/validator/build"
    classes = build / "classes"
    if classes.exists():
        shutil.rmtree(classes)
    classes.mkdir(parents=True)
    jar = slf4j(build, a.slf4j)
    sources = [str(p) for d in (core_src, repo / "tools/validator/src") for p in d.rglob("*.java")]
    argfile = build / "sources.txt"
    argfile.write_text("\n".join('"' + s.replace("\\", "/") + '"' for s in sources), encoding="utf-8")
    r = subprocess.run([tool("javac"), "--release", "17", "-encoding", "UTF-8", "-nowarn", "-cp", str(jar),
                        "-d", str(classes), "@" + str(argfile)])
    if r.returncode != 0:
        sys.exit("javac failed")
    resources = core / "core/src/main/resources"
    if resources.is_dir():
        shutil.copytree(resources, classes, dirs_exist_ok=True)
    cp = os.pathsep.join([str(classes), str(jar)])
    r = subprocess.run([tool("java"), "-cp", cp, "io.github.harrythecake.cakeconfighub.maps.ValidateMaps",
                        "--repo", str(repo), "--core", str(core)])
    sys.exit(r.returncode)


if __name__ == "__main__":
    main()
