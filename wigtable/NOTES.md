# Wavetable Editor: developer notes

Living notes: what was found inside Bitwig, the traps, and where things stand. Read this at the start of every session,
together with [../docs/building-bitwig-devices-and-mods.md](../docs/building-bitwig-devices-and-mods.md) and
[DESIGN.md](DESIGN.md).

## Status

- **2026-12-08, M0 done.** `.wt` codec, sine-to-saw generator and frame ops in `core/`. `run-tests.ps1` passes:
  all 225 factory tables round-trip byte-identical, and the NumPy cross-check passes. No Bitwig code yet.
- **2026-12-08, M1 done (live-tested on Windows 6.1.7).** Show Path / Apply Test Table work from the device header,
  a Grid module, Polymer's oscillator knobs and section. **Reloading a changed file at the same path works** (the
  display and sound flipped), and Undo/Redo of the load are one step each. The temporary probe is removed.
  Earlier status: Two menu-only spike actions (Show Wavetable Path, Apply Test
  Table) in the Device, Parameter, `module` and `modulator` menus. `PREPARE_OK` with the user's 14 enabled mods,
  retarget round trip identical, 1 target `MAPPED`, 0 remap warnings. Installed into the Launcher install.
  A temporary `probe:` log line in `WavetableActions.hasWavetable` must come out after the test.

- **2026-12-08, live test 1 (Windows 6.1.7):** device header menu works on Polymer (1 wavetable, `zgs`) and Poly
  Grid (2, `xIq`); Show Path and Apply Test Table work. Knob right-click (target `xdh`, a document parameter) found
  nothing: the knob is not owned inside the wavetable atom. Grid module right-click (target `bjM`, a selection, not a
  document object) found nothing. Right-click on the wavetable display opens no framework menu at all.
  Fix (build 2): selections use `dWk.oHY().getValue()` (the object the selection is about, as `bjM.byf()` reads
  it); knobs search outward level by level up to the device (`sgf`); `selection("component")` added. The display
  needs a hook of our own (M4, with the modifier-click).
- **Owner chains seen (build 2 probe):** Grid: `xdh` (knob) < `LpH` < `ZFS` (module) < `nWI` < `GJP` < `utt`
  (device). Polymer: `xdh` < `LpH` < `ZFS` (oscillator section) < `EXx` < `GJP` < `utt`. The wavetable atom is a
  child of the `ZFS` module. Build 3 stops the knob search at the knob's own `ZFS`, so a Polymer filter knob
  doesn't find the oscillator through `EXx`.

- **2026-12-08, M2 built (not live-tested yet).** The spike actions are gone; **Edit Wavetable…** and **New
  Wavetable…** (`wavetable_editor_edit` / `_new`, menu-only) open the table in the **Wavetable Editor** panel (Panels
  framework view `editor`, a lower-panel tab; Show action `wavetable_editor_show_editor`). The panel has Draw/Line
  tools, Snap (16 × 8 grid), shape buttons, Undo/Redo (our own, per stroke), a frame strip, Duplicate/Delete Frame,
  frame size 256..2048 (spectral resample), Normalize, Remove DC, Save / Save as New Name / Apply to Device, and a
  question row (overwrite? discard unsaved?). Offline: core + model tests and NumPy checks of every shape and the
  resampler pass; `PREPARE_OK` (14 mods), 4 targets `MAPPED`, 0 remap warnings. Installed.
  Not in M2: a typed name field (see Gotchas), showing the panel from code (M4).

- **2026-12-08, live test 2 (Windows 6.1.7):** the panel button appeared once the registration was fixed. Apply
  saves and loads into the device; New, shape buttons and Apply work. **Drawing failed**: each click left one spike
  and drags did nothing (no `first drag:` log line), because the gesture didn't override `dtt.jD_()` to return true.
  Without it Bitwig sends no drag events after the press. Saving always used the opened table's name (no name field).
  Build 2.1:
  - `jD_()` and `jW_()` (cancel) on every gesture; the fallback gesture `Gef(eqw,…)` is overridden too.
  - The waveform is a stroked line with bevel joins, sized with `wGt` so it follows Panel Scale.
  - A **Name** field (`edN` on an `xEo`) sets the save name.
  - Push buttons are `dBz` and Snap is a `dAW` checkbox.

- **2026-12-08, M2 done: build 2.3 live-tested on Windows 6.1.7.** Everything works: drawing (Draw, Line, Snap), the frame strip, shapes, frame size, Undo/Redo and keys, the name field, Save / Save as New Name / Apply, and the panel opening itself from Edit/New. Resampling and the band-limited shapes show some ringing (Gibbs) next to sharp edges; that is expected.
- **Build 2.3 details:**
  - **The panel opens itself** from Edit/New (`PanelShow`): `Hvv.mEL().cCV().tWW().dYz()` is the active window's
    project view, and `Views.nodes(view, modId, viewId)` (Panels API) gives the node. The node's tab group is
    `ytz.unz(akJ.class)`, its saved choice `akJ.beI(view.yX3())` (settable `JW`), its name `alJ.Fhl()`, and
    whether it's shown `akJ.Gak()`. Setting the choice to the name shows the tab; it never hides it.

- **2026-12-09, M3 built (not live-tested yet).** Core: `Harmonics` (FFT levels and phases), `Morph` (crossfade or
  spectral: levels lerped, phases along the shortest way), key frames in `EditorModel` (they move with inserted and
  deleted frames and come back with Undo), processing (Reverse, Invert, Smooth), `WavImport` (PCM 8–32 bit and float,
  any channel count mixed to mono, frame size from Serum's `clm ` chunk, else 2048), and the `.wt.json` sidecar for
  key frames and morph mode. `run-tests.ps1` and the NumPy checks pass (spectral morph levels linear to 4e-9, WAV
  import identical to Python's `wave`).
  UI:
  - **Show: Wave / Harmonics**: the harmonics display is 64 bars (fewer for small frames), height = √level; dragging
    sets levels (bars skipped between drag events are filled in a straight line) and keeps phases.
  - **Key Frame** toggles the selected frame (blue bar on top in the strip, "(key)" in the frame label); **Morph**
    fills the frames between keys; **Spectral / Crossfade** picks the mode.
  - **Reverse / Invert / Smooth**, on the frame or, with **All Frames**, every frame.
  - **Open in Wavetable Editor** (`wavetable_editor_open_file`) in the browser's result menu (`Menu.BROWSER_ITEM`) on
    a `.wt` (opens) or `.wav` (imports) file. Apply keeps going to the last right-clicked device.
  `PREPARE_OK` (14 mods), all targets `MAPPED`, 0 remap warnings. Installed.
- **2026-12-09, M3 done: live test 3 on Windows 6.1.7.** Harmonics editing, Key Frame, Morph (spectral and
  crossfade both fill the frames between two keys; spectral keeps the level through the middle), Reverse and Invert
  work. **Open in Wavetable Editor** shows on factory `.wt` tables and on `.wav` wavetables, for files the browser
  lists from the library locations; a factory table opens read-only ("saving makes a copy").
  Key frames come back after Save and reopen (sidecar). **Smooth barely did anything**: it cut only above a quarter
  of the frame's range (harmonic 256 of a 2048 frame), where drawn waves have almost no energy. Build 3.1 makes it a
  Gaussian blur on the harmonics (`exp(-(h/16)^2/2)`): audible, never overshoots, the same at every frame size, and
  each press smooths further. Checked against a NumPy model (3e-8); live-tested, works well.
  Committed as 3c7f5bf.

- **2026-12-09, M4 build 4.0 (not live-tested yet).**
  - **Settings** (Framework: Settings, a *Wavetable Editor* section on the Behaviour page; values in
    `MOD.settings()`): Save samples as (As opened / 16-bit / 32-bit float), new table frame size, frame count and
    starting shape, and the WAV frame size used when a file has no `clm` chunk. 16-bit saves switch to Bitwig's
    15-bit scaling (room up to 2.0) instead of clipping when a table peaks above 1.0.
  - **A removed device unlinks the editor** instead of closing it (closing would lose unsaved work). Each target's
    owner-chain top (`ytz.L_()` to the end) is recorded when targeted and compared once a second; on a change the
    target line says the device was removed and Apply refuses. Logged as `target gone/back: owner-chain top …` so
    the live test shows whether deletion really detaches (and whether closing a project does).
  - **Edit Selected Device's Wavetable** (`wavetable_editor_edit_selected`) in the Commander, so it can take a
    shortcut. The selected device: `Hvv.mEL().cCV().tWW().DYQ()` (project) `.nhI().BBg().tWW()` (current track,
    a `Pb1`) `.mEL().rcd().scr().beI()` (its cursor device, an `sgf`); in 6.1.4 names this is bo3k's
    insert-device-via-shortcut path.
  - **Not done: a click on the wavetable display itself.** No framework reaches that widget, and the compile jar is
    stubs, so finding the widget that draws it means runtime probing plus a hook on Bitwig's device UI builder. The
    right-click menus, the browser item and the Commander action cover the same need, so this is dropped unless a
    framework adds it.
  - Multi-mod prepare: every build prepares with all 14 enabled mods (`PREPARE_OK mods=14`).

- **2026-12-09, live test 4 (build 4.0):** Settings and the Commander action work. Deleting the target device was
  detected (owner-chain top became `PiT` or the device `utt` instead of the project `CmH`), but **Undo didn't
  relink**: Bitwig's Undo restores a *copy* of the device, not the deleted objects, so our atom stays detached.
  Closing the project closes the panel, so that case couldn't be seen. A table drawn past full scale looked flat
  (the view clamped at ±1) and came back with different harmonics: it peaked above 2.0, past what even 15-bit can
  hold, so the save clipped it.
  Build 4.1:
  - **Relink after Undo**: each target keeps its child-index path from the project (`ytz.vUU(null)` indices) and
    the file it last held; while it is gone, the watch resolves the path again and takes an atom of the same class
    holding the same file (the device that slides into a deleted slot usually holds another file).
  - **Which device**: the target bar names it, "Track › Device › module", from `lNI.aH_()` display names up the owner
    chain (bo3k's `Smw.aG_()` in 6.1.4 names); the track is the first channel (`Pb1`) that isn't a device (`sgf`).
  - The target line is a coloured bar (green linked, red removed, amber none); the status line has its own band.
  - **Past full scale**: the title shows the peak, the view zooms out to fit with red ±1.0 lines, and a save that
    would clip 16-bit (peak above 2.0) asks: Normalize and Save / Save as 32-bit Float / Cancel.
- **2026-12-09, live test 4.1:** both loud-save answers work; two Polymers: deleting one doesn't link to the other;
  relinking after Undo works (the first took longer, likely the restored device loading its table before the file
  check matched). The discard-changes question was easy to miss when opening from the browser. Build 4.2: the
  question sits in an amber band under the title, and a question raised from outside the panel also toasts.
  The 1 s watch costs microseconds while linked (a dozen owner hops and one file read on the UI thread) and a few
  child lookups while the device is gone; it only runs while a target is set.
  - **Editor keys** (`EditorKeys`): `dwF.Gef(eqr)` on both canvases; Ctrl/Cmd+Z, Ctrl+Shift+Z, Ctrl+Y and Left/Right.
    The canvases take focus with `jv_()` on press and again on release. The first key is logged, to confirm the
    widget sees Ctrl+Z before Bitwig's own shortcut.
  - The name field sits in a framed box (`egG.beI(name, SZB)` backgrounds on nested rows).
- **2026-12-10, M5 started (build 5.1).** Reviewed the user's LFO table generator (redtile21/wavetable-lfo-generator,
  plain JS) for LFO mode: its Bitwig-compatible LFO tables are float32 `.wt` (`vawt`, flags 0), 2048 × 256, every
  frame starting at −1 as the floor with each 0..1 value written as `−1 + 2·v`; steps are exact sample blocks (sizes
  `floor((i+1)·N/steps) − floor(i·N/steps)` so they sum to the frame), in-between frames plain crossfades. So LFO
  mode is a 0..1 view of the same samples (the live check in M5.4 becomes a confirmation, not a blocker).
  M5.1: tool tabs (Draw, Harmonics) with options under them; Snap and the grid (X 2–64 with triplet sets, Y 2–24)
  beside the tabs, remembered in the mod's settings; stronger lines on quarters/thirds/halves; labels on the view
  (values down the left, step numbers along the bottom); Snap also puts harmonic levels on the rows. The amount
  control (`Amount`: drag, Shift fine mid-drag, double-click resets) is on Smooth's width (1–64 harmonics,
  remembered). Offline: 0 FAIL, `CROSSCHECK_OK`; `PREPARE_OK`, all targets `MAPPED`, 0 warnings. Installed.
- **2026-12-10, live test 5.1:** text renders (control labels, grid labels); grid values remembered across a restart;
  Snap and Width work. Double-click did nothing and Shift-drag on the grid controls seemed dead. Build 5.1.1: the
  control times double-clicks itself (400 ms); lists step one value per 40 units with Shift.
  Confirmed live: double-click resets, Shift steps the lists. M5.1 done.
- **2026-12-10, build 5.2 (frame modifiers).** `core/Modifier`: 27 modifiers in four categories (Distort: Drive,
  Hard Clip, Fold, Crush, Decimate, Rectify; Phase: Sync, Bend, Squeeze, Push, Asym, Mirror, Shift; Level: Gain,
  Bias, Window, Ring, Slew, Noise; Spectrum: Low-pass, High-pass, Band, Tilt, Odd/Even, Stretch, Phase Align,
  Scramble); definitions in the class's comments. Each has an independent NumPy model in `crosscheck.py` (27 fixed
  cases, max dev 1.3e-7). Defaults are identity (except Band and Align); no NaN at any range end; seeded noise via
  a 32-bit hash so NumPy reproduces it. Model preview: the snapshot is the Undo top; each amount change re-applies
  from it (no stacking); Apply keeps one Undo step, Cancel/Undo restores table, Redo and the unsaved mark; any other
  edit (draw, select a frame, save) applies it. Scope Frame / All Frames / Sweep (start amounts on the first frame,
  end amounts on the last), with From This Frame (every frame starts as the selected one). Panel: Modify row
  (category toggles, modifier buttons) and a blue row while one is open.
- **2026-12-10, live test 5.2:** preview, Apply/Cancel/Undo, All Frames and Sweep (with From This Frame) work as
  expected; no slowdown previewing Spectrum modifiers across a whole table. M5.2 done (59096ef).
- **2026-12-10, build 5.3 (shapes).** `core/Waveform`: 17 shapes in two groups (Waves: Sine, Triangle, Saw Up, Saw
  Down, Square, Pulse, Trapezoid, Half Sine; More: Hump, Ramp, Parabola, Stairs, Random Steps, Noise, Odd Harmonics,
  Soft, Organ), each with a Mix amount (last). `core/Transform` is what Modifier and Waveform share, so shapes use the
  M5.2 preview row unchanged: Frame / All Frames / Sweep (a pulse-width sweep is a PWM table), From This Frame. The
  Modify row now starts "Shape: Waves More  Modify: ..."; the four Frame buttons left the Draw options. Each shape has
  an exact e(t) (for LFO mode, M5.4) and a band-limited render: its own Fourier series, worked out from its jumps or
  integrals. A single-entry cache makes All Frames cost one render. Checks: NumPy fine-sampling model of all 20 cases,
  textbook pulse series to 1e-7, ramp = shifted saw and 2 stairs = -square to 2e-7.
- **2026-12-10, live test 5.3:** shapes work (screenshot: Parabola with Mix, From This Frame). Asked for dropdowns
  instead of the button row, and worried that a forgotten Apply loses work (it doesn't: only Cancel/Undo drop a
  preview; every other edit, save or Apply to Device keeps it). Build 5.3.1: Shape and Modify are Bitwig dropdowns
  (`Dropdown`, group headings that can't be chosen); Apply/Cancel became Done/Revert, and the status says changes
  are kept as you go.
- **2026-12-10, live test 5.3.1:** dropdowns and Done work. Asked for an easy way to set the frame count, and for
  clarity on how key frames work with several. Build 5.3.2: a Frames control (1-256, applied on release, one Undo
  step; plain = copies of the last frame or cut from the end, Stretch = the evolution spread over the new count, key
  frames moved with it). Key Frame and Morph now say what they do: the key list, and which frames blend which keys
  (frames outside the first/last key copy it).
- **2026-12-10, live test 5.3.2:** frame count and key frame messages work. Spectral/Crossfade beside Morph read as
  actions. Build 5.3.3: "Key Frame   Morph mode: [Spectral] [Crossfade] [Morph Between Keys]"; choosing a mode says
  nothing changes until Morph Between Keys.
  Confirmed live; M5.3 committed (c761e0d).
- **2026-12-10, build 5.4 (LFO mode).** `EditorModel.TableMode` AUDIO / LFO, per table, in the sidecar
  (`"table": "lfo"`; an LFO table always writes one). Same samples; LFO shows 0..1 (labels `Grid.lfoLabel`), shapes
  render exact (`Transform.apply(x, exact, a)`), Size resamples in time (`FrameOps.resampleTime`: hold up, block
  average down), Normalize fits the table to 0..1 (`fitRange`), and switching to LFO sets crossfade morph and
  float32. Smooth is unchanged: its harmonic Gaussian is already a positive cyclic blur in time, so it doesn't ring
  on steps. Setting "New tables are for: Audio / LFO". Checked against the LFO generator's mapping in NumPy
  (-1 + 2v, 512-sample steps, crossfaded frame between keys). Steps whose count doesn't divide the frame put each
  boundary at ceil(s·n/steps); the generator uses floor (one sample apart; identical for powers of two).
- **2026-12-10, live test 5.4:** (1) Apply to a Wavetable LFO inside Polymer updates the LFO's display but not its
  modulation; saving under a new name and loading it works. Oscillators reload a changed file at the same path
  (M1), the LFO doesn't. The engine is handed the reference and loads the file itself, so whether it caches by path
  or only reloads when the path changes can't be seen in Java: an experiment in Bitwig decides. (2) Pitch steps
  sounded off key, possibly the stale table. (3) The target line said "Polymer" for the LFO: build 5.4.1 adds
  "› Wavetable LFO" (`atom instanceof Zic`; Zic's schema is `wavetable_lfo_atom`, found with jarsearch strings).
- **2026-12-10, live test 5.4 follow-up and build 5.4.2.** Pitch confirmed in key: a 4-step LFO table reads
  0, 0.333, 0.667, 1 in the Grid, so the 0..1 mapping is right. The LFO never picks up a changed table under a
  name it has already loaded, even when re-picked in its own browser; a new name works. Build 5.4.2: Apply to a
  Wavetable LFO saves the table as usual, then loads a copy `Wavetables/Wavetable Editor/LFO Applies/<name> #n.wt`
  (with sidecar); an identical copy is used again and none are deleted, since 0.6.1; before, only the newest 8 were kept (`core/AppliedCopies`). Opening a copy (Edit Wavetable on
  that LFO) edits and saves the original `<name>.wt`. Oscillators still load the file itself.
- **2026-12-10, live test 5.4.2:** confirmed. Repeated Apply to a Wavetable LFO changes the modulation at once.
- **2026-12-10, build 5.5 (step drawing).** `core/Steps` (immutable: levels as samples, per-step glide flags, glide
  length 0..1 of a step, curve −1..1 as expm1(6c·t)/expm1(6c), edge = cyclic moving average in samples); sample i is
  in step floor(i·N/n), as Stairs. `EditorModel` keeps steps per frame in the Undo state and the sidecar (`"steps"`
  entries), but an entry counts only while its frame still matches its render within 2e-4 (`Steps.matches`), so any
  other edit, frame move or 16-bit rounding needs no bookkeeping. `changeSteps(kind, s)` folds a run of one kind
  (an amount drag) into one Undo step. New frame size re-renders steps exactly. Steps tab: Steps / Glide / Curve /
  Edge amounts, From Frame, Shift, Reverse, Invert, Randomize; press to set levels, Alt-click toggles a step's glide
  (`press.ymo()`, bit 8). Offline: core tests and a NumPy model of the render on three saved step frames.
- **2026-12-10, live test 5.5 and build 5.5.1.** Steps tab works. Audio tables now show the LFO's problem too: Apply
  to an oscillator updates the display but not the sound when the file name is unchanged (M1 saw a same-name reload
  work; it no longer does, so don't rely on it). Build 5.5.1: every Apply loads a fresh copy, now in
  `Wavetables/Wavetable Editor/Applied/<name> #n.wt`; copies in the old `LFO Applies` folder still lead back to their
  table. Bitwig's own tables load as they are.
- **2026-12-10, live test 5.5.1:** confirmed. Repeated Apply to an oscillator changes the sound at once.
- **2026-12-10, build 5.6 (curve drawing).** `core/Drawn` (sealed: `Steps`, `Curve`) is what the model keeps per
  frame (`drawn`, was `steps`), with the same match-the-render rule. `core/Curve`: points from x = 0 to 1 (ends fixed
  at the edges, x never before the left neighbour), per segment a bend (−1..1, positive bulges up either way:
  curve = −bend·sign(rise) into `Drawn.shape`) or a hold; Loop keeps the last point level with the first. Presets,
  from-frame (one point per Grid X column), move-together with neighbour limits, insert (halves keep the bend),
  remove (never the ends). Sidecar: `"curves"` entries `{"curve": f, "x", "y", "bend", "hold", "loop"}` beside
  `"steps"` (`{"frame": f, ...}`). Curve tab: Preset dropdown, Loop, From Frame, Delete Points, Straighten; canvas
  double-click (timed here, 400 ms, same spot), Ctrl-click and box select, diamonds to bend, Alt-click to hold,
  Delete/Backspace key (names guessed: "delete", "backspace"; check the log's first-key line if it doesn't work).
  Offline: core tests and a NumPy model of the render on three saved curve frames.
- **2026-12-10, live test 5.6 and build 5.6.1.** Curves work. Asked for: shapes painted into grid cells, steps kept
  when switching to a curve (it turned them into a zig-zag of points sampled across the jumps), bigger handles.
  Build 5.6.1: Draw's **Shape** tool (`FrameOps.paintShape`, `EditorModel.repaintShape` redraws from the stroke's
  start like Line): one cycle of the chosen shape's exact form per grid column dragged across, bottom at the press
  height, top at the pointer's (a sideways drag fills the full height). `Curve.fromSteps` is exact: a hold per step,
  and a bent segment per glide (bend = −curve·sign(rise)); edge smoothing has no curve form. Curve.MAX 256 (64
  gliding steps need 129 points). The canvas remembers the last steps↔curve switch, so switching back before an edit
  restores the original exactly. Handles: points 8 units, step bars 4, hit radius 9.
- **2026-12-10, live test 5.6.1 and build 5.6.2.** Steps to curve confirmed. Wanted: the curve presets paintable in
  the Curve tab, and drawn frames converting to curves as faithfully as steps do. Build 5.6.2: Curve tab Edit Points /
  Paint; the preset menu picks what Paint uses, Fill Frame puts it across the frame. `Curve.painted` replaces the
  points inside the cells with the preset (cycles per cell, flipped with its bends on a downward drag), jumps in and
  out at the edges, keeps Loop only while the ends still match. Draw's Shape tool shares the cell geometry
  (`WaveCanvas.cells`). `Curve.fit`: Douglas-Peucker per run between single-sample jumps (a jump: > 0.05 and over 4x
  the steps beside it), the jumps as holds, then a golden-section bend per segment kept only if it lowers the squared
  error and stays within the tolerance (0.004); loosened until it fits 128 points.
- **2026-12-10, live test 5.6.2:** confirmed (preset painting in Curve, faithful frame-to-curve).
- **2026-12-10, build 5.7 (editor options).** Draw modes (Replace, Add, Multiply, Lift only, Lower only) and a soft
  brush (0..12.5 % of the cycle each side): a stroke keeps its own value and weight per sample
  (`FrameOps.strokeSegment`) and the frame is recomputed from the stroke-start snapshot (`FrameOps.combine`), so
  modes don't stack within a stroke. Frame range: `anchor` + `selected` (Shift-click or Shift+drag in the strip,
  Shift+Left/Right); All Frames processing, All and Sweep work on the range (a sweep runs first to last of the
  range). Frame commands (`EditorKeys.Command`, shared by buttons and keys): move left/right (Ctrl+Left/Right),
  insert blank / between (the morph-mode blend), copy/paste across tables (resampled; drawn frames re-rendered),
  duplicate (Ctrl+D), delete the range (Delete; in the Curve tab Delete only removes points). Keys 1-4 pick tabs
  (`EditorSession.pickTab`).
- **2026-12-11, live test 5.7:** confirmed (draw modes, brush, ranges, frame commands, keys).
- **2026-12-11, M6 build 6.0 (release prep, not live-tested yet).** Renamed to **WigTable**: mod id `wigtable`,
  shown name "Devices: WigTable", package `dev.redtile21.wigtable`, folder `patchbay-mods/wigtable`, action ids
  `wigtable_*`, settings section `wigtable`, colour ids `wigtable_*`, save folder `Wavetables/WigTable/` (old tables
  stay in `Wavetables/Wavetable Editor/` and still open; settings start from defaults once). The installed
  `mods/wavetable-editor` folder was removed and replaced by `mods/wigtable`. `MANUAL.md` (every tab, option, key,
  setting, file location and limit) ships with the mod and is the `documentation` resource; version 0.1.0.
  Cross-platform audit: shortcuts use Bitwig's platform shortcut bit (Cmd on macOS, Ctrl elsewhere; never the Win
  key), hints say Cmd/Option on macOS; the sidecar write falls back from an atomic move; applied-copy names match
  case-sensitively (Linux); file names avoid Windows' reserved names and stay under 100 characters; Flatpak Bitwig
  content counts as read-only. Already fine: `Locale.ROOT` everywhere, explicit little-endian I/O, paths built with
  `File`, no AWT/Swing or `os.name`. Known limits: the build scripts are Windows/PowerShell dev tooling only;
  `built_against` is Windows 6.1.4 (Patchbay translates for other platforms); the Delete key's name ("delete" /
  "backspace") is still unverified live.
- **2026-12-11, live test 6:** confirmed (Delete and Backspace work); committed as f175c57.
- **2026-12-11, release 0.1.0 packaged:** `python package-release.py .` (Windows counterpart of `package-mod.sh`) writes
  `releases/wigtable-0.1.0.zip`; it checks the packaged manifest against `mod.json` and that `helper.jar` holds only
  `dev/redtile21/` classes. Root README lists the mod.
- **2026-12-11, 0.1.0 released:** PR #27 merged to `main` (b91a82e); GitHub release `mods-2026-12-11` "Mods:
  WigTable 0.1.0" (published, not prerelease) with `wigtable-0.1.0.zip`; the downloaded asset matches the committed zip.
  GitHub CLI is installed per user via winget (`gh` on PATH in new shells).
- **2026-12-11, Launcher Check:** lists WigTable 0.1.0.
- **2026-12-11, release follow-up:** `docs/RELEASING.md` (on `main`, not on the old branch) also wants
  `check-launcher.py` and a Discord post: `check-launcher.py wigtable --github` passes for the mod (it reports the
  missing `~/dev/Patchbay-devices` checkout on this machine); `releases/discord-post-0.1.0.md` drafted, not committed.
  `gh` lives in `%LOCALAPPDATA%\Microsoft\WinGet\Packages\GitHub.cli_*in` (put it on PATH for check-launcher).
- **2026-12-11, build 0.2.0-dev.1 (3D view, branch `wigtable-3d`).** `Table3D` beside the frame view: every frame
  as a line in an oblique view (first frame front-left, last back-right), drawn back to front with each frame's area
  filled with the background so it hides those behind; selected orange, range lighter, key frames blue; at most 64
  lines (every k-th plus selected, range ends, keys) at about a point per 2 px. Click/drag picks frames (Shift:
  range). A **3D** checkbox (setting `show_3d`, default on) hides it. Fill is `gNZ`, move/line, `scr()`. `SZB`'s
  getters read a packed int (channel order unverified), so colours are blended from our own float triples.
- **2026-12-11, live test 0.2.0-dev.1:** confirmed (3D view beside the frame at full height, live updates, frame
  picking and Shift ranges, key frames blue, the 3D checkbox hides it).
- **2026-12-11, release 0.2.0:** the 3D view; same code as the tested dev.1 build, version bumped. Packaged with
  `package-release.py`, PREPARE_OK, check-launcher passes for the mod; branch `wigtable-0.2.0`.
- **2026-12-11, build 0.3.0-dev.1 (M7.1 panel redesign, branch `wigtable-ui`, not live-tested).** After a mockup the
  user brought: a header (WigTable, name and size, Audio/LFO segment, link pill with Next Wavetable, Undo/Redo, a
  Size dropdown); a toolbar of cards (Edit Mode, the tab's tools with a caption that follows the tab, Grid & Snap
  with 3D, Waveform Generator with the Shape/Modify dropdowns); the blue modifier band under it; the frame view with
  a 3D Wavetable card; a Frame Timeline card (prev/next arrows, frame commands, Frames, Stretch, the strip); a dock of
  Keyframes & Morphing, Processing (Normalize and Remove DC moved here) and Save & Device Action cards; a footer with
  the status and the main keys. Painted additions: `Caption` (muted card headings: Bitwig's labels take no colour),
  `ApplyButton` (orange, two lines, dimmed when unlinked; runs on release), a faint orange fill under the wave
  (`SZB` has an alpha constructor), "Frame n of N" on the canvas, numbered strip cards with KEY diamonds and an
  orange outline, the selected 3D frame tinted and outlined. Not done from the mockup: icons (none of our own
  yet; Bitwig's can't be copied), rounded corners, a Settings button (no way found to open Bitwig's settings
  page), inline Mix/Amount sliders (the band keeps them). Card heights in a row and the 3D card's height are the
  things to check live.
- **2026-12-11, live test 0.3.0-dev.1 and build dev.2.** Layout works. Asked for: Waveform Generator next to the
  tools card (Grid & Snap last), the 3D view on the right with the 2D wave filling. Cause: the 3D card was a column
  (caption + view), and a column shares out spare row width though the view inside has a fixed maximum; the 3D view
  now paints its own heading and sits in the row alone. The footer was wrapped in padding, which stopped it
  stretching; now added directly. Gotchas: a blanket text replace of a version string also hit a `requires`
  `min_version` (replace with context); PowerShell 5.1 `Set-Content -Encoding utf8` writes a BOM that
  `finish_manifest.py` rejects (write with `UTF8Encoding($false)` or Python).
- **2026-12-11, live test 0.3.0-dev.2 and build dev.3.** Confirmed: card order, 3D view on the right with the wave
  filling, link pill, Size dropdown, Apply with the device name, frame name on the canvas, wave fill, numbered strip
  with the orange outline, 3D selection box, two-line Steps tools. Still off: the footer only as wide as its text
  (a label given weight 1 doesn't make a bar stretch; the header stretches because of its `ocs()` gaps), now fixed
  with an `ocs()` before the keys. Known: cards in one row keep their own heights (top-aligned). Alignment lives in
  `dXM`'s protected layout code; no public stretch option found, so left as is.
- **2026-12-11, live test dev.3:** confirmed (footer spans the panel). **Release 0.3.0**: same code, version bumped;
  manual's panel overview rewritten for the cards; branch `wigtable-0.3.0`.
- **2026-12-12, moved to macOS 6.1.10 names (0.4.0-dev.1, branch `wigtable-file-handling`).** Ported with
  `tools/port-bitwig-names` and the map pack's `windows-6.1.7__macos-6.1.10` remap (1,216 edits, 16 files);
  `build.sh` builds on the Mac like the other mods. Checked against the 0.3.0 release (`javap -c -p -s -constants`):
  identical code but two port faults, both fixed: Translate renamed `Caption`'s override `iI_` → `iH_` but not the
  call to it in `mL_()` (which then called an unrelated Bitwig method), and Patchbay's remapper rewrote the status
  text "Loop: ..." to "LfBe: ..." (see Gotchas). `build.ps1` and `retarget.py` are the old Windows tooling and no
  longer match the sources.
- **2026-12-12, file handling, live test 7 (macOS 6.1.10): everything works.**
  - **Folder view**: its items are plain `java.io.File`s in the same results list (`dFl`), so the framework already
    offered our action there; `browserFile` only accepted `Dd` rows. `BrowserFiles.of` now takes `File`, `IBR`,
    `Dd` and `Dh` (→ `oWP()`). A probe hook on the library list's menu provider (`cDZ`) showed the framework covered
    every case, so it was removed: the mod has no hooks again.
  - **Drag and drop**: the panel root is wrapped in Bitwig's drop area, `dpL.sxw(widget, dKc)` (schema
    `data_source_drop_area_widget`). Our `dKc` returns an insertion point (`zVN` subclass taking any `J1X`) whose
    insert (`INJ`, `sxw(xF)`, no completion call, as Bitwig's `aRU`) opens the first file. Finder drags: the files come
    from the drag data, `dKL.PDZ()` (`epR`) → `oUy(File.class)`, else its `text/uri-list`. Browser drags: the
    wavetable data source `gTr.pHP()` (`bV` refs → file). Tested: `.wav` and `.wt` from Finder (iCloud folders), a
    user-library `.wt` and a Serum table from Bitwig's browser, and the folder-view menu on both.

- **2026-12-12, 0.4.0 released** (tag `mods-2026-12-12`).
- **2026-12-14, Filter and Shaper tables (0.5.0-dev.1, branch `wigtable-filter-shaper`; built, not live-tested).**
  - `EditorModel.TableMode` is now Audio, LFO, Filter, Shaper (header toggle, Settings' *New tables are for*,
    sidecar `"table"`: `audio`/`lfo`/`filter`/`shaper`; old sidecars read as before). `exact()` (LFO or Shaper)
    replaces `lfo()` where shapes are rendered. Shaper: crossfade morph, float32, resize by `FrameOps.resampleCurve`
    (straight lines, ends fixed), Normalize to 1.0. Filter: spectral morph, opens the Harmonics tab.
  - Presets: `core/FilterShape` (Low Pass, High Pass, Band Pass, Notch, Comb, Formant, Tilt; last amount Source
    Flat/Saw, removed in 0.5.1) and `core/ShaperShape` (Linear, Soft Clip, Hard Clip, Asym Saturate, Fold, Sine Fold, Wrap, Quantize,
    Rectify, Dead Zone, Curve, Chebyshev; last amount Mix). Each mode's own Shape dropdown (three dropdowns, one
    shown). `Transform.sweepStart/sweepEnd`: opening a preset sets the "to" amounts; choosing Sweep before touching an
    amount sets the start too (a shaper starts at the clean line).
  - Guides: `core/FilterGuides` (dB below the loudest of bands 1-64, rows, octave lines, a warning above band 64 or
    for a silent frame; dragging bars in dB from the loudest band at press, Snap 6 dB) and `core/ShaperGuides`
    (dashed clean diagonal, input axis, readout: out at in 0, gain at 0, symmetry). Shaper frames draw end to end,
    not as a cycle (`drawWave/fillWave(..., curve)`).
  - A table opened or made for a device whose place names *WaveFilter* starts as Filter, *Shaper* as Shaper
    (`EditorSession.modeFor`), unless its sidecar names a type; new Filter/Shaper tables start flat / as the line.
  - Offline: `run-tests.sh` (new: the macOS runner, NumPy via `uv`) 0 FAIL, `CORE_TESTS_OK`, `CROSSCHECK_OK`
    (NumPy models of every response and curve, Chebyshev 5 → harmonic 5); `RETARGET_OK`; `PREPARE_OK`, 10 targets
    `MAPPED`, 0 warnings.
  - Shaped by the user's example tables (`~/dev/WT Wavetables/Filters`, `Waveshaping`; read only): shaper tables are
    curves with input −1 → +1 across the frame, frame 0 usually the clean line; the filter tables are saws through a
    filter (levels fall 6 dB/oct), hence Source Saw and the manual's tip to Tilt +6 dB/oct for WaveFilter.
- **2026-12-14, filter guidance after the first test (0.5.0-dev.1, not live-tested).** Feedback: easy to make
  weird filter tables, hard to make usable ones; unclear whether the 64 bars were the bands; the above-64 warning
  unclear. The warning fired on every new Filter table: Flat frames carried harmonics to n/2 − 1.
  - Flat filter frames now stop at band 64 (`FilterShape.BANDS`); Saw frames keep going. Cutoff/Centre map 64^a
    (was 256^a), so the whole knob is inside WaveFilter's bands. LP default cutoff 0.8 (h 28).
  - Filter view: octave axis (`FilterGuides.x/bandAt`, band h spans h ± ½), Hz labels at 110 Hz (the device's
    default Frequency), a "65+" column for the level above band 64, amber spike bars (12 dB from both neighbours),
    the previous frame as a grey line, and a readout of what passes (bands within 6 dB, low/high/band-pass, comb).
    Drags between bars interpolate in dB.
  - New modifier `SMOOTH` ("Smooth Levels", Spectrum): Gaussian mean of dB levels over log2 distance, σ = Width/2
    oct, floor −60 dB, harmonics above the last within 100 dB untouched; a harmonic that was silent gets the Newman
    phase (else its phase is FFT noise and the NumPy model can't match). Named so as not to clash with Processing's
    Smooth (a low-pass).
- **2026-12-14, laptop width (0.5.0-dev.2, not live-tested).** On a laptop (panel about 1,100 layout units) the
  header, toolbar (about 1,770 units), timeline buttons (about 1,220) and dock (about 1,700) were cut off at the
  right. Now everything aims at 1,050 or less: toolbar in two rows (Edit Mode + tools; Generator, Grid & Snap,
  Processing); Processing and the eight frame commands are dropdowns (`Dropdown` with `get` = −1 acts as a menu);
  the dock is Keyframes + Save; the modifier band is three lines (head, amounts, Sweep's end amounts); the header's
  title and link pill are cut with "…" (`EditorView.cut`), the type note dropped (the segment shows it), "Size:"
  dropped, "Next Wavetable" is "Next"; harmonics hints are short (a long label widened the tools card). Filter view:
  dB labels skip when they would overlap, labels sit on a dark backing over the bars, end bands are never spikes.
  `dXX.vnG()` clears a container, so a run-time wide/compact switch is possible later if wanted.
- **2026-12-14, height and readable filter view (0.5.0-dev.3, not live-tested).** dev.2 fit the width but needed a
  tall window, and the filter text over the bars got in the way of editing. Now the second toolbar row and the dock
  are one-line cards (`inlineCard`: heading beside the controls), the frame strip is 48 units (was 64), the
  filter readout is in the Harmonics card (two labels, refreshed with the model), and the filter view keeps
  margins for its dB labels (left, `gutterLeft`) and band labels (below, `gutterBottom`); `levelAt` and `barAt`
  use the bars' area.
- **2026-12-14, 0.5.0 released** (tag `mods-2026-12-14`, PR #31): the dev.3 build, live-tested on a laptop.
- **2026-12-14, Filter tables match EB WaveFilter 0.9.0 (0.5.1-dev.1, branch `wigtable-0.5.1`; built, installed,
  not live-tested).** 0.5.0 was designed against WaveFilter's rev 1 (64 bands at k × 110 Hz, levels read directly);
  the device has read |X_h| · h over harmonics 1-1023 since rev 2 (`docs/contracts.md`, "WigTable ↔ EB WaveFilter";
  the device's model is `Patchbay-devices/EB WaveFilter/source/ref.py`, `curve_db`).
  - `core/FilterGuides`: the response is `curve(amp, top)` = |X_h| · h, `top(frameSize)` = min(1023, n/2 − 1);
    pitch `hz(h)` = h/20 × Cutoff (1 kHz default); view floor −72 dB (device −110); `harmonicsIn(u0, u1)` gives
    the harmonics under one pixel (several in the top octaves); the readout flags frames under 2048 points (they stop
    below h1023, which WaveFilter hears as a cut). The 64-band limit, `beyond`, the "65+" column and its warning are
    gone.
  - `core/FilterShape`: no Source amount; every frame is a saw through the response (g/h, saw phases, to n/2 − 1).
    Cutoff/Centre are 1024^a (a = 0.5 is h 32, 1.6 kHz at Cutoff 1 kHz), labelled "h 32 · 1.6 kHz". Formant's Pitch
    became Cutoff (f = h/20 × Cutoff, 250 Hz-4 kHz, default 1 kHz); Comb Spacing goes to 32. Defaults: LP h 64,
    HP h 16; sweeps LP to h 4, HP/BP/Notch to h 362.
  - `bitwig/WaveCanvas` filter view: one bar per harmonic where it is 3 px wide or more, else the loudest per pixel
    column; octave lines and labels h1 … h512 with pitch; a blue line at h20 (Cutoff). A drag sets every harmonic it
    passes, in one resynthesis (`Harmonics.setHarmonics`, `EditorModel.setHarmonics`): dragging over hundreds of
    harmonics one FFT each was too slow.
  - Filter tables are stored as float32 (as LFO and Shaper): a saw-relative cut near h1000 sits ~60 dB under the
    fundamental, where 16-bit was measured 2-3 dB off on the presets. A 0.5.0 table saved as 16-bit stays 16-bit
    under Save format "As opened".
  - Tests: the filter cases are now 2048-point frames (`filters-2048`); `crosscheck.py` reads them with a copy of
    WaveFilter's `curve_db` and, when `~/dev/Patchbay-devices` is on the machine (or `WAVEFILTER_REF` points at
    `ref.py`), checks the copy against the device's own `ref.py` (imported read-only) and that it reads a saw as flat.
- **2026-12-14, first look at dev.1 (screenshot, a 128-frame Formant AEIOU table): the view works; 0.5.1-dev.2.**
  Harmonic 1's bar spanned ½ … 1½ (1.6 octaves, an eighth of the view) with a wide gap before h2, and the status
  line still said "read as its harmonic levels". The axis now centres harmonic h on log h with edges at √(h(h ± 1))
  (`FilterGuides.lowEdge/highEdge`; h1 is one octave, 1/√2 … √2), and the status line describes saw-relative frames.
- **2026-12-14, laptop width with the browser open, and the opening height (0.5.1-dev.3; built, installed, not
  live-tested).** A dev.2 screenshot with the browser open (about 1,170 layout units of panel, at 1.4 px per unit)
  clipped every row at the right: the Generate / Grid / Process row measured about 1,250 units (Generate ~424,
  Grid ~377, Process ~420) and the other rows stretch to match. Fix: that row's cards have no headings now (~170
  units), the shape/modifier dropdowns are 132 wide (were 150), Grid X/Y 76 (84), Width 80 (88): an estimated
  ~1,020 units. The panel also always had to be dragged taller: `bitwig/PanelHeight` grows the part holding the view
  to at least 600 units (or a 0.6 share with a proportional divider) when it is shown, from `PanelShow.show` and a
  250 ms shown-watch in `EditorSession.addView`; it never shrinks a taller panel and leaves a height dragged while
  shown alone. It logs "panel height: …" when it moves the divider, and says so when the divider sets the other
  side's size (then it can't tell the panel's height and does nothing).
- **2026-12-14, dev.3 screenshot (Audio table, browser open): 0.5.1-dev.4.** Row 2 fits now. The panel opened
  at 0.6 of the split (log: lower part, `SPLITTER_SETS_SECOND_PROPORTION`, 0.333 → 0.6), about 500 units on the
  laptop; the user drags it to about 0.75, so `MIN_SHARE` is 0.75. Still clipped by ~40 units: the dock was the
  widest row (Morph ~489 + Save ~705 with Apply at 260 units, ~1,216 in all, matching the screenshot). The dock's
  cards lost their headings, Apply is 180 units (its text is cut to fit), the name field 140: ~1,010.
- **2026-12-14, dev.4 live-tested** (macOS 6.1.10, laptop, browser open): every row fits, the panel opens at about
  0.75 of the split. The filter view was checked on dev.2 (a Formant AEIOU table and an LP-BP-HP table linked to
  EB WaveFilter). Old, not fixed: the Draw view's y labels (+0.25, 0) sit over the wave at its left edge.

- **2026-12-25, Bitwig curves, naming, .wav tables (0.6.0-dev.1, branch `wigtable-0.6.0`; built, not live-tested).**
  - `.bwcurve` files are read with Bitwig's loader (`CurveFiles`: `kS.PDZ(siX)`), which also reads the encoded form
    factory curves are in. `core/BwCurve.toCurve` makes a `Curve` whose segments are flagged `bitwig` and use Bitwig's
    bend (`Drawn.bitwigShape`); WigTable's own segments keep theirs. Checked offline against Bitwig's evaluator on all
    229 factory and library curves here: 2,048 samples each, equal to float precision, and equal again after the sidecar.
    The properties are in `CurveInfo`, kept through edits and in the sidecar.
  - A curve can have thousands of points (one here has 3,010): `Curve.MAX` is 4096, and bend handles are only drawn (and
    hit) on segments wide enough to hold one.
  - Save As asks in the prompt band (`EditorSession.NameField`, `EditorView.addNameField`). A save is a `Job`: what
    follows it (Apply, or opening the other table after Save First) runs only once the file is written.
  - A device's `.wav` opens through `importWav(…, playing)`. Its frame size is asked of Bitwig's own reader
    (`DeviceWavetables.frameSize`), so it is what plays, whatever decided it.
  - Known: curve frames sample at i/n, Shaper tables are read at i/(n − 1), so a curve in a Shaper table is off by up to
    one sample at the right edge (as before 0.6.0).
  - To check live: the browser's menu row (one and several curves), drags from the browser and Finder, Bitwig's file
    dialog, Return in the Save As field, the prompt's width on a laptop, Edit Wavetable on a device playing a `.wav`.

- **2026-12-26, first live test of 0.6.0-dev.1, and build dev.2 (not live-tested).**
  - Reported: a curve's points sit off its line. The line was wrong, not the points: `drawWave` put level 0 at
    `y + h/2/range`, right only at range 1, so in a table peaking above full scale (a spectral morph at 1.51) it moved up;
    the sound was never affected. In the code since 0.1.0. Everything now goes through `Grid.levelY`.
  - Insert a curve as the current frame (browser menu, Curve tab): `changeDrawn(null, curve)`, so key frames stay.
  - Dragging in the frame strip moves the frame or range (`moveFramesTo`); it used to scrub, which the 3D view still does.
  - Frame commands for the user's own shortcuts use the actions framework's `bindOn` on `WaveCanvas`, `FrameStrip` and
    `Table3D`, so they take no key from the rest of Bitwig. `EditorKeys` sees keys first.
  - Duplicate with a range copied only the selected frame; now the range, as the manual said.

- **2026-12-26, live test of 0.6.0-dev.2, and build dev.3 (not live-tested).** Dragging frames works.
  - One curve now always replaces the current frame (menu, drop, Import Curve…); several still become new frames.
  - The arrow keys never reached our commands on macOS: Bitwig's US key name for Left is "next" and for Right "previous"
    (`_getTranslatedUsKeyCode` in `libbitwig-jni`, key codes 123 and 124). `core/KeyName` goes by the layout's name there.

- **2026-12-27, 0.6.0-dev.3 live-tested** (macOS 6.1.10): the user reports that everything works as expected.
  **0.6.0** is the same code with the version bumped.

## UI layer (Windows 6.1.7 names)

- Custom painting: subclass `dXM`, `VsA()` + `I_()` after `new`, `iP_()` true, paint in `beI(ijY)`; sizes from
  `iI_`/`mM_`/`nk_`. Rectangles (`sCA` colour, `Gef(x,y,w,h)`, `scr()` fill) and stroked paths (`gNZ` new path,
  `Gef(x,y)` move, `beI(x,y)` line, `wLf()` stroke, `beI(uDD.sCA)` bevel joins) both work (live test 2.3).
- Mouse: override `dwF.beI(eqw, x, y, eqv, clicks)` and return a `dtt` subclass (anonymous `dtt` compiles and maps).
  `x, y` there are widget-local; act only in `beI(dLf)` (press), because Bitwig also calls the method while hovering.
  Drag points = press point + (`dLk.wLf()/dvk()` − the press event's), so it works whether events are local or
  window coordinates. The first drag of a session logs both, to confirm on the live test.
- **Dropdown** (from Framework: Inspector's `Rows.choice`, 6.1.4 `dBX.cfM(rMe, Object[])`): `dDu.beI(uB1, Object[])`.
  The value is our own `uB1` (`getValue`/`setValue`/`isSettable`/`isObservable`, `addListener`/`removeListener(NVD)`
  from `hyr`); tell listeners with `NVD.eventOccurred(new MNh(source, before, now))`. `dDu.BBg(String)` is the text
  for a value outside the options. No framework offers a dropdown inside a panel (Rows needs an Inspector context).
- Push buttons: `dBz.beI(label, Runnable)`. Toggles: `dBC.beI(CNg)`. Checkbox: `dAW.beI(label, lIU)`.
- **Sizing** (live test 2.1): a widget's size rule is an `HLP`: `zfc.beI()` fills, `cjx(n)` is fixed (layout
  units). `a_(HLP)` sets the width and `Gef(HLP)` the height. Buttons in a row share out the whole width unless they
  get a width (`a_(new cjx(n))`). The text field `edN` is multi-line and takes any height it is offered, so give it
  `Gef(new cjx(22))`.
- After `DeviceWavetables.load`, the atom reports its new file a moment later; refresh again after the event.
- The Panels framework calls `content` once per place the view is shown; all views show one `EditorSession`, which
  holds them weakly.

- **Text in a painted widget** (from bo3k's Master Bo, translated 6.1.4 → 6.1.7): the font is
  `widget.kJ_().beI(widget.fxI(), widget)` (`dou` window, `ehb` font spec → `iiG`); `ijY.beI(iiG)` sets it,
  `ijY.beI(x, baseline, String, SZB)` draws; `iiG.beI().beI()` is the ascent (`FontExtents`), `iiG.beI(s).BBg()` the
  advance (`TextExtents`). Wrapped in `Ink`.
- **Modifiers mid-drag**: every mouse event has `dLc.ymo()` → `eqv`, and `eqv.ymo()` the bits (1 Shift, 2 Ctrl,
  4 Cmd, 8 Alt), so Shift can switch to fine during a drag (confirmed live). Double-click: the `clickCount` passed to the gesture
  factory is stale: Bitwig builds the gesture while hovering, before the click (live test 5.1: double-click never
  fired). Time two presses yourself.

## Lessons from other mods (reviewed 2026-12-08)

The repos in `../docs/sources.json` (shallow clones, read-only, outside this repo). Most use Windows 6.1.4 names;
`tools/py/xlate.py` translates them (and macOS 6.1.7) into our Windows 6.1.7 names with Patchbay's remap tables.
Best references, all Windows 6.1.7 unless noted:

- **Polarity `shape-amounts/ShapeEditor`**, a drag-edited curve in the Inspector, closest to our canvas:
  - Paths: `gNZ()` new path, `Gef(x,y)` move to, `beI(x,y)` line to, `wLf()` stroke, `Gef(x,y,r)` circle;
    `ZRB()`/`jTs()` save/restore; `beI(font)` then `beI(x, y, text, colour)` draws text.
  - Font and theme ink: `kJ_().beI(fxI(), this)`, `mWG().beI(this)` (`SZB.beI(alpha)` fades it), `SZB.beI("#e3a172")`.
  - **Scale**: `wGt(n)` turns layout units into device pixels, for Panel Scale and HiDPI. Use it for every size.
  - Drag events are widget-local: `move.wLf() - pressX`. Gestures should override `jW_()` (cancelled) and `jD_()`.
  - Attach/detach/dispose: `iB_()`, `iC_()`, `iz_()`. Tooltip: `zzi(text)`.
  - A drag that edits the document uses one long Undo transaction `dEy`: `beI(root, "Name", null, dragging)`, then
    `Gef()` on release.
- **Polarity `sample-clusters/SampleMap`**:
  - Real push button `dBz.beI(caption, Runnable)`; checkbox `dAW.PJ3(label)` with `vce()` as its boolean.
  - **Text field**: `xEo value = new xEo("")`, `edN.beI(new eem(value))`, `a_/Gef(zfc.beI())` fill width; read
    `value.f_()`, set `setValue`, listen `addListener`. This answers the name-field gap.
  - Tooltips `tWW(text)`. Mouse: `beI(eqw,…)` is the primary gesture and `Gef(eqw,…)` the fallback; override both.
- **shaboogen `line-waveforms`** (6.1.4): line width `max(1, round(uiScale))`, with 6.1.7 `ijY.BBg(w)` and
  `ijY.sCA()` the scale; **bevel joins** (`ijY.beI(uDD.sCA)`) so peaks don't spike; long paths stroked in chunks.
- **fatyzzz `tracker`** (macOS 6.1.7):
  - Keys: override `dwF.Gef(eqr)` (key down, return true when used) and `Gef(eqs)` (key up); take focus with `jv_()`.
    Bitwig's click handling takes focus back, so it re-takes it for ~300 ms after a click.
  - Context menu on our widget: `jb_()` true, `jc_()` false, then `beI(menu, x, y, mods)` (the menu class still
    needs translating).
- **Showing our panel from code (M4)**: bo3k's `master-bo-toggle` reaches framework internals by reflection;
  don't. Instead, `bml.panels.Views.nodes(window, modId, viewId)` (public) gives the node, and the framework's own
  `ViewNode.toggle` shows the route in 6.1.7 names:
  - the window's view: `aDs.dYz()` → `aCZ`; its settings: `aCZ.yX3()`;
  - the node's tab group: `alO.BBg(akJ.class)`; its saved choice: `akJ.beI(settings)`;
  - whether it's shown: `akJ.Gak()`; the node's name: `alO.Fhl()`. Set the choice to the name to show the tab.

## How a wavetable is loaded (Windows 6.1.7 names; traced 2026-12-08)

- **Atom**: `VPK` (abstract; subclasses `ttG`/`zgs` look like oscillators, with "Freq"/"Detune" strings; `xIq` has
  "Table Index"/"Phase"/"Out", likely an LFO or Grid module). `VPK.TaR()` gives the current reference (`Uzf`). It is
  not public: the mod kit lists it in `opens`.
- **Bitwig's file-to-wavetable path** (`Ncu`, used by the loader `d3k`): `Lpf file` → `dmF.beI(file.Gef())` picks the
  reader → `reader.Gef(file.Heb())` parses to `dmA` → `lYN.beI(file, dmA)` (resource) → `Uzf.beI(lYN)` (reference).
- **Install**: the atom's loader `gT.BBg()` calls `VPK.beI(Uzf, guI, boolean)`, which opens its own Undo step
  "Load Wavetable Resource", sets the reference, records the file on the device and closes the step. `guI(Object
  loaded, Awj item)`; `Awj(Lpf, metadata, origin)`. The `guI` must not be null (its file is read without a check on
  devices). We call it with `false` (no library metadata).
- **Equality skip**: `gJS.Gef(Uzf)` returns early when the new reference `equals` the current one. Live test 1 checks
  whether re-loading a changed file at the same path reloads.
- **Reading the current file**: `Uzf.Bqk()` (`GqW`) → `GqW.BBg()` (`lYN`) → `lYN.beI()` (`Lpf`) → `Lpf.beI()` (`File`).
- **Document tree**: `ytz.unz(Class)` = nearest ancestor-or-self of a type; `ytz.L_()` = parent;
  `ytz.vUU(null)` = every owned child (by schema; a null name means all).
- **Menus**: the Actions framework's `device()` is an `sgf` (6.1.4 `jsd`), `parameter()` a `Wrh` (6.1.4 `v3U`); both
  interfaces. Document devices (`...master.device.sgH` and subclasses) implement `sgf`.
- **User library**: `com.bitwig.flt.app.Hvv.mEL().IKw()`. Bitwig's Import Wavetables writes to
  `<library>/Wavetables/<folder>`; ours is `<library>/Wavetables/Wavetable Editor/`.
- Two classes share the short name `lYN` (`bitwig.obf.lYN` and `com.bitwig.flt.document.core.master.lYN`); the
  wavetable resource is the latter. Same for `Hvv` (`com.bitwig.flt.app.Hvv` vs `...packaging.core.Hvv`).

## Environment (the Mac, since 2026-12-12)

- Bitwig 6.1.10. Build: `PATCHBAY=~/Library/Application\ Support/PatchbayLauncher/installs/BML-0.36.0-dev.17-macos sh
  build.sh` (JDK 25). Install test builds into that install's `mods/`; Bitwig's log is
  `~/Library/Logs/Bitwig/BitwigStudio.log`.
- Sources use **macOS 6.1.10** names; `../retarget-mod.py` translates them to Windows 6.1.4 for release.

## Environment (the Windows machine, until 0.3.0)

- Bitwig 6.1.7 at `C:\Program Files\Bitwig Studio`. Factory wavetables:
  `%LOCALAPPDATA%\Bitwig Studio\installed-packages\5.0\Bitwig\Essentials\Wavetables\` (read in place by the tests;
  never copy or commit them).
- Patchbay Launcher install: `%LOCALAPPDATA%\PatchbayLauncher\installs\BML-0.36.0-dev.17-windows` (this is the one that
  runs Bitwig; install test builds into its `mods\`).
- Compile jar: `../build-cache/bitwig-compile.jar` (Windows 6.1.7 names, shared with clip-panel). Like clip-panel, this
  mod is written against **Windows 6.1.7** names and retargeted to Windows 6.1.4 by `retarget.py`.

## The `.wt` format (verified)

- Header: `"vawt"`, u32 frame size, u16 frame count, u16 flags, then samples, little endian. Flags: `0x04` int16
  (else float32), `0x08` int16 full range (else 15-bit, 16384 = 1.0), `0x10` metadata follows, `0x01`/`0x02`
  sample/loop.
- Bitwig's reader class checks the header with "Invalid header, expected 'vawt'".
- **15-bit tables (`0x04`) go above 1.0**: factory peaks reach 27462/16384 = 1.68. Don't clamp to ±1 on load; the
  editor must show them as they are and only normalize when asked.
- Frame counts aren't powers of two (3..446 in the factory set). Don't assume 256.
- int16 to float to int16 is exact with these scales, so a table we only open and save stays byte-identical.

## Where Bitwig keeps wavetable state (Windows 6.1.7 names; research only, never use as strings)

- `Uzf`: the device's wavetable file reference; default `Bitwig` / `Essentials` / `Wavetables/Digital/Standard Four.wt`.
- `com.bitwig.flt.widget.core.device.MhB`: the "Wavetables" picker popup in the device UI.
- `dmJ`: the `.wt` reader. `com.bitwig.samplefile.Tlo`: knows the `clm ` WAV chunk. `dmM`: knows `uhWT`.
- `com.bitwig.flt.app.vMG`: the `import_wavetables` action ("Select folder to import wavetable files from...").
- `WavetableAtomInsertionPoint`: paste target for wavetables (a possible route for applying a table).

## Gotchas

- **The Shaper convention**: sample i of n is the output for input −1 + 2i/(n − 1) (both ends included, no
  wrap). A shaper device reading these tables (WigTableShaper) must use the same mapping, or a straight line won't be
  clean. Frame sizes are powers of two, so input 0 falls between the two middle samples.
- **Filter levels are relative**: EB WaveFilter normalises each frame to its loudest of bands 1-64; a frame's
  absolute level and its phases don't matter. FilterShape frames use Newman phases (πh²/H) so a flat response keeps a
  low peak and survives 16-bit storage.

- **Patchbay's remapper rewrites string literals that read as type signatures**: "Loop: ..." is `L` + class `oop` +
  `:` (a generic signature), and `oop` is a macOS 6.1.10 class, so the Windows 6.1.4 build said "LfBe: ...". The
  round trip can't see it (translating back restores it); `retarget-mod.py` now compares the literals and fails.
  Don't start a message with `L` + a short name + `:` or `;`.
- **A class with no counterpart passes through by name and can collide**: `epW` (macOS 6.1.10, the drag-data helper)
  has no Windows 6.1.4 counterpart, kept its name, and `epW` in 6.1.4 is another class; only the round trip caught
  it. Use mapped classes (`epR` here) and read the remap when the round trip fails.
- **`BEFORE_RETURN` can't read arguments that are dead by then**: a hook on `cFY.addContextMenuItems` failed deep
  verification ("Bad local variable type", locals `{ 'cFY' }`). Hook at `ENTRY` when the arguments are needed.

- **Platform shortcut key**: Bitwig's modifier set `eqv` has bits Shift 1, Ctrl 2, Cmd/Super 4, Alt 8, AltGr 16, and
  the static `eqv.beI` is the platform's shortcut bit (4 on macOS, 2 elsewhere); `ef.Gef()` is "is macOS" (Windows
  6.1.7 names). `bitwig/Platform.java` wraps both, with Ctrl/not-Mac fallbacks. Never test the Ctrl bit directly: on
  macOS Ctrl-click is a right-click.
- **The Bash tool collapses doubled backslashes, even in a quoted heredoc.** Python edit scripts with Java regexes
  (`"\\{"`) lose a level; write such scripts with the Write tool and run them from the scratchpad.

- **javac's definite assignment covers `this.x` in a constructor lambda.** A lambda in the constructor that reads a
  final field assigned later fails to compile even as `this.wave`; call a method instead.

- **Bitwig's engine keeps a wavetable by file name.** Loading a changed `.wt` at the same path updates the device's
  display but not its sound or modulation, for the whole session: the Wavetable LFO always, oscillators too (live
  test 5.5). Give every Apply a new file name (`AppliedCopies`).

- **Windows PowerShell 5.1 splatting into a native exe**: `& $Java -cp $dir Class $out @Roots` passed a lone `:` as
  the first program argument. Build the argument array explicitly (`$args = @(...) + @($Roots); & $Java $args`).
- **The compile jar is stubs**: `javap -c` shows signatures but no bytecode, so which coordinates an event getter
  returns can't be read offline. Design so either answer works, and log the values on the first live use.
- **Text entry**: the field is `edN.beI(new eem(xEo))`; `xEo` is a settable string value of our own (read `f_()`,
  write `setValue`, listen `addListener`). `edN` is multi-line: give it a fixed height.
- **Browser results** (6.1.7): `ActionContext.item()` is a `bitwig.obf.CT`; `CT.mEL()` is its file (`Lpf`, null for
  results without one), `Lpf.beI()` the `java.io.File`. In Windows 6.1.4 names that is `CH.tp2()` (shaboogen's
  add-to-drum-machine). Filter by file extension rather than by the result-kind enum (`CT.hQ_()`, a `qV`).
- **Files can vanish under corporate DLP**: on a managed machine a data-protection agent may quarantine a file (it
  is replaced by a `[Quarantined] <name>.txt` notice). If a tracked file goes missing, look for such a notice, stop
  and ask; don't commit the deletion or the notice, and don't recover the file from the quarantine yourself.
- **A missing registration passes every offline check.** Live test 2 had no panel button: Bitwig's log said
  `[panel-management-framework] views: 0`. `mod.json` had no Panels registration because a PowerShell multi-line
  `.Replace` with LF newlines matched nothing in the CRLF file, and I had only checked that the JSON still parsed.
  `build.ps1` now fails when a `package/*.properties` descriptor isn't registered or a file resource is missing.
  Edit manifests with the Edit tool, and after an install check the framework's count line in
  `%LOCALAPPDATA%\Bitwig Studio\BitwigStudio.log`.
- **Test tables are int16 unless told otherwise**: a `Wavetable` written for a NumPy check rounds by up to 1.5e-5;
  set `format = FLOAT32` when the check is tighter than that.
- **Undo restores copies**: after Undo of a delete, the document holds new objects; references kept from before
  stay detached. Find the restored object again by its place, not by identity.
- **Static order in a singleton**: `static final INSTANCE = new X()` runs the constructor before later static
  fields exist; anything the constructor needs from them (an executor) must start lazily.
- **A failed Python rewrite empties the file**: `open(p, 'w')` truncates before `write` runs, so an encoding error
  (cp1252 can't write `−`) leaves an empty file. Write with `encoding='utf-8'` (and keep Java test sources ASCII);
  restore from git if it happens.
- **Test folders persist between runs**: tests that count files (the `<name> N` naming) must clear their folder first.
- **Research sites blocked**: the fetch proxy refuses vital.audio, forum.vital.audio, davidmvogel.com (Vital docs
  mirror) and carvetoy.online. doc.carvetoy.online and databroth.com load.
- **Retarget name collisions**: after translating to 6.1.4, an old build's class name can equal an unrelated 6.1.7
  class (6.1.4's window class is `dnf`; 6.1.7 has a different `dnf`). `retarget.py` checked for 6.1.7-only classes in
  the translated jar and failed on that; it now checks classes in the untranslated jar (members still after).
- **Sampling a jump doesn't band-limit it**: sampling a pulse at 4n-8n points (even box-averaged) and keeping the low
  harmonics tilts its spectrum by about (h/m)^2 (-0.6 % at h 511, m 8192), because the folded harmonics of a jump add
  up coherently. Shapes with jumps get their harmonics exactly (from the jumps) instead. In a fine-sampled reference,
  a jump also moves to the nearest sample: a first-order 1/M error (1.5e-4 at M = 2^22), so allow for it.
- **Reading Bitwig's jar**: the SDK's `docs/sdk/jarsearch.py` searches `bitwig.jar` in place (strings, callers,
  subclasses); its `read_class` also gives one class's constants and member references, in memory. The compile jar
  has signatures only (no method bodies). Native engine behaviour isn't in the jar at all.

## 0.6.1-dev.1 (2026-12-29)

- **Applied copies:** an unchanged table reuses its copy, so repeated Applies no longer fill the folder; none are deleted.
- **Undo steps share unchanged frames** (`Wavetable.snapshot`, `EditorModel.State`): 40 strokes on 256 frames keep about 40
  more frames, not 40 tables. Rule: a step's table is never edited; `restore` works on a copy. A change to every frame still
  costs a whole table (2 MiB at 256 x 2048).
- **WAV data length:** kept as a `long`; 0xFFFFFFFF (written by programs that stream) crashed the import.
- **Not done:** storing the peak. Scanning 256 x 2048 samples takes 0.11 ms here, so it isn't what costs time in a redraw.
- `run-tests.sh` and `build.sh` share `build/`: never run them at the same time.
- **Live test 2026-12-29 (macOS 6.1.10):** Undo/Redo in the editor work; unchanged Applies reused `#1`, a change gave `#2`;
  all copies were kept past eight; the unknown-length WAV opened in the editor and its table was applied to Polymer.
- **Bitwig itself can't load a WAV of unknown length** ("Mandatory RIFF chunk data missing"), as a wavetable or a sample. Only
  the editor's import reads it.
- **Two Undo histories, on purpose:** strokes exist only in the editor, so Bitwig's Undo can't see them; only an Apply is a
  Bitwig Undo step. Cmd+Z goes to the editor while its waveform or frame strip has keyboard focus.

## 0.6.1-dev.2: FLAC wavetables (2026-12-29)

- **How Bitwig reads tables:** `dmA` is its list of readers (`OMF.Cwy` adds `.wt` and WAV at the start). `FlacTables` adds one for
  FLAC (`eCN`) there, so devices, drops, presets, the table display and Import Wavetables all take FLACs without more hooks.
- **The engine only takes `.wt`:** other formats are converted to a temporary `.wt` (`master.ODK`, writer `dmE`) in 16 bits. That
  ruins curve tables (EB WaveFilter: up to 4 dB off above -40 dB, much more below -60 dB). The one call in `dmB` that writes a table is
  replaced for tables from FLACs, which are written as 32-bit float. WAVs still go Bitwig's way.
- **Reading is header only** (`core/FlacInfo`) until the samples are asked for: the library asks about files often.
- **Readers must throw `IOException`** (Bitwig catches it and shows the message), though the compile jar doesn't declare it.
- **Not in the browser's Wavetables category:** it picks files by type only (`QG.sxw(Collection)`), so adding FLAC would list every
  FLAC sample as a wavetable.
- Checked outside Bitwig with the patched classes: 402 FLAC tables converted, 401 equal to their `.wt` copies (the last one's copy
  has another first frame), 5.6 ms each; folder import; a WAV still gives 16 bits.
- **Live test 2026-12-29 (macOS 6.1.10):** the user confirmed all steps: drops on EB WaveFilter, EB TableShaper and Polymer,
  save and reopen, Edit Wavetable and Apply, Import Wavetables…, and ordinary FLAC samples as before.
- **0.6.1-dev.3:** `Sidecar` and `WtCodec` replace files through the shared `Replace` (`shared/java`), which tries again when Windows
  holds the file.
