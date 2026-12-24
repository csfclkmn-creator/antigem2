#!/usr/bin/env python3
"""Writes CHANGELOG.md: every change of every AntiGem version, including betas and alphas, newest first.

version.json only holds the current release for each channel, so the history comes from git: every commit of
version.json, with the same rules as the app's "What's new" page (app/build.gradle.kts, GenerateChangelogTask): the
newest edit of each version_code wins, dated by its commit, and the version.json on disk counts for its own version (so
an uncommitted bump shows up too). Needs the full git history (CI checks out with fetch-depth 0).

The release workflow runs this after each release and commits CHANGELOG.md. It is for people and for AI tools that want
the whole history in one file.

Usage: python3 scripts/changelog_history.py [--out CHANGELOG.md]
"""
import datetime
import json
import os
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def git(*args):
    r = subprocess.run(("git", "-C", ROOT) + args, capture_output=True, text=True)
    return r.stdout if r.returncode == 0 else None


def changes_of(raw):
    items = raw if isinstance(raw, list) else str(raw or "").split("\n")
    out = []
    for item in items:
        text = str(item).strip().lstrip("•-* ").strip()
        if text:
            out.append(text)
    return out


def main(argv):
    out_path = os.path.join(ROOT, argv[argv.index("--out") + 1]) if "--out" in argv else os.path.join(ROOT, "CHANGELOG.md")
    # Keep channels separate until rendering so stable wins any code reused in old history.
    history = {"stable": {}, "beta": {}, "alpha": {}}

    def add_releases(data, date=None):
        for channel, versions in history.items():
            block = data if channel == "stable" else data.get(channel)
            if not isinstance(block, dict) or type(block.get("version_code")) is not int:
                continue
            code = block["version_code"]
            if date is not None and code in versions:
                continue
            # The working file overrides the notes, keeping the date of the most recent commit.
            stamp = versions[code][1] if code in versions else date
            versions[code] = (str(block.get("version_name") or "?"), stamp, changes_of(block.get("changelog")))

    log = git("log", "--format=%H %cI", "--", "version.json")
    if log is None:
        sys.exit("changelog_history: git history unavailable")
    if (git("rev-parse", "--is-shallow-repository") or "").strip() == "true":
        print("changelog_history: shallow clone, older versions may be missing", file=sys.stderr)
    # newest commit first: the first one seen for a version is its latest edit
    for line in filter(None, log.split("\n")):
        sha, _, date = line.partition(" ")
        try:
            data = json.loads(git("show", sha + ":version.json") or "")
        except ValueError:
            continue
        add_releases(data, date[:10])
    with open(os.path.join(ROOT, "version.json"), encoding="utf-8") as f:
        add_releases(json.load(f))

    entries = {}
    for channel, versions in history.items():
        for code, version in versions.items():
            entries.setdefault(code, (*version, channel))

    lines = [
        "# AntiGem changelog",
        "",
        "Every change in every AntiGem release, newest first. Prereleases are marked *alpha* or *beta*.",
        "This file is made from the history of `version.json` by `scripts/changelog_history.py` after each release: don't",
        "edit it by hand.",
        "",
        "For what the app can do today, see the [README](README.md) and the [docs](https://antigem.github.io/docs/). The whole",
        "documentation as one text file, for AI tools: [llms-full.txt](https://antigem.github.io/llms-full.txt).",
        "",
    ]
    for code in sorted(entries, reverse=True):
        name, date, changes, channel = entries[code]
        title = "## " + name + (f" ({channel})" if channel != "stable" else "") + (" · " + date if date else "")
        lines += [title, ""]
        lines += ["%d. %s" % (i, text) for i, text in enumerate(changes, 1)] or ["No changes listed."]
        lines.append("")
    text = "\n".join(lines)
    old = open(out_path, encoding="utf-8").read() if os.path.exists(out_path) else None
    if text != old:
        with open(out_path, "w", encoding="utf-8") as f:
            f.write(text)
    stamp = datetime.date.today().isoformat()
    counts = {c: sum(e[3] == c for e in entries.values()) for c in history}
    print("%s: %d stable versions, %d betas, %d alphas, %d changes (%s)%s" % (
        os.path.relpath(out_path, ROOT), counts["stable"], counts["beta"], counts["alpha"],
        sum(len(e[2]) for e in entries.values()), stamp, "" if text != old else ", unchanged"))


if __name__ == "__main__":
    main(sys.argv[1:])
