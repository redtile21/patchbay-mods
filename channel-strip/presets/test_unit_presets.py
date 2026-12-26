"""Measure the single units' presets with the units' own Nitro code, run as C (common/nitro_c.py).

    uv run -q --with numpy --with scipy python test_unit_presets.py

Loudness (BS.1770 K-weighting) of the result against the source: Compressor, EQ and Saturation presets within 1 dB; the
Limiter's keep true peaks under 0 dBTP, also with 12 dB more going in (measured at 8x, finer than a meter's 4x; white noise and
the clipping of Punchy and Loud pass the ceiling itself by some tenths: audit L6). Values must be inside the controls' ranges.
"""
import math
import sys
from pathlib import Path

import numpy as np

from unit_presets import FOR, PRESETS

HERE = Path(__file__).resolve().parent
DEV = HERE.parent / "devices"
sys.path.insert(0, str(DEV / "common"))
import nitro_c  # noqa: E402

SR, SECS = 48000, 5
FAILS = []


def check(name, ok, detail):
    print(f"  {'ok  ' if ok else 'FAIL'} {name:15s} {detail}")
    if not ok:
        FAILS.append(name)


def source(kind):
    rng = np.random.default_rng(3)
    n = SR * SECS
    t = np.arange(n) / SR
    drums, bass, voice = np.zeros(n), np.zeros(n), np.zeros(n)
    for i, s in enumerate(np.arange(0, SECS, 0.25)):
        k = t >= s
        u = t[k] - s
        if i % 2 == 0:
            drums[k] += np.exp(-u * 18) * np.sin(2 * np.pi * (48 * u + 3 * (1 - np.exp(-u * 40))))
        if i % 4 == 2:
            drums[k] += np.exp(-u * 22) * (0.5 * rng.standard_normal(k.sum()) + 0.5 * np.sin(2 * np.pi * 190 * u))
        drums[k] += 0.12 * np.exp(-u * 60) * np.diff(rng.standard_normal(k.sum() + 1))
        f = (55, 55, 82.4, 65.4)[i // 4 % 4]
        g = np.exp(-u * 5) * (0.6 + 0.4 * rng.random()) * np.clip(np.minimum(u / .005, (.245 - u) / .01), 0, 1)
        bass[k] += g * sum(np.sin(2 * np.pi * f * h * u) / h ** 1.3 for h in range(1, 12))
    for s, d, a in ((0.1, .5, 1), (.7, .3, .4), (1.2, .8, .8), (2.2, .4, .3), (2.8, .7, 1), (3.7, .5, .55), (4.4, .5, .9)):
        env = np.clip(np.minimum((t - s) / .03, (s + d - t) / .08), 0, 1) * a
        ph = 2 * np.pi * np.cumsum(180 * (1 + .02 * np.sin(2 * np.pi * 5 * t))) / SR
        voice += env * sum(np.sin(h * ph) * (math.exp(-((h * 180 - 600) / 350) ** 2) + .4 * math.exp(-((h * 180 - 2600) / 700) ** 2) + .15 / h)
                           for h in range(1, 40))
        voice += .05 * np.clip((t - s) / .01, 0, 1) * np.clip((s + .07 - t) / .02, 0, 1) * a * rng.standard_normal(n)
    pad = sum(np.sin(2 * np.pi * f * t + f) / math.sqrt(f) for f in (220, 277, 330, 440, 660, 1320, 2640, 5280))
    parts = {"drums": drums, "bass": bass, "voice": voice}
    x = parts[kind] if kind in parts else .9 * drums / abs(drums).max() + .5 * bass / abs(bass).max() + .4 * voice / abs(voice).max() + .25 * pad / abs(pad).max()
    x = np.stack([x, .9 * x + .1 * np.roll(x, 200)], 1)
    return x / np.abs(x).max() * 0.5


def loudness(v):
    v = v[SR:]
    f = np.fft.rfftfreq(len(v), 1 / SR)
    s = 1j * np.tan(np.pi * f / SR)
    k = math.tan(math.pi * 1681.9744509555319 / SR)
    h = (1.584864701130855 * s * s + 1.2587209302325581 * k / .7071752369554196 * s + k * k) / (s * s + k / .7071752369554196 * s + k * k)
    k = math.tan(math.pi * 38.13547087613982 / SR)
    h = h * s * s / (s * s + k / .5003270373253953 * s + k * k)
    p = np.abs(np.fft.rfft(v, axis=0) * h[:, None]) ** 2
    return 10 * math.log10(p[1:].sum() * 2 / len(v) ** 2 + 1e-20) - .691


def true_peak_db(v):
    from scipy.signal import resample_poly
    return 20 * math.log10(np.abs(resample_poly(v[SR // 5:], 8, 1, axis=0)).max())


def controls(spec, values):
    """Port values from a recipe, checked against the spec."""
    left, out = dict(values), {}
    for d in spec["decimals"]:
        log = d[1] in spec.get("log_params", ())
        v = left.pop(d[1], None)
        v = d[4] if v is None else math.log(v) if log else v
        assert d[2] - 1e-9 <= v <= d[3] + 1e-9, (d[1], v)
        out[d[7]] = float(v)
    for c in spec["choices"]:
        v = left.pop(c[1], c[2][c[3]])
        out[c[5]] = c[2].index(v)
    for t in spec.get("toggles", ()):
        out[t[4]] = left.pop(t[1], t[2])
    assert not left, f"no control {sorted(left)}"
    return out


def main():
    sources = {k: source(k) for k in ("mix", "drums", "bass", "voice")}
    for unit, presets in PRESETS.items():
        d = DEV / f"eb-{unit.lower()}"
        ns = {}
        exec((d / "spec.py").read_text(), ns)
        dsp = nitro_c.Unit((d / f"{unit.lower()}.nitro").read_text())
        print(unit)
        for name, values in presets.items():
            kind = FOR.get(name, "mix")
            x = sources[kind]
            y = np.asarray(dsp.run(x, float(SR), **controls(ns["SPEC"], values))[0], float)
            if "MAKEUP" in values:       # how much it holds down: the presets must do something, and not too much
                plain = np.asarray(dsp.run(x, float(SR), **controls(ns["SPEC"], {**values, "MAKEUP": 0, "MIX": 100}))[0], float)
                gr = loudness(x) - loudness(plain)
                check(name, 1.0 <= gr <= 14.0, f"reduces by {gr:.1f} LU")
            assert np.isfinite(y).all(), name
            lu = loudness(y) - loudness(x)
            tp = true_peak_db(y)
            if unit == "Limiter":
                hot = true_peak_db(np.asarray(dsp.run(4 * x, float(SR), **controls(ns["SPEC"], values))[0], float))
                check(name, max(tp, hot) < 0.0, f"{kind:5s} true peak {tp:+.2f} dBTP, {hot:+.2f} with 12 dB more in, ceiling {values['CEILING']}, loudness {lu:+.1f} LU")
            else:
                check(name, abs(lu) <= 1.0, f"{kind:5s} loudness {lu:+.1f} LU, true peak {tp:+.1f} dBTP, crest {tp - loudness(y) - true_peak_db(x) + loudness(x):+.1f} dB")
    print("TESTS_FAILED " + ", ".join(FAILS) if FAILS else "TESTS_OK")
    sys.exit(bool(FAILS))


if __name__ == "__main__":
    main()
