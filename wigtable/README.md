# Devices: WigTable

Version 0.3.0. New: a redesigned panel in cards (header with the link and frame size, toolbar of edit mode,
tools, waveform generator and grid, a frame timeline, and a dock for morphing, processing and saving), with a large
Apply to Device button; 0.2.0 added the 3D view. Tested live on Windows with Bitwig 6.1.7; macOS not yet tested.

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
- 17 frame shapes and 27 modifiers, on one frame, every frame, or swept across the table.
- Key frames with spectral or crossfade morphing; frame ranges, copy and paste, reorder, stretch, resize.
- Audio tables (band-limited) and LFO tables (exact, 0..1) for the Wavetable LFO.
- WAV import (Serum and Vital frame sizes are read from the file).
- Steps, curves, key frames and the table type are kept in a `.wt.json` sidecar, so they reopen editable.
