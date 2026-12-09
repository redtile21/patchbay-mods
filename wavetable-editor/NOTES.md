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
  - **Editor keys** (`EditorKeys`): `dwF.Gef(eqr)` on both canvases; Ctrl/Cmd+Z, Ctrl+Shift+Z, Ctrl+Y and Left/Right.
    The canvases take focus with `jv_()` on press and again on release. The first key is logged, to confirm the
    widget sees Ctrl+Z before Bitwig's own shortcut.
  - The name field sits in a framed box (`egG.beI(name, SZB)` backgrounds on nested rows).

## UI layer (Windows 6.1.7 names)

- Custom painting: subclass `dXM`, `VsA()` + `I_()` after `new`, `iP_()` true, paint in `beI(ijY)`; sizes from
  `iI_`/`mM_`/`nk_`. Only rectangles (`sCA` colour, `Gef(x,y,w,h)`, `scr()` fill) are proven, so the waveform is drawn
  as one min/max bar per pixel column rather than with stroked paths.
- Mouse: override `dwF.beI(eqw, x, y, eqv, clicks)` and return a `dtt` subclass (anonymous `dtt` compiles and maps).
  `x, y` there are widget-local; act only in `beI(dLf)` (press), because Bitwig also calls the method while hovering.
  Drag points = press point + (`dLk.wLf()/dvk()` − the press event's), so it works whether events are local or
  window coordinates. The first drag of a session logs both, to confirm on the live test.
- Push buttons: `dBz.beI(label, Runnable)`. Toggles: `dBC.beI(CNg)`. Checkbox: `dAW.beI(label, lIU)`.
- **Sizing** (live test 2.1): a widget's size rule is an `HLP`: `zfc.beI()` fills, `cjx(n)` is fixed (layout
  units). `a_(HLP)` sets the width and `Gef(HLP)` the height. Buttons in a row share out the whole width unless they
  get a width (`a_(new cjx(n))`). The text field `edN` is multi-line and takes any height it is offered, so give it
  `Gef(new cjx(22))`.
- After `DeviceWavetables.load`, the atom reports its new file a moment later; refresh again after the event.
- The Panels framework calls `content` once per place the view is shown; all views show one `EditorSession`, which
  holds them weakly.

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

## Environment (this Windows machine)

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

- **Windows PowerShell 5.1 splatting into a native exe**: `& $Java -cp $dir Class $out @Roots` passed a lone `:` as
  the first program argument. Build the argument array explicitly (`$args = @(...) + @($Roots); & $Java $args`).
- **The compile jar is stubs**: `javap -c` shows signatures but no bytecode, so which coordinates an event getter
  returns can't be read offline. Design so either answer works, and log the values on the first live use.
- **Text entry**: Bitwig's field `eeb` binds to a `JW` string value; no settable 6.1.7 implementation has been found
  yet (plugin-panels' examples are 6.1.4 names, display-only). M2 names copies `<name> 2`, `<name> 3`… instead.
- **A missing registration passes every offline check.** Live test 2 had no panel button: Bitwig's log said
  `[panel-management-framework] views: 0`. `mod.json` had no Panels registration because a PowerShell multi-line
  `.Replace` with LF newlines matched nothing in the CRLF file, and I had only checked that the JSON still parsed.
  `build.ps1` now fails when a `package/*.properties` descriptor isn't registered or a file resource is missing.
  Edit manifests with the Edit tool, and after an install check the framework's count line in
  `%LOCALAPPDATA%\Bitwig Studio\BitwigStudio.log`.
- **Test folders persist between runs**: tests that count files (the `<name> N` naming) must clear their folder first.
- **Research sites blocked**: the fetch proxy refuses vital.audio, forum.vital.audio, davidmvogel.com (Vital docs
  mirror) and carvetoy.online. doc.carvetoy.online and databroth.com load.
