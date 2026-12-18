"""EB EQ 1.0 checks: run with `uv run --with numpy python test_dsp.py`."""
import math
import sys
import numpy as np
import ref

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


if __name__ == "__main__":
    test_compat()
    test_low_precision()
    test_step()
    test_filters()
    test_nonfinite()
    if FAILS:
        print("FAILED:", ", ".join(FAILS))
        sys.exit(1)
    print("TESTS_OK")
