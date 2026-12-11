#!/usr/bin/env python3
"""Retargets a built mod from Windows 6.1.7 to Windows 6.1.4 (cross-platform reference build)."""
import gzip, hashlib, json, os, re, shutil, subprocess, sys, tempfile, zipfile

HERE_BUILD = "windows-6.1.7"
BITWIG_BIN = os.environ.get("BITWIG_BIN", r"C:\Program Files\Bitwig Studio\bin")
BITWIG_JAR = os.path.join(BITWIG_BIN, "bitwig.jar")
LIBS_JAR = os.path.join(BITWIG_BIN, "libs.jar")
PB = os.environ.get(
    "PATCHBAY",
    os.path.join(os.environ.get("LOCALAPPDATA", ""), "PatchbayLauncher", "installs", "BML-0.36.0-dev.17-windows"),
)
def _default_jdk():
    """JAVA_HOME, else the newest JDK 25 under ~/.jdks."""
    if os.environ.get("JAVA_HOME"):
        return os.environ["JAVA_HOME"]
    root = os.path.join(os.path.expanduser("~"), ".jdks")
    found = sorted((d for d in os.listdir(root) if d.startswith("jdk-25")), reverse=True) if os.path.isdir(root) else []
    return os.path.join(root, found[0]) if found else ""


JDK = _default_jdk()


def fail(msg):
    print("RETARGET_FAILED " + msg)
    sys.exit(1)


def load(remap):
    classes, members, parents = {}, {}, []
    with gzip.open(remap, "rt", encoding="utf-8") as f:
        for line in f:
            p = line.rstrip("\n").split("\t")
            if p[0] == "C":
                classes[p[2]] = p[1]
            elif p[0] in ("F", "M"):
                members[(p[0], p[4], p[5], p[6])] = (p[1], p[2], p[3])
            elif p[0] == "H":
                parents.append((p[1], p[2]))
    if len(set(classes.values())) != len(classes):
        fail("the remap isn't one to one")
    return classes, members, parents


BITWIG = set()


def desc(d, classes, missing):
    def one(m):
        c = m.group(1)
        if c in classes:
            return "L" + classes[c] + ";"
        if (
            not (
                c.startswith("java/")
                or c.startswith("javax/")
                or c.startswith("jdk/")
                or c.startswith("dev/")
                or c.startswith("bml/")
            )
            and c in BITWIG
        ):
            missing.add(c)
        return m.group(0)

    return re.sub(r"L([^;]+);", one, d)


def check_names(javap, jar, names, classes, members, edges):
    old_classes = set(classes.values())
    old_members = {(k[0], v[0], v[1], v[2]) for k, v in members.items()}
    parents = {}
    for c, p in edges:
        parents.setdefault(c, []).append(p)
    new_only = BITWIG - set(classes)

    def bitwig(c):
        return c in old_classes or c in new_only

    cache = {}

    def outside(c):
        if c not in cache:
            out = subprocess.run(
                [javap, "-p", "-cp", LIBS_JAR, c.replace("/", ".")],
                capture_output=True,
                encoding="utf-8",
                errors="replace",
            ).stdout
            found = set(re.findall(r"([A-Za-z_$][\w$]*)\s*(?:\(|;)", out))
            for sup in re.findall(r"(?:extends|implements) ([\w.$, ]+?)\s*\{", out):
                for x in sup.split(","):
                    x = x.strip().split("<")[0]
                    if x and x.replace(".", "/") != c:
                        found |= outside(x.replace(".", "/"))
            cache[c] = found | {"<init>", "<clinit>"}
        return cache[c]

    def has(kind, owner, name, d, seen=None):
        if (kind, owner, name, d) in old_members:
            return True
        seen = seen or set()
        if owner in seen:
            return False
        seen.add(owner)
        for p in parents.get(owner, []):
            if not bitwig(p):
                if name in outside(p):
                    return True
            elif has(kind, p, name, d, seen):
                return True
        return False

    text = subprocess.run([javap, "-v", "-p", "-cp", jar] + names, check=True, capture_output=True, encoding="utf-8", errors="replace").stdout
    unknown = set()
    for m in re.finditer(r"= (Class|Fieldref|Methodref|InterfaceMethodref)\s+\S+\s+// (\S+)", text):
        kind, ref = m.groups()
        ref = ref.strip('"')
        if kind == "Class":
            continue  # classes: checked on the untranslated jar (new_only_classes), where a name means one thing
        owner, rest = ref.rsplit(".", 1) if "." in ref.split(":")[0] else (None, ref)
        if owner is None:
            continue
        owner = owner.strip('"')
        name, d = rest.split(":", 1)
        name = name.strip('"')
        if owner not in old_classes:
            continue
        if not has("F" if kind == "Fieldref" else "M", owner, name, d):
            unknown.add(owner + "." + name + d)
    return unknown


def new_only_classes(javap, jar, names, classes):
    """Bitwig classes the untranslated helper uses that have no counterpart in the old build.

    Checked before translating: after it, an old build's name can equal an unrelated class of this build
    (6.1.4's window class is dnf, and 6.1.7 has a different dnf), which is not a problem."""
    new_only = BITWIG - set(classes)
    text = subprocess.run([javap, "-v", "-p", "-cp", jar] + names, check=True, capture_output=True, encoding="utf-8", errors="replace").stdout
    found = set()
    for m in re.finditer(r"= (?:Class|Fieldref|Methodref|InterfaceMethodref)\s+\S+\s+// (\S+)", text):
        ref = m.group(1).strip('"')
        c = ref.split(".", 1)[0].split(":")[0].strip('"').lstrip("[")
        if c.startswith("L") and c.endswith(";"):
            c = c[1:-1]
        if c in new_only:
            found.add(c)
    for d in re.findall(r"L([^;<>]+);", text):
        if d in new_only:
            found.add(d)
    return found


def main():
    if len(sys.argv) != 2:
        fail("usage: retarget.py <built mod folder>")
    folder = sys.argv[1]
    manifest_path = os.path.join(folder, "mod.json")
    manifest = json.load(open(manifest_path, encoding="utf-8"))
    ba = manifest["built_against"]
    key = ba["platform"].lower() + "-" + ba["bitwig_version"]
    if key == HERE_BUILD:
        print("RETARGET_SKIPPED built against " + HERE_BUILD)
        return
    pack = os.path.join(PB, "maps", HERE_BUILD + "-map1")
    sha = hashlib.sha256(open(BITWIG_JAR, "rb").read()).hexdigest()
    if json.load(open(os.path.join(pack, "map.json"), encoding="utf-8"))["target_jar_sha256"] != sha:
        fail("installed bitwig.jar does not match " + HERE_BUILD)
    builds = json.load(open(os.path.join(pack, "builds.json"), encoding="utf-8"))["builds"]
    if not any(b["build_key"] == key and b["architecture"].lower() == ba["architecture"].lower() for b in builds):
        fail("map pack has no build " + key + " " + ba["architecture"])
    remap = os.path.join(pack, "remap", key + "__" + HERE_BUILD + ".tsv.gz")
    if not os.path.isfile(remap):
        fail("no remap " + remap)

    classes, members, edges = load(remap)
    BITWIG.update(classes)
    with zipfile.ZipFile(BITWIG_JAR) as z:
        BITWIG.update(n[:-6] for n in z.namelist() if n.endswith(".class"))
    missing = set()

    for tid, t in manifest.get("targets", {}).items():
        if t["kind"] == "class":
            if t["class"] not in classes:
                missing.add(t["class"])
                continue
            t["class"] = classes[t["class"]]
            continue
        k = (t["kind"][0].upper(), t["owner"], t["name"], t["descriptor"])
        if k not in members:
            missing.add("%s.%s%s" % (t["owner"], t["name"], t["descriptor"]))
            continue
        t["owner"], t["name"], t["descriptor"] = members[k]
    for h in manifest.get("hooks", []):
        b = h.get("bridge")
        if b and "descriptor" in b:
            b["descriptor"] = desc(b["descriptor"], classes, missing)
    for f in manifest.get("fields", []):
        f["descriptor"] = desc(f["descriptor"], classes, missing)
    if missing:
        fail("no counterpart in " + key + ": " + ", ".join(sorted(missing)))

    work = tempfile.mkdtemp(prefix="retarget-")
    try:
        inverse = os.path.join(work, HERE_BUILD + "__" + key + ".tsv.gz")
        with gzip.open(inverse, "wt", encoding="utf-8") as f:
            for new, old in classes.items():
                f.write("C\t%s\t%s\n" % (new, old))
            old_to_new = {v: k for k, v in classes.items()}
            for c, p in edges:
                if c in old_to_new:
                    f.write("H\t%s\t%s\n" % (old_to_new[c], old_to_new.get(p, p)))
            for (kind, o, n, d), (oo, on, od) in members.items():
                f.write("%s\t%s\t%s\t%s\t%s\t%s\t%s\n" % (kind, o, n, d, oo, on, od))

        helper = os.path.join(folder, "helper.jar")
        out = os.path.join(work, "helper.jar")
        report = os.path.join(work, "report.txt")
        java = os.path.join(JDK, "bin", "java.exe")
        javap = os.path.join(JDK, "bin", "javap.exe")
        tool = os.path.join(PB, "loader", "tools", "bitwig-helper-remapper.jar")

        subprocess.run(
            [java, "-cp", tool, "HelperBytecodeRemapper", helper, out, inverse, os.path.join(work, "none.tsv"), report, manifest["mod"]["id"]],
            check=True,
            stdout=subprocess.DEVNULL,
        )
        lines = open(report, encoding="utf-8").read().splitlines()
        stats = dict(l.split("=", 1) for l in lines if "=" in l and not l.startswith(("WARNING", "REFLECTION_GAP")))
        problems = [l for l in lines if l.startswith(("WARNING", "REFLECTION_GAP"))]
        if stats.get("runtime_reflection_bridge_calls") != "0":
            fail("helper looks Bitwig members up by name (reflection bridge needed); call directly instead")
        if problems:
            fail("remapper: " + "; ".join(problems[:10]))

        back = os.path.join(work, "back.jar")
        subprocess.run(
            [java, "-cp", tool, "HelperBytecodeRemapper", out, back, remap, os.path.join(work, "none.tsv"), os.path.join(work, "back.txt"), manifest["mod"]["id"]],
            check=True,
            stdout=subprocess.DEVNULL,
        )
        with zipfile.ZipFile(helper) as a:
            names = [n[:-6].replace("/", ".") for n in a.namelist() if n.endswith(".class")]

        def code(jar):
            text = subprocess.run([javap, "-c", "-p", "-s", "-constants", "-cp", jar] + names, check=True, capture_output=True, encoding="utf-8", errors="replace").stdout
            return re.sub(r"#\d+(:#\d+)?", "#", text)

        if code(helper) != code(back):
            fail("translating back doesn't give the same code")
        with zipfile.ZipFile(out) as z:
            if any("bridge" in n for n in z.namelist()):
                fail("the remapper added its reflection bridge")
        unknown = new_only_classes(javap, helper, names, classes) | check_names(javap, out, names, classes, members, edges)
        if unknown:
            fail("only in " + HERE_BUILD + ", not in " + key + ": " + ", ".join(sorted(unknown)[:20]))

        shutil.copyfile(out, helper)
        with open(manifest_path, "w", encoding="utf-8") as fp:
            json.dump(manifest, fp, indent=2)
            fp.write("\n")
        print(
            "RETARGET_OK %s -> %s (%s types, %s methods, %s fields translated; round trip identical)"
            % (
                HERE_BUILD,
                key,
                stats.get("type_references_translated"),
                stats.get("method_names_translated"),
                stats.get("field_names_translated"),
            )
        )
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == "__main__":
    main()
