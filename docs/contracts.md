# Contracts between projects

Conventions that two projects must agree on. **Change both sides together**: when a device changes how it reads
something a mod writes (or the reverse), update this file in the same pull request and open an issue or a task for the
other side. Each contract names its owner, the side whose behaviour defines it.

## EB Strip Console ↔ the EB BlackStrip devices: parameter identifiers

Owner: the devices. EB Strip Console finds a unit's parameters by their identifiers (`preset_identifier`): the strip's
macro knobs (`KNOB_PARAMS` in `Strip.java`), A/B snapshots and the per-unit memory (`UNIT_PARAMS`, `STRIP_PARAMS`) and
the F1 help (`eb.<device>.<identifier>` keys).

- **Every Bitwig gets the newest mod, but not the newest devices.** Devices are compiled for one Bitwig version, and
  the Launcher gives each Bitwig the newest `Bitwig-*` folder at or below it; Patchbay's maps translate the mod for any
  Bitwig. Nothing limits a mod to some Bitwig versions. So the current mod also runs with the older devices that an
  older folder still serves (since 1.0: the 0.9.2 devices in `Bitwig-6.1.7`, for Bitwig 6.1.7 to 6.1.9).
- **Renaming or removing a device parameter** therefore needs a fallback in the mod for as long as any served folder
  has the old name: try the new identifier first, then the old (`KNOB_PARAMS_0_9`; the old names stay in
  `UNIT_PARAMS`, which skips names a unit doesn't have), and keep the old help entries
  (`channel-strip/help/help_text_0_9.py`, merged where the new help has none). EB Strip Console 1.0.0 missed this:
  the EQ's LPF/HPF and the De-esser's Freq knobs didn't link on 6.1.7 to 6.1.9 until 1.0.1.
- **EB Strip Console 1.0.3 keeps every EB device's own drawing code when an old project opens.** It knows an EB device by its shader
  text: at least one drawing must start with `// EB ` or hold `// Shared EB unit frame`. It also hands old switch values to the
  `_STEP` parameters; a new `_STEP` name must be added to `SWITCHES` in `Restore.java`.
- **Since EB BlackStrip 1.0.3 and EB Enhance 1.0.1 the stepped knobs' identifiers end in `_STEP`** (`MODE_STEP`, `AIR_STEP`,
  `HP_SLOPE_STEP`, `SPEED_STEP` ...); 1.0.0 to 1.0.2 and 0.9 have the names without it. The F1 help keys keep the old names. The
  mod's A/B, slot memory and slot swaps keep them from 1.0.4 on (`yTK` atoms; earlier versions skipped them on every 1.0 device).
  A new unit parameter must be added to `UNIT_PARAMS` in `Strip.java`, or A/B leaves it alone.
- **`MOD_MEMORY` in the strip (since mod 1.0.5) belongs to the mod.** It is a hidden `string_panel_value` holding A/B and the slots'
  memory as text; the format is described in `Saved.java`. The device must keep the item and its identifier. A change that older mods can't read needs a new
  number in the header line: a mod leaves text with a header it doesn't know alone. Strips without the item keep both for the session only.
- Check against the old files, not memory: decode the older folder's `.bwdevice` files and confirm every fallback
  identifier is there.

## WigTable ↔ EB WaveFilter: filter tables

**Owner:** EB WaveFilter (`Patchbay-devices/EB WaveFilter`). Verified against 0.9.0 (rev 11, 2026-12-14);
details in its `DESIGN.md` ("The filter, from the frame") and `README.md`.

How EB WaveFilter reads a frame:

- **Levels relative to a sawtooth.** The response at harmonic *h* is |X_h| · *h*: a band-limited sawtooth frame is
  flat, a saw played through a lowpass is that lowpass. (This is how oscillator filter tables, like those in
  `~/dev/WT Wavetables/Filters`, are made.)
- **Harmonics 1 to 1023** of a 2048-sample frame; above that the last 32 harmonics' slope continues.
- **Relative level.** The loudest point is 0 dB, the floor is −110 dB. The frame's own level doesn't matter.
- **Pitch.** Harmonic 20 sits at **Cutoff** (20 Hz to 20 kHz, default 1 kHz), so harmonic *h* plays at
  *h*/20 × Cutoff: at the default, harmonic 1 is 50 Hz and harmonic 400 is 20 kHz.
- **Phase.** Min Phase (the default) ignores the frame's phases; Table Phase uses them.
- **Position** morphs through the frames.

**WigTable 0.5.1 matches this** (released 2026-12-14; live-tested on macOS 6.1.10): the Filter view shows and
edits |X_h| · *h* over harmonics 1–1023 (`wigtable/src/dev/redtile21/wigtable/core/FilterGuides.java`), labels pitch
as *h*/20 × Cutoff, and every filter response writes a saw through the filter (`core/FilterShape.java`, no Source
choice). Filter tables are stored as 32-bit float. `wigtable/tools/py/crosscheck.py` reads WigTable's filter frames
with a copy of `curve_db` from EB WaveFilter's `source/ref.py` and checks the copy against that file when it is on
the machine: if EB WaveFilter changes how it reads a frame, that check fails.

WigTable 0.5.0 (released) assumed instead 64 bands at *k* × Frequency (110 Hz), levels read directly: its Flat
frames sound 6 dB per octave brighter in EB WaveFilter than drawn and stop at harmonic 64; its Saw frames match.

## WigTable ↔ EB TableShaper: shaper tables

**Owner:** EB TableShaper (`Patchbay-devices/EB TableShaper`, in development since 2026-12-14; its `source/ref.py`
is the reference). Until 2026-12-14 this was "WigTable ↔ a wavetable shaper (WigTableShaper, planned)".

- **Transfer curve.** Sample *i* of *n* is the output for the input −1 + 2*i*/(*n* − 1): the first sample is input
  −1, the last +1, both included, no wrap. Frame sizes are powers of two, so input 0 falls between the two middle
  samples.
- **Clean line.** Frame 0 of WigTable's shaper presets is the identity (output = input); Sweep starts there.
- **Levels.** Output −1 to +1 (WigTable clamps), stored as 32-bit float.
- A device that reads the frame another way (for example without the end sample) makes the clean line unclean.
- **What EB TableShaper adds:** input beyond ±1 holds the end values (a fold that ends at 0 stays at 0); linear
  between points; DC is removed after the curve (8 Hz), so a curve with an offset at input 0 is fine. Third-party
  shaper tables (the 54 in `~/dev/WT Wavetables/Waveshaping`, 2048 × 256) follow the same convention.

## WigTable ↔ any device with a wavetable

**Owner:** Bitwig.

- WigTable finds wavetable atoms by walking a device's owner chain and loads tables the way Bitwig's own browser does
  (`wigtable/src/dev/redtile21/wigtable/bitwig/DeviceWavetables.java`).
- Bitwig's engine caches a table by file name: each Apply writes a new file name
  (`wigtable/src/dev/redtile21/wigtable/core/AppliedCopies.java`).
- A device whose place name contains "WaveFilter" opens tables as Filter tables, "Shaper" as Shaper tables
  (`EditorSession.modeFor`). Renaming a device changes this.
