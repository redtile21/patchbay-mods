# Devices: WigTable

Version 0.5.1. Filter tables now match how EB WaveFilter 0.9.0 reads them: the Filter view shows and edits each
harmonic's level × *h* (a saw is flat) over harmonics 1 to 1023, labelled with their pitch at WaveFilter's Cutoff,
and the filter responses write a saw through the filter. The panel fits a laptop with the browser open and opens at
a usable height.

0.5.0: **Filter** and **Shaper** tables, beside Audio and LFO: filter responses for EB WaveFilter
(Low Pass, High Pass, Band Pass, Notch, Comb, Formant, Tilt) and transfer curves for wavetable shapers (Soft Clip,
Hard Clip, Fold, Quantize and eight more), each with guides drawn on the editor; a **Smooth Levels** modifier; and a
layout that fits a laptop screen. 0.4.0 added opening files from the browser's folder view and by drag and drop.
Tested live on macOS with Bitwig 6.1.10 (0.5.1, 0.5.0, 0.4.0) and on Windows with Bitwig 6.1.7 (0.3.0).

Edit Bitwig's own wavetables inside Bitwig. Right-click a **Wavetable** oscillator (Polymer), a Grid **Wavetable**
module or a **Wavetable LFO** and choose **Edit Wavetable…** or **New Wavetable…**. The editor opens as a docked
panel. **Apply** saves a native `.wt` file to your user library (`Wavetables/WigTable/`) and loads it into the
device.

Factory wavetables are never changed: editing one saves a copy.

Requires the Patchbay frameworks Actions and Menus, Panels, Settings and Notifications (Patchbay Launcher installs them).

**[The manual](MANUAL.md)** covers every tab, option, key and setting, on Windows, macOS and Linux.

Highlights:

- A 3D view of the whole table that updates as you draw.
- Four ways to edit a frame: **Draw** (freehand, line, shape painting; replace, add, multiply, lift, lower),
  **Steps** (levels, glide, curve, edge), **Curve** (points, bends, holds, paintable presets) and **Harmonics**.
- 17 frame shapes and 28 modifiers, on one frame, every frame, or swept across the table.
- Key frames with spectral or crossfade morphing; frame ranges, copy and paste, reorder, stretch, resize.
- Four table types: Audio (band-limited), LFO (exact, 0..1, for the Wavetable LFO), Filter (the response EB WaveFilter
  reads, in dB over harmonics 1 to 1023) and Shaper (transfer curves, with the clean line, the input axis and a
  readout of offset, gain and symmetry).
- 7 filter responses and 12 shaper curves to start from; Sweep turns one into a whole morphing table.
- WAV import (Serum and Vital frame sizes are read from the file).
- Open files from the browser (search results or folders) or by dropping them on the panel.
- Steps, curves, key frames and the table type are kept in a `.wt.json` sidecar, so they reopen editable.
