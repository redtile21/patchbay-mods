# 07 — Cross-Platform (macOS / Windows / Linux) & Multi-Version Compatibility

A single Patchbay mod ZIP is expected to work across **Windows, macOS, and Linux** and across **Bitwig 6.0 through 6.1.7+**. Understanding how Patchbay's map packs work is essential to avoid "Not compatible with your Bitwig" errors.

---

## 1. How Patchbay Map Packs Work

Bitwig obfuscates `bitwig.jar` independently for **every release** and **every operating system**. When Patchbay prepares Bitwig:
- It reads your mod's `built_against` (`bitwig_version`, `platform`, `architecture`).
- If the installed Bitwig matches `built_against` exactly, names are used as-is.
- Otherwise, Patchbay looks up a remap in the installed Bitwig's **map pack** from `built_against` → the installed build, and rewrites all Bitwig class, method, and field names in `mod.json` and `helper.jar`.

### The Reference-Build Trap (Why 6.1.7 Mods Fail on Other OSes)
Every Patchbay map pack ships remaps **from the reference builds (6.1.3 and 6.1.4 on Windows, macOS, and Linux)** to the installed build — **not** from newer builds like `macos-6.1.7`.
- A mod whose `mod.json` says `built_against: macos 6.1.7` will **only** load on `macos 6.1.7`. On Windows 6.1.7, Patchbay Launcher reports: *"Not compatible … Patchbay's map for your Bitwig (6.1.7 · Windows) doesn't know that build."*
- Patchbay's own official frameworks declare `built_against: windows 6.1.4 x64`, which every map pack knows.

### The Retargeting Solution (`retarget-mod.py`)
If you develop on a newer build (e.g., macOS 6.1.10), you don't need to keep a Windows 6.1.4 machine just to compile. Instead, compile locally and **retarget** the built mod before packaging (see [`retarget-mod.py`](../../retarget-mod.py)):
1. Invert the map pack's `windows-6.1.4__macos-6.1.10.tsv.gz` remap (`macos-6.1.10` → `windows-6.1.4`).
2. Translate `helper.jar` using Patchbay's own `loader/tools/bitwig-helper-remapper.jar` (`HelperBytecodeRemapper`), and translate `targets`, `hooks[].bridge.descriptor`, and `fields[].descriptor` in `mod.json`.
3. Set `built_against` in `mod.json` to `windows` / `6.1.4` / `x64`.
4. **Verify strictly (fail the build if any check fails):**
   - Every Bitwig class and member in the translated `helper.jar` actually exists in `windows-6.1.4` (6.1.10-only symbols pass through unchanged in both directions, so a naive round-trip misses them).
   - Translating back with the original forward remap produces identical `javap` disassembly and signatures.
   - Zero `runtime_reflection_bridge_calls` and no injected bridge classes.
5. Run offline `prepare-mod.sh` on your Mac — Patchbay translates the `windows-6.1.4` mod back to `macos-6.1.10` and every target must report `MAPPED`.

---

## 2. Rules for Java Code That Survives Cross-Platform Translation

1. **Never Look Up Bitwig Members by String Name:**
   - Forbidden: `Class.forName("dWb")`, `getDeclaredMethod("scr")`, `getField("cfM")`.
   - Strings are not translated by the remapper. Call the member directly against the compile jar so the compiler emits real constant-pool references.
   - Walking `getDeclaredFields()` / `getDeclaredMethods()` **by type** (`isAssignableFrom`) is safe because it embeds no member-name strings.
2. **Never Call `Class.getName()`, `getSimpleName()`, or `Method.getName()` on Bitwig Types (Even in Logs):**
   - Patchbay routes those calls through a runtime reflection bridge to translate names. If a retargeting step injects that bridge at build time, it translates in the **wrong direction** at load time.
   - Use `toString()` via a tiny `Names` helper for logging instead.
3. **Avoid Platform-Specific Bitwig Packages:**
   - Packages like `com.bitwig.mac_windowing_system`, `com.bitwig.win32_windowing_system`, `com.bitwig.x11_windowing_system`, and `com.bitwig.base.file_notification.*` exist on only one OS.
   - A single hook or reference to a platform-only class makes the **entire mod unavailable** on the other two operating systems. Hook Bitwig's shared cross-platform UI/event code instead (unless the mod is inherently OS-specific, like a Mac trackpad gesture mod — in which case state it clearly in the README).
4. **Handle `findSpecial` Carefully:**
   - If you use `MethodHandles.Lookup.findSpecial` with `OVERRIDE_INSTEAD`, the method name is a string: `uses.tsv` and `PREPARE_OK` cannot verify it ahead of time. Keep the lookup in its own holder class, catch `Throwable`, and test on every claimed version.

---

## 3. OS-Specific Quirks & Paths

### Standard Paths
| Item | Windows | macOS | Linux |
|---|---|---|---|
| **Bitwig JARs** | `C:\Program Files\Bitwig Studio\bin\` | `/Applications/Bitwig Studio.app/Contents/Java/` | `/opt/bitwig-studio/bin/` |
| **Bitwig Log** | `%LOCALAPPDATA%\Bitwig Studio\BitwigStudio.log` | `~/Library/Logs/Bitwig/BitwigStudio.log` | `~/.BitwigStudio/log/BitwigStudio.log` |
| **BML Settings** | `%LOCALAPPDATA%\BML` | `~/Library/Application Support/BML` | `$XDG_CONFIG_HOME/bml` or `~/.config/bml` |
| **Launcher Installs** | `%LOCALAPPDATA%\PatchbayLauncher\installs\` | `~/Library/Application Support/PatchbayLauncher/installs/` | `~/.local/share/PatchbayLauncher/installs/` |

> **Always ask BML for mod data paths** (`MOD.settings()`, `MOD.resource(id)`). Never hardcode OS paths or use Java `Preferences`.

### File Path Handling in Mods
- When scanning or copying project/sample paths (e.g., on Save As), handle **both** POSIX (`/Users/...`) and Windows (`C:\...`, `\\server\share\...`, backslash separators) paths.
- Normalize separators cleanly and guard against path-traversal (`..`) escaping the project folder.

### Shell & OS Gotchas
- **Windows PowerShell 5.1:** `>` redirection writes **UTF-16**, while Patchbay's Python tools expect **UTF-8**. Use PowerShell 7 (`pwsh`), `Set-Content -Encoding utf8`, or Python file I/O.
- **Windows Case-Insensitive Filesystem:** Never unzip `bitwig.jar` on Windows (case-colliding obfuscated classes overwrite each other).
- **Windows Classpaths:** Use Windows paths (`C:\...`, `;` separator) for `javac`/`java`, not POSIX `/c/...` Git Bash paths.
- **macOS Gatekeeper:** BML releases are unsigned; first run of a new download requires `sh <BML>/bml-ui.sh` in Terminal to clear quarantine on BML's folder.
- **Testing Honesty:** An offline retarget + macOS live test does **not** prove Windows runtime behavior (or vice versa). Always state explicitly in your README which OSes and Bitwig versions were **live-tested** vs. **checked offline only**.

---

## 4. Cross-Version Compatibility for Native Devices

- **Bitwig 6.1.3 – 6.1.4 vs. 6.1.7+:** Starting in Bitwig 6.1.7, precompiled Nitro payloads require **raw DEFLATE compression** on Windows, macOS, and Linux. Uncompressed 6.1.3/6.1.4 builds will not load in 6.1.7, and compressed 6.1.7 builds will not load in 6.1.4.
- **Two Solutions:**
  1. **Versioned folders (recommended with `bitwig-devices-blueprint`):** Ship `Bitwig-6.1.3-6.1.4/` and `Bitwig-6.1.7/` on your default branch with the same UUIDs and filenames; Patchbay Launcher automatically selects the right folder for the user's Bitwig version.
  2. **Source-embedded Nitro (as `bo3k/bo-bitwig` does, with `tools/device-gen/nitro_text.py`):** Embed plain Nitro source so Bitwig compiles on load across both 6.1.4 and 6.1.7 (tradeoff: no offline semantic/LLVM preflight).
- **Platform Independence:** A `.bwdevice` built for Bitwig 6.1.7 on one OS uses the same document and Nitro format on other OSes running 6.1.7, though live testing on both macOS and Windows is still recommended.
