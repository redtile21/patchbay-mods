"""Write eq.nitro (EB EQ 1.0) from ref.py's formulas: `python3 gen.py`.

Ten sections in ref.ORDER, each a trapezoidal SVF (ref.SVF) whose coefficients glide to targets that are recomputed
only when their controls change. A section that changes nothing (0 dB, filter off) rests; one whose glide has stopped
skips the glide. A resting one first runs unheard for WARM samples, from cleared state, before its gain moves. The frequency ports arrive as ln(Hz) (the knobs' LOG domain, spec log_params).
The display codes are 0.9's (panel.sksl), now written every DISPLAY_EVERY samples instead of every sample.
"""
from pathlib import Path
import ref

HERE = Path(__file__).resolve().parent
MAGIC = 715531
DISPLAY_EVERY = 32
HOLD = 2.0                # s a section must change nothing before it rests (gains modulated in rhythm keep their timing)
WARM = 256                # samples a section runs before its gain glides away from 0 dB again
SECTIONS = ref.ORDER
CO = ("g", "k", "m0", "m1", "m2")


def fx(v):
    s = f"{v:.12f}".rstrip("0")
    return s + "0" if s.endswith(".") else s


L = []


def w(s=""):
    L.append(s)


def setv(n, ind, g, k, m0, m1, m2):
    for c, e in zip(CO, (g, k, m0, m1, m2)):
        w(f"{ind}t_{n}_{c} = {e};")


def ident(n, ind):
    setv(n, ind, "0.1", "1.0", "1.0", "0.0", "0.0")


def eq_design(n, ind, kind, gain, freq_hz, q):
    """ref.design(): kind is 'bell', 'low' or 'high' (Python-side choice)."""
    w(f"{ind}f32 t = tn(3.141592653589793 * fmin(fmax({freq_hz}, 20.0), 20000.0) / sr);")
    w(f"{ind}f32 A = exp({gain} * 0.0575646273);")
    w(f"{ind}f32 kq = 1.0 / fmax({q}, 0.1);")
    if kind == "bell":
        setv(n, ind, "t", "kq / A", "1.0", "kq / A * (A * A - 1.0)", "0.0")
    elif kind == "low":
        setv(n, ind, "t / sqrt(A)", "kq", "1.0", "kq * (A - 1.0)", "A * A - 1.0")
    else:
        setv(n, ind, "t * sqrt(A)", "kq", "A * A", "kq * (1.0 - A) * A", "1.0 - A * A")


def awake(ns, ind="            "):
    """After new targets: which sections change nothing (id), and start a resting one that now does (see rest below)."""
    for n in ns:
        w(f"{ind}id_{n} = 0;")
        w(f"{ind}if (t_{n}_m0 == 1.0 && t_{n}_m1 == 0.0 && t_{n}_m2 == 0.0)")
        w(f"{ind}{{\n{ind}    id_{n} = 1;\n{ind}}}")
        w(f"{ind}if (id_{n} == 0)\n{ind}{{\n{ind}    idle_{n} = 0.0;\n{ind}}}")
        w(f"{ind}set_{n} = 0;")
        w(f"{ind}if (on_{n} == 0 && id_{n} == 0)")
        w(f"{ind}{{")
        w(f"{ind}    on_{n} = 1;\n{ind}    ic1_{n} = 0.0;\n{ind}    ic2_{n} = 0.0;")
        w(f"{ind}    c_{n}_g = t_{n}_g;\n{ind}    c_{n}_k = t_{n}_k;\n{ind}    warm_{n} = {WARM};")
        w(f"{ind}}}")


def pass_filter(side, high, hz, slope, on):
    """ref.bands()' high-pass / low-pass: identity when off; one-pole, one or two Butterworth sections."""
    w(f"            {ident_lines(side)}")
    w(f"            {ident_lines(side + '2')}")
    w(f"            if ({on})")
    w("            {")
    w(f"                f32 t = tn(3.141592653589793 * fmin(fmax({hz}, 20.0), fmin(20000.0, 0.49 * sr)) / sr);")
    w(f"                if ({slope} == 0)")
    w("                {")
    w("                    f32 r = sqrt(t);")
    if high:
        setv(side, "                    ", "r", "(1.0 + t) / r", "1.0", "0.0 - r", "-1.0")
    else:
        setv(side, "                    ", "r", "(1.0 + t) / r", "0.0", "r", "1.0")
    w("                }")
    w("                else")
    w("                {")
    w(f"                    f32 q1 = 0.70710678;")
    w(f"                    if ({slope} == 2)")
    w("                    {")
    w("                        q1 = 0.5411961;")
    m = ("1.0", "0.0 - 1.0 / 1.306563", "-1.0") if high else ("0.0", "0.0", "1.0")
    setv(side + "2", "                        ", "t", fx(1 / 1.306563), *m)
    w("                    }")
    m = ("1.0", "0.0 - 1.0 / q1", "-1.0") if high else ("0.0", "0.0", "1.0")
    setv(side, "                    ", "t", "1.0 / q1", *m)
    w("                }")
    w("            }")
    awake((side, side + "2"))


def touched():
    """In the display block: a band whose controls moved since the last one takes the readout, if it had been still."""
    c = ""
    for k, group in enumerate(READOUT):
        c += f"            still_{k} = still_{k} + {DISPLAY_EVERY}.0;\n"
        c += "            if (" + " || ".join(f"v_{n} != seen_{n}" for n in group) + ")\n            {\n"
        c += f"                if (snap == 0 && still_{k} > {STILL} * sr)\n                {{\n                    shown = {k};\n                }}\n"
        c += f"                still_{k} = 0.0;\n" + "".join(f"                seen_{n} = v_{n};\n" for n in group) + "            }\n"
    return c


def shown_freq():
    return "".join(f"            if (shown == {k})\n            {{\n                rf = {f};\n            }}\n"
                   for k, f in enumerate(("low_f", "lm_f", "hm_f", "high_f", "hp_f", "lp_f")) if k)


def ident_lines(n):
    return " ".join(f"t_{n}_{c} = {v};" for c, v in zip(CO, ("0.1", "1.0", "1.0", "0.0", "0.0")))


FREQ = ("hp_hz", "low_hz", "lm_hz", "hm_hz", "high_hz", "lp_hz")
PORTS = [("hp_hz", fx(ref.math.log(10.0))), ("low_gain", "0.0"), ("low_hz", fx(ref.math.log(100.0))), ("low_q", "0.71"),
         ("lm_gain", "0.0"), ("lm_hz", fx(ref.math.log(500.0))), ("lm_q", "1.0"),
         ("hm_gain", "0.0"), ("hm_hz", fx(ref.math.log(2500.0))), ("hm_q", "1.0"),
         ("high_gain", "0.0"), ("high_hz", fx(ref.math.log(8000.0))), ("high_q", "0.71"), ("lp_hz", fx(ref.math.log(20000.0))), ("output", "0.0")]
# The window's readout shows the band whose control moved last: these controls belong to each (panel.sksl's order).
READOUT = (("low_gain", "low_hz", "low_q", "low_shape"), ("lm_gain", "lm_hz", "lm_q"), ("hm_gain", "hm_hz", "hm_q"),
           ("high_gain", "high_hz", "high_q", "high_shape"), ("hp_hz", "hp_slope"), ("lp_hz", "lp_slope"))
STILL = 0.3               # s a band must have been still to take the readout: one that is modulated takes it only once
CHOICES = ("low_shape", "high_shape", "hp_slope", "lp_slope", "mode", "air")

w("// GENERATED by gen.py from ref.py (EB EQ 1.0). Edit those, not this.")
w("component eb_eq")
w("{")
w("    audio_inport in;")
for n, d in PORTS:
    w(f"    audio_inport f32 {n} = {d};" + ("   // ln(Hz)" if n in FREQ else ""))
for c in CHOICES:
    w(f"    value_inport i32 {c};")
w("    audio_outport out;")
w("    audio_outport f32<4> display;")
w("    audio_outport f32<4> display2;")
w("    i32 runtime_magic = 0;")
w("    f32 srinit = 0.0;")
w("    f32 glide = 1.0;")
for n in SECTIONS:
    for c, v in zip(CO, ("0.1", "1.0", "1.0", "0.0", "0.0")):
        w(f"    f32 c_{n}_{c} = {v};")
        w(f"    f32 t_{n}_{c} = {v};")
    w(f"    f32<2> ic1_{n} = 0.0;")
    w(f"    f32<2> ic2_{n} = 0.0;")
    w(f"    f32 a1_{n} = 0.0;\n    f32 a2_{n} = 0.0;\n    f32 a3_{n} = 0.0;")
    w(f"    i32 on_{n} = 1;        // 0: resting, it changes nothing")
    w(f"    i32 set_{n} = 0;       // 1: its coefficients have arrived")
    w(f"    i32 id_{n} = 0;        // 1: its targets change nothing")
    w(f"    f32 idle_{n} = 0.0;    // samples for which they have")
    w(f"    i32 warm_{n} = 0;      // samples it still runs unheard after a rest")
for n, _ in PORTS:
    w(f"    f32 p_{n} = -999.0;")
for c in CHOICES:
    w(f"    i32 p_{c} = -1;")
w("    f32 trim = 1.0;            // the Output knob, gliding")
w("    f32 trim_to = 1.0;")
w("    i32 shown = 0;             // the band in the window's readout")
for k, group in enumerate(READOUT):
    w(f"    f32 still_{k} = 0.0;      // samples since its controls moved")
    for n in group:
        w(f"    {'i32' if n in CHOICES else 'f32'} seen_{n} = {'0' if n in CHOICES else '0.0'};")
w("    i32 disp_n = 0;")
w("    // the meter needles: input and output followers smoothed as a VU meter, 99 % in 300 ms (display only)")
w("    f32 in_env = 0.0;\n    f32 out_env = 0.0;\n    f32 vu_in = 0.0;\n    f32 vu_out = 0.0;\n    f32 vu_k = 0.0;\n    f32 meter_k = 0.9998;")
w("    f32<4> disp_a = 0.0;")
w("    f32<4> disp_b = 0.0;")
w("""    // ref.bell_q: Console narrows as the gain grows, Passive is broad.
    f32 bq(f32 q, f32 g, f32 md)
    {
        f32 r = q;
        if (md > 0.5 && md < 1.5)
        {
            r = fmin(8.0, q * (0.4 + 0.12 * fabs(g)));
        }
        if (md > 1.5)
        {
            r = q * 0.6;
        }
        return fmax(r, 0.1);
    }
    // ref.shelf_q: Console overshoots a little, Passive is gentle.
    f32 sq(f32 q, f32 md)
    {
        f32 r = q;
        if (md > 0.5 && md < 1.5)
        {
            r = fmin(4.0, q * 1.4);
        }
        if (md > 1.5)
        {
            r = q * 0.7;
        }
        return fmax(r, 0.1);
    }
    f32 tn(f32 v)
    {
        return sin(v) / cos(v);
    }
    f32 fidx(f32 hz)
    {
        return floor(fmin(4095.0, fmax(0.0, log10(fmax(hz, 20.0) / 20.0) / 3.0 * 4095.0)) + 0.5);
    }
    f32 gidx(f32 g)
    {
        return floor(fmin(300.0, fmax(0.0, (g + 15.0) * 10.0)) + 0.5);
    }
    // the tenth of a frequency step fidx() rounds away, 0 to 9: the readout's third digit needs it
    f32 fine(f32 hz)
    {
        f32 e = fmin(4095.0, fmax(0.0, log10(fmax(hz, 20.0) / 20.0) / 3.0 * 4095.0));
        return fmin(9.0, floor((e - floor(e + 0.5) + 0.5) * 10.0));
    }
    f32 qidx(f32 q)
    {
        return floor(fmin(360.0, fmax(0.0, (q - 0.4) * 100.0)) + 0.5);
    }
    reset
    {""")
for n, _ in PORTS:
    w(f"        p_{n} = -999.0;")
for c in CHOICES:
    w(f"        p_{c} = -1;")
w("        runtime_magic = 0;")
w("    }")
w("    process")
w("    {")
w("        f32<> x = in;")
for n, _ in PORTS:
    w(f"        f32 v_{n} = {n};")
for c in CHOICES:
    w(f"        i32 v_{c} = {c};")
w("""        // A NaN or infinite input sample (from an earlier device) would stick in the filters' state: silence instead.
        f32 finite_in = 0.0;
        if (fabs(x[0]) < 1000000.0 && fabs(x[1]) < 1000000.0)
        {
            finite_in = 1.0;
        }
        if (finite_in < 0.5)
        {
            x = 0.0;
        }
        f32 sr = EC.samplerate;
        f32 mdf = cast(v_mode, f32);""")
for n in FREQ:
    w(f"        f32 {n[:-3]}_f = exp(v_{n});")
w(f"""        i32 snap = 0;
        if (runtime_magic != {MAGIC} || sr != srinit)
        {{
            runtime_magic = {MAGIC};
            srinit = sr;
            glide = 1.0 - exp(-1.0 / ({fx(ref.SMOOTH)} * sr));
            vu_k = 1.0 - exp(-1.0 / (0.065 * sr));
            meter_k = exp(-1.0 / (0.104 * sr));      // the same fall time at every sample rate (0.9998 a sample at 48 kHz)
            in_env = 0.0;
            out_env = 0.0;
            vu_in = 0.0;
            vu_out = 0.0;
            snap = 1;""")
for k in range(len(READOUT)):
    w(f"            still_{k} = 0.0;")
for n in SECTIONS:
    w(f"            ic1_{n} = 0.0;")
    w(f"            ic2_{n} = 0.0;")
    w(f"            on_{n} = 1;")
    w(f"            set_{n} = 0;")
    w(f"            idle_{n} = {HOLD} * sr;")
    w(f"            warm_{n} = 0;")
for n, _ in PORTS:
    w(f"            p_{n} = -999.0;")
for c in CHOICES:
    w(f"            p_{c} = -1;")
w("        }")
w("""        if (v_mode != p_mode)
        {
            // a new Mode changes every band's curve
            p_low_gain = -999.0;
            p_lm_gain = -999.0;
            p_hm_gain = -999.0;
            p_high_gain = -999.0;
            p_mode = v_mode;
        }""")
# high-pass
w("        if (v_hp_hz != p_hp_hz || v_hp_slope != p_hp_slope)")
w("        {")
w("            p_hp_hz = v_hp_hz;")
w("            p_hp_slope = v_hp_slope;")
pass_filter("hp", True, "hp_f", "v_hp_slope", "hp_f > 10.5")
w("        }")
# low band (and the Passive dip)
w("        if (v_low_gain != p_low_gain || v_low_hz != p_low_hz || v_low_q != p_low_q || v_low_shape != p_low_shape)")
w("        {")
w("            p_low_gain = v_low_gain;\n            p_low_hz = v_low_hz;\n            p_low_q = v_low_q;\n            p_low_shape = v_low_shape;")
w("            if (v_low_shape == 0)")
w("            {")
eq_design("lo", "                ", "low", "v_low_gain", "low_f", "sq(v_low_q, mdf)")
w("            }")
w("            else")
w("            {")
eq_design("lo", "                ", "bell", "v_low_gain", "low_f", "bq(v_low_q, v_low_gain, mdf)")
w("            }")
w(f"            {ident_lines('lo2')}")
w("            if (v_mode == 2 && v_low_shape == 0 && v_low_gain > 0.0)")
w("            {")
w("                // Passive: boosting the low shelf also cuts just above it")
eq_design("lo2", "                ", "bell", "(-0.4 * v_low_gain)", "low_f * 2.5", "0.9")
w("            }")
awake(("lo", "lo2"))
w("        }")
for b, fq in (("lm", "lm_f"), ("hm", "hm_f")):
    w(f"        if (v_{b}_gain != p_{b}_gain || v_{b}_hz != p_{b}_hz || v_{b}_q != p_{b}_q)")
    w("        {")
    w(f"            p_{b}_gain = v_{b}_gain;\n            p_{b}_hz = v_{b}_hz;\n            p_{b}_q = v_{b}_q;")
    w("            if (1 == 1)")
    w("            {")
    eq_design(b, "                ", "bell", f"v_{b}_gain", fq, f"bq(v_{b}_q, v_{b}_gain, mdf)")
    w("            }")
    awake((b,))
    w("        }")
w("        if (v_high_gain != p_high_gain || v_high_hz != p_high_hz || v_high_q != p_high_q || v_high_shape != p_high_shape)")
w("        {")
w("            p_high_gain = v_high_gain;\n            p_high_hz = v_high_hz;\n            p_high_q = v_high_q;\n            p_high_shape = v_high_shape;")
w("            if (v_high_shape == 0)")
w("            {")
eq_design("hi", "                ", "high", "v_high_gain", "high_f", "sq(v_high_q, mdf)")
w("            }")
w("            else")
w("            {")
eq_design("hi", "                ", "bell", "v_high_gain", "high_f", "bq(v_high_q, v_high_gain, mdf)")
w("            }")
awake(("hi",))
w("        }")
w("        if (v_air != p_air)")
w("        {")
w("            p_air = v_air;")
w(f"            {ident_lines('air')}")
w("            if (v_air > 0)")
w("            {")
w(f"                // Air: a broad high shelf at {int(ref.AIR_F)} Hz")
eq_design("air", "                ", "high", "(2.0 * cast(v_air, f32))", f"fmin({fx(ref.AIR_F)}, 0.42 * sr)", fx(ref.AIR_Q))
w("            }")
awake(("air",))
w("        }")
w("        if (v_lp_hz != p_lp_hz || v_lp_slope != p_lp_slope)")
w("        {")
w("            p_lp_hz = v_lp_hz;")
w("            p_lp_slope = v_lp_slope;")
pass_filter("lp", False, "lp_f", "v_lp_slope", "lp_f < 19900.0")
w("        }")
w("        f32 gl = glide;")
w("        if (snap == 1)")
w("        {")
w("            gl = 1.0;")
w("        }")
w("        f32<2> s = x;")
for n in SECTIONS:
    w(f"        if (on_{n} == 1)")
    w("        {")
    w(f"            if (set_{n} == 0)")
    w("            {")
    w(f"                f32 gm_{n} = gl;")
    w(f"                if (warm_{n} > 0)")
    w("                {")
    w(f"                    gm_{n} = 0.0;")
    w("                }")
    w(f"                f32 n0_{n} = c_{n}_m0 + gm_{n} * (t_{n}_m0 - c_{n}_m0);")
    w(f"                f32 n1_{n} = c_{n}_m1 + gm_{n} * (t_{n}_m1 - c_{n}_m1);")
    w(f"                f32 n2_{n} = c_{n}_m2 + gm_{n} * (t_{n}_m2 - c_{n}_m2);")
    w(f"                f32 n3_{n} = c_{n}_g + gl * (t_{n}_g - c_{n}_g);")
    w(f"                f32 n4_{n} = c_{n}_k + gl * (t_{n}_k - c_{n}_k);")
    w(f"                if (warm_{n} == 0 && n0_{n} == c_{n}_m0 && n1_{n} == c_{n}_m1 && n2_{n} == c_{n}_m2 && n3_{n} == c_{n}_g && n4_{n} == c_{n}_k)")
    w("                {")
    w(f"                    set_{n} = 1;      // the glide has stopped: these values hold until a control moves")
    w("                }")
    w(f"                if (warm_{n} > 0)\n                {{\n                    warm_{n} = warm_{n} - 1;\n                }}")
    for c, v in (("m0", 0), ("m1", 1), ("m2", 2), ("g", 3), ("k", 4)):
        w(f"                c_{n}_{c} = n{v}_{n};")
    w(f"                a1_{n} = 1.0 / (1.0 + c_{n}_g * (c_{n}_g + c_{n}_k));")
    w(f"                a2_{n} = c_{n}_g * a1_{n};")
    w(f"                a3_{n} = c_{n}_g * a2_{n};")
    w("            }")
    w(f"            f32<2> v3_{n} = s - ic2_{n};")
    w(f"            f32<2> v1_{n} = a1_{n} * ic1_{n} + a2_{n} * v3_{n};")
    w(f"            f32<2> v2_{n} = ic2_{n} + a2_{n} * ic1_{n} + a3_{n} * v3_{n};")
    w(f"            ic1_{n} = 2.0 * v1_{n} - ic1_{n};")
    w(f"            ic2_{n} = 2.0 * v2_{n} - ic2_{n};")
    w(f"            s = c_{n}_m0 * s + c_{n}_m1 * v1_{n} + c_{n}_m2 * v2_{n};")
    w(f"            if (id_{n} == 1)")
    w("            {")
    w(f"                idle_{n} = idle_{n} + 1.0;")
    w(f"                if (idle_{n} > {HOLD} * sr)")
    w("                {")
    w("                    // at 0 dB (or switched off), long since arrived: it rests until its targets change something")
    w(f"                    on_{n} = 0;")
    w(f"                    c_{n}_m0 = 1.0;\n                    c_{n}_m1 = 0.0;\n                    c_{n}_m2 = 0.0;")
    w("                }")
    w("            }")
    w("        }")
w("""        // Output: glides as the bands do, and ends exactly on its value (1 at 0 dB leaves the samples as they are)
        if (v_output != p_output)
        {
            p_output = v_output;
            trim_to = exp(v_output * 0.11512925464970229);
        }
        trim = trim + gl * (trim_to - trim);
        if (fabs(trim_to - trim) < 0.0001 * trim_to)      // f32 steps can stall up to 0.00008 of it short (192 kHz)
        {
            trim = trim_to;
        }
        s = trim * s;
        out = s;""")
w("""        in_env = fmax(fmax(fabs(x[0]), fabs(x[1])), in_env * meter_k);
        out_env = fmax(fmax(fabs(s[0]), fabs(s[1])), out_env * meter_k);
        vu_in = vu_in + vu_k * (in_env - vu_in);
        vu_out = vu_out + vu_k * (out_env - vu_out);""")
w(f"""        disp_n = disp_n + 1;
        if (disp_n >= {DISPLAY_EVERY} || snap == 1)
        {{
            // 0.9's codes (panel.sksl): four floats of 24 bits
            disp_n = 0;
            f32 scale = 0.00000005960464477539;
{touched()}            f32 rf = low_f;
{shown_freq()}            f32 sh_lo = cast(v_low_shape, f32);
            f32 sh_hi = cast(v_high_shape, f32);
            f32 hp_i = 0.0;
            if (hp_f > 10.5)
            {{
                hp_i = fmax(1.0, fidx(hp_f));
            }}
            f32 lp_i = 4095.0;
            if (lp_f < 19900.0)
            {{
                lp_i = fmin(4093.0, fidx(lp_f));
            }}
            // the needles' levels above the flags: 8 bits each, -60..+12 dB (the flags reach 234)
            f32 q_i = floor(fmin(fmax((20.0 * log10(fmax(vu_in, 0.000001)) + 60.0) / 72.0, 0.0), 1.0) * 255.0 + 0.5);
            f32 q_o = floor(fmin(fmax((20.0 * log10(fmax(vu_out, 0.000001)) + 60.0) / 72.0, 0.0), 1.0) * 255.0 + 0.5);
            disp_a = <(sh_lo * 1310720.0 + gidx(v_low_gain) * 4096.0 + fidx(low_f)) * scale,
                      (gidx(v_lm_gain) * 4096.0 + fidx(lm_f)) * scale,
                      (gidx(v_hm_gain) * 4096.0 + fidx(hm_f)) * scale,
                      (sh_hi * 1310720.0 + gidx(v_high_gain) * 4096.0 + fidx(high_f)) * scale>;
            disp_b = <(hp_i * 4096.0 + lp_i) * scale,
                      ((cast(shown, f32) * 10.0 + fine(rf)) * 262144.0 + qidx(v_lm_q) * 512.0 + qidx(v_hm_q)) * scale,
                      (qidx(v_low_q) * 512.0 + qidx(v_high_q)) * scale,
                      (cast(v_hp_slope, f32) * 4.0 + cast(v_lp_slope, f32) + mdf * 16.0 + cast(v_air, f32) * 64.0 + q_o * 256.0 + q_i * 65536.0) * scale>;
        }}
        display = disp_a;
        display2 = disp_b;
    }}
}}""")
(HERE / "eq.nitro").write_text("\n".join(L) + "\n")
print(f"wrote eq.nitro ({len(L)} lines)")
