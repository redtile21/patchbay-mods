"""Writes the Visualizer's shaders (*.sksl) from the parts below. Colours mean the same everywhere: `heat` is level
(dark blue quiet, teal, yellow, red loud), `phase` is stereo (green mono, yellow one-sided or unrelated, red out of
phase), and in the native waveform red, green and blue are low, mid and high pitch. Run after any edit."""
import math
from pathlib import Path

HERE = Path(__file__).resolve().parent
GROUPS, COLS, TRAILS = 6, 10, 6   # spectrogram tiles: groups of 12 bands, columns of 8 steps; trail units (18 points)
TILE_W, TILE_H = 5, 7        # a spectrogram tile in grid units (4 design units each); drawn one unit larger all round
W, H = 204, 184              # a display's 51 x 46 grid units in design units
DIGIT = (HERE / "parts_digit.txt").read_text()      # digit()
LABEL = (HERE / "parts_label.txt").read_text()      # glyph(), flabel()
UH = "uniform float4 audioHigh;\n"
U = "uniform float4 audioLow;\nuniform float4 audioMedium;\n"
HEAT = """float3 heat(float t) {
    float3 c = mix(float3(.060, .064, .085), float3(.16, .20, .46), smoothstep(0., .25, t));
    c = mix(c, float3(.12, .56, .62), smoothstep(.22, .50, t));
    c = mix(c, float3(.93, .79, .30), smoothstep(.47, .76, t));
    return mix(c, float3(.98, .30, .18), smoothstep(.76, 1., t));
}
"""
PHASE = """float3 phase(float t) {
    float3 c = mix(float3(.30, .82, .50), float3(.95, .80, .30), smoothstep(.12, .5, t));
    return mix(c, float3(.96, .30, .20), smoothstep(.5, .85, t));
}
"""
P = f"    float2 p = fragCoord / iResolution.xy * float2({W}., {H}.);\n"

# ---- spectrum: what lies over Bitwig's own spectrum
GLOW = f"""// EB Visualizer: over the native spectrum, each frequency's level as colour rising from the bottom, and the strongest
// tone (40 Hz to 5 kHz) as a mark and a readout: note (Bitwig's octaves, C3 is middle C) and Hz. From spectro.nitro:
// four 5-bit levels a lane; lanes 0-3 also hold a nibble each of the note in cents.
{U}
{DIGIT}{LABEL}{HEAT}
float lane(int i) {{
    if (i == 0) return audioLow.x;
    if (i == 1) return audioLow.y;
    if (i == 2) return audioLow.z;
    if (i == 3) return audioLow.w;
    if (i == 4) return audioMedium.x;
    if (i == 5) return audioMedium.y;
    if (i == 6) return audioMedium.z;
    return audioMedium.w;
}}
float nibble(float v) {{ return floor(v * 16. + .00001); }}
float level(int b) {{
    int w = b / 4;
    int d = b - 4 * w;
    float v = floor(lane(w) * 16777216. + .5);
    float s = d == 0 ? 1. : (d == 1 ? 32. : (d == 2 ? 1024. : 32768.));
    float c = floor(v / s);
    return (c - 32. * floor(c / 32.)) / 31.;
}}

half4 main(float2 fragCoord) {{
{P}    float b = clamp(p.x / {W}. * 32. - .5, 0., 31.);
    int i = int(floor(b));
    int j = i < 31 ? i + 1 : 31;
    float l = mix(level(i), level(j), fract(b));
    float rise = p.y / {H}.;
    float a = smoothstep(.04, .5, l) * (.04 + .52 * rise * rise);
    float3 col = heat(l);
    float note = nibble(audioLow.x) + 16. * (nibble(audioLow.y) + 16. * (nibble(audioLow.z) + 16. * nibble(audioLow.w)));
    if (note > 0.) {{
        float x = (note * .01 - 15.) / 120. * {W}.;
        float m = 1. - smoothstep(.4, 1., abs(p.x - x));
        m *= step({H}. - 30., p.y) * .8;
        float tri = abs(p.x - x) + ({H}. - p.y);
        m = max(m, 1. - smoothstep(4., 5., tri));
        float semi = floor(note * .01 + .5);
        float oct = floor(semi / 12.);
        float k = semi - 12. * oct;
        float sharp = (k == 1. || k == 3. || k == 6. || k == 8. || k == 10.) ? 1. : 0.;
        float n = k - sharp;
        float c = n == 0. ? 3. : (n == 2. ? 4. : (n == 4. ? 5. : (n == 5. ? 6. : (n == 7. ? 7. : (n == 9. ? 1. : 2.)))));
        float lit = letter((p - float2(138., 21.)) / 5.5, c);
        if (c == 2.) {{   // the frame's letters have no B
            float2 q = (p - float2(138., 21.)) / 5.5;
            float d = min(min(sdseg(q, float2(.08, .05), float2(.08, 1.95)), sdseg(q, float2(.08, .05), float2(.6, .05))),
                          min(sdseg(q, float2(.6, .05), float2(.85, .3)), sdseg(q, float2(.85, .3), float2(.85, .7))));
            d = min(d, min(sdseg(q, float2(.85, .7), float2(.6, .95)), sdseg(q, float2(.08, .95), float2(.6, .95))));
            d = min(d, min(sdseg(q, float2(.6, .95), float2(.95, 1.25)), sdseg(q, float2(.95, 1.25), float2(.95, 1.65))));
            d = min(d, min(sdseg(q, float2(.95, 1.65), float2(.65, 1.95)), sdseg(q, float2(.65, 1.95), float2(.08, 1.95))));
            lit = max(lit, 1. - smoothstep(.09, .18, d));
        }}
        if (sharp > .5) {{
            float2 q = (p - float2(145.5, 21.)) / 4.;
            float d = min(min(sdseg(q, float2(.35, 0.), float2(.25, 1.5)), sdseg(q, float2(.8, 0.), float2(.7, 1.5))),
                          min(sdseg(q, float2(.05, .5), float2(1.05, .5)), sdseg(q, float2(0., 1.), float2(1., 1.))));
            lit = max(lit, 1. - smoothstep(.09, .18, d));
        }}
        float o = oct - 2.;
        if (o < 0.) lit = max(lit, 1. - smoothstep(.5, .9, sdseg(p, float2(151., 27.), float2(153., 27.))));
        lit = max(lit, digit((p - float2(o < 0. ? 155. : 151., 21.)) / 5.5, abs(o)));
        float hz = floor(440. * pow(2., (note * .01 - 69.) / 12.) + .5);
        float at = 189.;
        for (int g = 0; g < 4; g++) {{
            if (hz < .5) break;
            float q10 = floor(hz / 10.);
            lit = max(lit, digit((p - float2(at, 23.)) / 4., hz - 10. * q10));
            hz = q10;
            at -= 6.;
        }}
        col = mix(col, float3(.95, .96, .98), max(m, lit));
        a = max(a, max(m, lit));
    }}
    return half4(half3(col * a), half(a));
}}
"""

# ---- spectrogram
SONO = f"""// EB Visualizer spectrogram: one tile, 12 bands by 8 columns (sono*.nitro). All tiles run this one shader, each in a
// rectangle one grid unit larger than itself, so their edge cells blend into the neighbours' (polarity's Sonogram): tiles
// paint newest columns first, low bands first, so each covers just its share of what lies below.
{U}{UH}
{HEAT}
float word(int i) {{
    if (i < 4) return i == 0 ? audioLow.x : (i == 1 ? audioLow.y : (i == 2 ? audioLow.z : audioLow.w));
    if (i < 8) return i == 4 ? audioMedium.x : (i == 5 ? audioMedium.y : (i == 6 ? audioMedium.z : audioMedium.w));
    return i == 8 ? audioHigh.x : (i == 9 ? audioHigh.y : (i == 10 ? audioHigh.z : audioHigh.w));
}}
float place(int a) {{
    if (a < 4) return a == 0 ? 1. : (a == 1 ? 1. / 8. : (a == 2 ? 1. / 64. : 1. / 512.));
    return a == 4 ? 1. / 4096. : (a == 5 ? 1. / 32768. : (a == 6 ? 1. / 262144. : 1. / 2097152.));
}}
float2 row(int band, float2 at) {{
    float w = max(0., abs(word(band)) - 1.);
    float2 v = floor(w * at);
    return (v - 8. * floor(v * .125)) / 7.;
}}

half4 main(float2 fragCoord) {{
    const float2 TILE = float2({TILE_W}., {TILE_H}.);
    float2 q = fragCoord / iResolution.xy * (TILE + 2.) - 1.;
    float2 local = (TILE - q) / TILE * float2(8., 12.) - .5;
    float2 in_ = clamp(local, float2(0.), float2(7., 11.));
    float2 w = max(float2(0.), 1. - abs(local - in_));
    float share = w.x * w.y;
    if (share <= 0.) return half4(0.);
    float2 f = in_ - floor(in_);
    int a0 = int(floor(in_.x));
    int b0 = int(floor(in_.y));
    float2 at = float2(place(a0), place(a0 < 7 ? a0 + 1 : 7));
    float2 r0 = row(b0, at);
    float2 r1 = row(b0 < 11 ? b0 + 1 : 11, at);
    float l = mix(mix(r0.x, r0.y, f.x), mix(r1.x, r1.y, f.x), f.y);
    float below = (local.x < 0. ? 1. - w.x : 0.) + w.x * clamp(12. - local.y, 0., 1.);
    float alpha = min(1., share / below);
    return half4(half3(heat(l) * alpha), half(alpha));
}}
"""
TOP_, TALL = 4., 4. * TILE_H * GROUPS      # the picture's top and height in design units
LEFT_ = 4.
at_ = lambda hz: TOP_ + TALL * (1 - math.log2(hz / 19.445436) / 10)
AXIS = f"""// EB Visualizer spectrogram: frequency marks over the tiles (19.4 Hz at the bottom to 19.9 kHz at the top) and seconds
// back from now along the bottom.
uniform float4 audioLow;

{DIGIT}{LABEL}
half4 main(float2 fragCoord) {{
{P}    float lit = flabel(p, 23., {at_(100):.2f} - 3., 1., 0., 0., -1.);
    lit = max(lit, flabel(p, 23., {at_(1000):.2f} - 3., 1., 11., -1., -1.));
    lit = max(lit, flabel(p, 23., {at_(10000):.2f} - 3., 1., 0., 11., -1.));
    for (int s = 1; s < 4; s++) {{
        float x = {W}. - 50. * float(s);
        lit = max(lit, digit((p - float2(x - 5., 175.)) / 3.6, float(s)));
        lit = max(lit, letter((p - float2(x + 1., 175.)) / 3.6, 19.));
        lit = max(lit, p.y > 172. && p.y < 174. && abs(p.x - x) < .5 ? 1. : 0.);
    }}
    float a = lit > .5 ? .8 : 0.;
    for (int i = 0; i < 3; i++) {{
        float y = i == 0 ? {at_(100):.2f} : (i == 1 ? {at_(1000):.2f} : {at_(10000):.2f});
        if (p.x > 26.) a = max(a, .13 * (1. - smoothstep(.3, .7, abs(p.y - y))));
    }}
    return half4(half3(float3(.80, .82, .86) * a), half(a));
}}
"""

# ---- level
GRID = f"""// EB Visualizer level history: lines at -6, -12, -24 and -48 dB over the native plots (-60..0 dB) with their numbers,
// and readouts: momentary loudness in its line's blue, the highest peak of the last 5 s in its orange, red from 0 dB.
uniform float4 audioLow;   // levels.nitro's display: z the loudness in LUFS, w the peak in dB

{DIGIT}
float row(float db) {{ return -db / 60. * {H}.; }}
float number(float2 p, float x, float y, float s, float v) {{
    // one decimal, right-aligned at x, with a minus sign below zero
    float t = floor(abs(v) * 10. + .5);
    float lit = digit((p - float2(x - s, y)) / s, t - 10. * floor(t / 10.));
    float2 dot_ = p - float2(x - 1.45 * s, y + 1.9 * s);
    lit = max(lit, 1. - smoothstep(.12 * s, .22 * s, length(dot_)));
    float u = floor(t / 10.);
    float at = x - 2.9 * s;
    for (int i = 0; i < 2; i++) {{
        lit = max(lit, digit((p - float2(at, y)) / s, u - 10. * floor(u / 10.)));
        u = floor(u / 10.);
        at -= 1.4 * s;
        if (u < .5) break;
    }}
    if (v < -.04) lit = max(lit, 1. - smoothstep(.09 * s, .18 * s, sdseg(p, float2(at + .4 * s, y + s), float2(at + s, y + s))));
    return lit;
}}

half4 main(float2 fragCoord) {{
{P}    float a = 0.;
    float3 col = float3(.30, .32, .36);
    for (int i = 0; i < 4; i++) {{
        float db = i == 0 ? 6. : (i == 1 ? 12. : (i == 2 ? 24. : 48.));
        float y = row(-db);
        a = max(a, .55 * step(abs(p.y - y), .45));
        float2 q = (p - float2(190., y - 9.)) / 3.5;
        float tens = floor(db / 10.);
        float t = max(tens > .5 ? digit(q + float2(1.6, 0.), tens) : 0., digit(q, db - 10. * tens));
        if (t > .5) {{ a = .8; col = float3(.50, .52, .56); }}
    }}
    if (audioLow.z > -59.5) {{
        float l = letter((p - float2(8., 158.)) / 4., 12.);
        l = max(l, letter((p - float2(14., 158.)) / 4., 21.));
        l = max(l, letter((p - float2(20., 158.)) / 4., 6.));
        l = max(l, letter((p - float2(26., 158.)) / 4., 19.));
        l = max(l, number(p, 66., 157., 5., audioLow.z));
        if (l > .02) {{ a = max(a, l); col = mix(col, float3(.45, .68, .98), l); }}
    }}
    if (audioLow.w > -59.5) {{
        float k = letter((p - float2(8., 171.)) / 4., 16.);
        k = max(k, letter((p - float2(14., 171.)) / 4., 5.));
        k = max(k, letter((p - float2(20., 171.)) / 4., 1.));
        k = max(k, letter((p - float2(26., 171.)) / 4., 11.));
        k = max(k, number(p, 66., 170., 5., audioLow.w));
        if (k > .02) {{ a = max(a, k); col = mix(col, audioLow.w > -.04 ? float3(.98, .30, .18) : float3(.98, .58, .20), k); }}
    }}
    return half4(half3(col * a), half(a));
}}
"""

# ---- goniometer
R = 78.
SCOPE = f"""// EB Visualizer goniometer, behind the points: the diamond where one side reaches full scale, its axes, and the
// correlation bar (as the band view's). audioLow: correlation, level in dB (gonio.nitro).
uniform float4 audioLow;

{PHASE}
half4 main(float2 fragCoord) {{
{P}    float3 col = float3(.060, .064, .072);
    float2 c = p - float2(102., 84.);
    float edge = abs(c.x) + abs(c.y);
    float tint = edge < {R} ? .05 + .05 * (1. - edge / {R}) : 0.;
    col += tint * phase(abs(c.x) / max(edge, .001));
    if (edge < {R}) {{
        if (abs(c.x) < .4 || abs(c.y) < .4) col = float3(.17, .18, .21);
        if (abs(abs(c.x) - abs(c.y)) < .5) col = float3(.15, .16, .19);
    }}
    col = mix(col, float3(.28, .30, .34), 1. - smoothstep(.4, 1.1, abs(edge - {R}) * .7071));
    float t = letter((p - float2(50., 34.)) / 5., 12.);
    t = max(t, letter((p - float2(149., 34.)) / 5., 18.));
    col = mix(col, float3(.55, .57, .61), t);
    if (p.y > 172. && p.y < 180. && p.x > 22. && p.x < 182.) {{
        col = float3(.040, .042, .048);
        float x = 102. + clamp(audioLow.x, -1., 1.) * 80.;
        if ((p.x > 102. && p.x < x) || (p.x < 102. && p.x > x)) col = phase(.5 - .5 * audioLow.x);
        if (abs(p.x - 102.) < .5) col = float3(.35, .37, .40);
    }}
    return half4(half3(col), 1.);
}}
"""
TRAIL = """// EB Visualizer goniometer: points @A0@-@A1@ back from now (trail*.nitro) joined by lines, as a beam draws them: green
// upright (mono), red flat (out of phase), fading with age, and thinner light where the beam moves fast.
""" + U + UH + PHASE + """
float2 point(float v) {
    float y = floor(v / 256.);
    return (float2(v - 256. * y, 256. - y) - 128.) / 127. * @R@;
}
float3 three(int g) {
    float2 w = g < 2 ? (g == 0 ? audioLow.xy : audioLow.zw) : (g < 4 ? (g == 2 ? audioMedium.xy : audioMedium.zw)
                                                                     : (g == 4 ? audioHigh.xy : audioHigh.zw));
    w = max(abs(w) - 1., float2(0.));
    float b = floor(w.x / 65536.);
    float c = floor(w.y / 256.);
    return float3(w.x - 65536. * b, b + 256. * (w.y - 256. * c), c);
}

half4 main(float2 fragCoord) {
    float2 p = fragCoord / iResolution.xy * float2(@W@., @H@.) - float2(102., 84.);
    if (audioLow.x == 0. || abs(p.x) + abs(p.y) > 1.08 * @R@) return half4(0.);
    float3 sum = float3(0.);
    float cover = 0.;
    float2 was = float2(0.);
    for (int g = 0; g < 6; g++) {
        float3 t = three(g);
        for (int k = 0; k < 3; k++) {
            float2 q = point(k == 0 ? t.x : (k == 1 ? t.y : t.z));
            if (g + k == 0) was = q;
            float2 go = was - q;
            float run = dot(go, go);
            float2 d = p - q - go * clamp(dot(p - q, go) / max(run, .0001), 0., 1.);
            float away = length(d);
            float fade = 1. - .9 * (@A0@. + float(g * 3 + k)) / @N@.;
            float beam = 1. / (1. + sqrt(run) * .04);
            float l = fade * fade * max(beam * (.9 * (1. - smoothstep(.35, 1.0, away)) + .16 * (1. - smoothstep(0., 4., away))),
                                        .95 * (1. - smoothstep(.6, 1.4, length(p - q))));
            float2 n = abs(p - d);
            sum = max(sum, phase(n.x / max(n.x + n.y, 1.5)) * l);
            cover = max(cover, l);
            was = q;
        }
    }
    return half4(half3(min(sum, float3(cover))), half(cover));
}
"""

# ---- bands
FIELD = f"""// EB Visualizer band view: eight bands (50 Hz bottom to 11 kHz top), each a dot placed by pan, sized and coloured by
// level (heat), over a bar for its width (none for mono, the full field when the sides are unrelated) coloured by phase.
// Overall correlation along the bottom. Lanes: (((corr6 * 64 + level6) * 64 + pan6) * 64 + width6) / 2^24.
{U}
{DIGIT}{LABEL}{HEAT}{PHASE}
float lane(int i) {{
    if (i == 0) return audioLow.x;
    if (i == 1) return audioLow.y;
    if (i == 2) return audioLow.z;
    if (i == 3) return audioLow.w;
    if (i == 4) return audioMedium.x;
    if (i == 5) return audioMedium.y;
    if (i == 6) return audioMedium.z;
    return audioMedium.w;
}}

half4 main(float2 fragCoord) {{
{P}    float3 color = float3(.060, .064, .072);
    const float X0 = 32.;
    const float X1 = 198.;
    const float CX = 115.;
    const float HW = 74.;
    const float T = 22.;
    const float RH = 18.;
    if (p.y > T - 4. && p.y < T + 8. * RH + 4.) {{
        if (abs(p.x - CX) < .5) color = float3(.20, .22, .25);
        if (abs(abs(p.x - CX) - HW * .5) < .4) color = float3(.12, .13, .15);
    }}
    float corr = floor(audioLow.x * 64. + .0001) / 63. * 2. - 1.;
    for (int i = 0; i < 8; i++) {{
        float c = lane(i) * 16777216.;
        if (i == 0) c -= floor(c / 262144. + .0001) * 262144.;
        float lq = floor(c / 4096. + .0001);
        float pq = floor((c - lq * 4096.) / 64. + .0001);
        float lv = lq / 63.;
        float wd = (c - lq * 4096. - pq * 64.) / 63.;
        float y = T + (7.5 - float(i)) * RH;
        if (abs(p.y - y) < .4 && p.x > X0 && p.x < X1) color = max(color, float3(.10, .11, .13));
        if (lv > .02) {{
            float cx = CX + (pq / 63. * 2. - 1.) * HW;
            float hl = min(wd * 2., 1.) * HW;
            float th = 1.2 + lv * 2.5;
            float bx = clamp(p.x, max(cx - hl, X0), min(cx + hl, X1));
            float bd = length(p - float2(bx, y));
            if (hl > .5 && bd < th) color = mix(color, phase(wd), (.25 + .4 * lv) * (1. - smoothstep(th - 1., th, bd)));
            float r = 1.5 + lv * 7.;
            float d = length(p - float2(cx, y));
            if (d < r) color = mix(color, heat(.25 + .75 * lv), 1. - smoothstep(r - 1., r, d));
        }}
    }}
    float fl = flabel(p, 27., T + 7. * RH + 6., 5., 0., -1., -1.);
    fl = max(fl, flabel(p, 27., T + 6. * RH + 6., 1., 1., 0., -1.));
    fl = max(fl, flabel(p, 27., T + 5. * RH + 6., 2., 3., 0., -1.));
    fl = max(fl, flabel(p, 27., T + 4. * RH + 6., 5., 0., 0., -1.));
    fl = max(fl, flabel(p, 27., T + 3. * RH + 6., 1., 10., 1., 11.));
    fl = max(fl, flabel(p, 27., T + 2. * RH + 6., 2., 10., 3., 11.));
    fl = max(fl, flabel(p, 27., T + 1. * RH + 6., 5., 11., -1., -1.));
    fl = max(fl, flabel(p, 27., T + 6., 1., 1., 11., -1.));
    if (fl > .5) color = float3(.50, .52, .56);
    if (p.y > 172. && p.y < 180. && p.x > CX - HW && p.x < CX + HW) {{
        color = float3(.040, .042, .048);
        float px = CX + corr * HW;
        if ((p.x > CX && p.x < px) || (p.x < CX && p.x > px)) color = phase(.5 - .5 * corr);
        if (abs(p.x - CX) < .5) color = float3(.35, .37, .40);
    }}
    float t = max(letter((p - float2(X0 + 8., 8.)) / 5., 12.), letter((p - float2(X1 - 13., 8.)) / 5., 18.));
    color = mix(color, float3(.55, .57, .61), t);
    return half4(half3(color), 1.);
}}
"""


def fill(text, **k):
    for a, b in k.items():
        text = text.replace(f"@{a}@", str(b))
    return text


def main():
    files = {"glow": GLOW, "axis": AXIS, "grid": GRID, "scope": SCOPE, "field": FIELD}
    files["sono"] = SONO
    for t in range(TRAILS):
        files[f"trail{t}"] = fill(TRAIL, A0=18 * t, A1=18 * t + 17, N=18 * TRAILS, R=R, W=W, H=H)
    for name, text in files.items():
        (HERE / f"{name}.sksl").write_text(text)
    print(len(files), "shaders")


if __name__ == "__main__":
    main()
