# Agent notes for patchbay-mods

Mods for Patchbay (BML) and the sources of the EB BlackStrip devices. Devices are published from a second repository,
`redtile21/Patchbay-devices` (`~/dev/Patchbay-devices`).

- Start every session with [docs/README.md](docs/README.md): find the row for your task and read what it points to,
  then the field notes' [rules for the agent](docs/building-bitwig-devices-and-mods.md#rules-for-the-agent).
- **Don't invent what is already solved.** Before designing anything (device wiring, a widget, a file format, a
  release step), check [docs/solved-problems.md](docs/solved-problems.md), then the repositories in
  `docs/sources.json`. Copy the proven way and cite it; add what you find to solved-problems.md.
- **Contracts between projects** are in [docs/contracts.md](docs/contracts.md). Changing how a device reads what a mod
  writes (or the reverse) means updating that file and telling the other side in the same change.
- **Check offline before every Bitwig test:** `sh tools/check-offline.sh <mod-id> --install` must end in
  `CHECK_OFFLINE_OK`. Then ask the user to restart Bitwig only (restarting the Launcher puts its own version back).
- **Panel UI fits a laptop**: about 1,000 layout units wide, see [docs/bitwig-ui-cheatsheet.md](docs/bitwig-ui-cheatsheet.md).
- **Lessons go in `docs/`**, not only in a project's NOTES or the agent's memory: anything another project could hit.
- **"Release"** means the whole procedure in [docs/RELEASING.md](docs/RELEASING.md): version, package, checks,
  PR and merge, GitHub release (mods), README and Discord post. Follow it step by step.
- Mods go in this repository (`<mod-id>/` at the top level); devices go in Patchbay-devices. A new device gets its own
  project folder there, not a folder in `channel-strip/devices`.
- Names: `mod.author` is `redtile21`; devices' creator is `Elodea Blackstar`; devices are named `EB <Name>` with a
  space; `mod.name` is `Category: Name` from the Launcher's list.
- `python3 check-launcher.py --github` checks both repositories against the Launcher's rules and these names.
- Commit, push, merge or publish only when the user asks (saying "release" asks for all of it). Never replace a
  released file under the same version.
