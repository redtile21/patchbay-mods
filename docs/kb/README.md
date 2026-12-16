# Bitwig Devices & Patchbay Mods — Local Knowledge Base

> **A summary, written 2026-12-08, not kept up to date.** Start from the task index, [docs/README.md](../README.md).
> Where this summary and the field notes or [solved-problems.md](../solved-problems.md) disagree, they win.

A structured reference for designing, building, testing, and publishing native Bitwig Studio devices (`.bwdevice`, `.bwmodulator`, `.bwmodule`) and [Patchbay (BML)](https://github.com/shaboogen-dev/Patchbay) mods.

Synthesized from:
- Local field notes: [building-bitwig-devices-and-mods.md](../building-bitwig-devices-and-mods.md)
- Patchbay (BML) official SDK (`docs/sdk/`)
- [bitwig-devices-blueprint](https://github.com/polarity/bitwig-devices-blueprint) & [bitwig-nitro-tools](https://github.com/blakebratcher/bitwig-nitro-tools) (Nitro decrypt/decompile toolkit; the blueprint copies its AST library)
- [Patchbay Launcher PUBLISHING.md](https://github.com/arius77R/patchbay-launcher/blob/main/docs/PUBLISHING.md)
- Community repositories cataloged in [sources.json](../sources.json)

## Guides

| # | Guide | What it covers |
|---|---|---|
| 01 | [Approaches & Architecture](01-approaches-and-architecture.md) | Choosing between native devices, modulators, Grid modules, Patchbay mods, hybrid container+mod designs, and themes; Patchbay's 10 frameworks; ecosystem examples. |
| 02 | [Project Setup & Structure](02-project-setup-and-structure.md) | Repository layouts for mods and devices, required toolchains (JDK, Python, Rust, Skia), build scripts, and repo hygiene rules. |
| 03 | [Interface Design & UI](03-interface-design-and-ui.md) | Native device panels, grid units, widgets, reactive expressions, F1 help, SkSL display shaders, Inspector blocks, Panels, and custom resizable mod windows. |
| 04 | [Nitro & DSP](04-nitro-and-dsp.md) | `.bwdevice` document graph rules, Nitro language traps & built-ins, core port limits, oversampling/anti-aliasing, automation via container devices, and offline Python DSP modeling. |
| 05 | [Mod Hooks & Internals](05-mod-hooks-and-internals.md) | Reading `bitwig.jar` safely, `@Hook` and `@AddField` mechanics, avoiding `REPLACE_INVOKE` overlaps, safe document mutation, undo, and custom project persistence. |
| 06 | [Testing & Verification](06-testing-and-verification.md) | Offline-first workflow (`PREPARE_OK`, `device_preflight.py`, `skia-python`, NumPy DSP), multi-mod conflict testing, live Bitwig test checklists, and reading logs. |
| 07 | [Cross-Platform & Version Compatibility](07-cross-platform-compatibility.md) | Patchbay map packs, `built_against` reference builds (6.1.3/6.1.4), `retarget-mod.py` workflow, translation-safe Java rules, OS path quirks, and 6.1.3–6.1.4 vs 6.1.7+ Nitro formats. |
| 08 | [Publishing & Patchbay Launcher](08-publishing-and-launcher.md) | Exact rules for Patchbay Launcher discovery, mod ZIPs, category prefixes, `requires`, device `Bitwig-*` folders, README tables, `previews/`, `withdrawn.json`, and release checklists. |

## Starting a New Project

- Use [NEW-PROJECT-PROMPT.md](../NEW-PROJECT-PROMPT.md) as a ready-made starter prompt for an AI coding agent.
- Always pair these guides with [building-bitwig-devices-and-mods.md](../building-bitwig-devices-and-mods.md) for ongoing project-specific gotchas.
