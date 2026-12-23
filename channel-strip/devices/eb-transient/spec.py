# name, identifier, min, max, default, digits, tooltip, nitro port name
SPEC = {
    "shared_frame": "retro.sksl",  # eb-unit/frame.sksl and retro.sksl are prepended to panel.sksl
    "keywords": "elodea blackstar EB transient shaper attack sustain punch drums dynamics",
    "decimals": [
        ("Attack", "ATTACK", -100.0, 100.0, 0.0, 0, "More (positive) or less (negative) attack, in percent", "attack"),
        ("Sustain", "SUSTAIN", -100.0, 100.0, 0.0, 0, "More (positive) or less (negative) sustain, in percent", "sustain"),
        ("Output", "OUTPUT", -24.0, 6.0, 0.0, 1, "Output level in dB", "output"),
        ("Mix", "MIX", 0.0, 100.0, 100.0, 0, "Dry/wet mix in percent", "mix"),
        ("Ceiling", "CEILING", -24.0, 6.0, 6.0, 1, "Holds back the boost so it stays under this level in dB; off at 6", "ceiling"),
    ],
    "cols": 2, "display_w": 52,
    "knob_pos": [(0, 0), (0, 1), (0, 2), (1, 0), (1, 1)],
    "knob_size": 1, "knob_w": 15, "knob_h": 12, "pitch_x": 16, "pitch_y": 12, "row0": 0, "chooser_style": 0, "revision": 14, "stepped_suffix": "_STEP",
    "integer_choices": {"SPEED": 0.08},
    # Option cells (shared frame): (column, row, title, controls[, width])
    "cells": [(1, 2, 'SPEED', ['SPEED'])],
    # The hardware look (common/retro.py): positions in grid units. Left to right: input, the shaping, the history,
    # the output stage, output.
    "retro": {
        "width": 115,
        "window": (31, 4, 52, 45),
        "extra_windows": [(2, 4, 10, 45), (104, 4, 9, 45)],   # input and output meters: narrower than 0.2105 is the output
        "grooves": [(29, 1, 29, 52), (85, 1, 85, 52), (102, 1, 102, 52)],
        "knobs": {
            "ATTACK": {"x": 14, "y": 4, "size": 1, "caption": "ATTACK", "caption_y": 13.7, "caption_h": 2.1, "marks": ("-100", "", "+100")},
            "SUSTAIN": {"x": 14, "y": 20, "size": 1, "caption": "SUSTAIN", "caption_y": 29.7, "caption_h": 2.1, "marks": ("-100", "", "+100")},
            "SPEED": {"x": 14, "y": 37, "size": 1, "caption": "SPEED", "caption_y": 46.7, "caption_h": 2.1, "detents": ("FAST", "MED", "SLOW")},
            "CEILING": {"x": 87, "y": 4, "size": 1, "caption": "CEILING", "caption_y": 13.7, "caption_h": 2.1, "marks": ("-24", "", "OFF")},
            "MIX": {"x": 87, "y": 20, "size": 1, "caption": "MIX", "caption_y": 29.7, "caption_h": 2.1, "marks": ("0", "", "100")},
            "OUTPUT": {"x": 87, "y": 36, "size": 1, "caption": "OUTPUT", "caption_y": 45.7, "caption_h": 2.1, "marks": ("-24", "", "+6")},
        },
    },
    "meters": {}, "vectors": 2, "display_h": 45,
    "latency": (96, 0),  # ref.LAT: the lookahead, samples at every rate (as EB Gate)
    # the history (common/history.py map_nitro): input and output level, and the gain change around the middle line
    "history": {"feeds": [1, 2], "x": 6, "y": 6, "w": 37, "h": 36, "colors": (8, 1, 0), "help": "eb.transient.history",
                "map": ('s0[3]', 's1[1]', 's0[2]')},
    "choices": [
        ("Speed", "SPEED", ("Fast", "Medium", "Slow"), 1, "How long a transient lasts: Fast for clicks and hats, Slow for toms and bass", "speed"),
    ],
    "preflight_extra": {"recallSafety": {"canary": "runtime_magic", "arrays": []}},
}
