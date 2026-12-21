# Docs: start here

Everything we have learned building EB devices and Patchbay mods, arranged by what you are about to do. Read the row
for your task before you design anything: most problems in this project have been solved once already, here or in
someone else's repository, and copying the proven way is faster than inventing a new one.

## Before you start any task

1. Find your task below and read what it points to.
2. Check [solved-problems.md](solved-problems.md): if the problem is listed, copy that solution and cite where it came
   from (in the code comment and the commit message).
3. Not listed? Look at how other people's devices and mods do it before designing your own:
   [sources.json](sources.json) and [example mods and devices.MD](example%20mods%20and%20devices.MD) list the
   repositories (read them with `gh api` or a shallow clone outside this repository). Then add what you find to
   solved-problems.md.
4. Read the project's own `NOTES.md` (each mod has one) for its status and its gotchas.

## By task

| You are about to… | Read |
|---|---|
| Start a new mod or device | The `new-patchbay-project` skill ("let's make a new Patchbay device that …"), which follows [new-project.md](new-project.md); [contracts.md](contracts.md) if it works with an existing mod or device |
| Build a mod's panel, window or Inspector UI | [bitwig-ui-cheatsheet.md](bitwig-ui-cheatsheet.md) (with the **size budget**), [kb/03 Interface design](kb/03-interface-design-and-ui.md) |
| Hook Bitwig (Java) | [field notes: The mod](building-bitwig-devices-and-mods.md#the-mod-java-hooks), [kb/05 Mod hooks](kb/05-mod-hooks-and-internals.md) |
| Change a device's document graph, FX slots, latency or parameters | [solved-problems: document, parameters and latency](solved-problems.md#devices-document-parameters-and-latency), then [field notes: Device documents](building-bitwig-devices-and-mods.md#device-documents-bwdevice) and [kb/04 Nitro & DSP](kb/04-nitro-and-dsp.md) |
| Lay out or restyle a device panel or display (the EB hardware look, meters, spectra) | [field notes: Design and UX that worked](building-bitwig-devices-and-mods.md#design-and-ux-that-worked), [solved-problems: panels and displays](solved-problems.md#devices-panels-and-displays), [SkSL](building-bitwig-devices-and-mods.md#sksl-display-shaders) |
| Rename or remove a parameter of a device that a mod drives | [contracts.md](contracts.md) and [field notes: Mods and devices reach different Bitwig versions](building-bitwig-devices-and-mods.md#mods-and-devices-reach-different-bitwig-versions) |
| Write Nitro DSP or a display shader | [solved-problems: DSP](solved-problems.md#devices-dsp), [field notes: Nitro DSP](building-bitwig-devices-and-mods.md#nitro-dsp), [SkSL](building-bitwig-devices-and-mods.md#sksl-display-shaders); read how Bitwig's own module does it (bitwig-nitro-tools, same section); model the DSP in Python first |
| Make presets, default presets, embedded files, F1 help | [solved-problems.md: Presets and help](solved-problems.md#presets-defaults-and-help) |
| Exchange data between a mod and a device (wavetables, conventions) | [contracts.md](contracts.md) |
| Check a build before asking for a Bitwig test | `sh tools/check-offline.sh <mod-id>` (`--install` to install it); [field notes: Rules for the agent](building-bitwig-devices-and-mods.md#rules-for-the-agent), [kb/06 Testing](kb/06-testing-and-verification.md) |
| Port to another Bitwig build or check Windows | [field notes: Windows and other Bitwig builds](building-bitwig-devices-and-mods.md#windows-and-other-bitwig-builds), [kb/07 Cross-platform](kb/07-cross-platform-compatibility.md) |
| Release a mod or a device | [RELEASING.md](RELEASING.md), step by step (its last step feeds lessons back here) |

## What's in this folder

| File | What it is | Kept up to date? |
|---|---|---|
| [building-bitwig-devices-and-mods.md](building-bitwig-devices-and-mods.md) | The field notes: rules for the agent and every gotcha, by area. | Yes: add new gotchas here. |
| [solved-problems.md](solved-problems.md) | One line per solved problem: where the working solution is. Sections: mods (talking to Bitwig, panel UI), devices (document, DSP, panels and displays), Grid modules, presets and help, wavetables, testing. | Yes: add every new solution. |
| [bitwig-ui-cheatsheet.md](bitwig-ui-cheatsheet.md) | Building panel UI from Bitwig's widgets, and the size budget. | Yes. |
| [contracts.md](contracts.md) | Conventions that two projects must agree on. | Yes: change both sides together. |
| [RELEASING.md](RELEASING.md) | The release procedure. | Yes. |
| [kb/](kb/README.md) | A structured summary of the field notes and the official guides, written 2026-12-08. | No: a snapshot. Where it and the field notes disagree, the field notes win. |
| [sources.json](sources.json), [example mods and devices.MD](example%20mods%20and%20devices.MD) | Other people's repositories to learn from. | Add good finds. |
| [new-project.md](new-project.md) | The checklist for a new mod or device; the `new-patchbay-project` skill follows it. | Yes. |
| [briefs/](briefs/) | The original design briefs (Clip Panel, WigTable). | No: history. |
| [archive/](archive/) | Finished one-off documents (the 2026-12-09 audit). | No: history. |

## Keeping it useful

- **Which file** for which lesson: [RELEASING.md: Lessons](RELEASING.md#lessons) lists them.
- **Write lessons where the next project will find them.** A gotcha that only matters to one mod goes in its
  `NOTES.md`; anything another mod or device could hit goes here (field notes, solved-problems, cheat sheet,
  contracts). When in doubt, put it here and link to it from the NOTES.
- **Name the place, not just the trick.** Bitwig's internal names change with every build and platform; a line that
  points to the file that uses them (`wigtable/src/.../Dropdown.java`) stays true.
- **Date what was verified** and on which Bitwig ("macOS 6.1.10, 2026-12-14").
- **The agent's private memory is not a substitute.** It is per machine and per user; if a lesson is worth keeping,
  it belongs in this folder.
