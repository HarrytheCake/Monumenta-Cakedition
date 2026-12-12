"""Release in one go: push main to the packwiz branch at both update-channel addresses (GitHub, GitLab)
and mirror each Cake mod folder to its own repo (on GitHub, with a copy on GitLab; see TARGETS).

Releases themselves are made by GitHub's CI after the push. Once it has finished, copy them to GitLab with
`python tools/gitlab_mirror.py releases` (the .mrpack downloads our mods from GitLab first, see tools/mrpack.py).

    python tools/push_all.py           # check, show what goes out, ask, then push everything
    python tools/push_all.py --check   # only run the checks, push nothing
    python tools/push_all.py --yes     # don't ask before pushing

Nothing is pushed unless every check passes:
  - the working tree is clean (commit first),
  - pack/index.toml and the hash in pack/pack.toml are up to date (`refresh` changes nothing),
  - no remote has commits that main (or the split folder) doesn't,
  - pack files changed only together with a new pack version (a released version never changes),
  - outgoing commits use a no-reply identity and add no personal data (emails, local paths,
    your username, player UUIDs, `lastServer`, profiler links),
  - a dry-run push to every remote succeeds (so a login problem on one copy stops all of them).
A copy that doesn't have the branch yet gets its first push here, scanned from what GitHub already has public.

The update channel is one channel at two addresses (docs/adr/0003): GitHub and GitLab always get the
same packwiz branch in the same run, so they never drift apart.

Fetches, folder splits, the personal-data scan and the dry runs run WORKERS at a time; output and checks keep
the TARGETS order. The real pushes stay one after another (the pack first).
"""
import getpass
import pathlib
import re
import subprocess
import sys
import time
from concurrent.futures import ThreadPoolExecutor

import packwiz_sync

ROOT = packwiz_sync.ROOT
GITLAB = "https://gitlab.com/HarrytheCake"
# (label, folder to split or None for the whole of main, branch, remotes: GitHub first, then its GitLab copy)
TARGETS = [
    ("update channel: players get this on next launch", None, "packwiz", [
        ("github", "https://github.com/HarrytheCake/Monumenta-Cakedition.git"),
        ("gitlab", f"{GITLAB}/Monumenta-Cakedition.git")]),
    ("CakeUpdater source", "updater", "main", [
        ("updater", "https://github.com/HarrytheCake/CakeUpdater.git"),
        ("gitlab-updater", f"{GITLAB}/CakeUpdater.git")]),
    ("CakeText source", "caketext", "main", [
        ("caketext", "https://github.com/HarrytheCake/CakeText.git"),
        ("gitlab-caketext", f"{GITLAB}/CakeText.git")]),
    ("CakeWiki source", "cakewiki", "main", [
        ("cakewiki", "https://github.com/HarrytheCake/CakeWiki.git"),
        ("gitlab-cakewiki", f"{GITLAB}/CakeWiki.git")]),
    ("CakeChat source", "cakechat", "main", [
        ("cakechat", "https://github.com/HarrytheCake/CakeChat.git"),
        ("gitlab-cakechat", f"{GITLAB}/CakeChat.git")]),
    ("CakeBook source", "cakebook", "main", [
        ("cakebook", "https://github.com/HarrytheCake/CakeBook.git"),
        ("gitlab-cakebook", f"{GITLAB}/CakeBook.git")]),
    ("CakeFixes source", "cakefixes", "main", [
        ("cakefixes", "https://github.com/HarrytheCake/CakeFixes.git"),
        ("gitlab-cakefixes", f"{GITLAB}/CakeFixes.git")]),
    ("CakeUI source", "cakeui", "main", [
        ("cakeui", "https://github.com/HarrytheCake/CakeUI.git"),
        ("gitlab-cakeui", f"{GITLAB}/CakeUI.git")]),
    ("CakeMap source", "cakemap", "main", [
        ("cakemap", "https://github.com/HarrytheCake/CakeMap.git"),
        ("gitlab-cakemap", f"{GITLAB}/CakeMap.git")]),
    ("CakeCosmetic source", "cakecosmetic", "main", [
        ("cakecosmetic", "https://github.com/HarrytheCake/CakeCosmetic.git"),
        ("gitlab-cakecosmetic", f"{GITLAB}/CakeCosmetic.git")]),
    ("CakeMonu source", "cakemonu", "main", [
        ("cakemonu", "https://github.com/HarrytheCake/CakeMonu.git"),
        ("gitlab-cakemonu", f"{GITLAB}/CakeMonu.git")]),
    ("CakeConfighub source", "cakeconfighub", "main", [
        ("cakeconfighub", "https://github.com/HarrytheCake/CakeConfighub.git"),
        ("gitlab-cakeconfighub", f"{GITLAB}/CakeConfighub.git")]),
    # CakeCloud: off until its first mirror push (`cakecloud/main` doesn't exist yet, so --check stopped here
    # before the personal-data scan). Enable again for that first push.
    # ("CakeCloud source", "cakecloud", "main", [
    #     ("cakecloud", "https://github.com/HarrytheCake/CakeCloud.git"),
    #     ("gitlab-cakecloud", f"{GITLAB}/CakeCloud.git")]),
    ("CakeSound source", "cakesound", "main", [
        ("cakesound", "https://github.com/HarrytheCake/CakeSound.git"),
        ("gitlab-cakesound", f"{GITLAB}/CakeSound.git")]),
    ("CakeConfighub-Maps source", "cakeconfighub-maps", "main", [
        ("cakeconfighub-maps", "https://github.com/HarrytheCake/CakeConfighub-Maps.git"),
        ("gitlab-cakeconfighub-maps", f"{GITLAB}/CakeConfighub-Maps.git")]),
    # CakeBench (dev-only, never in the pack, CI without releases). Its GitLab copy doesn't exist yet: once the
    # author has created it and `git remote add gitlab-cakebench …` exists, add ("gitlab-cakebench", f"{GITLAB}/CakeBench.git").
    ("CakeBench source", "tools/bench/mod", "main", [
        ("cakebench", "https://github.com/HarrytheCake/CakeBench.git")]),
    # CakeDisplay: enable once the user has created HarrytheCake/CakeDisplay and `git remote add cakedisplay` exists
    # ("CakeDisplay source", "cakedisplay", "main", [
    #     ("cakedisplay", "https://github.com/HarrytheCake/CakeDisplay.git")]),
    # CakeProbe (dev-only, never in the pack, CI without releases): enable once the author has created
    # HarrytheCake/CakeProbe (+ the GitLab copy) and the remotes `cakeprobe` / `gitlab-cakeprobe` exist
    # ("CakeProbe source", "cakeprobe", "main", [
    #     ("cakeprobe", "https://github.com/HarrytheCake/CakeProbe.git"),
    #     ("gitlab-cakeprobe", f"{GITLAB}/CakeProbe.git")]),
]
WORKERS = 6  # git jobs at once: splits are CPU-bound (each walks main's history), fetches and dry runs network-bound
NOREPLY = re.compile(r"@(users\.noreply\.github\.com|anthropic\.com)$")


def git(*args, check=True):
    r = subprocess.run(["git", *args], cwd=ROOT, capture_output=True)
    if check and r.returncode:
        sys.exit(f"git {' '.join(args)} failed:\n{r.stderr.decode(errors='replace')}")
    return r.stdout.decode("utf-8", errors="replace").strip()


def parallel(fn, items):
    """fn over items, WORKERS at a time; results in the items' order. A failure (sys.exit) in one is raised here."""
    with ThreadPoolExecutor(WORKERS) as pool:
        return list(pool.map(fn, items))


def fail(msg):
    sys.exit(f"\nNOT PUSHED: {msg}")


def is_ancestor(old, new):
    return subprocess.run(["git", "merge-base", "--is-ancestor", old, new], cwd=ROOT).returncode == 0


def has_ref(ref):
    return subprocess.run(["git", "rev-parse", "-q", "--verify", ref], cwd=ROOT, capture_output=True).returncode == 0


def personal_patterns():
    """Patterns for data that must not leave this machine. Your own email/username are read at run time
    so they never get written into this (tracked) file."""
    pats = [re.compile(rx.pattern.decode()) for rx in packwiz_sync.PERSONAL]
    pats += [
        re.compile(r"[\w.+-]+@(?!users\.noreply\.github\.com|anthropic\.com|example\.(?:org|com|net)\b)[\w-]+\.[\w.-]*[a-z]", re.I),
        re.compile(r"[A-Za-z]:[\\/]+Users[\\/]+(?!Public)", re.I),
        re.compile(r"/(home|Users)/[a-z]"),  # case-sensitive: "Home/End" in docs isn't a path
    ]
    for word in {getpass.getuser(), git("config", "--global", "user.email", check=False)}:
        if len(word) >= 4:
            pats.append(re.compile(re.escape(word), re.I))
    return pats


def scan(base, head, pats):
    """Personal-data hits in lines added by each commit of base..head and in its commit messages. Each commit on its
    own, not the net diff: a file added and deleted later is still published in the history."""
    hits = []
    file = None
    for line in git("log", "-p", "-U0", "--format=", f"{base}..{head}").splitlines():
        if line.startswith("+++ "):
            file = line[6:]
        elif line.startswith("+"):
            hits += [f"{file}: {m.group()}" for p in pats for m in [p.search(line)] if m]
    hits += [f"commit message: {m.group()}" for p in pats
             for m in [p.search(git("log", "--format=%B", f"{base}..{head}"))] if m]
    for who in git("log", "--format=%h %an <%ae> / %cn <%ce>", f"{base}..{head}").splitlines():
        if not all(NOREPLY.search(e) for e in re.findall(r"<([^>]*)>", who)):
            hits.append(f"identity: {who}")
    return hits


def main():
    sys.stdout.reconfigure(errors="replace")
    check_only = "--check" in sys.argv
    yes = "--yes" in sys.argv

    remotes = git("remote").split()
    missing = [(name, url) for *_, rs in TARGETS for name, url in rs if name not in remotes]
    if missing:
        fail("remote(s) not set up. Add them with:\n" + "\n".join(f"  git remote add {n} {u}" for n, u in missing))

    print("Checking working tree...")
    if git("status", "--porcelain"):
        fail("uncommitted changes. Commit (or stash) them first:\n" + git("status", "--short"))

    print("Checking pack index...")
    packwiz_sync.refresh()
    if git("status", "--porcelain", "--", "pack"):
        fail("pack/index.toml was out of date. `refresh` has fixed it; review and commit, then run this again.")

    started = time.monotonic()
    names = [name for *_, rs in TARGETS for name, _ in rs]
    print(f"Fetching {len(names)} remotes...")
    # No FETCH_HEAD (parallel fetches would overwrite each other's) and no auto gc/maintenance mid-run.
    # A missing branch (first push to a new copy) is handled below.
    parallel(lambda n: git("-c", "gc.auto=0", "-c", "maintenance.auto=false", "fetch", "-q", "--no-write-fetch-head", n),
             names)

    def split(prefix):
        t0 = time.monotonic()
        sha = git("subtree", "split", f"--prefix={prefix}")  # its cache is per process: safe side by side
        print(f"  split {prefix}/ ({time.monotonic() - t0:.0f} s)", flush=True)
        return sha
    prefixes = [prefix for _, prefix, _, _ in TARGETS if prefix]
    print(f"Splitting {len(prefixes)} folders, {WORKERS} at a time...")
    splits = dict(zip(prefixes, parallel(split, prefixes)))

    outgoing = []  # (label, local commit, remote, branch, scan base, log)
    for label, prefix, branch, rs in TARGETS:
        local = splits[prefix] if prefix else "main"
        # A copy's first push gets the same commits the GitHub repo already has public, so scan from there.
        primary = f"{rs[0][0]}/{branch}"
        for name, _ in rs:
            tracking = f"{name}/{branch}"
            if has_ref(tracking):
                if not is_ancestor(tracking, local):
                    fail(f"{tracking} has commits that aren't here. It must only be written from this repo.")
                base = tracking
            elif has_ref(primary):
                base = primary
            else:
                fail(f"{tracking} doesn't exist. Make the first push of that repo by hand, after a personal-data check.")
            log = git("log", "--format=%h %s", f"{base}..{local}")
            if log or base != tracking:
                outgoing.append((f"{name} {branch} ({label})", local, name, branch, base,
                                 log or f"(new branch, same commits as {base})"))
    if not outgoing:
        print("\nNothing to push: every remote is up to date.")
        return

    # A released pack version never changes (docs/adr/0002): changed pack files need a new version.
    version = re.search(r'^version = "([^"]*)"', (ROOT / "pack" / "pack.toml").read_text(encoding="utf-8"), re.M).group(1)
    remote_version = re.search(r'^version = "([^"]*)"', git("show", "github/packwiz:pack/pack.toml"), re.M).group(1)
    changed = git("diff", "--name-only", "github/packwiz", "main", "--", "pack")
    if changed and version == remote_version:
        fail(f"pack files changed but the version is still {version}, which is already released. Bump `version` in "
             f"pack/pack.toml (then `refresh` and commit). Changed:\n  " + changed.replace("\n", "\n  "))

    print("Scanning outgoing commits for personal data...")
    pats = personal_patterns()
    hits = [h for found in parallel(lambda o: scan(o[4], o[1], pats), outgoing) for h in found]
    if hits:
        fail("possible personal data in outgoing commits:\n  " + "\n  ".join(dict.fromkeys(hits)))

    print(f"\nPack version: {remote_version} -> {version}" if version != remote_version
          else f"\nPack version: {version} (unchanged)")
    for label, *_, log in outgoing:
        print(f"\n{label}:\n  " + log.replace("\n", "\n  "))

    print("\nChecking every remote accepts the push (dry run)...")
    dry = parallel(lambda o: subprocess.run(["git", "push", "--dry-run", o[2], f"{o[1]}:refs/heads/{o[3]}"], cwd=ROOT,
                                            capture_output=True), outgoing)
    for (label, local, remote, *_), r in zip(outgoing, dry):
        if r.returncode:
            fail(f"{remote} refused a dry-run push:\n{r.stderr.decode(errors='replace')}")
    print(f"Checks took {time.monotonic() - started:.0f} s.")

    if check_only:
        print("\nAll checks passed (--check: nothing pushed).")
        return
    if not yes and input("\nPush? [y/N] ").strip().lower() != "y":
        print("Cancelled, nothing pushed.")
        return

    for label, local, remote, branch, *_ in outgoing:
        print(f"Pushing {remote} {branch}...")
        r = subprocess.run(["git", "push", remote, f"{local}:refs/heads/{branch}"], cwd=ROOT, capture_output=True)
        if r.returncode:
            fail(f"push to {remote} failed (any pushes listed above it did go out); fix it and run this "
                 f"again so every address matches:\n{r.stderr.decode(errors='replace')}")
    print("Done.")


if __name__ == "__main__":
    main()
