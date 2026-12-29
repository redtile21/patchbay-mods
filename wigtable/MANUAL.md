# WigTable manual

WigTable is a wavetable editor that runs inside Bitwig Studio as a Patchbay mod. It edits the wavetables used by:

- the **Wavetable** oscillator in Polymer (and anywhere else Bitwig offers it),
- the Grid's **Wavetable** module (Poly Grid, FX Grid, Note Grid),
- the **Wavetable LFO** modulator.

You draw, step, curve and shape single-cycle frames, build a table from them, and **Apply** it straight to the
device. Tables are saved as Bitwig's own `.wt` format, so any Bitwig wavetable device can load them later, with or
without WigTable installed.

Contents

1. [Install](#1-install)
2. [Opening the editor](#2-opening-the-editor)
3. [The panel at a glance](#3-the-panel-at-a-glance)
4. [Table types: Audio, LFO, Filter, Shaper](#4-table-types)
5. [Grid and Snap](#5-grid-and-snap)
6. [Draw tab](#6-draw-tab)
7. [Steps tab](#7-steps-tab)
8. [Curve tab](#8-curve-tab)
9. [Harmonics tab](#9-harmonics-tab)
10. [Shapes and modifiers](#10-shapes-and-modifiers)
11. [Frames](#11-frames)
12. [Key frames and morphing](#12-key-frames-and-morphing)
13. [Processing](#13-processing)
14. [Saving and applying](#14-saving-and-applying)
15. [Files and folders](#15-files-and-folders)
16. [Settings](#16-settings)
17. [Keyboard and mouse reference](#17-keyboard-and-mouse-reference)
18. [Limits](#18-limits)
19. [Troubleshooting](#19-troubleshooting)

Throughout, **Cmd** means Cmd on macOS and Ctrl on Windows and Linux; **Option** means Option on macOS and Alt
elsewhere. The editor's own hints use the right names for your system.

---

## 1. Install

WigTable needs Bitwig Studio 6.1 with the Patchbay mod loader, and these Patchbay frameworks (the Patchbay
Launcher installs them with the mod):

- Actions and Menus
- Panels
- Settings
- Notifications

Install **Devices: WigTable** from the Patchbay Launcher, make sure it is enabled, and start Bitwig.

If you used the development versions called *Wavetable Editor*: WigTable replaces it. Remove the old mod. Your
saved tables stay where they were (`Wavetables/Wavetable Editor/` in your user library) and open as usual; new
saves go to `Wavetables/WigTable/`. The editor's settings start again from their defaults.

## 2. Opening the editor

There are five ways in:

| From | Do this |
|---|---|
| A device | Right-click a Wavetable oscillator, a Grid Wavetable module or a Wavetable LFO (its header, a knob, or the module or modulator itself) and choose **Edit Wavetable…** or **New Wavetable…**. |
| The browser | Right-click a `.wt`, `.wav` or `.flac` file and choose **Open in WigTable**: in search results and in the browser's folder view alike. |
| Drag and drop | Drag a `.wt`, `.wav` or `.flac` file onto the WigTable panel: from Bitwig's browser, or from Finder or Explorer. |
| The Commander or a shortcut | Run **WigTable: Edit Selected Device's Wavetable**. It opens the wavetable of the selected device on the current track. Bind it to a key in Bitwig's Shortcuts settings if you use it often. |
| The panel button | Click the WigTable button in the bottom bar to show the panel with whatever you were last editing. |

- **Edit Wavetable…** opens the table the device is using now. If that is one of Bitwig's own tables, it opens
  read-only: you can change it freely, and saving makes a copy under your own name. Bitwig's files are never changed.
  A `.wav` table opens too, cut into the frames the device plays; Save and Apply write it as a `.wt` and leave the
  `.wav` as it is.
- **New Wavetable…** starts a fresh table as set in [Settings](#16-settings) (by default 16 frames of 2048 samples,
  morphing from sine to saw).
- **Open in WigTable** and drag and drop open a file without linking it to a device: Apply keeps going to the
  device you last opened from. A `.wav` file is imported (see [WAV import](#wav-import)).
- Bitwig curves (`.bwcurve`) don't open as a table: they are put into the open one as frames
  ([Curves from Bitwig](#curves-from-bitwig)).
- Drop one wavetable at a time. When you drop several, WigTable opens the first and the status line says how many were
  left out.

A device whose wavetable you open becomes the editor's **target**: Apply loads the table there. A device with more
than one wavetable slot (for example a Poly Grid with two Wavetable modules) offers **Next Wavetable** to choose
which one Apply goes to.

If the current table has unsaved changes when you open another, a bright question bar asks first: **Save First**
saves yours and then opens the new table, **Discard Them** opens it without saving, **Keep Editing** keeps yours. With Keep Editing, Apply now goes to the device you just
right-clicked, so you can send one table to several devices.

## 3. The panel at a glance

From top to bottom:

1. **Header.** *WigTable*, with the table's name (`*` when there are unsaved changes), its size (frames × samples),
   a note when it is one of Bitwig's own tables, and a warning when it peaks above full scale. Long names are
   shortened with "…" so the panel fits a laptop screen. Then:
   - **Audio** / **LFO** / **Filter** / **Shaper**: the table type ([section 4](#4-table-types)).
   - **The link pill**: where Apply goes. Green *LINKED TO*: a device. Red *REMOVED*: that device was deleted
     (undoing the removal in Bitwig brings the link back). Amber *NOT LINKED*: no device, so Save works but Apply has
     nowhere to go. **Next** appears in it when the device has several wavetables.
   - **Undo**, **Redo**, and the **Size** dropdown: samples per frame ([Frame count, size and level](#frame-count-size-and-level)).
2. **Question bar** (only while a question is waiting): unsaved changes, overwrite, or a table too loud for 16-bit.
3. **Toolbar**, two rows of cards (the second row's cards are one line high and have no headings, so the row fits
   a laptop with the browser open: the shape and modifier dropdowns, the grid, and processing):
   - **Edit Mode**: the four tabs, **Draw**, **Steps**, **Curve** and **Harmonics**.
   - **Draw Tools** / **Step Tools** / **Curve Tools** / **Harmonics**: the current tab's controls.
   - **Waveform Generator**: the **Shape** and **Modify** dropdowns ([section 10](#10-shapes-and-modifiers)). While one
     is open, a blue band below the toolbar shows its amounts: the first line has its scope and **Done**/**Revert**,
     the next its amounts, and with Sweep a third line the amounts it ends at.
   - **Grid & Snap**: **Snap**, **Grid X**, **Grid Y** and **3D**.
   - **Processing**: the **Process…** dropdown, **Width** and **All Frames** ([section 13](#13-processing)).
4. **The frame view.** The selected frame, drawn large, with the grid behind it and its name in the corner
   (*Frame 3 of 16*, *(Key Frame)*, or a range). All drawing happens here. To its right, the
   [3D view](#the-3d-view) shows the whole table.
5. **Frame Timeline.** **◀** / **▶** step through the frames, then the **Frame…** dropdown of
   [frame commands](#frame-commands), **Frames** and **Stretch**.
   Below them, every frame as a numbered card: key frames have a blue ◆ KEY badge, the selected frame an orange
   outline, and a range is shaded.
6. **Dock**, two one-line cards without headings:
   - **Morph** (key frames and morphing): **Key Frame**, the morph mode (**Spectral** / **Crossfade**), **Morph Between Keys**.
   - **Save** (saving and applying): the **Name** field, **Save**, **Save As…**, and the orange **APPLY TO DEVICE**
     button with the device's name under it (dimmed when there is no device).
7. **Footer.** What just happened, and hints for the tool you picked (read it when something doesn't do what you
   expect); the main keys on the right.

**Undo** and **Redo** cover every change made in the editor (64 steps). They do not undo an Apply: use Bitwig's
own Undo for that (see [Saving and applying](#14-saving-and-applying)). Bitwig's Undo doesn't see your
strokes: it only steps back through Applies. Cmd+Z / Ctrl+Z goes to the editor while the waveform or the frame strip has
keyboard focus.

## 4. Table types

The **Audio** / **LFO** / **Filter** / **Shaper** toggle says what the table is for. It changes how the editor shows
and treats the samples, not the samples themselves.

| | Audio | LFO | Filter | Shaper |
|---|---|---|---|---|
| For | Oscillators | The Wavetable LFO | EB WaveFilter | Wavetable shapers (WigTableShaper) |
| A frame is | One cycle of sound | One cycle of movement | A filter response | A transfer curve |
| View | −1 … +1 | 0 … 1 | Harmonics, in dB | Input −1 … +1 across, output up and down |
| Shapes | Waves, band-limited | Waves, exact | Filter responses | Shaper curves, exact |
| Size | Resamples by harmonics | Resamples in time | Resamples by harmonics | Resamples along the curve |
| Normalize | Peak at 0.98 | Fills 0 … 1 | Peak at 0.98 | Peak at full scale |
| Morph | Spectral or Crossfade | Crossfade | Spectral | Crossfade |
| Saved as | 16-bit or 32-bit float | 32-bit float | 16-bit or 32-bit float | 32-bit float |

Tables made with WigTable remember their type in their sidecar file. New tables start as the type set in Settings
(**New tables are for**): a new Filter table starts flat (a saw: every harmonic passes), a new Shaper table as the clean line
on every frame. A table opened from **EB WaveFilter** starts as a Filter table, and one opened from a device
with *Shaper* in its name as a Shaper table, unless the table was saved with a type of its own.

### Filter tables

EB WaveFilter (0.9.0) reads each frame as a sawtooth played through a filter, the way oscillator filter tables are
made. The response at harmonic *h* is the harmonic's level × *h*, so a plain saw (levels 1/*h*) is flat and passes
everything, and a saw through a low-pass is that low-pass. It reads harmonics 1 to 1023 of a 2048-point frame,
relative to the loudest (0 dB, down to −110 dB). Harmonic 20 sits at the device's **Cutoff**, so harmonic *h* plays
at *h*/20 × Cutoff: at the default 1 kHz, harmonic 1 is 50 Hz and harmonic 400 is 20 kHz. With the default **Min
Phase** only the levels count; **Table Phase** also uses the frame's phases.

Switching to Filter opens the [Harmonics tab](#9-harmonics-tab), drawn for filters:

- **The response, as WaveFilter reads it**: harmonics 1 to 1023, spaced by octaves as an EQ draws them, each
  centred on its own pitch (harmonic 1 is one octave wide). Low
  harmonics are wide bars; higher up, where one pixel holds several harmonics, each pixel shows the loudest of them.
  The height is the response in dB below the loudest, from 0 dB at the top to −72 dB at the bottom.
- **Drawing**: a drag sets every harmonic it passes over, in a straight line in dB; with Snap it lands on 6 dB
  steps; dragging to the bottom cuts. WigTable writes the saw-relative level for you (the response ÷ *h*), so what
  you draw is what WaveFilter hears.
- **Octave lines** at harmonics 2, 4 … 512, labelled with the harmonic and its pitch at WaveFilter's default Cutoff
  (*h16 800 Hz*). Turning Cutoff moves every harmonic with it. **The blue line** is harmonic 20, where Cutoff sits.
- **Guide rows** at 0, −6, −12, −24, −36, −48 and −60 dB. The −6 dB row is brighter: harmonics above it are what the
  frame passes.
- **Amber** marks harmonics more than 12 dB above or below both neighbours. Single spikes and holes ring like a comb
  instead of filtering; **Modify → Smooth Levels** evens them out.
- **A thin grey line** is the previous frame's response, so each frame can follow on from the last: big jumps from
  frame to frame make Position jump too.
- **The readout** is in the Harmonics card above the view, so no text covers the bars: what the frame passes (the
  harmonics within 6 dB of the loudest, as low-, high- or band-pass, with their pitch at Cutoff 1 kHz), and on a
  second line what needs attention, such as a frame shorter than 2048 points (it stops below harmonic 1023, which
  WaveFilter hears as a cut).

Filter tables are saved as 32-bit float (unless Settings ask for 16-bit), so deep cuts at the top harmonics, whose
levels are about 60 dB under the fundamental's, stay exact.

**Making usable filter tables.** A filter that sounds like a filter has a smooth response: a few dB per harmonic
at most, with slopes rather than steps. The reliable way to get one:

1. Start from a [filter response](#filter-responses) (Low Pass, Band Pass …) and **Sweep** it across the table.
   The first and last frames are the filter's two ends; Position moves between them.
2. Adjust single frames in the Harmonics tab by dragging across many harmonics at once, not by clicking single bars.
3. Run **Modify → Smooth Levels** (Width 0.3–0.6 oct) over hand-drawn frames to take out spikes.
4. Make the key frames and let **Morph** (spectral) fill in between, so neighbouring frames stay close (watch the
   grey line).

Sweeps to start from: a low-pass closing, a band-pass moving up, a comb drifting like a phaser, or vowels in turn.

Filter tables from other places (such as Bitwig's and other oscillators' filter tables) are made the same way, so
they open in the Filter view as they sound in WaveFilter, and the tables WigTable makes also work in an oscillator.

### Shaper tables

A Shaper frame is a transfer curve: sample *i* of *n* is the output for the input −1 + 2*i*/(*n* − 1). The first
sample answers −1, the last +1 and the middle 0. A straight line from bottom left to top right leaves the sound as it
is; anything else distorts it. The table position morphs from one curve to the next.

The frame view shows guides for curves:

- **The clean line**: a dashed blue diagonal. Where the curve is above it, the sound is pushed up; below, pulled
  down.
- **The input axis** along the bottom (*in −1*, −0.5, 0, +0.5, +1) and the **input 0** line down the middle; output
  values down the left.
- **A readout** at the top right:
  - *in 0 → out …*: what silence becomes. Anything but 0 adds an offset (DC), shown in red.
  - *gain at 0*: how much quiet sounds are boosted (×1 is unchanged; a soft clip at high drive has a large gain).
  - *symmetric* (odd harmonics only, like a tube pushed evenly) or *asymmetric* (adds even harmonics too).
- The curve is drawn end to end, not as a looping cycle.

Start from a [shaper curve](#shaper-curves). With **Sweep**, a curve opens from the clean line (its first amount at
0) to a strong setting, so the table's first frame is clean and the position knob drives the effect, the way most
shaper tables are laid out. Draw, Steps and Curve all work on Shaper frames; Curve is good for hand-made transfer
curves.

## 5. Grid and Snap

The grid is shared by every tab.

- **Grid X**: columns across the cycle: 2, 3, 4, 6, 8, 12, 16, 24, 32, 48 or 64. It also sets the cells the
  Shape tool and Curve painting fill, and the number of steps a new Steps frame gets.
- **Grid Y**: rows: 2, 3, 4, 6, 8, 10, 12, 16, 20 or 24. Use 12 or 24 on an LFO table for semitone steps.
- **Snap**: when ticked, drawing, step levels, curve points and harmonic levels land on the grid.

All three are remembered between sessions.

## 6. Draw tab

Draw on the frame directly, sample by sample.

**Tools**

- **Freehand**: drag to draw. Fast movements are joined with straight lines, so nothing is skipped.
- **Line**: press, drag and let go: a straight line from the press to the pointer. Until you let go, the line
  follows the pointer and leaves the rest of the frame alone.
- **Shape Paint**: paints the shape chosen in the dropdown next to it (any of the [frame shapes](#frame-shapes)). Drag
  across grid cells to paint one cycle of the shape into each cell. Drag up or down from where you pressed to set
  its height (the press is its bottom, the pointer its top), or sideways to paint it at full height. Choosing a
  shape in the dropdown also switches to the Shape tool.

**Mode** (for Freehand and Line)

| Mode | What the stroke does |
|---|---|
| Replace | Sets the samples to the stroke. |
| Add | Adds the stroke's height: above the middle raises the frame, below lowers it. |
| Multiply | Scales the frame by the stroke's height: the top keeps it, the middle silences it, the bottom flips it. |
| Lift | Raises the frame only where the stroke is above it. |
| Lower | Lowers the frame only where the stroke is below it. |

**Brush** softens the edges of a stroke, from 1 sample (hard) up to 12.5 % of the cycle on each side.

Drawing on a frame that was Steps or a Curve turns it back into plain samples.

## 7. Steps tab

A frame can be a row of steps: a staircase with optional glides and shaped edges. This is ideal for LFO sequences
and chiptune waves.

**Making steps**

- Press on the frame: it becomes steps (as many as the **Steps** amount), each at the average of what was drawn
  there.
- **From Frame** does the same without drawing.

**Editing**

- Drag across the steps to set their levels. With Snap, levels land on Grid Y's rows.
- **Option-click** a step to turn its glide off or on.

**Amounts** (each drag is one Undo step)

- **Steps** (2–64): the number of steps. Reducing and then increasing the count during one drag loses nothing.
- **Glide** (0–100 %): how much of each step is spent sliding to the next level.
- **Curve** (−1 … +1): the shape of glides and edges, from fast-then-slow to slow-then-fast.
- **Edge** (0–64 samples): softens each jump over this many samples.

If the frame isn't steps yet, the amounts are used for the next frame you turn into steps.

**Commands**

- **Shift Left** and **Shift Right**: rotate the levels by one step.
- **Reverse**: reverses the order of the levels.
- **Invert**: turns the levels upside down.
- **Randomize**: random levels, on Grid Y's rows when Snap is on. Each click uses the next seed.

The steps are saved in the table's sidecar, so they reopen as steps rather than as plain samples.

## 8. Curve tab

A frame can be a curve: points joined by segments that can each be bent or held. It is the best way to make
smooth envelopes, ramps and custom LFO shapes.

**Making a curve**

- Press on the frame: it becomes a curve that follows what is drawn.
- **From Frame** does the same. A frame that is Steps converts exactly (every step and glide is kept); any other
  frame is fitted with as few points as follow it closely, keeping sharp jumps as holds.
- Choose a **preset** and **Fill Frame**, or paint presets into cells (below).

Switching a frame from Steps to Curve and back again restores the steps as they were.

**Edit Points mode**

| Action | Result |
|---|---|
| Double-click empty space | Adds a point. |
| Double-click a point | Removes it (the two end points stay). |
| Drag a point | Moves it, and every other selected point with it. With Snap, the grabbed point lands on the grid. Hold **Shift** for fine movement (Shift also ignores Snap). |
| Cmd-click a point | Adds it to, or removes it from, the selection. |
| Drag on empty space | Draws a box; the points inside are selected. Hold Cmd to add to the selection. |
| Drag a diamond (the handle in the middle of a segment) up or down | Bends that segment. Shift for fine control. |
| Option-click a diamond | Holds the segment: it stays at its first point's level, then jumps. Option-click again to make it a curve again. |
| Delete, or **Delete Points** | Removes the selected points. |

**Paint mode**

Click **Paint**, or choose a preset from the dropdown. Drag across grid cells to paint one copy of the preset into
each cell, on top of the existing curve. Height works as with the Shape tool: drag up or down from the press to set
it, or sideways for full height.

Presets: Ramp Up, Ramp Down, Exponential, S-Curve, Triangle, Sine, Square, Pulse.

**Other options**

- **Fill Frame**: replaces the frame with the chosen preset.
- **Loop (ends level)**: on, the last point stays level with the first, so the cycle has no jump where it wraps;
  off, the two ends move independently.
- **Straighten**: removes every bend and hold.

- **Import Curve…**: replaces the current frame with a Bitwig curve file (below).

Curves are saved in the sidecar and reopen as curves.

### Curves from Bitwig

Bitwig's own curves (`.bwcurve` files, from Scrawl, the Curves modulator, Segments, Transfer and Bitwig's library) can be
put into the open table as frames:

- in Bitwig's browser, right-click a curve and choose **Insert as Current WigTable Frame**;
- drag it onto the panel, from Bitwig's browser, Finder or Explorer;
- or click **Import Curve…** in the Curve tab.

The curve replaces the current frame. The frame stays a key frame if it was one, and Undo brings the old frame back. To keep
the current frame, insert a blank one first (**Frame… > Insert Blank**).

Several curves at once, selected in the browser (**Add to WigTable as Frames**) or dragged together, become new frames after
the current one instead, as one Undo step.

Every point and bend comes along,
and the frame is the shape Bitwig draws; you can then edit it like any other curve. A single curve also sets Grid X and
Grid Y to its own grid, when that grid is on and WigTable offers those divisions.

- Bitwig's 0 to 1 becomes the frame's bottom to top.
- An envelope longer than one cycle is scaled to fit the frame. A curve that ends early goes on as it does in Bitwig: a
  cycle back to its first point, the others at their last level.
- The name, creator, description, category, tags, grid, and an envelope's hold and loop marks are kept in the sidecar.
  A frame has nothing to hold or loop, so the marks don't change the sound.

## 9. Harmonics tab

Shows the selected frame's harmonics as bars, each bar's height the square root of the harmonic's level.

- Drag across the bars to set levels. Bars between drag points are set too, in a straight line, so none are skipped.
- Phases are kept: only the levels change.
- With Snap, levels land on Grid Y's rows.

On an LFO table, use this tab for smooth shapes only. Steps and sharp corners need hundreds of harmonics, so draw
them in Draw or Steps.

On a Filter table the view shows the response EB WaveFilter reads (each harmonic's level × *h*, in dB below the
loudest, harmonics 1 to 1023), with filter guides; see
[Filter tables](#filter-tables).

## 10. Shapes and modifiers

The **Shape** dropdown puts a shape on the frame. The **Modify** dropdown changes the frame. Choosing either opens a
blue band with:

- its **amounts** (drag them and watch the frame change live),
- a **scope**:
  - **Frame**: the selected frame only,
  - **All Frames**: every frame, or every frame in the selected [range](#selecting-frames), all with the same amounts,
  - **Sweep**: amounts move from a start value on the first frame to an end value (the second set of amounts,
    after "to") on the last frame (of the range, when there is one), so the table evolves,
- **From This Frame** (for All Frames and Sweep): every frame first becomes a copy of the selected frame. This
  turns one frame into a whole evolving table,
- **Done**: keeps the result,
- **Revert**: puts the table back as it was before the band opened.

Changes show as you go. Opening another shape or modifier, or making any other edit, keeps the current one.
Undo drops it.

The **Shape** dropdown offers what fits the table type: waves for Audio and LFO tables,
[filter responses](#filter-responses) for Filter tables, [shaper curves](#shaper-curves) for Shaper tables.

Every wave and curve has a **Mix** amount: at 100 % the frame is the shape, lower values blend from the frame to the
shape. On an audio table shapes are band-limited; on LFO and Shaper tables they are exact.

Choosing **Sweep** for a filter response or a shaper curve sets the end amounts to a useful sweep (a low-pass
closing, a clip growing from clean), ready to keep with Done or adjust.

### Frame shapes

*Waves*

| Shape | Amounts | Notes |
|---|---|---|
| Sine | | |
| Triangle | | |
| Saw Up | | |
| Saw Down | | |
| Square | | |
| Pulse | Width 1–99 % | Width is the high part of the cycle. |
| Trapezoid | Slope | 100 % is a triangle; towards 0 a square. |
| Half Sine | | The sine's first half, then silence. |

*More*

| Shape | Amounts | Notes |
|---|---|---|
| Hump | | One arch per cycle (a rectified sine). |
| Ramp | Curve −1 … +1 | A ramp from bottom to top; positive starts slowly, negative fast. |
| Parabola | | Low at the ends, high in the middle. |
| Stairs | Steps 2–32 | Equal steps from bottom to top. |
| Random Steps | Steps 2–64, Seed | Sample-and-hold at random levels. The same seed gives the same steps. |
| Noise | Seed | A random value per sample. |
| Odd Harmonics | Harmonics 1–64 | A square built from that many odd harmonics. |
| Soft | Harmonics 1–64 | Harmonics at 1/h²: rounder than a saw. |
| Organ | | Drawbars 8′, 4′ and 2⅔′. |

### Filter responses

For [Filter tables](#filter-tables). Each replaces the frame with a saw played through the response: what WaveFilter
reads as that response, and what an oscillator plays as a filtered saw. Cutoff and Centre are harmonics on an octave
scale, *h 1* to *h 1024*, shown with their pitch at WaveFilter's default Cutoff (*h 32 · 1.6 kHz*: *h*/20 × 1 kHz).

| Response | Amounts | Notes |
|---|---|---|
| Low Pass | Cutoff, Resonance, Slope 12–48 dB/oct | Butterworth: −3 dB at the cutoff. Resonance lifts a peak there (up to about +26 dB). Sweep: closes. |
| High Pass | Cutoff, Resonance, Slope | The mirror image. Sweep: rises. |
| Band Pass | Centre, Width 0.1–4 oct, Slope | 0 dB at the centre. Sweep: moves up. |
| Notch | Centre, Width, Depth | A cut at the centre; Depth below 100 % makes it shallower. Sweep: moves up. |
| Comb | Spacing 1–32, Offset, Sharpness, Depth | Peaks every *Spacing* harmonics (4: on 4, 8, 12 …, 200 Hz apart at Cutoff 1 kHz); Offset moves them by part of a spacing; Sharpness narrows them. Sweep: Offset through a full spacing, like a phaser. |
| Formant | Vowel A–E–I–O–U, Shift ±1 oct, Width, Cutoff 250 Hz–4 kHz | Five formants of a sung vowel; Vowel blends between neighbours. Cutoff is the WaveFilter Cutoff the vowels are placed for (harmonic *h* at *h*/20 × Cutoff). Sweep: A to U. |
| Tilt | Slope −12 … +12 dB/oct | A straight slope through harmonic 1; 0 is a plain saw (flat). |

### Shaper curves

For [Shaper tables](#shaper-tables). Each replaces the frame with a transfer curve; the first amount at 0 is the clean
line (except Sine Fold, which starts as a gentle sine curve, and Chebyshev, whose clean line is harmonic 1).

| Curve | Amounts | Notes |
|---|---|---|
| Linear | | The clean line: a start, or a reset. |
| Soft Clip | Drive | tanh saturation, scaled so full scale stays full scale. |
| Hard Clip | Drive | Flat tops; more drive clips lower. |
| Asym Saturate | Drive, Bias | Saturation around a moved centre: even harmonics, warm and lopsided. Input 0 still gives 0. |
| Fold | Folds | Triangle wavefolding: past full scale the curve reflects back. |
| Sine Fold | Folds | A sine curve that folds smoothly as Folds rises. |
| Wrap | Gain | Past full scale the curve comes back in from the other side. Harsh. |
| Quantize | Steps 2–256 | A staircase with 0 among its levels: bit reduction. |
| Rectify | Amount | 50 %: the negative half is silenced (half-wave); 100 %: it is flipped (full-wave, an octave up). |
| Dead Zone | Amount | Quiet inputs give silence (crossover distortion). |
| Curve | Curve −100 … +100 % | Above 0 lifts quiet parts (compressing), below 0 presses them down (expanding). |
| Chebyshev | Harmonic 1–16 | A full-scale sine comes out as exactly that harmonic. |

### Modifiers

At their default amounts, modifiers leave the frame unchanged. Two exceptions: **Band** (a band-pass is never
fully open) and **Phase Align** (it has no amount; it is the operation).

*Distort*

| Modifier | Amounts | What it does |
|---|---|---|
| Drive | Drive | Soft clipping (tanh); full scale stays full scale. |
| Hard Clip | Amount | Clips, then scales back up to full scale. |
| Fold | Gain (×1 to ×8) | Amplifies, then folds the wave back at the edges. |
| Crush | Bits (16 down to 1) | Reduces the number of levels. |
| Decimate | Amount | Sample-and-hold to fewer points per cycle. |
| Rectify | Amount | Half-wave (50 %) to full-wave (100 %). |

*Phase*

| Modifier | Amounts | What it does |
|---|---|---|
| Sync | Ratio ×1 to ×8 | Hard sync: the cycle restarts that many times. |
| Bend | Bend −1 … +1 | Pushes the content towards the end or the start. |
| Squeeze | Squeeze −1 … +1 | Pushes the content towards, or away from, the middle. |
| Push | Push | Plays the whole cycle in less time, then holds (pulse-width style). |
| Asym | Asym −1 … +1 | Phase distortion: first half faster, second slower, or the reverse. |
| Mirror | Amount | Blends towards a wave whose second half mirrors its first. |
| Shift | Shift 0–360° | Rotates the cycle. |

*Level*

| Modifier | Amounts | What it does |
|---|---|---|
| Gain | −24 … +24 dB | |
| Bias | −1 … +1 | Adds a DC offset (useful on LFO tables). |
| Window | Amount | Fades in and out at the ends of the cycle (100 % is a full Hann window). |
| Ring | Mix, Harmonic 1–32 | Ring modulation with a sine at that harmonic. |
| Slew | Amount | Limits how fast the wave can change. |
| Noise | Amount, Seed | Adds noise. |

*Spectrum*

| Modifier | Amounts | What it does |
|---|---|---|
| Low-pass | Cutoff | Removes harmonics above the cutoff (fully right is open). |
| High-pass | Cutoff | Removes harmonics below the cutoff (fully left is open). |
| Band | Centre, Width (octaves) | Keeps a band of harmonics. |
| Tilt | ±6 dB/octave | Brighter or darker, level kept. |
| Smooth Levels | Width 0–1 oct | Evens out the harmonic levels (in dB) over the width: spikes and holes become slopes, phases are kept. Made for hand-drawn filter frames. |
| Odd/Even | Balance | Towards odd harmonics only, or even only. |
| Stretch | Stretch −1 … +1 | Moves harmonics apart or together (inharmonic, metallic). |
| Phase Align | | Rotates the cycle so it starts like a rising sine. Helps frames morph smoothly. |
| Scramble | Amount, Seed | Randomizes harmonic phases, levels kept. |

## 11. Frames

### Selecting frames

In the Frame Timeline (or the 3D view):

- Click a frame to select it.
- Drag a frame along the strip to move it: a white bar shows where it lands. Drag from inside a range to move the whole
  range. To cancel, let go well above or below the strip.
- To scrub through the frames, drag in the 3D view or hold ← / →.
- **Shift-click** to select a range from the current frame; **Shift-drag** to sweep one out.

The frame label shows *Frame n of N*, or *Frames a–b of N* for a range (and *(key)* on a key frame). Frame commands,
the **All Frames** and **Sweep** scopes of shapes and modifiers, and processing act on the range when
there is one.

### The 3D view

To the right of the frame view, the whole table is drawn in 3D: the first frame at the front (bottom left), the last
at the back (top right). The selected frame is orange, a range is lighter, key frames are blue. It updates as you
draw, so you can see how a change sits in the table.

- Click a frame line to select it; drag to move through the frames.
- Shift-click or Shift-drag selects a range.
- Untick **3D** in the Grid & Snap card to hide it and give the frame view the whole width (remembered).

Tables with many frames show every few frames (always including the selected frame, the range's ends and the key
frames).

### Frame commands

In the **Frame…** dropdown, or by key:

| Command | Key | What it does |
|---|---|---|
| Duplicate | Cmd+D | Duplicates the frame or range after itself. |
| Delete | Delete | Deletes the frame or range. A table keeps at least one frame. |
| Move Left / Move Right | Cmd+← / Cmd+→ | Moves the frame or range one place. |
| Insert Blank | | Inserts a silent frame after the selection. |
| Insert Between | | Inserts a blend of the selected frame and the next one. |
| Copy | Cmd+C | Copies the frame or range (Steps and Curve frames stay editable). |
| Paste | Cmd+V | Inserts the copied frames after the selected frame. Works across tables. |

### Frame count, size and level

- **Frames** (1–256): set the number of frames, applied when you let go. Without **Stretch**, frames are added at the
  end as copies of the last frame, or cut from the end. With **Stretch**, the table's evolution is spread over the new
  count. Key frames move with it.
- **Size** (in the header): 256, 512, 1024 or 2048 samples per frame. Audio and Filter tables resample by harmonics, LFO tables in time, Shaper tables along the curve.
- **Normalize** (in Processing): scales the whole table so its peak sits at 0.98 (Audio, Filter), at full scale (Shaper), or so it fills 0 … 1 (LFO).
- **Remove DC** (in Processing): removes each frame's average offset, so it centres on zero.

## 12. Key frames and morphing

Build a table from a few hand-made frames:

1. Select a frame and click **Key Frame** to mark it (click again to unmark).
2. Mark two or more key frames.
3. Choose a **Morph mode**:
   - **Spectral**: each harmonic's level moves from one key frame to the next. Smooth, timbral morphs; best for audio.
   - **Crossfade**: samples blend directly. Use it for LFO tables and for shapes that should keep sharp edges.
4. Click **Morph Between Keys**.

Frames between neighbouring key frames are filled with the blend. Frames before the first key copy it; frames after
the last copy it. With only one key frame, Morph copies it to every frame. Key frames themselves never change.
Key frames and the morph mode are saved in the sidecar.

## 13. Processing

Choose from the **Process…** dropdown in the toolbar. Reverse, Invert and Smooth work on the selected frame (or
range), or on every frame with **All Frames** ticked; Normalize and Remove DC always work on the whole table.

- **Reverse**: plays the cycle backwards.
- **Invert**: flips it upside down.
- **Smooth (Width)**: a gentle low-pass; **Width** (1–64 harmonics, default 16) sets how much detail stays. Width is
  remembered.

## 14. Saving and applying

**Name.** Type a name in the **Name** field. Characters that aren't safe in file names on every system are
replaced, names are limited to 100 characters, and names reserved by Windows (such as `CON` or `NUL`) get a `_`
added.

- **Save** writes `<name>.wt` to `Wavetables/WigTable/` in your user library. If the file exists and wasn't the one you
  opened, you're asked: **Overwrite**, **Choose Another Name** or **Cancel**. A table that has no name yet asks for one.
- **Save As…** asks for a name, with a free one filled in (`<name> 2`, or the curve's name for a new table with a
  Bitwig curve in it). Beside it you see whether that makes a new file or replaces one. **Save** (or Return) saves,
  **Save and Apply** also loads it into the device. Replacing a file is always asked about.
- Typing another name in the **Name** field also makes the next Save write a new file; the old one stays.
- **APPLY TO DEVICE** saves (if needed) and loads the table into the target device. If nothing changed since the
  last save, Apply loads the file as it is. Bitwig's own tables load as they are. A table without a name gets a free
  one (`Untitled`, `Untitled 2`, …), so you can listen first and name it later.
- After a Save without Apply, the status line says so when the device still plays the version you last applied.

**Why Apply makes copies.** Bitwig keeps a wavetable in memory by its file name, so loading a changed file under the
same name would change the display but not the sound. So every Apply loads a numbered copy,
`Wavetables/WigTable/Applied/<name> #n.wt`. Applying a table that hasn't changed uses its copy
again. WigTable never deletes copies, because your projects play them. When you later open one of these copies (from the device or the browser), WigTable edits
the original instead, and Save writes the original. If the original has changed since that copy was made, WigTable says
so: Apply loads the copy you see, and Save asks before it replaces the newer original.

**Undoing an Apply.** Apply is a normal device change in Bitwig: **Cmd+Z** in Bitwig (not in the editor) puts the
previous table back.

**Too loud for 16-bit.** If a table peaks above 2.0 and would be saved as 16-bit, you're asked first:
**Normalize and Save**, **Save as 32-bit Float** or **Cancel**.

**Sample format.** **Save samples as** in Settings: **As opened** (the format the table came in; new tables save as
16-bit), **16-bit** or **32-bit float**. LFO and Shaper tables are always saved as 32-bit float.

## 15. Files and folders

| What | Where |
|---|---|
| Your tables | `<user library>/Wavetables/WigTable/<name>.wt` |
| Sidecars | Next to each table: `<name>.wt.json` |
| Applied copies | `<user library>/Wavetables/WigTable/Applied/` |
| Bitwig's factory tables | Read in place; never changed. Saving one makes a copy in your folder. |

Bitwig's browser lists `Wavetables/WigTable/` with your other user wavetables, so saved tables show up for every
wavetable device.

**The sidecar** (`.wt.json`) holds what the `.wt` format can't: the table type (audio or LFO), key frames, morph
mode, and the Steps and Curve frames, so they reopen editable. Keep it next to its table when you move or share
files. Without it, a table opens fine, as plain samples. Bitwig ignores sidecars.

### WAV import

Right-click a `.wav` file in Bitwig's browser and choose **Open in WigTable**, or drag it onto the panel from the
browser, Finder or Explorer.

- Formats: PCM 8, 16, 24 or 32-bit and float 32 or 64-bit, any channel count (mixed to mono).
- Frame size: read from the file when it says (tables made by Serum, Vital and others do), otherwise the size Bitwig finds
  for it. When neither knows, the setting **WAV frame size when the file has none** is used. A `.wav` opened from a
  device with **Edit Wavetable…** is cut as the device plays it.
- A file shorter than one frame is taken as a single cycle.
- Frames past 256 are dropped, and the status line says so.
- Files that don't state their length (some programs write these while recording) can be imported here, but Bitwig can't load
  them on a device itself. Import the file, then use **APPLY TO DEVICE**.

The import is a new table; Save or Apply writes it as a `.wt`.

### FLAC wavetables

With WigTable on, FLAC works wherever Bitwig takes a wavetable file, not only in the editor:

- **On a device**: drop a `.flac` table on any device that takes wavetables (Polymer, the Grid's Wavetable module,
  Wavetable LFO, EB WaveFilter, EB TableShaper). It plays at full precision (32-bit float).
- **Bitwig's Import Wavetables…** converts folders of FLACs to `.wt` files, also in 32-bit float. Do this to have them in
  the browser's Wavetables category, which only lists `.wt` files.
- **In the editor**: open, drop or edit it as you would a `.wav`. Save and Apply write a `.wt`; the `.flac` stays as it is.

For a device, a FLAC must be mono, a whole number of frames long, and at most 256 frames. Frames are 2048 samples unless the
file says otherwise (made from a WAV with `flac --keep-foreign-metadata`) or it is in a folder named for its size, such as
`Wavetables 1024`. Other FLACs stay ordinary samples. The editor also takes stereo FLACs, mixed to mono.

**A project that plays a `.flac` table needs WigTable** to load it again. To share a project, or to be safe without the mod,
open the table in WigTable and click **APPLY TO DEVICE**: the device then holds a `.wt`.

## 16. Settings

In Bitwig's **Settings → Behaviour**, under **WigTable**:

| Setting | Options | Default |
|---|---|---|
| Save samples as | As opened, 16-bit, 32-bit float | As opened |
| New table frame size | 256, 512, 1024, 2048 | 2048 |
| New table frames | 1–256 | 16 |
| New tables start as | Sine to saw, Sine, Saw, Square, Triangle | Sine to saw |
| WAV frame size when the file has none | 256, 512, 1024, 2048 | 2048 |
| New tables are for | Audio, LFO, Filter, Shaper | Audio |

The panel also remembers Grid X, Grid Y, Snap, 3D and the Smooth width.

## 17. Keyboard and mouse reference

Keys work when the editor has focus: click the frame view first.

| Keys (macOS) | Keys (Windows, Linux) | Action |
|---|---|---|
| Cmd+Z | Ctrl+Z | Undo |
| Shift+Cmd+Z, Cmd+Y | Shift+Ctrl+Z, Ctrl+Y | Redo |
| ← / → | ← / → | Previous / next frame |
| Shift+← / → | Shift+← / → | Extend the frame range |
| Cmd+← / → | Ctrl+← / → | Move the frame or range |
| Cmd+C | Ctrl+C | Copy frames |
| Cmd+V | Ctrl+V | Paste frames |
| Cmd+D | Ctrl+D | Duplicate frames |
| Delete or Backspace | Delete or Backspace | Delete the frame or range (in the Curve tab: the selected points) |
| 1, 2, 3, 4 | 1, 2, 3, 4 | Draw, Steps, Curve, Harmonics tab |

On macOS, Ctrl-click is a right-click, so WigTable uses Cmd for its shortcuts and Cmd-click for selecting.
Keys pressed with Option (Alt) held are left to Bitwig.

| Mouse (macOS) | Mouse (Windows, Linux) | Where | Action |
|---|---|---|---|
| Option-click | Alt-click | Steps | Toggle a step's glide |
| Double-click | Double-click | Curve | Add / remove a point |
| Cmd-click | Ctrl-click | Curve | Add a point to the selection |
| Drag on empty space | same | Curve | Box-select points (Cmd/Ctrl: add) |
| Option-click a diamond | Alt-click a diamond | Curve | Hold / unhold a segment |
| Shift-drag | Shift-drag | Curve | Fine movement |
| Drag a frame | same | Frame strip | Move the frame or range |
| Shift-click / drag | Shift-click / drag | Frame strip, 3D view | Select a range |

**Your own shortcuts.** In Bitwig's Settings > Shortcuts, under *WigTable*, you can assign keys to **Move Frame Left**,
**Move Frame Right**, **Insert Blank Frame**, **Insert Frame Between**, **Duplicate Frame** and
**Import Curve as Current Frame**. They work while the editor has focus; elsewhere the key does what it does in Bitwig.
The keys in the table above are fixed and come first.

## 18. Limits

| | |
|---|---|
| Frames per table | 1–256 |
| Samples per frame | 256, 512, 1024, 2048 |
| Steps per frame | 2–64 |
| Curve points per frame | 4096 |
| Undo history | 64 steps |
| Applied copies kept per table | All of them |
| Name length | 100 characters |

## 19. Troubleshooting

**"Edit Wavetable…" isn't in the menu.** Right-click the device that holds the wavetable: Polymer's oscillator
section or header, the Grid's Wavetable module, or the Wavetable LFO. Check the mod and its frameworks are enabled
in the Patchbay Launcher.

**The panel doesn't appear.** Click the WigTable button in the bottom bar. If the window has no room, a notification
says where it is.

**Apply changed the picture but not the sound.** This shouldn't happen, because every Apply loads a fresh copy. If
it does, check the status line for an error, and the Patchbay log.

**The status line says the device was removed.** Undo the removal in Bitwig to restore the link, or right-click
another wavetable device and choose Edit Wavetable (choose Keep Editing to keep your table).

**A project can't find its wavetable.** Projects point at the applied copy they were saved with. WigTable 0.6.0 and
earlier kept only the newest 8 copies of each table; copies deleted by hand are missing too. Re-apply the table from
WigTable and save the project.

**Keyboard shortcuts do nothing.** Click the frame view so the editor has focus. Shortcuts with Option (Alt) held
are left to Bitwig.

**A table sounds harsh in the LFO, or soft-edged.** Check the table type: LFO tables keep exact corners; audio
tables are band-limited.

**Something went wrong.** The status line says so, and the details are in the Patchbay log (the Patchbay
Launcher shows where it is).
