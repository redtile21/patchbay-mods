"""Python model of EB De-esser 1.0 (gen.py writes the same DSP as Nitro).

Changes from 0.9:
- Detect: Relative compares the band above the frequency with the whole signal, so it reacts the same at any level.
  The result is shown on the Threshold's scale as if the signal peaked at REF_DB. Absolute is 0.9's detector.
- Split turns the band down with a high shelf (12 dB per octave) instead of a one-pole split, so less of the cut
  reaches the mids. With no reduction the output is the input exactly.
- The detector takes the louder channel, not the mono sum, so sibilance at the sides counts.
- Listen plays what the detector hears. Switches and knobs glide.
- Frequency is given in ln(Hz) (a log knob).
"""
from __future__ import annotations
import math
import numpy as np

ATT_S = 0.0005
SIB_REL_S, FULL_REL_S = 0.010, 0.008   # Relative: the two envelopes compared; Release shapes the reduction itself
REF_DB = -18.0
FLOOR = 0.00316227766                  # -50 dBFS: below this the signal counts as this loud, so hiss is left alone
SLOPE = 0.75                           # 4:1 above the threshold
GLIDE_S = 0.005
Q = 0.7071
DEFAULTS = dict(freq=math.log(6000.0), threshold=-30.0, range_db=8.0, release=60.0, mode=0, detect=1, listen=0)


def coef(s, sr):
    return math.exp(-1.0 / (s * sr))


def svf(f, sr):
    g = math.tan(math.pi * f / sr)
    k = 1.0 / Q
    a1 = 1.0 / (1.0 + g * (g + k))
    return k, a1, g * a1, g * g * a1


def shelf_db(fx, f, g):
    """Split's response (the panel draws this): gain g (linear) above f."""
    s4 = (fx / f) ** 4
    return 10 * np.log10((1 + g * g * s4) / (1 + s4))


def process(x, sr, **p):
    """x: (n, 2). Returns (y, reduction in dB per sample). Any parameter may be an array, one value per sample."""
    q = dict(DEFAULTS, **p)
    n = len(x)
    at = {k: (v if isinstance(v, np.ndarray) else None) for k, v in q.items()}
    val = lambda k, i: q[k] if at[k] is None else at[k][i]
    x = np.asarray(x, dtype=np.float64)
    y, red = np.zeros_like(x), np.zeros(n)
    att, sr_, fr_, gl = coef(ATT_S, sr), coef(SIB_REL_S, sr), coef(FULL_REL_S, sr), 1 - coef(GLIDE_S, sr)
    s1, s2 = np.zeros(2), np.zeros(2)
    env = sf = ff = gr_rel = 0.0
    thr, rng, wide, rel_on, lis = (float(val(k, 0)) for k in ("threshold", "range_db", "mode", "detect", "listen"))
    lnf, p_lnf = float(val("freq", 0)), None
    ref = 10 ** (REF_DB / 20)
    for i in range(n):
        s = x[i] if np.all(np.abs(x[i]) < 1e6) else np.zeros(2)
        lnf += gl * (val("freq", i) - lnf)
        thr += gl * (val("threshold", i) - thr)
        rng += gl * (val("range_db", i) - rng)
        wide += gl * (val("mode", i) - wide)
        rel_on += gl * (val("detect", i) - rel_on)
        lis += gl * (val("listen", i) - lis)
        if p_lnf is None or abs(lnf - p_lnf) > 1e-5:
            p_lnf = lnf
            k, a1, a2, a3 = svf(min(max(math.exp(lnf), 2000.0), min(12000.0, 0.45 * sr)), sr)
        rel = coef(val("release", i) * 0.001, sr)
        v3 = s - s2
        bp = a1 * s1 + a2 * v3
        lp = s2 + a2 * s1 + a3 * v3
        s1, s2 = 2 * bp - s1, 2 * lp - s2
        hp = s - k * bp - lp
        det, full = float(np.max(np.abs(hp))), float(np.max(np.abs(s)))
        # Absolute (0.9)
        c = att if det > env else rel
        env = c * env + (1 - c) * det
        gr_abs = min(rng, max(0.0, (20 * math.log10(max(1e-6, env)) - thr) * SLOPE))
        # Relative
        c = att if det > sf else sr_
        sf = c * sf + (1 - c) * det
        c = att if full > ff else fr_
        ff = c * ff + (1 - c) * full
        lin = sf / max(ff, FLOOR) * ref
        want = min(rng, max(0.0, (20 * math.log10(max(1e-6, lin)) - thr) * SLOPE))
        c = att if want > gr_rel else rel
        gr_rel = c * gr_rel + (1 - c) * want
        gr = gr_abs + rel_on * (gr_rel - gr_abs)
        h = 10 ** (-gr / 40)
        g = h * h
        split = s + (h - 1) * k * bp + (g - 1) * hp
        o = split + wide * (s * g - split)
        y[i] = o + lis * (hp - o)
        red[i] = gr
    return y, red
