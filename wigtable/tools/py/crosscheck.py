#!/usr/bin/env python3
"""Independent NumPy check of the tables CoreTests writes (run by run-tests.ps1).

Reads the .wt with its own parser (not the Java codec) and checks the signal itself:
frame 0 is a pure sine, the last frame is a band-limited saw (harmonic h at 1/h), nothing above
Nyquist of the frame, no DC, peak 0.98, and every frame in between is a straight crossfade.

Usage: crosscheck.py <folder with sine-to-saw-2048x64.wt>
"""
import importlib.util
import json
import os
import struct
import sys
from pathlib import Path

import numpy as np


def read_wt(path):
    b = Path(path).read_bytes()
    assert b[:4] == b"vawt", "bad magic"
    size, count, flags = struct.unpack("<IHH", b[4:12])
    if flags & 0x04:
        scale = 32768.0 if flags & 0x08 else 16384.0
        d = np.frombuffer(b[12:12 + size * count * 2], "<i2").astype(np.float64) / scale
    else:
        d = np.frombuffer(b[12:12 + size * count * 4], "<f4").astype(np.float64)
    return size, count, flags, d.reshape(count, size)


# ----- an independent model of each frame modifier (core/Modifier.java documents the definitions) -----

def h32(seed, i):
    m = 0xFFFFFFFF
    h = (seed * 0x9E3779B1 + i * 0x85EBCA77) & m
    h ^= h >> 15
    h = (h * 0x2C1B3C6D) & m
    h ^= h >> 12
    h = (h * 0x297A2D39) & m
    h ^= h >> 15
    return h / 2147483648.0 - 1


def read(x, pos):
    """Cyclic Catmull-Rom at fractional sample positions."""
    n = x.size
    fl = np.floor(pos)
    t = pos - fl
    i = fl.astype(np.int64) % n
    p0, p1, p2, p3 = x[(i - 1) % n], x[i], x[(i + 1) % n], x[(i + 2) % n]
    return p1 + 0.5 * t * (p2 - p0 + t * (2 * p0 - 5 * p1 + 4 * p2 - p3 + t * (3 * (p1 - p2) + p3 - p0)))


def modify(name, x, a):
    n = x.size
    i = np.arange(n)
    t = i / n
    a0 = a[0] if a else 0.0
    a1 = a[1] if len(a) > 1 else 0.0
    if name == "DRIVE":
        g = 20 * a0
        return np.tanh(g * x) / np.tanh(g)
    if name == "CLIP":
        th = 1 - 0.99 * a0
        return np.clip(x, -th, th) / th
    if name == "FOLD":
        u = np.mod((1 + 7 * a0) * x + 1, 4)
        return np.where(u < 2, u - 1, 3 - u)
    if name == "CRUSH":
        q = 2 ** (16 - 15 * a0) / 2
        return np.rint(x * q) / q
    if name == "DECIMATE":
        pts = max(2, int(np.floor(n * (2 / n) ** a0 + 0.5)))
        return x[(i * pts // n) * n // pts]
    if name == "RECTIFY":
        return np.where(x < 0, x * (1 - 2 * a0), x)
    if name == "SYNC":
        return read(x, np.mod(a0 * i / n, 1) * n)
    if name == "BEND":
        return read(x, t ** (4 ** a0) * n)
    if name == "SQUEEZE":
        u = 2 * t - 1
        return read(x, (0.5 + 0.5 * np.sign(u) * np.abs(u) ** (4 ** a0)) * n)
    if name == "PUSH":
        w = 1 - 0.95 * a0
        return np.where(t < w, read(x, t / w * n), x[0])
    if name == "ASYM":
        m = 0.5 + 0.45 * a0
        return read(x, np.where(t < m, 0.5 * t / m, 0.5 + 0.5 * (t - m) / (1 - m)) * n)
    if name == "MIRROR":
        mir = np.where(i < n // 2, x, x[(n - i) % n])
        return x + (mir - x) * a0
    if name == "SHIFT":
        return read(x, np.mod(t + a0, 1) * n)
    if name == "GAIN":
        return x * 10 ** (a0 / 20)
    if name == "BIAS":
        return x + a0
    if name == "WINDOW":
        f = 0.5 * a0
        w = np.ones(n)
        w = np.where(t < f, np.sin(np.pi * t / (2 * f)) ** 2, w)
        w = np.where(t > 1 - f, np.sin(np.pi * (1 - t) / (2 * f)) ** 2, w)
        return x * w
    if name == "RING":
        return x * ((1 - a0) + a0 * np.sin(2 * np.pi * a1 * t))
    if name == "SLEW":
        d = 2 * (2 / n) ** a0
        y = np.empty(n)
        prev = float(x[-1])
        for _ in range(2):
            for k in range(n):
                prev += min(d, max(-d, x[k] - prev))
                y[k] = prev
        return y
    if name == "NOISE":
        return x + a0 * np.array([h32(int(a1), k) for k in range(n)])
    # Spectrum: complex harmonics c[h] = amp * e^(i phase), DC kept.
    half = n // 2
    X = np.fft.rfft(x.astype(np.float64))
    h = np.arange(half + 1)
    hs = np.maximum(h, 1)
    gain = np.ones(half + 1)
    match = False
    if name == "LOWPASS":
        gain = 1 / np.sqrt(1 + (hs / half ** a0) ** 8)
    elif name == "HIGHPASS":
        gain = 1 / np.sqrt(1 + ((half ** a0 - 1) / hs) ** 8)
    elif name == "BAND":
        gain = np.exp(-0.5 * (np.log2(hs / half ** a0) / a1) ** 2)
    elif name == "TILT":
        gain, match = hs ** a0, True
    elif name == "SMOOTH":
        amp = np.abs(X) * np.where(h == half, 1.0, 2.0)  # as Harmonics.analyze scales the Nyquist harmonic
        amp[0] = 0
        loud = amp[1:].max()
        last = int(np.nonzero(amp[1:] > loud * 1e-5)[0].max()) + 1
        d = 20 * np.log10(np.maximum(amp[1:last + 1], loud * 1e-3))
        lg = np.log2(np.arange(1, last + 1))
        o = (lg[None, :] - lg[:, None]) / (a0 / 2)
        w = np.where(np.abs(o) <= 3, np.exp(-0.5 * o ** 2), 0.0)
        s = 10 ** ((w @ d) / w.sum(axis=1) / 20)
        gain = np.ones(half + 1)
        silent = amp[1:last + 1] <= loud * 1e-5
        gain[1:last + 1] = np.where(silent, 0.0, s / np.maximum(amp[1:last + 1], 1e-300))
        hh = np.arange(1, last + 1)
        X = X.copy()
        scale = np.where(hh == half, 1.0, 0.5)  # amp above is 2|X| (|X| at Nyquist), as Java's level times n
        X[1:last + 1] = np.where(silent, s * scale * np.exp(1j * np.pi * (hh - 1) ** 2 / last), X[1:last + 1])
        gain[1:last + 1] = np.where(silent, 1.0, gain[1:last + 1])
        match = True
    elif name == "ODD_EVEN":
        gain = np.where(hs % 2 == 1, min(1, 1 - a0), min(1, 1 + a0))
    elif name == "ALIGN":
        amp = np.abs(X[1:])
        h0 = 1 + int(np.argmax(amp > amp.max() * 1e-3))
        shift = (-np.pi / 2 - np.angle(X[h0])) / h0
        gain = np.exp(1j * h * shift)
    elif name == "SCRAMBLE":
        gain, match = np.exp(1j * a0 * np.pi * np.array([h32(int(a1), k) for k in h])), True
    elif name == "STRETCH":
        c = X * np.where((h == 0) | (h == half), 1.0 / n, 2.0 / n)
        out = np.zeros(half + 1, complex)
        out[0] = c[0]
        for k in range(1, half + 1):
            to = int(np.floor(k ** (2 ** a0) + 0.5))
            if 1 <= to <= half:
                out[to] += c[k]
        X = out / np.where((h == 0) | (h == half), 1.0 / n, 2.0 / n)
        match = True
    else:
        raise ValueError(name)
    gain = np.asarray(gain, complex)
    gain[0] = 1
    y = np.fft.irfft(X * gain, n)
    if match:
        y = y * np.abs(x).max() / np.abs(y).max()
    return y


def shape_exact(name, t, a):
    """The exact shape e(t), t in 0..1 (wrapped), vectorised; a = resolved amounts (Mix last)."""
    t = np.mod(t, 1.0)
    a0 = a[0] if len(a) > 1 else 0.0
    tri = np.where(t < 0.25, 4 * t, np.where(t < 0.75, 2 - 4 * t, 4 * t - 4))
    if name == "SINE":
        return np.sin(2 * np.pi * t)
    if name == "TRIANGLE":
        return tri
    if name == "SAW_UP":
        return 2 * np.mod(t + 0.5, 1.0) - 1
    if name == "SAW_DOWN":
        return 1 - 2 * np.mod(t + 0.5, 1.0)
    if name == "SQUARE":
        return np.where(t < 0.5, 1.0, -1.0)
    if name == "PULSE":
        return np.where(t < a0, 1.0, -1.0)
    if name == "TRAPEZOID":
        return np.clip(tri / max(a0, 1e-3), -1, 1)
    if name == "HALF_SINE":
        return np.where(t < 0.5, np.sin(2 * np.pi * t), 0.0)
    if name == "HUMP":
        return 2 * np.sin(np.pi * t) - 1
    if name == "RAMP":
        k = 8 * a0
        return 2 * (t if abs(k) < 1e-9 else np.expm1(k * t) / np.expm1(k)) - 1
    if name == "PARABOLA":
        return 1 - 2 * (2 * t - 1) ** 2
    if name == "STAIRS":
        steps = int(a0)
        return 2.0 * np.minimum(steps - 1, np.floor(t * steps)) / (steps - 1) - 1
    if name == "RANDOM_STEPS":
        steps, seed = int(a[0]), int(a[1])
        k = np.minimum(steps - 1, np.floor(t * steps)).astype(int)
        return np.array([h32(seed, j) for j in range(steps)])[k]
    raise ValueError(name)


def shape_band(name, n, a):
    """Band-limited: harmonics 1..n/2-1, no DC, peak 0.98 (Mix not applied)."""
    x = 2 * np.pi * np.arange(n) / n
    top = n // 2 - 1
    series = {
        "SINE": [(1, 1.0)],
        "SAW_UP": [(h, (1 if h % 2 else -1) / h) for h in range(1, top + 1)],
        "SAW_DOWN": [(h, -(1 if h % 2 else -1) / h) for h in range(1, top + 1)],
        "SQUARE": [(h, 1 / h) for h in range(1, top + 1, 2)],
        "TRIANGLE": [(h, (1 if (h - 1) // 2 % 2 == 0 else -1) / h ** 2) for h in range(1, top + 1, 2)],
        "ODD": [(h, 1 / h) for h in range(1, 2 * int(a[0]), 2) if h <= top],
        "SOFT": [(h, 1 / h ** 2) for h in range(1, int(a[0]) + 1) if h <= top],
        "ORGAN": [(1, 1.0), (2, 0.75), (3, 0.5)],
    }
    if name in series:
        f = sum(c * np.sin(h * x) for h, c in series[name])
    elif name == "NOISE":
        f = np.array([h32(int(a[0]), i) for i in range(n)])
    else:
        # Independent of the Java's exact series: sample e(t) very finely and keep harmonics 1..n/2-1. The folded
        # harmonics of a jump add up to about (h/M)^2 of each one, so M = 2^22 leaves ~1e-8 at h 511.
        big = 1 << 22
        spec = np.fft.rfft(shape_exact(name, np.arange(big) / big, a))
        out = np.zeros(n // 2 + 1, complex)
        out[1:n // 2] = spec[1:n // 2] * (n / big)
        f = np.fft.irfft(out, n)
    f = f - f.mean()
    return f * (0.98 / np.abs(f).max())


def pulse_series(n, w):
    """A pulse's own Fourier series (no sampling at all): the independent reference for the oversampling."""
    t = np.arange(n) / n
    f = np.zeros(n)
    for h in range(1, n // 2):
        a = 2 * np.sin(2 * np.pi * h * w) / (np.pi * h)
        b = 2 * (1 - np.cos(2 * np.pi * h * w)) / (np.pi * h)
        f += a * np.cos(2 * np.pi * h * t) + b * np.sin(2 * np.pi * h * t)
    return f * (0.98 / np.abs(f).max())


def steps_render(n, levels, glides, glide, curve, edge):
    """An independent model of core/Steps.render: sample i is in step floor(i*N/n); a gliding step ramps in from the
    step before over the first `glide` of the step, shaped by expm1(k t)/expm1(k), k = 6 curve; then a cyclic
    moving average `edge` samples wide (starting edge//2 samples back)."""
    N = len(levels)
    lv = np.asarray(levels, float)
    p = np.arange(n) * N / n
    s = np.minimum(N - 1, np.floor(p).astype(int))
    u = p - s
    v = lv[s].copy()
    if glide > 0:
        k = 6 * curve
        g = np.asarray(glides, bool)[s] & (u < glide)
        t = u[g] / glide
        shape = t if abs(k) < 1e-9 else np.expm1(k * t) / np.expm1(k)
        prev = lv[(s[g] - 1) % N]
        v[g] = prev + (lv[s[g]] - prev) * shape
    if edge >= 2:
        w = min(edge, n)
        idx = (np.arange(n)[:, None] + np.arange(w)[None, :] - w // 2) % n
        v = v[idx].mean(axis=1)
    return v


def curve_render(n, xs, ys, bends, holds):
    """An independent model of core/Curve.render: sample i at x = i/n falls in the last segment j with xs[j] <= x
    (the final segment takes the rest); held segments stay at ys[j]; otherwise ys[j] + rise * shape(t), with
    shape = expm1(k t)/expm1(k), k = 6 * (-bend * sign(rise))."""
    xs = np.asarray(xs, float)
    ys = np.asarray(ys, float)
    x = np.arange(n) / n
    j = np.clip(np.searchsorted(xs, x, side="right") - 1, 0, len(xs) - 2)
    w = xs[j + 1] - xs[j]
    t = np.clip(np.divide(x - xs[j], w, out=np.zeros(n), where=w > 0), 0, 1)
    rise = ys[j + 1] - ys[j]
    k = 6 * (-np.asarray(bends, float)[j] * np.sign(rise))
    with np.errstate(divide="ignore", invalid="ignore"):
        shaped = np.where(np.abs(k) < 1e-9, t, np.expm1(k * t) / np.expm1(k))
    v = ys[j] + rise * shaped
    flat = np.asarray(holds, bool)[j] | (w <= 0)
    return np.where(flat, ys[j], v)


# ----- filter responses and shaper curves (core/FilterShape.java and core/ShaperShape.java document them) -----

FORMANTS = {  # Csound's bass-voice formant table: (Hz, dB, bandwidth Hz) per vowel A E I O U
    "F": [[600, 1040, 2250, 2450, 2750], [400, 1620, 2400, 2800, 3100], [250, 1750, 2600, 3050, 3340],
          [400, 750, 2400, 2600, 2900], [350, 600, 2400, 2675, 2950]],
    "DB": [[0, -7, -9, -9, -20], [0, -12, -9, -12, -18], [0, -30, -16, -22, -28], [0, -11, -21, -20, -40],
           [0, -20, -32, -28, -36]],
    "BW": [[60, 70, 110, 120, 130], [40, 80, 100, 120, 120], [60, 90, 100, 120, 120], [40, 80, 100, 120, 120],
           [40, 80, 100, 120, 120]],
}


# How EB WaveFilter 0.9.0 reads a frame (docs/contracts.md, "WigTable <-> EB WaveFilter"; a copy of curve_db() in
# Patchbay-devices/EB WaveFilter/source/ref.py, checked against it below when that repository is on this machine):
# the response at harmonic h is |X_h| * h over h = 1..1023 of a 2048-point frame, in dB with the loudest at 0, floored
# 110 dB under it; harmonic h plays at h / 20 * Cutoff.
WF_NPT = 2048
WF_NH = WF_NPT // 2 - 1
WF_RANGE_DB = 110.0
WF_REF = Path(os.environ.get("WAVEFILTER_REF", Path.home() / "dev/Patchbay-devices/EB WaveFilter/source/ref.py"))


def wavefilter_curve_db(frame):
    """dB of |X_h| h for h = 1..1023, the loudest at 0, floored at -110 (None for a silent frame)."""
    if np.abs(frame).max() < 1e-4:
        return None
    X = np.fft.rfft(frame) * (2.0 / WF_NPT)
    h = np.arange(1, WF_NH + 1)
    db = 20 * np.log10(np.maximum(np.abs(X[1:WF_NH + 1] * h), 1e-30))
    return np.maximum(db - db.max(), -WF_RANGE_DB)


def wavefilter_ref():
    """EB WaveFilter's own Python reference (read only), or None when that repository isn't here."""
    if not WF_REF.is_file():
        return None
    spec = importlib.util.spec_from_file_location("wavefilter_ref", WF_REF)
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


def filter_response(name, h, a):
    """g(h) for harmonics h (array), before scaling to the loudest. Cutoffs: harmonic 1024^a."""
    if name in ("LOW_PASS", "HIGH_PASS"):
        c = 1024.0 ** a[0]
        w = h / c if name == "LOW_PASS" else c / h
        order = 2 * int(round(a[2]))
        # Butterworth of that order: |H|^2 = 1/(1 + w^(2N)), except the resonance changes the sharpest section's Q
        g = np.ones_like(w)
        for k in range(1, order // 2 + 1):
            q = 1 / (2 * np.sin((2 * k - 1) * np.pi / (2 * order)))
            if k == 1:
                q *= 20.0 ** a[1]
            g /= np.sqrt((1 - w ** 2) ** 2 + (w / q) ** 2)
        return g
    if name in ("BAND_PASS", "NOTCH"):
        w = h / 1024.0 ** a[0]
        r = 2.0 ** a[1]
        q = np.sqrt(r) / (r - 1)
        den = np.sqrt((1 - w ** 2) ** 2 + (w / q) ** 2)
        if name == "BAND_PASS":
            return ((w / q) / den) ** int(round(a[2]))
        return 1 - a[2] * (1 - np.abs(1 - w ** 2) / den)
    if name == "COMB":
        peak = ((1 + np.cos(2 * np.pi * (h / a[0] - a[1]))) / 2) ** (1 + 15 * a[2])
        return 1 - a[3] * (1 - peak)
    if name == "FORMANT":
        f = h / 20.0 * a[3]  # where WaveFilter plays harmonic h, with Cutoff a[3]
        v0 = int(min(3, max(0, np.floor(a[0]))))
        t = min(1.0, max(0.0, a[0] - v0))
        sh = 2.0 ** a[1]
        out = np.zeros_like(f)
        for i in range(5):
            lerp = lambda k: FORMANTS[k][v0][i] + (FORMANTS[k][v0 + 1][i] - FORMANTS[k][v0][i]) * t
            fc, db, bw = lerp("F") * sh, lerp("DB"), lerp("BW") * a[2] * sh
            out += 10 ** (db / 20) / np.sqrt(1 + ((f ** 2 - fc ** 2) / (f * bw)) ** 2)
        return out
    if name == "TILT":
        return h ** (a[0] / (20 * np.log10(2)))
    raise ValueError(name)


def shaper_curve(name, x, a):
    """The transfer curve at inputs x, before Mix."""
    d = a[0] if len(a) > 1 else 0.0
    if name == "LINEAR":
        y = x.copy()
    elif name == "SOFT_CLIP":
        y = np.tanh(20 * d * x) / np.tanh(20 * d) if d > 0 else x.copy()
    elif name == "HARD_CLIP":
        t = 1 - 0.99 * d
        y = np.clip(x, -t, t) / t
    elif name == "ASYM_SATURATE":
        g, b = max(1e-4, 20 * d), a[1]
        y = np.tanh(g * (x + b)) - np.tanh(g * b)
        y = y / max(abs(y[0]), abs(y[-1]))
    elif name == "FOLD":
        v = (1 + 7 * d) * x  # reflect into -1..1: a triangle wave of period 4
        y = 1 - np.abs(((v + 1) % 4) - 2)
    elif name == "SINE_FOLD":
        y = np.sin(np.pi / 2 * (1 + 7 * d) * x)
    elif name == "WRAP":
        v = (1 + 7 * d) * x
        y = np.where(np.abs(v) <= 1, v, ((v + 1) % 2) - 1)
    elif name == "QUANTIZE":
        l = round(d) / 2
        y = np.round(x * l) / l
    elif name == "RECTIFY":
        y = np.where(x >= 0, x, x * (1 - 2 * d))
    elif name == "DEAD_ZONE":
        t = 0.95 * d
        y = np.sign(x) * np.maximum(0, np.abs(x) - t) / (1 - t)
    elif name == "CURVE":
        y = np.sign(x) * np.abs(x) ** (4.0 ** -d)
    elif name == "CHEBYSHEV":
        y = np.polynomial.chebyshev.chebval(x, [0] * int(round(d)) + [1])
    else:
        raise ValueError(name)
    return np.clip(y, -1, 1)


def main():
    folder = Path(sys.argv[1] if len(sys.argv) > 1 else "build/test-out")
    size, count, flags, t = read_wt(folder / "sine-to-saw-2048x64.wt")
    fails = []

    def check(ok, what):
        print(("PASS " if ok else "FAIL ") + what)
        if not ok:
            fails.append(what)

    check((size, count, flags) == (2048, 64, 0x0C), f"header {size} x {count}, flags 0x{flags:02X}")
    lsb = 1 / 32768
    spec = np.fft.rfft(t, axis=1) / (size / 2)
    mag = np.abs(spec)

    check(abs(np.abs(t).max() - 0.98) < 2 * lsb, f"table peak {np.abs(t).max():.5f} == 0.98")
    check(np.abs(t.mean(axis=1)).max() < 2 * lsb, "no DC in any frame")

    f0 = mag[0]
    check(f0[1] > 0.5 and np.delete(f0, 1).max() < 1e-3 * f0[1], "frame 0 is a pure sine (harmonics < -60 dB)")

    last = mag[-1]
    h = np.arange(1, size // 2)
    ratio = last[h] * h / last[1]
    check(np.abs(ratio - 1).max() < 0.02, f"last frame is a saw: |H(h)|*h/|H(1)| within 2% (max dev {np.abs(ratio - 1).max():.4f})")
    check(last[size // 2] < 1e-3 * last[1], "nothing at Nyquist (band-limited)")

    k = np.linspace(0, 1, count)[:, None]
    lerp = t[0] + (t[-1] - t[0]) * k
    check(np.abs(t - lerp).max() < 2 * lsb, "middle frames are a linear crossfade sine -> saw")

    # Basic shapes (float32): each is the textbook series up to the highest harmonic below Nyquist, scaled to 0.98.
    size, count, flags, s = read_wt(folder / "shapes-1024x4.wt")
    check((size, count, flags & 0x04) == (1024, 4, 0), "shapes table: 1024 x 4, float32")
    hh = np.arange(1, size // 2)
    expected = {
        "sine": np.where(hh == 1, 1.0, 0.0),
        "saw": 1.0 / hh,
        "square": np.where(hh % 2 == 1, 1.0 / hh, 0.0),
        "triangle": np.where(hh % 2 == 1, 1.0 / hh ** 2, 0.0),
    }
    for i, (name, want) in enumerate(expected.items()):
        frame = s[i]
        got = np.abs(np.fft.rfft(frame))[1:size // 2]
        got = got / got[0]
        dev = np.abs(got - want).max()
        check(dev < 1e-4, f"{name}: harmonic amplitudes match the series (max dev {dev:.2e})")
        check(abs(np.abs(frame).max() - 0.98) < 1e-5 and abs(frame.mean()) < 1e-5, f"{name}: peak 0.98, no DC")
        check(np.abs(np.fft.rfft(frame))[size // 2] < 1e-6 * np.abs(np.fft.rfft(frame))[1], f"{name}: nothing at Nyquist")

    # Resampling 2048 -> 256 keeps harmonics 1..127 (below the new Nyquist) in level and phase, and nothing at 128.
    # Reference: the 1024-point saw above, the same series, already checked against 1/h; its phases are the saw's.
    size, count, flags, r = read_wt(folder / "saw-2048-resampled-256.wt")
    ref = np.fft.rfft(s[1])[1:128]
    rspec = np.fft.rfft(r[0])
    ratio = rspec[1:128] / ref
    dev = np.abs(ratio / ratio[0] - 1).max()
    check(size == 256 and dev < 1e-4, f"resampled saw keeps harmonics 1..127 in level and phase (max dev {dev:.2e})")
    check(np.abs(rspec[128]) < 1e-4 * np.abs(rspec[1]), "resampled saw has nothing at its Nyquist (harmonic 128)")

    # Morphs between keyframe 0 (sine) and 15 (saw), float32.
    _, _, _, cf = read_wt(folder / "morph-crossfade.wt")
    _, _, _, sp = read_wt(folder / "morph-spectral.wt")
    t = np.arange(16)[:, None] / 15
    check(np.abs(cf - (cf[0] + (cf[15] - cf[0]) * t)).max() < 1e-6, "crossfade morph: every frame is the sample-wise blend")
    amps = np.abs(np.fft.rfft(sp, axis=1)) / 512
    want = amps[0] + (amps[15] - amps[0]) * t
    dev = np.abs(amps - want).max()
    check(dev < 1e-5, f"spectral morph: each harmonic's level moves linearly from sine to saw (max dev {dev:.1e})")
    check(np.abs(sp[0] - cf[0]).max() < 1e-7 and np.abs(sp[15] - cf[15]).max() < 1e-7, "both morphs keep the keyframes")
    # Smooth: frame 1 is frame 0 Gaussian-blurred on its harmonics (width 16), float32.
    _, _, _, sm = read_wt(folder / "smooth-square-1024.wt")
    spec = np.fft.rfft(sm[0].astype(np.float64))
    h = np.arange(spec.size)
    model = np.fft.irfft(spec * np.exp(-0.5 * (h / 16.0) ** 2), sm.shape[1])
    dev = np.abs(model - sm[1]).max()
    check(dev < 1e-5, f"smooth matches a NumPy Gaussian low-pass of the square (max dev {dev:.1e})")
    check(np.abs(sm[1]).max() <= np.abs(sm[0]).max() + 1e-6, "smoothed square doesn't overshoot the original")
    # Sine to saw share phase at h1, so a crossfade's harmonic levels are linear too; the spectral one must also keep
    # the fundamental's level, which both do here. The difference shows on out-of-phase frames (Java test).

    # WAV import: Python's own WAV reading of the test file against the table the importer made.
    import wave
    with wave.open(str(folder / "import-test.wav"), "rb") as w:
        ch, width, frames = w.getnchannels(), w.getsampwidth(), w.getnframes()
        pcm = np.frombuffer(w.readframes(frames), "<i2").astype(np.float64).reshape(-1, ch).mean(axis=1) / 32768
    size, count, flags, imp = read_wt(folder / "import-test.wt")
    check((size, count) == (2048, 4) and width == 2, f"imported table {size} x {count} from 16-bit {ch}-channel WAV")
    dev = np.abs(imp.reshape(-1) - pcm).max()
    check(dev <= 1.5 / 32768, f"imported frames equal the WAV's samples, split every 2048 (max dev {dev:.1e})")

    # Frame modifiers: frame 0 is the input, frame k+1 the Java result of case k in modifiers-1024.txt.
    _, _, _, mods = read_wt(folder / "modifiers-1024.wt")
    cases = [l.split() for l in (folder / "modifiers-1024.txt").read_text().splitlines() if l.strip()]
    x = mods[0]
    worst = []
    for k, c in enumerate(cases):
        name, amounts = c[0], [float(v) for v in c[1:]]
        want = modify(name, x, amounts)
        dev = np.abs(want - mods[k + 1]).max()
        worst.append((dev, name))
        check(dev < 2e-5, f"modifier {name} {amounts} matches the NumPy model (max dev {dev:.1e})")

    # Filter shapes (float32, 2048 points): read the way EB WaveFilter reads them, each frame's response is the NumPy
    # response (a saw through it: harmonic levels g/h, saw phases), to h1023, peak 0.98, no DC.
    _, _, _, flt = read_wt(folder / "filters-2048.wt")
    cases = [l.split() for l in (folder / "filters-2048.txt").read_text().splitlines() if l.strip()]
    check(flt.shape[1] == WF_NPT, f"filter frames are {WF_NPT} points, as EB WaveFilter reads them")
    ref = wavefilter_ref()
    h = np.arange(1, WF_NH + 1).astype(np.float64)
    for k, c in enumerate(cases):
        name, a = c[0], [float(v) for v in c[1:]]
        g = filter_response(name, h, a)
        want = np.maximum(20 * np.log10(np.maximum(g / g.max(), 1e-30)), -WF_RANGE_DB)
        got = wavefilter_curve_db(flt[k].astype(np.float64))
        # float32 storage limits the depth (noise near -150 dB): compare where the stored level g/h is within
        # 120 dB of the loudest stored harmonic and the response within 90 dB of its loudest
        stored = g / h
        live = (want > -90) & (stored > 1e-6 * stored.max())
        dev = np.abs(got[live] - want[live]).max()
        check(dev < 0.05, f"filter {name} {a}: WaveFilter's reading matches the NumPy response to h{WF_NH} "
                          f"(max dev {dev:.3f} dB)")
        X = np.fft.rfft(flt[k].astype(np.float64))[1:WF_NH + 1]
        big = np.abs(X) > 1e-6 * np.abs(X).max()
        check(np.abs(np.angle(X[big]) + np.pi / 2).max() < 1e-3, f"filter {name}: the saw's phases (-90 degrees)")
        check(abs(np.abs(flt[k]).max() - 0.98) < 1e-6 and abs(flt[k].mean()) < 1e-6, f"filter {name}: peak 0.98, no DC")
        if ref is not None:
            rdb, _ = ref.curve_db(flt[k].astype(np.float64))
            check(np.abs(rdb - got).max() < 1e-9, f"filter {name}: the copy of curve_db matches EB WaveFilter's ref.py")
    if ref is None:
        print(f"note: {WF_REF} not found; the filter frames were checked against the copy of its curve_db only")
    else:
        check(ref.NPT == WF_NPT and ref.NH == WF_NH and ref.RANGE_DB == WF_RANGE_DB,
              f"EB WaveFilter's ref.py still reads {ref.NPT} points, harmonics 1-{ref.NH}, floor -{ref.RANGE_DB} dB")
        saw = np.array([sum(np.sin(2 * np.pi * j * np.arange(WF_NPT) / WF_NPT) / j for j in range(1, WF_NH + 1))])[0]
        sdb, _ = ref.curve_db(saw)
        check(np.abs(sdb).max() < 1e-6, "EB WaveFilter's ref.py reads a band-limited saw as flat")
    # Shaper curves (float32): sample i is the curve at -1 + 2i/(n-1), blended from the test frame by Mix.
    _, _, _, shp = read_wt(folder / "shapers-512.wt")
    cases = [l.split() for l in (folder / "shapers-512.txt").read_text().splitlines() if l.strip()]
    n = shp.shape[1]
    xin = -1 + 2 * np.arange(n) / (n - 1)
    for k, c in enumerate(cases):
        name, a = c[0], [float(v) for v in c[1:]]
        want = shaper_curve(name, xin, a)
        if a[-1] < 1:
            continue  # Mix below 1 blends with the test frame, which isn't stored: the Java test checks Mix
        dev = np.abs(want - shp[k]).max()
        check(dev < 2e-6, f"shaper {name} {a} matches the NumPy curve (max dev {dev:.1e})")
    # Chebyshev 5 shapes a full-scale cosine into exactly harmonic 5 (read the stored curve by interpolation).
    i5 = [k for k, c in enumerate(cases) if c[0] == "CHEBYSHEV"][0]
    t = np.arange(4096) / 4096
    y = np.interp(np.cos(2 * np.pi * t), xin, shp[i5].astype(np.float64))
    spec = np.abs(np.fft.rfft(y)) / 2048
    others = np.delete(spec, 5)
    check(spec[5] > 0.99 and others.max() < 1e-3, f"Chebyshev 5 turns a cosine into harmonic 5 (others {others.max():.1e})")

    # Frame shapes: frame 0 is the input, frame k+1 the Java result of case k (resolved amounts, Mix last).
    _, _, _, shp = read_wt(folder / "waveforms-1024.wt")
    cases = [l.split() for l in (folder / "waveforms-1024.txt").read_text().splitlines() if l.strip()]
    x = shp[0].astype(np.float64)
    n = shp.shape[1]
    for k, c in enumerate(cases):
        name, a = c[0], [float(v) for v in c[1:]]
        want = shape_band(name, n, a)
        want = x + (want - x) * a[-1]
        dev = np.abs(want - shp[k + 1]).max()
        # Fine sampling moves each value jump to the nearest of the 2^22 points: a first-order error of ~1e-4 (the
        # pulses below are also checked against their textbook series, exactly). Shapes without value jumps: 2e-5.
        tol = 5e-4 if name in ("PULSE", "RAMP", "STAIRS", "RANDOM_STEPS") else 2e-5
        check(dev < tol, f"shape {name} {a} matches the NumPy model (max dev {dev:.1e}, allowed {tol:.0e})")
    for w in (0.2, 0.73):
        k = next(i for i, c in enumerate(cases) if c[0] == "PULSE" and float(c[1]) == w)
        dev = np.abs(pulse_series(n, w) - shp[k + 1]).max()
        check(dev < 1e-5, f"band-limited pulse {w} is its textbook Fourier series (max dev {dev:.1e})")

    # LFO table as the LFO generator writes one: float32, a 0..1 value v stored as -1 + 2v, steps as exact sample
    # blocks (2048 / 4 = 512 each), and the frame between two key frames their crossfade.
    size, count, flags, lfo = read_wt(folder / "lfo-steps.wt")
    check((size, count, flags & 0x04) == (2048, 3, 0), f"LFO table {size} x {count}, 32-bit float like the generator's")
    v = np.repeat([0, 1 / 3, 2 / 3, 1], 512)
    dev = np.abs(lfo[0] - (-1 + 2 * v)).max()
    check(dev < 1e-7, f"LFO stairs are the generator's -1 + 2v in 512-sample steps (max dev {dev:.1e})")
    pulse = np.where(np.arange(2048) < 512, 1.0, 0.0)
    check(np.abs(lfo[2] - (-1 + 2 * pulse)).max() == 0, "LFO pulse is exactly 1 for a quarter, then 0")
    dev = np.abs(lfo[1] - (lfo[0] + lfo[2]) / 2).max()
    check(dev < 1e-7, f"the frame between the key frames is their crossfade (max dev {dev:.1e})")

    # Step frames: the table as saved, against the NumPy model of the steps its sidecar keeps.
    size, count, flags, st = read_wt(folder / "steps.wt")
    side = json.loads((folder / "steps.wt.json").read_text())
    check(len(side["steps"]) == 3, "the steps table's sidecar keeps three step frames")
    for e in side["steps"]:
        model = steps_render(size, e["levels"], e["glides"], e["glide"], e["curve"], e["edge"])
        dev = np.abs(st[e["frame"]] - model).max()
        check(dev < 1e-6, f"step frame {e['frame']} ({len(e['levels'])} steps, glide {e['glide']}, curve "
                          f"{e['curve']}, edge {e['edge']}) matches the NumPy model (max dev {dev:.1e})")

    # Curve frames: the table as saved, against the NumPy model of the points its sidecar keeps.
    size, count, flags, cv = read_wt(folder / "curves.wt")
    side = json.loads((folder / "curves.wt.json").read_text())
    check(len(side["curves"]) == 3, "the curves table's sidecar keeps three curve frames")
    for e in side["curves"]:
        model = curve_render(size, e["x"], e["y"], e["bend"], e["hold"])
        dev = np.abs(cv[e["curve"]] - model).max()
        check(dev < 1e-6, f"curve frame {e['curve']} ({len(e['x'])} points, holds {sum(e['hold'])}) matches the "
                          f"NumPy model (max dev {dev:.1e})")

    print("CROSSCHECK_OK" if not fails else f"CROSSCHECK_FAILED {len(fails)}")
    sys.exit(1 if fails else 0)


if __name__ == "__main__":
    main()
