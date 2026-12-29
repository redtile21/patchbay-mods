"""Checks the EB De-esser 1.0 model (ref.py). Run: uv run -q --with numpy python test_dsp.py"""
import math
import numpy as np
import sys
from pathlib import Path
import ref

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "common"))
import nitro_c  # noqa: E402
import spectrum_feed  # noqa: E402

SR = 48000
rng = np.random.default_rng(3)


def st(s):
    return np.stack([s, s], 1)


def band(s, lo, hi):
    f = np.fft.rfft(s); w = np.fft.rfftfreq(len(s), 1 / SR)
    f[(w < lo) | (w > hi)] = 0
    return np.fft.irfft(f, len(s))


def voice(reps=2):
    """Vowel 200 ms, sibilant 100 ms, pause 100 ms. Peak of the vowel 0.5; the sibilant 8 dB below it."""
    n = int(0.4 * SR); t = np.arange(n) / SR
    vowel = sum(np.sin(2 * math.pi * 150 * k * t + k) / k ** 1.6 for k in range(1, 40)) * np.clip(np.minimum(t, 0.2 - t) / 0.01, 0, 1)
    sib = band(rng.standard_normal(n), 5500, 12000) * ((t >= 0.2) & (t < 0.3))
    s = 0.5 * vowel / np.abs(vowel).max() + 0.2 * sib / np.abs(sib).max()
    return st(np.tile(s, reps))


def old(x, sr, f, thr, rng_db, release, wide=0):
    """0.9: RBJ high-pass detector on the mono sum, one-pole split."""
    w = 2 * math.pi * f / sr; cw, al = math.cos(w), math.sin(w) / (2 * 0.7071); a0 = 1 + al
    b0, b1, a1, a2 = (1 + cw) / 2 / a0, -(1 + cw) / a0, -2 * cw / a0, (1 - al) / a0
    k = 1 - math.exp(-w); z1 = z2 = env = 0.0; lp = np.zeros(2)
    att, rel = ref.coef(0.0005, sr), ref.coef(release * .001, sr)
    y, red = np.zeros_like(x), np.zeros(len(x))
    for i, s in enumerate(x):
        m = s.mean(); h = b0 * m + z1; z1 = b1 * m - a1 * h + z2; z2 = b0 * m - a2 * h
        c = att if abs(h) > env else rel; env = c * env + (1 - c) * abs(h)
        red[i] = min(rng_db, max(0, (20 * math.log10(max(1e-6, env)) - thr) * .75)); g = 10 ** (-red[i] / 20)
        lp = lp + k * (s - lp); y[i] = s * g if wide else lp + (s - lp) * g
    return y, red


def absolute():
    x = voice()
    _, a = old(x, SR, 6000, -30, 8, 60)
    _, b = ref.process(x, SR, detect=0)
    print(f"Absolute against 0.9's reduction: worst {np.abs(a - b).max():.1e} dB")
    assert np.abs(a - b).max() < 1e-6 and a.max() > 5


def relative():
    x = voice(); r = int(0.4 * SR)
    vow, sib = slice(0, int(.2 * SR)), slice(r + int(.21 * SR), r + int(.3 * SR))
    res = []
    for db in (0, -12, -24):
        v = x * 10 ** (db / 20)
        a, b = ref.process(v, SR, detect=0)[1], ref.process(v, SR, detect=1)[1]
        res.append(b[sib].mean())
        print(f"level {db:+d} dB: sibilant cut Absolute {a[sib].mean():.1f}, Relative {b[sib].mean():.1f} dB; "
              f"vowel cut {a[vow].mean():.1f}, {b[vow].mean():.1f} dB")
        assert b[vow].mean() < 0.05
    late = ref.process(x, SR)[1]
    i = np.argmax(late[r + int(.2 * SR):] > 4)
    print(f"Relative reaches 4 dB of cut {1000 * i / SR:.1f} ms into the sibilant")
    assert max(res) - min(res) < 0.5 and min(res) > 4 and i < 0.02 * SR
    hiss = st(10 ** (-70 / 20) * rng.standard_normal(SR // 4))
    assert ref.process(hiss, SR)[1].max() < 0.1


def split():
    # A fixed 12 dB cut: the response by an impulse, against the formula the panel draws and against 0.9's split.
    f, g = 6000.0, 10 ** (-12 / 20)
    k, a1, a2, a3 = ref.svf(f, SR); s1 = s2 = 0.0; h = np.zeros(1 << 14)
    for i in range(len(h)):
        s = 1.0 * (i == 0); v3 = s - s2; bp = a1 * s1 + a2 * v3; lp = s2 + a2 * s1 + a3 * v3
        s1, s2 = 2 * bp - s1, 2 * lp - s2; h[i] = s + (math.sqrt(g) - 1) * k * bp + (g - 1) * (s - k * bp - lp)
    H = 20 * np.log10(np.abs(np.fft.rfft(h))); w = np.fft.rfftfreq(len(h), 1 / SR)
    for m in (0.25, 0.5, 1, 1.5, 2):
        o = 10 * math.log10((1 + g * g * m * m) / (1 + m * m)); n = np.interp(f * m, w, H)
        print(f"12 dB cut at 6 kHz, {f * m / 1000:4.1f} kHz: 0.9 {o:6.2f} dB, 1.0 {n:6.2f} dB, drawn {ref.shelf_db(f * m, f, g):6.2f} dB")
        assert m > 1 or abs(n - ref.shelf_db(f * m, f, g)) < 0.15
        assert m >= 1 or abs(n) < abs(o) / 2


def rest():
    x = voice(1)
    y, _ = ref.process(x, SR, threshold=0.0)
    assert np.array_equal(y, x)
    side = x * np.array([1, -1])
    assert ref.process(side, SR, detect=0)[1].max() > 5 and old(side, SR, 6000, -30, 8, 60)[1].max() == 0
    # Switching on a steady 200 Hz tone: energy above 4 kHz around the switch, against an instant switch
    t = np.arange(SR // 4) / SR; tone = st(0.5 * np.sin(2 * math.pi * 200 * t))
    step = np.where(t < 0.1253, 0.0, 1.0)
    hi = lambda v: 20 * math.log10(np.abs(band(v[:, 0], 4000, 24000)[SR // 10:SR // 5]).max() + 1e-12)
    a = hi(ref.process(tone, SR, listen=step, range_db=0.0)[0])
    lo, up = (ref.process(tone, SR, listen=v, range_db=0.0)[0] for v in (0, 1))
    b = hi(np.where(step[:, None] > 0, up, lo))
    print(f"idle: bit-exact; side-only sibilance: caught (0.9 missed it); Listen switch click {a:.0f} dB, instant {b:.0f} dB")
    assert a < b - 20
    x[100], x[200] = np.nan, np.inf
    assert all(np.isfinite(v).all() for v in ref.process(x, SR))


def spectrum():
    """The displays' own signal: EB EQ's (its test_dsp.py checks the levels), without the trim this device hasn't got."""
    x = np.concatenate([voice(1), 3 * voice(2), st(1.0 * ((220 * np.arange(SR) / SR) % 1 * 2 - 1)), 0.01 * voice(2)])
    a, b = nitro_c.Unit(spectrum_feed.source()), nitro_c.Unit(spectrum_feed.source(output=False))
    ya, yb = a.run(x, SR)[0], b.run(x, SR)[0]
    print(f"spectrum's signal: the same as the EQ's at OUTPUT 0 dB, worst {np.abs(ya - yb).max():.1e}")
    assert np.array_equal(ya, yb) and np.abs(yb).max() > 0.1
    t = np.arange(SR) / SR
    y = b.run(st(4 * np.sin(2 * math.pi * 8000 * t)), SR)[0][SR // 2:]
    top = 20 * math.log10(np.abs(y).max())
    print(f"spectrum: an 8 kHz tone at +12 dBFS is drawn at {top:.1f} dB, the window's top is {spectrum_feed.RANGE[1]:g} dB")
    assert abs(top - spectrum_feed.TOP) < 1


if __name__ == "__main__":
    for t in (absolute, relative, split, rest, spectrum):
        t()
    print("TESTS_OK")
