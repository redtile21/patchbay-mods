"""Python model of EB Gate 1.0 (gen.py writes the same DSP as Nitro). f32 where the Nitro is f32.

Changes from 0.9:
- Lookahead: the audio is delayed by LAT samples (a fixed latency at every rate), the detector is not.
- Detector: the peak is held for HOLD_S before it decays, so a steady bass note gives a steady level (0.9's 5 ms decay
  rippled every half cycle, which made the gain ripple in Expander mode and the gate chatter).
- Expander ratio 1:R (0.9: fixed 1:2).
- SC HPF is given in ln(Hz) (a log knob), off at 10 Hz and below. It filters each channel and the louder one counts
  (1.0.4; before, it filtered the mono sum, so a sound out of phase between the channels closed the gate).
"""
from __future__ import annotations
import math
import numpy as np

LAT = 96            # samples, every rate (2.2 ms at 44.1 kHz, 2 ms at 48 kHz)
HOLD_S = 0.025      # detector peak hold: half a 20 Hz cycle is 25 ms
DECAY_S = 0.005     # detector decay after the hold (0.9's only constant)
HPF_OFF = 10.5      # Hz: at or below this the detector filter is off

DEFAULTS = dict(threshold=-50.0, range_db=40.0, hysteresis=3.0, attack=0.5, hold=50.0, release=150.0,
                sc_hpf=math.log(10.0), mode=0, ratio=2.0)


def process(x, sr, p=None, lat=LAT, hold_s=HOLD_S):
    """x: (n, 2). Returns (y, gain_db per sample). lat=0, hold_s=0 gives 0.9's detector timing."""
    q = dict(DEFAULTS, **(p or {}))
    f = np.float32
    x = np.asarray(x, dtype=np.float32)
    n = len(x)
    y = np.zeros_like(x)
    gdb = np.zeros(n, dtype=np.float32)
    dl = np.zeros((max(lat, 1), 2), dtype=np.float32)
    wp = 0
    env = f(0); hc = 0.0; g = f(0); is_open = 0; hold_n = 0.0
    hp1 = hp1x = hp2 = hp2x = np.zeros(2, dtype=f)
    hz = math.exp(q["sc_hpf"])
    a_hp = f(math.exp(-2 * math.pi * min(hz, 500.0) / sr))
    dec = f(math.exp(-1.0 / (DECAY_S * sr)))
    hold_len = round(hold_s * sr)
    att = f(math.exp(-1.0 / (q["attack"] * 1e-3 * sr)))
    rel = f(math.exp(-1.0 / (q["release"] * 1e-3 * sr)))
    thr, rng, R = q["threshold"], q["range_db"], q["ratio"]
    for i in range(n):
        s = x[i].copy()
        if not np.all(np.abs(s) < 1e6):
            s[:] = 0
        det = f(max(abs(s[0]), abs(s[1])))
        if hz > HPF_OFF:
            hp1 = a_hp * (hp1 + s - hp1x); hp1x = s
            hp2 = a_hp * (hp2 + hp1 - hp2x); hp2x = hp1
            det = f(np.abs(hp2).max())
        if det >= env:
            env = det; hc = hold_len
        elif hc > 0:
            hc -= 1
        else:
            env = f(env * dec)
        lvl = 20 * math.log10(max(1e-6, float(env)))
        if q["mode"] == 1:
            target = min(0.0, max(-rng, (lvl - thr) * (R - 1.0)))
        else:
            target = 0.0
            if lvl > thr:
                is_open = 1; hold_n = q["hold"] * 1e-3 * sr
            elif hold_n > 0:
                hold_n -= 1
            elif lvl < thr - q["hysteresis"]:
                is_open = 0
            if not is_open:
                target = -rng
        c = att if target > g else rel
        g = f(c * g + (f(1) - c) * f(target))
        if lat:
            d = dl[wp].copy(); dl[wp] = s; wp = (wp + 1) % lat
        else:
            d = s
        y[i] = d * f(math.exp(float(g) * 0.11512925464970229))
        gdb[i] = g
    return y, gdb
