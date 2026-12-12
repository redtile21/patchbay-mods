# Patchbay mods for Bitwig Studio

Mods for [Patchbay](https://github.com/shaboogen-dev/Patchbay) (BML). The sources are compiled on macOS against Bitwig Studio 6.1.10 (6.1.7 for the releases before December 2026) and ship with Windows 6.1.4 names (`retarget-mod.py`, run by each build.sh), so Patchbay can load them on macOS and Windows. Each mod's README says which Bitwig it was tested on.

| Mod | What it does | ZIP |
|---|---|---|
| [save-new-version](save-new-version) | A **Save New Version** action that saves the project as the next `.bwproject` file (`name-2`, `name-3` ... or `name-ddMMyyHHmm`) and continues under it. | `save-new-version/releases/` |
| [eb-strip-console](eb-strip-console) | **EB Strip Console**, the companion mod of **EB BlackStrip**: a channel strip of native (Nitro) devices (six swappable slots, nine processing units, character, loudness and gain match, a visualizer). The devices, presets and design notes are in [channel-strip](channel-strip); the devices are also at [Patchbay-devices](https://github.com/redtile21/Patchbay-devices). | `channel-strip/releases/` |
| [default-tracks](default-tracks) | **Save as Default Track** in the track right-click menu saves a whole track (devices, plug-in states, mixer settings, color) as the default for its type. **New Default Instrument / Audio / Hybrid Track** add a copy after the selected track (inside its group, inheriting its color), or load your Chain preset when nothing is saved. **Bounce to Default Audio Track** in the clip right-click menus gives the bounce the saved track's devices. | `default-tracks/releases/` |
| [arrangements](arrangements) | **Arranger: Arrangements**, FL Studio-style arrangements: one set of tracks, several arrangements of the timeline, each with its own clips, automation, tempo, time signature and cue markers. An Arrangements block at the top of Project Panel > Sections, shortcuts for switching, a backup and a trash next to the project, and Export Arrangements as Projects. | `arrangements/releases/` |
| [clip-panel](clip-panel) | **Browser: Clip Panel**, a Project Clips source in the Side Browser: every Note, Audio and Automation clip in the project in one list, identical copies merged with a count, filter and search, a preview of the selected clip, and drag to the timeline. With Arrangements, it lists the clips of every arrangement, so you can drag them into another one. | `clip-panel/releases/` |
| [wigtable](wigtable) | **Devices: WigTable**, a wavetable editor inside Bitwig for Polymer's Wavetable oscillator, the Grid's Wavetable module and the Wavetable LFO: draw, step and curve frames, paint shapes, edit harmonics, 17 shapes and 27 modifiers (on one frame, every frame or swept), key-frame morphing, a 3D table view, WAV import, opening files from the browser or by drag and drop, then Apply to save a native `.wt` and load it into the device. Tested on macOS and Windows; see its [manual](wigtable/MANUAL.md). | `wigtable/releases/` |

To install a mod, add `redtile21/patchbay-mods` as a source in Patchbay Launcher (Sources → Mods), or download its zip from [Releases](https://github.com/redtile21/patchbay-mods/releases) and add it in Patchbay under Mods > Add Mod... (do not unpack it). Each mod has its own README. The devices (EB BlackStrip, its units, EB Enhance, EB Visualizer) are published from [Patchbay-devices](https://github.com/redtile21/Patchbay-devices).

Building something similar? [docs/building-bitwig-devices-and-mods.md](docs/building-bitwig-devices-and-mods.md)
collects what we learned making native Bitwig devices and Patchbay mods with an LLM agent: format traps, Nitro limits,
hook mechanics and a working routine. Point your agent at it. How we release is in
[docs/RELEASING.md](docs/RELEASING.md).
