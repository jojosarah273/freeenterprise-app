#!/usr/bin/env python3
"""Stamp the live facts into README.md, so the docs cannot drift from the code.

Everything between the BEGIN/END markers is generated: the app version, the bundled engines
with their upstream commits, the test count and the document index. `--check` fails when the
file is out of date, which is what an invariant runs.

Usage: scripts/update_readme.py [--check]
"""
import argparse
import json
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
README = os.path.join(ROOT, "README.md")
BEGIN = "<!-- BEGIN GENERATED -->"
END = "<!-- END GENERATED -->"

# Docs worth pointing a newcomer at, in reading order.
DOCS = [
    ("DESIGN_FF4_UI.md", "how the FF4 menus are built and why they read identically on both platforms"),
    ("TRACKER_OBJECTIVES.md", "the in-game tracker: key items, checks, and alternative objectives read from the ROM"),
    ("RACE_CLOCK_THEORY.md", "the three clocks (IGT, FTA, RTA) and what each one means"),
    ("ENGINE_FAIL_STATES.md", "what can go wrong at generation time, and how the app says so"),
    ("GOLBEZ_STATUS.md", "the Golbez engine: every measured claim, and the audit trail"),
    ("RELEASE_NOTES_0.2-beta.md", "what this release is, in plain language"),
    ("COMMUNITY_IDEAS.md", "where the app fits in the FF4FE community, and what to build next"),
    ("RELEASING.md", "how a release is cut"),
]


def version():
    text = open(os.path.join(ROOT, "app/build.gradle.kts"), encoding="utf-8").read()
    code = re.search(r'versionCode = .*?: (\d+)', text).group(1)
    name = re.search(r'versionName = .*?: "([^"]+)"', text).group(1)
    return name, code


def display_names():
    """Engine labels live in Engines.kt; the manifests carry the version and commit."""
    src = open(os.path.join(ROOT, "app/src/main/java/com/freeenterprise/app/Engines.kt"),
               encoding="utf-8").read()
    return dict(re.findall(r'id\s*=\s*"([a-z0-9_]+)"[\s\S]{0,200}?display\s*=\s*"([^"]+)"', src))


def engines():
    out = []
    labels = display_names()
    assets = os.path.join(ROOT, "app/src/main/assets")
    for asset in ("python_ext", "engine_golbez"):
        manifest = os.path.join(assets, asset, "manifest.json")
        if asset == "python_ext":
            out.append(("gale", labels.get("gale", "4.7.0-Gale"),
                        "upstream 4.7.0 release", "**default** in every build"))
            continue
        if not os.path.exists(manifest):
            continue
        m = json.load(open(manifest, encoding="utf-8"))
        out.append((m.get("id", "golbez"), m.get("display", labels.get("golbez", "4.6.0-Golbez")),
                    "fork `" + m.get("upstream_commit", "?")[:9] + "`",
                    "bundled; choose it per seed - never the default"))
    return out


def tests():
    total = 0
    for module in ("core", "desktop"):
        for dirpath, _, files in os.walk(os.path.join(ROOT, module, "src/test")):
            for f in files:
                if f.endswith(".kt"):
                    total += len(re.findall(r"@Test", open(os.path.join(dirpath, f),
                                                           encoding="utf-8").read()))
    return total


def render():
    name, code = version()
    lines = ["## This build", "",
             f"- **Version** `{name}` (versionCode `{code}`) — Android",
             f"- **Tests** {tests()} unit tests across `:core` and `:desktop`, plus the invariant",
             "  suite that guards behaviours this project has broken before (`scripts/check_invariants.sh`)",
             "", "| Engine | Provenance | Availability |", "| --- | --- | --- |"]
    for _, label, prov, avail in engines():
        lines.append(f"| `{label}` | {prov} | {avail} |")
    lines += ["", "## Documents", ""]
    for path, why in DOCS:
        if os.path.exists(os.path.join(ROOT, path)):
            lines.append(f"- [`{path}`]({path}) — {why}")
    return "\n".join(lines)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--check", action="store_true")
    args = ap.parse_args()

    text = open(README, encoding="utf-8").read()
    if BEGIN not in text or END not in text:
        raise SystemExit(f"README.md needs the markers {BEGIN} ... {END}")
    head, rest = text.split(BEGIN, 1)
    _, tail = rest.split(END, 1)
    updated = head + BEGIN + "\n" + render() + "\n" + END + tail

    if args.check:
        if updated != text:
            raise SystemExit("README.md's generated section is out of date; "
                             "run scripts/update_readme.py")
        print("README.md generated section is current")
        return

    open(README, "w", encoding="utf-8").write(updated)
    print("README.md generated section refreshed")


if __name__ == "__main__":
    main()
