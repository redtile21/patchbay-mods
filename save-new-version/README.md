# Project: Save New Version

Adds a **Save New Version** action. Run it from the Commander, or give it a shortcut in Settings > Shortcuts
(category "Save New Version"). It saves the project as the next version of its `.bwproject` file, next to
the original, and the project carries on under the new name. Bitwig's normal Save is unchanged. A project
that has never been saved gets Bitwig's normal Save As dialog.

Settings > Mods > Save New Version, **Version suffix**: `Number` gives `Song-2.bwproject`, `Song-3.bwproject` ...;
`Date and time` gives `Song-ddMMyyHHmm.bwproject`, for example `Song-1411260633.bwproject`. A second save within the
same minute adds the seconds (`Song-141126063312.bwproject`) instead of overwriting the first.

**New in 0.3.0:** a message shows the new file name after saving, or why nothing was saved.

**New in 0.2.0:** no overwrite when saving twice in the same minute, and `.BWPROJECT` in capitals counts as a project
file.

## Requirements

- Patchbay with Bitwig Studio 6.1 on macOS or Windows. The mod is developed on macOS 6.1.7, 0.2.0 and 0.3.0 are tested on
  macOS 6.1.10, and it ships
  with Bitwig's Windows 6.1.4 names, which Patchbay translates for any Bitwig it has a map for.
- Frameworks: Actions and Menus, Notifications, and Settings (ticked automatically with the mod).
- After loading, give the action a shortcut in Settings > Shortcuts, category "Save New Version". Avoid keys
  Bitwig already uses for saving.
