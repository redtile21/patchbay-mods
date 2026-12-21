"""Write EB BlackStrip's character, meter and learn Nitro from their .tmpl with ref.py's constants.
Run: uv run -q --with numpy python gen.py"""
import sys
from pathlib import Path
HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import ref
from ref import hb


def fx(v):
    s = f"{v:.12f}".rstrip("0")
    return s + "0" if s.endswith(".") else s


V, IN = "f32<2>", " " * 16
subs = {"@GLIDE@": fx(ref.GLIDE_S), "@WARM@": str(ref.WARM), "@DECL@": hb.decl("osu", V) + hb.decl("osd", V),
        "@RESET@": hb.reset("osu", IN + "    ") + hb.reset("osd", IN + "    "),
        "@UP@": hb.up("osu", "x", IN, V), "@DOWN@": hb.down("osd", "sat_o", "sat_e", IN, V),
        "@SUB@": fx(ref.SUB_S), "@SUBS_M@": str(ref.SUBS_M), "@SUBS_S@": str(ref.SUBS_S), "@SUBS_S1@": str(ref.SUBS_S - 1),
        "@TAPS@": str(ref.TAPS), "@BLOCKS@": str(ref.LEARN_BLOCKS),
        "@GATE@": fx(ref.GATE),
        "@SHIFT@": "".join(f"        h{i} = h{i - 1};\n" for i in range(ref.TAPS - 1, 1, -1)) + "        h1 = x;\n"}
for n, (d, b, f, lo) in ref.VOICE.items():
    subs |= {f"@D{n}@": fx(d), f"@B{n}@": fx(b), f"@HC{n}@": fx(f), f"@L{n}@": fx(lo)}
for n, row in enumerate(ref.tp_coefs(), 1):
    subs[f"@TP{n}@"] = " + ".join(f"{'x' if k == 0 else f'h{k}'} * ({fx(c)})" for k, c in enumerate(row))
for name, magic in (("character", 551301), ("meter", 551302), ("learn", 551304)):
    src = (HERE / f"{name}.nitro.tmpl").read_text()
    for k, v in (subs | {"@MAGIC@": str(magic)}).items():
        src = src.replace(k, v)
    assert "@" not in src, name
    (HERE / f"{name}.nitro").write_text(src)
print("wrote character.nitro, meter.nitro, learn.nitro")
