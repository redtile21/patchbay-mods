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
- **Research sites blocked**: the fetch proxy refuses vital.audio, forum.vital.audio, davidmvogel.com (Vital docs
  mirror) and carvetoy.online. doc.carvetoy.online and databroth.com load.
