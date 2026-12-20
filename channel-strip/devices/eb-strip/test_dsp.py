"""Checks EB BlackStrip's own stages (ref.py). Run: uv run -q --with numpy python test_dsp.py"""
import math
import numpy as np
import ref

SR = 48000
db = lambda v: 20 * math.log10(max(1e-12, v))
t = np.arange(SR // 5) / SR
tone = 0.4 * np.sin(2 * math.pi * 110 * t)


def high(y):
    f = np.fft.rfft(y * np.hanning(len(y))); f[np.fft.rfftfreq(len(y), 1 / SR) < 5000] = 0
    return db(np.abs(np.fft.irfft(f)).max())


def old(x, ch, amount, os):
    """0.9's stage: hard switching, filters frozen while it is off. Settings are arrays."""
    y = x.copy(); U, D = ref.Chain(), ref.Chain(); hc = low = dx = dy = 0.0
    k_lb, k_dc = 1 - math.exp(-2 * math.pi * 90 / SR), math.exp(-2 * math.pi * 8 / SR)
    for i, v in enumerate(x):
        am = amount[i] * .02
        if ch[i] == 0 or am <= 1e-4:
            continue
        d, b, f, lo = ref.VOICE[int(ch[i])]; d = 1 + (d - 1) * am; b *= am
        sat = lambda q: (math.tanh(q * d + b) - math.tanh(b)) / d
        s = sat(v)
        if os[i]:
            e, o = U.run(v, v); s = 0.5 * sum(D.run(sat(o), sat(e)))
        yb = s - dx + dy * k_dc; dx, dy = s, yb
        hc += (1 - math.exp(-2 * math.pi * min(f, .45 * SR) / SR)) * (yb - hc); s = yb + (hc - yb) * min(1, am)
        if ch[i] == 3:
            low += k_lb * (s - low); s += low * lo * am
        y[i] = s
    return y


def character():
    n = len(tone); c = lambda v: np.full(n, float(v))
    worst = max(np.abs(ref.character(tone, SR, ch, am, os) - old(tone, c(ch), c(am), c(os)))[n // 2:].max()
                for ch in (1, 2, 3) for am in (50, 100) for os in (0, 1))
    print(f"character: settled output against 0.9, worst {db(worst):.0f} dB")
    assert worst < 1e-4
    assert np.array_equal(ref.character(tone, SR, 0, 50, 1), tone)
    a, b = int(.07 * SR), int(.1306 * SR)
    off = (np.arange(n) < a) | (np.arange(n) >= b)
    for name, ch, am, os in (("Clean and back, 2x", np.where(off, 2, 0), c(50), c(1)), ("Amount 0 and back, 2x", c(2), np.where(off, 100., 0.), c(1)),
                             ("Tube, Tape, Tube", np.where(off, 2, 3), c(100), c(0)), ("2x off and on", c(2), c(100), off * 1.0)):
        o, g = high(old(tone, ch, am, os)), high(ref.character(tone, SR, ch, am, os))
        print(f"  {name:22s}: click 0.9 {o:.0f} dB, 1.0 {g:.0f} dB")
        assert g < -70 and g < o - 10


def delay():
    U, D, h = ref.Chain(), ref.Chain(), []
    for i in range(4096):
        e, o = U.run(float(i == 0), float(i == 0)); h.append(0.5 * sum(D.run(o, e)))
    d = (np.fft.rfft(np.array(h) * np.arange(4096))[40] / np.fft.rfft(h)[40]).real
    print(f"2x filters delay {d:.2f} samples at 470 Hz (latency.nitro reports 3 a stage)")
    assert round(d) == 3


def truepeak():
    C = ref.tp_coefs(); worst, w_old = 0.0, 0.0
    for f in (997, 5000, 10000, 12000, 15000, 18000):
        for ph in np.linspace(0, math.pi, 7):
            x = np.sin(2 * math.pi * f * np.arange(4000) / SR + ph)
            p = max(np.abs(np.convolve(x, r, "valid")).max() for r in C); p = max(p, np.abs(x).max())
            worst = max(worst, abs(db(p)))
            a, b, c, d = x[:-3], x[1:-2], x[2:-1], x[3:]
            q = [b + u * (.5 * (c - a) + u * ((a - 2.5 * b + 2 * c - .5 * d) + u * (.5 * (d - a) + 1.5 * (b - c)))) for u in (.25, .5, .75)]
            w_old = max(w_old, abs(db(max(np.abs(x).max(), max(np.abs(v).max() for v in q)))))
    print(f"true peak of full-scale sines up to 18 kHz: worst error 0.9 {w_old:.2f} dB, 1.0 {worst:.2f} dB")
    assert worst < 0.5 and worst < w_old


def loudness():
    # EBU Tech 3341 style: 1.34 s at -20 and 1.66 s at -30 LUFS, repeated: short-term stays at -23.0
    n = int(3 * SR); tt = np.arange(n) / SR
    one = np.sin(2 * math.pi * 1000 * tt) * np.where(tt < 1.34, 10 ** (-20 / 20), 10 ** (-30 / 20))
    k = ref.k_weight(np.tile(one, 3), SR); sq = 2 * k * k
    _, s = ref.windows(sq, SR); s = s[130:]
    e = np.zeros(1); m = 0.0; o = []; g = ref.coef(1.5, SR)
    for i, v in enumerate(sq):
        m += g * (v - m)
        if i > 6 * SR and i % 1200 == 0: o.append(-0.691 + 10 * math.log10(m))
    print(f"short-term on EBU's alternating tone (-23.0 wanted): 0.9 {min(o):.1f}..{max(o):.1f}, 1.0 {s.min():.2f}..{s.max():.2f}")
    assert np.abs(s + 23).max() < 0.1


def learn():
    rng = np.random.default_rng(2); n = 20 * SR
    level = np.repeat(rng.uniform(0.3, 1, 200), SR // 10)          # a signal that moves
    si = np.where(np.arange(n) < 2 * SR, 1e-9, 0.01 * level ** 2); so = si * 10 ** -.4   # quiet for 2 s; the chain is 4 dB down
    w = ref.learn(si, so, SR, [5])
    print(f"learn: pressed at 0.5 s, sound from 2 s: wrote {w[0][1]:+.2f} dB (want +4) at {(w[0][0] + 1) / 10:.1f} s, {len(w)} write")
    assert len(w) == 1 and abs(w[0][1] - 4) < .01 and w[0][0] == 69
    assert ref.learn(si, so, SR, [25, 40]) == []                   # pressed again while learning: cancelled
    assert [x[0] for x in ref.learn(si, so, SR, [25, 100])] == [74, 149]
    assert ref.learn(si * 1e4, si, SR, [25])[0][1] == 24 and ref.learn(si, si * 0, SR, [25]) == []


if __name__ == "__main__":
    for f in (character, delay, truepeak, loudness, learn):
        f()
    print("TESTS_OK")
