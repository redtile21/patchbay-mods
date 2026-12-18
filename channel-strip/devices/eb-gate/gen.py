"""Write gate.nitro (EB Gate 1.0) from gate.nitro.tmpl with ref.py's constants. Run: python3 gen.py"""
import math, sys
from pathlib import Path
HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import ref

MAGIC = 715312


def fx(v):
    s = f"{v:.12f}".rstrip("0")
    return s + "0" if s.endswith(".") else s


subs = {"@MAGIC@": str(MAGIC), "@LAT@": str(ref.LAT), "@HOLD_S@": fx(ref.HOLD_S), "@DECAY_S@": fx(ref.DECAY_S),
        "@HPF_OFF@": fx(ref.HPF_OFF), "@LN10@": fx(math.log(10.0)), "@LN500@": fx(math.log(500.0))}
src = (HERE / "gate.nitro.tmpl").read_text()
for k, v in subs.items():
    src = src.replace(k, v)
assert "@" not in src
(HERE / "gate.nitro").write_text(src)
print("wrote gate.nitro")
