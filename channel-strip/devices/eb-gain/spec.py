# name, identifier, min, max, default, digits, tooltip, nitro port name
SPEC = {
    "shared_frame": "retro.sksl",  # eb-unit/frame.sksl and retro.sksl are prepended to panel.sksl
    "keywords": "elodea blackstar EB gain pan width utility",
    "decimals": [
        ("Gain", "GAIN", -24.0, 24.0, 0.0, 1, "Output gain in dB", "gain_db"),
        ("Pan", "PAN", -100.0, 100.0, 0.0, 0, "Constant-power pan", "pan"),
        ("Width", "WIDTH", 0.0, 200.0, 100.0, 0, "Stereo width, 100 is unchanged", "stereo_width"),
        ("Bass Mono", "BASS_HZ", 2.995732273554, 6.214608098422, 2.995732273554, 0, "Makes everything below this frequency mono; off at 20 Hz", "bass_mono"),
    ],
    "cols": 2, "revision": 40,
    # The hardware look (common/retro.py): positions in grid units
    "retro": {
        "width": 67,
        "window": (2, 4, 10, 45),                  # L meter; R beside it is the narrower one (panel.sksl tells them apart)
        "extra_windows": [(13, 4, 9, 45)],
        "grooves": [(23.5, 1, 23.5, 52), (25, 25, 65, 25)],
        "knobs": {
            "GAIN": {"x": 35, "y": 5, "size": 2, "caption": "GAIN", "caption_y": 19.4, "caption_h": 2.9, "marks": ("-24", "0", "+24")},
            "PAN": {"x": 24, "y": 33, "size": 1, "caption": "PAN", "caption_y": 45.0, "marks": ("L", "C", "R")},
            "WIDTH": {"x": 38, "y": 33, "size": 1, "caption": "WIDTH", "caption_y": 45.0, "marks": ("0", "100", "200")},
            "BASS_HZ": {"x": 52, "y": 33, "size": 1, "caption": "BASS MONO", "caption_y": 45.0, "marks": ("OFF", "100", "500")},
        },
        "lamps": {
            "INVERT_L": {"rect": (25, 4, 9, 9), "at": (29.5, 6.5), "caption": "Ø L"},
            "INVERT_R": {"rect": (25, 14, 9, 9), "at": (29.5, 16.5), "caption": "Ø R"},
            "MONO": {"rect": (55, 4, 9, 9), "at": (59.5, 6.5), "caption": "MONO"},
            "DC_FILTER": {"rect": (55, 14, 9, 9), "at": (59.5, 16.5), "caption": "DC CUT"},
        },
    },
    "meters": {}, "vectors": 2, "display_w": 10, "display_h": 45,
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
