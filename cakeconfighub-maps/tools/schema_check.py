#!/usr/bin/env python3
"""Checks every map under maps/ against schema/configmap.schema.json. CC0-1.0.

Needs: pip install jsonschema json5
The real check is tools/validator (CakeConfighub's own parser + samples); this one is quick and runs anywhere.
Usage: python tools/schema_check.py [repo folder]
"""
import json
import sys
from pathlib import Path

import json5
import jsonschema


def main():
    repo = Path(sys.argv[1] if len(sys.argv) > 1 else Path(__file__).resolve().parent.parent)
    schema = json.loads((repo / "schema" / "configmap.schema.json").read_text("utf-8"))
    jsonschema.Draft7Validator.check_schema(schema)
    validator = jsonschema.Draft7Validator(schema)
    files = sorted((repo / "maps").rglob("*.json5"))
    errors = 0
    for f in files:
        rel = f.relative_to(repo).as_posix()
        try:
            data = json5.loads(f.read_text("utf-8"))
        except ValueError as e:
            print(f"ERROR {rel}: not JSON5: {e}")
            errors += 1
            continue
        for e in sorted(validator.iter_errors(data), key=lambda e: list(e.path)):
            where = "/".join(str(p) for p in e.path) or "(top)"
            print(f"ERROR {rel}: {where}: {e.message}")
            errors += 1
    print(f"{len(files)} map(s), {errors} schema error(s)")
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main())
