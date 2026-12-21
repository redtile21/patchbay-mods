"""Preview a unit's hardware panel without Bitwig: the display shader, a stand-in for the native value arcs, the
faceplate, pointers and lamps, put together as the panel does.

    uv run -q --with skia-python --with numpy --with pillow python render_retro.py ../eb-gain out.png [scale] [IDENT=value ...]

Display values: low=a,b,c,d and medium=a,b,c,d (0..1 as the unit's Nitro sends them).
"""
import base64, importlib.util, io, math, os, re, sys
from pathlib import Path
import skia
from PIL import Image, ImageDraw, ImageFont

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

extra = SPEC["shared_frame"] if isinstance(SPEC.get("shared_frame"), str) else None
src = "uniform float3 iResolution;\n" + (HERE / "frame.sksl").read_text() + ((HERE / extra).read_text() if extra else "") + (unit / "panel.sksl").read_text()
eff = skia.RuntimeEffect.MakeForShader(src)
eff = eff[0] if isinstance(eff, tuple) else eff
for x, y, w, h in tuple(conf[k] for k in ("window",) if k in conf) + tuple(conf.get("extra_windows", ())):
    b = skia.RuntimeShaderBuilder(eff)
    pw, ph = round(w * u), round(h * u)
    b.setUniform("iResolution", skia.V3(pw, ph, 1))
    for name, key, d in (("audioLow", "low", ".62,.70,.80,.84"), ("audioMedium", "medium", ".5,.5,.5,0")):
        if re.search(rf"uniform float4 {name};", src):
            b.setUniform(name, [float(v) for v in given.get(key, d).split(",")])
    surf = skia.Surface(pw, ph)
    p = skia.Paint(); p.setShader(b.makeShader()); surf.getCanvas().drawRect(skia.Rect.MakeWH(pw, ph), p)
    img.paste(Image.fromarray(surf.makeImageSnapshot().toarray(colorType=skia.kRGBA_8888_ColorType)), (round(x * u), round(y * u)))

# stand-ins for Bitwig's own items: the history's scope lines and the dropdowns
d = ImageDraw.Draw(img)
if SPEC.get("history"):
    hh = SPEC["history"]
    hx, hy = conf["window"][0] + hh["x"], conf["window"][1] + hh["y"]
    COL = {0: (217, 46, 36), 1: (255, 131, 10), 8: (190, 190, 190)}
    beat = lambda t: math.exp(-((t * 11) % 1) * 3.2)
    for f, c in ((lambda t: .30 + .42 * beat(t), hh["colors"][0]), (lambda t: .30 + .34 * beat(t) ** .8, hh["colors"][1]), (lambda t: 1 - .10 * beat(t + .004), hh["colors"][2])):
        pts = [((hx + hh["w"] * i / 600) * u, (hy + hh["h"] * (1 - f(i / 600))) * u) for i in range(601)]
        d.line(pts, fill=(*COL.get(c, (200, 200, 200)), 255), width=max(1, round(u * .18)))
for ident, c in conf.get("choosers", {}).items():
    x, y, w, h = (q * u for q in c["rect"])
    d.rounded_rectangle((x, y, x + w, y + h), u * .4, fill=(84, 84, 84, 255))
    ch = next(q for q in SPEC["choices"] if q[1] == ident)
    d.text((x + w / 2 - u, y + h / 2), ch[2][int(given.get(ident, ch[3]))], fill=(235, 235, 235, 255), anchor="mm", font=ImageFont.truetype("/System/Library/Fonts/Helvetica.ttc", u * 2.9))
    d.polygon([(x + w - 2.6 * u, y + h / 2 - .4 * u), (x + w - 1.2 * u, y + h / 2 - .4 * u), (x + w - 1.9 * u, y + h / 2 + .5 * u)], fill=(170, 170, 170, 255))

d = ImageDraw.Draw(img)
vals = {}
# stepped knobs (a choice with a knob) as decimals over their indices
STEPPED = {c[1]: len(c[2]) for c in SPEC["choices"] if c[1] in conf["knobs"]}
KNOBBED = list(SPEC["decimals"]) + [(c[0], c[1], 0, len(c[2]) - 1, c[3]) for c in SPEC["choices"] if c[1] in STEPPED]
for dec in KNOBBED:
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
for dec in KNOBBED:
    k = conf["knobs"][dec[1]]
    n = STEPPED.get(dec[1], retro.STEPS)
    for x0, y0, x1, y1, w, c in retro.pointer_lines(k["size"], round(vals[dec[1]] * (n - 1)), n):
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
