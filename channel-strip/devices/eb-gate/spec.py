# name, identifier, min, max, default, digits, tooltip, nitro port name
SPEC = {
    "shared_frame": "retro.sksl",  # eb-unit/frame.sksl and retro.sksl are prepended to panel.sksl
    "keywords": "elodea blackstar EB gate expander noise dynamics",
    "decimals": [
        ("Threshold", "THRESHOLD", -80.0, 0.0, -50.0, 1, "Threshold in dB", "threshold"),
        ("Range", "RANGE", 0.0, 80.0, 40.0, 0, "How far the gate closes, in dB", "range_db"),
        ("Hysteresis", "HYSTERESIS", 0.0, 12.0, 3.0, 1, "The gate closes this many dB below the threshold", "hysteresis"),
        ("Attack", "ATTACK", 0.05, 50.0, 0.5, 2, "Opening time in ms", "attack"),
        ("Hold", "HOLD", 0.0, 500.0, 50.0, 0, "Time kept open after the signal falls, in ms", "hold"),
        ("Release", "RELEASE", 5.0, 2000.0, 150.0, 0, "Closing time in ms", "release"),
        ("Sidechain HPF", "SC_HZ", 2.302585092994, 6.214608098422, 2.302585092994, 0, "Detector high-pass in Hz, off at 10 Hz", "sc_hz"),
        ("Ratio", "RATIO", 1.5, 8.0, 2.0, 1, "Expander ratio: 1:ratio below the threshold", "ratio"),
    ],
    "cols": 3, "display_w": 52,
    "knob_pos": [(0, 0), (0, 1), (0, 2), (1, 0), (1, 1), (2, 0), (2, 1), (2, 2)],
    "titles": {"SC_HZ": "SC HPF", "HYSTERESIS": "Hyst"},
    "knob_size": 1, "knob_w": 15, "knob_h": 12, "pitch_x": 16, "pitch_y": 12, "row0": 0, "chooser_style": 0, "revision": 14, "stepped_suffix": "_STEP",
    "integer_choices": {"MODE": 0.08},
    # Option cells (shared frame): (column, row, title, controls[, width])
    "cells": [(1, 2, 'MODE', ['MODE'])],
    "meters": {},
    # The hardware look (common/retro.py): positions in grid units. Left to right: input, the detector, the curve,
    # timing, what the gate does, output.
    "retro": {
        "width": 129,
        "window": (31, 4, 52, 45),
        "extra_windows": [(2, 4, 10, 45), (118, 4, 9, 45)],   # input and output meters: narrower than 0.2105 is the output
        "grooves": [(29, 1, 29, 52), (85, 1, 85, 52), (116, 1, 116, 52)],
        "knobs": {
            "THRESHOLD": {"x": 14, "y": 4, "size": 1, "caption": "THRESHOLD", "caption_y": 13.7, "caption_h": 2.1, "marks": ("-80", "", "0")},
            "HYSTERESIS": {"x": 14, "y": 20, "size": 1, "caption": "HYST", "caption_y": 29.7, "caption_h": 2.1, "marks": ("0", "", "12")},
            "SC_HZ": {"x": 14, "y": 36, "size": 1, "caption": "SC HPF", "caption_y": 45.7, "caption_h": 2.1, "marks": ("OFF", "", "500")},
            "ATTACK": {"x": 87, "y": 4, "size": 1, "caption": "ATTACK", "caption_y": 13.7, "caption_h": 2.1, "marks": (".05", "", "50")},
            "HOLD": {"x": 87, "y": 20, "size": 1, "caption": "HOLD", "caption_y": 29.7, "caption_h": 2.1, "marks": ("0", "", "500")},
            "RELEASE": {"x": 87, "y": 36, "size": 1, "caption": "RELEASE", "caption_y": 45.7, "caption_h": 2.1, "marks": ("5", "", "2K")},
            "MODE": {"x": 101, "y": 4, "size": 1, "caption": "MODE", "caption_y": 13.7, "caption_h": 2.1, "detents": ("GATE", "EXP")},
            "RANGE": {"x": 101, "y": 20, "size": 1, "caption": "RANGE", "caption_y": 29.7, "caption_h": 2.1, "marks": ("0", "", "80")},
            "RATIO": {"x": 101, "y": 36, "size": 1, "caption": "RATIO", "caption_y": 45.7, "caption_h": 2.1, "marks": ("1.5", "", "8")},
        },
    },
    # the history (common/history.py map_nitro), over the transfer curve: read from display vectors [1, 2]
    "history": {"feeds": [1, 2], "x": 6, "y": 6, "w": 37, "h": 36, "colors": (8, 1, 0), "help": "eb.gate.history",
                "map": ('s0[3]', 's1[1]', '1.0 - floor(s1[0] * 256.0) / 240.0')}, "vectors": 2, "display_h": 45,
    "choices": [
        ("Mode", "MODE", ("Gate", "Expander"), 0, "Gate: closes by the range below the threshold. Expander: 1:Ratio below the threshold, at most the range", "mode"),
    ],
    "latency": (96, 0),  # ref.LAT: the lookahead, samples at every rate (EB Limiter pattern)
    "log_params": ("SC_HZ",), "log_domain": 7, "log_engine_domain": 7, "units": {"SC_HZ": 4},
    "gate": "source-document",  # log knobs: the hybrid v1 control contract accepts only linear ones (as EB EQ)
    "preflight_extra": {"recallSafety": {"canary": "runtime_magic", "arrays": []}},
}
