"""Checks the EB Gate 1.0 model (ref.py). Run: uv run -q --with numpy python test_dsp.py"""
import math
import numpy as np
import ref

SR = 48000


def tone(hz, secs, amp=0.5):
    t = np.arange(int(secs * SR)) / SR
    s = (amp * np.sin(2 * math.pi * hz * t)).astype(np.float32)
    return np.stack([s, s], 1)


def ripple():
    # Expander on a steady 40 Hz note 6 dB below the threshold: how much the gain wobbles.
    x = tone(40, 1.0, 10 ** (-26 / 20))
    p = dict(mode=1, threshold=-20.0, attack=0.5, release=50.0)
    _, g_old = ref.process(x, SR, p, lat=0, hold_s=0)
    _, g_new = ref.process(x, SR, p)
    w_old, w_new = np.ptp(g_old[SR // 2:]), np.ptp(g_new[SR // 2:])
    print(f"ripple 40 Hz: 0.9 {w_old:.2f} dB, 1.0 {w_new:.3f} dB, gain {g_new[-1]:.2f} dB")
    assert w_new < 0.05 and w_old > 0.5
    assert abs(g_new[-1] - (-6.0)) < 0.3          # 1:2 -> 6 dB below gives 6 dB down


def ratio():
    x = tone(1000, 0.5, 10 ** (-30 / 20))
    for R in (1.5, 4.0, 8.0):
        _, g = ref.process(x, SR, dict(mode=1, threshold=-20.0, ratio=R, range_db=80.0, release=20.0))
        want = -10.0 * (R - 1)
        print(f"ratio 1:{R}: {g[-1]:.2f} dB (want {want:.2f})")
        assert abs(g[-1] - want) < 0.2


def lookahead():
    # Silence, then a hit: the gate (closed, 40 dB) must be open by the time the hit comes out.
    n = SR // 2
    x = np.zeros((n, 2), np.float32)
    x[SR // 4:] = tone(200, 0.25, 0.5)[: n - SR // 4]
    y, _ = ref.process(x, SR, dict(threshold=-40.0, attack=0.5))
    y0, _ = ref.process(x, SR, dict(threshold=-40.0, attack=0.5), lat=0)
    on = SR // 4
    first = slice(0, 48)        # the first millisecond of the hit
    e_new = np.sum(y[on + ref.LAT:][first] ** 2) / np.sum(x[on:][first] ** 2)
    e_old = np.sum(y0[on:][first] ** 2) / np.sum(x[on:][first] ** 2)
    print(f"first ms kept: no lookahead {10*math.log10(e_old):.1f} dB, lookahead {10*math.log10(e_new):.2f} dB")
    assert 10 * math.log10(e_new) > -0.5 and 10 * math.log10(e_old) < -2


def latency():
    x = np.zeros((400, 2), np.float32); x[10] = 1.0
    p = dict(threshold=-80.0, range_db=0.0)
    y, _ = ref.process(x, SR, p)
    assert int(np.argmax(np.abs(y[:, 0]))) == 10 + ref.LAT
    print(f"latency: {ref.LAT} samples")


def hpf():
    # 30 Hz rumble at -30 dB should not open a -40 dB gate with SC HPF at 200 Hz.
    x = tone(30, 0.5, 10 ** (-30 / 20))
    _, g_off = ref.process(x, SR, dict(threshold=-40.0))
    _, g_on = ref.process(x, SR, dict(threshold=-40.0, release=20.0, sc_hpf=math.log(200.0)))
    print(f"sc hpf: off {g_off[-1]:.1f} dB, 200 Hz {g_on[-1]:.1f} dB")
    assert g_off[-1] > -1 and g_on[-1] < -39


def hpf_stereo():
    # SC HPF must not depend on how the channels relate: in phase, out of phase and one side only all open the gate.
    m = tone(1000, 0.4, 10 ** (-30 / 20))[:, 0]
    for name, x in (("in phase", [m, m]), ("out of phase", [m, -m]), ("left only", [m, 0 * m])):
        _, g = ref.process(np.stack(x, 1), SR, dict(mode=1, threshold=-20.0, release=20.0, sc_hpf=math.log(100.0)))
        print(f"sc hpf 100 Hz, 1 kHz {name}: {g[-1]:.2f} dB")
        assert abs(g[-1] - (-10.0)) < 0.3        # 1:2, 10 dB below the threshold


def nonfinite():
    x = tone(1000, 0.1); x[100] = np.nan; x[200] = np.inf
    y, g = ref.process(x, SR)
    assert np.all(np.isfinite(y)) and np.all(np.isfinite(g))


for t in (ripple, ratio, lookahead, latency, hpf, hpf_stereo, nonfinite):
    t()
print("TESTS_OK")
