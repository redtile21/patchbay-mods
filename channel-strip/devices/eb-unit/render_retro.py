"""Preview a unit's hardware panel without Bitwig: the display shader, a stand-in for the native value arcs, the
faceplate, pointers and lamps, put together as the panel does.

    uv run -q --with skia-python --with numpy --with pillow python render_retro.py ../eb-gain out.png [scale] [IDENT=value ...]

Display values: low=a,b,c,d and medium=a,b,c,d (0..1 as the unit's Nitro sends them).
"""
import base64, importlib.util, io, math, os, re, sys
from pathlib import Path
import skia
from PIL import Image, ImageDraw

HERE = Path(__file__).resolve().parent
BP = Path(os.environ.get("BLUEPRINT", Path.home() / "dev/bitwig-devices-blueprint"))
sys.path[:0] = [str(BP), str(BP / "tools/nitro_ast/src")]
import devices.common
devices.common.__path__ = [str(HERE.parent / "common"), *devices.common.__path__]   # the project's own sources first
from devices.common import retro

unit, out = Path(sys.argv[1]), sys.argv[2]
rest = sys.argv[3:]
scale = float(rest.pop(0)) if rest and "=" not in rest[0] else 12
given = dict(a.split("=") for a in rest)
s_ = importlib.util.spec_from_file_location("spec", unit / "spec.py"); m = importlib.util.module_from_spec(s_); s_.loader.exec_module(m)
SPEC, conf = m.SPEC, m.SPEC["retro"]
K = 4                                # oversampled, then reduced
u = scale * K if scale < 12 else scale
W, H = round(conf["width"] * u), round(53 * u)
img = Image.new("RGBA", (W, H), (10, 12, 13, 255))

x, y, w, h = conf["window"]
src = "uniform float3 iResolution;\n" + (HERE / "frame.sksl").read_text() + (unit / "panel.sksl").read_text()
eff = skia.RuntimeEffect.MakeForShader(src)
eff = eff[0] if isinstance(eff, tuple) else eff
b = skia.RuntimeShaderBuilder(eff)
pw, ph = round(w * u), round(h * u)
b.setUniform("iResolution", skia.V3(pw, ph, 1))
for name, key, d in (("audioLow", "low", ".62,.70,.80,.84"), ("audioMedium", "medium", ".5,.5,.5,0")):
    if re.search(rf"uniform float4 {name};", src):
        b.setUniform(name, [float(v) for v in given.get(key, d).split(",")])
surf = skia.Surface(pw, ph)
p = skia.Paint(); p.setShader(b.makeShader()); surf.getCanvas().drawRect(skia.Rect.MakeWH(pw, ph), p)
img.paste(Image.fromarray(surf.makeImageSnapshot().toarray(colorType=skia.kRGBA_8888_ColorType)), (round(x * u), round(y * u)))

d = ImageDraw.Draw(img)
vals = {}
for dec in SPEC["decimals"]:
    k, g = conf["knobs"][dec[1]], retro.KNOBS[conf["knobs"][dec[1]]["size"]]
    v = float(given.get(dec[1], dec[4])); t = (v - dec[2]) / (dec[3] - dec[2]); vals[dec[1]] = t
    t0 = .5 if dec[2] < 0 < dec[3] else 0
    cx, cy, r = (k["x"] + g["cx"]) * u, (k["y"] + g["cy"]) * u, g["arc"][1] * u
    wd = round((g["arc"][1] - g["arc"][0]) * u)
    box = (cx - r, cy - r, cx + r, cy + r)
    d.arc(box, 135, 405, fill=(38, 38, 38, 255), width=wd)
    a, b_ = sorted((t0, t))
    if b_ > a: d.arc(box, 135 + 270 * a, 135 + 270 * b_, fill=(245, 128, 35, 255), width=wd)


def over(png, x, y, w, h):
    im = Image.open(io.BytesIO(png)).resize((round(w * u), round(h * u)), Image.Resampling.LANCZOS)
    full = Image.new("RGBA", img.size); full.paste(im, (round(x * u), round(y * u))); img.alpha_composite(full)


face = retro._face(conf)
over(face, 0, 0, conf["width"], 53)
for k in conf["knobs"].values():
    over(retro._knob_png(k["size"]), k["x"], k["y"], retro.KNOBS[k["size"]]["w"], retro.KNOBS[k["size"]]["h"])
d = ImageDraw.Draw(img)
for dec in SPEC["decimals"]:
    k = conf["knobs"][dec[1]]
    for x0, y0, x1, y1, w, c in retro.pointer_lines(k["size"], round(vals[dec[1]] * (retro.STEPS - 1))):
        q = [(k["x"] + x0) * u, (k["y"] + y0) * u, (k["x"] + x1) * u, (k["y"] + y1) * u]
        d.line(q, fill=c, width=round(w * u))
        for i in (0, 2):
            d.ellipse((q[i] - w * u / 2, q[i + 1] - w * u / 2, q[i] + w * u / 2, q[i + 1] + w * u / 2), fill=c)
for ident, l in conf.get("lamps", {}).items():
    if given.get(ident) == "1":
        over(retro._lit_png(), l["at"][0] - 4.5, l["at"][1] - 4.5, 9, 9)
if scale < 12:
    img = img.resize((round(W / K), round(H / K)), Image.Resampling.BOX)
img.convert("RGB").save(out)
print("rendered", out, img.size, "faceplate", len(face) // 1024, "KB")
