"""Checks for EB Compressor 1.0's model (ref.py), which gen.py turns into compressor.nitro.

Run: uv run -q --with numpy --with scipy python test_dsp.py [name ...]
"""
from __future__ import annotations

import math
import sys

import numpy as np

import ref

SR = 48000.0
FAILS = []


def check(ok, what):
    print(f"  {'ok  ' if ok else 'FAIL'}  {what}")
    if not ok:
        FAILS.append(what)


def db(v):
    return 20.0 * math.log10(max(float(v), 1e-12))


def sine(f, amp, secs=0.5):
    t = np.arange(int(secs * SR)) / SR
    s = amp * np.sin(2 * np.pi * f * t)
    return np.stack([s, s], 1)


def drums(secs=1.0, seed=3):
    rng = np.random.default_rng(seed)
    n = int(secs * SR)
    x = np.zeros(n)
    for start in range(0, n, int(0.125 * SR)):
        m = min(int(0.1 * SR), n - start)
        e = np.exp(-np.arange(m) / (0.02 * SR))
        x[start:start + m] += rng.standard_normal(m) * e * 0.5 + np.sin(2 * np.pi * 60 * np.arange(m) / SR) * e
    x /= np.abs(x).max()
    return np.stack([x, 0.8 * x], 1)


def old(x, threshold=-18.0, ratio=4.0, attack=10.0, release=100.0, makeup=0.0, knee=6.0, mix=100.0,
        stereo_link=100.0, detector=0, mode=0):
    """0.9's compressor.nitro, line for line (SC HPF off)."""
    gr_db, rms = 0.0, np.zeros(2)
    opto = 0.0
    y = np.empty_like(x)
    for i in range(len(x)):
        xs = x[i]
        a, b = abs(xs[0]), abs(xs[1])
        if detector == 1 or mode in (1, 3):
            rk = 1.0 - math.exp(-1.0 / (0.01 * SR))
            rms += rk * (xs * xs - rms)
            a, b = math.sqrt(rms[0]), math.sqrt(rms[1])
        lk = stereo_link * 0.01
        level = lk * max(a, b) + (1.0 - lk) * (a + b) * 0.5
        x_db = 20.0 * math.log10(max(1e-6, level))
        t, r, w = threshold, ratio, knee
        over = x_db - t
        if mode == 1:
            w = max(w, 12.0)
        if mode == 2:
            w = w * 0.25
        if mode == 3:
            w = max(w, 18.0)
            r = 1.0 + (r - 1.0) * ref.bound(0.2 + over / 15.0, 0.2, 1.0)
        g = 0.0
        if 2.0 * over > w:
            g = (1.0 / r - 1.0) * over
        elif 2.0 * over > -w:
            k2 = over + w * 0.5
            g = (1.0 / r - 1.0) * k2 * k2 / (2.0 * w)
        att_ms, rel_ms = attack, release
        opto += (1.0 - math.exp(-1.0 / (1.5 * SR))) * (ref.bound(-gr_db / 12.0, 0.0, 1.0) - opto)
        if mode == 1:
            att_ms = max(att_ms, 10.0)
            rel_ms = rel_ms * (0.4 + 2.6 * opto)
            if gr_db > -2.0:
                rel_ms *= 2.5
        if mode == 2:
            att_ms = max(0.02, att_ms * 0.2)
            rel_ms *= 0.6
        if mode == 3:
            att_ms = max(att_ms, 5.0)
            rel_ms *= 1.5
        att = math.exp(-1.0 / (att_ms * 0.001 * SR))
        rel = math.exp(-1.0 / (rel_ms * 0.001 * SR))
        k = att if g < gr_db else rel
        gr_db = k * gr_db + (1.0 - k) * g
        wet = xs * ref.dbgain(gr_db + makeup)
        if mode in (2, 3):
            c0, c1 = (0.12, 0.25) if mode == 2 else (0.06, 0.12)
            c = c0 + ref.bound(-gr_db / 20.0, 0.0, 1.0) * c1
            wet = np.array([wet[0] * (1 - c) + ref.soft(wet[0]) * c, wet[1] * (1 - c) + ref.soft(wet[1]) * c])
        m = mix * 0.01
        y[i] = xs * (1 - m) + wet * m
    return y


def test_compat():
    print("compat: with the new controls at their defaults, 1.0 sounds as 0.9 did (the Opto release ramp aside)")
    x = drums(0.6)
    for mode in (0, 2, 3):
        for det in (0, 1):
            y1, _, _ = ref.process(x, mode=mode, detector=det, mix=70.0, makeup=3.0)
            y0 = old(x, mode=mode, detector=det, mix=70.0, makeup=3.0)
            e = db(np.abs(y1 - y0)[2000:].max())
            check(e < -90, f"mode {mode} detector {det}: 1.0 - 0.9 peak {e:.1f} dBFS")
    y1, _, _ = ref.process(x, mode=1)
    y0 = old(x, mode=1)
    e = db(np.abs(y1 - y0)[2000:].max())
    check(e < -20, f"Opto: 1.0 - 0.9 peak {e:.1f} dBFS (the ramp replaces the step)")


def test_static():
    print("static: a steady sine settles at the curve's reduction")
    for mode in range(4):
        for amp_db in (-30.0, -12.0, -3.0):
            x = sine(1000.0, ref.dbgain(amp_db), 0.8)
            _, g, _ = ref.process(x, mode=mode, attack=1.0, release=50.0, detector=1)
            want = ref.gain_computer(amp_db - 3.0103, -18.0, 4.0, 6.0, mode)   # RMS of a sine
            got = float(np.mean(g[-4800:]))
            check(abs(got - want) < 0.15, f"mode {mode} at {amp_db:+.0f} dBFS: {got:.2f} dB, curve {want:.2f} dB")


def test_ballistics():
    print("ballistics: attack and release reach 63 % in their times (VCA, peak)")
    n = int(0.6 * SR)
    x = np.zeros((n, 2))
    x[int(0.1 * SR):int(0.35 * SR)] = 0.5
    _, g, _ = ref.process(x, attack=10.0, release=100.0, threshold=-30.0, ratio=20.0, knee=0.0)
    on, off = int(0.1 * SR), int(0.35 * SR)
    lo = g[off - 1]
    i63 = np.argmax(g[on:] <= 0.632 * lo)
    check(abs(i63 / SR * 1000 - 10.0) < 0.5, f"attack 63 % at {i63 / SR * 1000:.2f} ms (10)")
    r63 = np.argmax(g[off:] >= 0.368 * lo)
    check(abs(r63 / SR * 1000 - 100.0) < 3.0, f"release 63 % at {r63 / SR * 1000:.1f} ms (100)")


def test_sidechain():
    print("sidechain: the high-pass is 12 dB/oct (detector sees 40 Hz far less than 1 kHz)")
    hp = ref.SVFHighpass()
    hp.set(200.0, SR)
    for f, want in ((50.0, -24.1), (100.0, -12.3), (200.0, -3.0103), (2000.0, 0.0)):
        x = np.sin(2 * np.pi * f * np.arange(int(SR)) / SR)
        y = np.array([hp(np.array([v, v]))[0] for v in x])
        got = db(np.abs(y[int(0.5 * SR):]).max())
        check(abs(got - want) < 0.3, f"{f:.0f} Hz at 200 Hz cutoff: {got:.1f} dB (Butterworth {want:.1f})")
    x = sine(40.0, 0.5, 0.8)
    _, g_off, _ = ref.process(x, sc_hpf=0.0)
    _, g_on, _ = ref.process(x, sc_hpf=300.0)
    check(g_off[-1] < -5 and g_on[-1] > -0.5, f"40 Hz at -6 dBFS: {g_off[-1]:.1f} dB off, {g_on[-1]:.2f} dB at 300 Hz")


def test_rms():
    print("rms: the 50 ms detector rides over a 20 Hz-rate wobble the 10 ms one follows")
    t = np.arange(int(0.8 * SR)) / SR
    s = 0.5 * np.sin(2 * np.pi * 1000 * t) * (1 + 0.5 * np.sin(2 * np.pi * 20 * t))
    x = np.stack([s, s], 1)
    spread = []
    for det in (1, 2):
        _, g, _ = ref.process(x, detector=det, attack=0.1, release=10.0)
        spread.append(np.ptp(g[-int(0.2 * SR):]))
    check(spread[1] < 0.5 * spread[0], f"reduction swing {spread[0]:.2f} dB (10 ms) vs {spread[1]:.2f} dB (50 ms)")


def test_auto_makeup():
    print("auto makeup: half the curve's reduction at 0 dBFS, the Makeup knob on top")
    for mode in range(4):
        want = -0.5 * ref.gain_computer(0.0, -18.0, 4.0, 6.0, mode)
        x = sine(1000.0, 0.001, 0.3)       # far under the threshold: the gain is the makeup
        y, _, _ = ref.process(x, mode=mode, auto_makeup=True, makeup=2.0)
        got = db(np.abs(y[-2000:, 0]).max() / 0.001)
        check(abs(got - (want + 2.0)) < 0.05 + (0.1 if mode >= 2 else 0.0),
              f"mode {mode}: +{got:.2f} dB (auto {want:.2f} + 2)")
    check(abs(ref.auto_makeup(-20.0, 4.0, 0.0, 0) - 7.5) < 1e-9, "VCA, -20 dB, 4:1, hard knee: 7.5 dB")


def test_input():
    print("input: bipolar; below the threshold it only scales")
    x = sine(1000.0, 0.01, 0.3)
    for ing in (-24.0, -6.0, 6.0):
        y, _, _ = ref.process(x, input=ing)
        got = db(np.abs(y[-2000:, 0]).max() / 0.01)
        check(abs(got - ing) < 0.01, f"Input {ing:+.0f}: {got:+.2f} dB")
    y, g, _ = ref.process(sine(1000.0, 0.05, 0.5), input=24.0)
    check(g[-1] < -3.0, f"+24 dB drives a -26 dBFS sine into {g[-1]:.1f} dB of reduction")


def zipper_db(key, a, b, x, **extra):
    n = len(x)
    v = np.full(n, a)
    v[n // 2:] = b
    y, _, _ = ref.process(x, **{key: v}, **extra)
    d2 = np.abs(np.diff(y[:, 0], 2))
    steady = max(d2[n // 2 - 4000:n // 2 - 10].max(), d2[-4000:].max())   # the louder of before and settled after
    jump = d2[n // 2 - 10:n // 2 + 2000].max()
    return db(jump / steady)


def test_zipper():
    print("zipper: a jump in a smoothed control adds no click (second difference under +2 dB of the steady signal's)")
    x = sine(200.0, 0.3, 0.4)
    for key, a, b in (("makeup", 0.0, 12.0), ("mix", 0.0, 100.0), ("input", 0.0, 12.0),
                      ("threshold", -10.0, -40.0), ("ratio", 1.0, 20.0)):
        # 10 ms attack: at 0.1 ms the peak detector rides each cycle, and more reduction is more of that ripple, not a click
        # Input below the threshold: driven into it, the reduction follows a louder input as it would any (not a click)
        extra = {"attack": 10.0} if key == "threshold" else {"attack": 10.0, "threshold": 0.0 if key == "input" else -30.0}
        z = zipper_db(key, a, b, x, **extra)
        check(z < 2.0, f"{key} {a:g} -> {b:g}: {z:+.1f} dB")
    z = zipper_db("mode", 0, 2, x, attack=0.1, threshold=-30.0)
    check(z < 2.0, f"mode VCA -> FET: {z:+.1f} dB")


def test_opto():
    print("opto: the release has no step at -2 dB (0.9 jumped 2.5x there)")
    n = int(1.5 * SR)
    x = np.zeros((n, 2))
    x[:int(0.5 * SR)] = 0.5
    _, g, _ = ref.process(x, mode=1, threshold=-30.0, ratio=8.0, release=200.0)
    rate = -np.diff(g[int(0.5 * SR):])           # release speed per sample
    rate = rate[(g[int(0.5 * SR) + 1:] < -0.2)]
    jump = np.abs(np.diff(np.log(np.maximum(rate, 1e-12)))).max()
    check(jump < 0.01, f"largest step in the release speed: {100 * (math.exp(jump) - 1):.2f} % a sample")


def test_link():
    print("link: 0 % compresses each channel on its own, 100 % moves both with the louder")
    s = np.sin(2 * np.pi * 1000 * np.arange(int(0.4 * SR)) / SR)
    loud, quiet = 0.5 * s, 0.2 * s
    late = slice(int(0.35 * SR), None)
    alone = lambda v, **kw: ref.process(np.stack([v, v], 1), attack=1.0, **kw)[0][:, 0]
    move = lambda y, x: db(np.abs(y[late]).max()) - db(np.abs(x[late]).max())
    for mode in range(4):
        y, _, _ = ref.process(np.stack([loud, quiet], 1), stereo_link=0.0, attack=1.0, mode=mode)
        e = max(np.abs(y[:, 0] - alone(loud, mode=mode)).max(), np.abs(y[:, 1] - alone(quiet, mode=mode)).max())
        check(e < 1e-9, f"mode {mode}, 0 %: each channel as if it were alone (difference {e:.1e})")
    got = []
    for link in (0.0, 50.0, 100.0):
        y, g, _ = ref.process(np.stack([loud, quiet], 1), stereo_link=link, attack=1.0)
        got.append((move(y[:, 0], loud), move(y[:, 1], quiet)))
    print("    loud, quiet channel: " + "; ".join(f"{a:+.2f}, {b:+.2f} dB" for a, b in got) + " at 0, 50, 100 %")
    check(max(abs(a - got[2][0]) for a, _ in got) < 0.02, "the louder channel is compressed alike at every Link")
    check(abs(got[2][1] - got[2][0]) < 0.02, "100 %: both move together")
    check(got[0][1] > got[1][1] + 0.5 > got[2][1] + 1.0, "the quiet one is held less as Link goes down")


def test_history():
    print("history: per-step peaks and the most reduction")
    x = drums(1.0)
    y, g, xi = ref.process(x, threshold=-24.0)
    hi, ho, hg = ref.history(xi, y, g)
    check(len(hi) == int(1.0 / ref.HISTORY_STEP), f"{len(hi)} points a second")
    check(hg.max() > 3.0 and abs(hg.max() + g.min()) < 1e-9, f"most reduction {hg.max():.1f} dB, as the gain's")
    check(np.all(ho <= hi + 1e-9) or hg.max() > 0, "output under input where it reduces")


def test_nonfinite():
    print("nonfinite: NaN and inf become silence; the state stays finite")
    x = drums(0.3)
    x[1000] = np.nan
    x[2000, 1] = np.inf
    y, g, _ = ref.process(x, mode=2, detector=2, sc_hpf=100.0)
    check(np.isfinite(y).all() and np.isfinite(g).all(), "finite output and gain")


TESTS = {n[5:]: f for n, f in globals().items() if n.startswith("test_")}

if __name__ == "__main__":
    names = sys.argv[1:] or ["all"]
    for name in (TESTS if names == ["all"] else names):
        TESTS[name]()
    print("TESTS_OK" if not FAILS else f"FAILED: {len(FAILS)}")
    sys.exit(1 if FAILS else 0)
