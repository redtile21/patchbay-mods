# name, identifier, min, max, default, digits, tooltip, nitro port name
SPEC = {
    "shared_frame": "retro.sksl",  # eb-unit/frame.sksl and retro.sksl are prepended to panel.sksl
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
    "integer_choices": {"MODE": 0.08, "DETECTOR": 0.08}, "cols": 4, "revision": 37, "stepped_suffix": "_STEP",
    # The hardware look (common/retro.py): positions in grid units
    "retro": {
        "width": 145,
        "window": (31, 4, 51, 45),
        "extra_windows": [(2, 4, 10, 45), (134, 4, 9, 45)],   # input and output meters: narrower than 0.2105 is the output
        "grooves": [(29, 1, 29, 52), (84, 1, 84, 52), (115, 1, 115, 52), (132, 1, 132, 52)],
        "knobs": {
            "INPUT_GAIN": {"x": 14, "y": 4, "size": 1, "caption": "INPUT", "caption_y": 13.7, "caption_h": 2.1, "marks": ("-24", "", "+24")},
            "MODE": {"x": 14, "y": 20, "size": 1, "caption": "MODE", "caption_y": 29.7, "caption_h": 2.1, "detents": ("VCA", "OPTO", "FET", "V-MU")},
            "SC_HPF": {"x": 14, "y": 36, "size": 1, "caption": "SC HPF", "caption_y": 45.7, "caption_h": 2.1, "marks": ("OFF", "", "300")},
            "THRESHOLD": {"x": 86, "y": 4, "size": 1, "caption": "THRESHOLD", "caption_y": 13.7, "caption_h": 2.1, "marks": ("-60", "", "0")},
            "ATTACK": {"x": 100, "y": 4, "size": 1, "caption": "ATTACK", "caption_y": 13.7, "caption_h": 2.1, "marks": (".1", "", "100")},
            "RATIO": {"x": 86, "y": 20, "size": 1, "caption": "RATIO", "caption_y": 29.7, "caption_h": 2.1, "marks": ("1", "", "20")},
            "RELEASE": {"x": 100, "y": 20, "size": 1, "caption": "RELEASE", "caption_y": 29.7, "caption_h": 2.1, "marks": ("10", "", "2K")},
            "KNEE": {"x": 86, "y": 36, "size": 1, "caption": "KNEE", "caption_y": 45.7, "caption_h": 2.1, "marks": ("0", "", "24")},
            "DETECTOR": {"x": 100, "y": 36, "size": 1, "caption": "DETECT", "caption_y": 45.7, "caption_h": 2.1, "detents": ("PEAK", "10", "50")},
            "MAKEUP": {"x": 117, "y": 3, "size": 1, "caption": "MAKEUP", "caption_y": 12.7, "caption_h": 2.1, "marks": ("0", "", "24")},
            "MIX": {"x": 117, "y": 21, "size": 1, "caption": "MIX", "caption_y": 30.7, "caption_h": 2.1, "marks": ("0", "", "100")},
            "STEREO_LINK": {"x": 117, "y": 36, "size": 1, "caption": "LINK", "caption_y": 45.7, "caption_h": 2.1, "marks": ("0", "", "100")},
        },
        "lamps": {"AUTO_MAKEUP": {"rect": (117, 15, 13, 5), "at": (120.5, 17.5), "caption": "AUTO", "caption_at": (123.4, 16.45)}},
    },
    "meters": {}, "vectors": 2, "display_w": 51, "display_h": 45,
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
    "history": {"vector": 2, "x": 6, "y": 6, "w": 44, "h": 36, "colors": (8, 1, 0), "help": "eb.compressor.history"},
    "preflight_extra": {"recallSafety": {"canary": "runtime_magic", "arrays": []}},
}
