# 06 — Offline Preflight, Automated Testing & Live Bitwig Verification

Every live test in Bitwig costs a full restart and manual inspection. **Run every possible check offline first**, and make every live test specific, minimal, and measurable.

---

## 1. Offline Checks for Patchbay Mods

### A. Run Patchbay Preparation Offline (`PREPARE_OK`)
Always run Patchbay's preparer against the exact set of mods the user loads:

```bash
# macOS / Linux (from Patchbay folder, or a temp copy of it)
BML_MOD_SELECTION_ACTIVE=1 BML_ENABLED_MODS_FILE="$PWD/state/launch-enabled-mods.txt" \
  sh loader/prepare-mod.sh "/Applications/Bitwig Studio.app/Contents/Java" "$PWD/mods"
```
```powershell
# Windows (PowerShell)
& '<BML>\loader\prepare-mod.cmd' 'C:\Program Files\Bitwig Studio\bin' 'C:\work\check-mods'
```

- **Must end with `PREPARE_OK`** and exit code `0`. A `DEEP_VERIFY_FAIL` means Bitwig will refuse to start.
- **Don't touch your active Launcher install during dry runs:** `prepare-mod.sh` writes into `loader/mod-runtime/` of whichever Patchbay folder you run it from. Copy the install to a temp directory to test cleanly.
- **Inspect the Prepare Reports (`loader/mod-runtime/`):**
  - `target-resolution.tsv`: every target must be **`MAPPED`** (no `UNMAPPED` rows).
  - `helper-remap-<mod-id>.txt`: **zero `WARNING` lines** and zero `runtime_reflection_bridge_calls` (a reflection bridge means your code looked up Bitwig names as strings).
  - `helper-linkage-preflight.tsv` & `resource-resolution.tsv`: zero missing classes or resources.
  - If using `@AddField`, run `javap -p` on the target class inside `loader/mod-runtime/deep-verify-replacements.jar` to confirm your field was actually injected.

### B. Multi-Version & Multi-Mod Conflict Checks
- **Version coverage (`mod_uses.py`):** In a BML workspace, generate `uses.tsv` from `helper.jar` and verify `USES_OK` against every target map pack (`6.0` through `6.1.7`, Windows/macOS/Linux).
- **Companion-mod conflict check:** If your mod adds document fields or hooks shared UI builders, prepare your ZIP **together with** popular community mods (e.g., *Lock States*, all 10 official frameworks, or the user's real `launch-enabled-mods.txt` / `session.json` selection) to catch `Unsafe REPLACE_INVOKE overlap` before shipping.
- **Packaged-bytecode assertions:** For subtle bugs that pass `PREPARE_OK` (like wrong native dialog overloads or logical vs. pixel getters), write a small Python/javap regression test that inspects the packaged `helper.jar` and verify it fails on the buggy ZIP and passes on the fixed ZIP.

---

## 2. Offline Checks for Native Devices

Before copying a `.bwdevice`, `.bwmodulator`, or `.bwmodule` into Patchbay:

1. **Preflight Gate (`bitwig-devices-blueprint`):**
   - Audio FX / Note FX / Instrument: `scripts/device_preflight.py <workspace> --compiler-inputs <inputs>`
   - Modulator / Container / Grid Module: `scripts/modulator_preflight.py <workspace> --compiler-inputs <inputs>`
   - Require `PASS (ready-for-controlled-host-test)` and verify the built file's SHA-256 matches `report.json`'s `artifactSha256`.
   - Note what it checks: deterministic double-build, document codec round-trip (`bwmodule-parser to-json`), Nitro syntax + semantic/LLVM IR (on Windows 6.1.3/6.1.7; other platforms skip semantic probe with `NITRO026`), port/ABI contracts (`ABI035`), panel bindings (`PANEL014`, `PANEL021`), and local Skia shader compilation.
2. **Offline Shader PNG Renders (`skia-python`):**
   - Compile each changed `.sksl` with `skia.RuntimeEffect.MakeForShader(src)` and `skia.RuntimeShaderBuilder`, feed synthetic `audioLow`/`audioMedium`/`audioHigh` test values, render to PNG, and **visually inspect** every glyph, meter bar, and curve.
3. **Offline Python/NumPy DSP Model:**
   - Verify frequency response, gain accuracy, peak levels at extreme drive, aliasing spectrum, DC offset, and dry/wet phase alignment.
4. **Offline LLVM DSP Tests (`preflight.dspTest`):**
   - Where supported, run automated unit tests directly against emitted LLVM IR.

---

## 3. Live Bitwig Testing Protocol

### Before Launching Bitwig
- **Confirm which Patchbay install runs Bitwig!** Patchbay Launcher keeps its own installs (e.g., macOS `~/Library/Application Support/PatchbayLauncher/installs/BML-<version>-macos/mods/`), separate from any standalone BML folder you unpacked. Check running processes (`ps` / Task Manager) and install test builds into **that** `mods/` folder.
- **One Device Folder Per Bitwig Version:** `Framework: Nitro Devices` scans recursively. Never point it at a repo root containing both `Bitwig-6.1.3-6.1.4/` and `Bitwig-6.1.7/` (duplicate UUIDs conflict).
- **Mods Load Only at Startup:** Never read logs for a mod edit until Bitwig has been fully restarted through Patchbay.
- **Saved Projects Embed Old Device Copies:** After rebuilding a `.bwdevice`, an existing project still runs the old embedded copy until you **insert a fresh instance from the browser** (bumping `revision` helps Bitwig recognize updates).

### Where to Read Logs
| OS | Bitwig Log Path |
|---|---|
| **Windows** | `%LOCALAPPDATA%\Bitwig Studio\BitwigStudio.log` |
| **macOS** | `~/Library/Logs/Bitwig/BitwigStudio.log` |
| **Linux** | `~/.BitwigStudio/log/BitwigStudio.log` |

- Mod log lines from `MOD.log(...)` are prefixed with `[<mod-id>]`.
- In a Patchbay **Debug** launch, mod logs also appear in `<BML>/sessions/<session>/traces/mod.log`.
- **Nitro compile errors appear ONLY in `BitwigStudio.log`** — a device with a Nitro error silently passes no audio.

### Live Verification Checklist (Devices)
1. **Browser & Insertion:** Device appears in browser, inserts cleanly with zero log errors.
2. **Audio Math (Distinct L/R Signal):** Feed a known stereo test tone (e.g., 440 Hz @ 0.75 peak L, 660 Hz @ 0.25 peak R). Measure endpoints (`0.0`, `1.0`) and a fractional setting (`0.5` → −6.02 dB).
3. **GUI & Scaling:** Drag every knob, double-click to reset, test toggles/choosers, verify shader displays react distinctly to L and R, and re-check at **two UI scales** (e.g., 100% and 125%/150%).
4. **Cold Project Recall:** Set non-default parameter values, save project, **close Bitwig completely**, relaunch through Patchbay, reopen project, and measure audio **before touching any control**.
5. **F1 Help & Presets:** Select device, press F1, compare callouts against a native device (e.g., *Compressor+*).

### Live Verification Checklist (Mods)
1. **Hook Execution:** Confirm one-shot probe logged on the intended user action, then remove the probe.
2. **Undo / Redo:** Perform edit → `Undo` → `Redo` → verify state and no double-application or Undo spam.
3. **Window Resize & Lifetime:** Open normal, maximize, restore (check rightmost controls/axes), scroll long lists, delete target device while window is open, and close project while window is open (zero crashes).
4. **Save & Reopen (Without Opening Mod UI First):** Edit a bound device immediately after reopening a saved project to verify document-load initialization works independently of opening the mod window.

### Automated Live Testing Tools in the Ecosystem
- `polarity/bitwig-mods` → **Agent Bridge**: local CLI/MCP bridge to inspect and drive a running Bitwig project.
- `fatyzzz/fatyzzz-tools` → **fatyzzz Devtools**: local scripted test driver for automated Bitwig UI/audio tests.
