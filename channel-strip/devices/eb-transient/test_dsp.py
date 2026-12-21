"""Checks the EB Transient 1.0 model (ref.py). Run: uv run -q --with numpy python test_dsp.py"""
import math
import numpy as np
import ref

SR = 48000


def st(s):
    return np.stack([s, s], 1)


def old(x, sr, attack=0.0, sustain=0.0, speed=1):
    """0.9's gain, in dB per sample."""
    c = lambda ms: math.exp(-1 / (ms * 0.001 * sr))
    fa, fr, gk = c(0.3), c(20), 1 - c(1)
    sa, s2 = (c(v) for v in ((10, 100), (25, 200), (50, 400))[speed])
    f = s = g = 0.0
    out = np.zeros(len(x))
    for i, pk in enumerate(np.max(np.abs(x), axis=1)):
        k = fa if pk > f else fr
        f = k * f + (1 - k) * pk
        k = sa if pk > s else s2
        s = k * s + (1 - k) * pk
        d = 20 * math.log10(max(1e-6, f) / max(1e-6, s))
        w = 0.0 if s < 1e-4 else min(18, max(-18, 1.5 * (attack * .01 * max(d, 0) + sustain * .01 * max(-d, 0))))
        g += gk * (w - g)
        out[i] = g
    return out


def hits(hz=180, gap=0.4, n=4, amp=0.5, tau=0.08):
    t = np.arange(int(gap * SR)) / SR
    return st(np.tile(amp * np.exp(-t / tau) * np.sin(2 * math.pi * hz * t + 1.0), n))


def bass():
    t = np.arange(int(1.5 * SR)) / SR
    for hz, decay in ((41, 0), (45, 12), (82, 12)):
        x = st(0.3 * 10 ** (-decay * t / 20) * np.sin(2 * math.pi * hz * t))
        a, b = old(x, SR, 100, 100)[SR:], ref.process(x, SR, attack=100, sustain=100)[1][SR:]
        print(f"bass {hz} Hz, {decay} dB/s: 0.9 gain {a.mean():+.2f}, wobble {np.ptp(a):.2f} dB; "
              f"1.0 gain {b.mean():+.2f}, wobble {np.ptp(b):.2f} dB")
        assert np.ptp(b) < 0.15 and np.ptp(b) < np.ptp(a) / 2


def character():
    # The shaping on drum hits: mean gain in windows after the hit, against 0.9 (1.0 is LAT later).
    x = hits()
    start = int(0.8 * SR)
    for name, kw in (("attack +50", dict(attack=50)), ("sustain +50", dict(sustain=50)), ("sustain -50", dict(sustain=-50))):
        for sp in range(3):
            a, b = old(x, SR, speed=sp, **kw), ref.process(x, SR, speed=sp, **kw)[1][ref.LAT:]
            w = [(0, 5), (5, 20), (20, 60), (60, 200)]
            f = lambda g: " ".join(f"{g[start + SR * i // 1000:start + SR * j // 1000].mean():+6.1f}" for i, j in w)
            print(f"{name:12s} speed {sp}: 0.9 {f(a)} | 1.0 {f(b)} dB at 0-5, 5-20, 20-60, 60-200 ms")


def front():
    x = hits()
    s = int(0.8 * SR)
    a, b = old(x, SR, 100), ref.process(x, SR, attack=100)[1][ref.LAT:]
    print(f"gain at the first sample of a hit: 0.9 {a[s]:+.1f} dB, 1.0 {b[s]:+.1f} dB")
    assert b[s] > a[s] + 6


def ceiling():
    for sr in (44100, 96000):
        rng = np.random.default_rng(1)
        x = hits(amp=0.9) + 0.02 * rng.standard_normal((len(hits()), 2))
        for c, out in ((0.0, 0.0), (-6.0, 0.0), (-1.0, -3.0), (0.0, 6.0)):
            y, g = ref.process(x, sr, attack=100, sustain=100, ceiling=c, output=out)
            dry = np.zeros_like(x); dry[ref.LAT:] = x[:-ref.LAT] * 10 ** (out / 20)
            limit = np.maximum(10 ** (c / 20), np.abs(dry).max(1))
            over = 20 * math.log10(np.max(np.abs(y).max(1) / limit))
            assert over < 1e-6 and g.min() > -1e-9, (over, g.min())
    y0, _ = ref.process(x, sr, attack=100)
    print(f"ceiling: holds at every setting; off, the same hits reach {20 * math.log10(np.abs(y0).max()):+.1f} dBFS")


def neutral():
    x = hits()
    y, _ = ref.process(x, SR)
    assert np.allclose(y[ref.LAT:], x[:-ref.LAT], atol=1e-12)
    x[100], x[200] = np.nan, np.inf
    y, g = ref.process(x, SR, attack=100, ceiling=0.0)
    assert np.isfinite(y).all() and np.isfinite(g).all()
    print("neutral settings: the input, 96 samples later; NaN and infinity are silenced")


if __name__ == "__main__":
    for t in (bass, character, front, ceiling, neutral):
        t()
    print("TESTS_OK")
