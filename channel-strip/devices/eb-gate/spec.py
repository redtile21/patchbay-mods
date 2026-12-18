# name, identifier, min, max, default, digits, tooltip, nitro port name
SPEC = {
    "shared_frame": True,  # eb-unit/frame.sksl is prepended to panel.sksl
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
    "cols": 3, "display_w": 80,
    "knob_pos": [(0, 0), (0, 1), (0, 2), (1, 0), (1, 1), (2, 0), (2, 1), (2, 2)],
    "titles": {"SC_HZ": "SC HPF", "HYSTERESIS": "Hyst"},
    "knob_size": 1, "knob_w": 15, "knob_h": 12, "pitch_x": 16, "pitch_y": 12, "row0": 0, "chooser_style": 0, "revision": 12,
    # Option cells (shared frame): (column, row, title, controls[, width])
    "cells": [(1, 2, 'MODE', ['MODE'])],
    "meters": {},
    # the history (common/history.py map_nitro), over the transfer curve: read from display vectors [1, 2]
    "history": {"feeds": [1, 2], "x": 9, "y": 6, "w": 56, "h": 40, "help": "eb.gate.history",
                "map": ('s0[3]', 's1[1]', '1.0 - floor(s1[0] * 256.0) / 240.0')}, "vectors": 2, "display_h": 51,
    "choices": [
        ("Mode", "MODE", ("Gate", "Expander"), 0, "Gate: closes by the range below the threshold. Expander: 1:Ratio below the threshold, at most the range", "mode"),
    ],
    "latency": (96, 0),  # ref.LAT: the lookahead, samples at every rate (EB Limiter pattern)
    "log_params": ("SC_HZ",), "log_domain": 7, "log_engine_domain": 7, "units": {"SC_HZ": 4},
    "gate": "source-document",  # log knobs: the hybrid v1 control contract accepts only linear ones (as EB EQ)
    "preflight_extra": {"recallSafety": {"canary": "runtime_magic", "arrays": []}},
}
