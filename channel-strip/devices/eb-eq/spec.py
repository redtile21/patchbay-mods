# name, identifier, min, max, default, digits, tooltip, nitro port name
SPEC = {
    "keywords": "elodea blackstar EB equaliser eq filter",
    "decimals": [
        ("High-Pass", "HP_HZ", 2.302585092994046, 9.903487552536127, 2.302585092994046, 0, "High-pass frequency, 10 Hz (off) to 20 kHz", "hp_hz"),
        ("Low Gain", "LOW_GAIN", -15.0, 15.0, 0.0, 1, "Low band gain in dB", "low_gain"),
        ("Low Freq", "LOW_HZ", 3.4011973816621555, 6.1092475827643655, 4.605170185988092, 0, "Low band frequency", "low_hz"),
        ("Low Q", "LOW_Q", 0.4, 4.0, 0.71, 2, "Low band Q (shelf slope or bell width)", "low_q"),
        ("Low-Mid Gain", "LM_GAIN", -15.0, 15.0, 0.0, 1, "Low-mid gain in dB", "lm_gain"),
        ("Low-Mid Freq", "LM_HZ", 4.605170185988092, 7.600902459542082, 6.214608098422191, 0, "Low-mid frequency", "lm_hz"),
        ("Low-Mid Q", "LM_Q", 0.4, 4.0, 1.0, 2, "Low-mid Q", "lm_q"),
        ("High-Mid Gain", "HM_GAIN", -15.0, 15.0, 0.0, 1, "High-mid gain in dB", "hm_gain"),
        ("High-Mid Freq", "HM_HZ", 6.396929655216146, 8.987196820661973, 7.824046010856292, 0, "High-mid frequency", "hm_hz"),
        ("High-Mid Q", "HM_Q", 0.4, 4.0, 1.0, 2, "High-mid Q", "hm_q"),
        ("High Gain", "HIGH_GAIN", -15.0, 15.0, 0.0, 1, "High band gain in dB", "high_gain"),
        ("High Freq", "HIGH_HZ", 7.313220387090301, 9.680344001221918, 8.987196820661973, 0, "High band frequency", "high_hz"),
        ("High Q", "HIGH_Q", 0.4, 4.0, 0.71, 2, "High band Q (shelf slope or bell width)", "high_q"),
        ("Low-Pass", "LP_HZ", 2.995732273553991, 9.903487552536127, 9.903487552536127, 0, "Low-pass frequency, 20 Hz to 20 kHz (off)", "lp_hz"),
        ("Output", "OUTPUT", -24.0, 24.0, 0.0, 1, "Output level in dB, after the EQ: match the loudness after a boost or cut", "output"),
    ],
    "cols": 5,
    "knob_pos": [(0, 0), (1, 0), (1, 1), (1, 2), (2, 0), (2, 1), (2, 2), (3, 0), (3, 1), (3, 2), (4, 0), (4, 1), (4, 2), (0, 1.5), (5, 2)],
    "chooser_col": [(1, 44), (4, 44), (0, 20), (0, 38)],
    # Option cells (shared frame): MODE and AIR in their own column, titles level with the band titles
    "cells": [(5, -0.5, "MODE", ["MODE"]), (5, 0.5, "AIR", ["AIR"])],
    "knob_size": 1, "knob_w": 15, "knob_h": 12, "pitch_x": 16, "pitch_y": 12, "row0": 6,
    "titles": {"LOW_GAIN":"Gain","LOW_HZ":"Freq","LOW_Q":"Q","LM_GAIN":"Gain","LM_HZ":"Freq","LM_Q":"Q","HM_GAIN":"Gain","HM_HZ":"Freq","HM_Q":"Q","HIGH_GAIN":"Gain","HIGH_HZ":"Freq","HIGH_Q":"Q","HP_HZ":"High-Pass","LP_HZ":"Low-Pass"},
    "chooser_style": 0,
    "section_labels": [(0, "FILTERS"), (1, "LOW"), (2, "LOW-MID"), (3, "HIGH-MID"), (4, "HIGH")],
    # The hardware look (common/retro.py): positions in grid units. Left to right: input, the high-pass and the low
    # bands, the curve, the high bands and the low-pass, the voicing, output.
    "retro": {
        "width": 194,
        "window": (14, 4, 64, 45),
        "extra_windows": [(2, 4, 10, 45), (183, 4, 9, 45)],   # input and output meters: narrower than 0.2105 is the output
        "grooves": [(13, 1, 13, 52), (80, 1, 80, 52), (94.5, 1, 94.5, 52), (150.5, 1, 150.5, 52), (164.5, 1, 164.5, 52), (181.5, 1, 181.5, 52)],
        "knobs": {
            "HP_HZ": {"x": 81, "y": 4, "size": 1, "caption": "HP", "caption_y": 13.7, "caption_h": 2.1, "marks": ('OFF', '', '20K')},
            "HP_SLOPE": {"x": 81, "y": 20, "size": 1, "caption": "SLOPE", "caption_y": 29.7, "caption_h": 2.1, "detents": ('6', '12', '24')},
            "LOW_SHAPE": {"x": 81, "y": 36, "size": 1, "caption": "LOW SHAPE", "caption_y": 45.7, "caption_h": 2.1, "detents": ('SHELF', 'BELL')},
            "LOW_GAIN": {"x": 95, "y": 4, "size": 1, "caption": "LOW", "caption_y": 13.7, "caption_h": 2.1, "marks": ('-15', '', '+15')},
            "LOW_HZ": {"x": 95, "y": 20, "size": 1, "caption": "FREQ", "caption_y": 29.7, "caption_h": 2.1, "marks": ('30', '', '450')},
            "LOW_Q": {"x": 95, "y": 36, "size": 1, "caption": "Q", "caption_y": 45.7, "caption_h": 2.1, "marks": ('.4', '', '4')},
            "LM_GAIN": {"x": 109, "y": 4, "size": 1, "caption": "LO MID", "caption_y": 13.7, "caption_h": 2.1, "marks": ('-15', '', '+15')},
            "LM_HZ": {"x": 109, "y": 20, "size": 1, "caption": "FREQ", "caption_y": 29.7, "caption_h": 2.1, "marks": ('100', '', '2K')},
            "LM_Q": {"x": 109, "y": 36, "size": 1, "caption": "Q", "caption_y": 45.7, "caption_h": 2.1, "marks": ('.4', '', '4')},
            "HM_GAIN": {"x": 123, "y": 4, "size": 1, "caption": "HI MID", "caption_y": 13.7, "caption_h": 2.1, "marks": ('-15', '', '+15')},
            "HM_HZ": {"x": 123, "y": 20, "size": 1, "caption": "FREQ", "caption_y": 29.7, "caption_h": 2.1, "marks": ('600', '', '8K')},
            "HM_Q": {"x": 123, "y": 36, "size": 1, "caption": "Q", "caption_y": 45.7, "caption_h": 2.1, "marks": ('.4', '', '4')},
            "HIGH_GAIN": {"x": 137, "y": 4, "size": 1, "caption": "HIGH", "caption_y": 13.7, "caption_h": 2.1, "marks": ('-15', '', '+15')},
            "HIGH_HZ": {"x": 137, "y": 20, "size": 1, "caption": "FREQ", "caption_y": 29.7, "caption_h": 2.1, "marks": ('1.5K', '', '16K')},
            "HIGH_Q": {"x": 137, "y": 36, "size": 1, "caption": "Q", "caption_y": 45.7, "caption_h": 2.1, "marks": ('.4', '', '4')},
            "LP_HZ": {"x": 151, "y": 4, "size": 1, "caption": "LP", "caption_y": 13.7, "caption_h": 2.1, "marks": ('20', '', 'OFF')},
            "LP_SLOPE": {"x": 151, "y": 20, "size": 1, "caption": "SLOPE", "caption_y": 29.7, "caption_h": 2.1, "detents": ('6', '12', '24')},
            "HIGH_SHAPE": {"x": 151, "y": 36, "size": 1, "caption": "HIGH SHAPE", "caption_y": 45.7, "caption_h": 2.1, "detents": ('SHELF', 'BELL')},
            "MODE": {"x": 167, "y": 6, "size": 1, "caption": "MODE", "caption_y": 15.7, "caption_h": 2.1, "detents": ('CLEAN', 'CONSOLE', 'PASSIVE')},
            "AIR": {"x": 167, "y": 21, "size": 1, "caption": "AIR", "caption_y": 30.7, "caption_h": 2.1, "detents": ('OFF', '+2', '+4', '+6')},
            "OUTPUT": {"x": 167, "y": 36, "size": 1, "caption": "OUTPUT", "caption_y": 45.7, "caption_h": 2.1, "marks": ('-24', '', '+24')},
        },
    },
    "native_rect": (0, 0, 64, 45),
    "integer_choices": {"LOW_SHAPE": 0.08, "HIGH_SHAPE": 0.08, "HP_SLOPE": 0.08, "LP_SLOPE": 0.08, "MODE": 0.08, "AIR": 0.08},
    "shared_frame": "retro.sksl",  # eb-unit/frame.sksl and retro.sksl are prepended to panel.sksl
    "meters": {},
    "revision": 43, "stepped_suffix": "_STEP",
    "drawing_awake": True, # the window shows knob values: they must follow the knobs when nothing plays (solved-problems.md)
    "spectrum_before": "OUTPUT",    # the spectrum stays in the window whatever the output trim does
    "glow_rests": True,    # so the spectrum colours' analysis rests in silence instead
    "glow": True,          # EB Visualizer's spectrum colours, warm (common/glow.py)
    # 1.0: the frequency knobs turn by octave and show Hz (stored as ln(Hz), as EB WaveFilter's Cutoff). New
    # identifiers, so 0.9 projects reset these six knobs to their defaults instead of reading Hz as ln(Hz).
    "log_params": ("HP_HZ", "LOW_HZ", "LM_HZ", "HM_HZ", "HIGH_HZ", "LP_HZ"), "log_domain": 7, "log_engine_domain": 7,
    "units": {"HP_HZ": 4, "LOW_HZ": 4, "LM_HZ": 4, "HM_HZ": 4, "HIGH_HZ": 4, "LP_HZ": 4},
    "vectors": 2,
    "display_w": 64,
    "display_h": 45,
    "native_display": "eq",
    # A native spectrum display (stacked layers in a display item) is outside the hybrid profiles; Polarity uses the
    # source-document gate for such devices (multiband-fx-4). Its Nitro lints are advisory there: keep them clean.
    "gate": "source-document",
    "choices": [
        ("Low Shape", "LOW_SHAPE", ("Shelf", "Bell"), 0, "Low band shape", "low_shape"),
        ("High Shape", "HIGH_SHAPE", ("Shelf", "Bell"), 0, "High band shape", "high_shape"),
        ("HP Slope", "HP_SLOPE", ("6 dB", "12 dB", "24 dB"), 1, "High-pass slope in dB per octave", "hp_slope"),
        ("LP Slope", "LP_SLOPE", ("6 dB", "12 dB", "24 dB"), 1, "Low-pass slope in dB per octave", "lp_slope"),
        ("Mode", "MODE", ("Clean", "Console", "Passive"), 0,
         "Clean: exact curves. Console: bells narrow as you boost or cut, shelves with a small bump. Passive: broad curves, and a low shelf boost also dips just above", "mode"),
        ("Air", "AIR", ("Air Off", "Air +2", "Air +4", "Air +6"), 0, "Broad high shelf at 14 kHz, in dB", "air"),
    ],
}
