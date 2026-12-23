# name, identifier, min, max, default, digits, tooltip, nitro port name
SPEC = {
    "shared_frame": "retro.sksl",  # eb-unit/frame.sksl and retro.sksl are prepended to panel.sksl
    "keywords": "elodea blackstar EB limiter ceiling",
    "decimals": [
        ("Input Gain", "INPUT_GAIN", -24.0, 24.0, 0.0, 1, "Input gain in dB", "input_gain"),
        ("Ceiling", "CEILING", -12.0, 0.0, -1.0, 1, "Output ceiling in dBFS", "ceiling"),
        ("Release", "RELEASE", 1.0, 1000.0, 100.0, 0, "Release time in ms", "release"),
        ("Lookahead", "LOOKAHEAD", 0.0, 5.0, 2.0, 1, "How early the gain starts to move before a peak, in ms, up to 5 (the limiter always delays the audio by 320 samples: 6.7 ms at 48 kHz)", "lookahead"),
        ("Stereo Link", "STEREO_LINK", 0.0, 100.0, 100.0, 0, "Detector stereo link in percent", "stereo_link"),
    ],
    "cols": 2, "display_w": 52,
    "titles": {"STEREO_LINK": "Link", "INPUT_GAIN": "Input"},
    "knob_pos": [(0, 0), (0, 1), (0, 2), (1, 0), (1, 1)],
    "knob_size": 1, "knob_w": 15, "knob_h": 12, "pitch_x": 16, "pitch_y": 12, "row0": 0, "chooser_style": 0, "revision": 37, "stepped_suffix": "_STEP",
    "integer_choices": {"MODE": 0.08},
    # Option cells (shared frame): (column, row, title, controls[, width])
    "cells": [(1, 2, 'MODE', ['MODE']), (0, 3, 'AUTO REL', ['AUTO_RELEASE']), (1, 3, 'TRUE PEAK', ['TRUE_PEAK'])],
    "meters": {},
    # The hardware look (common/retro.py): positions in grid units. Left to right: input, the curve, the limiter, output.
    "retro": {
        "width": 127,
        "window": (31, 4, 52, 45),
        "extra_windows": [(2, 4, 10, 45), (116, 4, 9, 45)],   # input and output meters: narrower than 0.2105 is the output
        "grooves": [(29, 1, 29, 52), (85, 1, 85, 52), (114, 1, 114, 52)],
        "knobs": {
            "INPUT_GAIN": {"x": 14, "y": 4, "size": 1, "caption": "INPUT", "caption_y": 13.7, "caption_h": 2.1, "marks": ("-24", "", "+24")},
            "STEREO_LINK": {"x": 14, "y": 20, "size": 1, "caption": "LINK", "caption_y": 29.7, "caption_h": 2.1, "marks": ("0", "", "100")},
            "LOOKAHEAD": {"x": 14, "y": 36, "size": 1, "caption": "LOOKAHEAD", "caption_y": 45.7, "caption_h": 2.1, "marks": ("0", "", "5")},
            "MODE": {"x": 87, "y": 22, "size": 1, "caption": "MODE", "caption_y": 31.7, "caption_h": 2.1, "detents": ("TRANS", "PUNCH", "LOUD")},
            "RELEASE": {"x": 87, "y": 4, "size": 1, "caption": "RELEASE", "caption_y": 13.7, "caption_h": 2.1, "marks": ("1", "", "1K")},
            "CEILING": {"x": 87, "y": 37, "size": 1, "caption": "CEILING", "caption_y": 46.7, "caption_h": 2.1, "marks": ("-12", "", "0")},
        },
        "lamps": {
            "AUTO_RELEASE": {"rect": (102, 4, 9, 12), "at": (106.5, 8.5), "caption": "AUTO REL", "caption_y": 14.7},
            "TRUE_PEAK": {"rect": (102, 37, 9, 12), "at": (106.5, 41.5), "caption": "TRUE PEAK", "caption_y": 47.0},
        },
    },
    # the history (common/history.py map_nitro), over the transfer curve: read from display vectors [1]
    "history": {"feeds": [1], "x": 6, "y": 6, "w": 37, "h": 36, "colors": (8, 1, 0), "help": "eb.limiter.history",
                "map": ('s0[1]', 's0[2]', '1.0 - s0[3] * 12.0 / 36.0')}, "vectors": 2, "display_h": 45,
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
