# Devices: WigTable

Version 0.4.0-dev.1. New: open `.wt` and `.wav` files from the browser's folder view, and by dragging them onto the
panel from the browser, Finder or Explorer. 0.3.0 redesigned the panel in cards; 0.2.0 added the 3D view. Tested
live on macOS with Bitwig 6.1.10 (this version) and on Windows with Bitwig 6.1.7 (0.3.0).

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
- Open files from the browser (search results or folders) or by dropping them on the panel.
- Steps, curves, key frames and the table type are kept in a `.wt.json` sidecar, so they reopen editable.
