#!/usr/bin/env python3
"""Checks that new device builds can open projects and presets saved with every released version of the same device.

Bitwig saves each parameter under its identifier with a type (dropdown, stepped knob, knob, switch ...). A saved identifier the
device doesn't have is skipped. One that it has with ANOTHER type is an error ("Invalid preset type found"): the device loads
empty and Bitwig can crash. EB EQ, Compressor, Limiter, Gate, De-esser, Transient and Enhance 1.0 did that to 0.9 projects.

Usage: python3 tools/check-saved-types.py [--devices PATH] [--project FILE ...] FILE.bwdevice ...
  --devices PATH   the Patchbay-devices checkout whose git history holds the releases (default ~/dev/Patchbay-devices)
  --project FILE   also check the EB devices saved in a .bwproject or .bwpreset against the given builds
Ends in SAVED_TYPES_OK or SAVED_TYPES_FAILED. Needs the blueprint's bwmodule-parser.
"""
import json, os, subprocess, sys, tempfile
from concurrent.futures import ThreadPoolExecutor

PARSER = os.path.join(os.environ.get("BLUEPRINT", os.path.expanduser("~/dev/bitwig-devices-blueprint")),
                      "tools/document_codec/target/release/bwmodule-parser")
# component class -> the class its value is saved as (seen in presets Bitwig saved)
SAVED_AS = {289: 133, 2037: 133, 180: 247, 394: 393, 87: 127, 5512: 5516}
NAMES = {133: "knob", 247: "dropdown", 393: "stepped knob", 127: "switch", 5516: "drawing"}


def decode(path):
    return json.loads(subprocess.run([PARSER, "to-json", path], check=True, capture_output=True, text=True).stdout)


def inner(o):
    return o.get("Object", o)


def types(path):
    """(uuid, {identifier: saved class, or "component <class>" where the saved class isn't known})"""
    body = decode(path)["body"]["fields"]
    out = {}
    for c in map(inner, body["child_components#173"]["value"]):
        i = c["fields"].get("preset_identifier#701", {}).get("value")
        if i:
            out[i] = SAVED_AS.get(c["class_id"], f"component {c['class_id']}")
    return body["device_UUID#385"]["value"], out


def releases(repo, name):
    """Every different released build of a device: [(label, path of a temporary copy)]"""
    git = lambda *a: subprocess.run(["git", "-C", repo, *a], check=True, capture_output=True).stdout
    seen, out = set(), []
    folders = {p.split("/")[0] for p in git("log", "--all", "--format=", "--name-only", "-z").decode().replace("\n", "\0").split("\0") if p.startswith("Bitwig-")}
    for folder in sorted(folders):
        path = f"{folder}/{name}.bwdevice"
        for commit in git("log", "origin/main", "--format=%h", "--", path).decode().split():
            tree = git("ls-tree", commit, "--", path).decode().split()
            if tree and tree[2] not in seen:
                seen.add(tree[2])
                f = tempfile.NamedTemporaryFile(suffix=".bwdevice", delete=False)
                f.write(git("cat-file", "blob", tree[2])); f.close()
                out.append((f"{folder} at {commit}", f.name))
    return out


def show(t):
    return NAMES.get(t, str(t))


def main(args):
    repo, projects, files = os.path.expanduser("~/dev/Patchbay-devices"), [], []
    while args:
        a = args.pop(0)
        if a == "--devices": repo = args.pop(0)
        elif a == "--project": projects.append(args.pop(0))
        else: files.append(a)
    if not files:
        raise SystemExit(__doc__)
    bad, builds = 0, {}
    with ThreadPoolExecutor(6) as pool:
        for path, (uuid, new) in zip(files, pool.map(types, files)):
            name = os.path.basename(path)[:-len(".bwdevice")]
            builds[uuid] = (name, new)
            old = releases(repo, name)
            wrong = []
            for (label, tmp), (u, was) in zip(old, pool.map(types, [p for _, p in old])):
                os.unlink(tmp)
                wrong += [f"{label}: {i} was a {show(t)}, now a {show(new[i])}" for i, t in was.items() if u == uuid and i in new and new[i] != t]
            print(f"{'PROBLEM' if wrong else 'ok     '} {name}: {len(old)} released builds")
            for w in wrong: print("    ", w)
            bad += len(wrong)
    for path in projects:
        count, wrong, skipped = 0, [], set()

        def walk(o):
            nonlocal count
            if isinstance(o, dict):
                f = o.get("fields")
                if isinstance(f, dict) and "#153" in f and "#164" in f and f["#153"].get("value") in builds:
                    count += 1
                    name, new = builds[f["#153"]["value"]]
                    for c in map(inner, f["#164"]["value"]["fields"]["child_presets#524"]["value"]):
                        i, t = c["fields"]["identifier#697"]["value"], c["class_id"]
                        if i not in new:
                            if t in NAMES: skipped.add(f"{name} {i}")
                        elif isinstance(new[i], int) and new[i] != t: wrong.append(f"{name}: {i} is saved as a {show(t)}, now a {show(new[i])}")
                for v in o.values(): walk(v)
            elif isinstance(o, list):
                for v in o: walk(v)
        walk(decode(path)["body"])
        print(f"{'PROBLEM' if wrong else 'ok     '} {os.path.basename(path)}: {count} saved devices, {len(wrong)} settings of the wrong type")
        for w in sorted(set(wrong)): print("    ", w)
        if skipped: print("     skipped (these start at their defaults):", ", ".join(sorted(skipped)))
        bad += len(wrong)
    print("SAVED_TYPES_OK" if not bad else f"SAVED_TYPES_FAILED: {bad}")
    return bool(bad)


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
