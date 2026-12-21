# Starting a new mod or device

The checklist for setting up a new project, from idea to first build. The `new-patchbay-project` skill
(`.claude/skills/new-patchbay-project/`) follows it; you can follow it by hand too. Read [README.md](README.md) first.

## 1. What kind of project is it?

| The idea needs… | Make | Where |
|---|---|---|
| Audio or MIDI processing, a sound, a display of the signal | a **device** (Nitro, `.bwdevice`) | `~/dev/Patchbay-devices/EB <Name>/` |
| Changes to Bitwig's own UI, actions, menus, files, projects | a **mod** (Java hooks) | `~/dev/patchbay-mods/<mod-id>/` |
| A device plus UI a device can't have (dropdowns that drive other devices, windows, file access) | **both**: the device, and a companion mod | as above; write the link in [contracts.md](contracts.md) |
| Editing data a device reads (wavetables, presets) | a **mod** that writes files, with a contract | as above |

Read [kb/01 Approaches](kb/01-approaches-and-architecture.md) when it isn't clear. A device can't run Java; a mod
can't process audio.

## 2. Research before designing

1. [solved-problems.md](solved-problems.md): which parts are already solved, and where.
2. Our own projects: the closest existing mod or device is the template (table below).
3. Other people's: the repositories in [sources.json](sources.json) and the Launcher's catalog
   ([arius77R/bitwig-mods-list](https://github.com/arius77R/bitwig-mods-list) `catalog.json`). Is there already a mod
   or device that does this? Read their code with `gh api` or a shallow clone into `~/dev/_scratch/`, never into our
   repositories. Useful commands:
   - a repository's file list: `gh api 'repos/<owner>/<repo>/git/trees/HEAD?recursive=1' -q '.tree[].path'`
     (quote the URL: zsh reads `?` as a glob);
   - a file: `gh api 'repos/<owner>/<repo>/contents/<path>' -q .content | base64 -d`;
   - its device list and descriptions: most device repositories have a README table, like ours.
4. Bitwig's own devices: what does Bitwig already offer, and how does it name and lay out the same controls? For
   DSP, read how Bitwig's own module does it with bitwig-nitro-tools (`~/dev/_scratch/nitro-corpus-<version>/src/filter/GrandLPF.nitro`; set-up and
   rules in [field notes: Reading Bitwig's own DSP](building-bitwig-devices-and-mods.md#nitro-dsp)): note the
   technique and cite it, and keep the decompiled text out of our repositories.

Write what you found into the design doc ([step 5](#5-before-writing-code)): for each part, the pattern copied
and where from. Add every useful find to [solved-problems.md](solved-problems.md), so the next project doesn't search
again.

## 3. Names

- **Mod:** id in kebab-case (`save-new-version`); `mod.name` is `Category: Name` with exactly one category from the
  Launcher's list ([RELEASING.md](RELEASING.md), "Mod names"); author `redtile21`; Java package
  `dev.redtile21.<idnodashes>` (older mods use `dev.local.*`; new ones don't).
- **Device:** `EB <Name>` with a space; creator `Elodea Blackstar`; a new UUID (`source/meta.py`, as EB WaveFilter's),
  kept for every later version.
- Check the name isn't taken in the Launcher's catalog or by a Bitwig device.

## 4. Scaffold

Copy the closest existing project, then rename. Don't start from an empty folder: the build scripts carry fixes.

### A mod

Closest templates: `save-new-version` (actions and settings only, smallest), `default-tracks` (actions, settings, a
folder picker), `arrangements` (an Inspector block, project data), `wigtable` (a panel, painted widgets, files,
devices).

```text
patchbay-mods/<mod-id>/
  mod.json            id, name, version 0.1.0-dev.1, author, description, registrations, requires (min versions
                      from the template), built_against windows 6.1.4 x64 (retarget-mod.py fills in the rest)
  build.json          release, kit, classpath_mods: the frameworks the mod compiles against
  build.sh            copied; change the output name and the framework jars on the class path
  finish_manifest.py  copied unchanged
  package/            the frameworks' descriptors (actions.properties, preferences.properties, …)
  src/dev/redtile21/<pkg>/   Names.java (copied), the mod's classes
  README.md           what it does, how to use it, install (the Launcher shows it)
  NOTES.md            status by date, gotchas; first entry: the design and its sources
```

Then:

1. `sh tools/check-offline.sh <mod-id>` must end in `CHECK_OFFLINE_OK` with an empty mod (one action that logs).
2. A row in the root `README.md` table (`check-launcher.py` finds mods by their `mod.json`; nothing to register).
3. Branch `<mod-id>-0.1.0`; commit only when the user asks.

**First live test of a mod the Launcher doesn't know yet:** `sh package-mod.sh <mod-id>` and add the ZIP in Patchbay
under **Mods > Add Mod…** (don't unpack it). Whether the Launcher keeps a mod it has no catalog entry for across its
own restart hasn't been checked; record the answer here the first time.

### A device

Target **Bitwig 6.1.10** (`Bitwig-6.1.10/`, the blueprint's `macos-arm64-bitwig-6.1.10` inputs) unless the user
asks otherwise. Older Bitwigs then get nothing (or an older folder's version): say so in the README, and if a mod
drives the device, its parameter identifiers are a contract from the first release
([field notes](building-bitwig-devices-and-mods.md#mods-and-devices-reach-different-bitwig-versions)).

**The look:** EB devices since 1.0 wear the hardware faceplate (`patchbay-mods/channel-strip/devices/common/retro.py`;
EB Enhance's `source/build.py` uses it outside the strip). Ask the user whether a new device does; the layout rules are in
the field notes' [Design and UX that worked](building-bitwig-devices-and-mods.md#design-and-ux-that-worked).

Closest templates: `EB WaveFilter` (presets with packed files, F1 help via `help.py`, an FX slot, a wavetable, a
`probe/` folder), `EB Enhance` (multiband DSP, oversampling, Nitro generated from Python by `gen.py`/`modes.py`: copy
that only if the device has modes that share code; also the example of the hardware look in its own project). Take `build.sh` and `presets/` from EB WaveFilter, the newer of the two. EB BlackStrip's units
(`patchbay-mods/channel-strip/devices/`) show small single-purpose units, but new devices don't go there.

```text
Patchbay-devices/EB <Name>/
  DESIGN.md         goal, controls, DSP, panel; every decision with its source; revisions by date
  README.md         the user guide: controls, presets, install
  build.sh          copied from EB WaveFilter; change NAME and the staging folder (devices/<short-name>)
  source/           spec.py (parameters, revision), meta.py (UUID, names), make_project.py, build.py,
                    <name>.nitro, panel.sksl, ref.py (the DSP in NumPy), test_dsp.py (tests ref.py)
  presets/          make_presets.py, templates/ (a preset saved from Bitwig), the presets
```

Then:

1. Build tools: a checkout of [polarity/bitwig-devices-blueprint](https://github.com/polarity/bitwig-devices-blueprint)
   at `~/dev/bitwig-devices-blueprint` with its `.venv` and `local/host-tools/macos-arm64-bitwig-6.1.10/`; the EB
   unit framework in it (`sh patchbay-mods/channel-strip/build-devices.sh` once).
2. The DSP in `ref.py` first, tested by `test_dsp.py` (levels, response, aliasing, extremes), before any Nitro.
3. `sh "EB <Name>/build.sh"` must end in `BUILD_OK`, and the blueprint's preflight must PASS. A device built from
   EB WaveFilter selects the `source-document` profile, so its preflight is `modulator_preflight.py`, run in the
   blueprint checkout on the staged copy:
   `.venv/bin/python scripts/modulator_preflight.py devices/<short-name> --project-file devices/<short-name>/bitwig-project.json --compiler-inputs local/host-tools/macos-arm64-bitwig-6.1.10/compiler-inputs.json`
   (`device_preflight.py` refuses that profile).
   Expect one advisory warning, NITRO007, for any Nitro with state arrays: this script reads the `recallSafety`
   contract only for `grid-module` projects, so a device's contract is never seen (EB WaveFilter and EB TableShaper
   both show it). Guard the arrays with the canary anyway.
   - **Copying EB WaveFilter's safety saturator:** its knee is −6 dBFS, right for a filter's resonance, wrong for
     anything whose clean signal runs to 0 dBFS (a shaper): EB TableShaper moves the knee to 0 dBFS.
4. `sh "EB <Name>/build.sh" --install` puts it in `~/dev/_scratch/eb-test-devices` (a folder in Patchbay's Device
   Folders) for live tests; insert a fresh copy each time (saved projects keep the old one).
5. Branch `eb-<name>` in Patchbay-devices; commit only when the user asks.

## 5. Before writing code

- The design doc (`NOTES.md` for a mod, `DESIGN.md` for a device) lists the features, the controls or UI, and for
  each part the pattern it copies and where from, with the field-notes gotchas that apply to it. Also: the look
  (hardware faceplate or plain), the Bitwig versions it serves, and which parameter identifiers other projects read. Panels: the [size budget](bitwig-ui-cheatsheet.md#the-size-budget).
- The user approves the design. Then milestones: the smallest thing that loads in Bitwig first, one live test per
  milestone, each with a specific thing to try and a screenshot to send.
- **Anything nobody has done before goes first, as a probe**: a throwaway device or mod that tests only that (does a
  momentary button work in a Nitro device? does Bitwig compensate this latency?). EB WaveFilter's `probe/` folder is
  the precedent. Don't build the rest of the device on an untested assumption.
