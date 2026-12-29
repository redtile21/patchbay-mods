"""Offline checks of the EB Limiter model (ref.py).
Run: uv run --with numpy python test_dsp.py [latency|interp|ceiling|truepeak|old|zipper|lookahead|link|nonfinite|bright|same|all]"""
import math
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "common"))
import nitro_c
import ref

SR = 48000.0
FAILED = []


def check(name, ok, detail=""):
    print(f"  {'ok  ' if ok else 'FAIL'} {name} {detail}")
    if not ok:
        FAILED.append(name)


def db(v):
    return 20.0 * math.log10(max(v, 1e-12))


# ITU-R BS.1770-4 Annex 2: the 4x interpolation filter true-peak meters use (48 taps, as four 12-tap phases).
BS1770 = np.array([
    [0.0017089843750, 0.0109863281250, -0.0196533203125, 0.0332031250000, -0.0594482421875, 0.1373291015625,
     0.9721679687500, -0.1022949218750, 0.0476074218750, -0.0266113281250, 0.0148925781250, -0.0083007812500],
    [-0.0291748046875, 0.0292968750000, -0.0517578125000, 0.0891113281250, -0.1665039062500, 0.4650878906250,
     0.7797851562500, -0.2003173828125, 0.1015625000000, -0.0582275390625, 0.0330810546875, -0.0189208984375],
    [-0.0189208984375, 0.0330810546875, -0.0582275390625, 0.1015625000000, -0.2003173828125, 0.7797851562500,
     0.4650878906250, -0.1665039062500, 0.0891113281250, -0.0517578125000, 0.0292968750000, -0.0291748046875],
    [-0.0083007812500, 0.0148925781250, -0.0266113281250, 0.0476074218750, -0.1022949218750, 0.9721679687500,
     0.1373291015625, -0.0594482421875, 0.0332031250000, -0.0196533203125, 0.0109863281250, 0.0017089843750]])


def true_peak(x):
    """True peak as a BS.1770-4 meter reads it (both channels, after the first 0.2 s)."""
    x = x[int(0.2 * SR):]
    return max(float(np.abs(np.convolve(x[:, c], ph, mode="valid")).max()) for c in range(2) for ph in BS1770)


def drums(secs, sr=SR, seed=3):
    """Kicks, snares with noise, a bass line and a bright chord: peaky, about -6 dBFS peaks."""
    rng = np.random.default_rng(seed)
    n = int(secs * sr)
    t = np.arange(n) / sr
    x = np.zeros(n)
    for start in np.arange(0.0, secs, 0.25):
        k = t >= start
        tt = t[k] - start
        x[k] += 0.6 * np.exp(-tt * 25) * np.sin(2 * np.pi * (45 + 120 * np.exp(-tt * 40)) * tt)
        if int(start * 4) % 2:
            x[k] += 0.4 * np.exp(-tt * 35) * rng.standard_normal(k.sum())
    x += 0.15 * np.sin(2 * np.pi * 55 * t)
    for f in (880, 1320, 3520, 7040):
        x += 0.04 * np.sin(2 * np.pi * f * t + f)
    side = 0.03 * rng.standard_normal(n)
    return np.stack([x + side, x - side], axis=1)


def t_latency():
    print("latency: a quiet impulse comes out unchanged, exactly the declared latency late")
    for sr in (44100.0, 48000.0, 88200.0, 96000.0, 176400.0, 192000.0):
        lat = ref.latency_samples(sr)
        check(f"{sr/1000:g} kHz declares {ref.LATENCY}", lat == ref.LATENCY)
        for la in (0.0, 2.0, 5.0):
            x = np.zeros((lat + 200, 2))
            x[50] = [0.1, -0.05]
            y, _, _ = ref.run(x, sr, lookahead=la)
            k = int(np.argmax(np.abs(y[:, 0])))
            check(f"{sr/1000:g} kHz lookahead {la} ms", k == 50 + lat and np.allclose(y[k], x[50]), f"(at {k - 50})")


def t_interp():
    print("interp: the true-peak interpolator on sines whose peaks fall between samples")
    # f = sr * a / b repeats every b samples; a phase of pi / b puts every peak as far from a sample as it gets.
    worst, worst_f, plain = 0.0, 0.0, 0.0
    for b in range(3, 40):
        for a in range(1, b):
            if a / b > 0.46 or math.gcd(a, b) != 1:
                continue
            f = SR * a / b
            n = 80 + 2 * b
            s = np.sin(2 * np.pi * a / b * np.arange(n) + np.pi / b)
            hist = np.zeros(ref.TAPS)
            est = smp = 0.0
            for i in range(n):
                hist = np.roll(hist, 1)
                hist[0] = s[i]
                if i >= 60:
                    smp = max(smp, abs(hist[ref.TP_DELAY]))
                    est = max(est, smp, float(np.abs(ref.TP @ hist).max()))
            if f <= 20000 and db(est) < worst:
                worst, worst_f = db(est), f
            plain = min(plain, db(smp))
    print(f"    sample peak alone under-reads by up to {plain:+.2f} dB")
    check("under-reads by < 0.15 dB up to 20 kHz", worst > -0.15, f"(worst {worst:+.2f} dB at {worst_f:.0f} Hz)")


def overs(sr=SR, **kw):
    x = drums(2.0, sr) * ref.dbgain(kw.pop("boost", 12.0))
    y, g, lim = ref.run(x, sr, **kw)
    return x, y, g, lim


def t_ceiling():
    print("ceiling: the envelope alone keeps sample peaks under the ceiling (the clamp never acts)")
    for mode in (0, 1, 2):
        for la in (0.5, 2.0, 5.0):
            for rel in (10.0, 100.0):
                for ar in (False, True):
                    _, y, _, lim = overs(mode=mode, lookahead=la, release=rel, auto_release=ar, true_peak=False)
                    check(f"mode {mode} la {la} rel {rel} auto {ar}", lim.clamped == 0,
                          f"(pre-clamp peak {db(lim.pre_clamp_peak):+.3f} dBFS, clamped {lim.clamped})")


def t_truepeak():
    print("truepeak: output true peak (BS.1770-4 meter) against the ceiling, True Peak off and on")
    x = drums(2.0)
    t = np.arange(len(x)) / SR
    for f in (5000, 9000, 15000):   # bright content near Nyquist makes inter-sample overs
        x = x + 0.15 * np.sin(2 * np.pi * f * t)[:, None]
    for ceil in (-1.0, -0.1):
        for tp in (False, True):
            y, _, lim = ref.run(x * ref.dbgain(12.0), SR, true_peak=tp, ceiling=ceil)
            tpk = db(true_peak(y))
            print(f"    ceiling {ceil}, True Peak {'on ' if tp else 'off'}: sample peak {db(np.abs(y).max()):+.3f}, "
                  f"true peak {tpk:+.3f} dBTP")
            if tp:
                check(f"ceiling {ceil}: true peak at most the ceiling (+0.02 dB)", tpk < ceil + 0.02, f"({tpk:+.3f})")


class Old:
    """EB Limiter 0.9.x (limiter.nitro as released), Transparent mode, for comparison."""

    def __init__(self, sr):
        self.sr, self.dl, self.gt, self.wp, self.gain = sr, np.zeros((1024, 2)), np.ones(1024), 0, 1.0
        self.clamped = 0

    def tick(self, x, la, rel_ms, ceil_db):
        c = ref.dbgain(ceil_db)
        peak = float(np.abs(x).max())
        gt = c / peak if peak > c else 1.0
        n = max(1, min(int(math.floor(la * 0.001 * self.sr)), 1000))
        self.dl[self.wp] = x
        self.gt[self.wp] = gt
        gmin = min(self.gt[(self.wp - k) % 1024] for k in range(n))
        att = math.exp(-3.0 / n)
        rel = math.exp(-1.0 / (rel_ms * 0.001 * self.sr))
        k = att if gmin < self.gain else rel
        self.gain = k * self.gain + (1 - k) * gmin
        y = self.dl[(self.wp - n + 1) % 1024] * self.gain
        self.wp = (self.wp + 1) % 1024
        yc = np.clip(y, -c, c)
        if np.any(np.abs(yc - y) > 1e-9):
            self.clamped += 1
        return yc



def t_old():
    print("old: how often 0.9.x left the work to the hard clamp, on the same material")
    x = drums(2.0) * ref.dbgain(12.0)
    o = Old(SR)
    for i in range(len(x)):
        o.tick(x[i], 2.0, 100.0, -1.0)
    _, _, lim = ref.run(x, SR, lookahead=2.0, release=100.0, ceiling=-1.0, true_peak=False)
    print(f"    0.9.x clamped {o.clamped} samples of {len(x)}; 1.0 clamped {lim.clamped}")
    check("1.0 clamps less", lim.clamped < o.clamped)


def t_zipper():
    print("zipper: Ceiling automated in 256-sample steps; the gain moves smoothly")
    n = int(SR)
    x = np.stack([np.sin(2 * np.pi * 220 * np.arange(n) / SR)] * 2, axis=1) * 0.9
    steps = np.repeat(np.linspace(-1.0, -9.0, n // 256 + 1), 256)[:n]
    y, g, _ = ref.run(x, SR, ceiling=steps, lookahead=2.0)
    jump = float(np.abs(np.diff(20 * np.log10(np.maximum(g[2000:], 1e-9)))).max())
    check("largest gain step < 0.01 dB a sample", jump < 0.01, f"({jump:.4f} dB)")


def t_lookahead():
    print("lookahead: Lookahead swept while limiting; no NaN, the clamp barely acts")
    x = drums(2.0) * ref.dbgain(12.0)
    la = np.linspace(0.0, 5.0, len(x))
    y, g, lim = ref.run(x, SR, lookahead=la, true_peak=False)
    check("finite", np.all(np.isfinite(y)))
    check("clamped under 0.1 % of samples", lim.clamped < len(x) * 0.001, f"({lim.clamped})")


def t_link():
    print("link: the ceiling holds at every Stereo Link; 0 % leaves a quiet channel alone")
    n = int(0.6 * SR)
    s = np.sin(2 * np.pi * 997 * np.arange(n) / SR) * ref.dbgain(6.0)
    late = slice(n // 2, n)
    d = drums(1.0) * ref.dbgain(12.0)
    wide = np.stack([d[:, 0], 0.4 * np.roll(d[:, 1], 5000)], axis=1)        # different peaks in each channel
    for nm, x in (("hard left", np.stack([s, 0 * s], 1)), ("right 12 dB down", np.stack([s, 0.251 * s], 1)),
                  ("different drums", wide)):
        for link in (0.0, 50.0, 100.0):
            for tp in (False, True):
                y, _, lim = ref.run(x, SR, stereo_link=link, true_peak=tp)
                check(f"{nm}, Link {link:g}, True Peak {tp}", lim.clamped == 0,
                      f"(pre-clamp peak {db(lim.pre_clamp_peak):+.3f} dBFS, clamped {lim.clamped})")
    x = np.stack([s, 0.1 * s], 1)
    drop = []
    for link in (0.0, 50.0, 100.0):
        y, _, _ = ref.run(x, SR, stereo_link=link, true_peak=False)
        drop.append([db(np.abs(y[late, c]).max()) - db(np.abs(x[late, c]).max()) for c in (0, 1)])
    print("    a quiet right channel (-14 dB) moves by " + ", ".join(f"{r:+.2f}" for _, r in drop) + " dB at Link 0, 50, 100 %")
    check("the loud channel is limited alike at every Link", max(abs(l - drop[2][0]) for l, _ in drop) < 0.01)
    check("0 % leaves it alone, 100 % moves it with the left", abs(drop[0][1]) < 0.01 and abs(drop[2][1] - drop[2][0]) < 0.01)
    # Link swept while the channels differ: smooth, and still under the ceiling
    y, _, lim = ref.run(wide, SR, stereo_link=np.repeat(np.linspace(100.0, 0.0, len(wide) // 256 + 1), 256)[:len(wide)], true_peak=False)
    check("Link swept 100 to 0 %", lim.clamped == 0, f"(clamped {lim.clamped})")


def t_nonfinite():
    print("nonfinite: NaN and infinite input become silence; the limiter recovers")
    x = drums(0.5) * 0.5
    x[1000] = [np.nan, 0.0]
    x[2000] = [np.inf, -np.inf]
    y, g, _ = ref.run(x, SR)
    check("output finite", np.all(np.isfinite(y)))
    check("gain finite and recovered", np.all(np.isfinite(g)) and g[-1] > 0.5)


def unit():
    return nitro_c.Unit((Path(__file__).resolve().parent / "limiter.nitro").read_text())


def controls(**kw):
    return {**dict(input_gain=0.0, ceiling=-1.0, release=100.0, lookahead=2.0, stereo_link=100.0, mode=0, auto_release=False,
                   true_peak=True), **kw}


def t_bright():
    print("bright: noise up to Nyquist, driven, in every mode: a BS.1770-4 meter stays at the ceiling (the device's own code)")
    u = unit()
    sources = [drums(2.0, seed=k) for k in range(3)]
    sources += [0.12 * np.random.default_rng(k).standard_normal((int(2 * SR), 2)) for k in range(2)]
    for mode, name in enumerate(("Transparent", "Punchy", "Loud")):
        for link in (0.0, 100.0):
            worst = max(db(true_peak(np.asarray(u.run(x * ref.dbgain(b), SR, **controls(mode=mode, stereo_link=link))[0], float)))
                        for x in sources for b in (0.0, 6.0, 12.0, 18.0))
            check(f"{name}, Link {link:g}: at most the ceiling", worst <= -1.0, f"({worst:+.3f} dBTP, ceiling -1)")


def t_same():
    print("same: the device's own code against the model")
    u = unit()
    d = drums(0.6) * ref.dbgain(12.0)
    x = np.stack([d[:, 0], 0.4 * np.roll(d[:, 1], 5000)], axis=1)
    for kw in (dict(), dict(stereo_link=0.0, mode=1), dict(mode=2, auto_release=True, lookahead=5.0), dict(true_peak=False)):
        y = np.asarray(u.run(x, SR, **controls(**kw))[0], float)
        m, _, _ = ref.run(x, SR, **controls(**kw))
        diff = db(np.abs(y - m).max())
        check(f"{kw or 'defaults'}", diff < -80.0, f"(differs by {diff:.0f} dBFS)")


TESTS = {"latency": t_latency, "interp": t_interp, "ceiling": t_ceiling, "truepeak": t_truepeak, "old": t_old,
         "zipper": t_zipper, "lookahead": t_lookahead, "link": t_link, "nonfinite": t_nonfinite, "bright": t_bright, "same": t_same}

if __name__ == "__main__":
    names = sys.argv[1:] or ["all"]
    for name in (TESTS if names == ["all"] else names):
        TESTS[name]()
    print("TESTS_FAILED: " + ", ".join(FAILED) if FAILED else "TESTS_OK")
    sys.exit(1 if FAILED else 0)
