# Arranger: Arrangements — design and plan

FL Studio-style arrangements for Bitwig Studio, as a Patchbay mod: one project, one set of tracks and devices,
several arrangements of the timeline. Adding or deleting a track changes every arrangement, as in FL Studio.
You switch arrangements from a panel or a shortcut.

Status (2026-11-27): design. The storage idea is proven by `spikes/arrangements-spike/` on Bitwig 6.1.7 macOS.
Nothing of the real mod is built yet.

## What the spike proved

Each owner (every track, and the project's global track) carries a hidden text field that Bitwig saves with
the project and records for Undo like its own fields. Parking takes events off their timelines and writes them,
with Bitwig's own serializer (the same persistent fields a project save writes), into that field. Unparking reads
them back. All of these were tested live: park, Undo, Redo, unpark, save, reopen, unpark.

| Content | Where Bitwig keeps it | Key that survives a reload | Result |
|---|---|---|---|
| Note and audio clips | the track's arranger timeline | `clips` | works |
| Track automation points | lane → `arrangement_timeline` → `outside_timeline` | device · parameter name · parameter ID · count | works |
| Tempo | global track, lane "Transport · Tempo" | same | works |
| Time signatures | global track, lane "Transport · Time Signature" (packed values) | same | works |
| Cue markers | global track `cue_marker_timeline` | `cue` | works |
| Project opened with the mod off | Bitwig skips unknown fields | — | opens; parked content absent |

Lessons that shape the design:

- **Never edit derived data.** `arranger_measure_timeline` and `beat_marker_timeline` aren't saved; Bitwig builds
  them from the tempo and time-signature lanes. Editing them froze Bitwig. Only saved data is moved.
- **Internal object IDs change on reload** (a lane went from 457 to 470). Keys must come from saved, meaningful
  data (names, parameter IDs, positions in lists).
- **Bitwig adds stand-ins.** An emptied automation lane, tempo or time-signature lane gets one point back.
  Unparking replaces stand-ins instead of adding to them.
- **References are not ownership.** A track's automation-lane list holds references; the lanes are owned elsewhere
  on the track. Navigate by field names along known paths, not by walking ownership.
- **Unmatched data is never thrown away.** If a key has no home after a reload, the data stays parked.

## M0 results (2026-11-27)

From the "m0 test" project and a big copy of it (64 tracks, comped audio takes), spike dev.8:

- **Whole-project switch works.** 66 owners: 64 tracks found through the project walk (`project.y3f(true)`,
  each node mapped to its track with `ocs()`), the master (`project.YuE()`) and the global track. It moved 312
  events (877 KB raw, 371 K characters stored) and survived save and reopen. Park took 87 ms; unpark took about
  100 ms. A progress bar is only needed for projects many times bigger.
- **Group tracks:** a group's channel is a hidden ordinary track (`^Group 1 Master`); `ocs()` on the group's node
  gives it. Effect tracks and the master are ordinary tracks too.
- **Takes and comps live inside the clip's content** (two take sub-lanes in 80 clip contents), so they move with
  the clip. To confirm by ear.
- **Automation clips and identical devices:** restored correctly (the repeat counter keeps identical devices'
  lanes apart).
- **Stable track ID:** every track has a saved UUID (`track_id` #2641), so the backup can use it.
- **Samples (confirmed problem):**
  - A normal save keeps sample files that only parked clips use.
  - Save As to a new folder doesn't copy them, and Bitwig then reports missing files. Collect and Save
    doesn't find them either. The project's metadata `used_files` lists only the samples live data uses.
  - The mod must copy them itself on Save As, and include them in Collect and Save (M4). Parked data names
    each file with a project-relative path (`samples/…`) and its absolute path, so the mod can find them.
- **Send automation lanes need a better key.** Four "Mixer · Delay+" lanes didn't match on unpark: Bitwig had
  saved their `atom_name` empty, because a send's name comes from the track it sends to. The data stayed
  parked, so the safety net worked. The key now falls back to the send parameter's `short_name`, then its
  `preset_identifier` (field #65 of the lane's `atom_reference`). The real mod should key sends by their
  destination track's UUID, so renaming the effect track doesn't break the match.
- **Problem: clip contents leak.** Each park leaves the clip's content object in the track's
  `clip_content_timelines`, and each unpark adds a new one. The big project had 193 clips but 363 contents, and
  still 170 contents with every clip parked. M1 must take a parked clip's content out too, but only when no other
  clip (a launcher clip, an alias) shares it.

## M1 status (2026-11-28)

The engine is built in `arrangements/src` (0.1.0-dev.2) and **passed its first live test** on a 16-track project:
New, Duplicate, Next, Previous, Delete, Show, Undo and Redo, save and reopen. Switches move 11 to 65 events in
40 to 85 ms (prepare plus apply), with no verify mismatches and nothing unplaced.

- **Project lookup (fixed in dev.2):** dev.1 asked only Bitwig's active project, which came back empty, so every
  command said "no open project". dev.2 tries the window the command came from first (this is the route that
  works), then the active project, the selected tracks, and a read-only search of the window's fields.
- **Clip-content cleanup never ran:** the log shows no "dropped … clip content(s)" lines in the test. Either
  `content_timeline_reference` doesn't give the same object the track's list holds, or every content still
  counted as in use. Find out which before M3, and check that a restored clip still plays after a cleanup.

- **Fields:** the index plus 32 slots per owner.
- **Owners:** every track, found as in M0.
- **Timelines:** clips, cue markers, automation clips and points, with the send-key fallback.
- **Switching:** prepare, then commit in one Undo step with a rollback journal, then verify by counting.
- **Commands:** New, Duplicate (no timeline change: the live content becomes the copy's), Delete (Undo brings it
  back), Next and Previous Arrangement, and Show Arrangements. They're in the Play-button menu, the Commander
  and Shortcuts.
- **Clip-content cleanup:** a parked clip's content is removed from the track's list unless another arranger or
  launcher clip still uses it.

**Conflict found:** Patchbay refuses to load this mod together with the spike (`Unsafe REPLACE_INVOKE overlap`
on `dgs.byf → dge.MgQ`): two mods can't both replace the same virtual call. Polarity's Lock States replaces the
same six calls, so the two mods can't be used together either. To fix before release:

- hook the track schemas' own fallback calls (the `super` call `bgS` and `Bi` make for unknown field IDs)
  instead of the shared descriptor's calls; or
- ask for a shared field-storage framework in Patchbay.

**Fixed in 0.5.0-dev.4 (M5).** The text-field accessors that every track schema and the global track's inherit
live in `kd` (`com.bitwig.flt.document.core.master.kd`: `MgQ`, `beI`, `Gef`, `sCA`, `BBg`, `unz` on `gEH`). Each
handles Bitwig's own field IDs in a switch, and its default makes an `invokespecial` to `ZdL`'s generic version,
which ends in `dfD`, which throws `BBg(id)` ("unknown field"). The six hooks now replace those `invokespecial`
calls: our IDs are answered there, and anything else throws `schema.BBg(id)`, exactly as before. Lock States'
hooks stay on `dgs`'s calls, so the two never replace the same call. Patchbay prepares this mod together with the
spike, which hooks the same `dgs` calls as Lock States (`PREPARE_OK`, 13 mods).

**dev.4 live with Lock States 0.1.0: every stored note failed to read** ("Null character found in binary
string", in a note of `instrument_note_event_timeline`). The mod stored events with `ytz.MgQ(qAF.sCA)`, Bitwig's
*compact* binary format (`ramona.serial.Pv` / `ramona.serial.bNN`, "CompactBinaryObjectInput"). It writes each
field in the current schema's order with no field IDs, and the reader builds its field list from the schema at read
time (`bNN.beI(dfD, VcC)`: `dfD.LS()` + `qa()`). Lock States adds a string field to notes, so the reader expected
one more value than the stored note had. The same would happen after any Bitwig update that changes a schema.
**dev.5** stores in the tagged binary format Bitwig's project files use (`base.serial.binary.SJF`; project repair
writes with it): `ytz.beI(SJF.beI(), qAF.sCA)` to write, `dga.beI(SJF.beI().beI(InputStream), VcC.Gef)` to read.
Each value carries its field ID and type. Lines start `T~`; old `~` lines are still read the compact way, and
**Check Arrangements** rewrites every old line that reads, in one Undo step. Tagged strings are ASCII ending in a
zero byte (or `0x80` + length + UTF-8), so the sample scan now collects strings both ways (zero-ending only in
tagged data) and keeps a file only when it has a recorded absolute location (library files have none). Offline
against m4 test 4's backup: the same 16 files.

**dev.5 live:** with Lock States off, Check rewrote 211 items, and a second Check read all 211 back. With Lock States
on, another project's 41 old note clips still failed (stored before Lock States was installed). **dev.6:** an
old compact line that doesn't read is read again with `new VcC(field -> VcC.Gef.beI.accepts(field) && id <
0x01000000)`: Bitwig's standard read filter (`ramona.serial.WNY.beI`, `twa.accepts`) without mod-added fields,
which is the schema the line was written with. Data written while a mod's field existed still needs that mod on
to read once; Check then rewrites it.

**dev.6 live:** nothing changed (55 and 41 still unreadable). The fallback caught only `RuntimeException`, but
Bitwig's read fails with `SerializationException`, a checked exception (`NhN` → `Exception`). The compile stubs
have no `throws` clauses, so javac never flagged it. **dev.7** catches `Throwable` (rethrowing an `Error`, and the
first failure if the second read also fails). **dev.7 live (2026-11-29):** with Lock States on, Check converted
both projects with nothing unreadable; switching, locks, and save and reopen all work. Any catch around a Bitwig
call must be `Throwable`, never `RuntimeException`.

## M2 status (2026-11-28)

0.2.0-dev.1 adds an **Arrangements block at the top of the Track Inspector** (Framework: Inspector), built
from Bitwig's own Inspector rows. **dev.2 confirmed working live on 2026-11-28**: dropdown, rename, New,
Duplicate, Delete, moves, Undo, and names and order kept through save and reopen.

- **Arrangement:** a dropdown of every arrangement ("1  Intro", "2  Verse" …); choosing one switches to it.
- **Name:** the active arrangement's name. Double-click to rename it, as with Bitwig's track names (Bitwig's
  renamable label `duF` with a get/set handler `Abp`). If that label can't be made, the name shows read-only
  and the log says why.
- **New, Duplicate, Delete** side by side; Delete is greyed out with one arrangement.
- **◀ Move, Move ▶** move the active arrangement in the list.
- Rename and moves change only the index, each in its own Undo step ("Rename Arrangement", "Move Arrangement
  Earlier/Later"). Every change runs after Bitwig finishes the click (posted to the UI thread), then the block
  reads the index again.

Chosen over a Panels view: the Inspector framework's rows give a dropdown and buttons in Bitwig's style with no
widget code of our own, and the Inspector is where an FL-style dropdown was first wanted. Limits:

- It shows only in the Track Inspector, so a track has to be selected.
- **dev.1 live (2026-11-28):** everything worked, but the dropdown was empty until a rename refreshed it, and
  emptied again on selecting another track: the Inspector builds the block before it's in a window, so the
  project can't be found then. dev.2 fills the block once it's shown (posted, retried for up to 20 frames) and
  refreshes it whenever the index field changes, Undo and Redo included (a notice from the field storage).
- No Unplaced list or backup warning yet: those come with M3.

## M3 status (2026-11-28)

M3 is split in two. **M3a** is built (0.3.0-dev.5) and confirmed live (backup, restore, check, switching):

- **Backup on save:** an entry hook on `gEH.Gef(aCG, File, boolean, boolean, Pv)`, the save to a file that
  Save, Save As and Save New Version go through, writes `<Project>.arrangements` next to the file (written to a
  temporary file, then moved into place). It holds the index and every non-empty slot, per owner, keyed by the
  track's UUID (field 2641, read from the track-tree node, or from the track's own schema) and its name. Not
  written while the project has no index (the mod was never used in it). A failed backup never stops the save.
- **Restore:** when a project has no index but its backup has more than one arrangement or stored content, the
  Arrangements block shows "This project lost its arrangements" and **Restore from Backup**. There's also a
  **Restore Arrangements from Backup** action. Tracks are matched by UUID, then by a unique name. Content of
  tracks that no longer exist goes to the global track under "missing track <name>|…" keys, so it stays
  Unplaced (kept and reported), never lost. One Undo step, then Check runs.
- **Check Arrangements** (action): reads back every stored line without changing anything, and reports how many
  read, how many are unplaced and how many can't be read (first ten logged).
- **Clip-content cleanup:** dev.1's notes showed why it never ran: a clip's `content_timeline_reference` is the
  content timeline itself (`Ajs`, `TTH`), but the track's `clip_content_timelines.timelines` list holds wrapper
  entries (`xdF`, `Epk`). dev.2 looked for the timeline in the entries' fields and still found nothing. dev.3
  follows the reference instead: a note clip's reference (`YyC`) and an audio clip's (`SdX`) give their entry
  through `PJ3()`. **dev.3 live: every switch failed and was rolled back** (25 changes each, nothing lost):
  `UnsupportedOperationException: timelines is not settable`. Bitwig declares that list read-only, so it manages
  the entries itself. **dev.4 turns the cleanup off.** Content entries of parked clips stay on the track, as in
  dev.2: the project file grows a little with each switch, and nothing breaks. dev.4 logs a content check per
  track after each switch ("N clip(s) back, M without a content entry") to learn whether Bitwig adds a returning
  clip's entry itself. Open: find how Bitwig removes unused entries (a remove call on the list's `AAN` model, or
  its own cleanup on save) before trying again.
- **dev.4 live (2026-11-28): confirmed.** Repeated switches, while stopped and while playing, brought back every
  clip; new clips worked. The content check found every returning clip's entry on the track every time, so
  0.3.0-dev.5 makes a missing entry a verify mismatch (a warning on the switch message).
- **Lesson:** the journal's rollback works: an exception in the middle of a commit left the project unchanged.
- **dev.2 live (2026-11-28): Restore confirmed.** 12 tracks matched by identity, 0 by name, 0 missing; Check read
  back 145 items with nothing unplaced or unreadable.
- **dev.1 live (2026-11-28):** the backup was written and Check passed, but Restore matched no tracks: every
  owner was saved as `owner - Track` (no UUID, no name). Saved track names (#347) are mostly empty, because Bitwig
  shows a name derived from the instrument. dev.2 reads the UUID with the schema's getter by field ID
  (`dfD.Anf(owner, 2641)`), and the name from #347, else the shown name (`PiT.iVK()`).

**M3b** is built (0.4.0-dev.7) and passes Patchbay's preparation; not yet run in Bitwig:

- **Comment marker:** the project's comment is a project property (`CmH.rac()` / `CmH.XzC(String)`, field
  13580), so every index change writes a line "[Arrangements mod] N arrangements, showing "X". The others are
  stored in this project and need the Arrangements mod for Patchbay; a backup is in <name>.arrangements." in the
  same Undo step. The user's own comment is kept; only that line is replaced. With one arrangement, it's removed.
- **Trash** (`<Project>.arrangements-trash`, entries kept 30 days):
  - **Delete Arrangement** first keeps the arrangement there (everything on the timelines plus its Unplaced).
    **Restore Deleted Arrangement** brings the latest one back as "<name> (restored)" after the active one.
  - **Deleted tracks: removed in 0.5.4-dev.5** (see that section); what follows is how it worked and why devices were
    never restored. No clean hook for Bitwig's track deletion was found (`delete_tracks` is a project command,
    `Mnv` #2265, with no handler to hook simply). Content isn't lost until a save (Undo brings the track back), so
    on save the mod compares the project with the previous backup: a track that's gone (matched by UUID) and had
    content in other arrangements goes to the trash, with a message. **Restore Deleted Track** (0.4.0-dev.4, the
    user's idea) creates a new track "<name> (restored)" below the selected track (as Default Tracks places tracks), of the kind its clips need (note
    clips: instrument, audio clips: audio, both: hybrid, as Default Tracks creates tracks), and puts the content
    back into the arrangements it came from (by name, ignoring " (restored)"; an arrangement that's gone: the one
    showing). Devices aren't restored, so device automation stays Unplaced on the new track.
  - dev.2 live: restoring onto a selected track put Audio 5's audio clip on an instrument track; Bitwig refused it,
    and the switch's check reported it. Since dev.3, **any item Bitwig doesn't take during a switch** (not on the
    timeline after adding, or a clip without its content) is taken off again and kept Unplaced in the same Undo
    step, so it can't be lost on the next switch.
  - Restored entries stay in the trash, marked "-restored", until they expire.
  - **dev.5 live:** the restored track got the other arrangements' clips, but not the arrangement it was
    deleted from (that content was on the timeline, never in the backup) and not its instruments and effects.
    **0.4.0-dev.6 keeps every track whole in the backup** (`ytz.MgQ(qAF.sCA)`, as Bitwig saves it: devices,
    settings, timeline and stored arrangements; the log reports the size per save). A deleted track goes to the
    trash whole, with the arrangement list of that save. Restore Deleted Track reads it back (`dga.beI(bytes,
    VcC.Gef)`), inserts it below the selection, matches its stored arrangements to today's by arrangement ID,
    moves arrangements deleted since into the one showing, and, if another arrangement is showing than at that
    save, swaps its timeline to the one showing. Older trash entries still restore onto a new empty track; the
    showing arrangement's content now goes straight onto its timeline.
  - **dev.6 live: Restore Deleted Track crashed Bitwig.** The track read back from its bytes had devices whose
    `utt.edx()` was null; closing the Undo step (`CmH.beI(false)` → `JXr` → `k3K.sCA` → `afS`) threw, the
    journal rolled our part back, but Bitwig's queued engine sync hit the same track and the GUI thread crashed.
    Devices need what Bitwig sets up when it loads them itself. **Never deserialize a whole track this way.**
  - **0.4.0-dev.7:** the backup keeps each track's timeline content ("live" section, the same clip and
    automation serialization switching uses) instead. A deleted track goes to the trash with its stored
    arrangements plus that content (for the arrangement showing then), and Restore Deleted Track puts it on a new
    track below the selection, the showing arrangement's content straight on its timeline. dev.6 trash entries'
    whole-track copy is ignored.
  - **dev.7 live (2026-11-28): confirmed.** Restore Deleted Track brings back note and audio clips in every
    arrangement, on a new track of the right kind below the selection. No devices yet.
  - **Lead for devices (from the user): a clip dragged from the arranger to the browser makes a .bwclip that
    holds the track's instruments and effects.** Found: `zlu` is Bitwig's clip-file document.
    `zlu.beI(sJU trackNode, double start, double end)` copies a track over a time range into a separate small
    document (`zlu.zzi()` is its own CmH), with its devices; `CmH.beI(PiT, start, end, PPR)` (save time range as
    clip) uses it, then `zlu.beI(double tempo)`. `zlu.beI(File, boolean, boolean, boolean)` writes it;
    `zlu.beI(File)` reads it. A drop inserts it through `GJy.beI(ofZ, int, double, boolean, Pws, Chu)` →
    `zlu.beI(GJy, int, double, Pws, qTf)` → `uDD.beI(CmH, GJy, int, …, Pws, PPR callback, qTf)`, Bitwig's own
    importer, which loads devices properly and finishes asynchronously (`Pws` and the `qTf` may be null in the
    drop path). Plan: on save, write each track's .bwclip (a tiny time range, so devices but no clips) next to
    the backup; a deleted track's file moves to the trash; Restore Deleted Track imports it below the selection
    and, when the import reports back, puts the clips and automation in every arrangement as dev.7 does.
    To measure first: how long writing a .bwclip per track takes on each save, and its size with plug-ins.
  - **Decision (2026-11-28, with the user): devices are not restored.** A deletion watcher can't make the
    .bwclip (the track is gone by then; no clean pre-delete hook), and writing one per track on every save costs
    time and disk to protect what plain Bitwig doesn't: devices are visible when the user deletes the track, Undo
    covers it until a save, and Bitwig's auto-backups after. What the mod does protect is what it alone puts at
    risk: content in arrangements that aren't showing, which the user can't see when deleting. That's what
    Restore Deleted Track brings back. The .bwclip route stays documented above if this is ever revisited.
  - **Not pursued: instruments and effects.** To bring devices back, use Bitwig's own loading route: how paste or
    Duplicate Track copies a track with its devices (a copier with the right read options), or a device-chain
    preset saved with the backup and loaded as Default Tracks loads its Chain preset.
  - Gap: content parked since the last save on a track deleted before the next save isn't in the previous
    backup, so the trash can't keep it. A real delete hook would close this.
- **Show Arrangements Trash** lists the latest entries.
- **Export Arrangements as Projects** moved to M5 (built in 0.5.0-dev.8; see "M5 Export" under Milestones).



## M4 status (2026-11-28)

0.5.0-dev.2 passes Patchbay's preparation; not yet run in Bitwig.

- **How a clip names its file** (saved class 1190): name (1298); path inside the project (3386: `samples/…`,
  `multi-samples/…`, `recordings/…`, `bounce/…`; empty for library files, which have a package ID in 3284, and
  for files outside the project); original absolute location (3387 → 59), and the places it's known to be
  (21 → 3163 → 59). A bounce made before the first save points into Bitwig's temp-projects folder.
- **On every save** (the same entry hook as the backup, before Bitwig writes anything), the mod reads every
  stored clip (all arrangements' slots, Unplaced included), lists the file references with a project path, and
  for each one missing at `<target folder>/<project path>` copies it from the old project folder, else from its
  first recorded absolute location that exists. Paths that would leave the project folder are skipped. A
  normal save finds everything in place and copies nothing. The log reports the count, bytes copied, files not
  found and the time; a message says when files were copied or are missing.
- **dev.1 live: found 0 files.** It read stored clips back as objects and walked owned objects and lists, but the
  file references sit behind reference fields. **dev.2 reads them straight from the stored bytes:** a string is
  a 4-byte big-endian length plus UTF-8; a file reference is its class ID 1190 followed by its name, its project
  path and its package ID; its absolute locations are the clip's strings starting with "/" and ending with
  "/" + name. Checked offline against the user's m4 test backup: 15 files (samples/, bounce/), each with a
  source in the old project folder or Bitwig's temp recordings.
- **dev.2 live: a normal save copied 2 files correctly, but Save As wrote into the wrong folder.** The save hook
  gets the folder the user picked plus the name (`Projects/m4 test 2.bwproject`); Bitwig only then makes the
  project's own folder (`Projects/m4 test 2/`). So the 15 samples and the `.arrangements` backup landed in
  `Projects/`. **dev.3:** when the file passed isn't the project's current file (Save As, first save, new
  version), the mod waits (up to 5 minutes, checking every 250 ms) until the project's file has changed, then
  copies samples and writes the backup next to it. A plain save still works at once.
- **Check Arrangements** also reports stored-only samples that can't be found anywhere.
- **Not covered: Collect and Save** for files outside the project. Bitwig collects only the files live clips
  use and rewrites those clips' references; stored clips keep their absolute paths, which still work on this
  machine but not on another. Rewriting stored references is possible later (decode, change 3386, encode).

## How it works

The arrangement you see is always real Bitwig data on the timeline. Every other arrangement is parked in its
owners' hidden fields.

**Switching from A to B** (one Undo step, "Switch to B"):

1. Stop the transport (or refuse while recording).
2. *Prepare, changing nothing:* serialize everything on the timelines for A; read B's parked data and check that
   every line reads back into an event and has a home (a track and timeline that exist). Anything without a home
   goes to B's "unplaced" list, never dropped.
3. *Commit* in one change set: write A's data into A's slot on each owner, take A's events off the timelines,
   remove stand-ins, put B's events on, clear B's slots, update the index.
4. *Verify:* count events per timeline against what step 2 expected. On a mismatch or an exception, undo the
   change set with Bitwig's own Undo and report it, so a switch is all or nothing.

**New arrangement:** park the current one; the timeline starts empty (Bitwig keeps its stand-in tempo and time
signature). **Duplicate:** serialize the current one into a new slot without taking anything off. **Delete:** move
the slot's data to the backup trash (below) first, then clear it.

### Data model

- **Index** (a text field on the global track): format version, the arrangements in order (stable ID, name,
  colour, slot number), the active one, and per arrangement the loop range and play-start position.
- **Slots**: one hidden text field per arrangement slot on every track and on the global track, `slot 0..N-1`.
  The active arrangement's slot is empty. Each slot holds `key TAB data` lines; the data is the serialized event,
  gzip-compressed, then Base64.
- **One field per slot, not one field for everything:** a switch then changes only two slots per owner, so the
  Undo history records one arrangement's data per switch, not every arrangement's, and saving stays fast.
- **Group, effect (return) and master tracks** share the base class the field is added to, so they get slots
  too. To confirm in M0.

## How many arrangements

Bitwig sets no limit; the mod sets one because fields are declared when Bitwig starts.

- **Proposed: 32 slots per project.** Each declared field costs almost nothing on a track until it holds data.
  Raising it to 64 later is a constant, not a redesign, but projects can't shrink the number after the fact.
- **The real limit is project size.** Unlike FL Studio, whose arrangements share patterns, each parked
  arrangement holds its own copy of its clips and automation. Audio files are never copied, only clip data.
  Measured sizes: note clips 0.6 to 17 KB, an audio clip 1.2 KB, an automation point 40 bytes, a time-signature
  point 16 bytes. Bitwig's data compresses to about 18%, so after gzip and Base64 a parked arrangement is about a
  quarter of its raw size.
- **Example:** 80 tracks × 60 clips × 4 KB ≈ 19 MB of clip data per arrangement, about 5 MB parked. Ten
  arrangements add about 45 MB to the project file. The panel shows each arrangement's size, and warns above a
  threshold.
- Editing a clip in one arrangement doesn't change it in another (each has its own copy). Linked clips across
  arrangements, as FL's patterns are, would be a later feature, if Bitwig's shared clip content can be used.

## Safety nets

1. **Backup on save.** Every save also writes `<Project>.arrangements` next to the `.bwproject`: the index and
   every parked slot, keyed by track identity (the track's saved UUID, to confirm in M0) and track name. Bitwig
   never reads it, so it survives a session without the mod.
2. **Restore on open.** When a project opens with the mod and its hidden fields are empty or older than the backup
   (the project was saved without the mod), the mod offers **Restore Arrangements from Backup**. It never
   restores silently.
3. **A visible marker.** The project's comment (Bitwig's project info) gets a line such as "Arrangements mod: 4
   arrangements, active: Verse test", so someone opening it without the mod can tell content is hidden.
4. **Export as projects.** **Export Arrangements as Projects…** saves a copy of the project per arrangement
   (`Song – Chorus test.bwproject`), each with that arrangement on the timeline. These are plain projects that
   open anywhere, with or without the mod: an escape hatch.
5. **Nothing silently lost.**
   - Data without a home goes to the arrangement's **Unplaced** list, shown in the panel, with **Place on a New
     Track** and **Discard**.
   - Deleting a track that has content in other arrangements asks first ("Bass has clips in 3 other
     arrangements"). Its parked data also goes to a backup trash kept for 30 days.
   - Deleting an arrangement goes to the trash too.
6. **Check Arrangements.** An action reads back every parked line and reports anything that doesn't read or has no
   home. It runs automatically before Export and after Restore.
7. **Samples used only by parked clips.** On save, the mod lists the sample files referenced by parked audio clips
   and makes sure Save As to a new folder and Bitwig's file collecting include them. How to do that is the biggest
   unknown (M0).
8. **Format version** in the index and every slot. A newer format is never modified by an older mod.

## Bigger and more complicated projects

- **Take lanes and comping, multiple clip lanes per track:** Bitwig stores takes and comp regions in their own
  lists on the track (`take_note_clip_lanes`, comp regions). Those must move with the arrangement. Untested (M0).
- **Automation clips:** they're the events of a lane's `arrangement_timeline`; the spike parks them, but no test
  had any. To test.
- **Nested devices:** automation keys use the device's location in the track. Two identical devices or a reordered
  chain could swap keys; the count in the key handles repeats, and anything that doesn't match goes to Unplaced.
- **Linked or shared clip content:** if Bitwig lets clips share content, serializing one copies it. Untested.
- **Launcher clips, devices, mixer, sends, plug-in state:** shared by all arrangements, as in FL Studio. Not
  parked.
- **Speed:** switching serializes the outgoing arrangement and reads the incoming one on Bitwig's UI thread.
  Target: under a second for 80 tracks × 60 clips. Measure in M0 with a generated project. If slow, show a
  progress task (Framework: Notifications) and split the work across UI events.
- **Undo:** a switch is one Undo step. Undoing it after more edits works as for any Bitwig change.

## The interface

- **Arrangements panel** (Framework: Panels, a view in the lower panel or Streamlined Views):
  - the list of arrangements with the active one marked and each one's size;
  - click to switch;
  - New, Duplicate, Rename, Delete, drag to reorder;
  - the Unplaced list and a warning when the backup is out of date.
- **Actions** (Framework: Actions and Menus) with shortcuts and Commander entries:
  - Next Arrangement and Previous Arrangement;
  - Switch to Arrangement…;
  - New Arrangement and Duplicate Arrangement;
  - Check Arrangements and Export Arrangements as Projects….
- A toast on every switch ("Arrangements: Chorus test").
- **Later:** an FL-style dropdown above the track headers. No framework covers that spot, so it needs its own
  hook.

## Later: a clip pool across arrangements

In FL Studio every pattern and audio clip can be used in any arrangement. Here, clips placed only in another
arrangement are parked in hidden fields, so Bitwig doesn't list them anywhere: not in the browser's project
files, not in a clip list. A user should be able to reuse them, reordered or used differently, without
duplicating a whole arrangement. (Requested 2026-11-28; not urgent, because Duplicate covers part of it.)

What the pool would offer:

- **Every audio and note clip in the project**, from every arrangement, each listed once with its name, its
  track, its length and the arrangements that use it. Audio clips also show their sample.
- **Placing a clip:** drag it into the arranger, or insert it at the play position on the selected track. The
  clip is a copy, made from the stored clip, with its own content. Its takes and comps come with it.
- **Samples:** every sample any arrangement uses, so that one can go into a new clip or a sampler.

Possible routes, each to check in a spike first:

1. **A view in Framework: Browser** with the pool as its results. Bitwig's browser already lists and drops
   clips (its Clips content type), so the view can offer pool clips as clip results and Bitwig's own drag
   places them. The spike only has to find how a clip result is built from a stored clip. This is the
   preferred route.
2. **A section of the Arrangements panel** (M2), with "Insert at play position". This needs no drag support:
   the engine already deserializes stored clips, so a copy can be added to the selected track's timeline in one
   Undo step. A fallback if the browser route stalls.
3. **Keeping parked samples visible:** if M4 keeps parked-only samples referenced so that Save As copies them,
   they may show in the browser's project files on their own. Check that while doing M4.

Open questions:

- **Linked clips:** in FL, editing a pattern changes it in every arrangement. Bitwig clips are copies, so a pool
  clip would start as a copy. Sharing one content between arrangements needs the clip-content work first (see
  the cleanup that never ran in "M1 status").
- **The same clip on several tracks:** listed per track, or once with its tracks shown.
- **Large projects:** the pool reads every slot of every owner, so it must be built once and refreshed on
  switches, not on every redraw.

## Milestones

1. **M0, spike leftovers** (in `spikes/arrangements-spike/`, one Bitwig restart each where possible):
   - take lanes and comping, multiple clip lanes, automation clips;
   - group, effect and master tracks;
   - linked or shared clips;
   - samples used only by parked clips (Save As to a new folder, collecting files);
   - the track UUID for the backup;
   - speed on a large generated project;
   - gzip size in practice.
2. **M1, engine:**
   - index and slot fields;
   - prepared, committed and verified switch;
   - New, Duplicate, Delete;
   - Unplaced list;
   - Commander actions and toasts.
3. **M2, panel.**
4. **M3, safety nets:**
   - backup on save and restore on open;
   - project comment marker;
   - Check and Export;
   - track-delete warning and trash.
5. **M4, samples** handling for parked audio clips.
6. **M5, release:**
   - the `arrangements/` folder with `mod.json` (id `arrangements`, name "Arranger: Arrangements"), following
     Patchbay Launcher's publishing rules;
   - README with images;
   - workflow (below).

### M5 workflow: where the commands live (0.5.0-dev.9)

- **The Inspector block** has the everyday editing: the dropdown, ◀ Previous and Next ▶ (new in dev.9), the
  name (double-click to rename), New, Duplicate, Delete, ◀ Move and Move ▶. The menus don't repeat these.
- **Commander and shortcuts**, in no menu: Next and Previous Arrangement, Switch to Arrangement 1 to 9, New
  Arrangement, Duplicate Arrangement.
- **Play menu:** one "Arrangements" submenu with the utilities, all menu-only (no Commander entry or shortcut):
  Show All, Export as Projects, Check Arrangements, Restore from Backup, Show Trash, Restore Deleted
  Arrangement. The framework sorts it alphabetically by menu label.
- **Dropped in dev.9:** Rename, Delete and Move as actions. dev.8's Rename Arrangement started renaming in the
  block's name field (`duF.fBD()` → `IKw`), and did nothing when the Inspector wasn't showing; renaming belongs
  in the Inspector anyway. The dev.8 IDs that went (`arrangements_rename`, `_delete`, `_move_earlier`,
  `_move_later`, and the utilities now menu-only) were never released, so no shortcut settings hold them.
- **Later (after release):** an FL-style dropdown in Bitwig's top bar showing the current arrangement's name.
  Framework: Actions and Menus covers only the Play menu on the transport (`Menu.PLAY`; 6.1.4 `aCf` = 6.1.7
  `aDi`, the Play button, created in `aCZ`), so it needs the mod's own hook on the top bar's builder. Bitwig's
  own name for its Arrange layout is "ARR" (`aCZ.Q1`: "ARR", "PLAY", "EDIT"), so the button should show the
  arrangement's name instead.

### M5: stray sample folders (fixed before 0.5.0)

From dev.5 to dev.9, Save copied stored-only samples into folders named "{", "|", "y", "z" and "-samples" in the
project folder (m4 test 4, m4 test). In tagged data a file reference's strings have a 4-byte length (type byte
0x08, then `00 00 00 <len>`), and the zero-ending scan started after the three zero bytes, so a printable
length byte joined the path: a 123-byte absolute path read as `{/Users/…`, a 45-byte one as `-samples/…`. Fixed in
`Samples.scan`: a zero-ending run that is the tail of a length-prefixed string is skipped, and a path whose second
character is "/", or which is a known string with one byte in front, is never a project path. Checked offline
against every test project's backup: only `samples/…`, `recordings/…` and `bounce/…` paths are left.

### M5 release (0.5.0, 2026-11-29)

- Version 0.5.0, packaged with `sh package-mod.sh arrangements` into `releases/arrangements-0.5.0.zip`
  (Launcher layout: `arrangements/mod.json` at the top of the repository, `Arranger:` category, the three
  frameworks in `requires`, no other mod with the ID `arrangements`).
- README images: `images/arrangements-block.png` and `images/play-menu.png` (the user's screenshots).
  `build.sh` copies `images/` into the built mod.
- Still to do: push, PR, a published GitHub release with the ZIP, and the mod list's entry.

### M5 Export Arrangements as Projects (0.5.0-dev.8)

`Export.java`. Bitwig's save to a file makes the project continue under that file, so copies aren't saved
directly: for each arrangement the mod switches to it, saves through Bitwig's own save
(`com.bitwig.flt.app.gEH.xw3().beI(aCG, File, false, false, Pv)`, the public route Save takes; it asserts the
UI thread and runs the save task `com.bitwig.flt.app.y`, which calls `Pv.taskCompleted()` or `beI(Exception)`),
and copies the saved file to `<Project> – <Arrangement>.bwproject` in the project's folder (replacing an earlier
export of the same name; two arrangements with one name get " 2"). Then it switches back and saves once more.
Each step waits for the previous save's callback. Consequences: Export saves the project (with any unsaved edits),
adds two switch steps per arrangement to Undo, and the copies hold all arrangements (the copied one active), so
with the mod they open with the others too. An unsaved project is refused. On a failure it stops, switches back
and doesn't save. The copies sit next to the project, so `samples/` paths resolve; Bitwig's view settings for
the project aren't copied.

7. **M6, clip pool** (after release): reuse clips and samples from other arrangements, through a Browser view
   that lists them as clips; see "Later: a clip pool across arrangements".

## 0.5.1: Windows (and every other build Patchbay has a map for)

0.5.0 couldn't run on Windows: Patchbay Launcher showed "Not compatible with your Bitwig … Patchbay's map for your
Bitwig (6.1.7 · Windows) doesn't know that build". A mod names Bitwig's obfuscated classes in its `built_against`
build's names, and a map pack translates only from the builds it has a remap from. Every pack has remaps from the
6.1.3 and 6.1.4 builds (all platforms) and none from macOS 6.1.7, the newest. The frameworks and Lock States are
built against Windows 6.1.4, which is why they load everywhere.

The fix keeps compiling here against macOS 6.1.7 and translates the result: `retarget-mod.py` (repository root),
run by build.sh, turns `windows-6.1.4__macos-6.1.7.tsv.gz` around and runs Patchbay's own `HelperBytecodeRemapper`
on helper.jar with it, translates mod.json's targets and bridge descriptors, and checks:
- every Bitwig class and member the translated helper uses exists in Windows 6.1.4 (6.1.7-only names would pass
  through unchanged in both directions, so the round trip alone can't catch them);
- translating back with the original remap (what Patchbay does on this Mac) gives the same code;
- no reflection bridge was added. Patchbay routes Class.getName(), getSimpleName() and Method.getName() through a
  bridge that translates names; one added at build time would translate the wrong way at load time. The mod's
  only uses were for the log, so `Names` reads names from toString() instead. The one lookup by name
  (`getDeclaredMethod("scr")`, the window's selection) is now a direct call, `dtD.scr()`.

Samples now also accepts Windows paths ("C:\…", "\\server\…", backslash project paths). Checked offline on
this Mac: prepare translates it back with all 20 targets MAPPED, no helper warnings. Not tested on Windows.

The other mods (default-tracks, eb-strip-console, save-new-version) are built against macOS 6.1.7 too and have
the same problem; build.sh + `built_against` Windows 6.1.4 is the same fix for each.

## 0.5.2: the block moves to Project Panel > Sections

The Track Inspector block showed only while a track was selected (see M2). 0.5.2-dev.1 puts the same block at the
top of **Project Panel > Sections**, above Launcher Scenes, where it shows whenever that tab is open. It came from
[Mike8040](https://github.com/Mike8040)'s modification (0.5.2, built for macOS 6.1.7 only) and was brought into the
repository here.

- **No framework covers that spot**, so the mod has its own hook: `BEFORE_RETURN` on `cMr.Gef(bMt)`, the Sections
  view's build (6.1.7 macOS names; in 6.1.10 the view is `cMe` and the document `esF`). It inserts the block at index 0 of the view's column (`cMr.jE_()`, a `dXL`).
  If the content isn't a column, it logs and adds nothing.
- **The frame is built by hand** from Bitwig's widgets to look like an Inspector block: a "Bold Smaller" title
  (`dwy`), and a padded body (`doV`) using the theme's "Inspector Section" style. The rows inside are still the
  Inspector framework's (`bml.inspector.Rows`), through a `BlockContext` the mod creates itself
  (`new BlockContext(null, host)`), so the framework stays in `requires` and on the build classpath. That
  constructor isn't a documented entry point: check it after each Inspector framework update.
- **Finding the project:** the build hook gets the panel's document (`bMt`), so the block asks it first
  (`document.vNR().GwM()` → `GJy.cc_()`), then falls back to `Owners.project(widget)` as before.
- The Inspector registration (`inspector-blocks.properties`, `ArrangementBlock implements InspectorProvider`) is
  gone; the block isn't in the Track Inspector any more.
- Open: confirm live that the block appears after reopening the Project Panel, switching projects and closing
  one, and that it refreshes on Undo. The README screenshot still shows the Track Inspector.

## 0.5.4-dev.2: saving in the background (2026-12-29)

- `Backup.afterSave` copies the project's data on the UI thread (`Snapshot`: events as bytes, slots as text) and hands it
  to one background thread, which compares it with the previous backup, fills the trash and writes the file. Looking for
  samples runs on the sample copier's thread.
- **Who waits:** `Backup.finishPending` (10 s at most) runs when a project closes (`aCy.iy_()`, as in EB Strip Console), at
  exit (a shutdown hook), and before Restore and the trash actions read the files. The background thread must never wait
  for the UI thread, or closing would hang until the 10 s are over: its messages are posted (`Engine.toastLater`).
- `Trash.add` and `markRestored` are synchronized.
- **Failures:** `Journal.outcome()` words the message. Call `journal.done()` as soon as the Undo step is closed.
- **Memory:** nothing static may hold an open project, its document or a panel strongly (`Owners.OPEN`,
  `Fields.INDEX_WATCHERS`): a `WeakHashMap` whose value refers to its key never lets go.
- **dev.2 live (2026-12-29, macOS 6.1.10):** save, delete a track and restore it, and Save As work. A small project took
  7 ms and 0 ms on the UI thread, 9 and 6 ms in the background. Undo brought a deleted track back whole after a save.
- **dev.3 (works live, 2026-12-29):** a deleted track gets its color back (a `color` line in the backup and the trash; older versions skip it).
  A track deleted from a backup without that line comes back in Bitwig's default color.
- **Unexplained:** before dev.2 was loaded (0.5.4-dev.1 was still running), the audio engine crashed (exit code 139) about
  a second after a Save As. The crash report was gone afterwards. It didn't happen again with dev.2. If it does, copy
  `BitwigAudioEngine-*.ips` from `~/Library/Logs/DiagnosticReports` before anything else.
- Open: "copied in … ms" for a big project.

## Technical notes (Bitwig 6.1.7 macOS names)

The names in this file are 6.1.7's. Since December 2026 the source uses macOS 6.1.10 names (ported with
`tools/port-bitwig-names`); the map pack's `macos-6.1.7__macos-6.1.10` remap translates any name here.

The spike's source has the details and comments; the essentials:

- **The hidden field:**
  - declared in the shared track schema `master.WNY.beI(List)` (both the track schema `bgS` and the global
    track's `Bi` call it first);
  - value stored in an `@AddField` on the shared base class `master.YjF`;
  - six `REPLACE_CALL` hooks route the text-field descriptor's (`dgs`) generic schema accessors (`dge`) for this
    field only.
  - Ported from Polarity's Lock States.
- **Finding timelines:** fields are looked up by name with `owner.nh_().beI(name)`, then `dgg.sCA(owner)` for an
  owned object or `dgf.sCA(owner)` for a list. Event timelines are `PiG`. Read events with `beI()`, take one off
  with `beI(event, false)`, add one with `MgQ(event)`.
- **Serialization:** write with `event.MgQ(qAF.sCA)` (bytes); read with `owner.nh_().sUk().beI(bytes, VcC.Gef)`.
- **Undo step:** `project.beI(label, false)` … `project.beI(false)`. The project is `track.bU_().cc_()`; the global
  track is `project.jPe()`.
- **Reading a saved project offline:** the blueprint's `bwmodule-parser to-json`, on a copy. Fields appear as
  `name#id` or `#id`.
- **Build gotcha:** the manifest script must copy the kit's `fields` into `mod.json`, or Bitwig crashes on start.
  The spike's `finish_manifest.py` does.

## 0.5.4-dev.5: Restore Deleted Track removed (2026-12-29)

- The user's decision after dev.4: the action still didn't work reliably, and Undo brings the whole track back, with its
  devices. At best the action gave a new track with clips and automation only.
- Gone with it: putting deleted tracks in the trash at each save, and the `color` lines of dev.3 and dev.4 in the backup and the
  trash. Files that have them still read; old "track" entries aren't shown and expire after 30 days.
- Consequence: once the project is closed, a deleted track's clips in other arrangements are gone, as with Bitwig's own clips.
