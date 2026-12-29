# Arranger: Arrangements

FL Studio-style arrangements for Bitwig Studio: one project, one set of tracks and devices, several arrangements of
the timeline. Adding or deleting a track changes every arrangement.

Version 0.5.4. It keeps backups and a trash, but it's young: try it on a copy of a project first.

**New in 0.5.4:**
- **Lighter saving:** the backup is written in the background. Closing a project or quitting waits until it's finished.
- **Restore from Backup** keeps a copy of the backup before replacing it, and puts each arrangement's clips back where they
  belong, also when you had switched arrangements since the save.
- **Clearer messages** when something fails: whether nothing changed, or what couldn't be put back.
- **Restore Deleted Track is gone.** It couldn't bring back devices; Undo brings back the whole track, with its clips in every
  arrangement, as long as the project stays open.
- Closed projects no longer stay in memory.

**New in 0.5.3:**
- Switching, adding, deleting, restoring and exporting arrangements is refused while Bitwig is recording, so a
  take can't be cut short or lost.
- Saving no longer freezes Bitwig while it copies samples that only stored arrangements use: the copying runs in
  the background.
- On Windows, backup and trash writes retry when another program (a sync client or virus scanner) briefly holds
  the file.

**New in 0.5.2:** the Arrangements block moved from the Track Inspector to the top of **Project Panel > Sections**,
so it's there without selecting a track (thanks to [Mike8040](https://github.com/Mike8040)).

Each arrangement has its own clips, automation (including automation clips), tempo, time signature and cue markers.
Devices, mixer settings, sends and launcher clips are shared by all arrangements.

## Requirements

- Patchbay with Bitwig Studio 6.1 on macOS or Windows. 0.5.4 is developed and tested on macOS 6.1.10 (versions
  before 0.5.2 on 6.1.7) and ships with Bitwig's Windows 6.1.4 names (as the frameworks do), which Patchbay translates
  for any Bitwig it has a map for. Windows is new since 0.5.1 and not yet tested much: please report what breaks.
- Frameworks: Actions and Menus, Notifications, and Inspector (ticked automatically with the mod).
- Works alongside Polarity's Lock States.

## The Arrangements block

At the top of **Project Panel > Sections** (above Launcher Scenes):

![The Arrangements block at the top of Project Panel > Sections](images/arrangements-block.png)

- **Arrangement**: choose one to switch to it.
- **◀ Previous**, **Next ▶**: switch to the arrangement before or after the current one.
- **Name**: double-click to rename the current arrangement.
- **New**, **Duplicate**, **Delete**.
- **◀ Move**, **Move ▶**: move the current arrangement earlier or later in the list.

## Commands

The everyday editing is in the Arrangements block. For shortcuts, these are in the Commander and in
Settings > Shortcuts (category "Arrangements"):

- **Next Arrangement**, **Previous Arrangement**
- **Switch to Arrangement 1** to **9**
- **New Arrangement**: a new, empty arrangement after the current one
- **Duplicate Arrangement**: a copy of the current one, shown instead of it

The menu beside the transport's Play button has an **Arrangements** submenu with the utilities:

![The Arrangements submenu in the Play menu](images/play-menu.png)

- **Show All**: lists the arrangements, with the current one marked
- **Export as Projects**: see below
- **Check Arrangements**: reads back everything stored and reports anything that can't be read or placed
- **Restore from Backup**: see Backup
- **Show Trash**, **Restore Deleted Arrangement**: see Trash

Each switch is one Undo step. Arrangements are saved inside the project.

## Export as projects

**Export as Projects** writes one project per arrangement next to yours, such as
`Song – Chorus.bwproject`, each with that arrangement on the timeline. They open in any Bitwig, with or without
the mod. Exporting saves your project (it switches to each arrangement, saves and copies the file, then switches
back and saves again), and it replaces earlier exports with the same names. The project must have been saved once.

## Backup

Every save also writes `<Project>.arrangements` next to the project file, with every arrangement in it. If the
project is saved while the mod is off, Bitwig drops the arrangements that aren't showing; the next time it's opened
with the mod, the Arrangements block offers **Restore from Backup**. Restore before you make new arrangements: New,
Duplicate and renaming remind you once.

- **Restore never changes what's on the timelines.** The arrangement you see stays the one showing, with its name.
- Arrangements made since the backup are kept.
- When a save or a restore would replace a backup that holds other arrangements, a copy stays next to the project as
  `<Project> (kept <date> <time>).arrangements`. To use one, rename it to `<Project>.arrangements` (move the current one
  away first) and run **Restore from Backup** from the Play menu. Delete the copies when you no longer need them.

## Trash

`<Project>.arrangements-trash`, next to the project, keeps every deleted arrangement for 30 days.

Deleting a track deletes its clips in every arrangement, also the ones not showing. Undo brings the whole track back,
with its devices and its clips in every arrangement, as long as the project stays open.

The project's comment also says how many arrangements the project holds, for anyone who opens it without the mod.

## Known limits

- Up to 32 arrangements per project.
- Saving a project with the mod turned off drops every arrangement except the current one from the project; the
  backup next to it keeps them (see Backup).
- Samples that only other arrangements use are copied into the project on Save As (and from Bitwig's temp folder
  on a first save). Collect and Save doesn't yet collect such samples from outside the project: they keep
  working on this computer, but not on another.

## Credits

- [Mike8040](https://github.com/Mike8040): the Arrangements block's move to Project Panel > Sections (0.5.2).
