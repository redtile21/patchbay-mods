# Building native Bitwig devices and Patchbay mods: field notes

Lessons from building **EB BlackStrip**, a channel strip made of eleven native (Nitro) devices and a Patchbay mod
that drives them, **EB WaveFilter**, and more mods (Arrangements, Clip Panel, Default Tracks, Save New Version,
WigTable), and the devices EB Enhance, EB TableShaper and EB Visualizer, with an LLM coding agent doing most of the work. Start from the task index, [README.md](README.md); solved
problems are listed one per line in [solved-problems.md](solved-problems.md). Point your agent at this file next to the official
guides; it covers what those guides don't: what broke, why, and the habits that made the work go faster.

The stack:

- **[bitwig-devices-blueprint](https://github.com/polarity/bitwig-devices-blueprint)** builds `.bwdevice` files:
  Python scripts write the device document, Nitro code does the DSP, SkSL shaders draw displays. Read its
  `AGENTS.md`, `docs/BUILD.md` and `docs/AUTHORING.md` first.
- **[Patchbay (BML)](https://github.com/shaboogen-dev/Patchbay)** loads mods (Java hooks into Bitwig) and, through its
  Nitro Devices framework, your own devices. Read its SDK guide (`docs/sdk/` in a Patchbay install), especially
  `writing.md`, `mods.md` and `building.md`.
- Most of this was verified on **Bitwig Studio 6.1.7, macOS**, Patchbay loader 0.36, and still holds on **6.1.10**
  (the current target since 2026-12-12; WigTable and EB WaveFilter were built on it). Bitwig's internal (obfuscated)
  class and method names in this file are 6.1.7-macOS names unless they say otherwise: they are different on every Bitwig build and platform.
  Treat them as examples of what to look for, not as names to paste. Since December 2026 the sources use **macOS
  6.1.10** names and are compiled on macOS 6.1.10 (see [Porting the sources to a new Bitwig
  build](#porting-the-sources-to-a-new-bitwig-build)); they still ship with Windows 6.1.4 names, so they load on
  Windows too (see [Windows and other Bitwig builds](#windows-and-other-bitwig-builds)).

## Rules for the agent

These are the habits that saved the most round trips. Put them in your agent's instructions.

1. **Check offline before asking the user to restart Bitwig.** Every Bitwig test costs the user a restart and a
   manual check. Before asking for one, run everything that can run without Bitwig: the device build and preflight,
   the mod build, Patchbay's preparation (`PREPARE_OK`, see [below](#check-the-mod-offline)), a rendered PNG of each
   changed shader, and a Python model of changed DSP.
2. **Bitwig loads mods only at startup.** Never read a log for a change the user hasn't restarted for. Ask first.
3. **Saved projects keep their own copy of each device.** After a rebuild, an open project still shows the old device
   until it is inserted again from the browser. When the user reports "nothing changed", ask whether they inserted a
   fresh one. Bumping the device's revision helps Bitwig notice the new file.
4. **Read the real log.** macOS: `~/Library/Logs/Bitwig/BitwigStudio.log` (Windows:
   `%LOCALAPPDATA%\Bitwig Studio\BitwigStudio.log`). Mod lines start with `[<mod-id>]`. Nitro compile errors appear
   **only** there: a device that fails to compile simply passes no audio.
5. **When a Bitwig feature doesn't work, compare with a native device that does.** Log what Bitwig sees for both, and
   diff. (F1 help: logging the help view's input for EB Compressor and for Compressor+ showed in one round trip that
   ours had no "sections" and a hidden callout side. Reading bytecode alone had missed both.)
6. **Read Bitwig's real bytecode.** Patchbay's compile jar is stubs only. Disassemble `bitwig.jar` from the Bitwig
   install with `javap -c -p -constants`. Strings (`ldc`) and enum names identify obfuscated classes quickly.
7. **Add temporary logging, then take it out.** A log line with the class name and the values involved beats guessing.
   Cap it (`if (n++ < 40)`), and remove it before committing.
8. **Ask the user for specific tests.** "Insert a fresh EB Compressor, select it, press F1, then do the same on
   Compressor+" gets an answer you can use; "test it" doesn't. Ask for a screenshot when the result is visual.
9. **Keep a running notes file of gotchas** (like this one) and read it at the start of every session.
10. **Never edit Bitwig's install, never ship Bitwig's files, never try to decrypt native device files.**
11. **Keep the sources and the built devices in your own repository.** The blueprint's builds only run inside its
    checkout, so it's tempting to work there, but your files are then untracked in someone else's clone, and built
    devices end up in a loose folder. Keep sources in your repo, have a script copy them into the checkout, build with
    `--out` pointing back into your repo, and commit the built `.bwdevice` files. Make the script stop if the
    checkout's copy has changed, so an edit made there is never silently overwritten.
12. **Know which Patchbay install runs Bitwig.** Patchbay Launcher keeps its own install (on macOS under
    `~/Library/Application Support/PatchbayLauncher/installs/BML-<version>-macos/`, with its own `mods/`), separate
    from any Patchbay folder you unpacked yourself. Check `ps` for the launch script's path, and install test builds
    into that install's `mods/`. A mod copied into the other folder never loads, and the "fix" seems to do nothing.
    `sh tools/check-offline.sh <mod-id> --install` finds that install and installs there. Then ask for a restart of
    **Bitwig only**: the Launcher puts its selected version back over a hand-installed mod when it starts.
13. **Study existing devices and mods before designing.** Most problems here are solved already, in this repository
    or in someone else's ([solved-problems.md](solved-problems.md), [sources.json](sources.json)). Copy the proven
    pattern and cite it; don't invent a new one and test it live. EB WaveFilter lost three live tests to an invented
    latency wiring that made Bitwig's delay compensation loop; polarity's Multiband FX-4 had the working one.
14. **Lay out panels for a laptop from the start** (the [size budget](bitwig-ui-cheatsheet.md#the-size-budget)), and
    ask for a screenshot at the first live test of any UI. WigTable 0.5.0 needed two rework rounds for width and height.
15. **A new or default state shows no warnings.** If a fresh table, device or project triggers a warning, the warning
    or the default is wrong. Warnings name what to do, in the user's words.
16. **Check the contract, not the design.** When a mod writes what a device reads, test against what the device does
    now ([contracts.md](contracts.md)); the two drift apart when one is redesigned.
17. **Read what Bitwig saved before writing a generator for it.** Before a script writes a file format (a preset, a
    saved state), have the user save the real thing from Bitwig and decode it. Stepped knobs are saved as class 393 /
    `value#816`, not as the dropdown's 247 / `value#627` that a guess would have used (EB presets, 2026-12-21).
18. **Every Bitwig gets the newest mod; not every Bitwig gets the newest devices.** Before renaming a device
    parameter that a mod reads, see [Mods and devices reach different Bitwig
    versions](#mods-and-devices-reach-different-bitwig-versions).

## Device documents (`.bwdevice`)

A device is a serialized object graph: objects with a class ID and typed fields named `name#id`. The blueprint's
Python helpers write it as JSON; `bwmodule-parser to-json file.bwdevice` (built in the blueprint's
`tools/document_codec`) turns a built file back into JSON. Use that to check what you actually built.

**Structure**

- An `ObjectRef` must point to an object serialized **earlier** in the file. A forward reference fails to load with
  "Index N out of bounds".
- An object is owned in exactly one place. Owning the same object twice (for example, an input proxy both embedded
  and listed) loads but passes no audio. Embed once, reference elsewhere.
- The first entry of the device's `panels` list is the face. Others are popups or the maximized panel.
- Keep each device's UUID and every parameter identifier stable across versions, or saved projects and presets break. **The
  exception: when a parameter changes type (dropdown to stepped knob), it must get a new identifier.** Under the old one,
  opening a project saved with the earlier version crashes Bitwig (`tools/check-saved-types.py` finds it; solved-problems.md).
- Bump the device revision on each build you hand over. **Edit only the revision field.** A global search-and-replace
  of a value such as `Byte 3` also changed an unrelated enum field (a knob style) to an invalid value, and every device
  failed with "Unknown enum value".

**Field types to know.** In the document codec: Double, Bool, Int32, Int16 and Byte enums, String, ObjectRef. Enum
fields accept Byte or Int32. When a field's meaning is unclear, look for its enum in Bitwig's jar: the enum class's
static initializer lists the value names in order (`NONE, LEFT, RIGHT, TOP, BOTTOM`), which gives the numbers.

**Panel layout**

- Units: the panel height is fixed at 53 grid units; one grid unit is 4 interface pixels. SVG in an image panel item
  uses one SVG unit per interface pixel, whatever its width and height say: draw in 4-per-grid-unit coordinates.
- One shader drawing can feed several panel items (for example a face and a tall knob-label strip): the shader can
  tell them apart by the item's aspect ratio.
- Frames close to the edge (0.3 to 0.8 units in) look native. Large margins read as "not Bitwig".
- Panel colours are an enum: 0 red, 1 orange, 2 yellow, 3 green, 4 blue, 5 purple, 6 white, 7 black, 8 light grey,
  9 lime, 10 mint, 11 turquoise, 12 dark grey, 13 grey.
- Choosers (dropdowns) have styles: 0 button (centred text), 1 display, 2 value field, 4 flat, 5 underline,
  6 stepper, 7 plain.
- **Icon toggles** look native: a boolean parameter with a toggle button item whose icon name is a file name from
  Bitwig's `icons/device` resources (no folder), label style 1 (icon only), style 2 (borderless) and an "on" colour.
  It is grey when off.
- Panel expressions can show or hide items by parameter value, but literals must be non-negative: shift ranges
  (`GAIN+24`). Expression-bound visibility is ignored on popup panels, so popups can't change their controls by mode.

**Click-to-step LEDs (reported by another developer, 2026-12-21; not tried here).** A lamp that steps through a few
modes on each click, saved like any parameter. Our stepped knobs (`integer_value_atom`, see solved-problems.md) already
save and recall, so this is an alternative look, not a fix.

- Each mode is a settable decimal parameter (atom 2037) holding index / 8 (0, 0.125, 0.25 …), inside 0..1: ranges
  outside 0..1 didn't step reliably. Up to 8 values.
- One writer core that reads nothing: an `event_outport f32` per mode, wired to its parameter, and one
  `event_inport void` handler per value that only does `send mode_set value;`.
- One trigger panel item (1880) per value, each firing its handler through a trigger atom, all stacked in the LED's
  rect. Panel expressions (`MODE == 0.125` …) show only the trigger for the next value, so each click steps forward
  and the last wraps to the first.
- The LED is SVG images, one per colour, each shown by its own `MODE == value` expression, over a dark "off" ring.
- The main DSP core reads the parameters directly, like knobs. Survives save and full reload.
- **Traps:** a writer that reads the parameter it writes ("current + 1") makes a read-back loop. Bitwig honours one per
  device, and anything reading the looped setting has dead output, though the LEDs still step. Packing several modes
  into one parameter needs that loop and fails the same way. Core state isn't saved with the project.
- Panel expressions: `> < ==`, `&& ||`, `*` and brackets work; `floor`, `%` and `&` parse but are never true.
  Negative literals are suspected of causing "Unsupported type used in expression: double" (matches the rule above).
- Give every drawing on a panel its own preset identifier: with a shared one, only the last drawing comes back after a
  reload. (All EB builds checked 2026-12-21: ids unique.)
- When testing a click mechanism, check the device's outputs, not just the LEDs: a probe can step perfectly and be dead.

**Native features you can switch on in the document**

- **Header window icon** (the small square that opens a device's expanded view, as on Polysynth): give the device
  contents a `maximized_panel` reference to a second panel and set `is_allowed_to_show_maximized_panel`. A mod can
  hook the click to open its own window instead.
- **F1 help**: three things must all be true, or the help view shows nothing.
  1. Each control has a `help_id` (string). Bitwig looks up `<help_id>.desc` and `<help_id>.title` in its own text
     tables, which are in the app bundle. A mod can answer those lookups for your IDs.
  2. Each control has a `help_location` other than 0. 0 means "none" and hides the callout; 1 left, 2 right, 3 top,
     4 bottom. Put each control's callout on the side of the panel it sits on.
  3. The controls sit inside a "section": a group item with a non-empty help ID below the panel's root. Plain
     knobs are not help items; the help view attaches each control to its nearest section. If your controls sit
     directly in the root group, either nest them in a group or have a mod add the root as a section.
  On a device with many repeated controls (six identical slots, four identical EQ bands), describe one and say so in
  its text. Sixty callouts are unreadable.
- **A latency marker reports a fixed number of samples.** The `processing_delay_placeholder_component`'s
  `placeholder_delay_unit` has a second value, SAMPLES_AT_44KHZ (1), but Bitwig compensated the raw number anyway: EB
  Limiter declared 294 "samples at 44.1 kHz", delayed 320 at 48 kHz, and a null test against a polarity-inverted copy
  left the two 26 samples apart (macOS 6.1.10, 2026-12-16). Use unit 0 and make the device's real delay that same
  number of samples at every rate (EB Limiter 1.0: 320). A changing latency: a Nitro `value_outport i32
  processing_latency` (event_size 4, event_type "i32"), `send processing_latency n;` when it changes, wired as the
  second input of a dynamic marker (class 1438) whose first input is the audio; Bitwig followed it live (EB BlackStrip,
  2026-12-17).
- **Device slots in series: `handle_pdc_separately` on, and the device reports the slots' latency itself.** EB
  BlackStrip chains six `nested_device_chain_slot`s, each fed by the slot before it, and each takes the strip's note
  input. With `handle_pdc_separately#13583` off and a latent unit in a slot (EB Limiter 1.0, 320 samples), Bitwig's
  delay compensation ran away to 22 s: "A maximum of 2 seconds of device/plug-in latency can be compensated"
  (`notification.pdc_limit_exceeded`). Unplugging the slots' note input stopped the overflow, but the audio stopped
  after under a second. With the flag on, no overflow and the audio keeps playing, **but Bitwig then ignores the
  latency of everything in the slots**: the Mixer showed none for the strip, and a null test against a
  polarity-inverted copy came out 328 samples late (EB Saturation 8 + EB Limiter 320). An earlier "6.8 ms, cancels"
  reading was wrong. The fix: the strip totals its units' fixed latencies from its slot-type parameters
  (`eb-strip/latency.nitro`, `value_outport i32 processing_latency`, `send` on change) and feeds that into one dynamic
  latency marker (class 1438, polarity's Multiband FX-4 `latency_marker(dynamic=True)`) at its output. The Mixer then
  showed 6.8 ms (live, macOS 6.1.10, 2026-12-17). It only works because the units' latencies are fixed and the strip
  knows which unit is in each slot. A single slot, as in Multiband FX-4 or EB TableShaper, compensates normally with
  the flag off. What didn't help: a `delay_compensation` atom on each dry branch (kept anyway, as Multiband FX-4 does)
  and removing the knob modulation sources.
- **Display items that work in a Patchbay device**: the native spectrum analyser item, and the scope observer
  item fed by a scope observer component (a scrolling time plot over about six seconds). In tests, the sonogram and
  the lightweight oscilloscope stayed blank.
- **Don't use the native sonogram (`display_sonogram_panel_item`, 4148) in a Patchbay device** (6.1.10, macOS,
  tested one display at a time, 2026-12-20). On the spectrum analyser (1851) it stays blank. On an
  `array_readout_component` (4656) it crashes Bitwig's window as soon as the device is added: the renderer looks up a
  drawing resource by ID, doesn't find it and uses the null result (same address in both crashes). Build spectrograms
  from tiles instead (see solved-problems.md).
- **Arrays sent as events**: the array readout copies from an *address* in the event, so declare
  `event_outport f32[N]& x` (event type `[ N x float ]*`, event size 8), as Bitwig's `freq_phase_comparison` does. Sent
  by value it crashes the audio engine; by reference the engine ran. The data array component (1870) does take an array
  by value (polarity's Gesture Loop).

## Nitro DSP

**Language traps**

- `tan`, `tanh`, `sinh`, `cosh`, `asin`, `acos`, `atan`, `atan2`, `fmod` and `exp10` exist only for constant folding. On a runtime
  value they fail with "Undeclared identifier", in the log only, and the device passes no audio. Runtime built-ins
  that work: `sin cos exp exp2 log log2 log10 pow sqrt fabs floor ceil round trunc fmin fmax copysign`.
- `atan` silenced EB WaveFilter (2026-12) and EB Sphere (2026-12-24, Bitwig 6.1.10) at their first live test. Write it in
  arithmetic: `arctan` in EB Sphere's `source/sphere.nitro.tmpl` (f32), `atan01` in EB WaveFilter's (f64). A test that runs
  the Nitro as C can't notice, because C has these functions: check every call against a list of proven ones first
  (EB Sphere's `source/test_nitro.py`, "functions").
- Exact tanh: `e = exp(2 * clamp(x, -10, 10)); tanh = (e - 1) / (e + 1)`. For tan, use `sin / cos`.
- `range` is a reserved word. Name ports like `range_db`.
- Declare audio inports first and value inports last. The wrong order gave "Recursion in semantic analysis" at load.
- Avoid bare `{ }` blocks and reused local names in one function. Give every local a unique name.
- The blueprint's syntax validation doesn't catch semantic errors: only Bitwig's log does.

**Limits and how to live with them**

- A Nitro unit with more than three audio outputs crashed Bitwig's code generator in this setup. Keep each unit at
  three or fewer, and chain units in series when you need more.
- Send display data to a shader through those outputs. Pack several values into one sample as integer codes divided
  by 2^24 (exact in float32), for example `((a*64 + b)*64 + c)*64 + d`. The shader unpacks them.
- Booleans: `boolean_parameter` plus a toggle item plus `value_inport bool x;` works.

**Oversampling and aliasing**

- For real oversampling, use polyphase IIR half-band filters (HIIR-style allpass pairs) for 2x up and down. A
  steep design (8 coefficients, transition 0.04) is cheap and transparent. Generate the Nitro code from a script and
  check it bit for bit against a Python reference.
- Run every dry path (Mix, a Delta "what was removed" output) through a matching up/down pair, or it is out of phase
  with the wet signal by the filters' delay.
- Shortcuts that looked good and weren't: "residual" anti-aliasing tricks (averaging the curve's effect over
  in-between points, ADAA on the residual) leak an unsaturated, treble-heavy copy of the driven signal at high drive.
  A metric that counts only non-harmonic bins hides it. Textbook ADAA1 is bounded but dulls the highs. Always measure
  the **peak level** at extreme drive (36 dB into a 3 kHz tone) as well as the spectrum.
- Put a DC blocker after any asymmetric curve.

**Testing DSP**

Write a Python model of every non-trivial DSP change (NumPy is enough) and check it before building: levels at
extreme settings, frequency response, aliasing, and the dry/wet phase. A Bitwig round trip finds a wrong constant
(a shelf of +0.75 dB instead of +1.5 dB) much later than a ten-line script.

**Reading Bitwig's own DSP (bitwig-nitro-tools)**

Every native Bitwig device and Grid module is Nitro code, shipped encrypted in
`Bitwig Studio.app/Contents/Resources/Library/nitro-image`.
[blakebratcher/bitwig-nitro-tools](https://github.com/blakebratcher/bitwig-nitro-tools) decrypts it with keys from
your own install and decompiles each module to readable Nitro: its ports, state, parameters and the `process` block.
Before you design a filter, saturator, envelope, dynamics or delay, read how Bitwig's own one does it (GrandLPF is a
4-pole ladder with ADAA soft clip in the feedback; Sallen-Key has `tanhApprox7` and `clipClassA` curves). It also
shows which Nitro constructs Bitwig's own compiler accepts, which settles many "does Nitro allow X?" questions
without a live test.

What we already use from it: `bitwig-devices-blueprint/tools/nitro_ast` is a byte-identical copy of its AST
library (`nitrobin_decompiler`, `nitrobin_writer`, `nitro_builder`, `nitro_pretty` and the grammar tables), which
the blueprint's preflights import. The decrypt, key and CLI parts are not in the blueprint.

Setup, once per Mac (done on this Mac for Bitwig 6.1.10, 2026-12-16: 517/517 modules):

```sh
git clone git@github.com:blakebratcher/bitwig-nitro-tools.git ~/dev/bitwig-nitro-tools
uv tool install -e ~/dev/bitwig-nitro-tools          # nitro-decompile, nitro-build-atlas, ...
cd ~/dev/bitwig-nitro-tools && uv sync               # its .venv, for the helper below
~/dev/bitwig-nitro-tools/.venv/bin/python -I ~/dev/patchbay-mods/tools/nitro-corpus.py   # → NITRO_CORPUS_OK
```

`tools/nitro-corpus.py` reads the nitro-image key out of `bitwig.jar` (no Bitwig controller needed), checks it,
writes `~/.config/bitwig-nitro/keys.json`, and fills `~/dev/_scratch/nitro-corpus-<Bitwig version>/` with
`corpus/` (decrypted modules), `src/` (decompiled `.nitro` text) and `atlas/` (one JSON per module). Re-run it after
each Bitwig update. We use it instead of `nitro-decrypt-corpus` because since 6.1.7 every decrypted member is also
raw-DEFLATE compressed, which nitro-tools 0.2.0 doesn't expect (its own extractor reports the image key as
"unidentified", and decompiling straight from the image fails with "Expected leading bool flag").

Use: `grep -rl tanhApprox7 src/` or `grep -l` over `atlas/` finds modules by function, port or parameter; read
`src/filter/GrandLPF.nitro`, or run `nitro-decompile filter/GrandLPF` **inside the corpus folder** (elsewhere it
reads the image and hits the DEFLATE problem). Bitwig's devices are documents that wire these modules together, so
read the module of the device you are imitating (`filter/`, `distortion/`, `dynamics/`, `grid/...`), and the
shared ones it imports (`math/`, `common`).

Rules:
- **Local only.** Keys, `corpus/`, `atlas/` and any decompiled text never go into our repositories, a release, an
  issue or a Discord post. Keep them under `~/dev/_scratch/`.
- **Learn the technique, write our own code.** Cite the technique in the design ("ladder with per-stage ADAA, as
  Bitwig's GrandLPF"), model it in `ref.py`, then write our Nitro. Don't paste Bitwig's code into a device.
- Decompiled Nitro is pseudo-source: it shows what compiles, but our devices still go through the blueprint's
  preflight and the traps above.

## Grid modules (`.bwmodule`)

First found 2026-12-16 for the Grid versions of EB WaveFilter and EB TableShaper; the patterns and their sources are in
[solved-problems.md: Grid modules](solved-problems.md#grid-modules-bwmodule), the design in
`Patchbay-devices/EB WaveFilter/grid/DESIGN.md`.

- **The Grid runs at 4x the project rate.** A jack carries 4 stereo frames per call (`f32<2>[4]`); a device's DSP
  dropped in unchanged would run its frequencies 4x off. Convert down and up around it (`EB WaveFilter/grid/gen_grid.py`).
- **A native atom's `PARENT` channel count is 8 channels in a Grid.** Set STEREO (3) or MONO (2) explicitly.
- **Poly Grid:** every polyphonic atom runs per voice; big tables go in `mono` state, written by one voice. Work
  that comes in bursts (a rebuild) lines up across the voices of a chord, and a shared work allowance that is too small
  makes every voice lag (EB WaveFilter Grid, [solved-problems.md](solved-problems.md#grid-modules-bwmodule)). Measure before guessing: a
  bypassed-DSP build tells state cost from work cost.
- **A module can't report latency.** A latency marker inside one made Bitwig's delay compensation loop and overflow
  (live, 2026-12-16). Keep Mix inside the module so it stays in phase.
- **The blueprint's module gate can't pass on macOS** (GRID001) and rejects project-rate ports (GRID002). Run it, fix
  everything else it finds, and say which two remain.
- A module file named like a device (`EB WaveFilter.bwmodule` beside `EB WaveFilter.bwdevice`) shares its README row
  and preview in the Launcher: give the file a different name (`EB WaveFilter Grid.bwmodule`); the name in Bitwig
  (`device_name`) can stay.

## SkSL display shaders

- **Updates and saved projects:** Bitwig saves every drawing's shader text with the project, filed under the drawing's
  `preset_identifier` (701). Opening a project puts the saved text back over the new device's, and a drawing the saved
  state doesn't know gets an *empty* shader ("failed to compile skia shader: missing 'main' function" in
  BitwigStudio.log). So an update shows up as the new layout and DSP with the old shaders, and changing the identifier
  makes it blank, not new (6.1.10: EB Visualizer rev 7 to 8, and the restore code in bitwig.jar). Saved presets probably
  carry the shaders too: regenerate them. The cure is to delete the device and add it again. Test updates both ways,
  and tell users at release. **EB Strip Console 1.0.3 keeps the new device's own code for every EB device**; the rest of this
  still holds for users without it. If a display looks wrong after an update, check this first.

- A display shader reads the three audio outputs of its Nitro unit (`audioLow`, `audioMedium`, `audioHigh`) and
  nothing else. Everything it shows must come through them.
- A shader item can sit over a native display (such as the spectrum) with a transparent background (premultiplied
  alpha): that's how a response curve is drawn over a native spectrum.
- Share code between shaders by text insertion at build time (the EB units: `"shared_frame": True` in the spec puts
  `eb-unit/frame.sksl` first; without it the panel stays blank, and preflight only notices if `expectedSkSLShaders` is 2):
  one meter style, one font and one palette everywhere.
- Text is drawn with your own stroke font (letters as line segments). Check every glyph you use: a missing glyph
  silently drops a letter ("KHZ" drew as "KH").
- **Render shaders offline.** skia-python compiles SkSL: `skia.RuntimeEffect.MakeForShader(src)` plus
  `skia.RuntimeShaderBuilder`, with `uniform float3 iResolution;` prepended and test values for the inputs. Render to
  PNG and look at it before building the device.

## The mod (Java hooks)

Patchbay's mod kit compiles plain Java with annotations (`@Hook`, `@This`, `@Arg`) into hooks on Bitwig's methods.
Read Patchbay's `writing.md` for the API. Lessons:

**Finding what to hook**

- Find the setter Bitwig itself calls, and hook its return: for example, the indexed parameter's "set index" method
  for dropdowns, the boolean parameter's setter for toggles, the continuous parameter's setters for knobs. A
  document's "end of change set" was **not** called for UI edits.
- Identify objects by identifier, never by position: find a slot's chain by its `SLOTn_CHAIN` identifier and a
  dropdown by `SLOTn_TYPE`, not by walk order.
- Reflection walks over an object's fields work for finding owners (device → track → document root), with a
  visited set, both down and up.
- **While a project loads, setters run before the object has a device or track.** A search upward then fails. Don't
  remember that as "not ours": look again a little later (EB Strip Console's `armLater`). Before 1.0.5 it gave up on every
  strip of a reopened project. Test with a saved project after a Bitwig restart, not only with a fresh device.
- When a mod links itself to a loaded project, compare first and write only what differs. Otherwise opening a project
  marks it as changed and adds undo steps.
- Look at how Bitwig does a thing before doing it yourself: deleting a device through the chain's own delete method
  removes it from the saved list. A lower-level "remove" only hid it on screen, and it came back on reload.

**Hook mechanics**

- `BEFORE_RETURN` hooks can't take primitive `@Arg` values. Read the new state from the object (`@This`) instead.
- A `BEFORE_RETURN` hook must not take an `@Arg` that javac considers dead at the method's end (not used after some
  point). Patchbay's deep verify then fails with "Bad local variable type" and **Bitwig doesn't launch**. Capture
  the argument in an `ENTRY` hook (a static field, UI thread only) and use it on return.
- `REPLACE_CALL` swaps one call inside a method: good for answering lookups (help text) while passing everything
  else through to the original.
- Private fields of Bitwig classes: reflection with `setAccessible(true)` works.
- Catch every `Throwable` in hook bodies and log it (with a cap). A hook exception lands in Bitwig's code.
- Hooks that run at startup must never throw: fall back to doing nothing instead.
- **Two mods can't `REPLACE_CALL` the same call.** Patchbay refuses to prepare them together ("Unsafe REPLACE_INVOKE
  overlap"). Arrangements and Polarity's Lock States both replaced the same field-storage calls. Arrangements now
  hooks the fallback calls one level up, on the master schema, which Lock States doesn't touch. Before shipping a
  mod that adds a document field, prepare it together with the other popular mods that do the same.
- **`@AddField` must reach `mod.json`.** The mod kit writes the added fields to its own output. A hand-written
  manifest script that copies only hooks and targets drops them. `PREPARE_OK` still passes, and Bitwig then crashes
  at startup with `NoSuchFieldError`. Check that the built `mod.json` has a `fields` list. After prepare, `javap -p`
  on the class in `loader/mod-runtime/deep-verify-replacements.jar` shows the added field.

**Automation through a container device**

A strip knob that only mirrors a unit's knob (the mod copies the value across) works when you turn it by hand, but
not for automation: during playback, nothing should write into the document.

- What worked: a small Nitro unit per slot sends `knob − anchor` to modulation sources on the strip (Bitwig's
  modulation source atom). The mod maps each source onto the unit's parameter, with the amount set to the
  parameter's span in its own units (1.0 = 1 dB). The mod keeps a hidden, non-automatable anchor equal to the knob,
  so the signal is zero unless the knob is automated or modulated. Automation then reaches the unit in the engine,
  the unit's own knob stays free, and the unit shows the movement as a modulation ring.
- Link a knob and its unit through **stored** values only. During playback Bitwig also moves a parameter's display
  value and its modulated value. Copying those back into the document fights the automation, and every block adds
  an Undo step.
- Bitwig's document-side readouts of modulated values were unreliable for testing. Ask the user what they see and
  hear.

**Mod windows and the project's lifetime**

- A mod's window that shows a device's chains crashed Bitwig when it outlived them, in two ways:
  - The user deleted the device. A 100 ms watchdog now checks that the device is still in its parent chain.
  - The user closed the project. An `ENTRY` hook on the project's dispose method now closes the views while the
    document still exists. Closing them after the dispose still crashed.
- Open a dialog at the end of the current UI event, and close any older view first. Otherwise reopening it took
  two clicks.
- **A mod's view that embeds Bitwig's device-chain widget** (`HcT.upb(chain)`, as EB Strip Console's expanded view and
  All Lanes View) gets Bitwig's lane bar and insert (+) buttons with it. The bar takes the colour of the track that owns
  the chain: the widget has no colour setting and a container's slot chains have no colour of their own, so a retro
  view can't recolour it without hooking Bitwig's drawing (looked into for EB BlackStrip 1.0, 2026-12-21; not done).

**Storing your own data in the project**

- A string field added to the track schema (the Lock States pattern) is much smaller to build than a list field. A
  list field needs about ten `REPLACE_CALL`s, plus ownership, undo, dispose and copying written by hand.
- When the mod is off, a project with mod-owned fields still opens, but the fields are dropped, and saving then loses
  the data for good. Write a backup next to the project on every save, and offer to restore from it.
- Serialize Bitwig objects in the **tagged** format that project files use, not the compact positional one. Compact
  data can't be read back once another mod (Lock States) adds a field to the same class.
- Clips, automation points, tempo and cue markers survive a bytes round trip. **Whole tracks with devices don't:**
  their devices come back without a model, and closing the Undo step crashed Bitwig. Devices need Bitwig's own
  loading (paste, duplicate or a preset).
- Don't touch derived timelines. Time signature and beat-marker timelines aren't saved; Bitwig derives them from a
  "Transport | Time Signature" automation lane. Editing them directly froze Bitwig.
- Key data by something stable. An automation lane's runtime number changed across a reload. Key lanes by the
  parameter they automate instead (a send's name is empty in the saved data; fall back to its identifier).
- Reading strings out of raw bytes is fragile. A 4-byte length whose last byte is printable was read as the first
  character of the path after it. Save then copied samples into folders named `{`, `|` and `-samples`. Skip such
  runs, and test a byte scanner on real saved data.
- Files that only your hidden data refers to are invisible to Bitwig. Save As to a new folder and Collect and Save
  leave them behind, so the mod has to copy them itself on save. Write the path checks for Windows paths as well
  (`C:\…`, `\\server\…`, backslashes).

**Changing the document safely**

- Wrap every document change (insert, delete, move) in a change set from the document root, and close it in
  `finally`. An exception inside an open change set leaves an undo step half-open and crashes Bitwig later.
- Never use a cached count or index as an insert position: re-read the live list. A stale index gave
  IndexOutOfBounds inside a change set, and then a crash.
- Only remove a device that is in the list you're removing it from. A missing one gives index -1 and crashed the
  audio engine.
- A value you read inside the hook of a toggle may be the **old** value. Read it at the end of the current UI event
  (Bitwig's "run at end of current event" scheduler). Reading too early flipped the 2x oversampling switch's polarity.
- Guard against feedback loops: a mod that sets knob B when knob A moves sees its own change in the hook. Use a
  "syncing" flag.
- If the mod holds a window or watcher tied to a device, check on a short timer that the device still exists, and
  close things when it doesn't. Deleting a device with the mod's window open crashed Bitwig until this was in place.

## Check the mod offline

After every mod build, run Patchbay's preparation with exactly the mods the user loads, from the Patchbay folder:

```bash
BML_MOD_SELECTION_ACTIVE=1 BML_ENABLED_MODS_FILE="$PWD/state/launch-enabled-mods.txt" \
  sh loader/prepare-mod.sh "<Bitwig's Java folder>" "$PWD/mods"
```

It must end with `PREPARE_OK`. Without the two variables it prepares every installed mod, including ones the user
has turned off, and may fail for unrelated reasons. A `DEEP_VERIFY_FAIL` here is a Bitwig that won't start.

`prepare-mod.sh` writes the runtime of the Patchbay folder it runs in, whatever mods folder you pass it. To check
against the Launcher's install without touching it, copy the whole install into a temporary folder and run the
command there. **`sh tools/check-offline.sh <mod-id>` does all of this** (build, copy, prepare with the Launcher's
selection, read the reports below) and ends in `CHECK_OFFLINE_OK`; `--install` then installs the build. On macOS,
Bitwig's Java folder is `/Applications/Bitwig Studio.app/Contents/Java` (the one holding `bitwig.jar`).

Also read the prepare reports in `loader/mod-runtime/`:

- `target-resolution.tsv` should list every target as `MAPPED`.
- `helper-remap-<mod-id>.txt` should have no `WARNING` lines. A reflection bridge in it means the mod looks Bitwig
  names up as strings (see below).

## Windows and other Bitwig builds

A mod names Bitwig's obfuscated classes in the names of its `built_against` build. Patchbay translates those names
for the user's Bitwig only if that Bitwig's map pack has a remap *from* the mod's build. Every map pack so far has
remaps from the 6.1.3 and 6.1.4 builds on every platform, and none from the newest one. So a mod built against macOS
6.1.7 ran only on macOS 6.1.7. On Windows, Patchbay Launcher said "Not compatible … Patchbay's map for your Bitwig
(6.1.7 · Windows) doesn't know that build". Patchbay's frameworks are built against Windows 6.1.4, which is why they
load everywhere.

The fix keeps compiling against the Mac's Bitwig and translates the result before release. That's
[`retarget-mod.py`](../retarget-mod.py), which each mod's `build.sh` runs:

1. It turns the map pack's `windows-6.1.4__macos-<this Mac's build>` remap around (`HERE_BUILD` in the script).
2. It translates `helper.jar` with Patchbay's own `HelperBytecodeRemapper` (in `loader/tools/`), and the target
   names and bridge descriptors in `mod.json`. `mod.json` then says `built_against` Windows 6.1.4 x64.
3. It stops the build if:
   - anything has no counterpart in 6.1.4. Names that exist only in 6.1.7 pass through unchanged in both
     directions, so it checks every class and member the translated jar refers to;
   - translating back with the original remap doesn't give the same code (compared as `javap` output, because the
     remapper leaves unused constants behind);
   - the remapper added its reflection bridge.

Rules for code that has to survive translation:

- **Never look Bitwig members up by string name** (`getDeclaredMethod("scr")`, `getField("…")`). A string isn't
  translated. Call the member directly; the compiler then records a reference the remapper can translate.
- **Don't call `Class.getName()`, `getSimpleName()` or `Method.getName()`, even for log lines.** Patchbay routes
  those calls through a bridge that translates names at load time. A bridge added at build time would translate in
  the wrong direction once Patchbay translates the mod again at load. Read names from `toString()` instead (a tiny
  `Names` helper in each mod).
- Walking fields and methods by type (`getDeclaredFields()`, `isAssignableFrom`) is fine: it names no strings.
- After retargeting, run the offline prepare on the Mac. It translates the mod back, and every target should be
  `MAPPED`.

Two traps in that check, both found when the base build moved to 6.1.10 (fixed in the script):

- **Names can mean different classes in the two builds.** 6.1.10 has a class `dmQ` with no 6.1.4 counterpart,
  while 6.1.4's own `dmQ` is 6.1.10's `dnY`. Checking the *translated* jar for 6.1.10-only names flagged the correct
  6.1.4 `dmQ`. New-only classes are now looked for in the jar *before* translation, where names are unambiguous.
- **`[J` is `long[]`, not class `J`.** Stripping the `[` from a primitive array type gave a class name, and 6.1.10
  happens to have a class `J`.

### Mods and devices reach different Bitwig versions

A mod is translated by Patchbay's maps, so one build runs on every Bitwig that has a map (6.1.7 and later for ours). A
`.bwdevice` isn't translated: it is compiled for one Bitwig version, and the Launcher gives each user the newest
`Bitwig-<version>/` folder at or below their Bitwig. Nothing in the Launcher limits a mod to some Bitwig versions
(PUBLISHING.md has only `built_against` and `requires`). So:

- **The newest mod meets older devices.** Since EB BlackStrip 1.0, Bitwig 6.1.7 to 6.1.9 get the 0.9.2 devices and the
  1.0 mod. A mod that reads a renamed parameter must fall back to the old name while an older folder serves it
  ([contracts.md](contracts.md#eb-strip-console--the-eb-blackstrip-devices-parameter-identifiers); EB Strip Console
  1.0.0 missed it, 1.0.1 fixed it).
- **A device can only be built for a Bitwig whose compiler inputs you have** (the blueprint's
  `local/host-tools/<platform>-bitwig-<version>/`). Only 6.1.10 is on this Mac, so an older folder stays as it was.
- **Say both in the README.** "Works with Bitwig 6.1.7 or later" for the mod; which devices each Bitwig gets for the
  devices. "Needs 6.1.10" for the whole thing was wrong, and confused users who run the mod on 6.1.7.

### Porting the sources to a new Bitwig build

When the Mac's Bitwig is updated, the sources stop compiling: every obfuscated name changes. Don't rename by text
(`x.beI()` maps by the type of `x`). [`tools/port-bitwig-names`](../tools/port-bitwig-names/README.md) renames a
compile jar back to the old names so javac can resolve every symbol, then rewrites the sources by symbol with the
map pack's `macos-<old>__macos-<new>` remap. Then:

1. Set `HERE_BUILD` in `retarget-mod.py` to the new build, and update the comments in each `build.sh`.
2. Build every mod and compare its retargeted `helper.jar` with the last release (`javap -c -p -s -constants`, with
   constant-pool numbers removed): the code must be identical, apart from javac's private `lambda$<method>$n` names.
   Compare `mod.json` by target content, not by target ID: the IDs come from the build's names.
3. Run the offline prepare on the new build (`PREPARE_OK`, every target `MAPPED`).

The 6.1.7 → 6.1.10 port went this way with no hand edits to the sources.

This was checked offline and tested live on macOS. On Windows it has so far only been checked offline. Ask a Windows
user to try each new release. Built `.bwdevice` files don't go through this. They should load on any platform
running the same Bitwig version, but that hasn't been tested on Windows yet.

## Design and UX that worked

- **Native controls, own look.** Use Bitwig's own widgets (knobs, choosers, toggles) for everything the user touches:
  they bring automation, modulation rings and help. Draw displays yourself, and since EB 1.0 a hardware faceplate over
  everything (`channel-strip/devices/common/retro.py`, [solved-problems: panels and
  displays](solved-problems.md#devices-panels-and-displays)). Keep one palette, one meter style and one font across
  every device.
- **The EB hardware look (1.0), as the user asked for it** (EB BlackStrip's units, EB Enhance; Analog Obsession
  plugins were the reference):
  - Signal flows left to right: the input meter at the left, the controls in the order the signal meets them, the
    output meter at the right. Group the controls of one stage.
  - Meters: warm amber edgewise needles (`edgewise()` in `eb-unit/retro.sksl`). Meters at opposite ends of a panel
    swing; a pair side by side keeps its needles horizontal. Drop a meter that repeats another display (EB Compressor's
    analogue meter went; its curve with the level history stayed).
  - Stepped knobs for a few choices (clicking between detents, names printed around them, no number pop-up); keep a
    dropdown where it is small or has many choices. Toggles as jewel lamps.
  - Spectra: EB Visualizer's level-coloured spectrum, tinted warm, on every unit with a spectrum display.
  - No large flat areas of black: they read as blocky. Break them with glass windows, grooves and engraved text.
  - Keep a device narrow: EB Compressor's Mode and Detector dropdowns became stepped knobs beside the others. On EB EQ
    every knob and selector sits to the right of the display.
- **Toggles, not Off/On dropdowns**, and icon toggles where Bitwig has a fitting icon.
- **A shared frame**: every option in a titled cell, every display with captions naming its meters (IN, GR, OUT).
  Users read a family of devices faster when they all follow one layout.
- **Presets instead of a "save as default" feature.** Bitwig's presets already work. Remote control pages also live
  in presets (not in the `.bwdevice`), so ship a default preset that sets them up.
- **Default remote-control pages** (6.1.10): a device added new gets the pages of `Default.bwremotecontrols`, looked for in
  the user library's `.settings/devices/<UUID>/` (what the user saved as default), then in `device-settings/<UUID>/` in
  Bitwig's own library. Without either, the log says "Default factory remote controls missing for device". A mod can
  answer the second place for its devices (EB Strip Console's `RemoteControls`). The file's document version must be the
  presets' (198), not the newer one of a `.bwdevice` (207): Bitwig refuses that one without a word in the log. Test
  such files with Bitwig's own reader (`eb-strip-console/test/ReadPages.java`), not only with our codec.
- **Small, composable devices.** Each unit works on its own; the strip is a container of units, so every unit can be
  tested alone, and units can't push one Nitro core past its limits.
- Expect some features to be session-only: a mod's memory (A/B snapshots, remembered settings) doesn't save with
  the project unless you build that. Say so in the README.

## Releasing

Our own step-by-step procedure (names, where mods and devices go, GitHub releases, README and Discord post) is in
[RELEASING.md](RELEASING.md); `python3 check-launcher.py --github` checks both repositories. The general rules:

- A mod ships as a ZIP with its folder at the top level, including its source (`src/`, `build.json`) and checksums.
  Users add it in Patchbay with **Mods > Add Mod…** without unpacking.
- Devices ship as a plain folder that users add in Patchbay's **Device Folders**. Presets go into the user's Bitwig
  library under `Presets/<your folder>/`.
- README images must be PNG, JPEG or GIF and referenced by relative path (`images/x.png`): Patchbay's reader shows
  those and nothing from the web. Take screenshots at the size you want them shown.
- Say which Bitwig versions the mod runs on and which devices each Bitwig gets, separately
  ([above](#mods-and-devices-reach-different-bitwig-versions)).
- Be honest about versions. A mod written against a Bitwig build that isn't one of Patchbay's reference builds
  (6.1.3 and 6.1.4 as of loader 0.36) runs only on that exact build until it's ported to a reference build. Retarget
  it before release (see [above](#windows-and-other-bitwig-builds)), and say in the README which platforms were
  actually tested.
- **Patchbay Launcher** lists, installs and updates mods and devices straight from GitHub, but only for repositories
  laid out the way its [publishing guide](https://github.com/arius77R/patchbay-launcher/blob/main/docs/PUBLISHING.md)
  says. Read it before your first release; the traps that cost time here:
  - Each mod's manifest must be at `<mod-id>/mod.json` at the top of the repository. If a repository has any such
    folders, a released mod without one is treated as removed and hidden. A mod kept in `project/mod/` disappears.
  - The release asset is `<mod-id>-<version>.zip` (`1.2.0` or `1.2.0-dev.3`, nothing else in the name), attached to a
    published GitHub release, with `mod.id` and `mod.version` inside matching the file name.
  - `mod.name` is `Category: Name` with a category from the guide's fixed list (`Devices`, not `Device`).
  - List every framework in `requires`, including the ones you only use through `registrations` (Actions and Menus,
    Settings): the Launcher installs dependencies from `requires` alone.
  - Any manifest change is a new version; never replace a release file under the same version.
  - Devices: `.bwdevice` files on the default branch, optionally under `Bitwig-<version>/` folders (the Launcher picks
    the build for the user's Bitwig). Descriptions come from a table in the root `README.md` whose first column links
    the exact file name (`| [My Device](Bitwig-6.1.7/My%20Device.bwdevice) | Device | What it does | ... |`); previews
    from `previews/<file name, lower case, spaces as hyphens>.png`.
  - Add the repository topic `patchbay-mod` or `patchbay-devices` so it shows in the Launcher's source list.
  - The Launcher shows an author for every mod (`mod.author`) and device (the `creator` written in the device file),
    and lets users filter by it. Use the same name everywhere you want to be found under.
  - It reads up to 500 releases per repository (five pages of 100), so frequent small releases are fine.
  - Attach only mod ZIPs to a mods release. A devices-and-presets ZIP attached there is read as a mod; publish it
    with the devices repository instead.
- Icons for mod actions are 21 × 21 SVGs, black on transparent (Bitwig tints them). Draw your own; never copy
  Bitwig's.

## A session that works

1. Start by reading this file, the project's own notes and the open roadmap item.
2. Plan the change. If it touches DSP, write the Python model first; if it touches a display, render it.
3. Build the device(s) and the mod (which retargets it to Windows 6.1.4 names), run the preflight and `PREPARE_OK`,
   and install into the Patchbay that actually runs Bitwig.
4. Ask the user for one specific test, with what to insert fresh and what to look at.
5. On a failure: read the log, add targeted logging if the log is silent, compare with a native device.
6. When it works: remove the diagnostics, commit with a message that says why, and add any new gotcha to the notes.
