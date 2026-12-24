"""EB Clipper 1.0: the model. test_dsp.py checks it; gen.py generates clipper.nitro from its constants.

    x ─► Input (smoothed) ─► Tilt ─► ↑2x/4x ─► clip curve, ADAA1 ─► ↓ ─► EQ ─► Tilt⁻¹ ─► Auto Gain
                                                                       Delta: the dry path − this

- Always oversampled: Quality off 2x, on 4x (common/halfband.py, the steep design(16, 0.01) first, as EB TableShaper
  and EB Saturation 1.0).
- The curve (0.9's: linear to the knee t, then c - w² / (w + |v| - t) towards the ceiling c, w = c - t) gets
  first-order ADAA. Its integral over each step is worked out from differences (a log1p of a ratio for the rounded
  part), so f32 stays precise at any level: no large antiderivative values are subtracted.
- ADAA1 is the 2-point mean of the oversampled signal; the dry path (Delta) takes the same mean, and an EQ (7 taps at
  2x, 5 at 4x) takes out the top-end dip it makes. Group delay 7.99 (2x) and 8.40 (4x) samples: LATENCY = 8, declared.
- Tilt before the clipper and its exact inverse after it, as 0.9.
- The Ceiling is the clip level, not a true ceiling: band-limiting a clipped signal (the half-band filters) makes its
  sample peaks grow, 2-4 dB on a bright tone driven hard, and undoing the Tilt re-boosts the band that was clipped (up
  to about 5.5 dB, as 0.9). A final clip at the Ceiling would hold it, but it has to run at the base rate and took the
  aliasing back to 0.9's 1x (-30 dB against -61 / -77): the user chose the clean sound (2026-12-17). For a true
  ceiling, follow it with EB Limiter.
- Input, Ceiling, Softness and Tilt are smoothed (three 7 ms one-poles); a Quality change crossfades (XF samples) to a
  path started from cleared state.
"""
from __future__ import annotations

import math
import sys
from pathlib import Path

import numpy as np
from scipy.signal import lfilter

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "common"))
from halfband import COEFS, COEFS_FIRST  # noqa: E402

QUALITY = (2, 4)
SMOOTH = 0.007          # three one-poles of this, seconds
ADAA_TOL = 1e-5         # steps smaller than this take the curve at their midpoint
LOG1P_SERIES = 0.01     # log1p(z) by its series below this
HARD_W = 1e-6           # knee widths below this are a hard clip
TILT_HZ = 1000.0
XF = 512                # Quality crossfade, samples
LATENCY = 8             # samples, both Qualities (group delay 7.99 and 8.40)
METER_TAU = 0.104       # 0.9's meter decay, 0.9998 a sample at 48 kHz, now the same time at every rate


def fit_eq(k, ntap, fmax=19000.0, sr=48000.0):
    """Symmetric FIR h with h(0) = 1 that makes cos(w / 2k) * h(w) flattest (least squares to fmax): the 2-point
    mean's dip at k-times oversampling (EB TableShaper's fit_eq, for ADAA1)."""
    f = np.linspace(0, fmax, 600)
    w = 2 * np.pi * f / sr
    d = np.abs(np.cos(w / (2 * k)))
    m = ntap // 2
    a = np.stack([d * 2 * (np.cos(i * w) - 1) for i in range(1, m + 1)], 1)
    c = np.linalg.lstsq(a, 1 - d, rcond=None)[0]
    return tuple(float(v) for v in [*c[::-1], 1 - 2 * c.sum(), *c])


EQ = (fit_eq(2, 7), fit_eq(4, 5))


def dbgain(d):
    return np.power(10.0, np.asarray(d, float) / 20.0)


# ---- the curve

def knee(ceiling_db, softness):
    """(c, t): the ceiling and where the rounding starts (0.9: t = c (1 - 0.75 softness))."""
    c = dbgain(ceiling_db)
    return c, c * (1.0 - 0.75 * np.asarray(softness, float) * 0.01)


def curve(v, c, t):
    a = np.abs(v)
    w = c - t
    r = np.where(a > t, c - w * w / np.maximum(w + a - t, 1e-30), a)
    return np.sign(v) * np.minimum(r, c)


def log1p_(z):
    z = np.asarray(z, float)
    s = z - z * z / 2 + z ** 3 / 3 - z ** 4 / 4
    return np.where(z < LOG1P_SERIES, s, np.log1p(np.maximum(z, LOG1P_SERIES)))


def _pos(a, b, c, t):
    """Integral of the curve over [a, b], t <= a <= b."""
    w = c - t
    r = c * (b - a)
    soft = w > HARD_W
    ws = np.where(soft, w, 1.0)
    return np.where(soft, r - ws * ws * log1p_((b - a) / np.maximum(ws + a - t, 1e-30)), r)


def integral(lo, hi, c, t):
    """Integral of the curve over [lo, hi], lo <= hi, as a sum over its three pieces."""
    z = np.zeros_like(np.asarray(lo, float))
    # below -t (odd: minus the positive piece over [-b, -a])
    a, b = lo, np.minimum(hi, -t)
    neg = np.where(a < b, -_pos(np.maximum(-b, t), np.maximum(-a, t), c, t), z)
    a, b = np.maximum(lo, -t), np.minimum(hi, t)
    mid = np.where(a < b, (b - a) * (b + a) / 2, z)
    a, b = np.maximum(lo, t), hi
    pos = np.where(a < b, _pos(np.minimum(a, b), b, c, t), z)
    return neg + mid + pos


def adaa1(u, c, t, prev=0.0):
    """First-order ADAA of the curve over u (oversampled; c, t per sample)."""
    u = np.asarray(u, float)
    p = np.concatenate([[prev], u[:-1]])
    lo, hi = np.minimum(p, u), np.maximum(p, u)
    d = hi - lo
    big = d >= ADAA_TOL
    ds = np.where(big, d, 1.0)
    return np.where(big, integral(lo, hi, c, t) / ds, curve(0.5 * (p + u), c, t))


def mean2(u):
    return lfilter([0.5, 0.5], [1.0], np.asarray(u, float))


# ---- oversampling (common/halfband.py's chains)

def _allpass(x, c):
    return lfilter([c, 1.0], [1.0, c], x)


def _paths(a, b, coefs):
    for i in range(0, len(coefs), 2):
        a = _allpass(a, coefs[i])
        b = _allpass(b, coefs[i + 1])
    return a, b


def up2(x, coefs):
    e, o = _paths(x.copy(), x.copy(), coefs)
    y = np.empty(2 * len(x))
    y[0::2], y[1::2] = e, o
    return y


def down2(y, coefs):
    s0, s1 = _paths(y[1::2].copy(), y[0::2].copy(), coefs)
    return 0.5 * (s0 + s1)


def up(x, k):
    first = True
    while k > 1:
        x = up2(x, COEFS_FIRST if first else COEFS)
        first = False
        k //= 2
    return x


def down(y, k):
    while k > 1:
        y = down2(y, COEFS_FIRST if k == 2 else COEFS)
        k //= 2
    return y


def eq(x, q):
    return lfilter(EQ[q], [1.0], x)


def wet_engine(vt, c, t, q):
    k = QUALITY[q]
    return eq(down(adaa1(up(vt, k), np.repeat(c, k), np.repeat(t, k)), k), q)


def dry_engine(v, q):
    k = QUALITY[q]
    return eq(down(mean2(up(v, k)), k), q)


# ---- smoothing and tilt

def smooth(v, n, sr):
    """Three one-poles of SMOOTH seconds, starting at the first value (as the Nitro does at load)."""
    v = np.broadcast_to(np.asarray(v, float), (n,)).astype(float)
    a = 1.0 - math.exp(-1.0 / (SMOOTH * sr))
    for _ in range(3):
        v = lfilter([a], [1.0, a - 1.0], v, zi=[v[0] * (1.0 - a)])[0]
    return v


def tilt_coefs(tl, sr):
    """0.9's first-order shelf around 1 kHz, H(s) = gh (s + q) / (s + p), p = gh = 10^(tl/40), q = 1/p (bilinear),
    and its exact inverse: (pb0, pb1, pa1), (qb0, qb1, qa1)."""
    gh = dbgain(0.5 * np.asarray(tl, float))
    pp = gh
    qq = 1.0 / pp
    kk = math.tan(math.pi * TILT_HZ / sr)
    dp = 1.0 + pp * kk
    dq = 1.0 + qq * kk
    pre = (gh * dq / dp, gh * (qq * kk - 1.0) / dp, (pp * kk - 1.0) / dp)
    post = (dp / (gh * dq), (pp * kk - 1.0) / (gh * dq), (qq * kk - 1.0) / dq)
    return pre, post


def tv_filter(x, b0, b1, a1):
    """y = b0 x + z; z = b1 x - a1 y, coefficients per sample (the Nitro's form)."""
    y = np.empty_like(x)
    z = 0.0
    for n in range(len(x)):
        y[n] = b0[n] * x[n] + z
        z = b1[n] * x[n] - a1[n] * y[n]
    return y


# ---- the whole device (one channel; the Nitro runs two with the same controls)

DEFAULTS = {"input": 0.0, "ceiling": -1.0, "softness": 30.0, "tilt": 0.0, "delta": False, "autogain": False,
            "quality": 0}


def _switched(fn, x, quality, n):
    """fn(x, q) with Quality changes (a list of (sample, q), the first at 0) crossfaded over XF samples, each new
    path started from cleared state at its switch (the Nitro's two engines)."""
    out = fn(x, quality[0][1])
    for s, q in quality[1:]:
        new = np.zeros(n)
        new[s:] = fn(x[s:], q)
        ramp = np.clip((np.arange(n) - s + 1) / XF, 0.0, 1.0)
        out = out + ramp * (new - out)
    return out


def process(x, sr=48000.0, **params):
    p = {**DEFAULTS, **params}
    x = np.asarray(x, float)
    x = np.where(np.abs(x) < 1e6, x, 0.0)
    n = len(x)
    ing = smooth(np.clip(p["input"], -24.0, 24.0), n, sr)
    cdb = smooth(np.clip(p["ceiling"], -12.0, 0.0), n, sr)
    soft = smooth(np.clip(p["softness"], 0.0, 100.0), n, sr)
    tl = smooth(np.clip(p["tilt"], -12.0, 12.0), n, sr)
    c, t = knee(cdb, soft)
    v = x * dbgain(ing)
    pre, post = tilt_coefs(tl, sr)
    vt = tv_filter(v, *pre)
    quality = p["quality"] if isinstance(p["quality"], list) else [(0, p["quality"])]
    yc = _switched(lambda xx, q: wet_engine(xx, c[n - len(xx):], t[n - len(xx):], q), vt, quality, n)
    y = tv_filter(yc, *post)
    mk = dbgain(-ing) if p["autogain"] else 1.0
    if p["delta"]:
        vd = tv_filter(_switched(dry_engine, vt, quality, n), *post)     # from the same oversampled input as the wet path
        return (vd - y) * mk
    return y * mk


def group_delay(q, sr=48000.0, f=100.0):
    """Low-frequency group delay (base-rate samples) of Quality q's dry path (= the wet path below the knee)."""
    n = 1 << 14
    imp = np.zeros(n)
    imp[0] = 1.0
    h = dry_engine(imp, q)
    w = 2 * math.pi * f / sr
    H_ = lambda ww: np.sum(h * np.exp(-1j * ww * np.arange(n)))  # noqa: E731
    dw = 1e-4
    return -(np.angle(H_(w + dw)) - np.angle(H_(w - dw))) / (2 * dw)
