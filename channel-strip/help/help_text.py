"""F1 help for the EB devices, shown in Bitwig's own device help.

Keys are a panel item's help ID plus ".desc" (or ".title"). The device builds give every control the help ID
"eb.<device>.<identifier>" (see devices/common/help_ids.py); the strip's six slots share one entry per control.
Controls tied to a parameter get their title from Bitwig (name and range), so only displays need a ".title".
The eb-strip-console mod answers these keys (mod/gen_help.py writes them into HelpText.java).
"""

DISPLAY_UNIT = ("The IN and OUT meters' needles move at a VU meter's speed over -40 to +6 dB, red above 0; the figure "
                "above each is the peak of the last few seconds, red over 0 dB. ")

HELP = {
    # ---------------- EB Gain ----------------
    "eb.gain.gain": "Output level of the unit, in dB. 0 dB leaves the level unchanged.",
    "eb.gain.pan": "Constant-power pan: the centre keeps its level, and a hard pan sends everything to one side.",
    "eb.gain.width": "Stereo width: 0 % is mono, 100 % unchanged, 200 % twice the side signal for a wider image. "
                     "Width works on the mid and side signals, so the centre stays where it is.",
    "eb.gain.bass_hz": "Makes everything below this frequency mono, for a solid low end, by taking the lows out of the side "
                       "signal (12 dB per octave). Turns evenly by octave; off at 20 Hz.",
    "eb.gain.dc_filter": "Removes DC offset, a constant shift of the waveform that wastes headroom, with a gentle high-pass "
                         "at 5 Hz.",
    "eb.gain.invert_l": "Inverts the polarity of the left channel. Use it to fix a channel recorded out of polarity: it "
                        "comes before Width and Bass Mono, so they work on the corrected signal.",
    "eb.gain.invert_r": "Inverts the polarity of the right channel.",
    "eb.gain.mono": "Sums left and right to mono, to check how a mix holds up in mono.",
    "eb.gain.panel_drawing.title": "Meters",
    "eb.gain.panel_drawing.desc": "Left and right level meters: needles that move at a VU meter's speed over -40 to +6 dB, "
                                  "red above 0. The figure above each is the peak of the last five seconds, red over 0 dB.",

    # ---------------- EB EQ ----------------
    "eb.eq.hp_hz": "High-pass filter frequency, 10 Hz to 20 kHz, evenly by octave. At 10 Hz the filter is off. LP, "
                   "to the right of the bands, is the low-pass filter, off at 20 kHz.",
    "eb.eq.lp_hz": "Low-pass filter frequency, 20 Hz to 20 kHz, evenly by octave. At 20 kHz the filter is off.",
    "eb.eq.hp_slope": "Filter slope: 6, 12 or 24 dB per octave. Each filter has its own, below its "
                      "frequency.",
    "eb.eq.lp_slope": "Low-pass slope: 6, 12 or 24 dB per octave.",
    "eb.eq.low_gain": "Boost or cut of the band, in dB. The four bands (LOW, LOW-MID, HIGH-MID, HIGH) each have Gain, "
                      "Freq and Q in their own column; the LOW column is described here.",
    "eb.eq.low_hz": "Frequency of the band: the corner of a shelf or the centre of a bell. The frequency knobs turn evenly by octave.",
    "eb.eq.low_q": "Width of a bell (higher is narrower), or the slope of a shelf.",
    "eb.eq.low_shape": "The LOW and HIGH bands can be a shelf (everything below or above the frequency) or a bell "
                       "(around it): LOW SHAPE and HIGH SHAPE choose, below the filters' slopes. The two mid bands are always bells.",
    "eb.eq.lm_gain": "Boost or cut of the low-mid bell, in dB.",
    "eb.eq.lm_hz": "Centre frequency of the low-mid bell.",
    "eb.eq.lm_q": "Width of the low-mid bell: higher is narrower.",
    "eb.eq.hm_gain": "Boost or cut of the high-mid bell, in dB.",
    "eb.eq.hm_hz": "Centre frequency of the high-mid bell.",
    "eb.eq.hm_q": "Width of the high-mid bell: higher is narrower.",
    "eb.eq.high_gain": "Boost or cut of the high band, in dB.",
    "eb.eq.high_hz": "Frequency of the high band.",
    "eb.eq.high_q": "Slope of the high shelf, or width of the high bell (higher is narrower).",
    "eb.eq.high_shape": "High band as a shelf (everything above the frequency) or a bell (around it).",
    "eb.eq.mode": "Clean: exact curves. Console: bells narrow as you boost or cut, and shelves get a small bump. "
                  "Passive: broad curves, and a low shelf boost also dips just above its frequency.",
    "eb.eq.air": "A broad high shelf at 14 kHz (+2, +4 or +6 dB) on top of the four bands, for open, airy highs.",
    "eb.eq.output": "Level after the EQ, -24 to +24 dB. Use it to match the loudness after a boost or cut, so that you compare "
                    "the tone and not the level. The OUT meter shows it; the curve and the spectrum stay where they are.",
    "eb.eq.spectrum.title": "Response and spectrum",
    "eb.eq.spectrum.desc": "The spectrum after the bands and filters, before OUTPUT (white, with a warm colour rising behind it for each frequency's level: "
                          "dark brown is quiet, cream is loud; when something would rise out of the window, the whole spectrum turns down to "
                          "fit) with the EQ's response curve on top: a yellow line for the filters and a "
                           "coloured line and point for each band. The line at the top gives the frequency, gain and Q of the band you moved "
                          "last, or a filter's frequency and slope. A modulated band takes that line only when it starts to move.",
    "eb.eq.panel_drawing.title": "Response curve",
    "eb.eq.panel_drawing.desc": "The EQ's overall response, drawn over the spectrum. The IN and OUT meters' needles move "
                               "at a VU meter's speed over -40 to +6 dB, red above 0.",

    # ---------------- EB Compressor ----------------
    "eb.compressor.input_gain": "Gain into the compressor, in dB: it drives the detector harder and moves both sides of "
                                "Mix, so it sets how hard the compressor works without moving the threshold.",
    "eb.compressor.threshold": "Level above which compression starts, in dB.",
    "eb.compressor.ratio": "How strongly the level above the threshold is reduced: at 4:1, 4 dB over the threshold comes "
                           "out as 1 dB over.",
    "eb.compressor.attack": "How fast the compressor reacts once the level goes over the threshold, in ms. Slower lets "
                            "more of each transient through.",
    "eb.compressor.release": "How fast the compressor lets go once the level falls, in ms.",
    "eb.compressor.makeup": "Gain added after compression, to make up for the level it takes away. With Auto Makeup on, "
                            "it adds to the automatic amount.",
    "eb.compressor.auto_makeup": "Adds makeup gain worked out from the settings: half the reduction the curve gives at "
                                 "0 dBFS, for the Threshold, Ratio, Knee and Mode. It changes only when a control does, so it "
                                 "never pumps against the compression.",
    "eb.compressor.knee": "Width of the soft knee in dB: compression eases in over this range around the threshold. "
                          "0 is a hard knee.",
    "eb.compressor.mix": "Dry/wet mix in percent. Below 100 % blends in the uncompressed signal (parallel compression).",
    "eb.compressor.sc_hpf": "High-pass filter on the detector only, in Hz (12 dB per octave), so the low end doesn't drive "
                            "the compressor. Below 20 Hz it is off.",
    "eb.compressor.stereo_link": "How much the two channels share the same gain reduction: 100 % keeps the stereo image "
                                 "steady, 0 % compresses each side on its own.",
    "eb.compressor.detector": "Peak follows every peak; RMS follows the average level for smoother compression, over "
                              "10 ms or a steadier 50 ms. Opto and Vari-Mu always use RMS (10 ms when Peak is chosen).",
    "eb.compressor.mode": "Character of the compressor. VCA: clean and fast with a hard knee. Opto: smooth, with a "
                          "two-stage, program-dependent release. FET: very fast and gritty. Vari-Mu: gentle, with a soft "
                          "knee and a ratio that rises with level. The knob clicks between the four.",
    "eb.compressor.panel_drawing.title": "Transfer curve and meters",
    "eb.compressor.history.title": "History",
    "eb.compressor.history.desc": DISPLAY_UNIT + "About the last six seconds, drawn over the curve, newest at the right. "
                                  "Grey: the input level. Orange: the output level. Both use the curve's output scale, "
                                  "labelled in dB at the left. Red: the gain reduction, hanging from the top on the same dB "
                                  "scale, so 12 dB of reduction reaches the 0 dB line.",
    "eb.compressor.panel_drawing.desc": DISPLAY_UNIT + "The curve shows input level against output level, with the threshold "
                                        "(THR) as a dashed line and a red pointer on the input meter, and a dot for the current "
                                        "level, red while compressing. GR is the held gain reduction in dB.",

    # ---------------- EB Saturation ----------------
    "eb.saturation.drive": "How hard the signal is pushed into the curve, in dB. More drive gives more harmonics and "
                           "more compression of the peaks.",
    "eb.saturation.bias": "Makes the curve asymmetric, which adds even harmonics (a warmer, thicker sound).",
    "eb.saturation.tone": "Tilt EQ around 1 kHz after the curve: negative is darker, positive brighter.",
    "eb.saturation.mix": "Dry/wet mix in percent. Below 100 % blends in the clean signal.",
    "eb.saturation.output": "Output level in dB.",
    "eb.saturation.type": "Tape: the highs saturate first, with a head bump around 75 Hz and a softer top as you drive "
                          "it. Tube: even harmonics that grow with the level. Soft Clip and Hard Clip: plain curves. "
                          "Transformer: the lows hit the core harder. Console: a gentle, forward knee. Exciter: adds "
                          "harmonics to the highs only. Diode Si: clean, then a hard knee. Diode Ge: soft, early and dark.",
    "eb.saturation.auto_gain": "Keeps the output at the input's level (measured over about 0.3 s), whatever the drive "
                               "and type, so you hear the change in tone rather than in loudness.",
    "eb.saturation.oversampling": "Quality: on runs the curve at 4x the sample rate, off at 2x. Both are anti-aliased "
                                  "(no harsh, unrelated tones when driven hard); 4x is cleaner still on bright sounds "
                                  "and costs more CPU. The unit always delays the audio by 8 samples and Bitwig "
                                  "compensates for it. The strip's 2X lamp sets it for every unit.",
    "eb.saturation.panel_drawing.title": "Curve and meters",
    "eb.saturation.panel_drawing.desc": DISPLAY_UNIT + "The curve shows how input maps to output with the current type, "
                                        "drive and bias, and the dot marks the current level.",

    # ---------------- EB Limiter ----------------
    "eb.limiter.input_gain": "Gain into the limiter, in dB: raise it to make the signal louder against the ceiling.",
    "eb.limiter.ceiling": "The highest level the output reaches, in dBFS.",
    "eb.limiter.release": "How fast the limiter recovers after a peak, in ms.",
    "eb.limiter.lookahead": "How far ahead the limiter looks, in ms: how early the gain starts to turn down before a "
                            "peak arrives. Longer is smoother, shorter keeps more punch. The limiter always delays the "
                            "audio by 320 samples (6.7 ms at 48 kHz), whatever Lookahead is, and Bitwig compensates "
                            "for it. At 96 kHz and above Lookahead reaches as far as that delay allows (3.3 ms at 96 "
                            "kHz).",
    "eb.limiter.stereo_link": "How much the two channels share the same gain reduction: 100 % keeps the stereo image "
                              "steady, 0 % limits each side on its own. The ceiling holds at every setting.",
    "eb.limiter.mode": "Transparent limits cleanly. Punchy soft-clips the peaks first, so more of the punch survives. "
                       "Loud clips harder and releases faster.",
    "eb.limiter.auto_release": "Program-dependent release: short peaks recover fast, while sustained limiting recovers "
                               "slowly, to avoid pumping.",
    "eb.limiter.true_peak": "Also limits the peaks between samples (true peak), which can otherwise go over the ceiling "
                            "after conversion or encoding.",
    "eb.limiter.panel_drawing.title": "Transfer curve and meters",
    "eb.limiter.history.title": "History",
    "eb.limiter.history.desc": DISPLAY_UNIT + "About the last six seconds, drawn over the curve, newest at the right. Grey: "
                           "the input level. Orange: the output level. Red: gain reduction hanging from the top on the same dB scale. Grey and orange use "
                           "the curve's output scale (-30 to +6 dB, labelled at the left).",
    "eb.limiter.panel_drawing.desc": DISPLAY_UNIT + "The curve shows input against output, flattening at the ceiling "
                                     "(CEIL, the dashed line). The red ladder (GR) is the gain reduction from the top down, "
                                     "with its held value lit and in dB above.",

    # ---------------- EB Gate ----------------
    "eb.gate.threshold": "Level below which the gate closes, in dB.",
    "eb.gate.range": "How far the gate turns the signal down when closed, in dB.",
    "eb.gate.hysteresis": "The gate closes this many dB below the threshold, so it doesn't chatter on signals hovering "
                          "around it.",
    "eb.gate.attack": "How fast the gate opens, in ms.",
    "eb.gate.hold": "How long the gate stays open after the signal falls below the threshold, in ms.",
    "eb.gate.release": "How fast the gate closes, in ms.",
    "eb.gate.sc_hz": "High-pass filter on the detector only, in Hz, so low rumble doesn't open the gate. Turns evenly "
                     "by octave; off at 10 Hz.",
    "eb.gate.ratio": "Expander mode only: below the threshold, each dB the input falls takes the output down by this "
                     "many dB (1:2 turns 6 dB below into 12 dB below), at most by the range.",
    "eb.gate.mode": "Gate: turns the signal down by the full range below the threshold. Expander: turns it down "
                    "gradually (by the Ratio below the threshold), at most by the range. The gate looks 2 ms ahead, so it "
                    "is open when a hit arrives: the device adds 96 samples of latency, which Bitwig compensates.",
    "eb.gate.panel_drawing.title": "Transfer curve and meters",
    "eb.gate.history.title": "History",
    "eb.gate.history.desc": DISPLAY_UNIT + "About the last six seconds, drawn over the curve, newest at the right. Grey: "
                           "the input level. Orange: the output level. Red: gain reduction hanging from the top on the same dB scale. Grey and orange use "
                           "the curve's output scale (-80 to 0 dB, labelled at the left).",
    "eb.gate.panel_drawing.desc": DISPLAY_UNIT + "The curve shows input against output, dropping below the threshold "
                                  "(THR, the dashed line and the red pointer on the input meter). The red ladder (GR) is how "
                                  "far the gate is turning down, with its held value lit and in dB above.",

    # ---------------- EB De-esser ----------------
    "eb.deesser.freq_hz": "Frequency above which sibilance is detected and, in Split mode, turned down. Turns evenly by "
                          "octave.",
    "eb.deesser.threshold": "Sibilance level above which the de-esser acts, in dB. Detect sets how that level is measured.",
    "eb.deesser.range": "The most the de-esser turns down, in dB.",
    "eb.deesser.release": "How fast the de-esser lets go after a sibilant, in ms.",
    "eb.deesser.mode": "Split: turns down only the band above the frequency. Wide: turns down the whole signal while "
                       "sibilance is detected.",
    "eb.deesser.detect": "Absolute: the level of the sibilance itself, so quiet passages may go untreated. Relative: the "
                         "sibilance compared with the whole signal, so it works the same on quiet and loud passages. "
                         "Relative reads as if the signal peaked at -18 dB; below -50 dB it lets go, so hiss is left alone.",
    "eb.deesser.listen": "Plays only what the detector hears, the band above the frequency, to help you find the "
                         "sibilance. Turn it off again afterwards.",
    "eb.deesser.spectrum.title": "Spectrum",
    "eb.deesser.spectrum.desc": "The output spectrum (white), with the de-esser's response drawn on top. The warm colour "
                                "rising behind it is each frequency's level: dark brown is quiet, then amber, cream is loud. "
                                "When something would rise out of the window, the whole spectrum turns down to fit.",
    "eb.deesser.panel_drawing.title": "Response and meters",
    "eb.deesser.panel_drawing.desc": DISPLAY_UNIT + "The response, drawn over the output spectrum, shows the band being "
                                     "turned down (orange) and by how much right now; the dashed line is the frequency (KHZ) "
                                     "and the faint line the Range. The red ladder (GR) is the gain reduction, with its held "
                                     "value lit and in dB above.",

    # ---------------- EB Transient ----------------
    "eb.transient.attack": "More (positive) or less (negative) attack on each hit, in percent.",
    "eb.transient.sustain": "More (positive) or less (negative) sustain after each hit, in percent.",
    "eb.transient.output": "Output level in dB.",
    "eb.transient.mix": "Dry/wet mix in percent.",
    "eb.transient.speed": "How long a transient lasts: Fast for clicks and hats, Medium for most drums, Slow for toms "
                          "and bass.",
    "eb.transient.ceiling": "Holds back the boost from Attack and Sustain so it doesn't push the output over this level, "
                            "in dB. It never turns the original signal down, so a hit that is already louder, or an Output "
                            "above 0 dB, can still pass it. Off at 6 dB.",
    "eb.transient.panel_drawing.title": "History and meters",
    "eb.transient.panel_drawing.desc": DISPLAY_UNIT + "The ladder (GAIN) shows the gain change right now from its middle: "
                                       "up (amber) for more, down (red) for less. The number above is the largest change of "
                                       "the last second. The red pointer on the output meter is the Ceiling. The device looks "
                                       "96 samples ahead (2 ms at 48 kHz) to catch the front of each hit, and Bitwig "
                                       "compensates that latency.",
    "eb.transient.history.title": "History",
    "eb.transient.history.desc": DISPLAY_UNIT + "About the last six seconds, newest at the right. Grey: the input level. Orange: "
                                 "the output level. Both use the scale at the left (-60 to 0 dB). Red: the gain change, "
                                 "above the middle line for more and below it for less, on the scale at the right (-18 to "
                                 "+18 dB).",

    # ---------------- EB Clipper ----------------
    "eb.clipper.input_gain": "Gain into the clipper, in dB.",
    "eb.clipper.ceiling": "The level the clipper clips at, in dBFS. It isn't a true ceiling: the anti-aliasing filters "
                          "smooth each clipped peak, which can lift it a few dB over (most on bright sounds driven "
                          "hard), and undoing the Tilt lifts the band that was clipped. For a true ceiling, follow it "
                          "with EB Limiter.",
    "eb.clipper.softness": "0 is a hard clip; higher values start rounding the peaks earlier, for a softer sound.",
    "eb.clipper.tilt": "Tilt EQ around 1 kHz before the clipper, undone after it: positive clips the highs harder, "
                       "negative the lows.",
    "eb.clipper.delta": "Listen to only what the clipper removes, to hear exactly what it does.",
    "eb.clipper.auto_gain": "Turns the output down by the input gain, so pushing into the clipper keeps the level matched.",
    "eb.clipper.oversampling": "Quality: on clips at 4x the sample rate, off at 2x. Both are anti-aliased (no harsh, "
                               "unrelated tones when driven hard); 4x is cleaner still on bright sounds and costs more "
                               "CPU. The unit always delays the audio by 8 samples and Bitwig compensates for it. The "
                               "strip's 2X lamp sets it for every unit.",
    "eb.clipper.panel_drawing.title": "Transfer curve and meters",
    "eb.clipper.history.title": "History",
    "eb.clipper.history.desc": DISPLAY_UNIT + "About the last six seconds, drawn over the curve, newest at the right. Grey: "
                           "the input level. Orange: the output level. Red: clip amount hanging from the top on the same dB scale. Grey and orange use "
                           "the curve's output scale (-30 to +6 dB, labelled at the left).",
    "eb.clipper.panel_drawing.desc": DISPLAY_UNIT + "The curve shows input against output, rounding into the ceiling (CEIL). "
                                     "The red ladder (CLIP) is how much is being clipped.",

    # ---------------- EB BlackStrip ----------------
    "eb.strip.slot_type": "The unit in this slot: Gain, EQ, Compressor, Saturation, Limiter, Gate, De-esser, Transient, "
                          "Clipper or Visualizer, or Bypass for an empty slot. Choosing one loads that unit (with the "
                          "EB Strip Console mod); each slot remembers its last settings per unit type for the session.",
    "eb.strip.slot_k1": "The slot's first macro knob, linked to the loaded unit's most important control (for example "
                        "Threshold on the Compressor). Its name and value are shown above it.",
    "eb.strip.slot_k2": "The slot's second macro knob, linked to one of the loaded unit's main controls.",
    "eb.strip.slot_k3": "The slot's third macro knob, linked to one of the loaded unit's main controls.",
    "eb.strip.move": "The arrows beside each slot's top knob swap it with its neighbour, moving the units and their "
                     "settings.",
    "eb.strip.slot_drawing.title": "Slots",
    "eb.strip.slot_drawing.desc": "The six slots run left to right and all work the same way; slot 1 is described here. "
                                  "The face shows the unit in the slot with its input and output levels, and its gain reduction on "
                                  "dynamics units. Under each macro knob, a glass strip shows its name and value for that unit.",
    "eb.strip.character": "A gentle colour stage after the slots: Clean, Analog (light console), Tube (even harmonics) "
                          "or Tape (soft highs, low bump).",
    "eb.strip.character_amount": "How strong the character is: 0 % is clean, 50 % the standard voicing, 100 % twice as "
                                 "much drive and colour.",
    "eb.strip.character_input": "Also adds the character on the way in, before the slots, like a console's input and "
                                "output stages. The INPUT lamp is lit when it is on.",
    "eb.strip.ab": "Flips between two complete versions of the strip (units, settings, Out and Character). The "
                   "first flip makes B a copy of A; the A/B lamp is lit on B. Both are saved with the project.",
    "eb.strip.oversampling": "2x oversampling for the whole strip: the Character stage, and the Saturation and Clipper "
                             "units in the slots, which follow it. The 2X lamp is lit when it is on.",
    "eb.strip.in_meter.title": "Input meter",
    "eb.strip.in_meter.desc": "The strip's input level, with a five-second peak hold.",
    "eb.strip.out_meter.title": "Output meter",
    "eb.strip.out_meter.desc": "The output level with peak hold, and readouts: short-term loudness (LUFS), integrated "
                               "loudness (INT: green within 1 LU of the target, orange above, blue below), true peak, the "
                               "gain being learned (MATCH, while L is lit) and the stereo correlation bar (CORR, red "
                               "below zero).",
    "eb.strip.output_gain": "Output level of the strip, in dB. Learn (L) sets it for you; you can still turn it.",
    "eb.strip.learn": "Learn Output Gain: click L while the music plays. It measures about five seconds of sound, then sets Out "
                      "so the output is as loud as the input, and a level change doesn't fool you. L is orange while it "
                      "learns, with the gain so far above. Click it again to cancel. After changing settings, learn again.",
    "eb.strip.lufs_target": "Loudness target for the INT readout: -6, -8 or -10 LUFS (loud masters), -14 (streaming) or -16.",
    "eb.strip.lufs_reset": "Restarts the integrated loudness measurement.",

    # ---------------- EB Visualizer ----------------
    "eb.visualizer.show_spectrum.title": "Spectrum button",
    "eb.visualizer.show_spectrum.desc": "Shows the spectrum. Four displays can be on at once, in this order from left to right: with four on, the other buttons give way to plain names until you turn one off. A display that is off does no analysis.",
    "eb.visualizer.show_spectrogram.title": "Spectrogram button",
    "eb.visualizer.show_spectrogram.desc": "Shows the spectrogram.",
    "eb.visualizer.show_waveform.title": "Waveform button",
    "eb.visualizer.show_waveform.desc": "Shows the waveform.",
    "eb.visualizer.show_level.title": "Level button",
    "eb.visualizer.show_level.desc": "Shows the level history.",
    "eb.visualizer.show_goniometer.title": "Goniometer button",
    "eb.visualizer.show_goniometer.desc": "Shows the goniometer.",
    "eb.visualizer.show_bands.title": "Bands button",
    "eb.visualizer.show_bands.desc": "Shows the stereo field in eight bands.",
    "eb.visualizer.spectrum.title": "Spectrum",
    "eb.visualizer.spectrum.desc": "The live spectrum (white). When something would rise out of the window, the whole line turns down to fit; the colours and the note stay true. The colour rising behind it is each frequency's level: blue is quiet, then teal and yellow, red is loud. The white mark at the bottom is the strongest tone from 40 Hz to 5 kHz; its note (C3 is middle C) and frequency in Hz are at the top right.",
    "eb.visualizer.spectrogram.title": "Spectrogram",
    "eb.visualizer.spectrogram.desc": "The last four seconds, newest at the right, with low frequencies at the bottom and high at the top: 72 bands, seven to an octave, so single harmonics show as lines. Colour is level, as in the spectrum: blue is quiet, then teal and yellow, red is loud. High frequencies are lifted 3 dB an octave so they show.",
    "eb.visualizer.waveform.title": "Waveform",
    "eb.visualizer.waveform.desc": "The mono sum over about the last six seconds, coloured by pitch: red is low (below 200 Hz), green is mid, blue is high (above 2 kHz).",
    "eb.visualizer.level.title": "Level history",
    "eb.visualizer.level.desc": "Momentary loudness in LUFS (blue, over 400 ms) and peak level (orange) over about the last six seconds, from -60 dB at the bottom to 0 dB at the top. The numbers are the loudness now and the highest peak of the last five seconds, red when it reaches 0 dB.",
    "eb.visualizer.goniometer.title": "Goniometer",
    "eb.visualizer.goniometer.desc": "The stereo image drawn as by a beam, newest brightest. Upright and green is mono, leaning to L or R is panned, and flat and red is out of phase (it will thin out in mono). It scales itself, so quiet sound fills it too. The bar along the bottom is the correlation: right is in phase, left and red is out of phase.",
    "eb.visualizer.bands.title": "Stereo bands",
    "eb.visualizer.bands.desc": "Eight frequency bands from 50 Hz (bottom) to 11 kHz (top). Each dot's position is the band's pan, its size and colour its level (blue quiet, red loud). The bar behind it is the band's width: none for mono, the whole field when the sides are unrelated. Its colour runs from green (in phase) to red (out of phase). The bar along the bottom is the overall correlation.",
}

# Each device's root group is its one help section; its label in the help view.
SECTIONS = {
    "gain": "EB Gain", "eq": "EB EQ", "compressor": "EB Compressor", "saturation": "EB Saturation",
    "limiter": "EB Limiter", "gate": "EB Gate", "deesser": "EB De-esser", "transient": "EB Transient",
    "clipper": "EB Clipper", "strip": "EB BlackStrip", "visualizer": "EB Visualizer",
}
for _dev, _name in SECTIONS.items():
    HELP.setdefault(f"eb.{_dev}.title", _name)
