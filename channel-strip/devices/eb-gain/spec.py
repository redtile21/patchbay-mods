# name, identifier, min, max, default, digits, tooltip, nitro port name
SPEC = {
    "shared_frame": True,  # eb-unit/frame.sksl is prepended to panel.sksl
    "keywords": "elodea blackstar EB gain pan width utility",
    "decimals": [
        ("Gain", "GAIN", -24.0, 24.0, 0.0, 1, "Output gain in dB", "gain_db"),
        ("Pan", "PAN", -100.0, 100.0, 0.0, 0, "Constant-power pan", "pan"),
        ("Width", "WIDTH", 0.0, 200.0, 100.0, 0, "Stereo width, 100 is unchanged", "stereo_width"),
        ("Bass Mono", "BASS_HZ", 2.995732273554, 6.214608098422, 2.995732273554, 0, "Makes everything below this frequency mono; off at 20 Hz", "bass_mono"),
    ],
    "cols": 2, "display_w": 20,
    "knob_pos": [(0, 0), (0, 1), (0, 2), (0, 3)],
    "knob_size": 1, "knob_w": 15, "knob_h": 12, "pitch_x": 16, "pitch_y": 12, "row0": 0, "chooser_style": 0, "revision": 38,
    # Option cells (shared frame): (column, row, title, controls[, width])
    # Four knobs, and three switch groups centred beside them
    "cells": [(1, 0.5, 'INVERT', ['INVERT_L', 'INVERT_R']), (1, 1.5, 'MONO', ['MONO']), (1, 2.5, 'DC FILTER', ['DC_FILTER'])],
    "meters": {}, "vectors": 2, "display_h": 51,
    "choices": [],
    # name, identifier, default, tooltip, nitro port, (column, y, width), icon, label style
    "toggles": [
        ("L", "INVERT_L", False, "Invert the left channel's polarity", "invert_l", None, "phase.svg", 2),
        ("R", "INVERT_R", False, "Invert the right channel's polarity", "invert_r", None, "phase.svg", 2),
        ("Mono", "MONO", False, "Sum to mono", "sum_mono", None, "mono.svg"),
        ("DC Filter", "DC_FILTER", False, "Remove DC offset (a high-pass at 5 Hz)", "dc_filter", None, "lowcut.svg"),
    ],
    "log_params": ("BASS_HZ",), "log_domain": 7, "log_engine_domain": 7, "units": {"BASS_HZ": 4},
    "gate": "source-document",  # log knobs: the hybrid v1 control contract accepts only linear ones (as EB EQ)
}
