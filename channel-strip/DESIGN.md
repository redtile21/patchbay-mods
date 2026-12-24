# Channel Strip: design

Status (2026-12-19): **working in Bitwig 6.1.10 on macOS.** Ten unit devices, the strip container with its face and
macro knobs, and the companion mod (unit swapping, expanded view, knob sync). Product: **Elodea Blackstar Channel
Strip**, by Elodea Blackstar, loaded through Patchbay. The units are being reworked one by one to 1.0; each unit's
`spec.py`, `ref.py` (model and constants) and `test_dsp.py` are the source of truth for its controls and sound.

## 1. What it is

- **6 slots** in series. Each slot holds one **unit**: Gain, EQ, Compressor, Saturation, Limiter, Gate, De-esser,
  Transient, Clipper or Visualizer, or nothing (Bypass).
  Any unit in any slot, repeats allowed.
- The **strip face** (the device in the chain) shows, per slot: a unit dropdown, a signal-flow box, and three **macro
  knobs** for the unit's three most useful parameters, with their live values drawn under them. Left and right are an
  **input meter** and an **output meter** (peak bars, peak-hold number, short-term LUFS on the output), then an **Out**
  gain knob and a **View** button.
- The **expanded view** (View button) is a window showing the real panel of every loaded unit, one row per slot with a
  "Slot N" header. It follows the dropdowns, remembers its place and size, and closes if the strip is deleted.
- **Native parameter names:** each unit is a real device, so automation and modulation show `EB Compressor > Threshold`.
- **Units do not remember settings** when swapped out; a new unit starts at its defaults.
- Non-goals: sidechain input, mid/side per unit, emulating particular hardware.

## 2. Architecture

### 2.1 Why a container plus units

Putting every unit's named parameters into every slot of one device would mean about 270 parameters (about ten Nitro
cores, each limited to 30 inports) and automation that stays in the slot when a unit moves. Instead:

```
EB BlackStrip (container .bwdevice)
  In ▶ meter ▶ [slot 1 chain] ▶ tap ▶ [slot 2 chain] ▶ tap ▶ … ▶ [slot 6] ▶ tap ▶ Out gain ▶ meter ▶ Out
                  │
                  └─ one unit device, e.g. "EB Compressor" (inserted by the companion mod)
```

- Six `nested_device_chain_slot`s in series (identifiers `SLOTn_CHAIN`), each preceded by a delay-compensation
  placeholder so the strip reports latency correctly.
- The chain slot structure was learned from polarity's Multiband FX-4: a `nested_device_chain_slot` (class 587) takes
  audio from a `processing_delay_placeholder_component` (1437) and the note proxy; its audio output feeds the next one.
- A **tap** (Nitro, `tap.nitro`) after each slot passes audio through and reports input level, output level, gain
  reduction and the unit kind, plus the three macro knob values, to that slot's drawing.
- A **scaler** (Nitro, `modsrc.nitro`) per slot sends each macro knob minus its hidden anchor (`SLOTn_A1..3`, not
  automatable) to the slot's three modulation sources (`SLOTn_M1..3`, Bitwig's `modulation_source_atom`). The mod
  maps each source onto the unit parameter the knob drives (amount = the parameter's span, in its own units) and keeps
  each anchor equal to its knob, so the signal is zero unless the knob is automated or modulated (0.9.2).
- The dropdown `SLOTn_TYPE` (`KINDS` in `strip_document.py`) chooses the unit. The strip itself
  cannot insert devices; the **companion mod** does (§2.3).
- The container device keeps UUID `4f1e9a37…`/`5d0c6a52…` (see `STRIP_UUIDS` in the mod). The old
  first-plan strip UUID is also recognised.

### 2.2 Devices

All device sources are in `devices/` (§4 builds them). Built files go to `built/Bitwig-6.1.10/`.

| Folder | Device | Notes |
|---|---|---|
| `devices/eb-strip/` | EB BlackStrip (container) | flat charcoal "TDR" look with a shader backdrop (`backdrop.sksl`) and framed sections; meters, character, gain match |
| `devices/eb-unit/` | (shared) | the unit document builder (`unit_document2.py`), frame and segment shaders every unit uses |
| `devices/eb-gain/` | EB Gain | gain, pan, width, polarity, mono |
| `devices/eb-eq/` | EB EQ | native spectrum (output boosted +34 dB by the `tap` outport so it fills the display), band lines and points, shader response curve |
| `devices/eb-compressor/` | EB Compressor | VCA, Opto, FET, Vari-Mu; transfer-curve shader, meters |
| `devices/eb-saturation/` | EB Saturation | nine types, 2x oversampling |
| `devices/eb-limiter/` | EB Limiter | lookahead limiter, true peak |
| `devices/eb-gate/`, `eb-deesser/`, `eb-transient/`, `eb-clipper/` | EB Gate, De-esser, Transient, Clipper | scaffolded by `common/new_units.py` |
| `devices/eb-visualizer/` | EB Visualizer | six displays, four at a time: spectrum, spectrogram, waveform, level, goniometer, stereo bands |
| `devices/common/` | (shared) | glyphs, metal knobs, help IDs, half-band filter and unit scaffold generators |

Shared look: `PALETTE.md` (units, strip face and meters use one palette).

### 2.3 Companion mod (`../eb-strip-console/`, id `eb-strip-console`)

Java mod built against Bitwig's obfuscated classes (compile jar in `eb-strip-console/build-cache`). Pieces:

| File | Job |
|---|---|
| `Strip.java` | finds a strip's atoms by identifier, watches its dropdowns, swaps units, links knobs, opens the view |
| `StripHooks.java` | hooks on Bitwig setters: dropdown `lpr.MgQ(I)V`, view button `cbF.ymo(Z)V`, knob `kh` setters (`ZRB`, `wLf`, `GwM(D)`, `d_`, `e_`, `mEL`) |
| `StripView.java`, `StripViews.java` | the expanded view window (a `dvv` dialog with one `UTA` chain widget per loaded slot) |
| `StripActions.java` | actions for probing, manual insert/clear and opening the view (development aids) |
| `TrackSelection.java` | resolves the selected track for those actions |

How it works:
- **Auto-arm:** a strip in a project, preset or copy is linked shortly after it loads (`armLater`; its dropdowns get their
  values before the strip has a track, so the mod looks again until it is found). A strip's dropdown, arrows, A/B or
  window button link it too. The mod follows Bitwig's own references upward from that atom to the strip, track and
  project. Linking writes nothing when the knobs, anchors and mappings already agree with the units.
- **Swap:** when `SLOTn_TYPE` changes, the mod removes the slot's device and inserts the registered "EB <Unit>"
  (`chain.Gef(utt.byf(uuid), …)`) inside one undo step.
- **Macro knobs:** strip parameters `SLOTn_K1..3` (0 to 100) are linked to the loaded unit's parameters; moving either
  moves the other. Mapping per unit: Gain (Gain, Pan, Width), EQ (Low Pass, High Pass, Enhance = low and high shelf
  gains together, 0 to +6 dB), Compressor (Threshold, Ratio, Makeup), Saturation (Drive, Tone, Mix), Limiter (Input
  Gain, Ceiling, Release). After a swap the knobs take the unit's defaults.
- **Automation (0.9.2):** the units are the masters of their values and the knobs mirror them through the document
  (stored values only: during playback Bitwig also moves a knob's GUI and modulated values, which must not be copied).
  A strip knob's automation reaches its unit in the engine through the scaler and modulation mapping above, so the
  unit's own knob stays free and can carry its own automation.
- **View button:** a boolean parameter that springs back; pressing it opens the view, pressing it again closes it.
- **Safety:** while the view is open a 100 ms watchdog closes it if the strip leaves its parent chain, because a view of
  deleted chains crashes Bitwig. A hook on the project's dispose (`aCG.iy_()`, on entry) closes the views of a closing
  project while its document still exists; disposing them afterwards crashed Bitwig (0.9.2).
- Bitwig loads mods only at startup.

### 2.4 Strip face (`devices/blackstrip/`)

Panel is 53 grid units high (the standard device height). Per slot column (19 wide): dropdown, signal-flow box
(`flow.sksl`), three macro knobs (9 x 9, no title). One drawing atom per slot feeds two panel items: the wide box and a
tall item under it carrying the knob names and live values (the shader picks the mode from the aspect ratio). The
meters (`meter.nitro`, `meter.sksl`) are tall drawings with peak bars, peak-hold dB number (5 s hold) and, on the
output, the loudness readouts (§2.5).

### 2.5 The strip's own processing

`character.nitro`, `meter.nitro` and `learn.nitro` are written by `gen.py` from the `.tmpl` files with `ref.py`'s
constants. After a change run `gen.py`, then `test_dsp.py` (must end in `TESTS_OK`).

- **Character:** one stage after the slots and, with Input on, one before them. Changes crossfade (5 ms). The stage sleeps
  while Clean, at 0 % or off, and restarts with clean filters that run 64 samples before they are heard. With 2x on, each
  active stage delays by 3 samples, which `latency.nitro` reports.
- **Loudness:** 25 ms blocks; momentary is the last 16 (400 ms), short-term the last 120 (3 s), integrated is gated per
  BS.1770. True peak: 4x, 12-tap interpolator. The input meter is the same source built without the loudness work.
- **Learn** (the L button, like Compressor+'s Learn Make-up Gain): `learn.nitro` averages the K-weighted power in and out
  over 50 blocks of 100 ms in which both sides are above about -60 LUFS, then writes the difference to `OUTPUT_GAIN` once.
  `OUTPUT_GAIN` is a `settable_decimal_value_atom` (2037) fed by an *event* output, so loading a project can't overwrite
  it, and `learn.nitro` never reads it (the graph would loop). The button is a trigger (`LEARN`) counted by `press.nitro`;
  the meter's drawing covers it and paints the L. A second press or an A/B flip cancels.

## 3. Units and parameters

Parameter identifiers are fixed. The table is an overview; each unit's `spec.py` has the full, current list:

| Unit | Parameters (range) |
|---|---|
| Gain | Gain ±24 dB, Pan ±100, Width 0 to 200 %, Polarity, Mono |
| EQ | High-Pass and Low-Pass (log position 0 to 100; HP 0 = off, LP 100 = off), four bands (gain ±15 dB, freq, Q), Low/High shape (shelf/bell), HP/LP slope |
| Compressor | Threshold -60 to 0, Ratio 1 to 20, Attack 0.1 to 100 ms, Release 10 to 2000 ms, Makeup 0 to 24, Knee 0 to 24, Mix, Sidechain HPF, Stereo Link, Detector |
| Saturation | Drive 0 to 36 dB, Bias, Tone ±6 dB, Mix, Output -24 to +6, Type, Auto Gain, Oversampling |
| Limiter | Input Gain 0 to 24, Ceiling -12 to 0, Release 1 to 1000 ms, Lookahead 0 to 5 ms, Stereo Link |
| Strip | Output Gain ±24 dB, Expanded View, `SLOTn_TYPE`, `SLOTn_K1..3` (0 to 100) |

DSP is written from scratch from textbook designs (RBJ biquads, feed-forward log-domain compressor, tanh and polynomial
saturation, lookahead peak limiter, constant-power pan). We do not use decrypted Bitwig DSP.

## 4. Building (macOS)

The sources live in `devices/`. The build tools are in a checkout of polarity's blueprint
(`~/Developer/bitwig-blueprint-work/bitwig-devices-blueprint`, or `$BLUEPRINT`), and each device's `build.py` finds
them relative to its own folder, so the builds run there. `build-devices.sh` does it all:

```
sh channel-strip/build-devices.sh              # all 11 devices
sh channel-strip/build-devices.sh eq strip     # just these
```

It copies `devices/eb-*` and `devices/common/*` into the checkout, builds, and writes the `.bwdevice` files to
`built/Bitwig-6.1.10/` (committed). Edit sources here, never in the checkout: if the checkout's copy differs, the script
stops and lists the files (`--pull` takes the checkout's version into the project, `--push` overwrites the checkout).
For testing in Bitwig, add `built/Bitwig-6.1.10` in Patchbay's Device Folders. `eb-strip-console/release.sh` takes the
devices from there too.

Mod: `eb-strip-console/build.sh` (needs JDK 25 and the Patchbay folder), then copy `out/eb-strip-console` to
`~/Desktop/Bitwig Patchbay/mods/` and restart Bitwig. Check for `BUILD_OK`.

## 5. Lessons that bite

- Saved projects embed copies of devices: after a device change, delete the strip and insert it again. Bump the device
  `revision` string in `strip_document.py` on every change.
- Nitro and SkSL are only compiled when Bitwig loads the device; the offline `validate` checks syntax only. Nitro
  **inport order matters**: audio inports first, value inports last, or the atom fails with "Recursion in semantic
  analysis" and audio stops.
- Each Nitro core has at most 30 audio inports and 3 audio outports; displays read `f32<4>` vectors (two per drawing).
- Native knobs show 0 to 100 on the strip (static titles and tooltips), so real values are drawn by shader.
- Mod internals (obfuscated 6.1.7 names): indexed atom `lpr`, boolean atom `cbF`, continuous atom `xdh` (read `GwM()`,
  write `d_(D)`), chain `k3K`, device `utt`. A different Bitwig version needs these re-found (name map in the Patchbay
  `maps` folder). More detail in the project's memory notes.

## 6. Open items

- Docking the expanded view in Bitwig's detail panel (needs an anchor in a device header; not a priority).
