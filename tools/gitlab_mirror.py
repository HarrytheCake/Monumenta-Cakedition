"""Copy GitHub releases (notes + files) to the GitLab copies of the same repos.

    python tools/gitlab_mirror.py releases [Repo ...] [--dry-run]   # every repo, or only those named
    python tools/gitlab_mirror.py check [Repo ...]                  # what's missing on GitLab, changes nothing

Needs the environment variable GITLAB_TOKEN (a GitLab personal access token with the `api` scope); it is only sent
to gitlab.com as a header and never printed. GITHUB_TOKEN is optional (GitHub's API allows 60 calls an hour without).

Each release's files go to the GitLab project's generic package registry, package <repo in lower case>, version
<tag without "v">, so a file of release v0.5.0 of CakeChat is served at
https://gitlab.com/api/v4/projects/HarrytheCake%2FCakeChat/packages/generic/cakechat/0.5.0/<file>
(gitlab_url() below; tools/mrpack.py puts that address first in the .mrpack). The GitLab release gets the same
tag, name, date and notes, plus links to those files. The tag must already be on GitLab: push_all pushes the code
and tags first. Releases already on GitLab are left alone; files already uploaded with the same sha256 are skipped,
so the command can be run again at any time (after each GitHub release, once CI has finished).
"""
import hashlib
import json
import os
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

OWNER = "HarrytheCake"
# GitHub repo name = GitLab project name
REPOS = ["Monumenta-Cakedition", "CakeUpdater", "CakeText", "CakeWiki", "CakeChat", "CakeBook", "CakeFixes", "CakeUI",
         "CakeMap", "CakeCosmetic", "CakeMonu", "CakeConfighub", "CakeCloud",
         "CakeSound"]
GITLAB_API = "https://gitlab.com/api/v4"
UA = "Monumenta-Cakedition gitlab_mirror"
GITHUB_RELEASE = re.compile(rf"^https://github\.com/{OWNER}/([^/]+)/releases/download/([^/]+)/([^/]+)$")


def project(repo):
    return urllib.parse.quote(f"{OWNER}/{repo}", safe="")


def gitlab_url(repo, tag, file):
    """Where gitlab_mirror puts a release file on GitLab."""
    version = tag[1:] if tag.startswith("v") else tag
    return f"{GITLAB_API}/projects/{project(repo)}/packages/generic/{repo.lower()}/{version}/{urllib.parse.quote(file)}"


GITLAB_PACKAGE = re.compile(rf"^{re.escape(GITLAB_API)}/projects/{OWNER}%2F([^/]+)/packages/generic/[^/]+/([^/]+)/([^/]+)$")


def github_url_for(gitlab_url):
    """The GitHub release file a GitLab copy came from, or None for any other address."""
    m = GITLAB_PACKAGE.match(gitlab_url)
    return f"https://github.com/{OWNER}/{m[1]}/releases/download/v{m[2]}/{m[3]}" if m else None


def gitlab_url_for(github_url):
    """The GitLab copy of one of our GitHub release files, or None for any other address."""
    m = GITHUB_RELEASE.match(github_url)
    return gitlab_url(*m.groups()) if m else None


def request(url, method="GET", data=None, headers=None):
    req = urllib.request.Request(url, data=data, method=method, headers={"User-Agent": UA, **(headers or {})})
    with urllib.request.urlopen(req, timeout=300) as r:
        return r.read()


def gitlab(path, method="GET", body=None, raw=None):
    token = os.environ.get("GITLAB_TOKEN")
    if not token:
        sys.exit("GITLAB_TOKEN is not set (see the docstring)")
    headers = {"PRIVATE-TOKEN": token}
    data = raw
    if body is not None:
        data = json.dumps(body).encode()
        headers["Content-Type"] = "application/json"
    out = request(GITLAB_API + path, method, data, headers)
    return json.loads(out) if out else None


def github(path):
    headers = {"Accept": "application/vnd.github+json"}
    if os.environ.get("GITHUB_TOKEN"):
        headers["Authorization"] = "Bearer " + os.environ["GITHUB_TOKEN"]
    return json.loads(request("https://api.github.com" + path, headers=headers))


def missing(repo):
    """GitHub releases (oldest first) that GitLab doesn't have yet."""
    have = {r["tag_name"] for r in gitlab(f"/projects/{project(repo)}/releases?per_page=100")}
    releases = [r for r in github(f"/repos/{OWNER}/{repo}/releases?per_page=100") if not r["draft"]]
    return [r for r in reversed(releases) if r["tag_name"] not in have]


def uploaded_sha256(url):
    try:
        return hashlib.sha256(request(url)).hexdigest()
    except urllib.error.HTTPError:
        return None


def copy(repo, rel, dry):
    tag = rel["tag_name"]
    links = []
    for asset in rel["assets"]:
        name = asset["name"]
        url = gitlab_url(repo, tag, name)
        if dry:
            print(f"    would upload {name} ({asset['size'] >> 10} KB)")
        else:
            data = request(asset["browser_download_url"])
            if uploaded_sha256(url) != hashlib.sha256(data).hexdigest():
                gitlab(url[len(GITLAB_API):], "PUT", raw=data)
                # GitLab can serve the file a moment late (seen once, 2026-12-06): check a few times
                for wait in (0, 2, 5, 10, 20):
                    time.sleep(wait)
                    if uploaded_sha256(url) == hashlib.sha256(data).hexdigest():
                        break
                else:
                    sys.exit(f"{repo} {tag} {name}: the GitLab copy doesn't match after the upload")
            print(f"    {name}: {len(data) >> 10} KB on GitLab")
        links.append({"name": name, "url": url, "link_type": "package", "direct_asset_path": "/" + name})
    notes = (rel.get("body") or "").strip()
    notes += ("\n\n" if notes else "") + f"_Copy of the GitHub release: {rel['html_url']}_"
    body = {"tag_name": tag, "name": (rel.get("name") or tag) + (" (pre-release)" if rel["prerelease"] else ""),
            "description": notes, "released_at": rel["published_at"], "assets": {"links": links}}
    if dry:
        print(f"    would create release {tag}")
    else:
        gitlab(f"/projects/{project(repo)}/releases", "POST", body)
        print(f"    release {tag} created")


def main(argv):
    if not argv or argv[0] not in ("releases", "check"):
        sys.exit(__doc__)
    dry = argv[0] == "check" or "--dry-run" in argv
    repos = [a for a in argv[1:] if not a.startswith("--")] or REPOS
    for repo in repos:
        todo = missing(repo)
        print(f"{repo}: {len(todo)} release(s) to copy" + (": " + " ".join(r["tag_name"] for r in todo) if todo else ""))
        for rel in todo:
            copy(repo, rel, dry)


if __name__ == "__main__":
    main(sys.argv[1:])
