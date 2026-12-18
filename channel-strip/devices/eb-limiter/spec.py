# name, identifier, min, max, default, digits, tooltip, nitro port name
SPEC = {
    "shared_frame": True,  # eb-unit/frame.sksl is prepended to panel.sksl
    "keywords": "elodea blackstar EB limiter ceiling",
    "decimals": [
        ("Input Gain", "INPUT_GAIN", -24.0, 24.0, 0.0, 1, "Input gain in dB", "input_gain"),
        ("Ceiling", "CEILING", -12.0, 0.0, -1.0, 1, "Output ceiling in dBFS", "ceiling"),
        ("Release", "RELEASE", 1.0, 1000.0, 100.0, 0, "Release time in ms", "release"),
        ("Lookahead", "LOOKAHEAD", 0.0, 5.0, 2.0, 1, "How early the gain starts to move before a peak, in ms, up to 5 (the limiter always delays the audio by 320 samples: 6.7 ms at 48 kHz)", "lookahead"),
        ("Stereo Link", "STEREO_LINK", 0.0, 100.0, 100.0, 0, "Detector stereo link in percent", "stereo_link"),
    ],
    "cols": 2, "display_w": 56,
    "titles": {"STEREO_LINK": "Link", "INPUT_GAIN": "Input"},
    "knob_pos": [(0, 0), (0, 1), (0, 2), (1, 0), (1, 1)],
    "knob_size": 1, "knob_w": 15, "knob_h": 12, "pitch_x": 16, "pitch_y": 12, "row0": 0, "chooser_style": 0, "revision": 35,
    # Option cells (shared frame): (column, row, title, controls[, width])
    "cells": [(1, 2, 'MODE', ['MODE']), (0, 3, 'AUTO REL', ['AUTO_RELEASE']), (1, 3, 'TRUE PEAK', ['TRUE_PEAK'])],
    "meters": {},
    # the history (common/history.py map_nitro), over the transfer curve: read from display vectors [1]
    "history": {"feeds": [1], "x": 9, "y": 6, "w": 32, "h": 40, "help": "eb.limiter.history",
                "map": ('s0[1]', 's0[2]', '1.0 - s0[3] * 12.0 / 36.0')}, "vectors": 2, "display_h": 51,
    "choices": [
        ("Mode", "MODE", ("Transparent", "Punchy", "Loud"), 0,
         "Transparent limits cleanly; Punchy soft-clips the peaks first; Loud clips harder and releases faster", "mode"),
    ],
    # name, identifier, default, tooltip, nitro port, (column, y, width)
    "toggles": [
        ("Auto Rel", "AUTO_RELEASE", False, "Program-dependent release: short peaks recover fast, sustained limiting recovers slowly", "auto_release", None, "time_seconds.svg"),
        ("True Peak", "TRUE_PEAK", True, "Limit inter-sample (true) peaks as well as sample peaks", "true_peak", None, "center-peak.svg"),
    ],
    # The audio is always delayed by ref.LATENCY = 320 samples, declared to Bitwig in plain samples (unit 0: Bitwig
    # compensated the raw number of a unit-1 "samples at 44.1 kHz" marker, see ref.py).
    "latency": (320, 0),
    "preflight_extra": {"recallSafety": {"canary": "runtime_magic", "arrays": []}},
}
