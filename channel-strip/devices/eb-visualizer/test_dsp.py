"""Runs the Visualizer's own Nitro units, wired as the device wires them, as C (nitro2c.py from EB TableShaper). Only
Bitwig's STFFT library is replaced: the same framing, sqrt-Hann window and 1/N scaling, with a plain FFT.
Run: uv run --with numpy python test_dsp.py   (ends TESTS_OK)"""
import ctypes, math, re, subprocess, sys, tempfile
from pathlib import Path
import numpy as np

HERE = Path(__file__).resolve().parent
TOOL = Path.home() / "dev/Patchbay-devices/EB TableShaper/design/nitro_c"
sys.path.insert(0, str(TOOL))
import nitro2c  # noqa: E402

GROUPS, COLS, TRAILS, SR = 6, 10, 6, 48000
FFT_C = r"""
#include <math.h>
#include <string.h>
typedef struct { float ring[8192]; float out[8192]; int at, n; } St;
static St an_l, an_r;
static void st_init(St *s) { memset(s, 0, sizeof *s); }
static int st_push(St *s, float x) { s->ring[s->at] = x; s->at = (s->at + 1) % 8192; return ++s->n >= 8192 && s->n % 2048 == 0; }
static float *st_pull(St *s) {
    static double re[8192], im[8192];
    for (int i = 0; i < 8192; i++) {
        int j = 0; for (int b = 0; b < 13; b++) j |= ((i >> b) & 1) << (12 - b);
        re[j] = s->ring[(s->at + i) % 8192] * sin(M_PI * i / 8192.0) / 8192.0; im[j] = 0; }
    for (int h = 1; h < 8192; h *= 2) for (int k = 0; k < h; k++) {
        double c = cos(M_PI * k / h), d = -sin(M_PI * k / h);
        for (int i = k; i < 8192; i += 2 * h) { int j = i + h;
            double a = re[j] * c - im[j] * d, b = re[j] * d + im[j] * c;
            re[j] = re[i] - a; im[j] = im[i] - b; re[i] += a; im[i] += b; } }
    for (int k = 0; k < 4096; k++) { s->out[2 * k] = re[k]; s->out[2 * k + 1] = im[k]; }
    return s->out; }
"""


def c_unit(name, prefix, src=None):
    src = src or (HERE / f"{name}.nitro").read_text()
    src = re.sub(r"^import .*$", "", src, flags=re.M).replace("const i32 HALF = 4096;", "").replace("HALF", "4096")
    src = re.sub(r"^\s*STFFT!.*$", "", src, flags=re.M)
    src = re.sub(r"f32\[8192\]& (\w+) = (\w+)\.pull_input_fft\(\);", r"float *\1 = st_pull(&\2);", src)
    src = re.sub(r"(\w+)\.push_input_sample\(", r"st_push(&\1, ", src)
    src = re.sub(r"(\w+)\.initialize\(WindowType\.HANNING\);", r"st_init(&\1);", src)
    src = re.sub(r"^(\s*)out = x;", r"\1out = <x[0], x[1]>;", src, flags=re.M)
    out = nitro2c.translate(src, prefix)
    return FFT_C + out if name == "spectro" else out


def build():
    tmp = Path(tempfile.mkdtemp())
    units = [("levels", "L"), ("wave", "W"), ("field", "F"), ("spectro", "S"), ("gonio", "G")]
    units += [(f"sono_head{i}" if i < GROUPS else "sono", f"N{i}") for i in range(GROUPS * COLS)]
    units += [("trail" if i else "trail_head", f"T{i}") for i in range(TRAILS)]
    for n, p in units:
        (tmp / f"{p}.c").write_text(c_unit(n, p))
    ext = "".join(f"extern float {p}_sr, {p}_in[2]; extern int {'S_spectrum, S_spectrogram' if p == 'S' else p + '_show'};"
                  f" void {p}_process(void);\n" for _, p in units[:5])
    chain = "extern float L_out[2], L_display[4], W_low[2], W_mid[2], W_high[2], F_display[4], F_display2[4], S_feed[4], S_glow[4], S_glow2[4], G_feed[4], G_display[4];\n"
    run = grab = ""
    for p, n, heads, source in (("N", GROUPS * COLS, GROUPS, "S"), ("T", TRAILS, 1, "G")):
        for i in range(n):
            ins = ("feed",) if i < heads else ("prev_low", "prev_mid", "prev_high")
            chain += "extern float " + ", ".join(f"{p}{i}_{x}[4]" for x in (*ins, "low", "mid", "high")) + f"; void {p}{i}_process(void);\n"
            for x in ins:
                run += f"for (int k = 0; k < 4; k++) {p}{i}_{x}[k] = {source + '_feed' if i < heads else p + str(i - heads) + '_' + x[5:]}[k];\n"
            run += f"{p}{i}_process();\n"
            grab += "".join(f"for (int k = 0; k < 4; k++) {p.lower()}[{12 * i + 4 * j} + k] = {p}{i}_{x}[k];\n" for j, x in enumerate(("low", "mid", "high")))
    sets = "".join(f"{p}_sr = sr; {p}_in[0] = l[i]; {p}_in[1] = r[i];" for _, p in units[:5])
    main = ext + chain + f"""
void run(int n, const float *l, const float *r, float sr, int on, float *o, float *n_, float *t) {{
    float *nn = n_; 
    for (int i = 0; i < n; i++) {{
        {sets}
        L_show = W_show = F_show = G_show = S_spectrum = S_spectrogram = on;
        L_process(); W_process(); F_process(); S_process(); G_process();
        {run}
        float *q = o + 32 * i;
        for (int k = 0; k < 4; k++) {{ q[k] = L_display[k]; q[4 + k] = F_display[k]; q[8 + k] = F_display2[k]; q[12 + k] = S_feed[k];
            q[16 + k] = S_glow[k]; q[20 + k] = S_glow2[k]; q[24 + k] = G_display[k]; }}
        q[28] = W_low[0]; q[29] = W_mid[0]; q[30] = W_high[0]; q[31] = L_out[0];
    }}
    {{ float *n = nn; {grab} }}
}}
"""
    (tmp / "main.c").write_text(main)
    subprocess.run(["clang", "-O2", "-shared", "-fPIC", "-w", "-o", str(tmp / "v.dylib"), *map(str, tmp.glob("*.c"))], check=True)
    return tmp / "v.dylib"


LIB = build()
FP = np.ctypeslib.ndpointer(np.float32, flags="C")
count = 0


def run(x, sr=SR, on=1):
    """A fresh copy of every unit each time."""
    global count
    count += 1
    path = LIB.with_name(f"v{count}.dylib")
    path.write_bytes(LIB.read_bytes())
    lib = ctypes.CDLL(str(path))
    lib.run.argtypes = [ctypes.c_int, FP, FP, ctypes.c_float, ctypes.c_int, FP, FP, FP]
    o, n, t = np.zeros((len(x), 32), np.float32), np.zeros(12 * GROUPS * COLS, np.float32), np.zeros(12 * TRAILS, np.float32)
    lib.run(len(x), x[:, 0].astype(np.float32).copy(), x[:, 1].astype(np.float32).copy(), sr, on, o, n, t)
    return o, n, t


def words(v):
    return np.maximum(np.abs(v).astype(np.int64) - 1, 0)


def picture(n):
    """Band (low first) x age (newest first), 0..7. Tile i is band group i % GROUPS, column i // GROUPS."""
    w = words(n).reshape(COLS, GROUPS * 12)
    return np.concatenate([np.stack([w[c] >> (3 * a) & 7 for a in range(8)], 1) for c in range(COLS)], 1)


def trail(t):
    pts = []
    for a, b in words(t).reshape(-1, 2):
        pts += [a & 65535, (a >> 16) | (b & 255) << 8, b >> 8]
    return np.array([((p & 255) - 128, (p >> 8) - 128) for p in pts]) / 127


def glow(q):
    w = [int(round(v * 2 ** 24)) for v in q]
    return np.array([(v >> (5 * d)) & 31 for v in w for d in range(4)]), sum((w[i] >> 20) << (4 * i) for i in range(4))


def bands(q):
    out = []
    for i, v in enumerate(q):
        c = int(round(v * 2 ** 24)) & 0x3FFFF
        out.append(((c >> 12) / 63 * 60 - 60, (c >> 6 & 63) / 63 * 2 - 1, (c & 63) / 63))
    return out


FAILS = []


def check(name, ok, detail=""):
    print(f"  {'pass' if ok else 'FAIL'}  {name}  {detail}")
    if not ok:
        FAILS.append(name)


def sine(f, amp, s, sr=SR):
    return amp * np.sin(2 * np.pi * f * np.arange(int(s * sr)) / sr)


def band(f, wide=5 / 3):
    """The spectrogram band (or, 3.75 semitones wide, the spectrum's colour band) of a frequency."""
    return int((69 + 12 * math.log2(f / 440) - 15) / wide)


st = lambda a, b=None: np.stack([a, a if b is None else b], 1)

# levels: EBU Tech 3341 tone (1 kHz stereo at -23 dBFS reads -23 LUFS), peak, hold
o, n, t = run(st(sine(1000, 10 ** (-23 / 20), 1)))
check("1 kHz at -23 dBFS", abs(o[-1, 2] + 23) < 0.1 and abs(o[-1, 3] + 23) < 0.05, f"{o[-1, 2]:.2f} LUFS, hold {o[-1, 3]:.2f} dB")
check("audio passes untouched", np.array_equal(o[:, 31], sine(1000, 10 ** (-23 / 20), 1).astype(np.float32)))

# spectrogram: every tone in its band at every rate, and the strongest tone's note
for sr in (44100, 48000, 96000):
    worst, cents = 0, 0
    for f in (55, 110, 440, 1000, 3000):
        o, n, t = run(st(sine(f, .5, .5, sr)), sr)
        img = picture(n)
        worst = max(worst, abs(int(img[:, 1].argmax()) - band(f)))
        g, note = glow(o[-1, 16:24])
        worst = max(worst, abs(int(g.argmax()) - band(f, 3.75)))
        cents = max(cents, abs(note - (6900 + 1200 * math.log2(f / 440))))
    check(f"tones at {sr} Hz", worst <= 1 and cents < (25 if sr < 96000 else 40), f"worst band error {worst}, note error {cents:.0f} cents")
o, n, t = run(st(sine(1000, .5, .5), -sine(1000, .5, .5)))
check("out-of-phase sides don't cancel", picture(n)[band(1000), 1] >= 6)

# history: a tone that moved up every 0.5 s lands in the right columns through the whole chain
f5 = [100, 300, 1000, 3000, 9000, 200]
x = np.concatenate([sine(f, .5, .5) for f in f5])
o, n, t = run(st(x))
img = picture(n)
flips = np.flatnonzero(np.abs(o[:, 12]) == 1)
check("a column every 50 ms", abs(np.diff(flips).mean() / SR - .05) < 1e-4, f"{len(flips)} columns")
good = 0
for a in range(60):
    at = (flips[-1 - a] - 2200 - 4096) / SR
    k = int(at / .5)
    if at > 0 and .16 < at - .5 * k < .34:
        good += 1 if abs(int(img[:, a].argmax()) - band(f5[k])) <= 1 else -100
check(f"columns stay in order through {COLS} tiles", good > 12, f"{good} columns checked")
peaks = img[:, 4]
check("a tone is a thin line", (peaks >= 5).sum() <= 5, f"{(peaks >= 5).sum()} bands wide near its top at 200 Hz")
o2, n2, _ = run(st(x), on=0)
check("switched off: all dark", not picture(n2).any() and not o2[:, :28][:, [0, 1, 12, 13, 14, 15]].any())

# goniometer
rng = np.random.default_rng(1)
m = rng.normal(0, .1, SR)
for name, l, r, test in (("mono is upright", m, m, lambda p: abs(p[:, 0]).max() < .02 and np.ptp(p[:, 1]) > .5),
                         ("inverted is flat", m, -m, lambda p: abs(p[:, 1]).max() < .02 and np.ptp(p[:, 0]) > .5),
                         ("left leans left", m, 0 * m, lambda p: np.corrcoef(p.T)[0, 1] < -.99)):
    o, n, t = run(st(l, r))
    p = trail(t)
    check(name, test(p) and len(p) == 18 * TRAILS and abs(p).sum(1).max() <= 1.02, f"correlation {o[-1, 24]:+.2f}")
q = np.arange(SR) / SR
o, n, t = run(st(np.sin(2 * np.pi * 2000 * q) * .01, np.cos(2 * np.pi * 2000 * q) * .01))
p = trail(t)
check("a quiet steady tone fills the scope", len(set(map(tuple, p.round(2)))) > 12 and np.hypot(*p.T).max() > .6, f"{len(set(map(tuple, p.round(2))))} places")

# bands: level, pan, width
centres = 50 * 10 ** (np.arange(8) / 3)
for f, i in ((50, 0), (1077.2, 4), (10772, 7)):
    o, _, _ = run(st(sine(f, .5, 1.2), .0 * sine(f, .5, 1.2)))
    b = bands(o[-1, 4:12])[i]
    check(f"band view at {f:.0f} Hz, left only", abs(b[0] + 9) < 1 and b[1] < -.95, f"{b[0]:.1f} dB, pan {b[1]:+.2f}")
o, _, _ = run(st(sine(500, .5, 1.2), -sine(500, .5, 1.2)))
check("out of phase reads as width 1", bands(o[-1, 4:12])[3][2] > .98)
resp = []
for f in np.geomspace(50, 10772, 22):
    o, _, _ = run(st(sine(f, .5, .8)))
    resp.append(max(b[0] for b in bands(o[-1, 4:12])))
check("the bands cover the range evenly", min(resp) > max(resp) - 4, f"dip {max(resp) - min(resp):.1f} dB")

# waveform split
for f, i in ((60, 0), (700, 1), (8000, 2)):
    o, _, _ = run(st(sine(f, .5, .4)))
    a = abs(o[SR // 5:, 28:31]).max(0)
    check(f"{f} Hz shows as {('low', 'mid', 'high')[i]}", a.argmax() == i and a[i] > .42, a.round(2))

# a NaN must not stick
x = st(sine(1000, .5, .6)); x[5000] = np.nan
o, n, t = run(x)
check("recovers from NaN", np.isfinite(o[6000:]).all() and np.isfinite(n).all() and abs(o[-1, 2] + 6) < .2)

# common/glow.py: the units' spectrum colours, and the variant that rests in silence (EB EQ)
sys.path.insert(0, str(HERE.parent / "common"))
import glow as glow_mod  # noqa: E402


def colours(rests, x):
    """The 32 levels (0..31) over time, and how many analyses ran."""
    tmp = Path(tempfile.mkdtemp())
    (tmp / "g.c").write_text("#include <stdbool.h>\n" + c_unit("spectro", "S", glow_mod.source(rests)).replace("static float *st_pull(St *s) {", "int pulls; static float *st_pull(St *s) { pulls++;") + """
void run(int n, const float *x, float *o) { S_sr = 48000; for (int i = 0; i < n; i++, o += 8) { S_in[0] = S_in[1] = x[i]; S_process();
    for (int k = 0; k < 4; k++) { o[k] = S_glow[k]; o[4 + k] = S_glow2[k]; } } }""")
    subprocess.run(["clang", "-O2", "-shared", "-fPIC", "-w", "-o", str(tmp / "g.dylib"), str(tmp / "g.c")], check=True)
    lib = ctypes.CDLL(str(tmp / "g.dylib"))
    x, o = np.asarray(x, np.float32), np.zeros((len(x), 8), np.float32)
    lib.run(len(x), x.ctypes.data_as(ctypes.c_void_p), o.ctypes.data_as(ctypes.c_void_p))
    v = np.floor(o.astype(float) * 16777216 + .5).astype(int)
    return np.stack([(v[:, b // 4] >> (5 * (b % 4))) & 31 for b in range(32)], 1), ctypes.c_int.in_dll(lib, "pulls").value


loud = np.random.default_rng(2).standard_normal(SR) * .1 + sine(300, .3, 1)
x = np.concatenate([loud, np.zeros(9 * SR), loud, loud])
(a, na), (b, nb) = colours(False, x), colours(True, x)
check("resting colours: the same until they rest", np.array_equal(a[:5 * SR], b[:5 * SR]))
check("resting colours: dark by then, and no analysis", not b[5 * SR - 1:10 * SR].any() and nb < na * .65, f"{nb} analyses instead of {na}")
back = [np.argmax(v[10 * SR:].any(1)) for v in (a, b)]
check("resting colours: back as fast", back[1] < back[0] + 2100, f"{back[1] / 48:.0f} ms, always on {back[0] / 48:.0f} ms")
check("resting colours: the same picture after", abs(a[11 * SR:].mean(0) - b[11 * SR:].mean(0)).max() < 1, f"{abs(a[11 * SR:].mean(0) - b[11 * SR:].mean(0)).max():.2f} of 31 steps")

# the units' version without the Visualizer's own parts, and the two transforms apart
tmp = Path(tempfile.mkdtemp())
(tmp / "p.c").write_text("#include <stdbool.h>\n" + c_unit("spectro", "S").replace("static float *st_pull(St *s) {", "int pulls; static float *st_pull(St *s) { pulls++;") + """
int run(int n, const float *x, float *o) { int most = 0; S_sr = 48000; S_spectrum = S_spectrogram = 1;
    for (int i = 0; i < n; i++, o += 8) { int was = pulls; S_in[0] = S_in[1] = x[i]; S_process(); if (pulls - was > most) most = pulls - was;
    for (int k = 0; k < 4; k++) { o[k] = S_glow[k]; o[4 + k] = S_glow2[k]; } } return most; }""")
subprocess.run(["clang", "-O2", "-shared", "-fPIC", "-w", "-o", str(tmp / "p.dylib"), str(tmp / "p.c")], check=True)
lib = ctypes.CDLL(str(tmp / "p.dylib"))
s, o = loud.astype(np.float32), np.zeros((SR, 8), np.float32)
most = lib.run(SR, s.ctypes.data_as(ctypes.c_void_p), o.ctypes.data_as(ctypes.c_void_p))
v = np.floor(o.astype(float) * 16777216 + .5).astype(int)
full = np.stack([(v[:, b // 4] >> (5 * (b % 4))) & 31 for b in range(32)], 1)
check("one transform at a time", most == 1, f"at most {most} in a sample")
check("the units' colours are the Visualizer's", np.array_equal(full, a[:SR]) and full.any())
o, n, t = run(st(0 * sine(2000, .5, 1), sine(2000, .5, 1)))
g, note = glow(o[-1, 16:24])
check("a tone only on the right shows at its level", abs(int(g.argmax()) - band(2000, 3.75)) <= 1 and g.max() == 31 and note > 0, f"level {g.max()}, note {note}")

# common/spectrum_feed.py: what Bitwig's spectrum draws (EB EQ's test_dsp.py checks its levels), with this device's switch
import nitro_c  # noqa: E402
import spectrum_feed  # noqa: E402
plain, fed = nitro_c.Unit(spectrum_feed.source(output=False)), nitro_c.Unit(spectrum_feed.source(output=False, show=True))
x = st(np.concatenate([loud, 4 * loud, .01 * loud]))
want = plain.run(x)[0]
check("spectrum's signal: on, as the other units'", np.array_equal(fed.run(x, show=1)[0], want) and np.abs(want).max() > .1)
half = np.arange(len(x)) < len(x) // 2
y = fed.run(x, show=np.where(half, 1, 0))[0]
check("spectrum's signal: nothing once switched off", np.abs(y[len(x) // 2 + SR // 2:]).max() < 1e-6)
y = fed.run(np.concatenate([x, x]), show=np.concatenate([0 * half, 0 * half + 1]))[0]
check("spectrum's signal: right when switched on again", np.abs(y[len(x) + SR // 2:] - want[SR // 2:]).max() < 1e-3)
y = fed.run(st(sine(8000, 4, 1)), show=1)[0][SR // 2:]
check("spectrum: an 8 kHz tone at +12 dBFS stays in the window", abs(20 * math.log10(np.abs(y).max()) - spectrum_feed.TOP) < 1, f"{20 * math.log10(np.abs(y).max()):.1f} dB, top {spectrum_feed.RANGE[1]:g}")
print("TESTS_OK" if not FAILS else f"TESTS_FAILED {FAILS}")
