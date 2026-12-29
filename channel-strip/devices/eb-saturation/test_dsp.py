"""Offline checks of ref.py (the reference of saturation.nitro).
Run: uv run -q --with numpy --with scipy python test_dsp.py [latency|flat|alias|nyquist|character|peak|zipper|autogain|
precision|nonfinite|all]"""
from __future__ import annotations

import math
import sys

import numpy as np

import ref

SR = 48000.0
FAILS = []


def check(name, ok, detail=""):
    print(f"  {'ok  ' if ok else 'FAIL'}  {name}  {detail}")
    if not ok:
        FAILS.append(name)


def db(v):
    return 20 * math.log10(max(float(v), 1e-30))


def rms(x):
    return float(np.sqrt(np.mean(np.square(x))))


def stereo(s):
    return np.stack([s, s], axis=1)


def sine(f, secs=0.5, amp=0.5):
    t = np.arange(int(secs * SR)) / SR
    return amp * np.sin(2 * math.pi * f * t)


def saw(f0, secs=0.5, amp=0.5, top=23900.0):
    """A band-limited saw whose harmonics reach top (synth saws reach nearly Nyquist: EB TableShaper)."""
    t = np.arange(int(secs * SR)) / SR
    s = np.zeros_like(t)
    for h in range(1, int(top // f0) + 1):
        s += math.sin(0.0) + np.sin(2 * math.pi * h * f0 * t) / h
    return amp * s / np.abs(s).max()


def inharmonic_db(y, f0, skip=4096):
    """Energy outside the harmonics of f0 (aliasing), dB below the total."""
    y = y[skip:]
    from scipy.signal.windows import blackmanharris
    w = blackmanharris(len(y))
    Y = np.abs(np.fft.rfft(y * w)) ** 2
    f = np.fft.rfftfreq(len(y), 1 / SR)
    bw = 3 * SR / len(y)
    harm = np.zeros(len(Y), bool)
    for m in range(0, int(f[-1] // f0) + 2):
        harm |= np.abs(f - m * f0) <= bw * 2
    return 10 * math.log10(Y[~harm].sum() / Y.sum())


class Old:
    """EB Saturation 0.9's curve path, the part that aliases: base rate, or 2x with design(8, 0.04), no ADAA."""

    @staticmethod
    def run(x, kind, drive_db, os2):
        g = ref.dbgain(drive_db)
        if not os2:
            return ref.curve(kind, x * g)
        from halfband import COEFS
        e, o = ref._paths((x * g).copy(), (x * g).copy(), COEFS)
        u = np.empty(2 * len(x))
        u[0::2], u[1::2] = e, o
        s = ref.curve(kind, u)
        a, b = ref._paths(s[1::2].copy(), s[0::2].copy(), COEFS)
        return 0.5 * (a + b)


def new_curve(x, kind, drive_db, q):
    """1.0's curve path alone (up, ADAA2, down, EQ)."""
    vals, G = ref.get_tables()
    k = ref.QUALITY[q]
    return ref.eq(ref.down(ref.adaa2(vals, G, ref.TABLE_OF[kind], ref.up(x * ref.dbgain(drive_db), k)), k), q)


def t_latency():
    print("latency: an impulse through the dry path peaks about LATENCY samples late; the wet path matches it")
    for q in (0, 1):
        gd = ref.group_delay(q)
        check(f"Quality {'off (2x)' if q == 0 else 'on (4x)'} group delay {gd:.2f}", abs(gd - ref.LATENCY) < 0.6)
    x = stereo(sine(1000.0, amp=0.01))
    for q in (0, 1):
        out, wet, dry = ref.process(x, SR, type=3, quality=q)
        r = (wet - dry)[4800:, 0]
        check(f"Hard Clip, -40 dBFS, Quality {q}: wet = dry", db(rms(r) / rms(dry[4800:, 0])) < -40, f"({db(rms(r) / rms(dry[4800:, 0])):.1f} dB)")


def t_flat():
    print("flat: Drive 0 on a quiet signal, the wet path's response to 19 kHz (ADAA2's dip taken out by the EQ)")
    for q in (0, 1):
        worst = 0.0
        for f in (100, 1000, 5000, 10000, 15000, 19000):
            x = sine(f, 0.2, 0.01)
            y = new_curve(x, 3, 0.0, q)
            worst = max(worst, abs(db(rms(y[2000:]) / rms(x[2000:]))))
        check(f"Quality {q}: within 0.25 dB", worst < 0.25, f"(worst {worst:.3f} dB)")


def t_alias():
    print("alias: a 3997 Hz sine at -6 dBFS, aliasing below the total (dB); 0.9 base / 2x vs 1.0 2x / 4x")
    x = sine(3997.0, 0.5, 0.5)
    for drive in (12.0, 36.0):
        for kind in range(9):
            if kind == 6:
                continue
            o1 = inharmonic_db(Old.run(x, kind, drive, False), 3997.0)
            o2 = inharmonic_db(Old.run(x, kind, drive, True), 3997.0)
            n2 = inharmonic_db(new_curve(x, kind, drive, 0), 3997.0)
            n4 = inharmonic_db(new_curve(x, kind, drive, 1), 3997.0)
            ok = (n2 < o2 - 15 or n2 < -80) and n4 < n2 + 0.5     # -87.6 dB is the measurement floor
            check(f"Drive {drive:4.0f} {ref.TYPES[kind]:11s} 0.9: {o1:6.1f} / {o2:6.1f}   1.0: {n2:6.1f} / {n4:6.1f}", ok)


def t_nyquist():
    print("nyquist: a C7 saw (2093 Hz, harmonics to 23.9 kHz) at Drive 12 dB, aliasing below the total")
    x = saw(2093.0)
    for kind in (0, 3, 7):
        o2 = inharmonic_db(Old.run(x, kind, 12.0, True), 2093.0)
        n2 = inharmonic_db(new_curve(x, kind, 12.0, 0), 2093.0)
        n4 = inharmonic_db(new_curve(x, kind, 12.0, 1), 2093.0)
        check(f"{ref.TYPES[kind]:11s} 0.9 2x {o2:6.1f}   1.0 2x {n2:6.1f}  4x {n4:6.1f}", n4 < -60 and n2 < o2 - 10)


def t_character():
    print("character: harmonics 1-7 of a 200 Hz sine against the ideal curve (64x, no ADAA): ADAA2 keeps the sound")
    x = sine(200.0, 0.5, 0.5)
    for kind in range(9):
        if kind == 6:
            continue
        ideal = ref.down(ref.curve(kind, ref.up(x * ref.dbgain(18.0), 64)), 64)
        y = new_curve(x, kind, 18.0, 1)
        def harms(s):
            s = s[8000:]
            w = np.hanning(len(s))
            S = np.abs(np.fft.rfft(s * w))
            f = np.fft.rfftfreq(len(s), 1 / SR)
            return np.array([S[np.argmin(np.abs(f - 200 * h))] for h in range(1, 8)])
        a, b = harms(ideal), harms(y)
        big = a > a[0] * 1e-3
        worst = float(np.max(np.abs(20 * np.log10(b[big] / a[big])))) if big.any() else 0.0
        check(f"{ref.TYPES[kind]:11s} harmonics above -60 dB within 0.5 dB", worst < 0.5, f"(worst {worst:.3f} dB)")


def t_peak():
    print("peak: 36 dB into a 3 kHz tone at 0 dBFS (field notes): the output peak against the ideal curve's")
    print("        (the curve at 64x, band-limited; a hard-driven tone overshoots after band-limiting either way)")
    x = stereo(sine(3000.0, 0.3, 1.0))
    for kind in range(9):
        if kind == 6:
            continue
        ideal = float(np.abs(ref.down(ref.curve(kind, ref.up(x[:, 0] * ref.dbgain(36.0), 64)), 64)[2000:]).max())
        for q in (0, 1):
            y = new_curve(x[:, 0], kind, 36.0, q)
            pk = float(np.abs(y[2000:]).max())
            out, _, _ = ref.process(x, SR, type=kind, drive=36.0, quality=q)
            check(f"{ref.TYPES[kind]:11s} Quality {q}: curve peak {db(pk):+.1f} dBFS, ideal {db(ideal):+.1f}; "
                  f"device out {db(np.abs(out[2000:]).max()):+.1f}", np.isfinite(out).all() and db(pk) < db(ideal) + 1.0)


def t_zipper():
    print("zipper: Drive automated 0..24 dB in 512-sample steps (as Bitwig sends it) on a 200 Hz saw, Hard Clip:")
    print("        the inharmonic energy (the steps' sidebands) against a smooth ramp's (EB TableShaper's metric)")
    n = int(3 * SR)
    ramp = np.linspace(0.0, 24.0, n)
    steps = ramp[(np.arange(n) // 512) * 512]
    x = stereo(saw(200.0, 3.0, 0.25, top=20000.0))
    res = {}
    for name, d in (("stepped", steps), ("ramp", ramp)):
        _, wet, _ = ref.process(x, SR, type=3, drive=d, quality=1)
        res[name] = inharmonic_db(wet[int(SR):int(2 * SR), 0], 200.0, skip=0)
    check(f"stepped {res['stepped']:.1f} dB, ramp {res['ramp']:.1f} dB", res["stepped"] < res["ramp"] + 3)


def t_autogain():
    print("autogain: pink noise at -18 dBFS RMS, Drive 24 dB: output RMS against input RMS, every Type")
    rng = np.random.default_rng(1)
    w = rng.standard_normal(int(2 * SR))
    W = np.fft.rfft(w)
    f = np.fft.rfftfreq(len(w), 1 / SR)
    W[1:] /= np.sqrt(f[1:])
    W[0] = 0
    pn = np.fft.irfft(W, len(w))
    pn *= ref.dbgain(-18.0) / rms(pn)
    x = stereo(pn)
    for kind in range(9):
        out, _, _ = ref.process(x, SR, type=kind, drive=24.0, autogain=True)
        d = db(rms(out[int(SR):, 0]) / rms(x[int(SR):, 0]))
        off, _, _ = ref.process(x, SR, type=kind, drive=24.0, autogain=False)
        d0 = db(rms(off[int(SR):, 0]) / rms(x[int(SR):, 0]))
        check(f"{ref.TYPES[kind]:11s} {d:+.2f} dB (off: {d0:+.1f})", abs(d) < 1.0)


def t_precision():
    print("precision: ADAA2 with f32 inputs (as the Nitro) against 64-bit, Drive 36 dB and Drive 0 at -60 dBFS")
    vals, G = ref.get_tables()
    for amp, drive in ((0.5, 36.0), (0.001, 0.0)):
        x = ref.up(sine(997.0, 0.2, amp) * ref.dbgain(drive), 4)
        for kind in (0, 7):
            t = ref.TABLE_OF[kind]
            a = ref.adaa2(vals, G, t, x)
            b = ref.adaa2(vals, G, t, x.astype(np.float32).astype(float))
            d = db(rms(a - b) / rms(a))
            check(f"{ref.TYPES[kind]:8s} amp {amp} drive {drive:4.0f}: f32 error {d:.1f} dB", d < -70)


def t_nonfinite():
    print("nonfinite: NaN and infinite input become silence; the output stays finite")
    x = stereo(sine(440.0, 0.2, 0.5))
    x[1000:1010, 0] = np.nan
    x[2000, 1] = np.inf
    out, _, _ = ref.process(x, SR, type=1, drive=12.0)
    check("finite output", np.isfinite(out).all())


def t_device():
    print("device: saturation.nitro itself, run as C (common/nitro_c.py), against this model; left and right differ")
    import nitro_c
    unit = nitro_c.Unit((ref.Path(ref.__file__).resolve().parent / "saturation.nitro").read_text())
    rng = np.random.default_rng(5)
    n = int(0.4 * SR)
    t = np.arange(n) / SR
    x = np.stack([0.5 * np.sin(2 * math.pi * 331 * t) + 0.05 * rng.standard_normal(n), saw(277.0, 0.4, 0.3)], axis=1)
    x[n // 3:n // 3 + 2000] = 0.0       # equal inputs take ADAA2's simpler forms
    for kind in range(9):
        for q, mix, bias in ((0, 100.0, 0.0), (1, 60.0, 0.4)):
            y, _ = unit.run(x, SR, sat_type=kind, drive=12.0, bias=bias, mix=mix, oversampling=q)
            want, _, _ = ref.process(x, SR, type=kind, drive=12.0, bias=bias, mix=mix, quality=q)
            e = db(rms(y - want) / rms(want))
            check(f"{ref.TYPES[kind]:11s} {'4x' if q else '2x'} Mix {mix:3.0f} Bias {bias}: difference {e:.0f} dB", e < -70)


def t_dry_rest():
    print("dry_rest: at Mix 100 % the dry path rests; its filters start clean DRY_WARM samples before Mix moves")
    print("          (the error as heard: times the dry share while Mix glides from 100 % to 0 %):")
    x = np.random.default_rng(3).standard_normal(int(0.5 * SR)) * 0.25
    s, w = 9000, ref.DRY_WARM
    share = 1 - 0.01 * ref.smooth(ref.mix_go(np.where(np.arange(len(x)) < s, 100.0, 0.0)), len(x), SR)[s + w:]
    for q in (0, 1):
        e = (ref.dry_channel(x, q)[s + w:] - ref.dry_channel(x[s:], q)[w:]) * share
        check(f"{'4x' if q else '2x'}: warmed against always running {db(np.max(np.abs(e))):.1f} dBFS", db(np.max(np.abs(e))) < -80)
    mix = np.where(np.arange(4000) < 1000, 100.0, 40.0)
    go = ref.mix_go(mix)
    check("Mix waits DRY_WARM samples, then follows", np.all(go[:1000 + w - 1] == 100) and np.all(go[1000 + w + 1:] == 40))
    gate = np.where((np.arange(int(3 * SR)) // 6000) % 2 == 0, 40.0, 100.0)
    check("Mix switched on and off 100 % in rhythm isn't held back", np.array_equal(ref.mix_go(gate), gate))


TESTS = {"device": t_device, "dry_rest": t_dry_rest, "latency": t_latency, "flat": t_flat, "alias": t_alias, "nyquist": t_nyquist, "character": t_character,
         "peak": t_peak, "zipper": t_zipper, "autogain": t_autogain, "precision": t_precision, "nonfinite": t_nonfinite}

if __name__ == "__main__":
    sys.path.insert(0, str(ref.Path(ref.__file__).resolve().parents[1] / "common"))
    names = sys.argv[1:] or ["all"]
    for name in (TESTS if names == ["all"] else names):
        TESTS[name]()
    print("TESTS_OK" if not FAILS else f"FAILED: {FAILS}")
    sys.exit(1 if FAILS else 0)
