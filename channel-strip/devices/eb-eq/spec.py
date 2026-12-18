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
    ],
    "cols": 5,
    "knob_pos": [(0, 0), (1, 0), (1, 1), (1, 2), (2, 0), (2, 1), (2, 2), (3, 0), (3, 1), (3, 2), (4, 0), (4, 1), (4, 2), (0, 1.5)],
    "chooser_col": [(1, 44), (4, 44), (0, 20), (0, 38)],
    # Option cells (shared frame): MODE and AIR in their own column, titles level with the band titles
    "cells": [(5, -0.5, "MODE", ["MODE"]), (5, 0.5, "AIR", ["AIR"])],
    "knob_size": 1, "knob_w": 15, "knob_h": 12, "pitch_x": 16, "pitch_y": 12, "row0": 6,
    "titles": {"LOW_GAIN":"Gain","LOW_HZ":"Freq","LOW_Q":"Q","LM_GAIN":"Gain","LM_HZ":"Freq","LM_Q":"Q","HM_GAIN":"Gain","HM_HZ":"Freq","HM_Q":"Q","HIGH_GAIN":"Gain","HIGH_HZ":"Freq","HIGH_Q":"Q","HP_HZ":"High-Pass","LP_HZ":"Low-Pass"},
    "chooser_style": 0,
    "section_labels": [(0, "FILTERS"), (1, "LOW"), (2, "LOW-MID"), (3, "HIGH-MID"), (4, "HIGH")],
    "meters": {},
    "revision": 33,
    # 1.0: the frequency knobs turn by octave and show Hz (stored as ln(Hz), as EB WaveFilter's Cutoff). New
    # identifiers, so 0.9 projects reset these six knobs to their defaults instead of reading Hz as ln(Hz).
    "log_params": ("HP_HZ", "LOW_HZ", "LM_HZ", "HM_HZ", "HIGH_HZ", "LP_HZ"), "log_domain": 7, "log_engine_domain": 7,
    "units": {"HP_HZ": 4, "LOW_HZ": 4, "LM_HZ": 4, "HM_HZ": 4, "HIGH_HZ": 4, "LP_HZ": 4},
    "vectors": 2,
    "display_w": 78,
    "display_h": 51,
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
