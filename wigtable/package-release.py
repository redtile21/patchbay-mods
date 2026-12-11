"""Windows counterpart of ../package-mod.sh: python package-release.py <mod-dir> writes <mod-dir>/releases/<id>-<version>.zip, one top folder
<id>/ holding the built mod (out/<id>), src/, build.json and SHA256SUMS.txt."""
import hashlib, json, shutil, sys, zipfile
from pathlib import Path

mod = Path(sys.argv[1]).resolve()
manifest = json.loads((mod / "mod.json").read_text(encoding="utf-8"))
mid, ver = manifest["mod"]["id"], manifest["mod"]["version"]
assert mod.name == mid, f"folder {mod.name} is not the mod id {mid}"

stage = mod / "build" / "package"
shutil.rmtree(stage, ignore_errors=True)
top = stage / mid
shutil.copytree(mod / "out" / mid, top)
shutil.copytree(mod / "src", top / "src")
shutil.copy2(mod / "build.json", top / "build.json")

packaged = json.loads((top / "mod.json").read_text(encoding="utf-8"))
for k in ("mod", "built_against", "requires"):
    assert manifest.get(k) == packaged.get(k), f"PACKAGE_FAILED: {k} differs between repo and packaged mod.json"

# No Bitwig code in the helper jar: only our own package.
with zipfile.ZipFile(top / "helper.jar") as j:
    foreign = [n for n in j.namelist() if n.endswith(".class") and not n.startswith("dev/redtile21/")]
    assert not foreign, f"PACKAGE_FAILED: foreign classes in helper.jar: {foreign[:5]}"

files = sorted(p for p in top.rglob("*") if p.is_file() and p.name != "SHA256SUMS.txt")
lines = [f"{hashlib.sha256(p.read_bytes()).hexdigest()}  {p.relative_to(top).as_posix()}" for p in files]
(top / "SHA256SUMS.txt").write_text("\n".join(lines) + "\n", encoding="utf-8", newline="\n")

rel = mod / "releases"
rel.mkdir(exist_ok=True)
for old in rel.glob(f"{mid}-*.zip"):
    old.unlink()
out = rel / f"{mid}-{ver}.zip"
with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
    entries = sorted(p for p in top.rglob("*"))
    z.write(top, f"{mid}/")
    for p in entries:
        arc = f"{mid}/{p.relative_to(top).as_posix()}" + ("/" if p.is_dir() else "")
        z.write(p, arc)
print("PACKAGE_OK", out, len(files) + 1, "files")
