# Channel Strip: design

Status (2026-12-29): **released (1.0), working in Bitwig 6.1.10 on macOS.** Nine units and EB Visualizer, the strip
container **EB BlackStrip**, and the companion mod **EB Strip Console**, loaded through Patchbay. Each unit's `spec.py`,
`ref.py` (model and constants) and `test_dsp.py` are the source of truth for its controls and sound.

## 1. What it is

- **6 slots** in series. Each slot holds one **unit**: Gain, EQ, Compressor, Saturation, Limiter, Gate, De-esser,
  Transient, Clipper or Visualizer, or nothing (Bypass).
  Any unit in any slot, repeats allowed.
- The **strip face** (the device in the chain) shows, per slot: a unit dropdown, a signal-flow box, and three **macro
  knobs** for the unit's three most useful parameters, with their live values drawn under them. Left and right are an
  **input meter** (peaks) and an **output meter** (peak bars, peak-hold number, short-term and integrated LUFS, true peak,
  correlation), then the **Out** gain knob and the **L** (Learn) button. The column on the far left has Character, its
  Amount, and the Input, A/B and 2x switches.
- The **expanded view** (the window icon in the device header) is a window showing the real panel of every loaded unit, one row per
  slot with a "Slot N" header. It follows the dropdowns, remembers its place and size, and closes if the strip is deleted.
- **Native parameter names:** each unit is a real device, so automation and modulation show `EB Compressor > Threshold`.
- **Each slot remembers its last settings per unit**, and **A/B** holds two versions of the whole strip. The mod keeps
  both and saves them inside the strip, in the hidden text item `MOD_MEMORY`, so they go with projects, presets and
  copies (mod 1.0.5; format in `Saved.java`, rules in [contracts.md](../docs/contracts.md)). A unit new to a slot starts
  at its defaults.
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
  placeholder. `handle_pdc_separately` is on for every slot, so Bitwig doesn't count the units' own latency: `latency.nitro`
  totals it and reports it through one dynamic latency marker at the strip's output. `gen.py` writes its table from the
  units' `spec.py`.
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
- The container's UUIDs are in `STRIP_UUIDS` (`Strip.java`); they must not change.

### 2.2 Devices

All device sources are in `devices/` (§4 builds them). Built files go to `built/Bitwig-6.1.10/`.

| Folder | Device | Notes |
|---|---|---|
| `devices/eb-strip/` | EB BlackStrip (container) | steel faceplate (`common/retro.py`), meters, character, Learn, latency |
| `devices/eb-unit/` | (shared) | the unit document builder (`unit_document2.py`), frame and segment shaders every unit uses |
| `devices/eb-gain/` | EB Gain | gain, pan, width, polarity, mono |
| `devices/eb-eq/` | EB EQ | four bands, high-pass and low-pass; response curve over the spectrum |
| `devices/eb-compressor/` | EB Compressor | VCA, Opto, FET, Vari-Mu; transfer-curve shader, meters |
| `devices/eb-saturation/` | EB Saturation | nine types, 2x or 4x oversampling |
| `devices/eb-limiter/` | EB Limiter | lookahead limiter, true peak |
| `devices/eb-gate/`, `eb-deesser/`, `eb-transient/`, `eb-clipper/` | EB Gate, De-esser, Transient, Clipper | scaffolded by `common/new_units.py` |
| `devices/eb-visualizer/` | EB Visualizer | six displays, four at a time: spectrum, spectrogram, waveform, level, goniometer, stereo bands |
| `devices/common/` | (shared) | faceplate (`retro.py`), glyphs, metal knobs, spectrum feed, history display, half-band filter, help IDs; `nitro_c.py` runs a unit's Nitro in its tests |

Shared look: `PALETTE.md` (units, strip face and meters use one palette).

### 2.3 Companion mod (`../eb-strip-console/`, id `eb-strip-console`)

Java mod built against Bitwig's obfuscated classes (compile jar in `eb-strip-console/build-cache`). Pieces:

| File | Job |
|---|---|
| `Strip.java` | finds a strip's parameters by identifier, watches its dropdowns, swaps units, links knobs, A/B, slot memory, opens the view |
| `StripHooks.java` | every hook on Bitwig, with its current class and method names |
| `Saved.java` | A/B and slot memory as text, for `MOD_MEMORY` |
| `Restore.java` | opens projects and presets saved with older devices: current drawings, old switch values |
| `StripView.java`, `StripViews.java` | the expanded view window (one of Bitwig's device chain widgets per loaded slot) |
| `RemoteControls.java` | default remote-control pages for the EB devices |
| `HelpText.java` | F1 help, written by `gen_help.py` from `channel-strip/help/help_text.py` |
| `StripActions.java`, `TrackSelection.java` | the track menu action that opens the selected track's strip |
| `Copies.java`, `Names.java` | safe copies of Bitwig's collections; class names for the log |

How it works:
- **Auto-arm:** a strip in a project, preset or copy is linked shortly after it loads (`armLater`; its dropdowns get their
  values before the strip has a track, so the mod looks again until it is found). A strip's dropdown, arrows, A/B or
  window button link it too. The mod follows Bitwig's own references upward from that atom to the strip, track and
  project. Linking writes nothing when the knobs, anchors and mappings already agree with the units.
- **Swap:** when `SLOTn_TYPE` changes, the mod removes the slot's EB unit and inserts the registered "EB <Unit>"
  inside one undo step, then puts back the settings that slot remembers for it. A device of the user's own stays.
- **Macro knobs:** strip parameters `SLOTn_K1..3` (0 to 100) are linked to the loaded unit's parameters; moving either
  moves the other. `KNOB_PARAMS` in `Strip.java` says which three (the EQ's Enhance moves the low and high shelf gains
  together, 0 to +6 dB); `flow.sksl`'s `readout()` draws their values, and `test_dsp.py` checks it against the units'
  ranges. After a swap the knobs take the unit's values.
- **Swap arrows** (`MOVE_n`): exchange two neighbouring slots, units and settings, in several undo steps.
- **A/B:** a flip keeps the side it leaves and loads the other; the first flip makes B a copy of A. The mod writes both sides
  to `MOD_MEMORY` in the same undo step as the change, and reads it when a strip is linked or a preset sets it.
- **Automation (0.9.2):** the units are the masters of their values and the knobs mirror them through the document
  (stored values only: during playback Bitwig also moves a knob's GUI and modulated values, which must not be copied).
  A strip knob's automation reaches its unit in the engine through the scaler and modulation mapping above, so the
  unit's own knob stays free and can carry its own automation.
- **Expanded view:** the strip declares a maximized panel, so Bitwig shows the window icon; the mod hooks the window
  opening and shows its own view instead.
- **Safety:** while the view is open a 100 ms watchdog closes it if the strip leaves its parent chain, because a view of
  deleted chains crashes Bitwig. A hook on the project's dispose (`project-closing`, on entry) closes the views of a closing
  project while its document still exists; disposing them afterwards crashed Bitwig (0.9.2).
- Bitwig loads mods only at startup.

### 2.4 Strip face (`devices/eb-strip/`)

Panel is 53 grid units high (the standard device height). Per slot column (19 wide): dropdown, signal-flow box
(`flow.sksl`), three macro knobs (9 x 9, no title). One drawing atom per slot feeds two panel items: the wide box and a
tall item under it carrying the knob names and live values (the shader picks the mode from the aspect ratio). The
meters (`meter.nitro`, `meter.sksl`) are tall drawings with peak bars, peak-hold dB number (5 s hold) and, on the
output, the loudness readouts (§2.5). The decimal point is drawn large on purpose: at the strip's size a smaller one
disappeared and "-20.0" read as "-200".

The strip doesn't sleep in silence: the slots' drawings carry the knob values, and a sleeping strip left them standing still
(1.0.2). Skipping its meter and Learn work in silence was tried and dropped (2026-12-29): about 7 of 70 ns per sample.

### 2.5 The strip's own processing

`character.nitro`, `meter.nitro`, `learn.nitro` and `latency.nitro` are written by `gen.py` from the `.tmpl` files with
`ref.py`'s constants (`latency.nitro`: the units' `spec.py`). After a change run `gen.py`, then `test_dsp.py` (must end in `TESTS_OK`).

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

Parameter identifiers and types are fixed once released (`tools/check-saved-types.py`). Each unit's `spec.py` has the full list
of controls and ranges; the [mod's README](../eb-strip-console/README.md#what-you-get) describes them for users.

The strip's own parameters: `SLOTn_TYPE`, `SLOTn_K1..3` (0 to 100), `SLOTn_A1..3` (hidden anchors), `MOVE_n`, `CHARACTER`,
`CHARACTER_AMOUNT`, the Input, A/B and 2x switches (`LAMPS`), `LUFS_TARGET` and its reset, `LEARN`, `OUTPUT_GAIN` (±24 dB)
and `MOD_MEMORY`. All are in `strip_document.py`.

DSP is written from scratch from textbook designs (RBJ biquads, feed-forward log-domain compressor, tanh and polynomial
saturation, lookahead peak limiter, constant-power pan). We do not use decrypted Bitwig DSP.

## 4. Building (macOS)

The sources live in `devices/`. The build tools are in a checkout of polarity's blueprint
(`~/dev/bitwig-devices-blueprint`, or `$BLUEPRINT`), and each device's `build.py` finds
them relative to its own folder, so the builds run there. `build-devices.sh` does it all:

```
sh channel-strip/build-devices.sh              # all 11 devices
sh channel-strip/build-devices.sh eq strip     # just these
```

It copies `devices/eb-*` and `devices/common/*` into the checkout, builds, and writes the `.bwdevice` files to
`built/Bitwig-6.1.10/` (committed). Edit sources here, never in the checkout: if the checkout's copy differs, the script
stops and lists the files (`--pull` takes the checkout's version into the project, `--push` overwrites the checkout).
For testing in Bitwig, add `built/Bitwig-6.1.10` in Patchbay's Device Folders, or copy the file over the one the Launcher
installed (keep the original). `eb-strip-console/release.sh` takes the devices from there too.

Mod: `sh tools/check-offline.sh eb-strip-console --install` builds, checks and installs it; it must end in
`CHECK_OFFLINE_OK`. Then restart Bitwig (not the Launcher).

## 5. Lessons that bite

- Saved projects embed each drawing's shader. Mod 1.0.3 and later puts the installed device's back when a project opens;
  without the mod, delete the device and insert it again. Bump the `revision` string in `strip_document.py` on every change.
- Nitro and SkSL are only compiled when Bitwig loads the device; the offline `validate` checks syntax only. Nitro
  **inport order matters**: audio inports first, value inports last, or the atom fails with "Recursion in semantic
  analysis" and audio stops.
- Each Nitro core has at most 30 audio inports and 3 audio outports; displays read `f32<4>` vectors (two per drawing).
- Native knobs show 0 to 100 on the strip (static titles and tooltips), so real values are drawn by shader.
- Bitwig's obfuscated names change with every version; the current ones are in `StripHooks.java` and `Strip.java`, and
  Patchbay's maps translate them for other versions.

## 6. Open items

- Docking the expanded view in Bitwig's detail panel (needs an anchor in a device header; not a priority).
