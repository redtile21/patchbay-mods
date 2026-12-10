#!/usr/bin/env python3
"""Checks patchbay-mods and Patchbay-devices against Patchbay Launcher's rules and our naming rules (docs/RELEASING.md).

Usage: python3 check-launcher.py [MOD-ID ...] [--devices PATH] [--github]
  MOD-ID          check only these mods (default: all), e.g. the one being released
  --devices-only  skip the mods (for a device release)
  --devices PATH  the Patchbay-devices checkout (default ~/Developer/Patchbay-devices)
  --github        also check the published GitHub releases and repository topics (needs gh, signed in)

Prints one line per problem and ends with CHECK_OK or CHECK_FAILED. Run it before and after every release.
"""
import json, os, re, subprocess, sys, urllib.parse, zipfile

MODS_REPO, DEVICES_REPO = "redtile21/patchbay-mods", "redtile21/Patchbay-devices"
MOD_AUTHOR, DEVICE_CREATOR = "redtile21", "Elodea Blackstar"
CATEGORIES = {"Arranger", "Clip Launcher", "Piano Roll", "Audio Editor", "Automation", "Mixer", "Devices", "Browser",
              "Inspector", "Transport", "Interface", "Commands", "Project", "Framework", "Other"}
VERSION = r"\d+\.\d+\.\d+(?:-dev\.\d+)?"
HERE = os.path.dirname(os.path.abspath(__file__))
problems = []


def bad(msg):
    problems.append(msg)
    print("  PROBLEM:", msg)


def gh(*args):
    return json.loads(subprocess.check_output(["gh", *args]))


def check_mods(github, only):
    print("patchbay-mods:", HERE)
    zips = {}
    for d in sorted(os.listdir(HERE)):
        mj = os.path.join(HERE, d, "mod.json")
        if not os.path.isfile(mj) or (only and d not in only):
            continue
        man = json.load(open(mj)); mod = man.get("mod", {})
        mid, ver, name = mod.get("id"), mod.get("version", ""), mod.get("name", "")
        print(f"  {d}: {name} {ver}")
        if mid != d: bad(f"{d}/mod.json: mod.id {mid!r} is not the folder name")
        if not re.fullmatch(VERSION, ver): bad(f"{d}: version {ver!r} is not MAJOR.MINOR.PATCH[-dev.N]")
        if ": " not in name or name.split(": ", 1)[0] not in CATEGORIES: bad(f"{d}: mod.name {name!r} is not 'Category: Name' with a listed category")
        if mod.get("author") != MOD_AUTHOR: bad(f"{d}: mod.author is {mod.get('author')!r}, not {MOD_AUTHOR!r}")
        for k in ("description",):
            if not mod.get(k): bad(f"{d}: mod.{k} is empty")
        if not man.get("built_against", {}).get("bitwig_version"): bad(f"{d}: built_against.bitwig_version is missing")
        # A mod's ZIP is in <mod-id>/releases/, or for a companion mod in its project's releases/ (eb-strip-console:
        # channel-strip/releases/). Only one version is kept there.
        own, rel = [], None
        for top in sorted(os.listdir(HERE)):
            r = os.path.join(HERE, top, "releases")
            if os.path.isdir(r):
                hit = [f for f in os.listdir(r) if re.fullmatch(re.escape(d) + "-" + VERSION + r"\.zip", f)]
                if hit: own, rel = sorted(hit), r
        zips[d] = (ver, own)
        if not own:
            print(f"    (no {d}-*.zip in any */releases/: not released yet)")
            continue
        if len(own) > 1: bad(f"{os.path.relpath(rel, HERE)}: more than one {d} ZIP ({own}); keep only the current one")
        z = own[-1]
        if not re.fullmatch(re.escape(d) + "-" + VERSION + r"\.zip", z): bad(f"{d}/releases/{z}: name is not <mod-id>-<version>.zip")
        if z != f"{d}-{ver}.zip": bad(f"{d}/releases/{z}: mod.json says {ver}; package it again (sh package-mod.sh {d})")
        with zipfile.ZipFile(os.path.join(rel, z)) as f:
            tops = {n.split("/")[0] for n in f.namelist()}
            if tops != {d}: bad(f"{z}: top level is {sorted(tops)}, must be only {d}/")
            try:
                inner = json.loads(f.read(f"{d}/mod.json"))
            except KeyError:
                bad(f"{z}: no {d}/mod.json inside"); continue
            for k in ("mod", "built_against", "requires"):
                if inner.get(k) != man.get(k): bad(f"{z}: '{k}' inside differs from {d}/mod.json (a manifest change needs a new version and a new ZIP)")
            for need in (f"{d}/README.md", f"{d}/SHA256SUMS.txt", f"{d}/build.json"):
                if need not in f.namelist(): bad(f"{z}: {need} missing")
    if github:
        rels = gh("api", f"repos/{MODS_REPO}/releases?per_page=100")
        assets = {}
        for r in rels:
            if r["draft"]: bad(f"release {r['tag_name']} is a draft")
            mine = not only or any(a["name"].startswith(m + "-") for a in r["assets"] for m in only)
            if mine and not re.search(r"\|\s*Mod\s*\|\s*Download", r.get("body") or ""): bad(f"release {r['tag_name']}: no '| Mod | Download |' table")
            for a in r["assets"]:
                if only and not any(a["name"].startswith(m + "-") for m in only): continue
                if a["name"] in assets: bad(f"{a['name']} is attached to two releases")
                assets[a["name"]] = r["tag_name"]
                if not re.fullmatch(r"[a-z0-9-]+-" + VERSION + r"\.zip", a["name"]): bad(f"release {r['tag_name']}: asset {a['name']} is not a mod ZIP")
        for d, (ver, own) in zips.items():
            if own and f"{d}-{ver}.zip" not in assets: bad(f"{d}-{ver}.zip is not attached to any published release")
        topics = gh("api", f"repos/{MODS_REPO}/topics")["names"]
        if "patchbay-mod" not in topics: bad(f"{MODS_REPO} lacks the topic patchbay-mod")


def check_devices(path, github):
    print("Patchbay-devices:", path)
    if not os.path.isdir(path):
        bad(f"no checkout at {path}"); return
    readme = open(os.path.join(path, "README.md")).read()
    # The Launcher (Devices.parseReadme) matches a row to a device by its link text, the device's name, so one row
    # serves the device in every Bitwig-<version> folder. The row links the newest build.
    rows, links = {}, {}
    for line in readme.splitlines():
        m = re.match(r"^\| \[([^\]]+)\]\(([^)]+\.bwdevice)\) \|([^|]+)\|([^|]+)\|", line)
        if m:
            link = urllib.parse.unquote(m.group(2))
            rows[m.group(1)] = (link, m.group(3).strip())
            links[link] = m.group(1)
    for folder in sorted(f for f in os.listdir(path) if f.startswith("Bitwig-")):
        for f in sorted(os.listdir(os.path.join(path, folder))):
            if not f.endswith(".bwdevice"): continue
            rel, stem = f"{folder}/{f}", f[:-len(".bwdevice")]
            print(f"  {rel}")
            if stem not in rows: bad(f"{rel}: no row in README.md's device table (link text = file name)")
            prev = os.path.join(path, "previews", stem.lower().replace(" ", "-") + ".png")
            if not os.path.isfile(prev): bad(f"{rel}: no {os.path.relpath(prev, path)}")
            data = open(os.path.join(path, rel), "rb").read()
            if DEVICE_CREATOR.encode() not in data: bad(f"{rel}: creator is not {DEVICE_CREATOR!r}")
    for rel, name in links.items():
        if not os.path.isfile(os.path.join(path, rel)): bad(f"README row links {rel}, which doesn't exist")
        elif os.path.basename(rel)[:-len(".bwdevice")] != name: bad(f"README link text {name!r} is not the file name of {rel}")
    for z in re.findall(r"\(releases/([^)]+\.zip)\)", readme):
        if not os.path.isfile(os.path.join(path, "releases", z)): bad(f"README links releases/{z}, which doesn't exist")
    if github:
        topics = gh("api", f"repos/{DEVICES_REPO}/topics")["names"]
        if "patchbay-devices" not in topics: bad(f"{DEVICES_REPO} lacks the topic patchbay-devices")


def main():
    args = sys.argv[1:]
    github = "--github" in args
    devices = os.path.expanduser(args[args.index("--devices") + 1]) if "--devices" in args else os.path.expanduser("~/dev/Patchbay-devices")
    only = {a for i, a in enumerate(args) if not a.startswith("--") and (i == 0 or args[i - 1] != "--devices")}
    if "--devices-only" not in args:
        check_mods(github, only)
    check_devices(devices, github)
    print("CHECK_FAILED" if problems else "CHECK_OK", f"({len(problems)} problems)" if problems else "")
    sys.exit(1 if problems else 0)


if __name__ == "__main__":
    main()
