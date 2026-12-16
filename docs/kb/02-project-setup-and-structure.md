# 02 — Project Setup, Toolchains & Repository Structure

A clean repository structure makes offline builds reproducible, prevents accidental commits of proprietary Bitwig files, and ensures compatibility with **Patchbay Launcher**.

## 1. Repository Layouts

### A. Patchbay Mod Repository (Single or Multi-Mod)
Patchbay Launcher requires each mod's manifest at `<mod-id>/mod.json` at the **top level** of the repository on the default branch. Never nest a mod inside `project/mod/` if you want Launcher discovery.

```text
my-bitwig-mods/
├── README.md                  # Overview table of mods
├── LICENSE                    # e.g., MIT (covers your code only)
├── .gitignore                 # Ignore build/, out/, build-cache/, Bitwig JARs
├── retarget-mod.py            # Optional: retarget macOS 6.1.10 -> Windows 6.1.4
├── package-mod.sh             # Builds & zips <mod-id>-<version>.zip with SHA256SUMS.txt
└── <mod-id>/                  # Folder name MUST equal mod.id
    ├── mod.json               # Source manifest (and/or synced with packaged metadata)
    ├── build.json             # Compiler release & framework dependencies
    ├── build.sh               # Local build script (or use BML/tools/build_mod.py)
    ├── finish_manifest.py     # Merges modkit hooks.json into out/<mod-id>/mod.json
    ├── README.md              # Shipped inside ZIP and shown in Patchbay's reader
    ├── images/                # PNG, JPEG, or GIF referenced by README.md
    ├── package/               # Static files copied verbatim to mod root
    │   ├── actions.properties
    │   ├── preferences.properties
    │   ├── inspector-blocks.properties
    │   └── icons/
    │       └── my-icon.svg    # 21x21 SVG, black on transparent
    ├── src/                   # Java sources in your own package (never com.bitwig.*)
    │   └── dev/yourname/mymod/
    └── releases/              # Optional local staging (or attach directly to GitHub Releases)
```

**`build.json` example:**
```json
{
  "release": 21,
  "kit": true,
  "classpath_mods": [
    "action-menu-composition-framework@0.8.0-dev.1",
    "preferences-composition-framework@1.0.0",
    "notifications-framework@0.3.0-dev.1"
  ]
}
```

### B. Native Device Repository (`.bwdevice`, `.bwmodulator`, `.bwmodule`)
Keep both your **sources** and your **built binaries** in your own repository — never leave your only source files untracked inside a checkout of `bitwig-devices-blueprint`.

```text
my-bitwig-devices/
├── README.md                  # MUST contain a 4-column table matching exact filenames
├── previews/                  # Top-level PNGs named <lowercase-hyphenated-filename>.png
│   └── my-device.png
├── Bitwig-6.1.3-6.1.4/        # Optional: uncompressed Nitro builds for 6.1.3–6.1.4
│   └── My Device.bwdevice
├── Bitwig-6.1.7/              # Compressed (raw DEFLATE) Nitro builds for 6.1.7+
│   ├── My Device.bwdevice
│   └── resources/             # Optional help sidecars for Grid modules
│       └── My Module/
│           └── resources.properties
├── devices/                   # Your authored Python, Nitro, and SkSL sources
│   ├── common/                # Shared glyphs, shaders, filter generators
│   └── my-device/
│       ├── bitwig-project.json
│       ├── build.py
│       ├── document.py
│       ├── dsp.nitro
│       └── panel.sksl
├── presets/                   # Default presets (including Remote Control pages)
└── build-devices.sh           # Syncs devices/ -> blueprint checkout, builds with --out back here
```

> **Tip (`build-devices.sh` safety check):** Have your build script compare your repo's `devices/` against the blueprint checkout and **stop** if the checkout was edited directly (offering `--pull` or `--push`). That prevents silent overwrites.

> **Combined Mods + Devices Repo:** You can host both in one repository (as `bo3k/bo-bitwig` does), provided `<mod-id>/mod.json` stays at the top level for mods and the root `README.md` table + `previews/` follow the device rules. Never attach a devices-only ZIP to a mods GitHub Release (the Launcher will try to parse it as a mod).

## 2. Choosing a Device Build Toolchain

There are two proven Python toolchains for authoring `.bwdevice` files:

1. **[polarity/bitwig-devices-blueprint](https://github.com/polarity/bitwig-devices-blueprint)** (recommended for full preflight & 6.1.7 support):
   - Uses Python scripts to build the serialized document JSON, Rust `bwmodule-parser` (`tools/document_codec`) to serialize/deserialize `.bwdevice`, Bitwig's own compiler bridge to precompile Nitro (uncompressed for 6.1.3–6.1.4, raw DEFLATE for 6.1.7+), and `skia-python` to validate SkSL shaders.
   - Includes `scripts/device_preflight.py` and `scripts/modulator_preflight.py` which catch ABI, Nitro, and panel mismatches offline.
2. **[bo3k/bo-bitwig](https://github.com/bo3k/bo-bitwig) `tools/device-gen`** (source-embedded Nitro):
   - Embeds Nitro **source text** in the device instead of a precompiled AST (`is_code_storage_binary_ast = false`); Bitwig compiles the Nitro source on load. `nitro_text.py` converts its `.nitro` files to the syntax Bitwig's parser wants (`component` not `struct`, `audio_inport f32<2> in;`, initial values on `value_outport`, no exponent literals).
   - Builds on the AST library of [blakebratcher/bitwig-nitro-tools](https://github.com/blakebratcher/bitwig-nitro-tools) (`serialize_nitrobin`, `nitroc.py`).
   - **Advantage:** A single `.bwdevice` with embedded Nitro source loads on both 6.1.4 and 6.1.7 without needing separate version folders.
   - **Tradeoff:** No offline semantic/LLVM preflight gate against Bitwig's compiler unless you add one; errors only appear in `BitwigStudio.log` on load.

> **What bitwig-nitro-tools is:** not a device builder but an offline reverse-engineering toolkit for Nitro: it decrypts Bitwig's `nitro-image` with keys from your own install, decompiles every native device and Grid module to readable Nitro, and parses and writes `.nitrobin`. The blueprint's `tools/nitro_ast` is a copy of its AST library (byte-identical except `paths.py`, checked 2026-12-16). Use the full toolkit to read Bitwig's own DSP before designing ours: see the field notes, [Reading Bitwig's own DSP](../building-bitwig-devices-and-mods.md#nitro-dsp).

## 3. Required Toolchains

### For Patchbay Mods
| Tool | Requirement | Notes |
|---|---|---|
| **JDK** | JDK 25 (compiling with `javac --release 21`) | Patchbay officially uses JDK 25.0.4.1 / 25.0.5+. |
| **Patchbay (BML) install** | Latest release (`modkit/bml-modkit.jar`, `modkit/bml-api.jar`, `mods/<framework>/helper.jar`, `maps/`) | Never ship `bml-api.jar` inside your mod; BML provides it at runtime. |
| **Bitwig Studio JARs** | Local `bitwig.jar` and `libs.jar` matching your compile target | Windows: `C:\Program Files\Bitwig Studio\bin\`; macOS: `/Applications/Bitwig Studio.app/Contents/Java/`; Linux: `/opt/bitwig-studio/bin/`. |
| **Python 3** | Python 3.10+ | Used by `finish_manifest.py`, `retarget-mod.py`, `jarsearch.py`, `mod_uses.py`. |

### For Native Devices (`bitwig-devices-blueprint`)
| Tool | Requirement | Notes |
|---|---|---|
| **Python** | Python 3.12 (64-bit) with `.venv` or `uv` | Installs `tools/nitro_ast` and preflight requirements (`skia-python`, `numpy`, etc.). |
| **Rust** | Rust 1.85+ with Cargo (`edition = "2024"`) | Builds `tools/document_codec` (`bwmodule-parser`). |
| **JDK** | JDK 17+ (`javac` on `PATH`) | Builds local host compiler bridge against your Bitwig JARs. |

## 4. One-Time Setup Snippets

### Mod Compile JAR (once per Bitwig version)
The compile jar moves Bitwig's unnamed-package obfuscated classes into `bitwig.obf.*`, makes all members public, and strips method bodies:

```powershell
# Windows (PowerShell)
java -jar "$Kit\bml-modkit.jar" compile-jar "C:\Program Files\Bitwig Studio\bin\bitwig.jar" ".\build-cache\bitwig-compile.jar"
```
```bash
# macOS / Linux
java -jar "$KIT/bml-modkit.jar" compile-jar "/Applications/Bitwig Studio.app/Contents/Java/bitwig.jar" "./build-cache/bitwig-compile.jar"
```

### Blueprint Device Toolchain (Windows PowerShell)
```powershell
uv venv --seed --python 3.12 .venv
$python = '.\.venv\Scripts\python.exe'
& $python -m pip install --no-deps -e tools/nitro_ast
.\scripts\setup-preflight.ps1
$bitwig = 'C:\Program Files\Bitwig Studio'
& $python scripts/build-local-host-tools.py `
  --profile-id "windows-x86_64-bitwig-6.1.7" `
  --jar (Join-Path $bitwig 'bin\bitwig.jar') `
  --libs (Join-Path $bitwig 'bin\libs.jar') `
  --java (Join-Path $bitwig 'jre\bin\java.exe') `
  --javac (Get-Command javac -CommandType Application).Source
```

## 5. Repository Hygiene & Legal Boundaries

- **Never commit or distribute Bitwig's files:** no `bitwig.jar`, `libs.jar`, `bitwig-compile.jar`, factory `.bwdevice` files, decrypted DSP, decompiled source, or copied Bitwig SVG icons.
- **Never edit Bitwig's installation on disk.** Patchbay verifies `bitwig.jar`'s SHA-256 and refuses to load if it has been modified.
- **Keep scratch dumps out of the repository.** Bytecode dumps, probe scripts, and unpacked jars belong in an ignored temp folder outside your mod directory (large scratch folders cause recursive search/build timeouts).
- **Use your own Java package** (e.g., `dev.yourname.mymod` or `io.github.you.mymod`). BML rejects helper jars that shadow Bitwig packages.
- **Always ship mod source in release ZIPs:** include `src/`, `build.json`, `README.md`, referenced `images/`, `package/` contents, `uses.tsv` (when available), and `SHA256SUMS.txt`.
