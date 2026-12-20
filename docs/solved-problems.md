# Solved problems

One line per problem this project (or someone else's) has already solved, and where the working solution is. Check
this list before designing anything; copy the solution and cite it. When you solve something new, add a line.

Paths are in this repository unless they name another one. `Patchbay-devices` is
[redtile21/Patchbay-devices](https://github.com/redtile21/Patchbay-devices) (`~/dev/Patchbay-devices`). Bitwig's
internal names change with every build: the files below always hold the current ones.

## Mods: talking to Bitwig

| Problem | Solved in | Notes |
|---|---|---|
| A right-click menu item on devices, tracks or browser items | `wigtable/src/dev/redtile21/wigtable/bitwig/WavetableActions.java`, `default-tracks/src/dev/local/defaulttracks/TrackActions.java` | `action-menu-composition-framework` (`ActionProvider`). |
| The tracks in "the selection", whatever Bitwig passes | `arrangements/src/dev/local/arrangements/TrackSelection.java` (copied in default-tracks, eb-strip-console) | Looks for tracks without naming Bitwig's selection class. |
| A settings section on Bitwig's Settings page | `wigtable/src/dev/redtile21/wigtable/bitwig/EditorSettings.java`, `save-new-version/src/dev/local/savenewversion/VersionSettings.java` | `preferences-composition-framework` (`PreferenceProvider`). |
| A folder picker (Bitwig runs AWT headless) | `default-tracks/src/dev/local/defaulttracks/FolderChooser.java` | The system's own dialog. |
| A block in the Inspector / Project Panel | `arrangements/src/dev/local/arrangements/ArrangementBlock.java` | `inspector-composition-framework` (`BlockContext`, `Rows`). |
| A docked panel (lower-panel tab with a bottom-bar button) | `wigtable/src/dev/redtile21/wigtable/bitwig/WavetablePanels.java` | `panel-management-framework` (`PanelProvider`). |
| Showing that panel from code | `wigtable/src/dev/redtile21/wigtable/bitwig/PanelShow.java` | Public `Views.nodes`, no reflection. |
| A panel that opens at a usable height | `wigtable/src/dev/redtile21/wigtable/bitwig/PanelHeight.java` | Grows the divider above the view's node when it is shown. A splitter's saved position is the kept side's size in layout units (size modes) or its share (proportion modes), per its `dXp` mode; read from Bitwig 6.1.10's splitter widget, as Framework: Panels' `Stack.equalise` uses it. Seen working live, 2026-12-14 (the lower panel: a share). |
| A Bitwig dialog showing devices' own chain widgets | `eb-strip-console/src/dev/local/ebstrip/StripView.java` | |
| Run a Bitwig command, then act on its result | `default-tracks/src/dev/local/defaulttracks/BounceToDefault.java` | |
| Data saved in the project without a document field | `arrangements/src/dev/local/arrangements/Fields.java` | Hidden text fields on tracks. |
| A sidecar or backup file next to the project | `arrangements/src/dev/local/arrangements/Backup.java`, `.../Trash.java` | |
| Replacing a file that Windows has open (OneDrive) | `arrangements/src/dev/local/arrangements/Replace.java` | |
| Class names in the log that survive Patchbay's renaming | `*/src/**/Names.java` | Don't call `Class.getName()`. |
| The file behind a browser item (search results and folder view) | `wigtable/src/dev/redtile21/wigtable/bitwig/BrowserFiles.java` | |
| Files dropped onto a panel (Finder, Explorer, Bitwig's browser) | `wigtable/src/dev/redtile21/wigtable/bitwig/FileDrop.java` | Bitwig's own drop area. |
| Reading and loading a device's wavetable | `wigtable/src/dev/redtile21/wigtable/bitwig/DeviceWavetables.java` | |
| Bitwig keeps playing an old wavetable after the file changed | `wigtable/src/dev/redtile21/wigtable/core/AppliedCopies.java` | The engine caches by file name: give each load a new name. |
| F1 help texts for our own devices | `eb-strip-console/src/dev/local/ebstrip/HelpText.java`, or a `<Device>.help.properties` file read by SenPi's Framework Device Help (`Patchbay-devices/EB WaveFilter/source/help.py`) | The second needs a Device Help build that runs on 6.1.10 (not released yet). |
| Shortcut key (Cmd on macOS, Ctrl elsewhere) and key names | `wigtable/src/dev/redtile21/wigtable/bitwig/Platform.java` | Never test the Ctrl bit: on macOS Ctrl-click is a right-click. |
| Keys inside a panel (Undo, Delete, arrows) | `wigtable/src/dev/redtile21/wigtable/bitwig/EditorKeys.java` | Re-take focus after a click. |

## Mods: panel UI

See [bitwig-ui-cheatsheet.md](bitwig-ui-cheatsheet.md) for the building blocks and the size budget.

| Problem | Solved in |
|---|---|
| A dropdown inside a panel (no framework offers one) | `wigtable/src/dev/redtile21/wigtable/bitwig/Dropdown.java`; with `get` returning −1 it works as a command menu |
| A value control (drag, Shift for fine, double-click resets) | `wigtable/src/dev/redtile21/wigtable/bitwig/Amount.java` |
| Painting a widget and taking mouse drags | `wigtable/src/dev/redtile21/wigtable/bitwig/WaveCanvas.java` |
| Text in a painted widget, in Bitwig's font | `wigtable/src/dev/redtile21/wigtable/bitwig/Ink.java` |
| Card headings, a painted main button | `wigtable/src/dev/redtile21/wigtable/bitwig/Caption.java`, `.../ApplyButton.java` |
| Cards, bars, segmented toggles, one-line cards, a text field with a frame | `EditorView.card / inlineCard / bar / segment / fieldBox` in `wigtable/src/dev/redtile21/wigtable/bitwig/EditorView.java` |
| Shortening text that would widen a row | `EditorView.cut` (labels never shorten themselves) |

## Devices (`.bwdevice`)

| Problem | Solved in | Notes |
|---|---|---|
| An FX slot whose latency Bitwig compensates | polarity's Multiband FX-4 ([polarity/bitwig-devices](https://github.com/polarity/bitwig-devices), `devices/multiband-fx-4`); used in `Patchbay-devices/EB WaveFilter` | A 0-sample latency marker as the slot's input, the chain return straight into the mixer, the dry path through one `delay_compensation` atom, the device's latency marker once after the mixer. Our two invented wirings made Bitwig's delay compensation loop. |
| A device's own fixed latency | TableShaper's and Multiband FX-4's latency marker after the DSP; used in `EB Limiter` 1.0 | One `processing_delay_placeholder_component` after the Nitro core, unit 0, the core's real delay in samples (EB Limiter: 320 at every rate). Unit 1, "samples at 44.1 kHz", isn't scaled: Bitwig compensated 294 at 48 kHz. Null test against a polarity-inverted copy: aligned to the sample, unity gain (macOS 6.1.10, 2026-12-16). |
| Device slots in series (a strip) with a latent device in one | EB BlackStrip (`channel-strip/devices/eb-strip/strip_document.py`, `latency.nitro`), live 2026-12-17 | `handle_pdc_separately#13583` = true on every `nested_device_chain_slot` (off: compensation ran away past 2 s) and keep the note input; with it on, Bitwig ignores the slots' latency, so the device totals its units' fixed latencies and reports them through one dynamic latency marker (class 1438, fed by a Nitro `value_outport i32 processing_latency`) at its output. |
| The FX slot's box on the panel | `component_display_panel_item` bound to the slot, as Multiband FX-4 does | |
| A parameter in Hz (log domain) | animatek's atek303 ([animatek/animatek-bitwig](https://github.com/animatek/animatek-bitwig)); `Patchbay-devices/EB WaveFilter` | A LOG-domain value is stored as ln(Hz): store ln 20..ln 20000, and `engine_domain` is what the Nitro receives. |
| A panel that looks like Bitwig's own devices | atek303's native panel; `Patchbay-devices/EB WaveFilter/source` (`native_panel`) | Framed sections, titled knobs. |
| A wavetable view that follows Position in 3D | `Patchbay-devices/EB WaveFilter` | Bitwig redraws the table view only when something under it repaints: keep a continuously drawn backdrop behind it. |
| Showing the frame at Position as a curve (a waveshaper's transfer curve) | `Patchbay-devices/EB TableShaper` | A second `wavetable_panel_item` on the same table and Position with `use_3d_view`, `show_title` and `allow_browsing` off. Full detail, no DSP: a shader gets only about 288 bits, too few for a fold. Works (live), but plain: EB TableShaper moved on to a scope in tiles (next row). |
| More display data than one shader's 12 floats (a scope) | `Patchbay-devices/EB TableShaper` (gen.py `TILE`, `scope_tile.sksl`, DESIGN.md milestone 3) | Several drawings side by side, each fed by its own small Nitro unit; the main unit streams one point a sample to them, each keeps its share (units hold state, shaders don't). Eight worked live (EB TableShaper). Make the shaders opaque: neighbouring drawings overlap by a pixel, so a semi-transparent fill shows a bright line at each join. |
| A .wt dropped on a device makes a Polymer | `Patchbay-devices/EB TableShaper` (DESIGN.md, milestone 3) | Only the table view takes the drop; anywhere else on the device Bitwig makes a new Polymer. Say so in the table view's tooltip and help. |
| A wavetable inside a device | `Patchbay-devices/EB WaveFilter` (`wavetable_lfo_atom`, read one point per sample) | |
| Reading a frame end to end without wrapping (a curve, not a cycle) | `Patchbay-devices/EB TableShaper/source/scan.nitro` | WaveFilter's scan wraps point 2047 → 0; if the LFO answers a sample late, point 0 gets point 2047's value. TableShaper's window holds its ends instead. |
| Pops while a wavetable is read into a cache that is playing (a new table, steep curves fading out) | `Patchbay-devices/EB TableShaper` (gen.py readout and step choice, DESIGN.md "Live test 5") | Write each pass into a spare buffer and swap it in only when the whole pass has arrived; skip a pass that is the same table a point shifted (the LFO may answer late on one pass and not the next: a staircase then jumps by a point); crossfade about 15 ms whenever the chosen curve changes other than by Position crossing a step. After a table change keep the old steps (stale) and play them until re-read, rather than letting one far new step stand in, and don't blend new steps far apart. Drop the pass in which the change is detected: Bitwig switches the table mid-pass, so it is half old, half new. Walk the steps coarse to fine (bit-reversed) so a new table is covered in under a second. Writing in place popped: half the curve old, half new. |
| A container device driving its units | `channel-strip/` (EB BlackStrip), see [channel-strip/DESIGN.md](../channel-strip/DESIGN.md) | |
| F1 help callouts | [field notes](building-bitwig-devices-and-mods.md) (F1 help); EB WaveFilter's sections | A callout shows only inside a group with a help ID below the root. |
| Following the project's tempo and position (transport) | polarity's Halftime ([polarity/bitwig-devices](https://github.com/polarity/bitwig-devices) `devices/halftime`, README and `build.py`) | Transport outputs 0 Playing, 1 Beat Time, 2 Beats per Frame, 9 Bar Length; Beat Time and Bar Length as double-precision inputs. Verified there on 6.1.3, not by us. |
| How Bitwig's own device does some DSP (filter, saturation, envelope, dynamics) | Its native module, decompiled locally: `tools/nitro-corpus.py` → `~/dev/_scratch/nitro-corpus-<version>/src/` (field notes, "Reading Bitwig's own DSP") | Copy the technique, not the code; never commit the corpus. |
| A delay line / ring buffer in Nitro | polarity's Stutter and Halftime (`devices/stutter/stutter.nitro`), Spurlauf (`devices/spurlauf`, a 16 s stereo buffer) | Not by us yet. Spurlauf's README: Nitro has no file or bulk-memory interface, so a buffer can't be saved or loaded. |
| An envelope follower (peak or RMS detector) | `channel-strip/devices/eb-compressor/compressor.nitro` (detector path) | |
| Ducking triggered by notes or another track's audio | SenPi's Duckman ([fchorney/sp-bitwig-devices](https://github.com/fchorney/sp-bitwig-devices), `Bitwig-6.1.7/Duckman.bwdevice`) | A published device only; read its document with the blueprint's tools. |
| A bipolar knob (its arc drawn from the centre) | `channel-strip/devices/eb-gain/demo_document.py` `parameter()` | Automatic: `value_origin#3014` is 2 whenever min < 0 < max, so give the range a symmetric span around 0 (EB Clipper/Limiter Input -24..+24, EB Saturation Drive -36..+36). After changing any range or default, re-run the unit's `make_project.py`: the preflight control contract stores `defaultNormalized`, and a stale one fails PANEL014. Also rescale any display lane packed from that value (EB Saturation's Drive lane), and check caps that assumed the old range (EB Saturation's Auto Gain boost). |
| A knob that turns evenly by octave and shows Hz | EB WaveFilter `source/spec.py`; `channel-strip/devices/eb-eq/spec.py`, `eb-gate/spec.py` (`log_params`) | Store ln(Hz): `log_domain` 7, `log_engine_domain` 7, `units` 4, and `exp()` in the Nitro. Give it a new identifier (old saved values would be read as ln). The hybrid profile's v1 control contract accepts only linear knobs (PANEL014 "requires linear domain"), so such a unit uses `"gate": "source-document"` and `scripts/modulator_preflight.py`, which reads recallSafety only for Grid modules (NITRO007 stays advisory). |
| A device's DSP sets one of its own knobs, saved with the project (Learn, Normalize, dice) | polarity's Normalizer (Auto Gain) and Step Sequencer (dice) in [polarity/bitwig-devices](https://github.com/polarity/bitwig-devices); EB BlackStrip Learn (`channel-strip/devices/eb-strip/learn.nitro.tmpl`, `strip_document.py`) | Make the parameter a `settable_decimal_value_atom` (2037) and connect it to an `event_outport f32`, sent once. Not a `value_outport`: it sends its initial value when a project loads and overwrites the saved one. The writing component must not read that parameter. Booleans can't be written, so a Learn button is a trigger (239, item 1880) with a drawing over it that shows its state (clicks pass through). Bitwig has no L icon file. No mod needed. |
| Toast "unknown identifier …" when a device panel (or the strip's expanded view) opens | `channel-strip/devices/common/help_ids.py` (`check_expressions`) | A panel expression names a parameter that was renamed or removed; its item then stays put. Preflight doesn't see it. The EB builders now stop on any name that isn't a parameter of the device. |
| A spectrogram, or any scrolling picture, in a device panel | `channel-strip/devices/eb-visualizer` (`gen_units.py`, `spectro.nitro`, `gen_shaders.py` `SONO`); polarity's Filar and Sonogram ([polarity/bitwig-devices](https://github.com/polarity/bitwig-devices), `devices/filar`, `grid-modules/sonogram`) | `import "fft/stfft"` gives Nitro an FFT. A drawing takes 12 floats, 24 bits each: a tile of 12 bands x 8 columns at 3 bits a cell, newest in the lowest digit, sent as +-(word + 1) with the sign flipping at each step. The next tile reads all three outputs of the one before and takes the digits it drops, so no output is spent on passing data on. The first tile of each band group gets its column in a packet that names the group. One shader serves every tile: make a tile a whole number of grid units and draw it one unit larger all round, with polarity's alpha formula hiding the seams; small rectangles also save the overdraw of full-size ones. 72 x 80 cells = 60 drawings, about 1 % of a core for the whole device. polarity cut a display from 65 drawings to two because it opened slowly, so check how long the panel takes. Works in Bitwig without visible seams (macOS 6.1.10, 2026-12-20). |
| Displays that can be switched, at most N at once | `channel-strip/devices/eb-visualizer/visualizer_document.py` (`visible`, `selectable`) | Boolean parameters with panel expressions: item visibility (attribute 6309) says "this one is on and exactly k before it are" for a copy of the display in place k; while N others are on, the remaining buttons are hidden the same way and a plain label shows in their place. Don't use the enabled state (6310) for this: a toggle button it disables can still be pressed (6.1.10). Drawings can be shared by the copies. Both work in Bitwig (macOS 6.1.10, 2026-12-20). |
| Switching between voicings without a click | `Patchbay-devices/EB Enhance/source/gen.py` (mode settings, glide) | Keep every setting of a mode in one array and move all of them to the new mode's values in 30 ms (frequencies as ln), instead of crossfading two copies of the DSP. Offline: splatter down about 50 dB; works in Bitwig (macOS 6.1.10, 2026-12-20). |
| Checking a rebuilt device against the released one | `Patchbay-devices/EB Enhance/source/test_dsp.py` | Both versions' Nitro code as C in one test (clang's vector types do `f32<2>` arithmetic), the old one from git. To compare a voicing, take the limiter out of both: it reacts to sample peaks, so a half-sample shift alone changes its output by 0.25 dB. |
| Running a unit that uses Bitwig's FFT offline | `channel-strip/devices/eb-visualizer/test_dsp.py` | nitro2c.py (EB TableShaper) plus a C stand-in for STFFT: frame and hop, square root of Hann, scaled by 1/N. |
| EQ bands that stay precise at 20-40 Hz in f32 and glide without clicks | `channel-strip/devices/eb-eq/ref.py` (`design`, `SVF`), `gen.py` | Run each RBJ band as a trapezoidal SVF (Simper) with coefficients in closed form (bell: g = tan(pi f/sr), k = 1/(QA), m = (1, k(A^2-1), 0); shelves and one-poles likewise), not converted from the biquad (that conversion cancels catastrophically in f32 at low frequencies), and glide g, k, m0..m2 with a one-pole. Same curves as the biquads (1e-8 dB); f32 error at 25 Hz -113 dB against -63 dB for direct form. A magnitude-matched design (Vicanek) for the top octave was tried and dropped: tens of dB wrong for high shelves. |
| A scrolling level / gain-reduction history in a device panel | `channel-strip/devices/common/history.py`, `eb-unit/unit_document2.py` (`hist`), EB Visualizer | Use Bitwig's native scope observer, not SkSL: a split Nitro unit puts each line on its own f32<2> output, a `scope_observer_component` (1996, 1024 samples, about 6 s) records each, and one `display_panel_item` (1804, x/y 0..1) holds a `display_scope_observer_panel_item` (1997) per line. Give each plot a fixed-grid layout filling the display (a stack layout fails PANEL004). Colours seen: 4 blue, 0 red, 1 orange. Shader-drawn history tiles (TableShaper-style) drew artifacts live and cost 7 extra Nitro units and shaders. EB Compressor overlays its history on the transfer curve, sharing the curve's output axis (-60..+12 dB) with dB labels. |
| Peak numbers above a meter | `channel-strip/devices/eb-transient/transient.nitro.tmpl` and `panel.sksl` | Send the peak unclamped past the meter's top (here to +36 dB) and clamp only the bar, or boosted signals read 0.0. When the hold runs out, fall back to the meter's decaying level, not to the current sample (that can be near zero, so the number jumps). Show a short gain change as the largest of the last second. To check a panel without Bitwig, draw `frame.sksl` + `panel.sksl` with the blueprint's `skia` (`RuntimeEffect.MakeForShader`, uniforms packed as floats). |
| A gain-change meter around an oversampled stage | `channel-strip/devices/eb-clipper/gen.py` (meter), `test_meter` in its `test_dsp.py` | Compare the output with the same signal sent unclipped through the same up/down filters and EQ (EB Clipper's Delta dry path, with Tilt's pre-emphasis put back), as block peaks. Comparing against the raw input, even delayed by the latency, read up to 6 dB on drums with nothing clipped (the filters smear broadband peaks), and sines don't show it. |
| Everything else about document graphs, Nitro and shaders | [field notes](building-bitwig-devices-and-mods.md) and the blueprint's `docs/AUTHORING.md` | |

## Presets, defaults and help

All verified on macOS 6.1.10 with EB WaveFilter (2026-12-14); details in `Patchbay-devices/EB WaveFilter/DESIGN.md`,
"Rev 9".

| Problem | Solution |
|---|---|
| A preset that carries its own files (wavetables) | Append a ZIP after the document (the header's resources offset points at it) holding `wavetables/<file>.wt`; the file reference names that entry (`#3386`) with an empty package path (`#3284`). **Bitwig unpacks it only when the preset body's two flags (`#5155`, `#5386`) are true.** See `Patchbay-devices/EB WaveFilter/presets/make_presets.py`. |
| A device file that carries its own wavetable | Not possible: Bitwig ignores files packed into a `.bwdevice` (no log line). Use a factory table as the device's default and ship presets. |
| A device that opens on a given preset | Bitwig loads `<user library>/.settings/devices/<device UUID>/Default.bwpreset` (the user's "Save as Default Preset"). There is no factory default we can ship; tell users to load Init and save it as the default. Without one, a fresh wavetable device opens on Bitwig's *Standard Four*, whatever table the device document names (EB TableShaper's names *Saw Softening*): write that name in the README. |
| Presets made from a template | Save a template preset from Bitwig after every change to the controls or panel, then generate the others from it (`make_presets.py`). A template without packed files has the two flags off: set them. |
| A strip preset with units its template doesn't hold | `channel-strip/presets/make_presets.py` (`unit_state`) | A nested device's saved state is its parameters' values and its drawings' shader code, in the order of the device's components, so it can be made from the built `.bwdevice`. Prove it each run: the units that are in the template must come out exactly as Bitwig saved them. |

## Wavetables

| Problem | Solved in |
|---|---|
| Reading and writing Bitwig's `.wt` ("vawt") | `wigtable/src/dev/redtile21/wigtable/core/WtCodec.java` |
| WAV wavetables (Serum/Vital `clm ` chunk, any format) | `wigtable/src/dev/redtile21/wigtable/core/WavImport.java` |
| Harmonics, band-limited resampling, morphing | `wigtable/src/dev/redtile21/wigtable/core/` (`Harmonics`, `FrameOps`, `Morph`) |
| Filter tables for EB WaveFilter, shaper tables | `wigtable/src/dev/redtile21/wigtable/core/FilterShape.java`, `.../ShaperShape.java`; the conventions are in [contracts.md](contracts.md) |
| Playing a wavetable frame as a waveshaper's curve, in a device | `Patchbay-devices/EB TableShaper` (EB WaveFilter's scan and cache, then a curve lookup; model in `source/ref.py`) |

## Testing and checking

| Problem | Solved in |
|---|---|
| The offline check Bitwig will run, without touching the Launcher's install | `sh tools/check-offline.sh <mod-id>` (`--install` copies the build into the Launcher's install) |
| Retargeting a mod built on macOS 6.1.10 to Windows 6.1.4 names | `retarget-mod.py` (run by each `build.sh`) |
| Checking a release against the Launcher's rules | `python3 check-launcher.py [<mod-id>] [--github]` |
| Pure-Java tests with an independent NumPy model | `wigtable/run-tests.sh`, `wigtable/test/`, `wigtable/tools/py/crosscheck.py` |
| A DSP model before the Nitro | `Patchbay-devices/EB WaveFilter/source/ref.py` and `test_dsp.py` |
| Half-band oversampling (2x/4x/8x) and a tilt with its exact inverse, in NumPy | `Patchbay-devices/EB TableShaper/source/ref.py` (`up`, `down`, `tilt`, `untilt`, `group_delay`) |
| Anti-aliasing a table-driven waveshaper (second-order ADAA on a piecewise-linear curve), with the dry path matched | `Patchbay-devices/EB TableShaper` (`ref.py` `integral2`, `prims`, `shape_adaa2`, `fit_eq`; `gen.py` `prim`, `ad2`, `average_seq`). A saw folded at +24 dB: oversampling alone −40…−46 dB (heard as crackle), first-order ADAA −61/−75/−78, ADAA2 −74/−96/−101 dB at 2x/4x/8x. Store only the second integral, in f64 (2 MB for 128×2048), and take the first from its differences. On a straight line ADAA2 is the 3-point mean (u0+u1+u2)/3, so give the dry path the same mean and flatten both with a short least-squares FIR per oversampling factor. |
| Zipper noise from stepped automation into a nonlinearity | Bitwig sends parameter values in steps of 128–512 samples. Smooth every control that feeds a curve (Drive, Bias, Tone), not just the obvious ones: on a hard fold a Drive sweep's steps alone were at −51 dB, one 10 ms one-pole left −68 dB, three 7 ms one-poles −84 dB (a smooth ramp's level). `Patchbay-devices/EB TableShaper` (`ref.smooth`). |
| Oversampling input that reaches nearly Nyquist (synth saws have harmonics to 23 kHz) | The first half-band must be steep: HIIR's `design(8, 0.04)` is flat only to ~21 kHz, so images of 21–24 kHz content survive and a nonlinearity mixes them down (a C7 saw stayed at −57 dB even at 8x). `Patchbay-devices/EB TableShaper/source/halfband.py` has HIIR's designer in Python (`design`) and uses `design(16, 0.01)` for stage 0 only. Test with a saw whose harmonics reach 23.9 kHz, not 20 kHz. |
| A safety limiter that aliases | A tanh knee at the base rate bends every overshoot past it; after oversampling filters a fold on a high note overshoots to ~1.5, and a 0 dBFS knee turned −83 dB of aliasing into −48 dB. Put the knee well above normal peaks (TableShaper: +6 dBFS) or run it oversampled. |
| Porting the sources to a new Bitwig build | `tools/port-bitwig-names/`, [field notes: Porting](building-bitwig-devices-and-mods.md#porting-the-sources-to-a-new-bitwig-build) |
