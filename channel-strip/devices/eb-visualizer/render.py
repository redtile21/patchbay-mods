"""Renders the five shader displays from the device's own DSP output (test_dsp.py's C build), without Bitwig's native
plots. Run: uv run --with numpy --with skia-python python render.py out.png"""
import struct, sys
import numpy as np, skia
import test_dsp as t
from pathlib import Path
F = (t.HERE.parent / "eb-unit" / "frame.sksl").read_text()


def effect(name):
    text = (t.HERE / f"{name}.sksl").read_text()
    if not name.startswith(("sono", "trail")):
        text = F + text
    e = skia.RuntimeEffect.MakeForShader("uniform float3 iResolution;\n" + text)
    e = e[0] if isinstance(e, tuple) else getattr(e, "effect", e)
    return e, text.count("uniform float4")


def draw(c, name, vecs, w=408, h=368):
    e, n = effect(name)
    v = [w, h, 1, *np.concatenate([np.ravel(vecs), np.zeros(12)])[:4 * n].tolist()]
    c.drawRect(skia.Rect.MakeWH(w, h), skia.Paint(Shader=e.makeShader(skia.Data.MakeWithCopy(struct.pack(f"<{len(v)}f", *v)))))


sr, n = t.SR, 4 * t.SR
q = np.arange(n) / sr
rng = np.random.default_rng(3)
beat = (q * 2) % 1
kick = np.sin(2 * np.pi * (50 * beat + 12 * (1 - np.exp(-beat * 30)))) * np.exp(-beat * 6) * .7
notes = 220 * 2 ** (np.array([0, 3, 7, 10, 12, 7])[(q * 2).astype(int) % 6] / 12)
ph = 2 * np.pi * np.cumsum(notes) / sr
pad = sum(np.sin(k * ph) / k for k in range(1, 8)) * .12
hat = np.diff(rng.normal(0, 1, (n + 1, 2)), axis=0) * (np.exp(-((q * 4 + .5) % 1) * 18) * .05)[:, None]
wide = np.stack([np.sin(2 * np.pi * 660 * q), np.sin(2 * np.pi * 660 * q + 2 * q)], 1) * .06
x = np.stack([kick + pad * 1.1, kick + pad * .8], 1) + hat + wide
o, ns, tr = t.run(x)
s = skia.Surface(5 * 418, 368)
c = s.getCanvas(); c.clear(0xff15161a)
last = o[-1]
for k, layers in enumerate([[("glow", last[16:24])],
                            [("sono", i) for i in range(t.GROUPS * t.COLS)] + [("axis", [])],
                            [("grid", last[0:4])],
                            [("scope", last[24:28])] + [(f"trail{i}", tr[12 * i:12 * i + 12]) for i in range(t.TRAILS - 1, -1, -1)],
                            [("field", last[4:12])]]):
    c.save(); c.translate(418 * k, 0)
    for name, v in layers:
        if name != "sono":
            draw(c, name, v)
            continue
        c.save()     # 5 x 7 grid units of 8 px, drawn one larger all round, from the right edge and up from the time marks
        c.translate(408 - 40 * (v // t.GROUPS + 1) - 8, 344 - 56 * (v % t.GROUPS + 1) - 8)
        draw(c, name, ns[12 * v:12 * v + 12], 56, 72)
        c.restore()
    c.restore()
s.makeImageSnapshot().save(sys.argv[1])
