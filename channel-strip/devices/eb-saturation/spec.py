# name, identifier, min, max, default, digits, tooltip, nitro port name
SPEC = {
    "shared_frame": "retro.sksl",  # eb-unit/frame.sksl and retro.sksl are prepended to panel.sksl
    "keywords": "elodea blackstar EB saturation distortion clip drive",
    "decimals": [
        ("Drive", "DRIVE", -36.0, 36.0, 0.0, 1, "Drive in dB: below 0 drives the curve less", "drive"),
        ("Bias", "BIAS", -1.0, 1.0, 0.0, 2, "Asymmetry, adds even harmonics", "bias"),
        ("Tone", "TONE", -6.0, 6.0, 0.0, 1, "Tilt: negative darker, positive brighter, in dB", "tone"),
        ("Mix", "MIX", 0.0, 100.0, 100.0, 0, "Dry/wet mix in percent", "mix"),
        ("Output", "OUTPUT", -24.0, 6.0, 0.0, 1, "Output level in dB", "output"),
    ],
    "cols": 2, "display_w": 50,
    "knob_pos": [(0, 0), (0, 1), (0, 2), (1, 0), (1, 1)],
    "knob_size": 1, "knob_w": 15, "knob_h": 12, "pitch_x": 16, "pitch_y": 12, "row0": 0, "chooser_style": 0, "revision": 35,
    "extra_w": 4,   # room for the wider TYPE cell ("Transformer", "Diode Ge" were cut off)
    # Option cells (shared frame): (column, row, title, controls[, width])
    "cells": [(1, 2, 'TYPE', ['TYPE'], 19), (0, 3, 'AUTO GAIN', ['AUTO_GAIN']), (1, 3, 'QUALITY', ['OVERSAMPLING'])],
    "meters": {}, "vectors": 2, "display_h": 45,
    # The hardware look (common/retro.py): positions in grid units. Left to right: input, the drive, the curve, the
    # type and output, output meter. Type keeps its dropdown: nine names are too many for a stepped knob.
    "retro": {
        "width": 125,
        "window": (31, 4, 50, 45),
        "extra_windows": [(2, 4, 10, 45), (114, 4, 9, 45)],   # input and output meters: narrower than 0.2105 is the output
        "grooves": [(29, 1, 29, 52), (83, 1, 83, 52), (112, 1, 112, 52)],
        "knobs": {
            "DRIVE": {"x": 14, "y": 4, "size": 1, "caption": "DRIVE", "caption_y": 13.7, "caption_h": 2.1, "marks": ("-36", "", "+36")},
            "BIAS": {"x": 14, "y": 20, "size": 1, "caption": "BIAS", "caption_y": 29.7, "caption_h": 2.1, "marks": ("-1", "", "+1")},
            "TONE": {"x": 14, "y": 36, "size": 1, "caption": "TONE", "caption_y": 45.7, "caption_h": 2.1, "marks": ("-6", "", "+6")},
            "MIX": {"x": 84, "y": 20, "size": 1, "caption": "MIX", "caption_y": 29.7, "caption_h": 2.1, "marks": ("0", "", "100")},
            "OUTPUT": {"x": 97, "y": 20, "size": 1, "caption": "OUTPUT", "caption_y": 29.7, "caption_h": 2.1, "marks": ("-24", "", "+6")},
        },
        "choosers": {"TYPE": {"rect": (85, 7, 25, 5), "caption": "TYPE"}},
        "lamps": {
            "AUTO_GAIN": {"rect": (86, 36, 9, 12), "at": (90.5, 40.5), "caption": "AUTO GAIN", "caption_y": 46.7},
            "OVERSAMPLING": {"rect": (99, 36, 9, 12), "at": (103.5, 40.5), "caption": "4X", "caption_y": 46.7},
        },
    },
    "choices": [
        ("Type", "TYPE", ("Tape", "Tube", "Soft Clip", "Hard Clip", "Transformer", "Console", "Exciter", "Diode Si", "Diode Ge"), 0,
         "Tape: highs saturate first, head bump, softer top as it's driven. Tube: even harmonics that grow with level. "
         "Transformer: the lows hit harder. Console: gentle, forward. Exciter: harmonics on the highs only. "
         "Diode Si: clean then a hard knee. Diode Ge: soft, early, dark", "sat_type"),
    ],
    # name, identifier, default, tooltip, nitro port, (column, y, width), icon, label style
    "toggles": [
        ("Auto Gain", "AUTO_GAIN", False, "Auto gain: keep the output at the input's level, whatever the drive and type", "auto_gain", None, "equals.svg"),
        ("4x", "OVERSAMPLING", False, "Quality: on runs the curve at 4x the sample rate, off at 2x (always anti-aliased); the strip's QUALITY switch sets it", "oversampling", None, "sample-rate.svg", 2),
    ],
    # The audio is always delayed by ref.LATENCY = 8 samples (both Qualities), declared to Bitwig.
    "latency": (8, 0),
    # the curve tables are rebuilt whenever runtime_magic is wrong (load, reset, recall)
    "preflight_extra": {"recallSafety": {"canary": "runtime_magic", "arrays": [{"name": "tv", "requiredBeforeFirstAccess": ["build();"]}, {"name": "tg", "requiredBeforeFirstAccess": ["build();"]}]}},
}
