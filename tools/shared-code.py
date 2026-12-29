#!/usr/bin/env python3
"""Code that several projects use is written once and copied to each. This checks that every copy is the same as its
original, or with --write makes it so.

    python3 tools/shared-code.py            check   -> SHARED_OK, or SHARED_FAILED and the files
    python3 tools/shared-code.py --write    copy

shared/shared.json says what goes where. "java": classes in shared/java, copied into each mod's own package (PACKAGE and
MODLOG are filled in). They are copies because each mod is built, translated for other Bitwig builds and released on its own,
with its source; one class in several mods' jars could also be loaded from the wrong one. "files": copied as they are, also
into Patchbay-devices beside this repository (skipped when it isn't there, or is on a branch without that folder).
"""
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
NOTE = "// Copied from shared/java/{}.java by tools/shared-code.py: edit that, then run it with --write.\n"


def copies():
    spec = json.loads((ROOT / "shared/shared.json").read_text())
    for name, folders in spec["java"].items():
        text = (ROOT / f"shared/java/{name}.java").read_text()
        for folder in folders:
            out = text.replace("package PACKAGE;", f"package {folder.split('/src/')[1].replace('/', '.')};")
            if "MODLOG" in out:
                out = out.replace("MODLOG", spec["log"][folder.split("/")[0]])
            yield ROOT / folder / f"{name}.java", NOTE.format(name) + out
    for original, targets in spec["files"].items():
        for t in targets:
            yield (ROOT / t).resolve(), (ROOT / original).read_text()


def main():
    write, off, skipped, same = "--write" in sys.argv[1:], [], [], 0
    for path, text in copies():
        if not path.parent.is_dir():
            skipped.append(str(path)); continue
        if path.is_file() and path.read_text() == text:
            same += 1
        elif write:
            path.write_text(text); print("wrote", path)
        else:
            off.append(str(path))
    if skipped: print("skipped, no such folder:", ", ".join(skipped))
    if off:
        print("SHARED_FAILED, not the same as the original:\n  " + "\n  ".join(off)); return 1
    print("SHARED_OK", same, "copies the same"); return 0


if __name__ == "__main__":
    sys.exit(main())
