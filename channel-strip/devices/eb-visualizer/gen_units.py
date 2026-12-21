"""Writes the spectrogram's and goniometer's history units (sono*.nitro, trail*.nitro), which share a frame. Each unit
shows its whole state in its three outputs (12 words of 24 bits: +-(word + 1), the sign flipping with every step, 0 when
off), and the next one in the chain reads what it drops from those words, so no output is spent on passing data on.
Run after any edit."""
from pathlib import Path

HERE = Path(__file__).resolve().parent
GROUPS, BANDS = 6, 12        # groups of bands, each with a chain of its own; bands a group
NAMES = ("low", "mid", "high")

FRAME = """@NOTE@
component @NAME@
{
@IN@
    audio_outport f32<4> low;
    audio_outport f32<4> mid;
    audio_outport f32<4> high;

    i32 magic = 0;
    f32 seen = 0.0;
@STATE@    f32[12] shown;    // the words as floats, written only when a step arrives

    process
    {
@READ@        f32 sgn = 0.0;
        if (key > 0.0)
        {
            sgn = 1.0;
        }
        if (key < 0.0)
        {
            sgn = -1.0;
        }
        if (magic != @MAGIC@ || (sgn == 0.0 && seen != 0.0))
        {
            magic = @MAGIC@;
            seen = 0.0;
            for (i32 i = 0; i < 12; i++)
            {
                shown[i] = 0.0;
            }
@CLEAR@        }
        if (sgn != seen)
        {
            seen = sgn;
@STEP@        }
        low = <shown[0], shown[1], shown[2], shown[3]>;
        mid = <shown[4], shown[5], shown[6], shown[7]>;
        high = <shown[8], shown[9], shown[10], shown[11]>;
    }
}
"""
IN_ONE = "    audio_inport f32<4> feed;\n"
IN_ALL = "".join(f"    audio_inport f32<4> prev_{n};\n" for n in NAMES)
READ_ALL = "".join(f"        f32<4> {n[0]} = prev_{n};\n" for n in NAMES) + "        f32 key = l[0];\n"
INTO = "".join(f"            from[{4 * j + k}] = {n[0]}[{k}];\n" for j, n in enumerate(NAMES) for k in range(4))

# ---- spectrogram: 12 bands x 8 columns, a band a word, the newest level its lowest base-8 digit
SONO_STATE = "    i32[12] word;\n"
SONO_CLEAR = """            for (i32 j = 0; j < 12; j++)
            {
                word[j] = 0;
            }
"""
SONO_PUSH = """                word[b] = (word[b] % 2097152) * 8 + @NEW@;
                shown[b] = sgn * (cast(word[b], f32) + 1.0);
"""


def sono_head(g):
    return dict(NAME=f"eb_vis_sono_head{g}", MAGIC=7305, IN=IN_ONE, STATE=SONO_STATE, CLEAR=SONO_CLEAR,
                NOTE=f"// The newest spectrogram tile of band group {g}: twelve bands by eight columns (gen_units.py). spectro.nitro sends a\n"
                     "// packet a group, one after another: lane 0 +-(group + 1), lanes 1 and 2 six levels each in base 8.",
                READ="        f32<4> v = feed;\n        f32 key = seen;\n"
                     f"        if (v[0] == 0.0 || fabs(v[0]) == {g + 1}.0)\n        {{\n            key = v[0];\n        }}\n",
                STEP="""            i32 first = cast(v[1], i32);
            i32 second = cast(v[2], i32);
            for (i32 b = 0; b < 12; b++)
            {
                i32 level = first % 8;
                first = first / 8;
                if (b == 5)
                {
                    first = second;
                }
""" + SONO_PUSH.replace("@NEW@", "level") + "            }\n")


SONO = dict(NAME="eb_vis_sono", MAGIC=7308, IN=IN_ALL, READ=READ_ALL,
            NOTE="// A further spectrogram tile, twelve bands by eight columns: it takes the oldest column of the tile before it (in), as\n"
                 "// that one drops it (gen_units.py). All of these run this one program.",
            STATE=SONO_STATE + "    f32[12] last;     // the tile before as it was, and as it is\n    f32[12] from;\n",
            CLEAR=SONO_CLEAR + "            for (i32 k = 0; k < 12; k++)\n            {\n                last[k] = 0.0;\n            }\n",
            STEP=INTO + """            for (i32 b = 0; b < 12; b++)
            {
                i32 dropped = 0;
                if (last[b] != 0.0)
                {
                    dropped = (cast(fabs(last[b]), i32) - 1) / 2097152;
                }
                last[b] = from[b];
""" + SONO_PUSH.replace("@NEW@", "dropped") + "            }\n")

# ---- goniometer: 18 points, newest first, three 16-bit points in two words
TRAIL_STATE = "    i32[18] point;\n"
TRAIL_CLEAR = """            for (i32 j = 0; j < 18; j++)
            {
                point[j] = 32896;
            }
"""
TRAIL_PUSH = """            for (i32 k = 17; k > 0; k--)
            {
                point[k] = point[k - 1];
            }
            point[0] = fresh;
            for (i32 g = 0; g < 6; g++)
            {
                shown[2 * g] = sgn * (cast(point[3 * g] + 65536 * (point[3 * g + 1] % 256), f32) + 1.0);
                shown[2 * g + 1] = sgn * (cast(point[3 * g + 1] / 256 + 256 * point[3 * g + 2], f32) + 1.0);
            }
"""
TRAIL_HEAD = dict(NAME="eb_vis_trail_head", MAGIC=7307, IN=IN_ONE, STATE=TRAIL_STATE, CLEAR=TRAIL_CLEAR,
                  NOTE="// The goniometer's eighteen newest points (gen_units.py): three 16-bit points fill two words,\n"
                       "// p0 + 65536 (p1 mod 256) and p1 / 256 + 256 p2. feed lane 0 is gonio.nitro's +-(x + 256 y + 1).",
                  READ="        f32<4> v = feed;\n        f32 key = v[0];\n",
                  STEP="            i32 fresh = cast(fabs(key), i32) - 1;\n" + TRAIL_PUSH)
TRAIL = dict(NAME="eb_vis_trail", MAGIC=7309, IN=IN_ALL, READ=READ_ALL,
             NOTE="// Eighteen older goniometer points: it takes the point the unit before it drops, its 18th (gen_units.py).",
             STATE=TRAIL_STATE + "    f32 last = 0.0;\n", CLEAR=TRAIL_CLEAR + "            last = 0.0;\n",
             STEP="""            i32 fresh = 32896;
            if (last != 0.0)
            {
                fresh = (cast(fabs(last), i32) - 1) / 256;
            }
            last = h[3];
""" + TRAIL_PUSH)


def main():
    units = {f"sono_head{g}": sono_head(g) for g in range(GROUPS)} | {"sono": SONO, "trail_head": TRAIL_HEAD, "trail": TRAIL}
    for name, parts in units.items():
        text = FRAME
        for k, v in parts.items():
            text = text.replace(f"@{k}@", str(v))
        assert "@" not in text
        (HERE / f"{name}.nitro").write_text(text)
    print(len(units), "units")


if __name__ == "__main__":
    main()
