"""After a release: check that what players get is the dev instance's pack.

    python tools/verify_release.py              # every check; run once CI has published the release
    python tools/verify_release.py --keep       # keep the test install folder (printed at the end)
    python tools/verify_release.py --skip-install --skip-mrpack   # quick: A + B + C only

A  published = local: github/packwiz and gitlab/packwiz have this checkout's pack/, and the raw pack.toml that
   players' pre-launch command reads (GitHub, then GitLab) is this pack.toml (raw.githubusercontent.com caches for a
   few minutes: waits up to ~10).
B  local = dev instance: `packwiz_sync from-instance` would change nothing (mods, yosbr, pack-owned configs), the
   guide book in pack/cakeseries/cakebook equals the dev instance's, and every resource/shader pack in the pack is the dev
   instance's file. Needs a clean pack/ (it runs from-instance, then puts pack/ back as it was).
C  our mods: every Cake metafile's GitLab file = its GitHub release file = the metafile hash (the .mrpack falls back
   to GitHub, so both must match), plus the source version next to the shipped one (info only).
D  .mrpack: GitHub release v<version>, its GitLab copy and the Modrinth version have the same file; its contents
   equal a local `tools/mrpack.py` build of this checkout (download addresses may differ: warning only); every
   download address answers.
E  real install: packwiz-installer (headless, all optional mods) from the published GitHub URL into an empty folder;
   every file of index.toml is there with its hash, and nothing else.

Exit code 1 if any check FAILs. Nothing is pushed or published; pack/ is left as it was.
"""
import hashlib
import io
import json
import pathlib
import re
import shutil
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.request
import zipfile

import gitlab_mirror
import mrpack
import packwiz_sync

ROOT, PACK, MC = packwiz_sync.ROOT, packwiz_sync.PACK, packwiz_sync.MC
REPO = "HarrytheCake/Monumenta-Cakedition"
MODRINTH_PROJECT = "Yx4XUCFJ"
PACK_URLS = [f"https://raw.githubusercontent.com/{REPO}/packwiz/pack/pack.toml",
             f"https://gitlab.com/{REPO}/-/raw/packwiz/pack/pack.toml"]
INSTALLER_URL = "https://github.com/packwiz/packwiz-installer/releases/latest/download/packwiz-installer.jar"
UA = {"User-Agent": "Monumenta-Cakedition verify_release"}
# our metafile name -> source folder
CAKE_FOLDERS = {"cakeupdater": "updater", "caketext-collector": "caketext", "caketext-translator": "caketext"}

failures = []


def ok(msg):
    print(f"  ok    {msg}")


def fail(msg):
    failures.append(msg)
    print(f"  FAIL  {msg}")


def warn(msg):
    print(f"  WARN  {msg}")


def info(msg):
    print(f"  info  {msg}")


def git(*args, check=True):
    return subprocess.run(["git", *args], cwd=ROOT, capture_output=True, text=True, check=check).stdout


def fetch(url, method="GET"):
    req = urllib.request.Request(url, method=method, headers=UA)
    with urllib.request.urlopen(req, timeout=300) as r:
        return r.read() if method == "GET" else r.status


def sha(data, kind="sha256"):
    return hashlib.new(kind, data).hexdigest()


def index_entries():
    """index.toml as {path: (sha256, metafile?)}."""
    out, rel = {}, None
    for line in (PACK / "index.toml").read_text(encoding="utf-8").splitlines():
        if line.startswith("file = "):
            rel = line.split("=", 1)[1].strip().strip('"')
            out[rel] = [None, False]
        elif line.startswith("hash = ") and rel:
            out[rel][0] = line.split("=", 1)[1].strip().strip('"')
        elif line.startswith("metafile = true") and rel:
            out[rel][1] = True
    return out


def metafile(rel):
    return packwiz_sync.parse_toml((PACK / rel).read_text(encoding="utf-8"))


def files_under(folder):
    return {p.relative_to(folder).as_posix(): p for p in folder.rglob("*") if p.is_file()} if folder.exists() else {}


# --- A ---------------------------------------------------------------------------------------------------------------

def check_published():
    print("A  published = local")
    for remote in ("github", "gitlab"):
        git("fetch", "-q", remote, "packwiz")
        diff = git("diff", "--name-only", f"{remote}/packwiz", "HEAD", "--", "pack").split()
        if diff:
            fail(f"{remote}/packwiz differs from this checkout in {len(diff)} pack file(s): {', '.join(diff[:5])}")
        else:
            ok(f"{remote}/packwiz has this checkout's pack/")
    want = (PACK / "pack.toml").read_bytes()
    for url in PACK_URLS:
        for wait in (0, 30, 60, 120, 180, 240):
            time.sleep(wait)
            try:
                if fetch(url) == want:
                    ok(f"{url} serves this pack.toml")
                    break
            except OSError:
                pass
        else:
            fail(f"{url} doesn't serve this pack.toml after ~10 minutes")


# --- B ---------------------------------------------------------------------------------------------------------------

def check_dev_instance():
    print("B  local pack = dev instance")
    if git("status", "--porcelain", "--", "pack").strip():
        fail("pack/ has uncommitted changes: commit or stash them, then run again")
        return
    run = subprocess.run([sys.executable, str(ROOT / "tools" / "packwiz_sync.py"), "from-instance"], cwd=ROOT,
                         capture_output=True, text=True)
    for line in (run.stdout + run.stderr).splitlines():
        if line.startswith(("WARN", "PERSONAL", "PACK_OWNED", "removed")):
            warn(f"from-instance: {line}")
    changed = git("status", "--porcelain", "--", "pack").rstrip().splitlines()
    if changed:
        fail(f"from-instance would change {len(changed)} pack file(s) (the dev instance has something unshipped):")
        for line in changed[:30]:
            print(f"          {line}")
    else:
        ok("from-instance changes nothing (mods, yosbr defaults, pack-owned configs)")
    git("checkout", "--", "pack")
    git("clean", "-fdq", "--", "pack")

    book_dev = files_under(MC / "cakeseries" / "cakebook" / "books" / "cakedition")  # CakeBook 0.2.1+ (ADR 0026)
    book_pack = files_under(PACK / "cakeseries" / "cakebook" / "books" / "cakedition")
    diff = sorted(set(book_dev) ^ set(book_pack)) + \
        sorted(r for r in set(book_dev) & set(book_pack) if book_dev[r].read_bytes() != book_pack[r].read_bytes())
    if diff:
        fail(f"guide book differs between the dev instance and pack/cakeseries/cakebook: {', '.join(diff[:8])}")
    else:
        ok(f"guide book: {len(book_pack)} files, same as the dev instance")

    for folder in ("resourcepacks", "shaderpacks"):
        for rel, path in sorted(files_under(PACK / folder).items()):
            if "/" in rel:
                continue
            if rel.endswith(".pw.toml"):
                m = packwiz_sync.parse_toml(path.read_text(encoding="utf-8"))
                dev = MC / folder / m["filename"]
                good = dev.exists() and sha(dev.read_bytes(), m["download"]["hash-format"]) == m["download"]["hash"]
                name = m["filename"]
            else:
                dev = MC / folder / rel
                good = dev.exists() and dev.read_bytes() == path.read_bytes()
                name = rel
            (ok if good else fail)(f"{folder}/{name}" + ("" if good else ": not the dev instance's file"))


# --- C ---------------------------------------------------------------------------------------------------------------

def check_cake_mods():
    print("C  our mods: GitLab = GitHub = metafile")
    for path in sorted((PACK / "mods").glob("*.pw.toml")):
        m = metafile(f"mods/{path.name}")
        url = m["download"]["url"]
        origin = gitlab_mirror.github_url_for(url)
        if not origin:
            if "modrinth" not in m.get("update", {}):
                fail(f"mods/{path.name}: neither Modrinth nor a GitLab copy of our release ({url})")
            continue
        kind, want = m["download"]["hash-format"], m["download"]["hash"]
        hashes = {}
        for where, u in (("GitLab", url), ("GitHub", origin)):
            try:
                hashes[where] = sha(fetch(u), kind)
            except OSError as e:
                hashes[where] = f"error {e}"
        if all(h == want for h in hashes.values()):
            ok(f"{m['filename']}: GitLab and GitHub match")
        else:
            fail(f"{m['filename']}: " + ", ".join(f"{w} {'ok' if h == want else 'DIFFERS'}" for w, h in hashes.items()))
        stem = path.name[:-len(".pw.toml")]
        props = ROOT / CAKE_FOLDERS.get(stem, stem) / "gradle.properties"
        if props.exists():
            source = re.search(r"^mod_version=(\S+)", props.read_text(encoding="utf-8"), re.M)
            shipped = re.search(r"/v?([0-9][^/]*)/[^/]+$", origin)
            if source and shipped and source[1] != shipped[1]:
                info(f"{stem}: pack ships {shipped[1]}, source is {source[1]} (not released into the pack)")


# --- D ---------------------------------------------------------------------------------------------------------------

def check_mrpack(version):
    print("D  .mrpack")
    name = f"Monumenta-Cakedition-{version}.mrpack"
    copies = {}
    try:
        copies["GitHub release"] = fetch(f"https://github.com/{REPO}/releases/download/v{version}/{name}")
    except OSError as e:
        fail(f"GitHub release v{version} has no {name} ({e}): has CI finished?")
    try:
        copies["GitLab release"] = fetch(gitlab_mirror.gitlab_url("Monumenta-Cakedition", f"v{version}", name))
    except OSError as e:
        fail(f"GitLab has no copy of {name} ({e}): run tools/gitlab_mirror.py releases Monumenta-Cakedition")
    try:
        versions = json.loads(fetch(f"https://api.modrinth.com/v2/project/{MODRINTH_PROJECT}/version"))
        mv = next((v for v in versions if v["version_number"] == version), None)
        if not mv:
            fail(f"Modrinth has no version {version}")
        else:
            f = next(f for f in mv["files"] if f["primary"] or f["filename"].endswith(".mrpack"))
            copies["Modrinth"] = fetch(f["url"])
            if sha(copies["Modrinth"], "sha512") != f["hashes"]["sha512"]:
                fail("Modrinth's file doesn't match Modrinth's own sha512")
    except OSError as e:
        fail(f"Modrinth API: {e}")
    if not copies:
        return
    digests = {w: sha(d) for w, d in copies.items()}
    if len(set(digests.values())) == 1:
        ok(f"same {name} on {', '.join(copies)}")
    else:
        fail("the .mrpack copies differ: " + ", ".join(f"{w} {d[:12]}" for w, d in digests.items()))
    published = zipfile.ZipFile(io.BytesIO(next(iter(copies.values()))))

    print("     building it locally with tools/mrpack.py ...")
    out = mrpack.OUT / name
    old = out.read_bytes() if out.exists() else None
    stdout = sys.stdout
    sys.stdout = io.StringIO()
    try:
        mrpack.main()
    finally:
        sys.stdout = stdout
    local = zipfile.ZipFile(io.BytesIO(out.read_bytes()))
    if old is not None:
        out.write_bytes(old)
    else:
        out.unlink()

    def contents(z):
        return {n: sha(z.read(n)) for n in z.namelist() if n != "modrinth.index.json"}

    pub, loc = contents(published), contents(local)
    diff = sorted(set(pub) ^ set(loc)) + sorted(n for n in set(pub) & set(loc) if pub[n] != loc[n])
    if diff:
        fail(f"overrides differ from a local build: {', '.join(diff[:8])}")
    else:
        ok(f"{len(pub)} overrides equal a local build")
    pm = json.loads(published.read("modrinth.index.json"))
    lm = json.loads(local.read("modrinth.index.json"))
    if {k: v for k, v in pm.items() if k != "files"} != {k: v for k, v in lm.items() if k != "files"}:
        fail("modrinth.index.json header (version, name, dependencies) differs from a local build")
    pf = {f["path"]: f for f in pm["files"]}
    lf = {f["path"]: f for f in lm["files"]}
    if set(pf) != set(lf):
        fail(f"download list differs from a local build: {', '.join(sorted(set(pf) ^ set(lf))[:8])}")
    bad = [p for p in set(pf) & set(lf)
           if (pf[p]["hashes"], pf[p]["env"], pf[p]["fileSize"]) != (lf[p]["hashes"], lf[p]["env"], lf[p]["fileSize"])]
    if bad:
        fail(f"downloads with other hashes/env/size than a local build: {', '.join(sorted(bad)[:8])}")
    elif set(pf) == set(lf):
        ok(f"{len(pf)} downloads equal a local build (hashes, env, size)")
    for p in sorted(set(pf) & set(lf)):
        if pf[p]["downloads"] != lf[p]["downloads"]:
            warn(f"{p}: CI listed {pf[p]['downloads']}, a local build lists {lf[p]['downloads']}")
    dead = []
    for f in pm["files"]:
        for url in f["downloads"]:
            try:
                fetch(url, "HEAD")
            except urllib.error.HTTPError as e:
                if e.code == 405:  # some hosts refuse HEAD
                    continue
                dead.append(f"{url} ({e.code})")
            except OSError as e:
                dead.append(f"{url} ({e})")
    if dead:
        fail(f"{len(dead)} download address(es) don't answer: " + "; ".join(dead[:5]))
    else:
        ok(f"all {sum(len(f['downloads']) for f in pm['files'])} download addresses answer")


# --- E ---------------------------------------------------------------------------------------------------------------

def java():
    cfg = (ROOT / "instance.cfg").read_text(encoding="utf-8", errors="replace") if (ROOT / "instance.cfg").exists() else ""
    m = re.search(r"^JavaPath=(.+)$", cfg, re.M)
    if m:
        exe = pathlib.Path(m[1].strip().replace("javaw.exe", "java.exe"))
        if exe.exists():
            return str(exe)
    return "java"


def check_install(keep):
    print("E  real install from the published URL")
    cache = pathlib.Path(tempfile.gettempdir()) / "cakedition-verify"
    cache.mkdir(exist_ok=True)
    jars = {mrpack.BOOTSTRAP: mrpack.BOOTSTRAP_URL, "packwiz-installer.jar": INSTALLER_URL}
    for jar, url in jars.items():
        if not (cache / jar).exists():
            (cache / jar).write_bytes(fetch(url))
    if sha((cache / mrpack.BOOTSTRAP).read_bytes()) != mrpack.BOOTSTRAP_SHA256:
        fail(f"{mrpack.BOOTSTRAP}: unexpected hash")
        return
    target = pathlib.Path(tempfile.mkdtemp(prefix="install-", dir=cache))
    for jar in jars:
        shutil.copyfile(cache / jar, target / jar)
    run = subprocess.run([java(), "-jar", mrpack.BOOTSTRAP, "--bootstrap-no-update", "-g", "-s", "client",
                          PACK_URLS[0]], cwd=target, capture_output=True, text=True, timeout=1800)
    if run.returncode:
        fail(f"packwiz-installer exited with {run.returncode}: {(run.stdout + run.stderr)[-600:]}")
    expected = {}
    for rel, (h, meta) in index_entries().items():
        if meta:
            m = metafile(rel)
            folder = rel.rsplit("/", 1)[0] if "/" in rel else ""
            expected[f"{folder}/{m['filename']}" if folder else m["filename"]] = (m["download"]["hash-format"],
                                                                                   m["download"]["hash"])
        else:
            expected[rel] = ("sha256", h)
    got = files_under(target)
    missing = sorted(set(expected) - set(got))
    wrong = sorted(r for r in set(expected) & set(got) if sha(got[r].read_bytes(), expected[r][0]) != expected[r][1])
    extra = sorted(r for r in set(got) - set(expected) if r not in jars and r != "packwiz.json")
    if missing:
        fail(f"{len(missing)} file(s) not installed: {', '.join(missing[:8])}")
    if wrong:
        fail(f"{len(wrong)} installed file(s) with the wrong hash: {', '.join(wrong[:8])}")
    if extra:
        warn(f"{len(extra)} file(s) the pack doesn't list: {', '.join(extra[:8])}")
    if not (missing or wrong):
        ok(f"{len(expected)} files installed, every hash as in the pack")
    if keep:
        info(f"install kept in {target}")
    else:
        shutil.rmtree(target, ignore_errors=True)


def main(argv):
    sys.stdout.reconfigure(errors="replace")
    version = packwiz_sync.parse_toml((PACK / "pack.toml").read_text(encoding="utf-8"))["version"]
    print(f"Checking release {version} (HEAD {git('rev-parse', '--short', 'HEAD').strip()})\n")
    check_published()
    check_dev_instance()
    check_cake_mods()
    if "--skip-mrpack" not in argv:
        check_mrpack(version)
    if "--skip-install" not in argv:
        check_install("--keep" in argv)
    print(f"\n{'FAILED: ' + str(len(failures)) + ' problem(s)' if failures else 'All checks passed.'}")
    sys.exit(1 if failures else 0)


if __name__ == "__main__":
    main(sys.argv[1:])
