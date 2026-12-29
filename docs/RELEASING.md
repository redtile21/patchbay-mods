# Releasing mods and devices

How a release is done in this project, from start to the Discord post. When the user says **"release"** (a mod, a
device, or both), do every step in the matching section below, in order, and finish with the checks. The general
Launcher rules behind these steps are in
[building-bitwig-devices-and-mods.md](building-bitwig-devices-and-mods.md#releasing) and upstream in Patchbay
Launcher's [PUBLISHING.md](https://github.com/arius77R/patchbay-launcher/blob/main/docs/PUBLISHING.md).

## Where things go

| What | Repository | Where |
| --- | --- | --- |
| A mod (Java, `mod.json`) | [redtile21/patchbay-mods](https://github.com/redtile21/patchbay-mods) (this one, topic `patchbay-mod`) | `<mod-id>/` at the top level: `mod.json`, `build.sh`, `src/`, `package/`, `README.md`, `images/`, `releases/<mod-id>-<version>.zip`. The ZIP is also attached to a GitHub release, which is what the Launcher reads. |
| A device (`.bwdevice`) | [redtile21/Patchbay-devices](https://github.com/redtile21/Patchbay-devices) (`~/dev/Patchbay-devices`, topic `patchbay-devices`) | The built file in the `Bitwig-<version>/` folder of the Bitwig it was built for (`Bitwig-6.1.10/` now; see below), a row in the root `README.md` table, `previews/<name>.png`, and a ZIP for manual install in `releases/`. No GitHub release. |
| A new device's sources | Patchbay-devices | Its own project folder, `<Device Name>/` (like `EB Enhance/`): `source/`, `build.sh`, `presets/`, `README.md`. Its `build/` is ignored. |
| EB BlackStrip's units' sources | patchbay-mods | `channel-strip/devices/` (built by `channel-strip/build-devices.sh`); only the built devices go to Patchbay-devices. Don't add new devices here. |
| A device with a companion mod | both | The mod in patchbay-mods, the devices in Patchbay-devices. Never attach a devices ZIP to a mods release: the Launcher reads it as a mod. |
| Discord post | where the release is | `<mod-id>/releases/discord-post-<version>.md` or `Patchbay-devices/<Device Name>/releases/discord-post-<version>.md`. Local drafts: not committed. |

## Names

- **Mod author:** `mod.author` is `redtile21` in every `mod.json`. (The Launcher shows it and filters by it.)
- **Device creator:** `Elodea Blackstar` (the "EB" brand), set as `creator` in each device's `make_project.py`. The
  Launcher reads it from the device file.
- **Device names:** `EB <Name>` with a space (`EB Enhance`, not `EB_Enhance`). The file is `EB <Name>.bwdevice`, its
  preview `previews/eb-<name>.png` (lower case, spaces to hyphens), its manual ZIP `releases/EB-<Name>-<version>.zip`.
  Type `Audio FX` in the README table for every EB device.
- **Mod names:** `mod.name` is `Category: Name`, with exactly one category from the Launcher's list: Arranger, Clip
  Launcher, Piano Roll, Audio Editor, Automation, Mixer, Devices, Browser, Inspector, Transport, Interface, Commands,
  Project, Framework, Other. `mod.id` is lower-case-with-hyphens and equals the folder name.
- **Versions:** `MAJOR.MINOR.PATCH`, or `MAJOR.MINOR.PATCH-dev.N` while a mod is in testing. Any change to a released
  mod, its `mod.json` included, gets a new version: never replace a released file.
- **Mod ZIP:** `<mod-id>-<version>.zip`, nothing else in the name (no OS).
- **GitHub release** (mods only): tag `mods-YYYY-MM-DD`, with `-2`, `-3` … for more on the same day; title
  `Mods: <Name> <version>` (comma-separated when several mods ship together).

## Releasing a mod

1. **Branch** from an up-to-date `main` (`<mod-id>-<version>`). Leave other work alone: if the checkout has unrelated
   changes, use a worktree.
2. **Version:** bump `mod.version` in `<mod-id>/mod.json`. Check `author`, `name`, `requires` (every framework,
   including those used only through `registrations`) and `built_against` (`windows 6.1.4` after `retarget-mod.py`).
3. **Docs:** update the mod's `README.md` (what it does, what's new if it matters, which platforms were tested
   live). Give the Bitwig versions the mod runs on (every Bitwig Patchbay has a map for) apart from those its devices
   are built for ([field notes](building-bitwig-devices-and-mods.md#mods-and-devices-reach-different-bitwig-versions)). Every image it shows is a PNG/JPEG/GIF in `images/`, referenced by relative path. For a new mod, add a row to
   the root `README.md` table.
4. **Package:** `sh package-mod.sh <mod-id>` (EB Strip Console: `sh eb-strip-console/release.sh`; set `PATCHBAY` to the
   Patchbay folder with the mod kit when it isn't at `~/Desktop/Bitwig Patchbay`, or javac can't find `bml.api`). It builds,
   retargets and writes `releases/<mod-id>-<version>.zip`, removing the older ZIP. It must end in `PACKAGE_OK`.
5. **Check offline:** `sh tools/check-offline.sh <mod-id>` ends in `CHECK_OFFLINE_OK` (Patchbay's preparation with
   the mods the Launcher enables, no warnings, every target `MAPPED`), and `python3 check-launcher.py <mod-id>` passes.
   If the mod writes something a device reads (or the reverse), check [contracts.md](contracts.md) against the
   device's current behaviour, not against what the mod was designed for.
6. **Ask the user to test** the packaged mod in Bitwig, unless they already did for this exact build.
7. **Commit, push, open a PR** to `main`, then **merge** it. Check the PR is still open before pushing a release commit
   to it.
8. **Publish the GitHub release** from `main`: tag and title as above, only the new ZIP(s) attached, and a description
   with a one-line summary, the changes, what was tested on which platform, the install line, and the table:

   ```
   Install: Patchbay Launcher → Sources → Mods → `redtile21/patchbay-mods`, or add the zip in Patchbay under Mods > Add Mod… (don't unpack it).

   | Mod | Download |
   |---|---|
   | Arranger: Default Tracks | `default-tracks-0.1.0-dev.15.zip` |
   ```

9. **Check online:** `python3 check-launcher.py <mod-id> --github` passes. (Without a mod id it checks every mod: the
   ZIPs released before 2026-12-04 still say `Scott` as author and are reported until each mod's next version.)
   Tell the user when to expect it in the Launcher: only after
   [arius77R/bitwig-mods-list](https://github.com/arius77R/bitwig-mods-list) rebuilds `catalog.json` (in practice
   every 8–17 hours), then a Refresh or Launcher restart. Until then, restarting the Launcher puts back the version it
   has selected, over anything installed by hand.
10. **Discord post:** write `<mod-id>/releases/discord-post-<version>.md` (format below) and give the text to the
    user to paste.
11. **Lessons:** [below](#lessons).

## Releasing a device

Run these in the Patchbay-devices checkout (EB BlackStrip's units: build them in this repository first with
`sh channel-strip/build-devices.sh`).

1. **Branch** from an up-to-date `main` of Patchbay-devices.
2. **Build** the device from its committed sources (`sh "<Device Name>/build.sh"`). Bump the device's `revision` in
   its spec whenever its parameters or panel changed, so Bitwig picks up the new file.
3. **Presets:** regenerate them if the device changed (`presets/make_presets.py`). The builders bring the saved
   template (Init) up to the built device themselves: drawings, revision and new controls. Ask the user for a fresh Init only
   when a builder stops and asks for one. Check that Init's values are the device's defaults. The single units' presets and the default
   remote-control pages need no template: after building, run `channel-strip/presets/make_unit_presets.py` and
   `eb-strip-console/gen_remote_pages.py`.
4. **Place it:** copy the build into the `Bitwig-<version>/` folder of the Bitwig it was built for, under its exact name.
   Keep the file name and UUID across versions. The Launcher gives each user the newest folder that starts at or
   before their Bitwig version (`Devices.pickBuild`), so `Bitwig-6.1.7/` serves 6.1.7 to 6.1.9 and `Bitwig-6.1.10/`
   serves 6.1.10 on. Leave an older folder as it is unless you rebuild for that Bitwig (it needs that Bitwig's jars).
   EB BlackStrip's units: build with `sh channel-strip/build-devices.sh` (blueprint checkout at
   `~/dev/bitwig-devices-blueprint`), then run its preflight on each device in that checkout:
   `scripts/device_preflight.py` for the hybrid-profile units, `scripts/modulator_preflight.py` for those whose
   manifest selects `source-document` (De-esser, EQ, Gain, Gate, BlackStrip, Visualizer), each with
   `--project-file <device>/bitwig-project.macos-6.1.10.json --compiler-inputs local/host-tools/macos-arm64-bitwig-6.1.10/compiler-inputs.json`.
   All must PASS. The source-document gate's Nitro lints are only advisory: keep them clean too.
5. **README:** the device's own `README.md` gets the version and how to install. For a new device, add a row to the
   root `README.md` table: `| [EB Name](Bitwig-6.1.10/EB%20Name.bwdevice) | Audio FX | What it does. | [Preview](previews/eb-name.png) |`
   (one line, at least four columns, link text = file name). Update the install section and the manual ZIP link.
6. **Preview:** `previews/eb-<name>.png`, a screenshot of the panel (about 540 px wide; the Launcher scales it into
   282 × 280). Ask the user for the screenshot if you can't take it.
7. **Manual ZIP:** `releases/EB-<Name>-<version>.zip` with one top folder `EB <Name>/` holding `Devices/`,
   `Presets/EB <Name>/`, `README.md` and `LICENSE.txt`. Remove the previous version's ZIP, unless it holds the only builds for an older Bitwig
   folder (`EB-BlackStrip-0.9.2.zip`: the 6.1.7 devices). EB BlackStrip's, when the mod itself didn't change:
   `sh eb-strip-console/release.sh --devices <version>`; without `--devices` it rebuilds the released mod ZIP too.
8. **Check:** `python3 tools/check.py` and `python3 tools/check.py ../Patchbay-devices` end in `CHECKS_OK`, and
   `python3 check-launcher.py --devices-only --github` (run from patchbay-mods) passes. It looks at
   `~/Developer/Patchbay-devices` unless you add `--devices ~/dev/Patchbay-devices`, and it checks `.bwdevice` files only:
   compare Grid modules, and the device inside each ZIP, with the tested copies yourself.
   Also run `python3 tools/check-saved-types.py <every changed .bwdevice>` (it compares them with every released version): it
   must end in `SAVED_TYPES_OK`, or old projects crash Bitwig.
9. **Ask the user to test** the build in Bitwig, **including opening a project saved with the previous release** (test the look on a device inserted fresh: a project saved with the old version
   shows the new panel with the old drawing code, see "Updates and saved projects" in the field notes; say so in the
   release notes).
10. **Commit, push, PR, merge.** Merging publishes it: the Launcher reads `main`.
11. **Discord post:** `<Device Name>/releases/discord-post-<version>.md`, and give the text to the user.
12. **Lessons:** [below](#lessons).

Before step 9, if the device reads something a mod writes (WigTable's tables, a companion mod's fields), update
[contracts.md](contracts.md) to what the device does now, and if the mod no longer matches, say so to the user before
releasing.

If a device renames or removes a parameter that a mod reads, and an older `Bitwig-*` folder still serves the old device,
the mod needs a fallback to the old name before the release: every Bitwig gets the newest mod, but older Bitwigs keep
the older devices ([contracts.md](contracts.md#eb-strip-console--the-eb-blackstrip-devices-parameter-identifiers)).

## Discord post

Short, friendly, in the user's voice, Discord markdown:

```
**<Name> <version>** <one emoji>  (add "new device" / "new mod" for a first release)

One or two sentences: what it is, or what this version changes.

• **Feature or fix:** one line each, what the user gets.

Where it was tested (and what wasn't: Windows, other Bitwig builds).

**Install:** update it in Patchbay Launcher, or download `<file>` from <link> and <how to add it>.

A line asking for feedback 🙏
```

Only promise what a user can get today: a feature that needs an unreleased mod, a fix not yet published upstream, or a
device that isn't out yet goes in as "coming", or not at all (EB WaveFilter's F1 help needs a Framework Device Help
build that runs on 6.1.10, which isn't released).

Mods link the GitHub release (`https://github.com/redtile21/patchbay-mods/releases/tag/<tag>`); devices link
`https://github.com/redtile21/Patchbay-devices/tree/main/releases`. Suggest attaching the panel screenshot.

## Lessons

The last step of every release, while it's fresh: what did this release teach that another project could hit? Put
each lesson where the next project will find it ([docs/README.md](README.md#keeping-it-useful) says where):

- a problem solved, or a pattern copied from someone else → [solved-problems.md](solved-problems.md);
- a Bitwig or Patchbay gotcha → [the field notes](building-bitwig-devices-and-mods.md);
- a UI lesson → [bitwig-ui-cheatsheet.md](bitwig-ui-cheatsheet.md);
- a convention two projects share → [contracts.md](contracts.md);
- a habit that would have saved a round trip → the field notes' [Rules for the agent](building-bitwig-devices-and-mods.md#rules-for-the-agent);
- how a device should look or be laid out → the field notes' [Design and UX that worked](building-bitwig-devices-and-mods.md#design-and-ux-that-worked);
- a step a new project should take from the start → [new-project.md](new-project.md) (and the skill, if it changes its order);
- a release step that was missing or wrong → this file.

A gotcha that only one project can hit goes in its own `NOTES.md` or `DESIGN.md`.

List them in a short "Lessons" note to the user, and commit them with the release or in a follow-up docs PR.

## After a release

- Recommended-sources list: when a new mod or device is added, the notes in
  [arius77R/bitwig-mods-list](https://github.com/arius77R/bitwig-mods-list) (`sources.json` and `README.md`) can
  name it. That's a PR to someone else's repository: ask the user first.
- A release that breaks Bitwig or projects is withdrawn with `withdrawn.json` at the repository's top (see
  PUBLISHING.md), not just deleted.
