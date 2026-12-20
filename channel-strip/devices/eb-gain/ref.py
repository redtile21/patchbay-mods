"""Python model of EB Gain 1.0 (gen.py writes the same DSP as Nitro).

Order: DC filter, polarity, width and bass mono (on the side signal), gain and pan, mono.
Changes from 0.9: every knob and switch glides; polarity comes before Width (0.9: after it), so Width and Bass Mono
work on a corrected signal; Bass Mono (a Butterworth high-pass on the side signal) and a DC filter are new. At the
default settings the output is the input exactly.
"""
from __future__ import annotations
import math
import numpy as np

GLIDE_S = 0.005
DC_HZ = 5.0
BASS_OFF = 20.5      # Hz: at or below this Bass Mono is off
K = math.sqrt(2.0)
DEFAULTS = dict(gain_db=0.0, pan=0.0, stereo_width=100.0, bass=math.log(20.0), invert_l=0, invert_r=0, sum_mono=0, dc=0)


def pan_gains(p):
    if p == 0.0:
        return 1.0, 1.0
    a = (p + 100.0) * math.pi / 400.0
    return math.cos(a) * K, math.sin(a) * K


def process(x, sr, **p):
    """x: (n, 2). Returns y. Any parameter may be an array, one value per sample."""
    q = dict(DEFAULTS, **p)
    val = lambda k, i: q[k][i] if isinstance(q[k], np.ndarray) else q[k]
    gl = 1.0 - math.exp(-1.0 / (GLIDE_S * sr))
    k_dc = 1.0 - math.exp(-2 * math.pi * DC_HZ / sr)
    y = np.zeros((len(x), 2))
    dcl = dcr = s1 = s2 = 0.0
    st = None
    for i in range(len(x)):
        l, r = x[i] if np.all(np.abs(x[i]) < 1e6) else (0.0, 0.0)
        lin = 10 ** (val("gain_db", i) / 20)
        pl, pr = pan_gains(val("pan", i))
        want = np.array([1.0 - 2.0 * val("invert_l", i), 1.0 - 2.0 * val("invert_r", i), val("stereo_width", i) * 0.01,
                         lin * pl, lin * pr, float(val("sum_mono", i)), float(val("dc", i)),
                         float(math.exp(val("bass", i)) > BASS_OFF), val("bass", i)])
        st = want if st is None else st + gl * (want - st)
        il, ir, wd, gll, grr, mono, dc, bon, lnf = st
        dcl += k_dc * (l - dcl)
        dcr += k_dc * (r - dcr)
        l = (l - dc * dcl) * il
        r = (r - dc * dcr) * ir
        side = 0.5 * (l - r)
        g = math.tan(math.pi * math.exp(lnf) / sr)
        a1 = 1.0 / (1.0 + g * (g + K))
        v3 = side - s2
        bp = a1 * s1 + g * a1 * v3
        lp = s2 + g * a1 * s1 + g * g * a1 * v3
        s1, s2 = 2 * bp - s1, 2 * lp - s2
        d = (side - bon * (K * bp + lp)) * wd - side     # what Width and Bass Mono add to the side
        l = (l + d) * gll
        r = (r - d) * grr
        m = 0.5 * (l + r)
        y[i] = l + mono * (m - l), r + mono * (m - r)
    return y
