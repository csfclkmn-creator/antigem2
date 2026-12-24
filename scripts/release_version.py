#!/usr/bin/env python3
"""Prints a field of the release that version.json builds.

The highest version_code among stable (top level), beta and alpha wins, as in Gradle's ReleaseConfig.

Usage: release_version.py <field> [path/to/version.json]
  name       the version name: 3.0.0, 3.0.0-beta.1 or 3.0.0-alpha.1
  code       the version code
  channel    stable, beta or alpha
  changelog  its changelog as a numbered Markdown list (1. …), one item per entry: the GitHub release notes
"""
import json
import os
import sys


def release(data):
    releases = {}
    for channel in ("stable", "beta", "alpha"):
        block = data if channel == "stable" else data.get(channel)
        if not isinstance(block, dict) or type(block.get("version_code")) is not int:
            continue
        code = block["version_code"]
        if code in releases:
            raise ValueError(f"version.json: {channel} and {releases[code][1]} both use version_code {code}")
        releases[code] = (block, channel)
    if not releases:
        raise ValueError("version.json: missing integer version_code")
    return releases[max(releases)]


def main():
    if len(sys.argv) not in (2, 3) or sys.argv[1] not in ("name", "code", "channel", "changelog"):
        sys.exit(__doc__)
    path = sys.argv[2] if len(sys.argv) == 3 else os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "version.json")
    with open(path, encoding="utf-8") as f:
        r, channel = release(json.load(f))
    field = sys.argv[1]
    if field == "name":
        print(r["version_name"])
    elif field == "code":
        print(r["version_code"])
    elif field == "channel":
        print(channel)
    else:
        changelog = r.get("changelog", [])
        # numbered list items: plain lines would run together into one paragraph in the release notes
        print("\n".join(f"{i}. {entry}" for i, entry in enumerate(changelog, 1)) if isinstance(changelog, list) else changelog)


if __name__ == "__main__":
    main()
