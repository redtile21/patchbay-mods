"""Write deesser.nitro (EB De-esser 1.0) from deesser.nitro.tmpl with ref.py's constants. Run: uv run -q --with numpy python gen.py"""
import math, sys
from pathlib import Path
HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import ref

MAGIC = 715323


def fx(v):
    s = f"{v:.12f}".rstrip("0")
    return s + "0" if s.endswith(".") else s


subs = {"@MAGIC@": str(MAGIC), "@K@": fx(1.0 / ref.Q), "@ATT@": fx(ref.ATT_S), "@SIBR@": fx(ref.SIB_REL_S),
        "@FULLR@": fx(ref.FULL_REL_S), "@GLIDE@": fx(ref.GLIDE_S), "@SLOPE@": fx(ref.SLOPE), "@FLOOR@": fx(ref.FLOOR),
        "@REFDB@": fx(ref.REF_DB), "@REF@": fx(10 ** (ref.REF_DB / 20)),
        **{f"@LN{v}@": fx(math.log(v)) for v in (2000, 6000, 12000)}}
src = (HERE / "deesser.nitro.tmpl").read_text()
for k, v in subs.items():
    src = src.replace(k, v)
assert "@" not in src
(HERE / "deesser.nitro").write_text(src)
print("wrote deesser.nitro")
