# WigTable: design

A Patchbay mod that edits Bitwig's own wavetables (`.wt`) from inside Bitwig. You pick **Edit Wavetable…** or
**New Wavetable…** on a wavetable device. The editor opens docked, and **Apply** saves the table and points the device
at it.

## Decisions (2026-12-08)

| Topic | Decision |
|---|---|
| Artifact | One Patchbay mod, no Nitro device. `mod.id` `wigtable`, name `Devices: WigTable`. |
| Targets (v1) | Polymer's Wavetable oscillator, Grid **Wavetable** module, **Wavetable LFO** (modulator and Grid module). Later: our own wavetable devices (waveshaper, filter) built as Nitro devices that read the same `.wt` files. |
| Entry | Device / parameter / selection right-click menu items, a browser item action for `.wt`/`.wav` files, and a Commander action on the selected device (Framework: Actions and Menus). No custom hooks: a click on the wavetable display itself was dropped in M4 (no framework reaches it; `Clicks` needs a Bitwig button and our own builder hook). |
| Editor host | Docked view (Framework: Panels) that follows the selected device. |
| Format | Bitwig compatibility first: `.wt` ("vawt"), int16 full range (flags `0x0C`), 2048-sample frames by default, the format of most factory tables. Float32 as an option in Settings. |
| Saving | User library `Wavetables/WigTable/`. Writes are atomic. Saving over an existing file asks first and offers **Save under a new name**. Factory tables (anything under Bitwig's `installed-packages`) are never written: editing one always saves a copy. |
| Editor state | A sidecar `<name>.wt.json` next to the `.wt` keeps keyframes and source settings so a table can be reopened for editing. The `.wt` itself stays a plain table (no metadata block). |
| Audition | Through the device itself, after Apply or Save. No built-in player in v1. |
| Platforms | Windows and macOS, live-tested on Windows first. Ships from `redtile21/patchbay-mods`. |

## What Bitwig does (measured 2026-12-08, Bitwig 6.1.7 Windows)

- The 225 factory tables in `installed-packages/5.0/Bitwig/Essentials/Wavetables` are all `vawt`. Formats: 173 int16
  full range (`0x0C`), 51 int16 15-bit (`0x04`, 16384 = 1.0, peaks up to 1.68), 1 float32 (`0x00`).
  Frame sizes 32..2048 (powers of two); frame counts 3..446, often not powers of two. Several tables carry DC.
- A device's wavetable is a **file reference**. Its default is `Bitwig/Essentials/Wavetables/Digital/Standard Four.wt`
  (package-relative). So applying a table means writing a file and pointing the reference at it; Collect and Save then
  treats it like any other wavetable.
- Bitwig also reads WAV files with a `clm ` chunk (the Serum/Vital/CarveToy convention) and `uhWT` (u-he) data. These
  are the import paths.

## v1 feature set (initial testing; expand later)

Taken from the common ground of Vital's editor, Serum's and CarveToy (see "Research" below).

**Table**
- New from a basic shape (sine, saw, square, triangle) or the sine-to-saw test morph; frame size 256..2048; 1..256 frames.
- Open any `.wt` (all three sample formats). Import a WAV: a `clm ` chunk gives the frame size; otherwise slice by a
  chosen frame size.
- Frame strip: select, add, duplicate, delete, move frames.

**Keyframes and morphing**
- Mark frames as keyframes; the frames between are regenerated from them.
- Interpolation per gap: **hold** (no interpolation), **crossfade** (time domain), **spectral** (per-harmonic magnitude
  and unwrapped phase, so the morph doesn't dip in level the way a crossfade between out-of-phase waves does).

**Drawing (per frame)**
- Freehand and line tools on a grid with adjustable resolution and snap (Vital's editor uses a grid like this).

**Harmonic editor (per frame)**
- Magnitude bars for the first 64/128/256 harmonics, plus phase; edits go back through an inverse FFT.

**Processing (frame, selection or whole table)**
- Normalize per frame or across the table (keeping the ratios between frames, as CarveToy's export does).
- Remove DC, phase-align (fundamental at zero phase), invert, reverse, band-limit.

**Later candidates** (not v1): Vital-style modifiers (phase shift, wave window, frequency filter, slew limiter, wave
folder, wave warp); CarveToy-style per-parameter curves over the frame index; audio-to-wavetable by pitch detection
(vocode / pitch splice); formula input; export of `.wav` + `clm ` for other synths.

## Research

- **CarveToy** (doc.carvetoy.online): lanes of modules (a generator, then effects, then combiners: mix combiner, output
  combiner, stoppers). Generators include PWM, sync and noise. The output stage removes DC, applies gain, normalizes
  per frame and hard-clips. 256 frames x 2048 samples. The **frame index is the only modulation source**: every
  parameter has its own 256-step curve that can be painted, smoothed, repeated or flipped. An "active range" (fade
  in and out over frames) and a "mask" (up to 16 chunks) shape where an effect applies. Sub-frame rendering
  re-renders a fractional frame range as a new 256 frames. Exports WAV only, with a custom chunk (frame size 64..2048;
  32-bit float, 16-bit or 8-bit), as one file or a ZIP of single frames. It cannot edit existing tables.
- **Vital**: its manual and every mirror were blocked by the fetch proxy, so this part comes from search snippets only.
  The editor draws on a grid of adjustable resolution; modifiers include phase shift, wave window, frequency filter
  and slew limiter, with wave folder and wave warp mentioned too; clicking the ruler creates a keyframe; audio
  converts by vocode or pitch splice. Keyframe interpolation modes are **not confirmed**.

## Architecture

```text
src/dev/redtile21/wigtable/
  core/     Wavetable, WtCodec, FrameOps (+ WavImport, Keyframes, Spectrum, History later). No Bitwig imports.
  ui/       EditorView and its canvases (Panels framework content).
  bitwig/   WavetableEditorHooks (helper.class), DeviceWavetableRef, Names. The only code that names Bitwig types.
```

Bitwig-side work is kept to two operations: read the selected device's wavetable reference, and set it inside a change
set closed in `finally` (one Undo step).

## Milestones

| | Goal | Check |
|---|---|---|
| M0 ✅ | Skeleton, notes, `.wt` codec, sine-to-saw generator | `run-tests.ps1`: 225/225 factory tables byte-identical, NumPy cross-check |
| M1 ✅ | Spike: device menu action logs the selected device's wavetable path; "Apply test table" writes the sine-to-saw table and points the device at it | `PREPARE_OK`, then live test 1 (caching after overwrite, Undo) |
| M2 ✅ | Editor MVP in a Panels view: open, frame strip, draw (freehand, line, snap), shapes, size and count, own Undo per stroke, Save / Save as New Name with the overwrite prompt, Apply | Core + model tests, NumPy shape/resample checks, `PREPARE_OK`, live tests 2–2.3 |
| M3 ✅ | Keyframes and morphing (spectral or crossfade, kept in a `.wt.json` sidecar), harmonic editor, WAV import (browser right-click), Reverse/Invert/Smooth; the typed name field came in M2 | Core tests, NumPy DSP checks, `PREPARE_OK`, live test 3 |
| M4 ✅ | Settings (save format, new-table defaults, WAV fallback size), a Commander action on the selected device, unlinking when the target device goes away (relinking after Undo), multi-mod prepare. The display click is dropped (see Entry). | Live tests 4–4.2 |
| M5 ✅ | Editing expansion: frame modifiers, more shapes, LFO mode, step and curve drawing, grid and editor options (see "M5 plan" below), in steps M5.1–M5.7 | Core tests + NumPy model per operation, `PREPARE_OK`, a live test per step |
| M6 ✅ | Release 0.1.0: rename to WigTable, `MANUAL.md`, cross-platform keys and file handling | KB 08 §5 checklist, Launcher **Check**, live test 6 |
| M7 | 0.2.0 3D table view ✅; 0.3.0 panel redesign in cards (header, toolbar cards, workspace with 3D, timeline, dock, footer), in steps M7.1 (layout and painted accents), M7.2 (polish from live tests) | Offline checks, a live test per step |

## M5 plan: editing expansion (2026-12-09)

Goal: more ways to make and mangle frames, and tables that work as LFO shapes and step sequences, not only as
oscillator waves. Each step is a working build with its own live test; core DSP gets a NumPy model as before.

### Ground rules

- **Table mode: Audio or LFO**, per table (kept in the sidecar; the default for new tables is a setting).
  - *Audio*: the view is −1..+1; shapes and spectral operations are band-limited (no aliasing).
  - *LFO*: the view is **0..1** (sample = 2·value − 1, so 0 is the bottom of the modulation range and 1 the top).
    Shapes are drawn exactly, with no band-limiting, so steps stay flat and corners stay sharp (band-limited
    shapes ring). Resampling is done in time (hold or linear), not in the spectrum. The Harmonics view is still
    there but marked as not meaningful for steps. A table that starts in LFO mode defaults to a small frame size.
  - **Mapping:** the user's LFO table generator (redtile21/wavetable-lfo-generator), whose tables work in Bitwig,
    writes −1 as the floor and `−1 + 2·v` for a 0..1 value, in float32 frames of 2048; steps are exact sample
    blocks. So LFO mode is a view of the same samples; a live check in M5.4 confirms it on the Wavetable LFO.
- **Every modifier previews before it is applied.** Pick a modifier and the frame shows the result live as its
  amount changes; Apply makes it one Undo step, Cancel drops it.
- **Frame, all frames, or a sweep.** A modifier applies to the selected frame, to every frame, or across a range
  of frames with its amount moving from a start value to an end value (CarveToy's per-frame curves in their simplest
  form). A sweep from 0 to full turns one frame into an evolving table in one step.
- **Our own amount control.** Bitwig's knobs are tied to device parameters; a small drag control (`dXM`, drag
  up/down, Shift for fine, double-click resets, value shown) is built once and used everywhere.

### M5.1: Layout, grid and the amount control (groundwork)

- **Layout**: the panel is full. Tools move into tabs (Draw · Steps · Curve · Harmonics, Steps and Curve arriving
  later), and an options row under the tabs shows what the current tool needs; the Modify controls get a row that
  appears while a modifier is open.
- **Grid**: X divisions (2–64, with triplet sets) and Y divisions (2–24), set from the panel and remembered; Snap
  applies to every tool (draw, line, later steps and curve points). Grid labels on the view's edges.
- **The amount control** (drag, fine with Shift, reset on double-click, value shown), tested on Smooth's width.

### M5.2: Frame modifiers ("Modify")

A Modify row: a category, then the modifiers in it, each with one or two amounts.

| Category | Modifiers |
|---|---|
| Distort | **Drive** (tanh soft clip, gain-compensated), **Hard Clip**, **Fold** (wavefolder: reflects past ±1, repeatedly), **Crush** (bit depth: N levels), **Decimate** (sample-and-hold to fewer points per cycle), **Rectify** (half or full) |
| Phase (warps where in the cycle things happen) | **Sync** (reads the frame k times per cycle, hard sync; optional window to soften the reset), **Bend** (pushes the cycle's content towards the start or the end), **Squeeze** (pulls it towards the middle or out to the edges), **Push** / **PWM** (squeezes the whole cycle into the first part and holds the rest, pulse-width style), **Asym** (different bend in each half), **Mirror** (second half reflects the first), **Shift** (rotate) |
| Level | **Gain**, **Bias** (DC offset), **Window** (fade in and out at the cycle's ends), **Ring** (multiply by harmonic n of a sine), **Slew** (limits how fast the wave can move: rounds steps into ramps), **Noise** (seeded, so a sweep is repeatable) |
| Spectrum | **Low-pass**, **High-pass**, **Band**, **Tilt** (brighter or darker), **Odd/Even** (balance between odd and even harmonics), **Stretch** (spreads the harmonics), **Phase-align** (fundamental to phase 0), **Scramble phases** (same harmonics, new shape) |

Exact definitions go into the code and NOTES as each lands; each has a NumPy model and checks for its edge cases
(amount 0 is identity, no NaN, phase warps keep the cycle's start and end where they belong).

### M5.3: More shapes

New table / Frame shapes, each with an optional shape amount where it makes sense:
sine, triangle, saw up, saw down, square, **pulse** (width), **half-sine**, **full-rectified sine**, **trapezoid**
(slope), **exponential / logarithmic ramps** (curvature), **parabola**, **staircase** (N steps), **random steps**
(seeded S&H, N steps), **noise** (seeded), and additive presets (**odd harmonics**, **all harmonics 1/n²**,
**organ** 8′+4′+2⅔′). Band-limited in Audio mode, exact in LFO mode.

As built: shapes open in the same row as modifiers (Shape: Waves · More, then Modify: …), preview at once, and take
the same scopes, so a sweep of a shape's amount builds a table (pulse width → PWM). Every shape also has a **Mix**
amount, from the frame (0) to the shape (1). Band-limited shapes are computed from their exact Fourier series, never
from samples.

### M5.4: LFO mode

The Audio / LFO switch (above), the 0..1 view with its own grid labels, exact shapes, time-domain resampling and
Smooth (a blur in time rather than in the spectrum), and the setting for new tables. Live test: the measurement of
the Wavetable LFO's mapping, then a stepped table on a Wavetable LFO modulating pitch.

As built: a "Table for: Audio / LFO" switch beside the tabs; LFO also switches the morph to crossfade and the sample
format to 32-bit float. Smooth needed no time-domain version (its Gaussian on harmonics is a non-ringing cyclic blur
in time). New LFO tables keep the frame size setting (2048, as the generator writes) rather than a small default.

### M5.5: Step drawing

A **Steps** tool: the frame is N equal steps (2..64, from the grid's X divisions).

- Click or drag across steps to set their levels; with Snap, levels land on the Y grid (for pitch steps, 12 or 24
  divisions).
- **Glide** per step or for all steps: a ramp into the next step (portamento), with a curve amount.
- **Edge smoothing** (a few samples of slew) for audio use, so steps don't click.
- Step commands: shift left/right, reverse, invert, randomize (seeded), and set every step from the current frame
  (quantize what's drawn into steps).
- Steps stay editable: the step levels are kept in the sidecar for that frame and re-rendered on change. Drawing on
  the frame with another tool turns it back into plain samples (the step data is dropped, after a warning).

As built: Glide is one length and curve for the frame's steps, with every step gliding by default; Alt-click turns
one step's glide off (shown pink). Glide ramps in at the start of a step (portamento). A frame stays steps while it
still is their render, so drawing over it simply ends that (Undo brings it back) rather than asking first. A plain
frame becomes steps on the first press in the Steps tab, quantized from what is drawn; new steps take the grid's X
divisions as their count.

### M5.6: Curve drawing (breakpoints, like Bitwig's curve editors)

A **Curve** tool, after Bitwig's own breakpoint editors (the Curves modulator, envelope and LFO curve views):

- Points with a straight, curved or held segment after each one; drag a segment up or down to bend it (its
  tension), as in Bitwig.
- Double-click adds a point, double-click on a point (or Delete) removes it; drag moves; Shift-drag is fine; Snap
  puts points on the grid. Box-select several points and move them together.
- The first and last points stay level with each other by default so the cycle loops without a jump (a toggle).
- Curve presets: ramp up/down, exponential, S-curve, triangle, and the shapes above.
- Like steps, points are kept in the sidecar per frame and re-rendered; morphing between two curve keyframes with
  the same number of points can morph the points themselves (later candidate).

As built: a segment's bend is dragged on a diamond at its middle (up bulges up, whichever way the segment runs);
Alt-click on the diamond holds the segment. Ctrl-click adds to the selection (Shift is for fine moves). A plain frame
becomes a curve on the first press, one point per Grid X column along what is drawn; Straighten clears every bend and
hold. Presets: ramp up/down, exponential, S-curve, triangle, sine-ish, square, pulse.

### M5.7: More editor options

- **Draw modes**: replace (now), add, multiply, and lift-only/lower-only; brush width for freehand.
- **Frames**: move left/right (planned in v1, not done yet), insert a blank or interpolated frame, copy and paste
  frames (Ctrl+C / Ctrl+V), select a range of frames (Shift-click) for sweeps and processing.
- **Keys**: Delete removes the selected curve points or frame, Ctrl+D duplicates, number keys pick tools.

