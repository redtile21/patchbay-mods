"""EB Saturation 1.0: Python reference of saturation.nitro (gen.py writes the Nitro from the same constants).

    x ─► Drive, Bias, the Type's pre-filters ─► ↑2x/4x ─► the Type's curve, ADAA2 ─► ↓ ─► EQ ─► - curve(Bias)
      ─► the Type's post-filters ─► DC block ─► Tone ─► Auto Gain ─► safety ─► Mix with the dry path ─► Output

What changed from 0.9 (the curves, the Types' filters and Tone are 0.9's):
- **Always oversampled**: Quality off is 2x, on is 4x (0.9: off ran the curve at the base rate, about 14 dB of
  aliasing at high drive; on was 2x). The half-bands are EB TableShaper's: the steep design(16, 0.01) for the first
  stage, design(8, 0.04) after it (common/halfband.py).
- **Second-order ADAA** on every curve, as EB TableShaper: each curve is a 4097-point table over -64..64 (h = 1/32),
  read linearly; only the second integral G is kept (64-bit) and F comes from its differences. On a straight line
  ADAA2 is the 3-point mean, so the dry path takes the same mean, and EB TableShaper's EQ (7 taps at 2x, 5 at 4x)
  flattens both. The Exciter's curve (0.9: never oversampled) now runs oversampled too.
- **Fixed latency**: both Qualities come to about LATENCY samples, wet and dry alike, declared to Bitwig, so switching
  Quality never changes the delay compensation.
- **Smoothing**: Drive, Bias, Tone (dB), Mix and Output (dB) go through three 7 ms one-poles (EB TableShaper's).
- **Auto Gain** matches the input level (boost capped at +24 dB over any Drive cut), as EB TableShaper's: 0.3 s RMS followers (0.9: -0.6 dB per dB of Drive).
- **Type and Quality changes crossfade** over XF samples: the new setting starts with cleared filters beside the old
  one (gen.py: engines A and B).
- **Safety** as EB TableShaper's: untouched to +6 dBFS, then tanh towards +12.

Stereo signals are numpy arrays of shape (n, 2); most functions here take one channel (n,).
"""
from __future__ import annotations

import math
import sys
from pathlib import Path

import numpy as np
from scipy.signal import lfilter

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "common"))
from halfband import COEFS, COEFS_FIRST  # noqa: E402

TYPES = ("Tape", "Tube", "Soft Clip", "Hard Clip", "Transformer", "Console", "Exciter", "Diode Si", "Diode Ge")
TABLE_OF = (0, 1, 2, 3, 4, 5, 0, 6, 7)   # the Exciter's curve is Tape's (tanh): 8 tables
NT = 8
N = 4097            # points per table
R = 64.0            # input range: -R..R; past the ends the held value integrates on
H = 2 * R / (N - 1)  # 1/32
SMOOTH = 0.007      # three one-poles of this, seconds
DRY_HOLD = 2.0      # s at Mix 100 % before the dry path rests
DRY_WARM = 512      # samples the dry path's filters run before Mix leaves 100 % (at 100 % they rest)
DC_HZ = 8.0
TONE_HZ = 1000.0
AG_TIME = 0.3
AG_TOP = 10 ** (24 / 20)
KNEE = 2.0
CEIL = 4.0
ADAA_TOL = 1e-4
QUALITY = (2, 4)
# EB TableShaper's EQ (ref.fit_eq): ADAA2's 3-point mean dips the top, (1 + 2 cos(w / k)) / 3; these symmetric FIRs
# take it out (2x: within 0.2 dB to 19 kHz, 4x: 0.07 dB).
EQ = ((-0.016722547366741752, 0.0699413937267127, -0.2412010759335363, 1.3759644591471307, -0.2412010759335363,
       0.0699413937267127, -0.016722547366741752),
      (0.006251251568641808, -0.039815263962289564, 1.0671280247872956, -0.039815263962289564, 0.006251251568641808))
LATENCY = 8         # samples, both Qualities (group_delay: about 8.2 and 8.5)
XF = 512            # Type / Quality crossfade, samples
METER_TAU = 0.0208  # 0.9's meter decay, 0.999 a sample at 48 kHz, now the same time at every rate


def dbgain(d):
    return 10.0 ** (np.asarray(d, float) / 20.0)


# ---- the curves (0.9's shape(), diode())

def curve(kind, v):
    """Type kind's curve (Exciter: tanh) over input v, 64-bit."""
    v = np.asarray(v, float)
    k = TABLE_OF[kind] if kind == 6 else kind
    if k in (0,):
        return np.tanh(v)
    if k in (1, 4):
        a = 0.7 if k == 1 else 0.85
        return np.where(v >= 0, np.tanh(v), np.tanh(a * v) / a)
    if k == 2:
        c = np.clip(v, -1.0, 1.0)
        return 1.5 * c - 0.5 * c ** 3
    if k == 3:
        return np.clip(v, -1.0, 1.0)
    if k == 5:
        kc = np.where(v < 0, 0.8, 1.0)
        return v / np.sqrt(1.0 + kc * kc * v * v)
    # diodes: silicon knee 0.7 (hard), germanium 0.3 / 0.22 (soft)
    if k == 7:
        t, sl = np.full_like(v, 0.7), 0.08
    else:
        t, sl = np.where(v < 0, 0.22, 0.3), 0.25
    a = np.abs(v)
    return np.sign(v) * np.where(a > t, t + sl * np.log1p(np.maximum(a - t, 0.0) / sl), a)


def tables():
    """(vals, G): each table's points (f32, as the Nitro stores them) and running second integral (64-bit), centred
    (G and F are 0 at input 0: smaller numbers, and ADAA2 ignores a linear term)."""
    x = -R + H * np.arange(N)
    vals = np.empty((NT, N), np.float32)
    for kind, t in enumerate(TABLE_OF):
        if kind != 6:
            vals[t] = curve(kind, x).astype(np.float32)
    c = vals.astype(float)
    F = np.zeros_like(c)
    F[:, 1:] = np.cumsum((c[:, 1:] + c[:, :-1]) * 0.5 * H, axis=1)
    G = np.zeros_like(c)
    G[:, 1:] = np.cumsum(H * (F[:, :-1] + H * (c[:, :-1] / 3.0 + c[:, 1:] / 6.0)), axis=1)
    m = (N - 1) // 2
    G = G - G[:, m:m + 1] - F[:, m:m + 1] * (x - x[m])[None, :]
    return vals, G


def prims(vals, G, t, x):
    """(f, F, G) of table t at x: linear between points; past the ends the held value integrates on. F at a point comes
    from G's differences, as in the Nitro (EB TableShaper's prim)."""
    x = np.asarray(x, float)
    c = np.clip(x, -R, R)
    e = x - c
    u = (c + R) / H
    j = np.minimum(np.floor(u).astype(int), N - 2)
    tt = u - j
    c0 = vals[t][j].astype(float)
    c1 = vals[t][j + 1].astype(float)
    g0 = G[t][j]
    fj = (G[t][j + 1] - g0) / H - H * (c0 / 3.0 + c1 / 6.0)
    f = c0 + tt * (c1 - c0)
    F1 = fj + H * tt * (c0 + 0.5 * tt * (c1 - c0))
    G1 = g0 + H * tt * (fj + H * tt * (c0 / 2.0 + tt * (c1 - c0) / 6.0))
    return f, F1 + e * f, G1 + e * F1 + 0.5 * e * e * f


def table_f(vals, t, x):
    """The table's curve at x (the offset of Bias)."""
    return prims(vals, np.zeros_like(vals, dtype=float), t, x)[0]


def adaa2(vals, G, t, u, prev1=0.0, prev2=0.0):
    """Second-order ADAA of table t over the sequence u (EB TableShaper's shape_adaa2)."""
    u0 = np.asarray(u, float)
    u1 = np.concatenate([[prev1], u0[:-1]])
    u2 = np.concatenate([[prev2, prev1], u0[:-2]])[:len(u0)]
    tol = ADAA_TOL
    P = lambda v: prims(vals, G, t, v)  # noqa: E731

    def mean_f(a, b):
        d = a - b
        big = np.abs(d) >= tol
        return np.where(big, (P(a)[2] - P(b)[2]) / np.where(big, d, 1.0), P(0.5 * (a + b))[1])

    d02 = u0 - u2
    main = 2.0 * (mean_f(u0, u1) - mean_f(u1, u2)) / np.where(np.abs(d02) >= tol, d02, 1.0)
    xb = 0.5 * (u0 + u2)
    dl = xb - u1
    bigl = np.abs(dl) >= tol
    dls = np.where(bigl, dl, 1.0)
    alt = np.where(bigl, 2.0 / dls * (P(xb)[1] + (P(u1)[2] - P(xb)[2]) / dls), P(0.5 * (xb + u1))[0])
    return np.where(np.abs(d02) >= tol, main, alt)


def average3(u):
    u0 = np.asarray(u, float)
    return lfilter([1 / 3, 1 / 3, 1 / 3], [1.0], u0)


# ---- oversampling (common/halfband.py's chains)

def _allpass(x, c):
    # t = (v - y_prev) c + x_prev: y[n] + c y[n-1] = c v[n] + v[n-1]
    return lfilter([c, 1.0], [1.0, c], x)


def _paths(a, b, coefs):
    for i in range(0, len(coefs), 2):
        a = _allpass(a, coefs[i])
        b = _allpass(b, coefs[i + 1])
    return a, b


def up2(x, coefs):
    e, o = _paths(x.copy(), x.copy(), coefs)
    y = np.empty(2 * len(x))
    y[0::2], y[1::2] = e, o
    return y


def down2(y, coefs):
    s0, s1 = _paths(y[1::2].copy(), y[0::2].copy(), coefs)
    return 0.5 * (s0 + s1)


def up(x, k):
    first = True
    while k > 1:
        x = up2(x, COEFS_FIRST if first else COEFS)
        first = False
        k //= 2
    return x


def down(y, k):
    while k > 1:
        y = down2(y, COEFS_FIRST if k == 2 else COEFS)
        k //= 2
    return y


def eq(x, q):
    return lfilter(EQ[q], [1.0], x)


# ---- filters

def onepole_a(hz, sr):
    return 1.0 - math.exp(-2 * math.pi * hz / sr)


def lp(x, a):
    """One-pole low-pass s += a (x - s); a a number or a per-sample array."""
    if np.ndim(a) == 0:
        return lfilter([a], [1.0, a - 1.0], x)
    y = np.empty_like(x)
    s = 0.0
    for n, v in enumerate(x):
        s += a[n] * (v - s)
        y[n] = s
    return y


def smooth(v, n, sr):
    """A constant or per-sample parameter through three one-poles of SMOOTH, starting at its first value."""
    v = np.broadcast_to(np.asarray(v, float), (n,)).astype(float)
    a = 1.0 - math.exp(-1.0 / (SMOOTH * sr))
    s0 = v[0]
    for _ in range(3):
        v = lfilter([a], [1.0, a - 1.0], v - s0) + s0
    return v


def head_bump(sr):
    """Tape's head bump: peaking filter, 75 Hz, +1.5 dB, Q 0.9 (RBJ), as (b, a)."""
    w = 2 * math.pi * 75.0 / sr
    al = math.sin(w) / (2 * 0.9)
    A = math.exp(1.5 * 0.0575646273)
    a0 = 1 + al / A
    return ([(1 + al * A) / a0, -2 * math.cos(w) / a0, (1 - al * A) / a0], [1.0, -2 * math.cos(w) / a0, (1 - al / A) / a0])


def emphasis(kind):
    """Tape and Console: pre-emphasis amount and corner (0.9's)."""
    return {0: (0.6, 3000.0), 5: (0.4, 5000.0)}.get(kind, (0.0, 3000.0))


def safety(v):
    a = np.abs(v)
    e = np.exp(2 * np.minimum((a - KNEE) / (CEIL - KNEE), 10.0))
    return np.where(a <= KNEE, v, np.sign(v) * (KNEE + (CEIL - KNEE) * (e - 1) / (e + 1)))


# ---- the device

DEFAULTS = {"type": 0, "drive": 0.0, "bias": 0.0, "tone": 0.0, "mix": 100.0, "output": 0.0, "autogain": False,
            "quality": 0}
_TABLES = None


def get_tables():
    global _TABLES
    if _TABLES is None:
        _TABLES = tables()
    return _TABLES


def wet_channel(x, sr, kind, q, g, bias_v, drive_db, dry):
    """One engine's wet path for one channel (everything up to the DC blocker), from cleared state."""
    vals, G = get_tables()
    t = TABLE_OF[kind]
    k = QUALITY[q]
    boff = table_f(vals, t, bias_v)
    if kind == 1:
        # Tube: the bias moves with the level (grid current), so the even harmonics grow as it's driven
        att, rel = 1.0 - math.exp(-1.0 / (0.005 * sr)), 1.0 - math.exp(-1.0 / (0.08 * sr))
        lv = np.abs(x * g)
        env = np.empty_like(x)
        e = 0.0
        for n, v in enumerate(lv):
            e += (att if v > e else rel) * (v - e)
            env[n] = e
        bd = 0.06 * np.minimum(env, 5.0)
        d = x * g + bias_v + bd
        boff = table_f(vals, t, bias_v + bd)
    elif kind == 6:
        # Exciter: only the highs (above about 3 kHz) go into the curve
        hp = x - lp(x, onepole_a(3000.0, sr))
        d = g * hp + bias_v
    else:
        d = x * g + bias_v
    if kind == 4:
        d = d + lp(d, onepole_a(150.0, sr))            # Transformer: the lows hit the core twice as hard
    emph, fc = emphasis(kind)
    if emph:
        d = d + emph * (d - lp(d, onepole_a(fc, sr)))    # Tape, Console: the highs saturate first
    s = eq(down(adaa2(vals, G, t, up(d, k)), k), q) - boff
    if emph:
        s = s - emph / (1 + emph) * (s - lp(s, onepole_a(fc / (1 + emph), sr)))
    if kind == 0:
        b, a = head_bump(sr)
        s = lfilter(b, a, s)
        hf_hz = np.minimum(20000.0 * np.exp(-0.0192540644 * drive_db), 0.45 * sr)
        s = lp(s, 1.0 - np.exp(-2 * np.pi * hf_hz / sr))
    if kind == 4:
        s = s - 0.5 * lp(s, onepole_a(150.0, sr))       # undo the low boost: the level stays put
    if kind == 6:
        s = dry + 0.15 * (s - lp(s, onepole_a(3000.0, sr)))
    return s - lp(s, onepole_a(DC_HZ, sr))


def mix_go(mix, sr=48000.0):
    """Mix as the Nitro follows it: leaving 100 % after DRY_HOLD s there waits DRY_WARM samples (this model runs the dry
    path all the time; the Nitro's DRY_HOLD starts when the glide to 100 % has ended)."""
    if np.ndim(mix) == 0:
        return mix
    out, warm, held = np.array(mix, float), DRY_WARM, 0
    if mix[0] >= 100:
        warm, held = 0, DRY_HOLD * sr
    for i, v in enumerate(mix):
        if v >= 100:
            held += 1
            if held > DRY_HOLD * sr:
                warm = 0
            elif 0 < warm < DRY_WARM:
                warm += 1
        else:
            held = 0
            if warm < DRY_WARM:
                warm += 1
                out[i] = 100.0
    return out


def dry_channel(x, q):
    k = QUALITY[q]
    return eq(down(average3(up(x, k)), k), q)


def process(x, sr=48000.0, **params):
    """Run the device over stereo x (n x 2). drive, bias, tone, mix and output may be per-sample arrays.
    Returns (out, wet, dry)."""
    p = {**DEFAULTS, **params}
    n = len(x)
    x = np.where(np.isfinite(x) & (np.abs(x) < 1e6), x, 0.0)
    drive_db = smooth(np.clip(p["drive"], -36.0, 36.0), n, sr)
    bias_v = 0.5 * smooth(np.clip(p["bias"], -1.0, 1.0), n, sr)
    tone = smooth(np.clip(p["tone"], -6.0, 6.0), n, sr)
    m = 0.01 * smooth(mix_go(np.clip(p["mix"], 0.0, 100.0), sr), n, sr)
    out_lin = dbgain(smooth(np.clip(p["output"], -24.0, 6.0), n, sr))
    g = dbgain(drive_db)
    kind, q = p["type"], p["quality"]
    wet = np.empty_like(x)
    dry = np.empty_like(x)
    lo, hi = dbgain(-tone * 0.5), dbgain(tone * 0.5)
    for ch in range(2):
        dry[:, ch] = dry_channel(x[:, ch], q)
        s = wet_channel(x[:, ch], sr, kind, q, g, bias_v, drive_db, dry[:, ch])
        l1 = lp(s, onepole_a(TONE_HZ, sr))
        wet[:, ch] = l1 * lo + (s - l1) * hi
    if p["autogain"]:
        a = 1.0 - math.exp(-1.0 / (AG_TIME * sr))
        pin = lp(0.5 * (x ** 2).sum(axis=1), a)
        pout = lp(0.5 * (wet ** 2).sum(axis=1), a)
        top = AG_TOP / np.minimum(g, 1.0)   # the cap grows by however far Drive is below 0 dB
        wet = wet * np.minimum(top, np.sqrt(pin / np.maximum(pout, 1e-12)))[:, None]
    wet = safety(wet)
    out = ((1 - m)[:, None] * dry + m[:, None] * wet) * out_lin[:, None]
    return out, wet, dry


def group_delay(q, sr=48000.0, f=100.0):
    """Low-frequency group delay (base-rate samples) of Quality q's dry path (= the wet path on a straight line)."""
    n = 1 << 14
    imp = np.zeros(n)
    imp[0] = 1.0
    h = dry_channel(imp, q)
    w = 2 * math.pi * f / sr
    H_ = lambda ww: np.sum(h * np.exp(-1j * ww * np.arange(n)))  # noqa: E731
    dw = 1e-4
    return -(np.angle(H_(w + dw)) - np.angle(H_(w - dw))) / (2 * dw)
