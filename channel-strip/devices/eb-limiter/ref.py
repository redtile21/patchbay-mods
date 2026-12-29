"""Python model of EB Limiter 1.0 (limiter.nitro mirrors it sample for sample; test_dsp.py checks it).

What changed from 0.9.x, and why:
- **Fixed latency, reported to Bitwig.** The audio is always delayed by LATENCY = 320 samples (6.67 ms at 48 kHz,
  7.26 ms at 44.1 kHz) and the device declares that delay with a latency marker. Lookahead no longer changes the
  latency: it only sets how early the gain starts to move, up to 5 ms or LATENCY - TP_DELAY + 1 samples, whichever is
  less (3.3 ms at 96 kHz, 1.6 ms at 192 kHz). A marker in unit "samples at 44.1 kHz" (`placeholder_delay_unit` 1) was
  tried first: Bitwig compensated its raw number (294 at 48 kHz, 26 samples short; null test, macOS 6.1.10,
  2026-12-16), so the unit doesn't scale the reported latency.
- **The gain reaches each peak's target in time.** 0.9.x attacked with a one-pole that covered 95 % of the way within
  the lookahead and left the rest to a hard clamp (audible clipping). Now, as EB Enhance's limiter: the needed gain is
  min-held over the lookahead window, released with a one-pole, then box-averaged over the same window, so the gain
  ramps down linearly and is at or below the target when the peak leaves the delay. The clamp stays as a safety net.
- **O(1) per sample.** The window minimum is a monotonic queue and the box average a running sum (f64), instead of a
  loop over the whole window for every sample (old audit item 14). Both are rebuilt from history when Lookahead moves.
- **True peak from real samples.** 0.9.x extrapolated the next sample (2c - m1). The detector now runs an 8x
  windowed-sinc interpolator (16 taps a phase) over the input; it is TP_DELAY samples late, which the gain path's
  delay takes off the lookahead budget. Each sample's need covers the inter-sample peaks on both sides of it.
- **Stereo Link works per channel** (1.0.4). Each channel has its own need, envelope and gain; Link moves the level a
  channel answers to from its own peak (0 %) to the louder channel's (100 %), so it is never below its own peak and the
  ceiling holds at every setting. Before, it answered to a mix of the louder channel and the average with one gain: a
  hard-left sound at +6 dB passed a -1 dB ceiling by 2.4 dB at 50 % and 5.9 dB at 0 %, and was clipped there. 100 %
  is unchanged.
- **Smoothed Input Gain and Ceiling** (three 7 ms one-poles on the dB value; field notes: stepped automation into a
  nonlinearity zips). Coefficients are computed only when a control or the sample rate changes.
"""
from __future__ import annotations

import math
from collections import deque

import numpy as np

LATENCY = 320                # declared latency in samples, at every sample rate
BUF = 4096                   # ring size: the latency fits up to 384 kHz (2560 samples)
TAPS = 16                    # interpolator taps per phase. 12 with a window of 7 read 20 kHz up to 2.3 dB low: noisy snares and
                             # Punchy's and Loud's clipping passed the ceiling (audit L6). More taps than 16 don't help: a
                             # BS.1770 meter's own filter is short, and the detector then agrees with it less near Nyquist
TP_BETA = 3.5                # its Kaiser window: within 0.15 dB up to 20 kHz at 48 kHz
TP_DELAY = TAPS // 2         # the detector looks at input sample t - TP_DELAY
TP_OVER = 8                  # interpolated points per sample interval (8x: a 4x grid misses peaks by up to 0.26 dB at 15 kHz)
SMOOTH_MS = 7.0
METER_TAU = 0.104            # s, the meters' decay: 0.9998 a sample at 48 kHz, now the same time at every rate (EB Clipper's)
TP_MARGIN_DB = 0.2           # threshold below the ceiling when True Peak is on: a BS.1770 meter then reads at most the ceiling
                             # (test_dsp.py `truepeak`, `bright`; 0.1 left white noise up to 0.04 dB over)


def latency_samples(sr):
    """What the marker declares: the same number of samples at every rate."""
    return LATENCY


def tp_coefs():
    """TP_OVER - 1 phases (1/8 .. 7/8 of the way from sample t-TP_DELAY to the next) of a Kaiser windowed-sinc
    interpolator over x[t-TAPS+1 .. t]. Row p, column k multiplies x[t - k]. Each phase is normalised to unity at DC."""
    beta = TP_BETA
    rows = []
    for p in range(1, TP_OVER):
        f = p / float(TP_OVER)
        row = []
        for k in range(TAPS):
            # x[t-k] sits at offset -(k) from t; the point we want is at -(TP_DELAY) + f
            d = (TP_DELAY - f) - k          # distance from the wanted point to tap k, in samples
            w_pos = (d + TAPS / 2.0) / TAPS  # 0..1 across the window
            w = np.i0(beta * math.sqrt(max(0.0, 1.0 - (2.0 * w_pos - 1.0) ** 2))) / np.i0(beta)
            row.append(np.sinc(d) * w)
        row = np.array(row)
        rows.append(row / row.sum())
    return np.array(rows)


TP = tp_coefs()


def dbgain(v):
    return math.exp(v * 0.11512925464970229)


def bound(v, lo, hi):
    return max(lo, min(hi, v))


def th(v):
    e = math.exp(2.0 * bound(v, -10.0, 10.0))
    return (e - 1.0) / (e + 1.0)


def sclip(v, k, lim):
    m = abs(v)
    if m <= k:
        return v
    return math.copysign(k + (lim - k) * th((m - k) / (lim - k)), v)


class Gain:
    """One channel's gain: needs -> window minimum -> release -> box average."""

    def __init__(self):
        self.gt = np.ones(BUF)        # needed gain per detector sample
        self.eb = np.ones(BUF)        # released envelope, input to the box average
        self.gd = np.ones(BUF)        # box-averaged gain, delayed before it is applied
        self.dq = deque()             # (ring position, value), values increasing from front to back
        self.sum = 0.0
        self.n = -1
        self.fast = 1.0
        self.slow = 1.0

    def rebuild(self, wp, n):
        self.dq.clear()
        self.sum = 0.0
        for back in range(n - 1, -1, -1):
            pos = (wp - back) % BUF
            v = self.gt[pos]
            while self.dq and self.dq[-1][1] >= v:
                self.dq.pop()
            self.dq.append((pos, v))
            self.sum += self.eb[pos]
        self.n = n

    def tick(self, wp, need, n, rel_ms, auto_release, sr):
        self.gt[wp] = need
        if n != self.n:
            # Lookahead moved (or the first sample): rebuild the queue and the sum over the last n samples. The new
            # sample's envelope isn't known yet; count the previous one in its place and fix it below.
            self.eb[wp] = self.eb[(wp - 1) % BUF]
            self.rebuild(wp, n)
        else:
            while self.dq and self.dq[-1][1] >= need:
                self.dq.pop()
            self.dq.append((wp, need))
            self.sum -= self.eb[(wp - n) % BUF]
            self.eb[wp] = self.eb[(wp - 1) % BUF]
            self.sum += self.eb[wp]
        while (wp - self.dq[0][0]) % BUF >= n:
            self.dq.popleft()
        gmin = self.dq[0][1]
        if auto_release:
            rf = math.exp(-1.0 / (0.25 * rel_ms * 0.001 * sr))
            self.fast = min(gmin, rf * self.fast + (1.0 - rf) * gmin)
            sa = math.exp(-1.0 / (0.05 * sr))
            sr2 = math.exp(-1.0 / (3.0 * rel_ms * 0.001 * sr))
            k = sa if gmin < self.slow else sr2
            self.slow = k * self.slow + (1.0 - k) * gmin
            env = min(self.fast, self.slow)
        else:
            rel = math.exp(-1.0 / (rel_ms * 0.001 * sr))
            self.fast = min(gmin, rel * self.fast + (1.0 - rel) * gmin)
            self.slow = self.fast
            env = self.fast
        self.sum += env - self.eb[wp]
        self.eb[wp] = env
        self.gd[wp] = self.sum / n


class Limiter:
    def __init__(self, sr):
        self.sr = sr
        self.first = True
        self.wp = 0
        self.dl = np.zeros((BUF, 2))
        self.ch = [Gain(), Gain()]    # one gain per channel; they are the same at Stereo Link 100 %
        self.hist = np.zeros((TAPS, 2))   # last TAPS input samples, newest first
        self.prev_iv = np.zeros(2)     # peak of the interval before the current detector sample
        self.sm_in = [0.0] * 3
        self.sm_ce = [0.0] * 3
        self.clamped = 0              # samples where the safety clamp changed the output (test metric)
        self.pre_clamp_peak = 0.0

    def tick(self, x, p):
        """x: stereo sample; p: dict input_gain, ceiling, release, lookahead, stereo_link, mode, auto_release,
        true_peak. Returns the stereo output sample."""
        sr = self.sr
        ksm = 1.0 - math.exp(-1.0 / (SMOOTH_MS * 0.001 * sr))
        tin = bound(p["input_gain"], -24.0, 24.0)
        tce = bound(p["ceiling"], -12.0, 0.0)
        if self.first:
            self.first = False
            self.sm_in = [tin] * 3
            self.sm_ce = [tce] * 3
        for s, t in ((self.sm_in, tin), (self.sm_ce, tce)):
            s[0] += ksm * (t - s[0])
            s[1] += ksm * (s[0] - s[1])
            s[2] += ksm * (s[1] - s[2])
        ceil_lin = dbgain(self.sm_ce[2])
        v = np.array(x, float) * dbgain(self.sm_in[2])
        if not (abs(v[0]) < 1e6 and abs(v[1]) < 1e6):
            v = np.zeros(2)
        if p["mode"] == 1:
            v = np.array([sclip(v[0], 0.7 * ceil_lin, 1.6 * ceil_lin), sclip(v[1], 0.7 * ceil_lin, 1.6 * ceil_lin)])
        elif p["mode"] == 2:
            v = np.array([sclip(v[0], 0.45 * ceil_lin, 1.25 * ceil_lin), sclip(v[1], 0.45 * ceil_lin, 1.25 * ceil_lin)])

        # Detector, TP_DELAY samples late: sample peak of x[t-TP_DELAY], or with True Peak the larger of it and the
        # interpolated points in the intervals on either side.
        self.hist = np.roll(self.hist, 1, axis=0)
        self.hist[0] = v
        c = np.abs(self.hist[TP_DELAY])
        a, b = c[0], c[1]
        if p["true_peak"]:
            pts = np.abs(TP @ self.hist)          # 7 phases x 2 channels, the interval after the detector sample
            iv = pts.max(axis=0)
            a = max(a, iv[0], self.prev_iv[0])
            b = max(b, iv[1], self.prev_iv[1])
            self.prev_iv = iv
        lk = bound(p["stereo_link"], 0.0, 100.0) * 0.01
        top = max(a, b)
        thr = ceil_lin * (dbgain(-TP_MARGIN_DB) if p["true_peak"] else 1.0)

        lat = min(latency_samples(sr), BUF - 1)
        n = int(max(1.0, min(math.floor(bound(p["lookahead"], 0.0, 5.0) * 0.001 * sr), lat - TP_DELAY + 1)))
        self.wp = (self.wp + 1) % BUF
        self.dl[self.wp] = v
        rel_ms = bound(p["release"], 1.0, 1000.0) * (0.5 if p["mode"] == 2 else 1.0)
        for own, g in zip((a, b), self.ch):
            level = lk * top + (1.0 - lk) * own          # never below the channel's own peak
            g.tick(self.wp, thr / level if level > thr else 1.0, n, rel_ms, p["auto_release"], sr)

        # Sample t - TP_DELAY leaves the audio delay at t - TP_DELAY + lat; the box average is at or below its need
        # from t to t + n - 1, so the gain is read (lat - TP_DELAY - (n - 1)) samples late.
        gdel = lat - TP_DELAY - (n - 1)
        gain = np.array([g.gd[(self.wp - gdel) % BUF] for g in self.ch])
        y = self.dl[(self.wp - lat) % BUF] * gain
        self.pre_clamp_peak = max(self.pre_clamp_peak, float(np.abs(y).max()))
        yc = np.clip(y, -ceil_lin, ceil_lin)
        if np.any(np.abs(yc - y) > 1e-9):
            self.clamped += 1
        self.gain = float(gain.min())       # the most reduction: what the meters and the history show
        self.gains = gain
        return yc


def run(x, sr, **params):
    """Process a stereo array; params may be constants or per-sample arrays."""
    base = dict(input_gain=0.0, ceiling=-1.0, release=100.0, lookahead=2.0, stereo_link=100.0, mode=0,
                auto_release=False, true_peak=True)
    base.update(params)
    lim = Limiter(sr)
    out = np.zeros_like(x)
    gains = np.zeros(len(x))
    arr = {k: v for k, v in base.items() if np.ndim(v) > 0}
    p = dict(base)
    for i in range(len(x)):
        for k, v in arr.items():
            p[k] = v[i]
        out[i] = lim.tick(x[i], p)
        gains[i] = lim.gain
    return out, gains, lim
