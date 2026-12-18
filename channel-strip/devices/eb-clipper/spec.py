# name, identifier, min, max, default, digits, tooltip, nitro port name
SPEC = {
    "shared_frame": True,  # eb-unit/frame.sksl is prepended to panel.sksl
    "keywords": "elodea blackstar EB clipper clip soft clip peaks loudness",
    "decimals": [
        ("Input Gain", "INPUT_GAIN", -24.0, 24.0, 0.0, 1, "Input gain in dB", "input_gain"),
        ("Ceiling", "CEILING", -12.0, 0.0, -1.0, 1, "The clip level in dBFS. Not a true ceiling: the anti-aliasing filters and Tilt can put peaks a few dB over it; follow it with EB Limiter for one", "ceiling"),
        ("Softness", "SOFTNESS", 0.0, 100.0, 30.0, 0, "0 is a hard clip; higher starts rounding the peaks earlier", "softness"),
        ("Tilt", "TILT", -12.0, 12.0, 0.0, 1, "Tilt in dB around 1 kHz before the clipper, undone after it: positive clips the highs harder, negative the lows", "tilt"),
    ],
    "cols": 2, "display_w": 56,
    "titles": {"INPUT_GAIN": "Input"},
    "knob_pos": [(0, 0), (0, 1), (1, 0), (1, 1)],
    "knob_size": 1, "knob_w": 15, "knob_h": 12, "pitch_x": 16, "pitch_y": 12, "row0": 0, "chooser_style": 0, "revision": 22,
    # Option cells (shared frame): (column, row, title, controls[, width])
    "cells": [(0, 2, 'DELTA', ['DELTA']), (1, 2, 'AUTO GAIN', ['AUTO_GAIN']), (0, 3, 'QUALITY', ['OVERSAMPLING'])],
    "meters": {},
    # the history (common/history.py map_nitro), over the transfer curve: read from display vectors [1, 2]
    "history": {"feeds": [1, 2], "x": 9, "y": 6, "w": 32, "h": 40, "help": "eb.clipper.history",
                "map": ('s0[3]', 's1[1]', '1.0 - floor(s1[0] * 256.0) / 240.0 * 12.0 / 36.0')}, "vectors": 2, "display_h": 51,
    "choices": [],
    # name, identifier, default, tooltip, nitro port, (column, y, width)
    "toggles": [
        ("Delta", "DELTA", False, "Listen to only what the clipper removes", "delta", None, "ear.svg"),
        ("Auto Gain", "AUTO_GAIN", False, "Turn the output down by the input gain, so driving the clipper keeps the level matched", "auto_gain", None, "equals.svg"),
        ("4x", "OVERSAMPLING", False, "Quality: on clips at 4x the sample rate, off at 2x (always anti-aliased); the strip's QUALITY switch sets it", "oversampling", None, "sample-rate.svg", 2),
    ],
    "preflight_extra": {"recallSafety": {"canary": "runtime_magic", "arrays": []}},
    # The audio is always delayed by ref.LATENCY = 8 samples (both Qualities), declared to Bitwig.
    "latency": (8, 0),
}
