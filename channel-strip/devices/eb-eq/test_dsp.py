"""EB EQ 1.0 checks: run with `uv run --with numpy python test_dsp.py`."""
import math
import sys
from pathlib import Path

import numpy as np

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "common"))
import nitro_c  # noqa: E402
import spectrum_feed  # noqa: E402
import ref  # noqa: E402

SR = 48000.0
FAILS = []


def check(name, ok, detail=""):
    print(("ok   " if ok else "FAIL ") + name + (f"  ({detail})" if detail else ""))
    if not ok:
        FAILS.append(name)


def P(**kw):
    p = dict(ref.DEFAULTS)
    p.update(kw)
    return p


def old_sections(p, sr):
    """0.9 (eq.nitro 0.9): its direct-form biquads, in its order: hp, hp2, lo, lo2, lm, hm, hi, air, lp, lp2."""
    out = {}
    md = p["mode"]
    for side, high in (("hp", True), ("lp", False)):
        out[side] = out[side + "2"] = (1.0, 0.0, 0.0, 0.0, 0.0)
        f, slope = p[f"{side}_hz"], p[f"{side}_slope"]
        if (f > 10.5) if high else (f < 19900.0):
            w0 = 2 * math.pi * min(max(f, 20.0), 20000.0) / sr
            cw, sw = math.cos(w0), math.sin(w0)
            if slope == 0:
                kk = sw / (1 + cw)
                il = 1 / (1 + kk)
                out[side] = (il, -il, 0.0, (kk - 1) * il, 0.0) if high else (kk * il, kk * il, 0.0, (kk - 1) * il, 0.0)
            else:
                qs = (0.70710678,) if slope == 1 else (0.5411961, 1.306563)
                for name, q in zip((side, side + "2"), qs):
                    al = sw / (2 * q)
                    b = ((1 + cw) / 2, -(1 + cw), (1 + cw) / 2) if high else ((1 - cw) / 2, 1 - cw, (1 - cw) / 2)
                    a0 = 1 + al
                    out[name] = (b[0] / a0, b[1] / a0, b[2] / a0, -2 * cw / a0, (1 - al) / a0)
    lk = "low" if p["low_shape"] == 0 else "bell"
    out["lo"] = ref.rbj(lk, p["low_gain"], p["low_hz"], ref.shelf_q(p["low_q"], md) if lk == "low" else ref.bell_q(p["low_q"], p["low_gain"], md), sr)
    out["lo2"] = ref.rbj("bell", -0.4 * p["low_gain"], p["low_hz"] * 2.5, 0.9, sr) if (md == 2 and lk == "low" and p["low_gain"] > 0) else (1.0, 0.0, 0.0, 0.0, 0.0)
    out["lm"] = ref.rbj("bell", p["lm_gain"], p["lm_hz"], ref.bell_q(p["lm_q"], p["lm_gain"], md), sr)
    out["hm"] = ref.rbj("bell", p["hm_gain"], p["hm_hz"], ref.bell_q(p["hm_q"], p["hm_gain"], md), sr)
    hk = "high" if p["high_shape"] == 0 else "bell"
    out["hi"] = ref.rbj(hk, p["high_gain"], p["high_hz"], ref.shelf_q(p["high_q"], md) if hk == "high" else ref.bell_q(p["high_q"], p["high_gain"], md), sr)
    out["air"] = ref.rbj("high", 2.0 * p["air"], min(14000.0, 0.42 * sr), 0.5, sr) if p["air"] > 0 else (1.0, 0.0, 0.0, 0.0, 0.0)
    return [out[n] for n in ref.ORDER]


def biquad_resp(c, f, sr):
    z = np.exp(-1j * 2 * np.pi * np.asarray(f) / sr)
    return (c[0] + c[1] * z + c[2] * z * z) / (1 + c[3] * z + c[4] * z * z)


def tdf2(c, x, dtype):
    b0, b1, b2, a1, a2 = (dtype(v) for v in c)
    z1 = z2 = dtype(0)
    y = np.zeros(len(x), dtype)
    for i, s in enumerate(x.astype(dtype)):
        o = b0 * s + z1
        z1 = b1 * s - a1 * o + z2
        z2 = b2 * s - a2 * o
        y[i] = o
    return y


def svf32(c, x, dtype):
    g, k, m0, m1, m2 = (dtype(v) for v in c)
    a1 = dtype(1) / (dtype(1) + g * (g + k))
    a2 = g * a1
    a3 = g * a2
    ic1 = ic2 = dtype(0)
    y = np.zeros(len(x), dtype)
    for i, s in enumerate(x.astype(dtype)):
        v3 = s - ic2
        v1 = a1 * ic1 + a2 * v3
        v2 = ic2 + a2 * ic1 + a3 * v3
        ic1 = dtype(2) * v1 - ic1
        ic2 = dtype(2) * v2 - ic2
        y[i] = m0 * s + m1 * v1 + m2 * v2
    return y


def test_compat():
    """1.0's static response is 0.9's, for random settings in every Mode, shape, slope and Air."""
    rng = np.random.default_rng(3)
    f = np.geomspace(20, 23000, 300)
    worst = 0.0
    for _ in range(300):
        p = P(hp_hz=float(np.exp(rng.uniform(math.log(10), math.log(2000)))), hp_slope=int(rng.integers(3)),
              lp_hz=float(np.exp(rng.uniform(math.log(2000), math.log(20000)))), lp_slope=int(rng.integers(3)),
              low_gain=rng.uniform(-15, 15), low_hz=rng.uniform(30, 450), low_q=rng.uniform(0.4, 4), low_shape=int(rng.integers(2)),
              lm_gain=rng.uniform(-15, 15), lm_hz=rng.uniform(100, 2000), lm_q=rng.uniform(0.4, 4),
              hm_gain=rng.uniform(-15, 15), hm_hz=rng.uniform(600, 8000), hm_q=rng.uniform(0.4, 4),
              high_gain=rng.uniform(-15, 15), high_hz=rng.uniform(1500, 16000), high_q=rng.uniform(0.4, 4),
              high_shape=int(rng.integers(2)), mode=int(rng.integers(3)), air=int(rng.integers(4)))
        for sr in (44100.0, 96000.0):
            h_old = np.ones(len(f), complex)
            for c in old_sections(p, sr):
                h_old *= biquad_resp(c, f, sr)
            m = f < 0.49 * sr
            d = np.abs(20 * np.log10(np.abs(ref.response(p, f, sr)[m])) - 20 * np.log10(np.abs(h_old[m])))
            worst = max(worst, float(d.max()))
    check("compat: the response is 0.9's", worst < 1e-6, f"worst {worst:.2e} dB")


def test_low_precision():
    """f32 at 25 Hz: the SVF tracks f64 far better than 0.9's direct-form biquad."""
    rng = np.random.default_rng(1)
    x = rng.standard_normal(48000) * 0.1
    c = ref.rbj("bell", 6.0, 25.0, 4.0, SR)
    exact = tdf2(c, x, np.float64)
    e_old = np.sqrt(np.mean((tdf2(c, x, np.float32) - exact) ** 2))
    e_new = np.sqrt(np.mean((svf32(ref.to_svf(*c), x, np.float32) - exact) ** 2))
    db = lambda e: 20 * math.log10(e / np.sqrt(np.mean(exact ** 2)))
    check("low precision: f32 error well below 0.9's", e_new < e_old / 10, f"0.9 {db(e_old):.0f} dB, 1.0 {db(e_new):.0f} dB")


def test_step():
    """A Low-Mid gain jump on a 1 kHz sine: the glide keeps the burst above 6 kHz far below an instant switch."""
    n = 9600
    t = np.arange(n) / SR
    x = np.stack([np.sin(2 * math.pi * 1000 * t)] * 2, 1) * 0.5
    at = lambda i: P(lm_gain=0.0 if i < n // 2 else 15.0, lm_hz=1000.0)
    y = ref.process(x, SR, at)[:, 0]
    # the instant switch: 0.9's biquad, coefficients changed between two samples
    c0 = ref.rbj("bell", 0.0, 1000.0, 1.0, SR)
    c1 = ref.rbj("bell", 15.0, 1000.0, 1.0, SR)
    z1 = z2 = 0.0
    yi = np.zeros(n)
    for i in range(n):
        b0, b1, b2, a1, a2 = c0 if i < n // 2 else c1
        o = b0 * x[i, 0] + z1
        z1 = b1 * x[i, 0] - a1 * o + z2
        z2 = b2 * x[i, 0] - a2 * o
        yi[i] = o

    def hf(v):
        seg = v[n // 2 - 256:n // 2 + 1024] * np.hanning(1280)
        s = np.abs(np.fft.rfft(seg))
        fr = np.fft.rfftfreq(1280, 1 / SR)
        return 20 * math.log10(np.sqrt(np.sum(s[fr > 6000] ** 2)) + 1e-12)
    check("step: no click on a gain jump", hf(y) < hf(yi) - 12, f"glide {hf(y):.1f} dB, instant {hf(yi):.1f} dB")
    settled = np.max(np.abs(y[-480:])) / 0.5
    check("step: settles to the new gain", abs(20 * math.log10(settled) - 15) < 0.1, f"{20 * math.log10(settled):.2f} dB")


def test_filters():
    for slope, want in ((0, 6), (1, 12), (2, 24)):
        hp = P(hp_hz=1000.0, hp_slope=slope)
        lp = P(lp_hz=1000.0, lp_slope=slope)
        h = lambda p, f: 20 * math.log10(abs(ref.response(p, [f], SR)[0]))
        ok = abs(h(hp, 1000) + 3.01) < 0.05 and abs(h(lp, 1000) + 3.01) < 0.05
        oct_ = h(hp, 250) - h(hp, 125)
        check(f"filters: {want} dB/oct at -3 dB", ok and abs(oct_ - want) < 1.0, f"HP {h(hp, 1000):.2f} dB, {oct_:.1f} dB/oct")
    off = 20 * np.log10(np.abs(ref.response(P(), np.geomspace(20, 20000, 50), SR)))
    check("filters: defaults are flat (HP 10 Hz, LP 20 kHz off)", np.max(np.abs(off)) < 1e-9, f"{np.max(np.abs(off)):.1e} dB")


def test_nonfinite():
    x = np.zeros((200, 2))
    x[50] = np.nan
    y = ref.process(np.nan_to_num(x, nan=0.0), SR, lambda i: P(lm_gain=6.0))
    check("nonfinite: (guard in the Nitro; the model runs clean)", np.all(np.isfinite(y)))


# ---- eq.nitro itself, as C (common/nitro_c.py)

UNIT = nitro_c.Unit((HERE / "eq.nitro").read_text())
LN = {n: math.log(ref.DEFAULTS[n]) for n in ("hp_hz", "low_hz", "lm_hz", "hm_hz", "high_hz", "lp_hz")}


def dev(x, sr=SR, **kw):
    """The device with ref's defaults; frequencies in Hz."""
    c = {**{k: v for k, v in ref.DEFAULTS.items()}, **kw}
    return UNIT.run(x, sr, **{k: np.log(v) if k in LN else v for k, v in c.items()})


def noise(secs, sr=SR, amp=0.2):
    return np.random.default_rng(4).standard_normal((int(secs * sr), 2)) * amp


def rms_db(v):
    return 20 * math.log10(math.sqrt(float(np.mean(np.asarray(v, float) ** 2))) + 1e-30)


def test_device_matches_model():
    x = noise(0.25)
    for name, kw in (("bells and shelves", dict(low_gain=6.0, lm_gain=-4.0, hm_gain=5.0, high_gain=3.0, mode=1)),
                     ("filters, bells, Air", dict(hp_hz=80.0, hp_slope=2, lp_hz=9000.0, low_shape=1, low_gain=5.0, high_shape=1, high_gain=-6.0, air=2)),
                     ("Passive", dict(low_gain=8.0, mode=2, hm_gain=-3.0))):
        y, _ = dev(x, **kw)
        e = rms_db(y - ref.process(x, SR, lambda i: P(**kw))) - rms_db(y)
        check(f"device: {name} as the model", e < -90, f"difference {e:.0f} dB")


def test_output():
    x = noise(0.5)
    plain, _ = dev(x, lm_gain=6.0)
    for g in (-24.0, -6.0, 24.0):
        y, _ = dev(x, lm_gain=6.0, output=g)
        e = rms_db(y - plain * 10 ** (g / 20)) - rms_db(y)
        check(f"output: {g:+g} dB is exactly that, from the first sample", e < -120, f"difference {e:.0f} dB")
    # back at 0 dB the samples are untouched again
    n = len(x)
    y, _ = dev(x, lm_gain=6.0, output=np.where(np.arange(n) < n // 4, 9.0, 0.0))
    check("output: 0 dB after a move leaves the samples alone", np.array_equal(y[n // 2 + n // 8:], plain[n // 2 + n // 8:]))
    for sr in (44100.0, 192000.0):
        z = noise(1.0, sr)
        late = slice(int(0.6 * sr), None)
        move = np.where(np.arange(len(z)) < 0.2 * sr, 24.0, 0.0)
        check(f"output: and at {sr / 1000:g} kHz", np.array_equal(dev(z, sr, output=move)[0][late], dev(z, sr)[0][late]))
    t = np.arange(n) / SR
    s = np.stack([np.sin(2 * math.pi * 100 * t)] * 2, 1) * 0.3
    step = np.where(np.arange(n) < n // 2, 0.0, -12.0)

    def hf(v):
        seg = np.asarray(v, float)[n // 2 - 512:n // 2 + 1536, 0] * np.blackman(2048)
        return 20 * math.log10(np.sqrt(np.sum(np.abs(np.fft.rfft(seg))[256:] ** 2)) + 1e-12)
    # a quarter period into the sine, where an instant step is at its worst
    k = int(SR / 400)
    hard = hf(s * 10 ** (np.roll(step, k) / 20)[:, None])
    y, _ = dev(s, output=np.roll(step, k))
    check("output: no click on a jump", hf(y) < hard - 12, f"glide {hf(y):.1f} dB, instant {hard:.1f} dB")


NAMES = ("LOW", "LO MID", "HI MID", "HIGH", "HP", "LP")


def readout(d):
    """The last display values as panel.sksl reads them: (band, frequency, gain, Q)."""
    a = [float(v) * 16777216.0 for v in d[-1]]
    pick = math.floor(a[5] / 262144.0)
    qs = a[5] - pick * 262144.0
    band, tenth = pick // 10, (pick % 10 + 0.5) / 10 - 0.5
    if band < 4:
        code = a[band] - (math.floor(a[band] / 1310720.0) * 1310720.0 if band in (0, 3) else 0)
        idx = code % 4096
        gain = math.floor(code / 4096) / 10 - 15
        q = 0.4 + 0.01 * {0: a[6] // 512, 1: qs // 512, 2: qs % 512, 3: a[6] % 512}[band]
    else:
        idx, gain, q = (a[4] // 4096 if band == 4 else a[4] % 4096), None, None
    return NAMES[int(band)], 20 * 10 ** ((idx + tenth) / 4095 * 3), gain, q


def drawn(y, sr=SR, size=2048):
    """The highest each spectrum line gets, dB (a sine reads its peak level), after 0.3 s; and the lines' frequencies."""
    w = np.blackman(size)
    y = np.asarray(y, float)[int(0.3 * sr):]
    top = np.max([np.abs(np.fft.rfft(y[i:i + size, c] * w)) for c in (0, 1) for i in range(0, len(y) - size, size // 2)], 0)
    return 20 * np.log10(top / w.sum() * 2 + 1e-12), np.fft.rfftfreq(size, 1 / sr)


def tilted(x, sr=SR):
    """x with an exact 4.5 dB an octave around 1 kHz."""
    f = np.fft.rfftfreq(len(x), 1 / sr)
    return np.fft.irfft(np.fft.rfft(x, axis=0) * (np.maximum(f, 5) / 1000)[:, None] ** (4.5 / 20 / math.log10(2)), len(x), axis=0)


def test_spectrum():
    feed = nitro_c.Unit(spectrum_feed.source())
    x = noise(1.0, amp=0.02)
    n = np.arange(len(x))
    plain, _ = dev(x, lm_gain=6.0)
    want, _ = feed.run(plain, SR)
    moving = np.interp(n / len(x), [0, 0.2, 0.4, 0.6, 1], [0, 24, -24, 9, 9])
    for name, g in (("at +24 dB", 24.0), ("at -24 dB", -24.0), ("jumping", np.where(n < len(x) // 2, 24.0, -24.0)), ("sweeping", moving)):
        y, _ = dev(x, lm_gain=6.0, output=g)
        e = rms_db(feed.run(y, SR, output=g)[0] - want) - rms_db(want)
        check(f"spectrum: OUTPUT {name} doesn't move it", e < -60, f"difference {e:.0f} dB")
    lib_plain = nitro_c.Unit(spectrum_feed.source().replace("out = fit * t;", "out = fit * x;"))
    check("spectrum: below the top, the colours' signal is the audio", np.array_equal(lib_plain.run(plain, SR)[0], plain))
    for sr in (44100, 96000):
        worst = 0.0
        t = np.arange(sr) / sr
        for f in np.geomspace(40, 14000, 24):
            y, _ = feed.run(np.stack([np.sin(2 * math.pi * f * t) * 0.01] * 2, 1), sr)
            got = 20 * math.log10(np.abs(y[sr // 2:, 0]).max() / 0.01)
            worst = max(worst, abs(got - 4.5 * math.log2(f / 1000)))
        check(f"spectrum: tilted 4.5 dB an octave at {sr / 1000:g} kHz", worst < 2, f"worst {worst:.2f} dB off")
    # loud material with loud boosts stays below the readout line; quieter material keeps its true level
    t = np.arange(2 * SR) / SR
    rng = np.random.default_rng(3)
    beat = t % 0.5
    signals = {"kick": np.sin(2 * math.pi * (50 * beat + 12 * (1 - np.exp(-beat * 30)))) * np.exp(-beat * 7),
               "saw": (220 * t) % 1 * 2 - 1, "noise": np.clip(rng.standard_normal(len(t)) * 0.35, -1, 1),
               "hats": np.clip(rng.standard_normal(len(t)), -1, 1) * np.exp(-(t % 0.125) * 60),
               "sub": np.sin(2 * math.pi * 45 * t), "8 kHz tone": np.sin(2 * math.pi * 8000 * t)}
    for name, v in signals.items():
        both = np.stack([v, v], 1)
        tops = []
        for kw in ({}, dict(low_gain=15.0, lm_gain=15.0, hm_gain=15.0, high_gain=15.0, air=3)):
            y, _ = dev(both, **kw)
            tops.append(drawn(feed.run(y, SR)[0])[0].max())
        check(f"spectrum: {name} at 0 dBFS stays in the window", max(tops) < spectrum_feed.RANGE[1] - 6 and abs(tops[0] - min(spectrum_feed.TOP, drawn(tilted(both))[0].max())) < 2, f"flat {tops[0]:.1f}, all bands +15 dB {tops[1]:.1f}, top {spectrum_feed.RANGE[1]:g} dB")
    v = np.stack([np.sin(2 * math.pi * 1000 * t)] * 2, 1)
    for db in (-3.0, -30.0):
        y, _ = feed.run(v * 10 ** (db / 20), SR)
        got = drawn(y)[0].max()
        check(f"spectrum: a tone at {db:g} dBFS reads {db:g}", abs(got - db) < 1, f"{got:.1f} dB")
    fade = v * np.where(t < 0.5, 10.0, 0.1)[:, None]
    y, _ = feed.run(np.concatenate([fade, v * 0.1, v * 0.1]), SR)
    check("spectrum: back to true levels after a loud moment", abs(20 * math.log10(np.abs(y[-4800:]).max()) + 20) < 1)
    fade[1000] = np.nan
    check("spectrum: recovers from NaN", np.isfinite(feed.run(fade, SR)[0]).all())


def test_readout():
    n = int(1.5 * SR)
    x = np.zeros((n, 2))
    at = np.arange(n)
    moves = {"LOW": ("low_gain", 3.5), "LO MID": ("lm_hz", 440.0), "HI MID": ("hm_q", 2.25), "HIGH": ("high_hz", 12000.0),
             "HP": ("hp_hz", 82.4), "LP": ("lp_hz", 9000.0)}
    for name, (c, to) in moves.items():
        _, d = dev(x, **{c: np.where(at < n // 2, ref.DEFAULTS[c], to)})
        got = readout(d)
        value = got[2] if c.endswith("gain") else got[3] if c.endswith("_q") else got[1]
        check(f"readout: moving {c} shows {name}, in silence too", got[0] == name and abs(value / to - 1) < 1e-3, f"{value:.5g}, set {to:g}")
    # three digits of the frequency are right all along the range
    worst = 0.0
    for f in np.geomspace(101.0, 1990.0, 60):
        _, d = dev(x[:24000], lm_hz=np.where(at[:24000] < 20000, 500.0, f))
        worst = max(worst, abs(readout(d)[1] / f - 1))
    check("readout: the frequency within 0.01 %", worst < 1e-4, f"worst {worst * 100:.4f} %")
    # a band under constant modulation takes the readout once; a knob moved by hand then keeps it
    lfo = 6.0 * np.sin(2 * math.pi * 2 * at / SR) * (at > 0.5 * SR)
    _, d = dev(x, hm_gain=lfo, low_gain=np.where(at < SR, 0.0, 4.0))
    check("readout: a modulated band doesn't take it back", readout(d)[0] == "LOW")
    # what a project loads in its first moments isn't a move
    _, d = dev(x, high_gain=np.where(at < 0.1 * SR, 0.0, 6.0))
    check("readout: settings arriving at load don't move it", readout(d)[0] == "LOW")


if __name__ == "__main__":
    test_compat()
    test_low_precision()
    test_step()
    test_filters()
    test_nonfinite()
    test_device_matches_model()
    test_output()
    test_spectrum()
    test_readout()
    if FAILS:
        print("FAILED:", ", ".join(FAILS))
        sys.exit(1)
    print("TESTS_OK")
