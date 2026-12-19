# name, identifier, min, max, default, digits, tooltip, nitro port name
SPEC = {
    "shared_frame": True,  # eb-unit/frame.sksl is prepended to panel.sksl
    "keywords": "elodea blackstar EB transient shaper attack sustain punch drums dynamics",
    "decimals": [
        ("Attack", "ATTACK", -100.0, 100.0, 0.0, 0, "More (positive) or less (negative) attack, in percent", "attack"),
        ("Sustain", "SUSTAIN", -100.0, 100.0, 0.0, 0, "More (positive) or less (negative) sustain, in percent", "sustain"),
        ("Output", "OUTPUT", -24.0, 6.0, 0.0, 1, "Output level in dB", "output"),
        ("Mix", "MIX", 0.0, 100.0, 100.0, 0, "Dry/wet mix in percent", "mix"),
        ("Ceiling", "CEILING", -24.0, 6.0, 6.0, 1, "Holds back the boost so it stays under this level in dB; off at 6", "ceiling"),
    ],
    "cols": 2, "display_w": 56,
    "knob_pos": [(0, 0), (0, 1), (0, 2), (1, 0), (1, 1)],
    "knob_size": 1, "knob_w": 15, "knob_h": 12, "pitch_x": 16, "pitch_y": 12, "row0": 0, "chooser_style": 0, "revision": 12,
    # Option cells (shared frame): (column, row, title, controls[, width])
    "cells": [(1, 2, 'SPEED', ['SPEED'])],
    "meters": {}, "vectors": 2, "display_h": 51,
    "latency": (96, 0),  # ref.LAT: the lookahead, samples at every rate (as EB Gate)
    # the history (common/history.py map_nitro): input and output level, and the gain change around the middle line
    "history": {"feeds": [1, 2], "x": 9, "y": 6, "w": 32, "h": 40, "help": "eb.transient.history",
                "map": ('s0[3]', 's1[1]', 's0[2]')},
    "choices": [
        ("Speed", "SPEED", ("Fast", "Medium", "Slow"), 1, "How long a transient lasts: Fast for clicks and hats, Slow for toms and bass", "speed"),
    ],
    "preflight_extra": {"recallSafety": {"canary": "runtime_magic", "arrays": []}},
}
