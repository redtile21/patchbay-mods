"""Generate clipper.nitro from ref.py's constants (the model test_dsp.py checks): edit ref.py or this file, not
clipper.nitro. (0.9's clipper.nitro was written by hand.)

Run: uv run -q --with numpy --with scipy python gen.py

The Nitro mirrors ref.process with two engines, A and B, each a whole Quality path for both channels (the half-bands,
ADAA1, the EQ, and the dry path Delta uses, which shares the upsampler). One plays; a Quality change sets up the other from cleared state and
crossfades to it over ref.XF samples (EB Saturation 1.0's engines).
"""
from __future__ import annotations

import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "common"))
import halfband as hb  # noqa: E402

import ref  # noqa: E402

V = "f32<2>"          # left and right together through the half-bands and the EQ; the curve takes each channel
I = "        "
J = I + "    "
MAGIC = 715345
DISPLAY_EVERY = 32    # the meters' and gain change's log10: every 32 samples (held between)


def fx(v):
    """A literal in fixed point (Bitwig 6.1 Nitro rejects scientific notation, NITRO003)."""
    s = f"{abs(float(v)):.17f}".rstrip("0")
    s = s + "0" if s.endswith(".") else s
    return ("-" if v < 0 else "") + s


def lin(terms):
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


STATE_F = ["wp", "dp"] + [f"wz{i}" for i in range(6)] + [f"dz{i}" for i in range(6)]
HB_STATES = [("wu0", 0), ("wu1", 1), ("wd1", 1), ("wd0", 0), ("dd1", 1), ("dd0", 0)]


def ec_decl(P):
    return ("".join(f"    {V} {P}{v} = 0.0;\n" for v in STATE_F)
            + "".join(hb.decl(f"{P}{s}", V, stage_coefs(st)) for s, st in HB_STATES))


def ec_clear(P, ind):
    return ("".join(f"{ind}{P}{v} = 0.0;\n" for v in STATE_F)
            + "".join(hb.reset(f"{P}{s}", ind, stage_coefs(st)) for s, st in HB_STATES))


def eq_code(P, which, res, q, out, ind):
    taps = ref.EQ[q]
    regs = [f"{P}{which}z{i}" for i in range(len(taps) - 1)]
    code = f"{ind}{out} = " + lin([(taps[0], res)] + list(zip(taps[1:], regs))) + ";\n"
    code += "".join(f"{ind}{regs[i]} = {regs[i - 1]};\n" for i in range(len(regs) - 1, 0, -1))
    code += f"{ind}{regs[0]} = {res};\n"
    return code


def up_path(P, q, src, ind):
    """Quality q's oversampled input: (code, the samples). The wet and the dry path share it."""
    T = f"{P}q{q}"
    code = hb.up(f"{P}wu0", src, ind, V, f"{T}u0", stage_coefs(0))
    samples = [f"{T}u0_e", f"{T}u0_o"]
    if q == 1:
        new = []
        for j, v in enumerate(samples):
            code += hb.up(f"{P}wu1", v, ind, V, f"{T}u1{j}", stage_coefs(1))
            new += [f"{T}u1{j}_e", f"{T}u1{j}_o"]
        samples = new
    return code, samples


def down_path(P, q, samples, which, shaped, ind):
    """Shaped and back at the base rate, for the wet (which='w') or dry ('d') path. shaped(samples) -> (code, outs)."""
    T = f"{P}q{q}{which}"
    code, samples = shaped(samples)
    if q == 1:
        code += hb.down(f"{P}{which}d1", samples[0], samples[1], ind, V, f"{T}d10", stage_coefs(1))
        code += hb.down(f"{P}{which}d1", samples[2], samples[3], ind, V, f"{T}d11", stage_coefs(1))
        samples = [f"{T}d10", f"{T}d11"]
    code += hb.down(f"{P}{which}d0", samples[0], samples[1], ind, V, f"{T}d0", stage_coefs(0))
    return code, f"{T}d0"


def adaa_shaped(P, q):
    def f(samples):
        code, outs = "", []
        for i, v in enumerate(samples):
            y = f"{P}q{q}y{i}"
            lr = ", ".join(f"ad1({v}[{k}], {P}wp[{k}], cl_c, cl_t, cl_w)" for k in (0, 1))
            code += f"{J}{V} {y} = <{lr}>;\n{J}{P}wp = {v};\n"
            outs.append(y)
        return code, outs
    return f


def mean_shaped(P, q):
    def f(samples):
        code, outs = "", []
        for i, v in enumerate(samples):
            y = f"{P}q{q}m{i}"
            code += f"{J}{V} {y} = 0.5 * ({v} + {P}dp);\n{J}{P}dp = {v};\n"
            outs.append(y)
        return code, outs
    return f


def engine(e, xin):
    """Engine e ('a'/'b'), both channels: sets {P}wet and {P}dry."""
    P = f"{e}_"
    E = f"e{e}_"
    c = f"{I}// ---- engine {e.upper()}\n"
    for q in (0, 1):
        ucode, samples = up_path(P, q, xin, J)
        wcode, wres = down_path(P, q, samples, "w", adaa_shaped(P, q), J)
        dcode, dres = down_path(P, q, samples, "d", mean_shaped(P, q), J)
        c += f"{I}if ({E}q == {q})\n{I}{{\n{ucode}{wcode}{eq_code(P, 'w', wres, q, f'{P}wet', J)}"
        c += f"{dcode}{eq_code(P, 'd', dres, q, f'{P}dry', J)}{I}}}\n"
    return c


def main():
    decl = "".join(ec_decl(f"{e}_") for e in "ab")
    clear_funcs = "".join(f"    void clear_{e}()\n    {{\n" + ec_clear(f"{e}_", I) + "    }\n\n"
                          for e in "ab")
    pre_decl = "".join(f"{I}{V} {e}_wet = 0.0;\n{I}{V} {e}_dry = 0.0;\n" for e in "ab")
    engines = "".join(f"{I}if (act == {i} || xf < {ref.XF})\n{I}{{\n" + engine(e, "vt") + f"{I}}}\n" for i, e in enumerate("ab"))
    smooth_vars = (("si", "ing_in"), ("sc", "cdb_in"), ("ss", "soft_in"), ("st", "tl_in"))
    tol = fx(ref.ADAA_TOL)
    src = f"""// GENERATED by gen.py from ref.py (the model test_dsp.py checks): edit those, not this file.
// EB Clipper 1.0: always oversampled (Quality off 2x, on 4x: common/halfband.py, the steep design(16, 0.01) first),
// first-order ADAA on the clip curve (its integral over each step from differences, so f32 stays precise), the dry
// path (Delta) through the same mean, EQ and half-bands; about {ref.LATENCY} samples at both Qualities, declared to Bitwig.
// Input, Ceiling, Softness and Tilt smoothed; Quality changes crossfade.
component eb_clipper
{{
    audio_inport in;
    audio_inport f32 input_gain = 0.0;
    audio_inport f32 ceiling = -1.0;
    audio_inport f32 softness = 30.0;
    audio_inport f32 tilt = 0.0;
    value_inport bool delta;
    value_inport bool auto_gain;
    value_inport bool oversampling;

    audio_outport out;
    audio_outport f32<4> display;
    audio_outport f32<4> display2;

    i32 runtime_magic = 0;
    f32 srinit = 0.0;
    i32 ea_q = 0;
    i32 eb_q = 0;
    i32 act = 0;
    i32 xf = {ref.XF};
{decl}
    // smoothing (three one-poles each), cached values, tilt filters, meters
    f32 sm_a = 0.0;
{"".join(f"    f32 {p}{k} = 0.0;{chr(10)}" for p, _ in smooth_vars for k in (1, 2, 3))}    f32 c_ing = -1000.0;
    f32 c_cdb = -1000.0;
    f32 c_soft = -1000.0;
    f32 c_tl = -1000.0;
    f32 gin = 1.0;
    f32 mk_ag = 1.0;
    f32 cl_c = 1.0;
    f32 cl_t = 1.0;
    f32 cl_w = 0.0;
    f32 tilt_k = 0.0;
    f32 pb0 = 1.0;
    f32 pb1 = 0.0;
    f32 pa1 = 0.0;
    f32 qb0 = 1.0;
    f32 qb1 = 0.0;
    f32 qa1 = 0.0;
    f32 zpre_l = 0.0;
    f32 zpre_r = 0.0;
    f32 zpost_l = 0.0;
    f32 zpost_r = 0.0;
    f32 meter_k = 0.9998;
    f32 in_env = 0.0;
    f32 out_env = 0.0;
    f32 in_pk = 0.0;
    f32 out_pk = 0.0;
    f32 t_in = 0.0;
    f32 t_out = 0.0;
    f32 gi_blk = 0.0;
    f32 go_blk = 0.0;
    f32 zdry_l = 0.0;
    f32 zdry_r = 0.0;
    f32 gr_now = 0.0;
    f32 gr_pk = 0.0;
    f32 t_gr = 0.0;
    f32 t_disp = 0.0;
    f32 disp_gr = 0.0;
    i32 disp_n = 0;
    f32 ine = 0.0;
    // the meter needles: the levels smoothed as a VU meter, 99 % in 300 ms, once a display block (display only)
    f32 vu_in = 0.0;
    f32 vu_out = 0.0;
    f32 vu_pack = 0.0;
    f32 oute = 0.0;
    f32 inp = 0.0;
    f32 outp = 0.0;

    f32 dbgain(f32 v)
    {{
        return exp(v * 0.11512925464970229);
    }}
    f32 bound(f32 v, f32 lo, f32 hi)
    {{
        return fmax(lo, fmin(hi, v));
    }}
    f32 todb(f32 v)
    {{
        return 20.0 * log10(fmax(0.000001, v));
    }}

    // ref.log1p_: the series below {fx(ref.LOG1P_SERIES)} (log(1 + z) loses the small z there)
    f32 l1p(f32 z)
    {{
        f32 r = 0.0;
        if (z < {fx(ref.LOG1P_SERIES)})
        {{
            r = z - z * z / 2.0 + z * z * z / 3.0 - z * z * z * z / 4.0;
        }}
        else
        {{
            r = log(1.0 + z);
        }}
        return r;
    }}

    // the curve (ref.curve): linear to the knee t, then c - w^2 / (w + |v| - t) towards the ceiling c, w = c - t
    f32 clipf(f32 v, f32 c, f32 t, f32 w)
    {{
        f32 a = fabs(v);
        f32 r = a;
        if (a > t)
        {{
            r = c - w * w / (w + a - t);
        }}
        r = fmin(r, c);
        if (v < 0.0)
        {{
            r = 0.0 - r;
        }}
        return r;
    }}

    // the curve's integral over [a, b], t <= a <= b (ref._pos)
    f32 posint(f32 a, f32 b, f32 c, f32 t, f32 w)
    {{
        f32 r = c * (b - a);
        if (w > {fx(ref.HARD_W)})
        {{
            r = r - w * w * l1p((b - a) / (w + a - t));
        }}
        return r;
    }}

    // the curve's integral over [lo, hi], lo <= hi, piece by piece (ref.integral)
    f32 integ(f32 lo, f32 hi, f32 c, f32 t, f32 w)
    {{
        f32 s = 0.0;
        f32 nb = fmin(hi, 0.0 - t);
        if (lo < nb)
        {{
            s = s - posint(fmax(0.0 - nb, t), fmax(0.0 - lo, t), c, t, w);
        }}
        f32 ma = fmax(lo, 0.0 - t);
        f32 mb = fmin(hi, t);
        if (ma < mb)
        {{
            s = s + (mb - ma) * (mb + ma) * 0.5;
        }}
        if (hi > t)
        {{
            s = s + posint(fmax(lo, t), hi, c, t, w);
        }}
        return s;
    }}

    // first-order ADAA (ref.adaa1): the curve's mean over the step from p to u; tiny steps take the midpoint
    f32 ad1(f32 u, f32 p, f32 c, f32 t, f32 w)
    {{
        f32 lo = fmin(p, u);
        f32 hi = fmax(p, u);
        f32 d = hi - lo;
        f32 r = 0.0;
        if (d >= {tol})
        {{
            r = integ(lo, hi, c, t, w) / d;
        }}
        else
        {{
            r = clipf(0.5 * (p + u), c, t, w);
        }}
        return r;
    }}

{clear_funcs}    reset
    {{
        runtime_magic = 0;
    }}

    process
    {{
        f32<> xin = in;
        f32 p_ing = input_gain;     // ports are read once (patchbay-mods docs)
        f32 p_ceil = ceiling;
        f32 p_soft = softness;
        f32 p_tilt = tilt;
        bool p_delta = delta;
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
        f32 sr = EC.samplerate;
        i32 rq = 0;
        if (p_os)
        {{
            rq = 1;
        }}
        f32 ing_in = bound(p_ing, -24.0, 24.0);
        f32 cdb_in = bound(p_ceil, -12.0, 0.0);
        f32 soft_in = bound(p_soft, 0.0, 100.0);
        f32 tl_in = bound(p_tilt, -12.0, 12.0);
        if (runtime_magic != {MAGIC} || sr != srinit)
        {{
            runtime_magic = {MAGIC};
            srinit = sr;
            sm_a = 1.0 - exp(-1.0 / ({fx(ref.SMOOTH)} * sr));
            meter_k = exp(-1.0 / ({fx(ref.METER_TAU)} * sr));
            tilt_k = sin(3.141592653589793 * {fx(ref.TILT_HZ)} / sr) / cos(3.141592653589793 * {fx(ref.TILT_HZ)} / sr);
            clear_a();
            clear_b();
            ea_q = rq;
            act = 0;
            xf = {ref.XF};
            zpre_l = 0.0;
            zpre_r = 0.0;
            zpost_l = 0.0;
            zpost_r = 0.0;
{"".join(f"            {p}{k} = {v};{chr(10)}" for p, v in smooth_vars for k in (1, 2, 3))}            c_ing = -1000.0;
            c_cdb = -1000.0;
            c_soft = -1000.0;
            c_tl = -1000.0;
            in_env = 0.0;
            vu_in = 0.0;
            vu_out = 0.0;
            vu_pack = 0.0;
            out_env = 0.0;
            in_pk = 0.0;
            out_pk = 0.0;
            t_in = 0.0;
            t_out = 0.0;
            gi_blk = 0.0;
            go_blk = 0.0;
            zdry_l = 0.0;
            zdry_r = 0.0;
            gr_now = 0.0;
            gr_pk = 0.0;
            t_gr = 0.0;
            t_disp = 0.0;
            disp_gr = 0.0;
            disp_n = 0;
        }}

        // smoothing: three one-poles of {ref.SMOOTH * 1000:g} ms (Bitwig steps automation every 128-512 samples)
{"".join(f"        {p}1 = {p}1 + sm_a * ({v} - {p}1);{chr(10)}        {p}2 = {p}2 + sm_a * ({p}1 - {p}2);{chr(10)}        {p}3 = {p}3 + sm_a * ({p}2 - {p}3);{chr(10)}" for p, v in smooth_vars)}        // values only when their control moved
        if (si3 != c_ing)
        {{
            c_ing = si3;
            gin = dbgain(si3);
            mk_ag = dbgain(0.0 - si3);
        }}
        if (sc3 != c_cdb || ss3 != c_soft)
        {{
            c_cdb = sc3;
            c_soft = ss3;
            cl_c = dbgain(sc3);
            cl_t = cl_c * (1.0 - 0.75 * ss3 * 0.01);
            cl_w = cl_c - cl_t;
        }}
        if (st3 != c_tl)
        {{
            c_tl = st3;
            // H(s) = gh (s + q) / (s + p) with s in units of 1 kHz, p = gh = 10^(tilt / 40), q = 1 / p; bilinear
            f32 gh = dbgain(0.5 * st3);
            f32 qq = 1.0 / gh;
            f32 dp = 1.0 + gh * tilt_k;
            f32 dq = 1.0 + qq * tilt_k;
            pb0 = gh * dq / dp;
            pb1 = gh * (qq * tilt_k - 1.0) / dp;
            pa1 = (gh * tilt_k - 1.0) / dp;
            qb0 = dp / (gh * dq);
            qb1 = (gh * tilt_k - 1.0) / (gh * dq);
            qa1 = (qq * tilt_k - 1.0) / dq;
        }}

        f32 v_l = xin[0] * gin;
        f32 v_r = xin[1] * gin;
        // Tilt before the clipper
        f32 vt_l = pb0 * v_l + zpre_l;
        zpre_l = pb1 * v_l - pa1 * vt_l;
        f32 vt_r = pb0 * v_r + zpre_r;
        zpre_r = pb1 * v_r - pa1 * vt_r;
        f32<> vt = <vt_l, vt_r>;

        // Quality changed (and no crossfade running): set up the other engine from cleared state and fade to it
        i32 cur_q = ea_q;
        if (act == 1)
        {{
            cur_q = eb_q;
        }}
        if (rq != cur_q && xf >= {ref.XF})
        {{
            if (act == 0)
            {{
                clear_b();
                eb_q = rq;
                act = 1;
            }}
            else
            {{
                clear_a();
                ea_q = rq;
                act = 0;
            }}
            xf = 0;
        }}

{pre_decl}{engines}
        f32 yc_l = a_wet[0];
        f32 yc_r = a_wet[1];
        f32 vd_l = a_dry[0];
        f32 vd_r = a_dry[1];
        f32 ow_l = b_wet[0];
        f32 ow_r = b_wet[1];
        f32 od_l = b_dry[0];
        f32 od_r = b_dry[1];
        if (act == 1)
        {{
            yc_l = b_wet[0];
            yc_r = b_wet[1];
            vd_l = b_dry[0];
            vd_r = b_dry[1];
            ow_l = a_wet[0];
            ow_r = a_wet[1];
            od_l = a_dry[0];
            od_r = a_dry[1];
        }}
        if (xf < {ref.XF})
        {{
            f32 xw = cast(xf + 1, f32) / {fx(ref.XF)};
            yc_l = ow_l + xw * (yc_l - ow_l);
            yc_r = ow_r + xw * (yc_r - ow_r);
            vd_l = od_l + xw * (vd_l - od_l);
            vd_r = od_r + xw * (vd_r - od_r);
            xf = xf + 1;
        }}

        // the Tilt undone
        f32 y_l = qb0 * yc_l + zpost_l;
        zpost_l = qb1 * yc_l - qa1 * y_l;
        f32 y_r = qb0 * yc_r + zpost_r;
        zpost_r = qb1 * yc_r - qa1 * y_r;
        // and on the dry path, which takes the wet path's oversampled input (tilted): Delta compares the two untilted
        f32 dry_l = qb0 * vd_l + zdry_l;
        zdry_l = qb1 * vd_l - qa1 * dry_l;
        f32 dry_r = qb0 * vd_r + zdry_r;
        zdry_r = qb1 * vd_r - qa1 * dry_r;
        f32 mk = 1.0;
        if (p_ag)
        {{
            mk = mk_ag;
        }}
        f32 o_l = y_l * mk;
        f32 o_r = y_r * mk;
        if (p_delta)
        {{
            o_l = (dry_l - y_l) * mk;
            o_r = (dry_r - y_r) * mk;
        }}
        f32<> yo = <o_l, o_r>;
        out = yo;

        // Meters: decaying envelopes, five-second peak holds, the gain change held for the number. The log10s and
        // the gain change's hold run every {DISPLAY_EVERY} samples, on the block's largest change.
        f32 pin = fmax(fabs(v_l), fabs(v_r));
        f32 pout = fmax(fabs(o_l), fabs(o_r));
        in_env = fmax(pin, in_env * meter_k);
        out_env = fmax(pout, out_env * meter_k);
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
                out_pk = out_env;
                t_out = 0.0;
            }}
        }}
        // The gain change compares the block peaks of the clipper's output with what it would be unclipped: the dry path, still
        // tilted (the same up / down filters and EQ, so the same delay and ripple). Below the knee the two are equal. (The raw input against the output read up to 6 dB on drums from the filters' smearing alone.)
        gi_blk = fmax(gi_blk, fmax(fabs(vd_l), fabs(vd_r)));
        go_blk = fmax(go_blk, fmax(fabs(yc_l), fabs(yc_r)));
        disp_n = disp_n + 1;
        if (disp_n >= {DISPLAY_EVERY})
        {{
            disp_n = 0;
            gr_now = fmax(0.0, todb(gi_blk) - todb(go_blk));
            if (gi_blk < 0.000001)
            {{
                gr_now = 0.0;
            }}
            gi_blk = 0.0;
            go_blk = 0.0;
            f32 blk_hold = hold_len / {fx(DISPLAY_EVERY)};
            if (gr_now >= gr_pk)
            {{
                gr_pk = gr_now;
                t_gr = 0.0;
            }}
            else
            {{
                t_gr = t_gr + 1.0;
                if (t_gr > blk_hold)
                {{
                    gr_pk = gr_now;
                    t_gr = 0.0;
                }}
            }}
            t_disp = t_disp + 1.0;
            if (t_disp > sr / {fx(DISPLAY_EVERY)})
            {{
                disp_gr = gr_pk;
                t_disp = 0.0;
            }}
            ine = bound((todb(in_env) + 30.0) / 36.0, 0.0, 1.0);
            oute = bound((todb(out_env) + 30.0) / 36.0, 0.0, 1.0);
            inp = bound((todb(in_pk) + 30.0) / 36.0, 0.0, 1.84);
            outp = bound((todb(out_pk) + 30.0) / 36.0, 0.0, 1.84);
            f32 vu_k = 1.0 - exp(-{fx(DISPLAY_EVERY)} / (0.065 * sr));
            vu_in = vu_in + vu_k * (in_env - vu_in);
            vu_out = vu_out + vu_k * (out_env - vu_out);
            // two 12-bit levels, -60..+12 dB, over 2^25 so the float stays under 0.5 (as EB Compressor's packing)
            f32 q_i = floor(bound((todb(vu_in) + 60.0) / 72.0, 0.0, 1.0) * 4095.0 + 0.5);
            f32 q_o = floor(bound((todb(vu_out) + 60.0) / 72.0, 0.0, 1.0) * 4095.0 + 0.5);
            vu_pack = (q_i * 4096.0 + q_o) / 33554432.0;
        }}
        f32 gr_i = floor(bound(gr_now / 12.0, 0.0, 1.0) * 240.0 + 0.5);
        f32 gh_i = floor(bound(disp_gr / 12.0, 0.0, 1.0) * 240.0 + 0.5);
        f32 gr_code = (gr_i * 256.0 + gh_i) / 65536.0;
        display = <vu_pack, (cdb_in + 12.0) / 12.0, soft_in * 0.01, ine>;
        display2 = <gr_code, oute, inp, outp>;
    }}
}}
"""
    (HERE / "clipper.nitro").write_text(src)
    print(f"wrote clipper.nitro ({src.count(chr(10))} lines)")


if __name__ == "__main__":
    main()
