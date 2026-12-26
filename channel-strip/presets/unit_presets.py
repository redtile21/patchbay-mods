"""The single units' factory presets: what make_unit_presets.py builds and test_unit_presets.py measures.

unit -> preset -> {parameter: value}. Frequencies in Hz, choices by name; what is left out stays at the device's default.
Made for sources peaking around -6 dBFS. The makeup and output gains are set so that a preset comes out about as loud as
its source went in (test_unit_presets.py measures it on the source named in FOR), so that it is chosen for its sound.
"""
PRESETS = {
    "Compressor": {
        "Vocal Leveler": {"MODE": "Opto", "THRESHOLD": -22, "RATIO": 3, "ATTACK": 10, "RELEASE": 100, "KNEE": 12, "SC_HPF": 90, "MAKEUP": 3.5},
        "Drum Punch": {"MODE": "VCA", "THRESHOLD": -26, "RATIO": 4, "ATTACK": 25, "RELEASE": 90, "KNEE": 3, "SC_HPF": 60, "MAKEUP": 2.5},
        "Parallel Smash": {"MODE": "FET", "THRESHOLD": -32, "RATIO": 12, "ATTACK": 1, "RELEASE": 60, "MIX": 35, "MAKEUP": 12},
        "Bass Control": {"MODE": "VCA", "DETECTOR": "Peak", "THRESHOLD": -20, "RATIO": 4, "ATTACK": 3, "RELEASE": 120, "KNEE": 6, "MAKEUP": 6},
        "Mix Glue": {"MODE": "VCA", "DETECTOR": "RMS 50 ms", "THRESHOLD": -26, "RATIO": 2, "ATTACK": 30, "RELEASE": 150, "KNEE": 9, "SC_HPF": 80, "MAKEUP": 2},
        "Warm Bus": {"MODE": "Vari-Mu", "THRESHOLD": -24, "RATIO": 4, "ATTACK": 20, "RELEASE": 300, "SC_HPF": 60, "MAKEUP": 3},
    },
    "EQ": {
        "Vocal Presence": {"MODE": "Console", "HP_HZ": 90, "HP_SLOPE": "12 dB", "LM_GAIN": -2.5, "LM_HZ": 300, "LM_Q": 1.2,
                           "HM_GAIN": 2.5, "HM_HZ": 3500, "HM_Q": 0.8, "AIR": "Air +2", "OUTPUT": -0.5},
        "Low End Weight": {"MODE": "Passive", "HP_HZ": 25, "HP_SLOPE": "24 dB", "LOW_GAIN": 4, "LOW_HZ": 70, "LM_GAIN": -2, "LM_HZ": 320, "OUTPUT": -1},
        "Drum Crack": {"HP_HZ": 28, "LOW_GAIN": 2, "LOW_HZ": 70, "LM_GAIN": -3, "LM_HZ": 420, "LM_Q": 1.1, "HM_GAIN": 2.5, "HM_HZ": 4500,
                       "HM_Q": 0.8, "HIGH_GAIN": 2, "HIGH_HZ": 9000, "OUTPUT": -1},
        "Mud Cut": {"HP_HZ": 40, "LM_GAIN": -4, "LM_HZ": 280, "LM_Q": 0.9, "HM_GAIN": 1, "HM_HZ": 2500, "HM_Q": 0.6, "OUTPUT": 1},
        "Mix Polish": {"MODE": "Console", "HP_HZ": 20, "LOW_GAIN": 1, "LOW_HZ": 70, "LM_GAIN": -1, "LM_HZ": 350, "LM_Q": 0.6,
                       "HIGH_GAIN": 1, "HIGH_HZ": 10000, "AIR": "Air +2", "OUTPUT": 0},
        "Telephone": {"HP_HZ": 400, "HP_SLOPE": "24 dB", "LP_HZ": 3400, "LP_SLOPE": "24 dB", "HM_GAIN": 5, "HM_HZ": 1800, "HM_Q": 1.2, "OUTPUT": 4},
    },
    "Saturation": {
        "Tape Warmth": {"TYPE": "Tape", "DRIVE": 6, "TONE": -0.5, "AUTO_GAIN": True},
        "Tube Vocal": {"TYPE": "Tube", "DRIVE": 9, "BIAS": 0.15, "MIX": 40, "AUTO_GAIN": True},
        "Drum Crunch": {"TYPE": "Diode Ge", "DRIVE": 14, "MIX": 45, "AUTO_GAIN": True, "OVERSAMPLING": True},
        "Bass Growl": {"TYPE": "Transformer", "DRIVE": 14, "TONE": 1, "MIX": 60, "AUTO_GAIN": True},
        "Console Bus": {"TYPE": "Console", "DRIVE": 4, "AUTO_GAIN": True},
        "Top Shine": {"TYPE": "Exciter", "DRIVE": 9, "MIX": 50, "AUTO_GAIN": True, "OVERSAMPLING": True},
    },
    "Limiter": {     # these are for more level, or for safety: not matched to the source
        "Clean Master": {"MODE": "Transparent", "INPUT_GAIN": 3, "CEILING": -1, "RELEASE": 150, "LOOKAHEAD": 4, "AUTO_RELEASE": True},
        "Loud Master": {"MODE": "Loud", "INPUT_GAIN": 7, "CEILING": -1, "RELEASE": 60, "LOOKAHEAD": 2, "AUTO_RELEASE": True},
        "Punchy Drums": {"MODE": "Punchy", "INPUT_GAIN": 5, "CEILING": -1, "RELEASE": 50, "LOOKAHEAD": 1},
        "Peak Catcher": {"MODE": "Transparent", "CEILING": -8, "RELEASE": 80, "LOOKAHEAD": 1.5},
        "Safety Net": {"MODE": "Transparent", "CEILING": -1, "RELEASE": 200, "LOOKAHEAD": 5, "AUTO_RELEASE": True},
    },
}
# the source each preset is measured on; what isn't here uses "mix"
FOR = {"Vocal Leveler": "voice", "Vocal Presence": "voice", "Tube Vocal": "voice", "Peak Catcher": "voice",
       "Drum Punch": "drums", "Parallel Smash": "drums", "Drum Crack": "drums", "Drum Crunch": "drums", "Punchy Drums": "drums",
       "Bass Control": "bass", "Low End Weight": "bass", "Bass Growl": "bass"}
