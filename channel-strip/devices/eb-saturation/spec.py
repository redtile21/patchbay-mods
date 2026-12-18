# name, identifier, min, max, default, digits, tooltip, nitro port name
SPEC = {
    "shared_frame": True,  # eb-unit/frame.sksl is prepended to panel.sksl
    "keywords": "elodea blackstar EB saturation distortion clip drive",
    "decimals": [
        ("Drive", "DRIVE", -36.0, 36.0, 0.0, 1, "Drive in dB: below 0 drives the curve less", "drive"),
        ("Bias", "BIAS", -1.0, 1.0, 0.0, 2, "Asymmetry, adds even harmonics", "bias"),
        ("Tone", "TONE", -6.0, 6.0, 0.0, 1, "Tilt: negative darker, positive brighter, in dB", "tone"),
        ("Mix", "MIX", 0.0, 100.0, 100.0, 0, "Dry/wet mix in percent", "mix"),
        ("Output", "OUTPUT", -24.0, 6.0, 0.0, 1, "Output level in dB", "output"),
    ],
    "cols": 2, "display_w": 56,
    "knob_pos": [(0, 0), (0, 1), (0, 2), (1, 0), (1, 1)],
    "knob_size": 1, "knob_w": 15, "knob_h": 12, "pitch_x": 16, "pitch_y": 12, "row0": 0, "chooser_style": 0, "revision": 34,
    "extra_w": 4,   # room for the wider TYPE cell ("Transformer", "Diode Ge" were cut off)
    # Option cells (shared frame): (column, row, title, controls[, width])
    "cells": [(1, 2, 'TYPE', ['TYPE'], 19), (0, 3, 'AUTO GAIN', ['AUTO_GAIN']), (1, 3, 'QUALITY', ['OVERSAMPLING'])],
    "meters": {}, "vectors": 2, "display_h": 51,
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
