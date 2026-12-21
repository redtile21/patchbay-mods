"""F1 help for controls that only the 0.9.2 devices have (Bitwig 6.1.7 to 6.1.9 get those from the Launcher).

Copied from help_text.py as released in EB Strip Console 0.9.3. gen_help.py adds an entry only when help_text.py has
none for that key, so the 1.0 text always wins. Remove this file once no Launcher folder serves 0.9 devices."""

HELP = {
    "eb.deesser.freq": "Frequency above which sibilance is detected and, in Split mode, turned down.",
    "eb.eq.high_freq": "Frequency of the high band.",
    "eb.eq.hm_freq": "Centre frequency of the high-mid bell.",
    "eb.eq.hpf": "High-pass filter position, on a log scale from 20 Hz to 20 kHz. At 0 the filter is off. Low-Pass below it in the same column is the low-pass filter, off at 100.",
    "eb.eq.lm_freq": "Centre frequency of the low-mid bell.",
    "eb.eq.low_freq": "Frequency of the band: the corner of a shelf or the centre of a bell.",
    "eb.eq.lpf": "Low-pass filter position, on a log scale from 20 Hz to 20 kHz. At 100 the filter is off.",
    "eb.gate.sc_hpf": "High-pass filter on the detector only, in Hz, so low rumble doesn't open the gate. Below 20 Hz it is off.",
    "eb.strip.match": "Auto gain match: keeps the output as loud as the input (by K-weighted short-term loudness), so you can judge the processing without being fooled by a level change.",
    "eb.visualizer.field_drawing.desc": "Eight frequency bands from 60 Hz (bottom) to 14 kHz (top). Each dot's position is the band's pan, its size and colour its level. The bar behind it is the band's width: none for mono, the whole field when the sides are unrelated, and red when the band goes out of phase (it will thin out in mono). The bar along the bottom is the overall correlation, red below zero.",
    "eb.visualizer.field_drawing.title": "Stereo field",
    "eb.visualizer.grid_drawing.desc": "RMS (blue) and peak (orange) level over about the last six seconds, from -60 dB at the bottom to 0 dB at the top, with lines at -6, -12, -24 and -48 dB.",
    "eb.visualizer.grid_drawing.title": "Level history",
}
