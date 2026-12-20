"""Python models of EB BlackStrip's own stages (gen.py writes character, meter and learn Nitro with these constants).

Character: 0.9's curves, with every change crossfaded. The stage sleeps while it is Clean, at 0 % or switched off; on
waking its filters start clean and run WARM samples before it fades in, so no stale filter state is heard.
Loudness: exact 400 ms and 3 s windows (25 ms blocks) instead of one-pole smoothing; true peak from a 4x interpolator.
Learn (the L button): averages the loudness difference over LEARN_BLOCKS x 100 ms of sound, then writes it to Output Gain.
"""
from __future__ import annotations
import math, sys
from pathlib import Path
import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "common"))
import halfband as hb

GLIDE_S, WARM = 0.005, 64
VOICE = {1: (1.4, 0.03, 20000.0, 0.0), 2: (1.8, 0.15, 16000.0, 0.0), 3: (1.6, 0.05, 12000.0, 0.19)}  # drive, bias, high cut, low bump
SUB_S, SUBS_M, SUBS_S = 0.025, 16, 120
TAPS = 12
LEARN_BLOCKS = 50                                 # 100 ms blocks with sound: 5 s
GATE = 1e-6                                       # both sides above about -60 LUFS


def coef(s, sr):
    return 1.0 - math.exp(-1.0 / (s * sr))


def tp_coefs():
    """Phases 1/4, 1/2, 3/4 between samples t-6 and t-5: a Kaiser windowed sinc over x[t-11..t] (EB Limiter's design)."""
    rows = []
    for f in (0.25, 0.5, 0.75):
        d = (TAPS / 2 - f) - np.arange(TAPS)
        w = np.i0(7.0 * np.sqrt(np.maximum(0, 1 - (2 * ((d + TAPS / 2) / TAPS) - 1) ** 2))) / np.i0(7.0)
        r = np.sinc(d) * w
        rows.append(r / r.sum())
    return np.array(rows)


class Chain:
    """One polyphase half-band all-pass pair (common/halfband.py's _chain)."""
    def __init__(self):
        self.x, self.y = [0.0] * len(hb.COEFS), [0.0] * len(hb.COEFS)

    def run(self, a, b):
        v = [a, b]
        for i, c in enumerate(hb.COEFS):
            j = i % 2
            t = (v[j] - self.y[i]) * c + self.x[i]
            self.x[i], self.y[i] = v[j], t
            v[j] = t
        return v


def character(x, sr, character=2, amount=50.0, oversampling=0):
    """Mono x; every setting may be an array. Returns y."""
    at = lambda s, i: s[i] if isinstance(s, np.ndarray) else s
    gl, k_lb, k_dc = coef(GLIDE_S, sr), 1 - math.exp(-2 * math.pi * 90 / sr), math.exp(-2 * math.pi * 8 / sr)
    y = np.array(x, dtype=float)
    run = os_run = False
    wet = osw = 0.0
    for i in range(len(x)):
        ch, am, os = int(at(character, i)), at(amount, i) * 0.02, int(at(oversampling, i))
        active = ch > 0 and am > 0.0001
        if active:
            d, b, f, lo = VOICE[ch]
            want = np.array([1 + (d - 1) * am, b * am, 1 - math.exp(-2 * math.pi * min(f, 0.45 * sr) / sr), min(1.0, am), lo * am])
            if not run:
                run, warm, p, wet, osw, os_run = True, WARM, want, 0.0, float(os), False
                hc = low = dcx = dcy = 0.0
        if not run:
            continue
        warm = max(0, warm - 1)
        t = 1.0 if active and warm == 0 else 0.0
        wet += gl * (t - wet)
        if abs(t - wet) < 1e-4:
            wet = t
            if not active:
                run = False
        p = p + gl * (want - p)
        if os and not os_run:
            os_run, os_warm, U, D = True, WARM, Chain(), Chain()
        if os_run:
            os_warm = max(0, os_warm - 1)
            if os_warm == 0:
                osw += gl * (os - osw)
            if abs(os - osw) < 1e-4:
                osw = float(os)
                os_run = bool(os)
        drive, bias, khc, cut, bump = p
        sat = lambda v: (math.tanh(v * drive + bias) - math.tanh(bias)) / drive
        s = sat(x[i]) if osw < 1 else 0.0
        if os_run:
            e, o = U.run(x[i], x[i])
            a, c = D.run(sat(o), sat(e))
            s += osw * (0.5 * (a + c) - s)
        yb = s - dcx + dcy * k_dc
        dcx, dcy = s, yb
        hc += khc * (yb - hc)
        v = yb + (hc - yb) * cut
        low += k_lb * (v - low)
        v += low * bump
        y[i] = x[i] + wet * (v - x[i])
    return y


def k_weight(x, sr):
    """BS.1770 K-weighting of a mono signal."""
    def bq(x, b, a):
        y = np.zeros_like(x); z1 = z2 = 0.0
        for i, v in enumerate(x):
            o = b[0] * v + z1; z1 = b[1] * v - a[0] * o + z2; z2 = b[2] * v - a[1] * o; y[i] = o
        return y
    k, q = math.tan(math.pi * 1681.9744509555319 / sr), 0.7071752369554196
    vh = 10 ** (3.999843853973347 / 20); vb = vh ** 0.4996667741545416; a0 = 1 + k / q + k * k
    x = bq(x, ((vh + vb * k / q + k * k) / a0, 2 * (k * k - vh) / a0, (vh - vb * k / q + k * k) / a0),
           (2 * (k * k - 1) / a0, (1 - k / q + k * k) / a0))
    k, q = math.tan(math.pi * 38.13547087613982 / sr), 0.5003270373253953; a0 = 1 + k / q + k * k
    return bq(x, (1.0, -2.0, 1.0), (2 * (k * k - 1) / a0, (1 - k / q + k * k) / a0))


def windows(sq, sr):
    """Momentary and short-term LUFS after each 25 ms block."""
    n = int(SUB_S * sr)
    b = sq[:len(sq) // n * n].reshape(-1, n).mean(1)
    avg = lambda w: np.array([b[max(0, i + 1 - w):i + 1].mean() for i in range(len(b))])
    return tuple(-0.691 + 10 * np.log10(np.maximum(1e-10, avg(w))) for w in (SUBS_M, SUBS_S))


def learn(sq_in, sq_out, sr, press):
    """press: the 100 ms block of each press. Returns the (block, gain in dB) writes to Output Gain."""
    on, writes, h = False, [], int(0.1 * sr)
    for j in range(len(sq_in) // h):
        if j in press:
            on, cnt, tin, tout = not on, 0, 0.0, 0.0
        if not on:
            continue
        a, b = sq_in[j * h:(j + 1) * h].mean(), sq_out[j * h:(j + 1) * h].mean()
        if a > GATE and b > GATE:
            tin += a; tout += b; cnt += 1
            if cnt >= LEARN_BLOCKS:
                on = False
                writes.append((j, min(24.0, max(-24.0, 10 * math.log10(tin / tout)))))
    return writes
