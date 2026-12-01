#!/usr/bin/env python3
"""Generate the objective code -> text table from the bundled engine.

The engine's `FreeEnt/objective_data.py` is the authority: it is generated from
`objectivespec.txt` and the ROM's objective ids are those codes. Writing the table into an
asset at build time, with an invariant that it matches the engine, means a future engine
that adds an objective cannot silently render as "Objective 0x6C".

Usage: scripts/make_objective_table.py [--engine DIR] [--check]
"""
import argparse
import json
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DEFAULT_ENGINE = os.path.join(ROOT, "app/src/main/assets/python_ext")
OUT = os.path.join(ROOT, "app/src/main/assets/objectives.json")


def _unescape(text):
    """Undo the Python string escapes the engine applies when it writes the table."""
    return text.replace("\\'", "'").replace('\\"', '"')


def read_objectives(engine):
    path = os.path.join(engine, "FreeEnt/objective_data.py")
    src = open(path, encoding="utf-8").read()
    table = {}
    for m in re.finditer(r"0x([0-9A-Fa-f]{2}):\s*\{([^}]*)\}", src):
        code = int(m.group(1), 16)
        body = m.group(2)
        # The engine writes apostrophes escaped (Yang\'s), so a naive [^']* match stops at
        # the backslash and the text is truncated - "Return the Pan to Yang/".
        slug = re.search(r"'slug'\s*:\s*'((?:[^'\\]|\\.)*)'", body)
        desc = re.search(r"'desc'\s*:\s*'((?:[^'\\]|\\.)*)'", body)
        if not slug or not desc:
            continue
        table[code] = {"slug": _unescape(slug.group(1)), "text": _unescape(desc.group(1))}
    if not table:
        raise SystemExit(f"no objectives parsed from {path}")
    return table


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--engine", default=DEFAULT_ENGINE)
    ap.add_argument("--check", action="store_true", help="fail if the asset is out of date")
    args = ap.parse_args()

    table = read_objectives(args.engine)
    payload = json.dumps({str(k): v for k, v in sorted(table.items())}, indent=2,
                         ensure_ascii=False) + "\n"

    if args.check:
        try:
            current = open(OUT, encoding="utf-8").read()
        except FileNotFoundError:
            raise SystemExit(f"{OUT} is missing; run scripts/make_objective_table.py")
        if current != payload:
            raise SystemExit("objectives.json does not match the engine's objective_data.py")
        print(f"objectives.json matches the engine ({len(table)} objectives)")
        return

    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    open(OUT, "w", encoding="utf-8").write(payload)
    print(f"wrote {OUT} ({len(table)} objectives)")


if __name__ == "__main__":
    main()
