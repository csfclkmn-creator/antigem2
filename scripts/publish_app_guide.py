"""Publish the built-in /antigem Markdown alongside CHANGELOG.md in the repository."""

import json
import re
from pathlib import Path

from release_version import release


ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app/build/generated/settingsIndex/assets/skills/antigem"
GUIDE = ROOT / "app-guide"
FILES = ("SKILL.md", "references/settings.md", "references/app.md")


def publish():
    version, channel = release(json.loads((ROOT / "version.json").read_text(encoding="utf-8")))
    heading = f"# AntiGem {version['version_name']} ({channel}, build {version['version_code']})"
    # Read only the three public guide files. Never copy the rest of the build directory.
    pages = {name: (ASSETS / name).read_bytes() for name in FILES}
    if (heading.encode() not in pages["SKILL.md"].splitlines()
            or not pages["references/settings.md"].startswith(f"{heading} · Settings\n".encode())
            or not pages["references/app.md"].strip()):
        raise ValueError(f"Expected the generated /antigem guide for {heading[2:]}")

    for name, content in pages.items():
        target = GUIDE / channel / name
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(content)

    # A release updates just one channel. Keep the others listed at their actual built versions.
    lines = [
        "# AntiGem Android app guide",
        "",
        "These are the Markdown files bundled with AntiGem’s `/antigem` command. "
        "Choose the channel and version that match your app. Use stable by default when available. "
        "Beta and alpha builds may have different controls and menu paths.",
        "",
    ]
    if not (GUIDE / "stable/SKILL.md").exists():
        lines += ["A stable guide has not been published yet. Check the version before following prerelease instructions.", ""]
    for name in ("stable", "beta", "alpha"):
        skill = GUIDE / name / "SKILL.md"
        if not skill.exists():
            continue
        title = re.search(r"^# AntiGem (.+)$", skill.read_text(encoding="utf-8"), re.MULTILINE)
        if not title:
            raise ValueError(f"Missing AntiGem version in {skill}")
        lines += [
            f"## {name.capitalize()} · {title[1]}",
            "",
            f"- [Settings and exact menu paths]({name}/references/settings.md) — "
            "search for a label or keyword and read the heading above it for the full path.",
            f"- [How to use AntiGem]({name}/references/app.md) — "
            "chat controls, agents, shortcuts, slash commands and troubleshooting.",
            f"- [Instructions for AI assistants]({name}/SKILL.md) — "
            "how to answer questions using this build’s guide.",
            "",
        ]
    lines += [
        "## Keeping the guide current",
        "",
        "The release workflow copies these files from the Android build. "
        "Update the [workflow notes](../app/src/main/guide/app.md) or the app’s Settings search tags "
        "to correct the guide. The next release of that channel will refresh its copy.",
    ]
    (GUIDE / "README.md").write_text("\n".join(lines) + "\n", encoding="utf-8")


if __name__ == "__main__":
    publish()
