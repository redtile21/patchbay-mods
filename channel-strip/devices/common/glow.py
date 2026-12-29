"""EB Visualizer's spectrum colouring for a unit's native spectrum, in warm tones for the hardware look.

The unit gets EB Visualizer's spectro.nitro (32 bands, each one's level now) without the spectrogram and the note, and a drawing over
Bitwig's own spectrum that colours each frequency by its level, rising from the bottom (eb-visualizer/gen_shaders.py
GLOW, without the strongest-tone readout). spec["glow"] = True turns it on for a unit with a native display.
"""
from __future__ import annotations

import re
from pathlib import Path

SPECTRO = Path(__file__).resolve().parents[1] / "eb-visualizer" / "spectro.nitro"
LO, HI = 15.0, 135.0     # spectro.nitro's bands span the native spectrum's 10 octaves, in semitones (A4 = 69)


def source(rests=False) -> str:
    """spectro.nitro with its switches fixed (spectrum on, spectrogram off) and without what only the Visualizer shows.
    rests: no analysis after 4 s below -120 dB (the window has emptied and the levels have fallen to 0 by then), for a
    unit that stays awake in silence."""
    s = SPECTRO.read_text(encoding="utf-8")
    for a, b in (("value_inport bool spectrum = true;", "bool spectrum = true;"),
                 ("value_inport bool spectrogram = true;", "bool spectrogram = false;")):
        assert s.count(a) == 1, a
        s = s.replace(a, b)
    s, n = re.subn(r"// \[(columns|note)\n.*?// \1\]\n", "", s, flags=re.S)
    assert n == 6, n
    if rests:
        for a, b in (("    i32 magic = 0;\n", "    i32 magic = 0;\n    f32 quiet = 0.0;\n"),
                     ("        if (spectrum || spectrogram)\n", """        quiet = quiet + 1.0;
        if (fmax(fabs(l), fabs(r)) > 0.000001)
        {
            quiet = 0.0;
        }
        if (quiet < 4.0 * sr)
""")):
            assert s.count(a) == 1, a
            s = s.replace(a, b)
    return s


def shader(x_range) -> str:
    """The colour over a native spectrum whose x axis runs x_range (semitones)."""
    x0, x1 = x_range
    return f"""// EB unit spectrum colour (EB Visualizer's glow, warm): each frequency's level as colour rising from the bottom.
// From spectro.nitro: 32 bands, four 5-bit levels a lane. The display spans {x0:.2f} to {x1:.2f} semitones.
uniform float4 audioLow;
uniform float4 audioMedium;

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
float level(int b) {{
    int w = b / 4;
    int d = b - 4 * w;
    float v = floor(lane(w) * 16777216. + .5);
    float s = d == 0 ? 1. : (d == 1 ? 32. : (d == 2 ? 1024. : 32768.));
    float c = floor(v / s);
    return (c - 32. * floor(c / 32.)) / 31.;
}}
float3 warm(float t) {{
    float3 c = mix(float3(.07, .035, .02), float3(.38, .11, .04), smoothstep(0., .25, t));
    c = mix(c, float3(.84, .36, .08), smoothstep(.22, .50, t));
    c = mix(c, float3(1., .70, .28), smoothstep(.47, .76, t));
    return mix(c, float3(1., .92, .70), smoothstep(.76, 1., t));
}}

half4 main(float2 fragCoord) {{
    float2 p = fragCoord / iResolution.xy;
    float semi = {x0:.4f} + p.x * {x1 - x0:.4f};
    float b = clamp((semi - {LO:.1f}) / {HI - LO:.1f} * 32. - .5, 0., 31.);
    int i = int(floor(b));
    int j = i < 31 ? i + 1 : 31;
    float l = mix(level(i), level(j), fract(b));
    float a = smoothstep(.04, .5, l) * (.05 + .55 * p.y * p.y);
    return half4(half3(warm(l) * a), half(a));
}}
"""
