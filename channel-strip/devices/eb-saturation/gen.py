"""Generate saturation.nitro from ref.py's constants (the model test_dsp.py checks): edit ref.py or this file, not
saturation.nitro. (gen_sat.py, the 0.9 generator, was stale: 0.9's saturation.nitro had been edited by hand.)

Run: uv run -q --with numpy --with scipy python gen.py

The Nitro mirrors ref.process with two engines, A and B, each a whole Type-and-Quality path for both channels (the
Type's filters, the half-bands, ADAA2, the EQ, the dry path). One plays; a Type or Quality change sets up the other
from cleared state and crossfades to it over ref.XF samples (EB TableShaper's Quality switch, generalised).
"""
from __future__ import annotations

import math
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "common"))
import halfband as hb  # noqa: E402

import ref  # noqa: E402

I = "        "
N = ref.N
NT = ref.NT
V = "f32<2>"          # left and right together; only the curves and the Tube's envelope take each channel
MAGIC = 918204
DISPLAY_EVERY = 16    # the meters' log10 for the display: every 16 samples (held between)


def fx(v):
    """A literal in fixed point (Bitwig 6.1 Nitro rejects scientific notation, NITRO003)."""
    s = f"{abs(float(v)):.17f}".rstrip("0")
    s = s + "0" if s.endswith(".") else s
    return ("-" if v < 0 else "") + s


def lin(terms):
    """sum(c * name) with the signs written out (no '+ -c')."""
    out = ""
    for i, (c, name) in enumerate(terms):
        mag = fx(abs(c))
        if i == 0:
            out += ("-" if c < 0 else "") + f"{mag} * {name}"
        else:
            out += (" - " if c < 0 else " + ") + f"{mag} * {name}"
    return out


def stage_coefs(stage):
    return hb.COEFS_FIRST if stage == 0 else hb.COEFS


# ---- one engine, both channels

STATE_F = ["env", "tl", "pe", "de", "hbx1", "hbx2", "hby1", "hby2", "hf", "tc", "xh", "xe", "dc",
           "wp1", "wp2", "dp1", "dp2"] + [f"wz{i}" for i in range(6)] + [f"dz{i}" for i in range(6)]
HB_STATES = [("wu0", 0), ("wu1", 1), ("wd1", 1), ("wd0", 0), ("du0", 0), ("du1", 1), ("dd1", 1), ("dd0", 0)]


def ec_decl(P):
    return ("".join(f"    {V} {P}{v} = 0.0;\n" for v in STATE_F)
            + "".join(f"    {t} {P}{v}{ch} = {'0.0' if t == 'f64' else '0'};\n" for v, t in KEPT for ch in "lr")
            + "".join(hb.decl(f"{P}{s}", V, stage_coefs(st)) for s, st in HB_STATES))


def ec_clear(P, ind):
    return ("".join(f"{ind}{P}{v} = 0.0;\n" for v in STATE_F)
            + "".join(f"{ind}{P}{v}{ch} = 0;\n" for v in ("h1", "h2") for ch in "lr")
            + "".join(hb.reset(f"{P}{s}", ind, stage_coefs(st)) for s, st in HB_STATES))


def dry_clear(P, ind):
    names = ["dp1", "dp2"] + [f"dz{i}" for i in range(6)]
    return ("".join(f"{ind}{P}{v} = 0.0;\n" for v in names)
            + "".join(hb.reset(f"{P}{s}", ind, stage_coefs(st)) for s, st in HB_STATES if s[0] == "d"))


def eq_code(P, which, res, q, out, ind):
    taps = ref.EQ[q]
    regs = [f"{P}{which}z{i}" for i in range(len(taps) - 1)]
    code = f"{ind}{out} = " + lin([(taps[0], res)] + list(zip(taps[1:], regs))) + ";\n"
    code += "".join(f"{ind}{regs[i]} = {regs[i - 1]};\n" for i in range(len(regs) - 1, 0, -1))
    code += f"{ind}{regs[0]} = {res};\n"
    return code


def os_path(P, q, src, which, shaped, ind):
    """Quality q's up / shaped / down for the wet (which='w') or dry ('d') path. shaped(samples) -> (code, outs)."""
    T = f"{P}q{q}{which}"
    code = hb.up(f"{P}{which}u0", src, ind, V, f"{T}u0", stage_coefs(0))
    samples = [f"{T}u0_e", f"{T}u0_o"]
    if q == 1:
        new = []
        for j, v in enumerate(samples):
            code += hb.up(f"{P}{which}u1", v, ind, V, f"{T}u1{j}", stage_coefs(1))
            new += [f"{T}u1{j}_e", f"{T}u1{j}_o"]
        samples = new
    scode, samples = shaped(samples)
    code += scode
    if q == 1:
        code += hb.down(f"{P}{which}d1", samples[0], samples[1], ind, V, f"{T}d10", stage_coefs(1))
        code += hb.down(f"{P}{which}d1", samples[2], samples[3], ind, V, f"{T}d11", stage_coefs(1))
        samples = [f"{T}d10", f"{T}d11"]
    code += hb.down(f"{P}{which}d0", samples[0], samples[1], ind, V, f"{T}d0", stage_coefs(0))
    return code, f"{T}d0"


# What ad2n keeps from one curve sample to the next, per channel: the second integral at the last two inputs, and whether
# it is there (EB TableShaper's ad2n)
KEPT = (("g1", "f64"), ("g2", "f64"), ("h1", "i32"), ("h2", "i32"))


def adaa_shaped(P, q, tab):
    def f(samples):
        J, code = I + "    ", ""
        hist = [f"{P}wp2", f"{P}wp1", *samples]
        for k, ch in enumerate("lr"):
            code += "".join(f"{J}k{v} = {P}{v}{ch};\n" for v, _ in KEPT)
            for i in range(len(samples)):
                code += f"{J}f32 {P}q{q}y{ch}{i} = ad2n({hist[i + 2]}[{k}], {hist[i + 1]}[{k}], {hist[i]}[{k}], {tab});\n"
            code += "".join(f"{J}{P}{v}{ch} = k{v};\n" for v, _ in KEPT)
        outs = [f"{P}q{q}y{i}" for i in range(len(samples))]
        code += "".join(f"{J}{V} {y} = <{P}q{q}yl{i}, {P}q{q}yr{i}>;\n" for i, y in enumerate(outs))
        return code + f"{J}{P}wp2 = {samples[-2]};\n{J}{P}wp1 = {samples[-1]};\n", outs
    return f


def mean_shaped(P, q):
    def f(samples):
        code, outs = "", []
        for i, v in enumerate(samples):
            y = f"{P}q{q}m{i}"
            code += f"{I}    {V} {y} = (1.0 / 3.0) * ({v} + {P}dp1 + {P}dp2);\n{I}    {P}dp2 = {P}dp1;\n{I}    {P}dp1 = {v};\n"
            outs.append(y)
        return code, outs
    return f


def engine(e, xin):
    """Engine e ('a'/'b'), both channels: sets {P}wet and {P}dry (base rate) from input xin."""
    P = f"{e}_"
    E = f"e{e}_"
    J = I + "    "
    c = f"""{I}// ---- engine {e.upper()}
{I}{V} {P}bv = <bias_v, bias_v>;
{I}{V} {P}d = dgain * {xin} + {P}bv;
{I}f32 {P}b0 = tval(bias_v, {E}tab);
{I}{V} {P}bo = <{P}b0, {P}b0>;
{I}if ({E}type == 1)
{I}{{
{J}// Tube: the bias moves with the level (grid current), so the even harmonics grow as it's driven
{J}{V} {P}lv = <fabs({xin}[0] * dgain), fabs({xin}[1] * dgain)>;
{J}f32 {P}k0 = env_rel;
{J}f32 {P}k1 = env_rel;
{J}if ({P}lv[0] > {P}env[0])
{J}{{
{J}    {P}k0 = env_att;
{J}}}
{J}if ({P}lv[1] > {P}env[1])
{J}{{
{J}    {P}k1 = env_att;
{J}}}
{J}{V} {P}kk = <{P}k0, {P}k1>;
{J}{P}env = {P}env + {P}kk * ({P}lv - {P}env);
{J}{V} {P}bd = <0.06 * fmin({P}env[0], 5.0), 0.06 * fmin({P}env[1], 5.0)>;
{J}{P}d = {P}d + {P}bd;
{J}{P}bo = <tval(bias_v + {P}bd[0], {E}tab), tval(bias_v + {P}bd[1], {E}tab)>;
{I}}}
{I}if ({E}type == 6)
{I}{{
{J}// Exciter: only the highs (above about 3 kHz) go into the curve
{J}{P}xh = {P}xh + ex_a * ({xin} - {P}xh);
{J}{P}d = dgain * ({xin} - {P}xh) + {P}bv;
{I}}}
{I}if ({E}type == 4)
{I}{{
{J}// Transformer: the lows (below about 150 Hz) hit the core twice as hard
{J}{P}tl = {P}tl + tf_a * ({P}d - {P}tl);
{J}{P}d = {P}d + {P}tl;
{I}}}
{I}if ({E}type == 0)
{I}{{
{J}// Tape: the highs are lifted into the curve (+4 dB above 3 kHz) and lowered after it
{J}{P}pe = {P}pe + pe_a0 * ({P}d - {P}pe);
{J}{P}d = {P}d + 0.6 * ({P}d - {P}pe);
{I}}}
{I}if ({E}type == 5)
{I}{{
{J}// Console: the same, +2 dB above 5 kHz
{J}{P}pe = {P}pe + pe_a5 * ({P}d - {P}pe);
{J}{P}d = {P}d + 0.4 * ({P}d - {P}pe);
{I}}}
"""
    for q in (0, 1):
        wcode, wres = os_path(P, q, f"{P}d", "w", adaa_shaped(P, q, f"{E}tab"), J)
        dcode, dres = os_path(P, q, xin, "d", mean_shaped(P, q), J)
        c += f"{I}if ({E}q == {q})\n{I}{{\n{wcode}{eq_code(P, 'w', wres, q, f'{P}wet', J)}"
        dcode += eq_code(P, "d", dres, q, f"{P}dry", J)
        # Mix 100 % leaves the dry path out of the sound, except in Exciter, which is built on it
        c += f"{J}if (dry_n > 0 || {E}type == 6)\n{J}{{\n" + "".join(f"    {l}\n" for l in dcode.splitlines()) + f"{J}}}\n{I}}}\n"
    c += f"""{I}{P}wet = {P}wet - {P}bo;
{I}if ({E}type == 0)
{I}{{
{J}{P}de = {P}de + de_a0 * ({P}wet - {P}de);
{J}{P}wet = {P}wet - {fx(0.6 / 1.6)} * ({P}wet - {P}de);
{J}// head bump around 75 Hz, and the highs soften as it's driven harder (20 kHz down to 10 kHz)
{J}{V} {P}hb = hb_b0 * {P}wet + hb_b1 * {P}hbx1 + hb_b2 * {P}hbx2 - hb_a1 * {P}hby1 - hb_a2 * {P}hby2;
{J}{P}hbx2 = {P}hbx1;
{J}{P}hbx1 = {P}wet;
{J}{P}hby2 = {P}hby1;
{J}{P}hby1 = {P}hb;
{J}{P}hf = {P}hf + hf_a * ({P}hb - {P}hf);
{J}{P}wet = {P}hf;
{I}}}
{I}if ({E}type == 5)
{I}{{
{J}{P}de = {P}de + de_a5 * ({P}wet - {P}de);
{J}{P}wet = {P}wet - {fx(0.4 / 1.4)} * ({P}wet - {P}de);
{I}}}
{I}if ({E}type == 4)
{I}{{
{J}// undo the low boost on the way out (half the lows): the level stays put
{J}{P}tc = {P}tc + tf_a * ({P}wet - {P}tc);
{J}{P}wet = {P}wet - 0.5 * {P}tc;
{I}}}
{I}if ({E}type == 6)
{I}{{
{J}// Exciter: the dry signal plus the curve's upper harmonics
{J}{P}xe = {P}xe + ex_a * ({P}wet - {P}xe);
{J}{P}wet = {P}dry + 0.15 * ({P}wet - {P}xe);
{I}}}
{I}// DC blocker (the asymmetric curves add a small offset)
{I}{P}dc = {P}dc + dc_a * ({P}wet - {P}dc);
{I}{P}wet = {P}wet - {P}dc;
"""
    return c


# ---- curves (0.9's shape(), diode()), in f32, for building the tables

CURVES = """    f32 tanh_(f32 v)
    {
        f32 e = exp(2.0 * fmax(-12.0, fmin(12.0, v)));
        return (e - 1.0) / (e + 1.0);
    }
    // table t's curve (ref.curve; tables: 0 Tape/Exciter, 1 Tube, 2 Soft Clip, 3 Hard Clip, 4 Transformer,
    // 5 Console, 6 Diode Si, 7 Diode Ge)
    f32 curve(f32 v, i32 t)
    {
        f32 r = tanh_(v);
        if (t == 1)
        {
            if (v < 0.0)
            {
                r = tanh_(v * 0.7) / 0.7;
            }
        }
        if (t == 2)
        {
            f32 c = fmax(-1.0, fmin(1.0, v));
            r = 1.5 * c - 0.5 * c * c * c;
        }
        if (t == 3)
        {
            r = fmax(-1.0, fmin(1.0, v));
        }
        if (t == 4)
        {
            if (v < 0.0)
            {
                r = tanh_(v * 0.85) / 0.85;
            }
        }
        if (t == 5)
        {
            f32 kc = 1.0;
            if (v < 0.0)
            {
                kc = 0.8;
            }
            r = v / sqrt(1.0 + kc * kc * v * v);
        }
        if (t >= 6)
        {
            // diode pair: clean up to the knee, then the voltage rises only logarithmically
            f32 kn = 0.7;
            f32 sl = 0.08;
            if (t == 7)
            {
                kn = 0.3;
                sl = 0.25;
                if (v < 0.0)
                {
                    kn = 0.22;
                }
            }
            f32 a = fabs(v);
            r = a;
            if (a > kn)
            {
                r = kn + sl * log(1.0 + (a - kn) / sl);
            }
            if (v < 0.0)
            {
                r = 0.0 - r;
            }
        }
        return r;
    }
"""


def main():
    h = ref.H
    inv_h = 1.0 / h
    m = (N - 1) // 2
    decl = "".join(ec_decl(f"{e}_") for e in "ab")
    clear_funcs = "".join(f"    void clear_{e}()\n    {{\n" + ec_clear(f"{e}_", I) + "    }\n\n"
                          for e in "ab")
    clear_funcs += "".join(f"    void clear_dry_{e}()\n    {{\n" + dry_clear(f"{e}_", I) + "    }\n\n"
                           for e in "ab")
    engines = "".join(f"{I}if (act == {i} || xf < {ref.XF})\n{I}{{\n" + engine(e, "xin") + f"{I}}}\n" for i, e in enumerate("ab"))
    # the engines' results are used after their if blocks: declared before them
    pre_decl = "".join(f"{I}{V} {e}_wet = 0.0;\n{I}{V} {e}_dry = 0.0;\n" for e in "ab")
    src = f"""// GENERATED by gen.py from ref.py (the model test_dsp.py checks): edit those, not this file.
// EB Saturation 1.0: always oversampled (Quality off 2x, on 4x: common/halfband.py, the steep design(16, 0.01) first),
// second-order ADAA on every curve (tables of {N} points over -{ref.R:g}..{ref.R:g}, EB TableShaper's prim and ad2), the dry
// path through the same mean, EQ and half-bands; about {ref.LATENCY} samples at both Qualities, declared to Bitwig.
// Drive, Bias, Tone, Mix and Output smoothed; Auto Gain matches the input level; Type and Quality changes crossfade.
component eb_saturation
{{
    audio_inport in;
    audio_inport f32 drive = 0.0;
    audio_inport f32 bias = 0.0;
    audio_inport f32 tone = 0.0;
    audio_inport f32 mix = 100.0;
    audio_inport f32 output = 0.0;
    value_inport i32 sat_type;
    value_inport bool auto_gain;
    value_inport bool oversampling;

    audio_outport out;
    audio_outport f32<4> display;
    audio_outport f32<4> display2;

    // the curve tables: points (f32) and their running second integrals (64-bit: ADAA2 divides their differences twice)
    f32[{NT * N}] tv;
    f64[{NT * N}] tg;
    f64 pf = 0.0;
    f64 pF = 0.0;
    f64 pG = 0.0;
    f64 kg1 = 0.0;      // ad2n's working copies of what a channel keeps
    f64 kg2 = 0.0;
    i32 kh1 = 0;
    i32 kh2 = 0;
    i32 runtime_magic = 0;
    f32 srinit = 0.0;

    // engines: type, quality, table offset
    i32 ea_type = 0;
    i32 ea_q = 0;
    i32 ea_tab = 0;
    i32 eb_type = 0;
    i32 eb_q = 0;
    i32 eb_tab = 0;
    i32 act = 0;
    i32 xf = {ref.XF};
    i32 dry_n = 0;      // samples the dry path has run for (up to {ref.DRY_WARM}); 0: Mix is at 100 % and it rests
    f32 rest_n = 0.0;   // samples Mix has been at 100 %
{decl}
    // smoothing (three one-poles each), cached coefficients, filters after the engines, meters
    f32 sm_a = 0.0;
{"".join(f"    f32 {p}{k} = 0.0;{chr(10)}" for p in ("sd", "sb", "st", "sm", "so") for k in (1, 2, 3))}    f32 c_drive = -1000.0;
    f32 c_tone = -1000.0;
    f32 c_out = -1000.0;
    f32 dgain = 1.0;
    f32 ag_top = 1.0;
    f32 hf_a = 0.0;
    f32 tone_lo = 1.0;
    f32 tone_hi = 1.0;
    f32 out_lin = 1.0;
    f32 tone_a = 0.0;
    f32 tf_a = 0.0;
    f32 ex_a = 0.0;
    f32 dc_a = 0.0;
    f32 pe_a0 = 0.0;
    f32 de_a0 = 0.0;
    f32 pe_a5 = 0.0;
    f32 de_a5 = 0.0;
    f32 env_att = 0.0;
    f32 env_rel = 0.0;
    f32 ag_a = 0.0;
    f32 meter_k = 0.999;
    f32 hb_b0 = 1.0;
    f32 hb_b1 = 0.0;
    f32 hb_b2 = 0.0;
    f32 hb_a1 = 0.0;
    f32 hb_a2 = 0.0;
    f32 lp_l = 0.0;
    f32 lp_r = 0.0;
    f32 ag_in = 0.0;
    f32 ag_out = 0.0;
    f32 meter_l = 0.0;
    f32 meter_r = 0.0;
    f32 in_env = 0.0;
    f32 in_pk = 0.0;
    f32 out_pk = 0.0;
    f32 t_in = 0.0;
    f32 t_out = 0.0;
    i32 disp_n = 0;
    f32 ine = 0.0;
    // the meter needles: the levels smoothed as a VU meter, 99 % in 300 ms, once a display block (display only)
    f32 vu_in = 0.0;
    f32 vu_out = 0.0;
    f32 vu_pack = 0.0;
    f32 oute = 0.0;
    f32 inp = 0.0;
    f32 outp = 0.0;

{CURVES}
    // the tables (ref.tables): points at -{ref.R:g} + j / {inv_h:g}, then the running integrals, centred at input 0
    void build()
    {{
        i32 bt = 0;
        while (bt < {NT})
        {{
            i32 base = bt * {N};
            f64 rf = 0.0;
            f64 rg = 0.0;
            f64 cprev = 0.0;
            f64 fmid = 0.0;
            f64 gmid = 0.0;
            i32 bj = 0;
            while (bj < {N})
            {{
                f32 xv = {fx(-ref.R)} + cast(bj, f32) * {fx(h)};
                f32 cv = curve(xv, bt);
                tv[base + bj] = cv;
                f64 c1 = cast(cv, f64);
                if (bj > 0)
                {{
                    rg = rg + {fx(h)} * (rf + {fx(h)} * (cprev / 3.0 + c1 / 6.0));
                    rf = rf + (cprev + c1) * 0.5 * {fx(h)};
                }}
                tg[base + bj] = rg;
                if (bj == {m})
                {{
                    fmid = rf;
                    gmid = rg;
                }}
                cprev = c1;
                bj = bj + 1;
            }}
            i32 bk = 0;
            while (bk < {N})
            {{
                f64 xk = cast(bk - {m}, f64) * {fx(h)};
                tg[base + bk] = tg[base + bk] - gmid - fmid * xk;
                bk = bk + 1;
            }}
            bt = bt + 1;
        }}
    }}

    // the curve at v, linear between points (Bias's offset)
    f32 tval(f32 v, i32 ofs)
    {{
        f32 c = fmax({fx(-ref.R)}, fmin({fx(ref.R)}, v));
        f32 tt = (c + {fx(ref.R)}) * {fx(inv_h)};
        i32 j = cast(tt, i32);
        if (j > {N - 2})
        {{
            j = {N - 2};
        }}
        if (j < 0)
        {{
            j = 0;
        }}
        f32 fr = tt - cast(j, f32);
        return tv[ofs + j] + fr * (tv[ofs + j + 1] - tv[ofs + j]);
    }}

    // the curve, its integral and its second integral at v (ref.prims), into pf, pF, pG; past the ends the held value
    // integrates on. 64-bit, arithmetic and cast only (EB TableShaper's prim).
    void prim(f64 v, i32 ofs)
    {{
        f64 c = v;
        if (c > {fx(ref.R)})
        {{
            c = {fx(ref.R)};
        }}
        if (c < {fx(-ref.R)})
        {{
            c = {fx(-ref.R)};
        }}
        f64 e = v - c;
        f64 tt = (c + {fx(ref.R)}) * {fx(inv_h)};
        i32 j = cast(tt, i32);
        if (j > {N - 2})
        {{
            j = {N - 2};
        }}
        if (j < 0)
        {{
            j = 0;
        }}
        f64 t = tt - cast(j, f64);
        f64 h = {fx(h)};
        i32 ia = ofs + j;
        f64 a0 = cast(tv[ia], f64);
        f64 a1 = cast(tv[ia + 1], f64);
        f64 ag = tg[ia];
        f64 afj = (tg[ia + 1] - ag) * {fx(inv_h)} - h * (a0 / 3.0 + a1 / 6.0);
        f64 af = a0 + t * (a1 - a0);
        f64 aF = afj + h * t * (a0 + 0.5 * t * (a1 - a0));
        pG = ag + h * t * (afj + h * t * (0.5 * a0 + t * (a1 - a0) / 6.0)) + e * aF + 0.5 * e * e * af;
        pF = aF + e * af;
        pf = af;
    }}

    // second-order ADAA (ref.adaa2) over u2, u1, u0 (u0 newest); differences under {fx(ref.ADAA_TOL)} take the next simpler form
    f32 ad2(f32 u0, f32 u1, f32 u2, i32 ofs)
    {{
        f64 x0 = cast(u0, f64);
        f64 x1 = cast(u1, f64);
        f64 x2 = cast(u2, f64);
        f64 d02 = x0 - x2;
        if (d02 >= {fx(ref.ADAA_TOL)} || d02 <= {fx(-ref.ADAA_TOL)})
        {{
            prim(x1, ofs);
            f64 g1 = pG;
            f64 d01 = x0 - x1;
            f64 m01 = 0.0;
            if (d01 >= {fx(ref.ADAA_TOL)} || d01 <= {fx(-ref.ADAA_TOL)})
            {{
                prim(x0, ofs);
                m01 = (pG - g1) / d01;
            }}
            else
            {{
                prim(0.5 * (x0 + x1), ofs);
                m01 = pF;
            }}
            f64 d12 = x1 - x2;
            f64 m12 = 0.0;
            if (d12 >= {fx(ref.ADAA_TOL)} || d12 <= {fx(-ref.ADAA_TOL)})
            {{
                prim(x2, ofs);
                m12 = (g1 - pG) / d12;
            }}
            else
            {{
                prim(0.5 * (x1 + x2), ofs);
                m12 = pF;
            }}
            return cast(2.0 * (m01 - m12) / d02, f32);
        }}
        f64 xb = 0.5 * (x0 + x2);
        f64 dl = xb - x1;
        if (dl >= {fx(ref.ADAA_TOL)} || dl <= {fx(-ref.ADAA_TOL)})
        {{
            prim(xb, ofs);
            f64 fb = pF;
            f64 gb = pG;
            prim(x1, ofs);
            return cast(2.0 / dl * (fb + (pG - gb) / dl), f32);
        }}
        prim(0.5 * (xb + x1), ofs);
        return cast(pf, f32);
    }}

    // ad2, keeping the second integrals at u1 and u0 for the next two samples (kg1, kg2 on entry: at u1 and u2, where
    // kh1, kh2 say so): one table reading a sample instead of three. The results are ad2's, bit for bit.
    f32 ad2n(f32 u0, f32 u1, f32 u2, i32 ofs)
    {{
        f64 x0 = cast(u0, f64);
        f64 x1 = cast(u1, f64);
        f64 x2 = cast(u2, f64);
        f64 d02 = x0 - x2;
        f64 ng = 0.0;
        i32 nh = 0;
        f32 y = 0.0;
        if (d02 >= {fx(ref.ADAA_TOL)} || d02 <= {fx(-ref.ADAA_TOL)})
        {{
            if (kh1 == 0)
            {{
                prim(x1, ofs);
                kg1 = pG;
                kh1 = 1;
            }}
            f64 d01 = x0 - x1;
            f64 m01 = 0.0;
            if (d01 >= {fx(ref.ADAA_TOL)} || d01 <= {fx(-ref.ADAA_TOL)})
            {{
                prim(x0, ofs);
                ng = pG;
                nh = 1;
                m01 = (ng - kg1) / d01;
            }}
            else
            {{
                prim(0.5 * (x0 + x1), ofs);
                m01 = pF;
            }}
            f64 d12 = x1 - x2;
            f64 m12 = 0.0;
            if (d12 >= {fx(ref.ADAA_TOL)} || d12 <= {fx(-ref.ADAA_TOL)})
            {{
                if (kh2 == 0)
                {{
                    prim(x2, ofs);
                    kg2 = pG;
                }}
                m12 = (kg1 - kg2) / d12;
            }}
            else
            {{
                prim(0.5 * (x1 + x2), ofs);
                m12 = pF;
            }}
            y = cast(2.0 * (m01 - m12) / d02, f32);
        }}
        else
        {{
            y = ad2(u0, u1, u2, ofs);
        }}
        kg2 = kg1;
        kh2 = kh1;
        kg1 = ng;
        kh1 = nh;
        return y;
    }}

    // Type -> table offset (ref.TABLE_OF)
    i32 tab_of(i32 ty)
    {{
        i32 t = ty;
        if (ty == 6)
        {{
            t = 0;
        }}
        if (ty > 6)
        {{
            t = ty - 1;
        }}
        return t * {N};
    }}

{clear_funcs}    reset
    {{
        runtime_magic = 0;
    }}

    process
    {{
        f32<> xin = in;
        f32 p_drive = drive;     // ports are read once (patchbay-mods docs)
        f32 p_bias = bias;
        f32 p_tone = tone;
        f32 p_mix = mix;
        f32 p_out = output;
        i32 p_type = sat_type;
        bool p_ag = auto_gain;
        bool p_os = oversampling;
        // A NaN or infinite input sample (from an earlier device) would stick in the filters and silence the device
        // until Bitwig resets it, so it becomes silence instead. A comparison with NaN is false.
        f32 finite_in = 0.0;
        if (fabs(xin[0]) < 1000000.0 && fabs(xin[1]) < 1000000.0)
        {{
            finite_in = 1.0;
        }}
        if (finite_in < 0.5)
        {{
            xin = 0.0;
        }}
        f32 x0 = xin[0];
        f32 x1 = xin[1];
        f32 sr = EC.samplerate;
        i32 rtype = p_type;
        if (rtype < 0)
        {{
            rtype = 0;
        }}
        if (rtype > 8)
        {{
            rtype = 8;
        }}
        i32 rq = 0;
        if (p_os)
        {{
            rq = 1;
        }}
        f32 dr_in = fmax(-36.0, fmin(36.0, p_drive));
        f32 bi_in = fmax(-1.0, fmin(1.0, p_bias));
        f32 to_in = fmax(-6.0, fmin(6.0, p_tone));
        f32 mi_in = fmax(0.0, fmin(100.0, p_mix));
        f32 ou_in = fmax(-24.0, fmin(6.0, p_out));
        if (runtime_magic != {MAGIC} || sr != srinit)
        {{
            if (runtime_magic != {MAGIC})
            {{
                build();
            }}
            runtime_magic = {MAGIC};
            srinit = sr;
            f32 tw = 6.283185307179586 / sr;
            tone_a = 1.0 - exp(0.0 - tw * {fx(ref.TONE_HZ)});
            tf_a = 1.0 - exp(0.0 - tw * 150.0);
            ex_a = 1.0 - exp(0.0 - tw * 3000.0);
            dc_a = 1.0 - exp(0.0 - tw * {fx(ref.DC_HZ)});
            pe_a0 = 1.0 - exp(0.0 - tw * 3000.0);
            de_a0 = 1.0 - exp(0.0 - tw * {fx(3000.0 / 1.6)});
            pe_a5 = 1.0 - exp(0.0 - tw * 5000.0);
            de_a5 = 1.0 - exp(0.0 - tw * {fx(5000.0 / 1.4)});
            env_att = 1.0 - exp(-1.0 / (0.005 * sr));
            env_rel = 1.0 - exp(-1.0 / (0.08 * sr));
            ag_a = 1.0 - exp(-1.0 / ({fx(ref.AG_TIME)} * sr));
            sm_a = 1.0 - exp(-1.0 / ({fx(ref.SMOOTH)} * sr));
            meter_k = exp(-1.0 / ({fx(ref.METER_TAU)} * sr));
            // Tape's head bump: peaking filter, 75 Hz, +1.5 dB, Q 0.9 (RBJ cookbook)
            f32 hb_w = tw * 75.0;
            f32 hb_al = sin(hb_w) / 1.8;
            f32 hb_A = exp(1.5 * 0.0575646273);
            f32 hb_a0 = 1.0 + hb_al / hb_A;
            hb_b0 = (1.0 + hb_al * hb_A) / hb_a0;
            hb_b1 = -2.0 * cos(hb_w) / hb_a0;
            hb_b2 = (1.0 - hb_al * hb_A) / hb_a0;
            hb_a1 = -2.0 * cos(hb_w) / hb_a0;
            hb_a2 = (1.0 - hb_al / hb_A) / hb_a0;
            // start: engine A at the current settings, the smoothers at the current values
            clear_a();
            clear_b();
            ea_type = rtype;
            ea_q = rq;
            ea_tab = tab_of(rtype);
            act = 0;
            xf = {ref.XF};
            lp_l = 0.0;
            lp_r = 0.0;
            ag_in = 0.0;
            ag_out = 0.0;
{"".join(f"            {p}{k} = {v};{chr(10)}" for p, v in (("sd", "dr_in"), ("sb", "bi_in"), ("st", "to_in"), ("sm", "mi_in"), ("so", "ou_in")) for k in (1, 2, 3))}            c_drive = -1000.0;
            c_tone = -1000.0;
            c_out = -1000.0;
            dry_n = 0;
            rest_n = {ref.DRY_HOLD} * sr;
            if (mi_in < 100.0)
            {{
                dry_n = {ref.DRY_WARM};
            }}
        }}

        // After {ref.DRY_HOLD} s at Mix 100 % the dry path rests (not sooner: Mix modulated in rhythm keeps its timing). When Mix leaves 100 %, its filters run for {ref.DRY_WARM} samples before Mix moves.
        f32 mi_go = mi_in;
        if (mi_in >= 100.0 && sm3 > 99.97)
        {{
            if (rest_n < {ref.DRY_HOLD} * sr)
            {{
                rest_n = rest_n + 1.0;
                if (dry_n > 0 && dry_n < {ref.DRY_WARM})
                {{
                    dry_n = dry_n + 1;
                }}
            }}
            else
            {{
                sm1 = 100.0;
                sm2 = 100.0;
                sm3 = 100.0;
                dry_n = 0;
            }}
        }}
        else
        {{
            rest_n = 0.0;
            if (dry_n == 0)
            {{
                if (ea_type != 6)
                {{
                    clear_dry_a();
                }}
                if (eb_type != 6)
                {{
                    clear_dry_b();
                }}
            }}
            if (dry_n < {ref.DRY_WARM})
            {{
                dry_n = dry_n + 1;
                mi_go = 100.0;
            }}
        }}

        // smoothing: three one-poles of {ref.SMOOTH * 1000:g} ms (Bitwig steps automation every 128-512 samples)
{"".join(f"        {p}1 = {p}1 + sm_a * ({v} - {p}1);{chr(10)}        {p}2 = {p}2 + sm_a * ({p}1 - {p}2);{chr(10)}        {p}3 = {p}3 + sm_a * ({p}2 - {p}3);{chr(10)}" for p, v in (("sd", "dr_in"), ("sb", "bi_in"), ("st", "to_in"), ("sm", "mi_go"), ("so", "ou_in")))}        // coefficients only when their control moved
        if (sd3 != c_drive)
        {{
            c_drive = sd3;
            dgain = exp(sd3 * 0.11512925464970229);
            ag_top = {fx(ref.AG_TOP)} / fmin(dgain, 1.0);   // the boost cap grows by however far Drive is below 0 dB
            hf_a = 1.0 - exp(-6.283185307179586 * fmin(20000.0 * exp(-0.0192540644 * sd3), 0.45 * sr) / sr);
        }}
        if (st3 != c_tone)
        {{
            c_tone = st3;
            tone_lo = exp((0.0 - st3) * 0.5 * 0.11512925464970229);
            tone_hi = exp(st3 * 0.5 * 0.11512925464970229);
        }}
        if (so3 != c_out)
        {{
            c_out = so3;
            out_lin = exp(so3 * 0.11512925464970229);
        }}
        f32 bias_v = 0.5 * sb3;
        f32 mx = sm3 * 0.01;

        // Type or Quality changed (and no crossfade running): set up the other engine from cleared state and fade to it
        i32 cur_type = ea_type;
        i32 cur_q = ea_q;
        if (act == 1)
        {{
            cur_type = eb_type;
            cur_q = eb_q;
        }}
        if ((rtype != cur_type || rq != cur_q) && xf >= {ref.XF})
        {{
            if (act == 0)
            {{
                clear_b();
                eb_type = rtype;
                eb_q = rq;
                eb_tab = tab_of(rtype);
                act = 1;
            }}
            else
            {{
                clear_a();
                ea_type = rtype;
                ea_q = rq;
                ea_tab = tab_of(rtype);
                act = 0;
            }}
            xf = 0;
        }}

{pre_decl}{engines}
        f32 wet_l = a_wet[0];
        f32 wet_r = a_wet[1];
        f32 dry_l = a_dry[0];
        f32 dry_r = a_dry[1];
        f32 ow_l = b_wet[0];
        f32 ow_r = b_wet[1];
        f32 od_l = b_dry[0];
        f32 od_r = b_dry[1];
        if (act == 1)
        {{
            wet_l = b_wet[0];
            wet_r = b_wet[1];
            dry_l = b_dry[0];
            dry_r = b_dry[1];
            ow_l = a_wet[0];
            ow_r = a_wet[1];
            od_l = a_dry[0];
            od_r = a_dry[1];
        }}
        if (xf < {ref.XF})
        {{
            f32 xw = cast(xf + 1, f32) / {fx(ref.XF)};
            wet_l = ow_l + xw * (wet_l - ow_l);
            wet_r = ow_r + xw * (wet_r - ow_r);
            dry_l = od_l + xw * (dry_l - od_l);
            dry_r = od_r + xw * (dry_r - od_r);
            xf = xf + 1;
        }}

        // Tone: tilt around 1 kHz (negative darker, positive brighter)
        lp_l = lp_l + tone_a * (wet_l - lp_l);
        lp_r = lp_r + tone_a * (wet_r - lp_r);
        f32 tw_l = lp_l * tone_lo + (wet_l - lp_l) * tone_hi;
        f32 tw_r = lp_r * tone_lo + (wet_r - lp_r) * tone_hi;
        // Auto Gain: the wet level matched to the input's ({fx(ref.AG_TIME)} s RMS followers, at most +24 dB over the Drive's cut)
        ag_in = ag_in + ag_a * (0.5 * (x0 * x0 + x1 * x1) - ag_in);
        ag_out = ag_out + ag_a * (0.5 * (tw_l * tw_l + tw_r * tw_r) - ag_out);
        if (p_ag)
        {{
            f32 agg = fmin(ag_top, sqrt(ag_in / fmax(ag_out, 0.000000000001)));
            tw_l = tw_l * agg;
            tw_r = tw_r * agg;
        }}
        // safety: untouched to +6 dBFS, then tanh towards +12
        f32 sa_l = fabs(tw_l);
        if (sa_l > {fx(ref.KNEE)})
        {{
            f32 se_l = exp(2.0 * fmin((sa_l - {fx(ref.KNEE)}) / {fx(ref.CEIL - ref.KNEE)}, 10.0));
            f32 sv_l = {fx(ref.KNEE)} + {fx(ref.CEIL - ref.KNEE)} * (se_l - 1.0) / (se_l + 1.0);
            if (tw_l < 0.0)
            {{
                sv_l = 0.0 - sv_l;
            }}
            tw_l = sv_l;
        }}
        f32 sa_r = fabs(tw_r);
        if (sa_r > {fx(ref.KNEE)})
        {{
            f32 se_r = exp(2.0 * fmin((sa_r - {fx(ref.KNEE)}) / {fx(ref.CEIL - ref.KNEE)}, 10.0));
            f32 sv_r = {fx(ref.KNEE)} + {fx(ref.CEIL - ref.KNEE)} * (se_r - 1.0) / (se_r + 1.0);
            if (tw_r < 0.0)
            {{
                sv_r = 0.0 - sv_r;
            }}
            tw_r = sv_r;
        }}
        f32 o_l = (dry_l * (1.0 - mx) + tw_l * mx) * out_lin;
        f32 o_r = (dry_r * (1.0 - mx) + tw_r * mx) * out_lin;
        f32<> y = <o_l, o_r>;
        out = y;

        // meters and display (log10 every {DISPLAY_EVERY} samples)
        meter_l = fmax(fabs(o_l), meter_l * meter_k);
        meter_r = fmax(fabs(o_r), meter_r * meter_k);
        f32 pin = fmax(fabs(x0), fabs(x1));
        f32 pout = fmax(fabs(o_l), fabs(o_r));
        in_env = fmax(pin, in_env * meter_k);
        f32 hold_len = 5.0 * sr;
        if (pin >= in_pk)
        {{
            in_pk = pin;
            t_in = 0.0;
        }}
        else
        {{
            t_in = t_in + 1.0;
            if (t_in > hold_len)
            {{
                in_pk = in_env;
                t_in = 0.0;
            }}
        }}
        if (pout >= out_pk)
        {{
            out_pk = pout;
            t_out = 0.0;
        }}
        else
        {{
            t_out = t_out + 1.0;
            if (t_out > hold_len)
            {{
                out_pk = fmax(meter_l, meter_r);
                t_out = 0.0;
            }}
        }}
        disp_n = disp_n + 1;
        if (disp_n >= {DISPLAY_EVERY})
        {{
            disp_n = 0;
            ine = fmax(0.0, fmin(1.0, (20.0 * log10(fmax(0.000001, in_env)) + 60.0) / 66.0));
            oute = fmax(0.0, fmin(1.0, (20.0 * log10(fmax(0.000001, fmax(meter_l, meter_r))) + 60.0) / 66.0));
            inp = fmax(0.0, fmin(1.46, (20.0 * log10(fmax(0.000001, in_pk)) + 60.0) / 66.0));
            outp = fmax(0.0, fmin(1.46, (20.0 * log10(fmax(0.000001, out_pk)) + 60.0) / 66.0));
            f32 vu_k = 1.0 - exp(-{fx(DISPLAY_EVERY)} / (0.065 * sr));
            vu_in = vu_in + vu_k * (in_env - vu_in);
            vu_out = vu_out + vu_k * (fmax(meter_l, meter_r) - vu_out);
            // two 12-bit levels, -60..+12 dB, over 2^25 so the float stays under 0.5 (as EB Compressor's packing)
            f32 q_i = floor(fmax(0.0, fmin(1.0, (20.0 * log10(fmax(0.000001, vu_in)) + 60.0) / 72.0)) * 4095.0 + 0.5);
            f32 q_o = floor(fmax(0.0, fmin(1.0, (20.0 * log10(fmax(0.000001, vu_out)) + 60.0) / 72.0)) * 4095.0 + 0.5);
            vu_pack = (q_i * 4096.0 + q_o) / 33554432.0;
        }}
        // Type and mix share a lane: floor(lane * 16) = type, fract(lane * 16) = mix.
        f32 tm = (cast(rtype, f32) + mi_in * 0.01 * 0.99) / 16.0;
        display = <(dr_in + 36.0) / 72.0, (bi_in + 1.0) * 0.5, tm, ine>;
        display2 = <oute, inp, outp, vu_pack>;
    }}
}}
"""
    (HERE / "saturation.nitro").write_text(src)
    print(f"wrote saturation.nitro ({src.count(chr(10))} lines)")


if __name__ == "__main__":
    main()
