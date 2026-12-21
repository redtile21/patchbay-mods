"""Checks of ref.py (EB Clipper 1.0) against 0.9 and against what it promises.

Run: uv run -q --with numpy --with scipy python test_dsp.py [all|<test> ...]
"""
from __future__ import annotations

import math
import sys

import numpy as np
from scipy.signal import lfilter
from scipy.signal.windows import blackmanharris

import ref

SR = 48000.0
FAILS = []


def check(ok, what):
    print(("  ok    " if ok else "  FAIL  ") + what)
    if not ok:
        FAILS.append(what)


def db(v):
    return 20 * math.log10(max(float(v), 1e-30))


def sine(f, amp, n=1 << 15, sr=SR):
    return amp * np.sin(2 * np.pi * f * np.arange(n) / sr)


def drums(n=1 << 16, seed=3):
    """A drum-like test signal: decaying noise bursts and low thumps, peaks at 0 dBFS."""
    rng = np.random.default_rng(seed)
    x = np.zeros(n)
    for s in range(0, n - 6000, 6000):
        env = np.exp(-np.arange(6000) / rng.uniform(300, 1500))
        thump = np.sin(2 * np.pi * rng.uniform(50, 90) * np.arange(6000) / SR)
        x[s:s + 6000] += env * (rng.uniform(0.3, 1) * thump + rng.uniform(0.1, 0.7) * rng.standard_normal(6000))
    return x / np.abs(x).max()


# ---- 0.9, for comparison: base rate or 2x with the old half-band, no ADAA, no exact ceiling

OLD_COEFS = (0.040633460924, 0.150505129023, 0.300757055992, 0.460774504961, 0.609524314896, 0.738503841119,
             0.849223810392, 0.949742783705)


def old(x, ing=0.0, ceiling=-1.0, softness=30.0, tilt=0.0, os=False):
    c, t = ref.knee(ceiling, softness)
    v = x * ref.dbgain(ing)
    n = len(x)
    pre, post = ref.tilt_coefs(np.full(n, tilt), SR)
    vt = ref.tv_filter(v, *pre)
    if os:
        y = ref.down2(ref.curve(ref.up2(vt, OLD_COEFS), c, t), OLD_COEFS)
    else:
        y = ref.curve(vt, c, t)
    return ref.tv_filter(y, *post)


def spectrum(y, sr=SR):
    y = y[len(y) // 4:]
    w = blackmanharris(len(y))
    s = np.abs(np.fft.rfft(y * w)) / np.sum(w) * 2
    return np.fft.rfftfreq(len(y), 1 / sr), s


def alias_db(y, f0, sr=SR):
    """The strongest component that isn't a harmonic of f0 (within 3 bins), relative to the fundamental."""
    f, s = spectrum(y, sr)
    df = f[1]
    harm = np.zeros(len(f), bool)
    for h in range(1, int(sr / 2 / f0) + 1):
        harm |= np.abs(f - h * f0) <= 8 * df
    harm |= f < 20
    fund = s[np.abs(f - f0) <= 8 * df].max()
    return db(s[~harm].max() / fund)


# ---- tests

def test_latency():
    print("latency: group delay of each Quality against the declared LATENCY")
    for q in (0, 1):
        g = ref.group_delay(q)
        print(f"    {ref.QUALITY[q]}x: {g:.3f} samples")
        check(abs(g - ref.LATENCY) < 0.6, f"{ref.QUALITY[q]}x group delay within 0.6 of {ref.LATENCY}")


def test_flat():
    print("flat: below the knee the wet path is the dry path, flat to 19 kHz")
    for q in (0, 1):
        n = 1 << 14
        imp = np.zeros(n)
        imp[0] = 1.0
        h = ref.dry_engine(imp, q)
        H = np.abs(np.fft.rfft(h))
        f = np.fft.rfftfreq(n, 1 / SR)
        sel = (f > 20) & (f < 19000)
        dev = np.abs(20 * np.log10(H[sel])).max()
        print(f"    {ref.QUALITY[q]}x: worst {dev:.3f} dB")
        check(dev < 0.1, f"{ref.QUALITY[q]}x flat within 0.1 dB")


def test_ceiling():
    print("ceiling: how far sample peaks pass the Ceiling (the clip level, not a true ceiling), against 0.9 at 2x")
    x = drums()
    for tl in (-12.0, 0.0, 12.0):
        wo, wn = -99.0, -99.0
        for ing in (6.0, 12.0, 24.0):
            for soft in (0.0, 30.0, 100.0):
                for q in (0, 1):
                    y = ref.process(x, input=ing, softness=soft, tilt=tl, quality=q)
                    wn = max(wn, db(np.abs(y[2000:]).max()))
                wo = max(wo, db(np.abs(old(x, ing, softness=soft, tilt=tl, os=True)).max()))
        print(f"    Tilt {tl:+g}: 0.9 up to {wo:+.2f} dBFS, 1.0 up to {wn:+.2f} dBFS (Ceiling -1)")
        # The steeper first half-band keeps more of the top (to about 23 kHz, 0.9's to about 21), and the highs it keeps
        # add to the peaks of a clipped noise burst: up to 0.8 dB more than 0.9 with no Tilt.
        check(wn <= wo + 1.0, f"Tilt {tl:+g}: no further over than 0.9 (+1 dB)")


def test_alias():
    print("alias: 3,997 Hz at -6 dBFS, strongest inharmonic component")
    x = sine(3997.0, 0.5)
    for ing, soft, tl in ((12.0, 0.0, 0.0), (12.0, 30.0, 0.0), (24.0, 0.0, 0.0), (12.0, 30.0, -12.0), (12.0, 30.0, 12.0)):
        a0 = alias_db(old(x, ing, softness=soft, tilt=tl), 3997.0)
        a1 = alias_db(old(x, ing, softness=soft, tilt=tl, os=True), 3997.0)
        r = [alias_db(ref.process(x, input=ing, softness=soft, tilt=tl, quality=q), 3997.0) for q in (0, 1)]
        what = f"Input +{ing:g}, Softness {soft:g}, Tilt {tl:+g}"
        print(f"    {what}: 0.9 {a0:6.1f} (1x) {a1:6.1f} (2x) | 1.0 {r[0]:6.1f} (2x) {r[1]:6.1f} (4x) dB")
        check(r[0] < a1 - 10, f"{what}: 1.0 at 2x at least 10 dB under 0.9's 2x")
        check(r[1] < r[0] - 10, f"{what}: 4x at least 10 dB under 2x")


def test_adaa():
    print("adaa: the integral against numeric quadrature, and ADAA1 on a slow ramp against the curve")
    rng = np.random.default_rng(1)
    worst = 0.0
    for c, t in ((0.9, 0.9), (0.9, 0.5), (0.3, 0.075), (1.0, 0.25)):
        lo = rng.uniform(-6, 6, 400)
        hi = lo + rng.uniform(0, 3, 400)
        got = ref.integral(lo, hi, c, t)
        for a, b, g in zip(lo, hi, got):
            xs = np.linspace(a, b, 4001)
            want = np.trapezoid(ref.curve(xs, c, t), xs)
            worst = max(worst, abs(g - want))
    check(worst < 1e-6, f"integral matches quadrature (worst {worst:.2e})")
    u = np.linspace(-3, 3, 20001)
    y = ref.adaa1(u, np.full_like(u, 0.9), np.full_like(u, 0.5), prev=u[0])
    mid = ref.curve(0.5 * (u + np.concatenate([[u[0]], u[:-1]])), 0.9, 0.5)
    e = np.abs(y - mid)[1:].max()
    check(e < 1e-6, f"ADAA1 on a slow ramp is the curve at the midpoint (worst {e:.2e})")


def f32_integral(lo, hi, c, t):
    """ref.integral in f32 arithmetic, as the Nitro does it (scalar)."""
    f = np.float32
    lo, hi, c, t = f(lo), f(hi), f(c), f(t)
    w = f(c - t)

    def l1p(z):
        if z < f(ref.LOG1P_SERIES):
            return f(z - z * z / f(2) + z * z * z / f(3) - z * z * z * z / f(4))
        return f(np.log(f(f(1) + z)))

    def pos(a, b):
        r = f(c * (b - a))
        if w > f(ref.HARD_W):
            r = f(r - w * w * l1p(f((b - a) / (w + a - t))))
        return r
    s = f(0)
    a, b = lo, min(hi, f(-t))
    if a < b:
        s = f(s - pos(max(f(-b), t), max(f(-a), t)))
    a, b = max(lo, f(-t)), min(hi, t)
    if a < b:
        s = f(s + (b - a) * (b + a) / f(2))
    a, b = max(lo, t), hi
    if a < b:
        s = f(s + pos(a, b))
    return float(s)


def test_precision():
    print("precision: ADAA1 in f32 (the Nitro) against f64, at high levels and small steps")
    rng = np.random.default_rng(2)
    worst = 0.0
    for _ in range(4000):
        c, t = 0.89, 0.89 * rng.choice([1.0, 0.775, 0.25])
        a = rng.uniform(-60, 60)
        d = 10 ** rng.uniform(math.log10(ref.ADAA_TOL), 0)
        b = a + d
        a32, b32 = float(np.float32(a)), float(np.float32(b))
        if b32 - a32 < ref.ADAA_TOL:
            continue
        y32 = f32_integral(a32, b32, c, t) / float(np.float32(b32 - a32))
        y64 = float(ref.integral(np.array([a32]), np.array([b32]), c, t)[0]) / (b32 - a32)
        worst = max(worst, abs(y32 - y64))
    print(f"    worst error {worst:.2e} ({db(worst):.1f} dB)")
    check(worst < 1e-3, "f32 ADAA1 within -60 dB of f64 at any level")


def test_zipper():
    print("zipper: Input automated in 512-sample steps against a smooth ramp (inharmonic energy)")
    n = 1 << 15
    x = sine(997.0, 0.25, n)
    steps = np.repeat(np.linspace(0, 12, n // 512), 512)
    ramp = np.linspace(0, 12, n)
    def inharm(y):
        f, s = spectrum(y)
        keep = np.ones(len(f), bool)
        for h in range(1, 24):
            keep &= np.abs(f - h * 997.0) > 60
        return db(np.sqrt(np.sum(s[keep & (f > 20)] ** 2)))
    a = inharm(ref.process(x, input=steps, softness=0.0))
    b = inharm(ref.process(x, input=ramp, softness=0.0))
    print(f"    stepped {a:.1f} dB, ramp {b:.1f} dB")
    check(a < -80, "stepped automation's steps under -80 dB (the field notes' target, about -84)")


def test_delta():
    print("delta: below the knee Delta is silent; driven, Delta + output = the dry path")
    x = sine(440.0, 0.1)
    d = ref.process(x, delta=True, tilt=6.0)
    check(db(np.abs(d[2000:]).max()) < -100, f"Delta below the knee: {db(np.abs(d[2000:]).max()):.1f} dB")
    x = drums()
    for q in (0, 1):
        y = ref.process(x, input=12.0, quality=q)
        d = ref.process(x, input=12.0, quality=q, delta=True)
        vd = ref.dry_engine(x * ref.dbgain(12.0), q)
        e = db(np.abs(d + y - vd).max())
        check(e < -100, f"{ref.QUALITY[q]}x Delta + output = dry ({e:.1f} dB)")


def meter_db(x, q, tilt=0.0, ceiling=-1.0, softness=30.0, block=32):
    """The Nitro's gain-change meter: block peaks of the dry path with the Tilt's pre-emphasis, over the clipper's output."""
    n = len(x)
    (pb0, pb1, pa1), _ = ref.tilt_coefs(np.full(n, tilt), SR)
    c, t = ref.knee(np.full(n, ceiling), np.full(n, softness))
    yc = ref.wet_engine(ref.tv_filter(x, pb0, pb1, pa1), c, t, q)
    ref_pk = ref.tv_filter(ref.dry_engine(x, q), pb0, pb1, pa1)
    m = n // block
    a = np.abs(ref_pk[:m * block]).reshape(m, block).max(1)
    b = np.abs(yc[:m * block]).reshape(m, block).max(1)
    live = a > 1e-6
    return np.maximum(0.0, 20.0 * np.log10(a[live] / np.maximum(b[live], 1e-12)))


def test_meter():
    print("meter: the gain change reads 0 below the knee (broadband too) and shows real clipping")
    for q in (0, 1):
        for tl in (0.0, 12.0):
            g = meter_db(drums() * 0.25, q, tilt=tl)
            check(g.max() < 0.01, f"{ref.QUALITY[q]}x Tilt {tl:+.0f}: drums at -12 dBFS read {g.max():.3f} dB")
    g = meter_db(drums() * ref.dbgain(6.0), 0)
    check(g.max() > 3.0, f"drums driven +6 dB read up to {g.max():.1f} dB")


def test_autogain():
    print("autogain: Auto Gain undoes the Input below the knee")
    x = sine(440.0, 0.02)
    y = ref.process(x, input=18.0, autogain=True)
    g = db(np.abs(y[4000:]).max() / 0.02)
    check(abs(g) < 0.05, f"level {g:+.3f} dB")


def test_switch():
    print("switch: Quality changes mid-note crossfade (no click)")
    x = sine(220.0, 0.5, 1 << 15)
    y = ref.process(x, input=12.0, quality=[(0, 0), (12000, 1), (24000, 0)])
    steady = ref.process(x, input=12.0, quality=0)
    d = np.abs(np.diff(y))[1000:].max()
    ds = np.abs(np.diff(steady))[1000:].max()
    print(f"    largest sample step {d:.4f} (steady {ds:.4f})")
    check(d < 1.2 * ds, "no step larger than the steady signal's own (+20 %)")


def test_nonfinite():
    print("nonfinite: NaN and inf become silence")
    x = sine(440.0, 0.3, 4096)
    x[100], x[200] = np.nan, np.inf
    y = ref.process(x, input=12.0)
    check(bool(np.all(np.isfinite(y))), "output finite")


TESTS = {n[5:]: f for n, f in globals().items() if n.startswith("test_")}

if __name__ == "__main__":
    names = sys.argv[1:] or ["all"]
    for name in (TESTS if names == ["all"] else names):
        TESTS[name]()
    print("TESTS_OK" if not FAILS else f"FAILED: {len(FAILS)}")
    sys.exit(1 if FAILS else 0)
