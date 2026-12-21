"""Python model of EB Transient 1.0 (gen.py writes the same DSP as Nitro).

Changes from 0.9:
- Detector: both envelopes follow the highest peak of the last 25 ms (12.5 ms at Speed Fast) instead of the raw
  waveform. 0.9's fast envelope rippled every half cycle on bass, and sat above the slow one on any steady tone, so
  Attack also turned held notes up.
- Lookahead: the audio is delayed by LAT samples (a fixed latency at every rate), the detector is not.
- Ceiling: holds back the boost from Attack and Sustain so it doesn't push the output over the level. It never turns
  the signal below what it would be with no shaping. Off at the top of its range.
- Output and Mix glide.
"""
from __future__ import annotations
import math
import numpy as np

LAT = 96                # samples, every rate
BLOCKS = 8              # the detector's sliding maximum: this many blocks plus the running one (Fast: half)
WINDOW_S = 0.025
CB, CN = 16, 7          # the ceiling's sliding maximum: CN blocks of CB samples (112 >= LAT + 1) plus the running one
CEIL_OFF = 5.95         # dB: at or above this the ceiling is off
MAX_BOOST = 7.943282347 # 18 dB
CAP_REL_S = 0.05        # the ceiling's recovery
GLIDE_S = 0.007
# slow envelope attack, release in ms. The attacks are 1.8 x 0.9's (10, 25, 50): with the new detector that keeps
# Attack within about 1.3 dB of 0.9 on kicks, snares, claps and hats.
SPEEDS = ((18.0, 100.0), (45.0, 200.0), (90.0, 400.0))
DEFAULTS = dict(attack=0.0, sustain=0.0, output=0.0, mix=100.0, speed=1, ceiling=6.0)


def coef(s, sr):
    return math.exp(-1.0 / (s * sr))


class SlidingMax:
    """Maximum of the last n blocks of b samples plus the running block."""
    def __init__(self, b, n):
        self.b, self.n, self.ring, self.cur, self.past, self.c, self.w = b, n, [0.0] * n, 0.0, 0.0, 0, 0

    def step(self, v, use=None):
        self.cur = max(self.cur, v)
        out = max(self.past, self.cur)
        self.c += 1
        if self.c >= self.b:
            self.ring[self.w] = self.cur
            use = use or self.n
            self.past = max(self.ring[(self.w - k) % self.n] for k in range(use))
            self.w = (self.w + 1) % self.n
            self.c, self.cur = 0, 0.0
        return out


def process(x, sr, **p):
    """x: (n, 2). Returns (y, shaping gain in dB per sample, after Mix and Ceiling)."""
    q = dict(DEFAULTS, **p)
    x = np.asarray(x, dtype=np.float64)
    y, gdb = np.zeros_like(x), np.zeros(len(x))
    fa, fr = coef(0.0003, sr), coef(0.020, sr)
    sa, sr2 = (coef(v * 0.001, sr) for v in SPEEDS[q["speed"]])
    gk, cr = 1 - coef(0.001, sr), 1 - coef(CAP_REL_S, sr)
    det = SlidingMax(math.ceil(WINDOW_S * sr / BLOCKS), BLOCKS)
    top = SlidingMax(CB, CN)
    use = BLOCKS // 2 if q["speed"] == 0 else BLOCKS
    n = LAT + 1
    dl, box = np.zeros((LAT, 2)), np.full(n, MAX_BOOST)
    total = MAX_BOOST * n
    fast = slow = g_s = 0.0
    cap = MAX_BOOST
    av, sv = q["attack"] * 0.01, q["sustain"] * 0.01
    out, mx = 10 ** (q["output"] / 20), q["mix"] * 0.01
    on = q["ceiling"] < CEIL_OFF
    ceil = 10 ** (q["ceiling"] / 20)
    for i in range(len(x)):
        s = x[i] if np.all(np.abs(x[i]) < 1e6) else np.zeros(2)
        pk = float(np.max(np.abs(s)))
        m = det.step(pk, use)
        c = fa if m > fast else fr
        fast = c * fast + (1 - c) * m
        c = sa if m > slow else sr2
        slow = c * slow + (1 - c) * m
        want = 0.0
        if slow >= 0.0001:
            d = 20 * math.log10(max(1e-6, fast) / slow)
            want = min(18.0, max(-18.0, 1.5 * (av * max(d, 0) + sv * max(-d, 0))))
        g_s += gk * (want - g_s)
        g = mx * 10 ** (g_s / 20) + 1 - mx
        # Ceiling: the most boost each coming peak allows, held over the lookahead, then averaged over it, so the
        # limit arrives smoothly and in time.
        hold = top.step(pk)
        need = min(MAX_BOOST, max(1.0, ceil / max(1e-6, hold * out))) if on else MAX_BOOST
        cap = min(need, cap + cr * (need - cap))
        j = i % n
        total += cap - box[j]
        box[j] = cap
        g = min(g, total / n)
        j = i % LAT
        y[i] = dl[j] * g * out
        dl[j] = s
        gdb[i] = 20 * math.log10(max(1e-6, g))
    return y, gdb
