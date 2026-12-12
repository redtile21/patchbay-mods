#!/usr/bin/env python3
"""Retargets a built mod to another Bitwig build's names, so it loads on every platform.

A mod names Bitwig's obfuscated classes and members in the names of its `built_against` build, and Patchbay can
only load it where the installed build's map pack has a remap from that build. Every pack (so far) has remaps
from the 6.1.3 and 6.1.4 builds, and none from the newest one, so a mod built against macOS 6.1.10 runs only on
macOS 6.1.10. The frameworks are built against Windows 6.1.4, which every pack knows.

The mod is still compiled here, against this Mac's Bitwig (macOS 6.1.10), and its mod.json declares the build
it ships for (`built_against`, e.g. Windows 6.1.4). This turns a pack's remap around
(`<that build>__macos-6.1.10.tsv.gz`, that build → this one, becomes this one → that build) and translates the
built helper.jar (with Patchbay's own HelperBytecodeRemapper) and the names in the built mod.json. It stops if
anything the mod uses has no counterpart in that build, and checks that translating back gives the same code.

    python3 retarget-mod.py <built mod folder>

build.sh runs it on out/<mod> when mod.json's `built_against` isn't macOS 6.1.10. Then check that the mod still
prepares on this Mac (loader/prepare-mod.sh), which translates it back through the same remap.
"""
import gzip, json, os, re, shutil, subprocess, sys, tempfile, zipfile

PB = os.environ.get("PATCHBAY", os.path.expanduser("~/Desktop/Bitwig Patchbay"))
JDK = os.environ.get("JAVA_HOME", os.path.expanduser("~/.local/jdk/jdk-25.0.5+8/Contents/Home"))
HERE_BUILD = "macos-6.1.10"
BITWIG_JAR = "/Applications/Bitwig Studio.app/Contents/Java/bitwig.jar"


def fail(msg):
    print("RETARGET_FAILED " + msg)
    sys.exit(1)


def load(remap):
    """The remap turned around: this build's names → the old build's."""
    classes, members, parents = {}, {}, []
    with gzip.open(remap, "rt", encoding="utf-8") as f:
        for line in f:
            p = line.rstrip("\n").split("\t")
            if p[0] == "C": classes[p[2]] = p[1]
            elif p[0] in ("F", "M"): members[(p[0], p[4], p[5], p[6])] = (p[1], p[2], p[3])
            elif p[0] == "H": parents.append((p[1], p[2]))
    if len(set(classes.values())) != len(classes): fail("the remap isn't one to one")
    return classes, members, parents


def desc(d, classes, missing):
    def one(m):
        c = m.group(1)
        if c in classes: return "L" + classes[c] + ";"
        if not (c.startswith("java/") or c.startswith("javax/") or c.startswith("jdk/") or c.startswith("dev/")
                or c.startswith("bml/")) and bitwig_class(c): missing.add(c)
        return m.group(0)
    return re.sub(r"L([^;]+);", one, d)


BITWIG = set()
def bitwig_class(c): return c in BITWIG


def new_only_used(javap, jar, names, classes):
    """Classes of this build with no counterpart that the helper refers to, read before translation."""
    new_only = BITWIG - set(classes)
    text = subprocess.run([javap, "-v", "-p", "-cp", jar] + names, check=True, capture_output=True, text=True).stdout
    used = set()
    for m in re.finditer(r"= Class\s+\S+\s+// (\S+)", text):
        ref = m.group(1).strip('"')
        c = ref.lstrip("[")
        if c.startswith("L"): c = c[1:-1]
        elif c != ref: continue  # an array of a primitive type ("[J" is long[], not class J)
        if c in new_only: used.add(c)
    for d in re.findall(r"L([^;<>]+);", text):
        if d in new_only: used.add(d)
    return used


def check_names(javap, jar, names, classes, members, edges):
    """Every Bitwig class and member the translated helper refers to, that the old build doesn't have. A name only
    the new build has stays untranslated both ways, so the round trip can't catch it."""
    old_classes = set(classes.values())
    old_members = {(k[0], v[0], v[1], v[2]) for k, v in members.items()}
    parents = {}
    for c, p in edges: parents.setdefault(c, []).append(p)
    # This build's classes with no counterpart. The jar checked here is already in the old build's names, and a
    # name can exist in both builds for unrelated classes (6.1.10's `dmQ` has no 6.1.4 counterpart, while 6.1.4's
    # own `dmQ` is 6.1.10's `dnY`), so only a name the old build doesn't have is reported here; new_only_used()
    # checks the jar before translation, where the names are unambiguous.
    new_only = BITWIG - set(classes) - old_classes

    def bitwig(c): return c in old_classes or c in new_only

    def has(kind, owner, name, d, seen=None):
        if (kind, owner, name, d) in old_members: return True
        seen = seen or set()
        if owner in seen: return False
        seen.add(owner)
        for p in parents.get(owner, []):
            if not bitwig(p):
                if name in outside(p): return True  # declared in the JDK or libs.jar
            elif has(kind, p, name, d, seen): return True
        return False

    cache = {}
    def outside(c):
        """Member names of a JDK or libs.jar class, with its own parents'."""
        if c not in cache:
            out = subprocess.run([javap, "-p", "-cp", "/Applications/Bitwig Studio.app/Contents/Java/libs.jar",
                                  c.replace("/", ".")], capture_output=True, text=True).stdout
            found = set(re.findall(r"([A-Za-z_$][\w$]*)\s*(?:\(|;)", out))
            for sup in re.findall(r"(?:extends|implements) ([\w.$, ]+?)\s*\{", out):
                for x in sup.split(","):
                    x = x.strip().split("<")[0]
                    if x and x.replace(".", "/") != c: found |= outside(x.replace(".", "/"))
            cache[c] = found | {"<init>", "<clinit>"}
        return cache[c]

    text = subprocess.run([javap, "-v", "-p", "-cp", jar] + names, check=True, capture_output=True, text=True).stdout
    unknown = set()
    for m in re.finditer(r"= (Class|Fieldref|Methodref|InterfaceMethodref)\s+\S+\s+// (\S+)", text):
        kind, ref = m.groups()
        ref = ref.strip('"')
        if kind == "Class":
            c = ref.lstrip("[")
            if c.startswith("L"): c = c[1:-1]
            elif c != ref: continue  # an array of a primitive type ("[J" is long[], not class J)
            if c in new_only: unknown.add(c)
            continue
        owner, rest = ref.rsplit(".", 1) if "." in ref.split(":")[0] else (None, ref)
        if owner is None: continue  # a member of the class itself
        owner = owner.strip('"')
        name, d = rest.split(":", 1)
        name = name.strip("\"")
        if owner in new_only: unknown.add(owner); continue
        if owner not in old_classes: continue  # not Bitwig's
        if not has("F" if kind == "Fieldref" else "M", owner, name, d): unknown.add(owner + "." + name + d)
    for d in re.findall(r"L([^;<>]+);", text):
        if d in new_only: unknown.add(d)
    return unknown


def main():
    if len(sys.argv) != 2: fail("usage: retarget-mod.py <built mod folder>")
    folder = sys.argv[1]
    manifest_path = os.path.join(folder, "mod.json")
    manifest = json.load(open(manifest_path))
    ba = manifest["built_against"]
    key = ba["platform"].lower() + "-" + ba["bitwig_version"]
    if key == HERE_BUILD: print("RETARGET_SKIPPED built against " + HERE_BUILD); return
    pack = os.path.join(PB, "maps", HERE_BUILD + "-map1")
    import hashlib
    sha = hashlib.sha256(open(BITWIG_JAR, "rb").read()).hexdigest()
    if json.load(open(os.path.join(pack, "map.json")))["target_jar_sha256"] != sha:
        fail("the installed Bitwig isn't " + HERE_BUILD + ", which the mod is compiled against")
    builds = json.load(open(os.path.join(pack, "builds.json")))["builds"]
    if not any(b["build_key"] == key and b["architecture"].lower() == ba["architecture"].lower() for b in builds):
        fail("the map has no build " + key + " " + ba["architecture"])
    remap = os.path.join(pack, "remap", key + "__" + HERE_BUILD + ".tsv.gz")
    if not os.path.isfile(remap): fail("no remap " + remap)

    classes, members, edges = load(remap)
    BITWIG.update(classes)
    with zipfile.ZipFile(BITWIG_JAR) as z:
        BITWIG.update(n[:-6] for n in z.namelist() if n.endswith(".class"))
    missing = set()

    # mod.json: the targets' names and the bridges' descriptors
    for tid, t in manifest.get("targets", {}).items():
        if t["kind"] == "class":
            if t["class"] not in classes: missing.add(t["class"]); continue
            t["class"] = classes[t["class"]]
            continue
        k = (t["kind"][0].upper(), t["owner"], t["name"], t["descriptor"])
        if k not in members: missing.add("%s.%s%s" % (t["owner"], t["name"], t["descriptor"])); continue
        t["owner"], t["name"], t["descriptor"] = members[k]
    for h in manifest.get("hooks", []):
        b = h.get("bridge")
        if b and "descriptor" in b: b["descriptor"] = desc(b["descriptor"], classes, missing)
    for f in manifest.get("fields", []):
        f["descriptor"] = desc(f["descriptor"], classes, missing)
    if missing: fail("no counterpart in " + key + ": " + ", ".join(sorted(missing)))

    # helper.jar, with Patchbay's own remapper and the turned-around remap
    work = tempfile.mkdtemp(prefix="retarget-")
    inverse = os.path.join(work, HERE_BUILD + "__" + key + ".tsv.gz")
    with gzip.open(inverse, "wt", encoding="utf-8") as f:
        for new, old in classes.items(): f.write("C\t%s\t%s\n" % (new, old))
        old_to_new = {v: k for k, v in classes.items()}
        for c, p in edges:  # the old build's hierarchy in this build's names (close enough: used for inherited calls)
            if c in old_to_new: f.write("H\t%s\t%s\n" % (old_to_new[c], old_to_new.get(p, p)))
        for (kind, o, n, d), (oo, on, od) in members.items(): f.write("%s\t%s\t%s\t%s\t%s\t%s\t%s\n" % (kind, o, n, d, oo, on, od))
    helper = os.path.join(folder, "helper.jar")
    out = os.path.join(work, "helper.jar")
    report = os.path.join(work, "report.txt")
    java = os.path.join(JDK, "bin", "java")
    tool = os.path.join(PB, "loader", "tools", "bitwig-helper-remapper.jar")
    subprocess.run([java, "-cp", tool, "HelperBytecodeRemapper", helper, out, inverse, os.path.join(work, "none.tsv"),
                    report, manifest["mod"]["id"]], check=True, stdout=subprocess.DEVNULL)
    lines = open(report).read().splitlines()
    stats = dict(l.split("=", 1) for l in lines if "=" in l and not l.startswith(("WARNING", "REFLECTION_GAP")))
    problems = [l for l in lines if l.startswith(("WARNING", "REFLECTION_GAP"))]
    if stats.get("runtime_reflection_bridge_calls") != "0":
        fail("the helper looks Bitwig members up by name (reflection bridge needed); call them directly instead")
    if problems: fail("remapper: " + "; ".join(problems[:10]))

    # Round trip: translating back with the original remap (what Patchbay does on this Mac) must give the same classes.
    back = os.path.join(work, "back.jar")
    subprocess.run([java, "-cp", tool, "HelperBytecodeRemapper", out, back, remap, os.path.join(work, "none.tsv"),
                    os.path.join(work, "back.txt"), manifest["mod"]["id"]], check=True, stdout=subprocess.DEVNULL)
    # Compared as disassembled code and signatures: the remapper leaves old names behind as unused constants.
    with zipfile.ZipFile(helper) as a:
        names = [n[:-6].replace("/", ".") for n in a.namelist() if n.endswith(".class")]
    javap = os.path.join(JDK, "bin", "javap")
    def code(jar):
        text = subprocess.run([javap, "-c", "-p", "-s", "-constants", "-cp", jar] + names, check=True,
                              capture_output=True, text=True).stdout
        return re.sub(r"#\d+(:#\d+)?", "#", text)
    if code(helper) != code(back):
        import difflib
        diff = [l for l in difflib.unified_diff(code(helper).splitlines(), code(back).splitlines(), "built", "back", n=0,
                                                lineterm="") if l[:1] in "+-" and l[:3] not in ("+++", "---")]
        fail("translating back doesn't give the same code:\n  " + "\n  ".join(diff[:12]))
    # The remapper rewrites every Utf8 constant that parses as a type signature, string literals included: the text
    # "Loop: ..." is "L" + class oop + ":" and came out as "LfBe: ...". Translating back restores it, so the round
    # trip can't see it; compare the literals themselves.
    def literals(jar):
        return sorted(re.findall(r"// String (.*)", code(jar)))
    changed = sorted(set(literals(helper)) - set(literals(out)))
    if changed: fail("the remapper changed string literals (reword them so they don't read as L<class>: or "
                     "L<class>;): " + "; ".join(s[:60] for s in changed[:5]))
    with zipfile.ZipFile(out) as z:
        if any("bridge" in n for n in z.namelist()): fail("the remapper added its reflection bridge")
    unknown = check_names(javap, out, names, classes, members, edges) | new_only_used(javap, helper, names, classes)
    if unknown: fail("only in " + HERE_BUILD + ", not in " + key + ": " + ", ".join(sorted(unknown)[:20]))

    shutil.copyfile(out, helper)
    json.dump(manifest, open(manifest_path, "w"), indent=2)
    shutil.rmtree(work)
    print("RETARGET_OK %s -> %s (%s types, %s methods, %s fields translated; round trip identical)" % (
        HERE_BUILD, key, stats.get("type_references_translated"), stats.get("method_names_translated"),
        stats.get("field_names_translated")))


main()
