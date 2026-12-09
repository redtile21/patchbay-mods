# Wavetable Editor: design

A Patchbay mod that edits Bitwig's own wavetables (`.wt`) from inside Bitwig. You pick **Edit Wavetable…** or
**New Wavetable…** on a wavetable device. The editor opens docked, and **Apply** saves the table and points the device
at it.

## Decisions (2026-12-08)

| Topic | Decision |
|---|---|
| Artifact | One Patchbay mod, no Nitro device. `mod.id` `wavetable-editor`, name `Devices: Wavetable Editor`. |
| Targets (v1) | Polymer's Wavetable oscillator, Grid **Wavetable** module, **Wavetable LFO** (modulator and Grid module). Later: our own wavetable devices (waveshaper, filter) built as Nitro devices that read the same `.wt` files. |
| Entry | Device / parameter / selection right-click menu items, a browser item action for `.wt`/`.wav` files, and a Commander action on the selected device (Framework: Actions and Menus). No custom hooks: a click on the wavetable display itself was dropped in M4 (no framework reaches it; `Clicks` needs a Bitwig button and our own builder hook). |
| Editor host | Docked view (Framework: Panels) that follows the selected device. |
| Format | Bitwig compatibility first: `.wt` ("vawt"), int16 full range (flags `0x0C`), 2048-sample frames by default, the format of most factory tables. Float32 as an option in Settings. |
| Saving | User library `Wavetables/Wavetable Editor/`. Writes are atomic. Saving over an existing file asks first and offers **Save under a new name**. Factory tables (anything under Bitwig's `installed-packages`) are never written: editing one always saves a copy. |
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
src/dev/redtile21/wavetableeditor/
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
| M4 | Settings (save format, new-table defaults, WAV fallback size), a Commander action on the selected device, unlinking when the target device goes away, multi-mod prepare. The display click is dropped (see Entry). | Live test 4: settings, Commander, delete/undo device |
| M5 | Release 0.1.0 | KB 08 §5 checklist, Launcher **Check** |
