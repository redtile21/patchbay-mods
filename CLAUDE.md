# Agent notes for patchbay-mods

Mods for Patchbay (BML) and the sources of the EB BlackStrip devices. Devices are published from a second repository,
`redtile21/Patchbay-devices` (`~/Developer/Patchbay-devices`).

- Start every session by reading [docs/building-bitwig-devices-and-mods.md](docs/building-bitwig-devices-and-mods.md)
  (field notes and the rules for working with Bitwig and Patchbay).
- **"Release"** means the whole procedure in [docs/RELEASING.md](docs/RELEASING.md): version, package, checks,
  PR and merge, GitHub release (mods), README and Discord post. Follow it step by step.
- Mods go in this repository (`<mod-id>/` at the top level); devices go in Patchbay-devices. A new device gets its own
  project folder there, not a folder in `channel-strip/devices`.
- Names: `mod.author` is `redtile21`; devices' creator is `Elodea Blackstar`; devices are named `EB <Name>` with a
  space; `mod.name` is `Category: Name` from the Launcher's list.
- `python3 check-launcher.py --github` checks both repositories against the Launcher's rules and these names.
- Commit, push, merge or publish only when the user asks (saying "release" asks for all of it). Never replace a
  released file under the same version.
