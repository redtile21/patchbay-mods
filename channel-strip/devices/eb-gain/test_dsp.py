"""Checks the EB Gain 1.0 model (ref.py). Run: uv run -q --with numpy python test_dsp.py"""
import math
import numpy as np
import ref

SR = 48000
rng = np.random.default_rng(5)
t = np.arange(SR // 4) / SR
noise = 0.3 * rng.standard_normal((SR // 4, 2))
db = lambda v: 20 * math.log10(max(1e-12, v))


def old(x, gain_db=0, pan=0, stereo_width=100, invert_l=0, invert_r=0, sum_mono=0):
    lin, a = math.exp(gain_db * 0.11512925), (pan + 100) * 0.00785398163
    m, s = x.sum(1) / 2, (x[:, 0] - x[:, 1]) / 2 * stereo_width / 100
    y = np.stack([(m + s) * lin * math.cos(a) * 1.41421356, (m - s) * lin * math.sin(a) * 1.41421356], 1)
    y *= [1 - 2 * invert_l, 1 - 2 * invert_r]
    return np.repeat(y.mean(1, keepdims=True), 2, 1) if sum_mono else y


def compat():
    assert np.array_equal(ref.process(noise, SR), noise)
    worst = 0
    for kw in (dict(gain_db=-7), dict(pan=-60, gain_db=3), dict(stereo_width=160, pan=100), dict(sum_mono=1, stereo_width=30),
               dict(invert_l=1), dict(invert_l=1, invert_r=1, stereo_width=150), dict(invert_r=1, sum_mono=1)):
        worst = max(worst, np.abs(ref.process(noise, SR, **kw) - old(noise, **kw)).max())
    print(f"defaults: bit-exact; against 0.9 at seven settings: worst {db(worst):.0f} dB")
    assert worst < 1e-6


def clicks():
    tone = 0.5 * np.stack([np.sin(2 * math.pi * 100 * t), np.sin(2 * math.pi * 100 * t + 0.7)], 1)
    at = t >= 0.1262

    def high(y):      # what lies above 4 kHz around the change
        f = np.fft.rfft(y * np.hanning(len(y))[:, None], axis=0); f[np.fft.rfftfreq(len(y), 1 / SR) < 4000] = 0
        return db(np.abs(np.fft.irfft(f, axis=0)).max())
    for k, a, b in (("gain_db", 0, -24), ("pan", 0, 100), ("stereo_width", 100, 0), ("invert_l", 0, 1), ("sum_mono", 0, 1),
                    ("dc", 0, 1), ("bass", math.log(20), math.log(200))):
        g = high(ref.process(tone, SR, **{k: np.where(at, b, a)}))
        n = high(np.where(at[:, None], ref.process(tone, SR, **{k: b}), ref.process(tone, SR, **{k: a})))
        print(f"switching {k:12s}: click {g:.0f} dB, instant {n:.0f} dB")
        assert g < -55 and (k == "dc" or g < n - 15)


def bass():
    L = SR
    for f in (50, 100, 200, 400):
        s = 0.5 * np.sin(2 * math.pi * f * np.arange(L) / SR)
        side, mid = np.stack([s, -s], 1), np.stack([s, s], 1)
        a = ref.process(side, SR, bass=math.log(100))[L // 2:]
        assert np.allclose(ref.process(mid, SR, bass=math.log(100))[L // 2:], mid[L // 2:], atol=1e-9)
        want = -10 * math.log10(1 + (100 / f) ** 4)
        got = db(np.abs(a[:, 0]).max() / 0.5)
        print(f"Bass Mono 100 Hz: side at {f} Hz {got:.1f} dB (want {want:.1f}); mid unchanged")
        assert abs(got - want) < 0.1
    # a mono source with the left channel recorded inverted: correcting it keeps the bass
    y = ref.process(np.stack([-s, s], 1), SR, bass=math.log(500), invert_l=1)[L // 2:]
    assert np.allclose(y[:, 0], s[L // 2:], atol=1e-9)


def dc():
    x = np.full((SR, 2), 0.1)
    y = ref.process(x, SR, dc=1)
    s = np.sin(2 * math.pi * 20 * np.arange(SR) / SR); z = ref.process(np.stack([s, s], 1), SR, dc=1)[SR // 2:]
    print(f"DC filter: 0.1 offset leaves {abs(y[-1, 0]):.1e} after 1 s; 20 Hz {db(np.abs(z).max()):.2f} dB")
    assert abs(y[-1, 0]) < 1e-6 and db(np.abs(z).max()) > -0.4
    x = noise[:2000].copy(); x[100], x[200] = np.nan, np.inf
    assert np.isfinite(ref.process(x, SR, dc=1, bass=5.0)).all()


if __name__ == "__main__":
    for f in (compat, clicks, bass, dc):
        f()
    print("TESTS_OK")
