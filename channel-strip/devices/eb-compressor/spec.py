# name, identifier, min, max, default, digits, tooltip, nitro port name
SPEC = {
    "shared_frame": True,  # eb-unit/frame.sksl is prepended to panel.sksl
    "keywords": "elodea blackstar EB compressor dynamics",
    "decimals": [
        ("Input Gain", "INPUT_GAIN", -24.0, 24.0, 0.0, 1, "Input gain in dB, before the detector and both sides of Mix", "input_gain"),
        ("Threshold", "THRESHOLD", -60.0, 0.0, -18.0, 1, "Threshold in dB", "threshold"),
        ("Ratio", "RATIO", 1.0, 20.0, 4.0, 1, "Compression ratio", "ratio"),
        ("Attack", "ATTACK", 0.1, 100.0, 10.0, 1, "Attack time in ms", "attack"),
        ("Release", "RELEASE", 10.0, 2000.0, 100.0, 0, "Release time in ms", "release"),
        ("Makeup", "MAKEUP", 0.0, 24.0, 0.0, 1, "Makeup gain in dB (added to Auto Makeup's when it is on)", "makeup"),
        ("Knee", "KNEE", 0.0, 24.0, 6.0, 1, "Soft knee width in dB", "knee"),
        ("Mix", "MIX", 0.0, 100.0, 100.0, 0, "Dry/wet mix in percent", "mix"),
        ("Sidechain HPF", "SC_HPF", 0.0, 300.0, 0.0, 0, "Detector high-pass in Hz (12 dB/oct), below 20 is off", "sc_hpf"),
        ("Stereo Link", "STEREO_LINK", 0.0, 100.0, 100.0, 0, "Detector stereo link in percent", "stereo_link"),
    ],
    "cols": 4, "display_w": 80,
    # Input, Threshold, Ratio, Knee | Attack, Release, MODE, DETECTOR | Makeup, AUTO MAKEUP, Mix | SC HPF, Link
    "knob_pos": [(0, 0), (0, 1), (0, 2), (1, 0), (1, 1), (2, 0), (0, 3), (2, 2), (3, 0), (3, 1)],
    "titles": {"INPUT_GAIN": "Input", "SC_HPF": "SC HPF", "STEREO_LINK": "Link"},
    "knob_size": 1, "knob_w": 15, "knob_h": 12, "pitch_x": 16, "pitch_y": 12, "row0": 0, "chooser_style": 0, "revision": 33,
    # Option cells (shared frame): (column, row, title, controls[, width])
    "cells": [(1, 2, 'MODE', ['MODE']), (1, 3, 'DETECTOR', ['DETECTOR']), (2, 1, 'AUTO MAKEUP', ['AUTO_MAKEUP'])],
    "meters": {}, "vectors": 2, "display_h": 51,
    "choices": [
        ("Detector", "DETECTOR", ("Peak", "RMS 10 ms", "RMS 50 ms"), 0,
         "Detector: Peak, or RMS over 10 ms or 50 ms (Opto and Vari-Mu always use RMS: 10 ms when Peak is chosen)", "detector"),
        ("Mode", "MODE", ("VCA", "Opto", "FET", "Vari-Mu"), 0, "Compressor character: VCA clean, Opto smooth, FET fast and gritty, Vari-Mu gentle", "mode"),
    ],
    # name, identifier, default, tooltip, nitro port, (column, y, width), icon
    "toggles": [
        ("Auto Makeup", "AUTO_MAKEUP", False, "Auto makeup: add half the reduction the curve gives at 0 dBFS (follows Threshold, Ratio, Knee and Mode; Makeup adds to it)", "auto_makeup", None, "equals.svg"),
    ],
    # The display: vector 1 the packed readouts for panel.sksl; vector 2 the history (common/history.py, Bitwig's scope observers).
    "history": {"vector": 2, "x": 9, "y": 6, "w": 56, "h": 40, "help": "eb.compressor.history"},
    "preflight_extra": {"recallSafety": {"canary": "runtime_magic", "arrays": []}},
}
