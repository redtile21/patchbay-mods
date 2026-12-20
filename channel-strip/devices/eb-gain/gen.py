"""Write eb_gain.nitro (EB Gain 1.0) from eb_gain.nitro.tmpl with ref.py's constants. Run: uv run -q --with numpy python gen.py"""
import math, sys
from pathlib import Path
HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import ref

MAGIC = 715401


def fx(v):
    s = f"{v:.12f}".rstrip("0")
    return s + "0" if s.endswith(".") else s


subs = {"@MAGIC@": str(MAGIC), "@GLIDE@": fx(ref.GLIDE_S), "@DC_HZ@": fx(ref.DC_HZ), "@K@": fx(ref.K),
        "@LNOFF@": fx(math.log(ref.BASS_OFF)), "@LN20@": fx(math.log(20)), "@LN500@": fx(math.log(500))}
src = (HERE / "eb_gain.nitro.tmpl").read_text()
for k, v in subs.items():
    src = src.replace(k, v)
assert "@" not in src
(HERE / "eb_gain.nitro").write_text(src)
print("wrote eb_gain.nitro")
