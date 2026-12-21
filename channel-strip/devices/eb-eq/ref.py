"""EB EQ 1.0 reference model (gen.py writes eq.nitro from the same formulas; test_dsp.py checks both).

The bands keep 0.9's curves: RBJ cookbook biquads (bilinear, so the panel's tan-warped curve is exactly what is
heard), with 0.9's Mode rules, Passive dip and Air. 1.0 runs each as a trapezoidal state-variable filter (Simper) whose
g, k, m0, m1, m2 reproduce that biquad exactly: quiet in f32 at 20-40 Hz, where 0.9's direct-form biquads were noisy,
and its coefficients glide (one-pole per sample) so knob jumps, Mode, shape and slope changes don't click.
(A magnitude-matched design (Vicanek) was tried for the top octave and dropped: tens of dB wrong for high shelves.)
"""
import math
import numpy as np

SMOOTH = 0.007            # s, the coefficients' one-pole glide (as EB Compressor's controls)
AIR_F = 14000.0           # Hz, Air's shelf
AIR_Q = 0.5


def bell_q(q, g, mode):
    """Bell Q per Mode (0.9's bq): Console narrows as the gain grows, Passive is broad."""
    r = q
    if mode == 1:
        r = min(8.0, q * (0.4 + 0.12 * abs(g)))
    if mode == 2:
        r = q * 0.6
    return max(r, 0.1)


def shelf_q(q, mode):
    """Shelf Q per Mode (0.9's sq): Console overshoots a little, Passive is gentle."""
    r = q
    if mode == 1:
        r = min(4.0, q * 1.4)
    if mode == 2:
        r = q * 0.7
    return max(r, 0.1)


def rbj(kind, g, f, q, sr):
    """0.9's biquads (eq.nitro 0.9 / RBJ cookbook): b0, b1, b2, a1, a2 (a0 = 1). kind: bell, low, high."""
    w0 = 2 * math.pi * min(max(f, 20.0), 20000.0) / sr
    cw, sw = math.cos(w0), math.sin(w0)
    A = math.exp(g * 0.0575646273)
    if kind == "bell":
        al = sw / (2 * max(q, 0.1))
        b, a = (1 + al * A, -2 * cw, 1 - al * A), (1 + al / A, -2 * cw, 1 - al / A)
    else:
        al2 = sw * math.sqrt(A) / max(q, 0.1)
        if kind == "low":
            b = (A * ((A + 1) - (A - 1) * cw + al2), 2 * A * ((A - 1) - (A + 1) * cw), A * ((A + 1) - (A - 1) * cw - al2))
            a = ((A + 1) + (A - 1) * cw + al2, -2 * ((A - 1) + (A + 1) * cw), (A + 1) + (A - 1) * cw - al2)
        else:
            b = (A * ((A + 1) + (A - 1) * cw + al2), -2 * A * ((A - 1) + (A + 1) * cw), A * ((A + 1) + (A - 1) * cw - al2))
            a = ((A + 1) - (A - 1) * cw + al2, 2 * ((A - 1) - (A + 1) * cw), (A + 1) - (A - 1) * cw - al2)
    return b[0] / a[0], b[1] / a[0], b[2] / a[0], a[1] / a[0], a[2] / a[0]


def design(kind, g, f, q, sr):
    """The SVF for rbj()'s curve, in closed form (Simper; well-conditioned in f32, unlike converting the biquad):
    g, k, m0, m1, m2. test_compat checks it against rbj()."""
    t = math.tan(math.pi * min(max(f, 20.0), 20000.0) / sr)
    A = math.exp(g * 0.0575646273)
    q = max(q, 0.1)
    if kind == "bell":
        k = 1 / (q * A)
        return t, k, 1.0, k * (A * A - 1), 0.0
    if kind == "low":
        k = 1 / q
        return t / math.sqrt(A), k, 1.0, k * (A - 1), A * A - 1
    k = 1 / q
    return t * math.sqrt(A), k, A * A, k * (1 - A) * A, 1 - A * A


def to_svf(b0, b1, b2, a1, a2):
    """The trapezoidal SVF (Simper) with this biquad's transfer function: g, k, m0, m1, m2 (y = m0 v0 + m1 v1 + m2 v2)."""
    g = math.sqrt(max((1 + a1 + a2) / (1 - a1 + a2), 1e-12))
    k = 2 * (1 - a2) / ((1 - a1 + a2) * g)
    D = 1 + g * k + g * g
    m0 = D * (b0 - b1 + b2) / 4
    m2 = (D * b1 - 2 * m0 * (g * g - 1)) / (2 * g * g)
    m1 = (D * b0 - m0 * D - m2 * g * g) / g
    return g, k, m0, m1, m2


def butter_svf(f, sr, q, high):
    """A bilinear Butterworth section as an SVF: g, k, m0, m1, m2 (0.9's sections: the same response)."""
    g = math.tan(math.pi * min(max(f, 20.0), 20000.0, 0.49 * sr) / sr)
    k = 1 / q
    return (g, k, 1.0, -k, -1.0) if high else (g, k, 0.0, 0.0, 1.0)


def one_pole_svf(f, sr, high):
    """A bilinear one-pole (6 dB/oct) as an SVF: a biquad with a2 = b2 = 0, so slope changes glide like the rest."""
    g = math.tan(math.pi * min(max(f, 20.0), 20000.0, 0.49 * sr) / sr)
    r = math.sqrt(g)                      # the biquad (a2 = b2 = 0) as an SVF, in closed form
    return (r, (1 + g) / r, 1.0, -r, -1.0) if high else (r, (1 + g) / r, 0.0, r, 1.0)


IDENT = (0.1, 1.0, 1.0, 0.0, 0.0)   # passes the input (m0 = 1); g, k harmless


def svf_response(c, f, sr):
    g, k, m0, m1, m2 = c
    z = np.exp(1j * 2 * np.pi * np.asarray(f) / sr)
    zi = 1 / z
    D = (1 + g * k + g * g) + 2 * (g * g - 1) * zi + (1 - g * k + g * g) * zi * zi
    v1 = g * (1 - zi * zi) / D
    v2 = g * g * (1 + zi) ** 2 / D
    return m0 + m1 * v1 + m2 * v2


class SVF:
    def __init__(self, c):
        self.c = np.array(c, dtype=float)
        self.ic1 = np.zeros(2)
        self.ic2 = np.zeros(2)

    def step(self, x, target, a):
        self.c += a * (np.asarray(target) - self.c)
        g, k, m0, m1, m2 = self.c
        a1 = 1 / (1 + g * (g + k))
        a2 = g * a1
        a3 = g * a2
        v3 = x - self.ic2
        v1 = a1 * self.ic1 + a2 * v3
        v2 = self.ic2 + a2 * self.ic1 + a3 * v3
        self.ic1 = 2 * v1 - self.ic1
        self.ic2 = 2 * v2 - self.ic2
        return m0 * x + m1 * v1 + m2 * v2


def bands(p, sr):
    """The SVF coefficient targets, in signal order: hp, hp2, lo, lo2, lm, hm, hi, air, lp, lp2 (one-poles for 6 dB)."""
    md = p["mode"]
    out = {}
    for side, high in (("hp", True), ("lp", False)):
        f, slope = p[f"{side}_hz"], p[f"{side}_slope"]
        off = (f <= 10.5) if high else (f >= 19900.0)
        out[side] = out[side + "2"] = IDENT
        if not off:
            if slope == 0:
                out[side] = one_pole_svf(f, sr, high)
            elif slope == 1:
                out[side] = butter_svf(f, sr, 1 / math.sqrt(2), high)
            else:
                out[side] = butter_svf(f, sr, 0.5411961, high)
                out[side + "2"] = butter_svf(f, sr, 1.306563, high)
    lo_kind = "low" if p["low_shape"] == 0 else "bell"
    lo_q = shelf_q(p["low_q"], md) if lo_kind == "low" else bell_q(p["low_q"], p["low_gain"], md)
    out["lo"] = design(lo_kind, p["low_gain"], p["low_hz"], lo_q, sr)
    out["lo2"] = IDENT
    if md == 2 and lo_kind == "low" and p["low_gain"] > 0:   # Passive: a low boost also dips just above
        out["lo2"] = design("bell", -0.4 * p["low_gain"], p["low_hz"] * 2.5, 0.9, sr)
    out["lm"] = design("bell", p["lm_gain"], p["lm_hz"], bell_q(p["lm_q"], p["lm_gain"], md), sr)
    out["hm"] = design("bell", p["hm_gain"], p["hm_hz"], bell_q(p["hm_q"], p["hm_gain"], md), sr)
    hi_kind = "high" if p["high_shape"] == 0 else "bell"
    hi_q = shelf_q(p["high_q"], md) if hi_kind == "high" else bell_q(p["high_q"], p["high_gain"], md)
    out["hi"] = design(hi_kind, p["high_gain"], p["high_hz"], hi_q, sr)
    out["air"] = design("high", 2.0 * p["air"], min(AIR_F, 0.42 * sr), AIR_Q, sr) if p["air"] > 0 else IDENT
    return out


ORDER = ("hp", "hp2", "lo", "lo2", "lm", "hm", "hi", "air", "lp", "lp2")

DEFAULTS = dict(hp_hz=10.0, hp_slope=1, low_gain=0.0, low_hz=100.0, low_q=0.71, low_shape=0,
                lm_gain=0.0, lm_hz=500.0, lm_q=1.0, hm_gain=0.0, hm_hz=2500.0, hm_q=1.0,
                high_gain=0.0, high_hz=8000.0, high_q=0.71, high_shape=0, lp_hz=20000.0, lp_slope=1, mode=0, air=0)


def response(p, f, sr):
    """The static response of the whole EQ (complex), for the tests and the display."""
    h = np.ones(len(np.atleast_1d(f)), dtype=complex)
    for name, c in bands(p, sr).items():
        h *= svf_response(c, f, sr)
    return h


def process(x, sr, params_at):
    """x: (n, 2); params_at(i) -> params dict (allows automation). Returns y."""
    a = 1 - math.exp(-1 / (SMOOTH * sr))
    p = params_at(0)
    t = bands(p, sr)
    svfs = {n: SVF(c) for n, c in t.items()}
    y = np.zeros_like(x)
    last = None
    for i in range(len(x)):
        p = params_at(i)
        if p != last:
            t = bands(p, sr)
            last = p
        s = x[i]
        for n in ORDER:
            s = svfs[n].step(s, t[n], a)
        y[i] = s
    return y
