# name, identifier, min, max, default, digits, tooltip, nitro port name
SPEC = {
    "shared_frame": "retro.sksl",  # eb-unit/frame.sksl and retro.sksl are prepended to panel.sksl
    "keywords": "elodea blackstar EB clipper clip soft clip peaks loudness",
    "decimals": [
        ("Input Gain", "INPUT_GAIN", -24.0, 24.0, 0.0, 1, "Input gain in dB", "input_gain"),
        ("Ceiling", "CEILING", -12.0, 0.0, -1.0, 1, "The clip level in dBFS. Not a true ceiling: the anti-aliasing filters and Tilt can put peaks a few dB over it; follow it with EB Limiter for one", "ceiling"),
        ("Softness", "SOFTNESS", 0.0, 100.0, 30.0, 0, "0 is a hard clip; higher starts rounding the peaks earlier", "softness"),
        ("Tilt", "TILT", -12.0, 12.0, 0.0, 1, "Tilt in dB around 1 kHz before the clipper, undone after it: positive clips the highs harder, negative the lows", "tilt"),
    ],
    "cols": 2, "display_w": 52,
    "titles": {"INPUT_GAIN": "Input"},
    "knob_pos": [(0, 0), (0, 1), (1, 0), (1, 1)],
    "knob_size": 1, "knob_w": 15, "knob_h": 12, "pitch_x": 16, "pitch_y": 12, "row0": 0, "chooser_style": 0, "revision": 23,
    # Option cells (shared frame): (column, row, title, controls[, width])
    "cells": [(0, 2, 'DELTA', ['DELTA']), (1, 2, 'AUTO GAIN', ['AUTO_GAIN']), (0, 3, 'QUALITY', ['OVERSAMPLING'])],
    "meters": {},
    # The hardware look (common/retro.py): positions in grid units. Left to right: input, the curve, the clipper, output.
    "retro": {
        "width": 122,
        "window": (31, 4, 52, 45),
        "extra_windows": [(2, 4, 10, 45), (111, 4, 9, 45)],   # input and output meters: narrower than 0.2105 is the output
        "grooves": [(29, 1, 29, 52), (85, 1, 85, 52), (109.5, 1, 109.5, 52)],
        "knobs": {
            "INPUT_GAIN": {"x": 14, "y": 4, "size": 1, "caption": "INPUT", "caption_y": 13.7, "caption_h": 2.1, "marks": ("-24", "", "+24")},
            "TILT": {"x": 14, "y": 20, "size": 1, "caption": "TILT", "caption_y": 29.7, "caption_h": 2.1, "marks": ("-12", "", "+12")},
            "SOFTNESS": {"x": 91, "y": 4, "size": 1, "caption": "SOFTNESS", "caption_y": 13.7, "caption_h": 2.1, "marks": ("0", "", "100")},
            "CEILING": {"x": 91, "y": 20, "size": 1, "caption": "CEILING", "caption_y": 29.7, "caption_h": 2.1, "marks": ("-12", "", "0")},
        },
        "lamps": {
            "OVERSAMPLING": {"rect": (16, 36, 9, 12), "at": (20.5, 40.5), "caption": "4X", "caption_y": 46.7},
            "AUTO_GAIN": {"rect": (88, 36, 9, 12), "at": (92.5, 40.5), "caption": "AUTO GAIN", "caption_y": 46.7},
            "DELTA": {"rect": (98, 36, 9, 12), "at": (102.5, 40.5), "caption": "DELTA", "caption_y": 46.7},
        },
    },
    # the history (common/history.py map_nitro), over the transfer curve: read from display vectors [1, 2]
    "history": {"feeds": [1, 2], "x": 6, "y": 6, "w": 37, "h": 36, "colors": (8, 1, 0), "help": "eb.clipper.history",
                "map": ('s0[3]', 's1[1]', '1.0 - floor(s1[0] * 256.0) / 240.0 * 12.0 / 36.0')}, "vectors": 2, "display_h": 45,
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
