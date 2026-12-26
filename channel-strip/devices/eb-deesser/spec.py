# name, identifier, min, max, default, digits, tooltip, nitro port name
SPEC = {
    "shared_frame": "retro.sksl",  # eb-unit/frame.sksl and retro.sksl are prepended to panel.sksl
    "keywords": "elodea blackstar EB de-esser deesser sibilance vocal dynamics",
    "decimals": [
        ("Frequency", "FREQ_HZ", 7.600902459542, 9.39266192877, 8.69951474821, 0, "Sibilance detector and split frequency in Hz", "freq"),
        ("Threshold", "THRESHOLD", -60.0, 0.0, -30.0, 1, "Threshold in dB", "threshold"),
        ("Range", "RANGE", 0.0, 24.0, 8.0, 1, "Most reduction in dB", "range_db"),
        ("Release", "RELEASE", 10.0, 500.0, 60.0, 0, "Release time in ms", "release"),
    ],
    "cols": 2, "display_w": 52,
    "titles": {"FREQ_HZ": "Freq"},
    "knob_pos": [(0, 0), (0, 1), (0, 2), (1, 0)],
    "knob_size": 1, "knob_w": 15, "knob_h": 12, "pitch_x": 16, "pitch_y": 12, "row0": 0, "chooser_style": 0, "revision": 19, "stepped_suffix": "_STEP",
    "glow": True,          # EB Visualizer's spectrum colours, warm (common/glow.py)
    "integer_choices": {"MODE": 0.08, "DETECT": 0.08},
    # Option cells (shared frame): (column, row, title, controls[, width])
    "cells": [(1, 1, 'DETECT', ['DETECT']), (1, 2, 'MODE', ['MODE']), (0, 3, 'LISTEN', ['LISTEN'])],
    # The hardware look (common/retro.py): positions in grid units. Left to right: input, the detector, the response
    # over the spectrum, the reduction, output.
    "retro": {
        "width": 125,
        "window": (31, 4, 52, 45),
        "extra_windows": [(2, 4, 10, 45), (114, 4, 9, 45)],   # input and output meters: narrower than 0.2105 is the output
        "grooves": [(29, 1, 29, 52), (85, 1, 85, 52), (112, 1, 112, 52)],
        "knobs": {
            "FREQ_HZ": {"x": 14, "y": 4, "size": 1, "caption": "FREQ", "caption_y": 13.7, "caption_h": 2.1, "marks": ("2K", "", "12K")},
            "THRESHOLD": {"x": 14, "y": 20, "size": 1, "caption": "THRESHOLD", "caption_y": 29.7, "caption_h": 2.1, "marks": ("-60", "", "0")},
            "DETECT": {"x": 14, "y": 36, "size": 1, "caption": "DETECT", "caption_y": 45.7, "caption_h": 2.1, "detents": ("ABS", "REL")},
            "MODE": {"x": 87, "y": 4, "size": 1, "caption": "MODE", "caption_y": 13.7, "caption_h": 2.1, "detents": ("SPLIT", "WIDE")},
            "RANGE": {"x": 87, "y": 20, "size": 1, "caption": "RANGE", "caption_y": 29.7, "caption_h": 2.1, "marks": ("0", "", "24")},
            "RELEASE": {"x": 87, "y": 36, "size": 1, "caption": "RELEASE", "caption_y": 45.7, "caption_h": 2.1, "marks": ("10", "", "500")},
        },
        "lamps": {"LISTEN": {"rect": (102, 18, 9, 12), "at": (106.5, 22.5), "caption": "LISTEN", "caption_y": 28.7}},
    },
    "meters": {}, "vectors": 2, "display_h": 45,
    "choices": [
        ("Mode", "MODE", ("Split", "Wide"), 0, "Split: turn down only above the frequency. Wide: turn down the whole signal", "mode"),
        ("Detect", "DETECT", ("Absolute", "Relative"), 1, "Absolute: the sibilance's own level. Relative: the sibilance against the whole signal, the same at any level", "detect"),
    ],
    "toggles": [
        ("Listen", "LISTEN", False, "Hear what the detector hears: only the band above the frequency", "listen", None, "center-peak.svg"),
    ],
    "log_params": ("FREQ_HZ",), "log_domain": 7, "log_engine_domain": 7, "units": {"FREQ_HZ": 4},
    # Output spectrum behind the response: 100 Hz .. 20 kHz (semitones, A4 = 69), inside the display (20..188 design
    # units), kept in its window by common/spectrum_feed.py. The response has its own scale, +18 .. -42 dB.
    "spectrum_fit": True,
    "native_display": "spectrum", "native_x": (43.35, 135.08), "native_rect": (6, 6, 38, 36),
    # A native spectrum display (stacked layers in a display item) is outside the hybrid profiles; Polarity uses the
    # source-document gate for such devices (multiband-fx-4). Its Nitro lints are advisory there: keep them clean.
    "gate": "source-document",
    "preflight_extra": {"recallSafety": {"canary": "runtime_magic", "arrays": []}},
}
