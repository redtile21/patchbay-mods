"""Write transient.nitro (EB Transient 1.0) from transient.nitro.tmpl with ref.py's constants. Run: uv run -q --with numpy python gen.py"""
import sys
from pathlib import Path
HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import ref

MAGIC = 715334


def fx(v):
    s = f"{v:.12f}".rstrip("0")
    return s + "0" if s.endswith(".") else s


S = ref.SPEEDS
subs = {"@MAGIC@": str(MAGIC), "@LAT@": str(ref.LAT), "@BOX@": str(ref.LAT + 1), "@BLOCKS@": str(ref.BLOCKS),
        "@HALF@": str(ref.BLOCKS // 2), "@CB@": str(ref.CB), "@CN@": str(ref.CN), "@MAX@": fx(ref.MAX_BOOST),
        "@CEIL_OFF@": fx(ref.CEIL_OFF), "@CAP_REL@": fx(ref.CAP_REL_S), "@GLIDE@": fx(ref.GLIDE_S),
        "@WINDOW@": fx(ref.WINDOW_S), "@EVERY@": "32",
        **{f"@A{i}@": fx(S[i][0]) for i in range(3)}, **{f"@R{i}@": fx(S[i][1]) for i in range(3)}}
src = (HERE / "transient.nitro.tmpl").read_text()
for k, v in subs.items():
    src = src.replace(k, v)
assert "@" not in src
(HERE / "transient.nitro").write_text(src)
print("wrote transient.nitro")
