"""EB Compressor 1.0: the reference model. gen.py writes compressor.nitro from it; test_dsp.py checks it.

Signal flow (each channel has its own reduction; Stereo Link sets what it answers to):

    in ─► Input ─┬─► gain (the gain computer's reduction + makeup) ─► colour (FET, Vari-Mu) ─► Mix ─► out
                 └─► sidechain high-pass ─► peak or RMS ─► link ─► dB ─► gain computer ─► attack / release

What changed from 0.9 (compressor.nitro, written by hand):
- **Input** (-24..+24 dB, bipolar), before everything: the detector and the dry side of Mix both see it.
- **Sidechain high-pass** is 12 dB/oct (a TPT state-variable filter, Butterworth), was a 6 dB/oct one-pole. It runs
  at 20 Hz while off, so turning it on doesn't start from a stale state.
- **Detector:** Peak, RMS 10 ms (0.9's RMS) or RMS 50 ms. Opto and Vari-Mu always use RMS: 10 ms when Peak is chosen.
- **Auto Makeup** (the user chose "from the settings", 2026-12-18): half the reduction the static curve gives at
  0 dBFS, for the Mode's curve; the Makeup knob adds to it. It moves only when a control moves, so it never pumps.
- **Smoothing:** Input, Threshold, Ratio, Knee, Makeup (with Auto Makeup's part), Mix and the colour amount glide
  through three one-poles of SMOOTH seconds each (EB Saturation's smoothers), so a jump or a Mode change doesn't click.
- **Opto:** its release slowed by 2.5x in a step when the reduction rose above -2 dB; now a ramp from -3 to -1 dB.
- **No oversampling** for the colour: its aliasing measured under -86 dB for peaks up to 0 dBFS after the gain, -53 dB
  only at +6 dBFS (scratch measurement, 2026-12-18), so it isn't worth latency in a compressor with none.

- **Stereo Link works per channel** (1.0.4): a channel answers to its own level at 0 % and to the louder channel's at
  100 %. Before, both got one reduction from a mix with the average, so 0 % was not dual mono. 100 % is unchanged.

The gain computer, ballistics and colour are 0.9's otherwise; with the new controls at their defaults (Input 0,
SC HPF off, Auto Makeup off) and steady controls, 1.0 sounds as 0.9 did.
"""
from __future__ import annotations

import math

import numpy as np

SMOOTH = 0.007            # s, each of the three one-poles (EB Saturation, EB Clipper)
RMS_MS = (10.0, 10.0, 50.0)   # per Detector choice; Peak's entry is the RMS Opto and Vari-Mu use
SC_MIN = 20.0             # Hz: below this the sidechain filter is off (it runs here, unheard)
OPTO_MEM = 1.5            # s
HISTORY_STEP = 0.04       # s per point in history() (a check of the data; the display is common/history.py)
DEFAULTS = {"input": 0.0, "threshold": -18.0, "ratio": 4.0, "attack": 10.0, "release": 100.0, "makeup": 0.0,
            "knee": 6.0, "mix": 100.0, "sc_hpf": 0.0, "stereo_link": 100.0, "detector": 0, "mode": 0,
            "auto_makeup": False}
# colour per Mode: (amount at no reduction, more at 20 dB of reduction)
COLOUR = ((0.0, 0.0), (0.0, 0.0), (0.12, 0.25), (0.06, 0.12))


def bound(x, lo, hi):
    return max(lo, min(hi, x))


def dbgain(d):
    return math.exp(d * 0.11512925464970229)


def mode_curve(t, r, w, mode):
    """The Mode's changes to the curve: (t, r, w) as the gain computer uses them (Vari-Mu's ratio still rises with level)."""
    t = bound(t, -60.0, 0.0)
    r = bound(r, 1.0, 20.0)
    w = bound(w, 0.0, 24.0)
    if mode == 1:
        w = max(w, 12.0)
    elif mode == 2:
        w = w * 0.25
    elif mode == 3:
        w = max(w, 18.0)
    return t, r, w


def gain_computer(x_db, t, r, w, mode):
    """The static curve's reduction in dB (<= 0) for a detector level x_db, as 0.9's."""
    t, r, w = mode_curve(t, r, w, mode)
    over = x_db - t
    if mode == 3:
        r = 1.0 + (r - 1.0) * bound(0.2 + over / 15.0, 0.2, 1.0)
    if 2.0 * over > w:
        return (1.0 / r - 1.0) * over
    if 2.0 * over > -w:
        k2 = over + w * 0.5
        return (1.0 / r - 1.0) * k2 * k2 / (2.0 * max(w, 1e-9))
    return 0.0


def auto_makeup(t, r, w, mode):
    """Auto Makeup: half the curve's reduction at 0 dBFS."""
    return -0.5 * gain_computer(0.0, t, r, w, mode)


def soft(v):
    """0.9's tanh from exp, clamped."""
    e = math.exp(2.0 * bound(v, -10.0, 10.0))
    return (e - 1.0) / (e + 1.0)


class Smoother:
    """Three one-poles of SMOOTH seconds; starts at the first value it's given (the Nitro does at load)."""

    def __init__(self, sr):
        self.a = 1.0 - math.exp(-1.0 / (SMOOTH * sr))
        self.s = None

    def __call__(self, v):
        if self.s is None:
            self.s = [v, v, v]
        s, a = self.s, self.a
        s[0] += a * (v - s[0])
        s[1] += a * (s[0] - s[1])
        s[2] += a * (s[1] - s[2])
        return s[2]


class SVFHighpass:
    """TPT state-variable high-pass, Q = 1/sqrt(2) (Zavalishin; EB Enhance's gen.py has the same filter)."""

    def __init__(self):
        self.s1 = np.zeros(2)
        self.s2 = np.zeros(2)
        self.fc = None

    def set(self, fc, sr):
        if fc != self.fc:
            self.fc = fc
            g = math.tan(math.pi * min(fc, 0.45 * sr) / sr)
            k = math.sqrt(2.0)
            self.g, self.k = g, k
            self.a1 = 1.0 / (1.0 + g * (g + k))

    def __call__(self, x):
        g, k, a1 = self.g, self.k, self.a1
        hp = (x - (g + k) * self.s1 - self.s2) * a1
        v1 = g * hp
        bp = v1 + self.s1
        self.s1 = bp + v1
        v2 = g * bp
        lp = v2 + self.s2
        self.s2 = lp + v2
        return hp


class Compressor:
    def __init__(self, sr=48000.0):
        self.sr = sr
        self.sm = {k: Smoother(sr) for k in ("input", "t", "r", "w", "mk", "mix", "c0", "c1")}
        self.hp = SVFHighpass()
        self.rms = np.zeros(2)
        self.gr = [0.0, 0.0]       # one reduction per channel; the same at Stereo Link 100 %
        self.opto = [0.0, 0.0]
        self.om_k = 1.0 - math.exp(-1.0 / (OPTO_MEM * sr))

    def reduce(self, ch, target, p, mode):
        """One channel's ballistics: moves gr[ch] towards the curve's reduction."""
        sr, gr = self.sr, self.gr[ch]
        att_ms = bound(p["attack"], 0.1, 100.0)
        rel_ms = bound(p["release"], 10.0, 2000.0)
        self.opto[ch] += self.om_k * (bound(-gr / 12.0, 0.0, 1.0) - self.opto[ch])
        if mode == 1:
            att_ms = max(att_ms, 10.0)
            rel_ms = rel_ms * (0.4 + 2.6 * self.opto[ch])
            rel_ms = rel_ms * (1.0 + 1.5 * bound((gr + 3.0) * 0.5, 0.0, 1.0))
        elif mode == 2:
            att_ms = max(0.02, att_ms * 0.2)
            rel_ms = rel_ms * 0.6
        elif mode == 3:
            att_ms = max(att_ms, 5.0)
            rel_ms = rel_ms * 1.5
        k = math.exp(-1.0 / ((att_ms if target < gr else rel_ms) * 0.001 * sr))
        self.gr[ch] = k * gr + (1.0 - k) * target

    def step(self, x, p):
        """x: stereo sample (2,), p: dict of controls. Returns (y, gr_db, xi)."""
        sr = self.sr
        if not (abs(x[0]) < 1e6 and abs(x[1]) < 1e6):
            x = np.zeros(2)
        mode = int(p["mode"])
        xi = x * dbgain(self.sm["input"](bound(p["input"], -24.0, 24.0)))
        # sidechain
        fc = p["sc_hpf"]
        self.hp.set(max(fc, SC_MIN), sr)
        hpx = self.hp(xi)
        det = hpx if fc >= SC_MIN else xi
        a, b = abs(det[0]), abs(det[1])
        dsel = int(p["detector"])
        if dsel != 0 or mode in (1, 3):
            rk = 1.0 - math.exp(-1.0 / (RMS_MS[dsel] * 0.001 * sr))
            self.rms += rk * (det * det - self.rms)
            a, b = math.sqrt(self.rms[0]), math.sqrt(self.rms[1])
        lk = bound(p["stereo_link"], 0.0, 100.0) * 0.01
        # gain computer on the smoothed curve controls
        t = self.sm["t"](bound(p["threshold"], -60.0, 0.0))
        r = self.sm["r"](bound(p["ratio"], 1.0, 20.0))
        w = self.sm["w"](bound(p["knee"], 0.0, 24.0))
        for ch, own in enumerate((a, b)):
            level = lk * max(a, b) + (1.0 - lk) * own      # its own level (0 %) to the louder channel's (100 %)
            self.reduce(ch, gain_computer(20.0 * math.log10(max(1e-6, level)), t, r, w, mode), p, mode)
        # makeup (Auto Makeup from the controls as set, not smoothed: the total is smoothed)
        mk_db = bound(p["makeup"], 0.0, 24.0)
        if p["auto_makeup"]:
            mk_db += auto_makeup(p["threshold"], p["ratio"], p["knee"], mode)
        mk = self.sm["mk"](mk_db)
        wet = xi * np.array([dbgain(g + mk) for g in self.gr])
        c0 = self.sm["c0"](COLOUR[mode][0])
        c1 = self.sm["c1"](COLOUR[mode][1])
        for ch in (0, 1):
            c = c0 + bound(-self.gr[ch] / 20.0, 0.0, 1.0) * c1
            if c > 1e-6:
                wet[ch] = wet[ch] * (1.0 - c) + soft(wet[ch]) * c
        m = self.sm["mix"](bound(p["mix"], 0.0, 100.0)) * 0.01
        y = xi * (1.0 - m) + wet * m
        return y, min(self.gr), xi      # the most reduction: what the meters and the history show


def process(x, sr=48000.0, **params):
    """Run the model over stereo x (n x 2). A control may be a number or a per-sample array.
    Returns (y, gr_db per sample, input after Input gain)."""
    x = np.asarray(x, float)
    if x.ndim == 1:
        x = np.stack([x, x], 1)
    n = len(x)
    p = {**DEFAULTS, **params}
    arr = {k: np.broadcast_to(np.asarray(v), (n,)) for k, v in p.items()}
    comp = Compressor(sr)
    y = np.empty_like(x)
    g = np.empty(n)
    xi = np.empty_like(x)
    keys = list(p)
    for i in range(n):
        pi = {k: arr[k][i] for k in keys}
        y[i], g[i], xi[i] = comp.step(x[i], pi)
    return y, g, xi


def history(xi, y, gr, sr=48000.0):
    """The history the display shows: per HISTORY_STEP, the peak input (after Input) and output levels in dBFS and the
    most reduction in dB. Returns three arrays, one point per step."""
    n = int(round(HISTORY_STEP * sr))
    m = len(gr) // n
    pin = np.abs(xi[:m * n]).max(1).reshape(m, n).max(1)
    pout = np.abs(y[:m * n]).max(1).reshape(m, n).max(1)
    g = (-gr[:m * n]).reshape(m, n).max(1)
    db = lambda v: 20.0 * np.log10(np.maximum(v, 1e-6))
    return db(pin), db(pout), np.maximum(g, 0.0)
