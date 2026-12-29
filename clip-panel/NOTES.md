# Clip Panel — developer notes

Working notes for continuing Clip Panel: what was found inside Bitwig, the traps, and where things stand.
Rebuilt on 2026-12-04 from the development session (the original NOTES.md was lost to an endpoint-security
quarantine on the Windows work machine).

## Status (0.1.1, 2026-12-04)

0.1.0 released as `releases/clip-panel-0.1.0.zip` (built on Windows, tested live on Bitwig 6.1.7 Windows).
0.1.1 (not packaged yet): source ported to macOS names, built on a Mac with `build.sh`, tested live on Bitwig 6.1.7
macOS. Fixes clips on tracks inside groups not being listed: the project walk stopped at 50,000 objects, which device
parameters used up on a 12-track project, so the tracks walked last (group contents) were cut off without a word. The
walk now skips device subtrees (`...core.master.device` package; clips never live there, automation clips included)
and the cap is a 2,000,000 safety net; the `Walk:` log line says `CAP REACHED` if it is ever hit.
Working: list, dedup, filter/search, click-to-select details, previews (notes, audio, automation with curve
shapes), drag to timeline, Arrangements mod support (all arrangements listed, dedup across them, drag from a hidden
arrangement), name sort, audio preview cache.

Open / ideas:
- macOS: not tested live. The preview cache path on macOS (`~/Library/Caches/clip-panel`) is untested.
- Audio previews of clips in hidden arrangements only come from the cache (see "Parked audio" below). A file-based
  fallback was discussed and declined as not worth it (see "Ideas not taken").
- Each drag of a hidden-arrangement clip adds two "Clip Panel: Drag Clip" Undo steps (staging and cleanup).

## 0.1.4-dev.3 (2026-12-29, macOS 6.1.10 names)

- **Rows** are built once per scan (`rebuildListRows`); `applyFilter` only shows and hides them. Hidden children take no
  space and no gap in a `dXW`.
- **Keys:** Bitwig asks the focused widget (`PDZ(eqG)`), then each parent, then its own shortcuts. So one handler on the
  panel's column gets the keys of the list and of the search field. A press on a row gives the list the focus (`ju_()`),
  taken again on release.
- **Scroll to a row:** `dVk.sxw(widget, hGj.PDZ)` is the viewport around it, `epF.PDZ(widget, y, viewport, hGj.PDZ)` its
  position there, `dUD.PL()` / `PDZ(long)` the scroll position and its setter (it clamps). **`dUD.sxw(double)` is not
  "scroll by":** it starts a timed scroll at that speed, for drags near an edge.
- **Memory:** a decoded clip refers to its track and so to the project. Keep such things in the panel, never in a static map.
- **Peaks:** `anJ.PDZ(File)` returns only a description (file, offset, decoder); `anm` opens and closes the reader itself.
- Tests: `sh run-tests.sh` (`ClipList`: search and stepping). Confirmed live in dev.1, except search.
- **Search never worked, from 0.1.0 on** (found 2026-12-29). `eet` calls its filter function (`sxw(eey)`) only when a target
  that receives the filter is set too: `pHP(ylM)`. Bitwig's own panels set both; Clip Panel set only the function. Fixed in
  dev.2, confirmed live.

## Source names (ported to macOS 2026-12-04)

The source now uses **macOS 6.1.10 names** (ported from macOS 6.1.7 in December 2026 with `tools/port-bitwig-names`), like the other mods in this repo, and builds on a Mac with `build.sh`
(compile against `build-cache/bitwig-compile.jar`, `bml-modkit finish`, then `../retarget-mod.py` to Windows 6.1.4).
`sh ../package-mod.sh clip-panel` makes the release ZIP.

How it was ported (0.1.0 Windows 6.1.7 source -> macOS 6.1.7): classes through the Patchbay remap
`windows-6.1.7__macos-6.1.7.tsv.gz` (in the Launcher's `installs/BML-*-macos/maps/macos-6.1.7-map1/remap/`), members
per source line against the Patchbay-prepared helper (`loader/mod-runtime/helper.jar`, the 0.1.0 release translated
to macOS), then checked with `tools/Refs.java`: every Bitwig reference on every line of the new build, retargeted to
Windows 6.1.4, is identical to the 0.1.0 release's helper.jar. Traps: obfuscated member names repeat (Windows
`ytz.L_` is macOS `K_`, but Windows `ytz.K_` also exists), a wrong one can still compile (`I_()` -> `H_()`,
`MgQ(mLC)`), and two different classes are both `ijY` on macOS (`com.bitwig.graphics.ijY` canvas,
`com.bitwig.base.geom.ijY` size, used by full name). Hook strings (`iz_()V` -> `iy_()V`) aren't in the bytecode
check: map them by hand.

`build.ps1` and `retarget.py` are Windows-only leftovers: they need Windows-names source and no longer build this.
Don't run `loader/prepare-mod.sh` (the offline check) while Bitwig runs from that Patchbay folder: it rewrites
`loader/mod-runtime`.

Everything below was written with **Windows 6.1.7 names**; the macOS names differ (mostly `xx_` methods).

## Change detection (0.1.2, macOS 6.1.7 names)

Until 0.1.1 every open panel rescanned its project every 1.5 s whether or not anything changed (a 100k-object
project plus 2,000 hidden-arrangement clips cost ~0.4 s per scan, and the log filled up). Now `ProjectWatcher`
listens to the project root and the timer only rescans after a change:

- `com.bitwig.ramona.core.haN` is Ramona's change listener (`aboutToChangeAttributeValue` for each attribute type,
  `aboutToInsertItem` / `aboutToRemoveItem` / `aboutToRemoveAllItems`, `aboutToChangeOneToOneRelationship`,
  `signalFired`). `ytz.beI(haN)` adds one to an object, `ytz.Gef(haN)` removes it (a static map keyed by object).
- Every notification is passed on to the parent (`ytz.K_()`), so a listener on the project root hears every change
  in the project. The second argument is the object that changed.
- Changes inside `...core.master.device` are ignored (knob moves); signals are ignored (events, no data).
- Transient attributes are ignored: `dgm.tWW()` (flag bit 1) marks an attribute that is never saved. Bitwig's
  serializer (`PPR.beI(dgm)`) skips them and its own "project modified" listener ignores them. Playback writes them
  all the time (`transport_phase`, `is_playing`, `gui_value`, a clip's `current_seed` / `current_loop_iteration`),
  and so does the selection. Without this filter the panel rescanned during playback, and each rescan froze the UI,
  which showed as a stuttering playhead.
- View state is saved, so it isn't transient, but it can't change the clip list. Ignored by the changed object's
  class: selection `Muq`, editor panels `AFx` / `ALM` / `Qa`, zoom and scroll `eet` / `gpe`. Ignored by attribute
  name, for view state on other objects: `cursor_*`, `selected_*`, `last_selected_*`, `last_used_*`, plus a fixed list
  in `ProjectWatcher.VIEW_STATE_NAMES` (`is_expanded` = a group opened or closed, the editor's `note_lanes` /
  `audio_lanes` / `automation_layer`, `playback_start_time`, `last_undo_id`, ...). Each was found from a test log;
  a missed one only costs one extra rescan. The `Rescan:` log line (first 20 per session) names what triggered it.
- Debounce: the 500 ms timer rescans only once the project has been quiet for 1 s (at most 15 s after the first
  change). Bitwig writes a clip's name on every keystroke, so without this typing a name rescanned repeatedly.
- The fingerprinting (`ClipDeduplicator.Session`, one clip per `step()`) runs in the scanner's 4 ms UI-thread
  slices like the walk does. On the 81-track test project (689 clips, 1,999 hidden-arrangement clips) it is ~0.6 s
  of work; in one block it froze the screen just after every edit, in slices it doesn't show.
- The listener follows the browser's project (`cHs.dNa()`), and is removed when the panel is hidden or disposed.
- Log de-duplication (Walk, Arrangements, Dedup lines) is per project, so two open projects don't alternate.

## Tools

`tools/*.java` are single-file JDK 25 programs (ClassFile API) that read `bitwig.jar` in place (never extract it):
- `java Callers.java <jar> <name> <desc|*> [owner]` — methods that invoke a name/descriptor.
- `java Subs.java <jar> <class>` — subclasses of a class with their double getters.
- `java Ext.java <jar> <superclass>` — direct subclasses with all their methods.
- `java Ret.java <jar> <descriptor-suffix>` — public methods returning a type (e.g. `Ldgy;`).
- `java Scan.java <jar>` — widget repaint-candidate scan (from the preview repaint hunt).
`javap -p -c -cp <jar> <Class>` for bytecode; classes are in the default package (`bitwig.obf.X` in source).
Log: `%LOCALAPPDATA%\Bitwig Studio\BitwigStudio.log` (macOS: `~/Library/Logs/Bitwig/BitwigStudio.log`), lines
prefixed `[clip-panel]`.

## Bitwig internals (Windows 6.1.7)

### Widgets
- `dwF.OCx()` repaints; `eAJ()` only tells the parent the layout changed. `repaintSafe()` calls both.
- **Hover probe trap:** `dwF.beI(eqw, x, y, eqv, int)` is also called by the hover probe, so selecting there made
  previews change on hover. Act on the controller: `dKo.beI(dLf)` is the real mouse press, `dKo.beI(epK)` drag start,
  `dKo.beI(epD)` drag finished. `eqw.beI` = SELECTION.
- Details pane (`doV`) stays hidden until a clip is clicked.

### Clip events (hierarchy …VfZ → tMw → gZu → POT)
- `ie()` start, `ckt()` **duration**, `oiY()` **end** (using `oiY()` as length drew one long bar).
- Notes (`c1N`): `beI()` = MIDI key; `BZt()` / `ZkN.Anf()` = channel (reading the channel gave pitch 0 for all).
- Audio (`poA`): `odI()` / `oHY()` = sample window in seconds; `anN.beI(Mlq, bins, eGp, ch, startSec, endSec, pQW)`
  gives peaks, `eGp` relative to start. Peaks load asynchronously: retried every 400 ms, 12 tries.
- Automation (`oq1`): `af()` tension; `cX.beI(t, t0, t1, v0, v1, tension)` is Bitwig's curve math (sampled every
  2 px). `SQL()` = `g13.sCA(aus.beI(), dP_())`: it normalizes through the target parameter (`dP_()`), which a
  detached clip lacks (NPE in `aG.scr()`); `aus.beI()` is the raw value (fallback `pointValue`, rescaled by
  `normalizeRaw`).
- All clip classes (`DrA` note, `DyF` audio, `eOj` automation) extend `VfZ`; content `ZRB()` (`x2C` note, `kU`/`Epk`
  audio, `Noi`/`ENH` automation).

### Schema / serialization
- `ytz.ni_()` → `dge` (macOS `nh_`); `dfD.beI(String)` → field `dfZ` by name; `dfD.MgQ(IqI, int)` text by field ID;
  `dfD.S1Z()` all fields; `dge.unz(IqI, int)` → object; `dfH.sUk()` → `dga` class registry.
- `dgs.byf(ytz)` text field, `dgg.sCA(ytz)` object field, `dgf.sCA(ytz)` list field.
- Read: `dga.beI(PPR, VcC)` / `dga.beI(byte[], VcC)`, `SJF.beI().beI(InputStream)` for tagged; write:
  `ytz.beI(SJF.beI(), qAF.sCA)` → bytes. `VcC.Gef` default context; `VcC(twa)` with a field filter.
- External (string-ID) references go through `VcC.beI(dgo, String)`; the base throws. Not what parked clips use.

### Tracks, timelines, project
- `PiT.bV_()` → `spA` arranger lane; `spA.cd_()` → `CmH` project; `CmH.jPe()` → `yrG` global track (declared on
  `TzU`). `PiT.bW_()` → the clip timeline (`PiG`; cast through `Object`, the static type is `snd`).
- `PiG.MgQ(gZu)` add, `PiG.beI(gZu, false)` remove, `PiG.beI()` list. `POT.JrT(double)` sets start.
- One Undo step: `CmH.beI(label, false)` … `CmH.beI(false)`.
- Drag payload: `new PFV(List, VfZ owner, owner.ie(), null)`, `.beI(true)` = copy. Needs the clip on a track: a
  detached clip throws NPE in `TKq.vNR()`.
- `PiT.jZa()` = cue channel (skipped).

## Arrangements mod compatibility

Storage (read only; the mod's source is in `../arrangements`, see its DESIGN.md):
- Global track field `arrangements_index` (ID `0x41524000`): `arrangements 1`, `active <id>`, `a <id>\t<slot>\t<name>`.
- Per owner `arrangements_slot_NN` (ID `0x41524100 + n`): lines `key TAB data`. Keys `clips`,
  `auto:<loc>|<name>|<id237>#n`, `…:points` (skipped), `cue` (skipped). Data `T~` = tagged gzip+Base64, `~`/bare
  = compact (read with `BITWIG_FIELDS_ONLY` fallback).
- Only hidden arrangements are parked; the active one is on the timeline (its slot holds only Unplaced items).

Findings:
- **Use the project's global track** (`track.bV_().cd_().jPe()`): the walk found a different `yrG` without the index.
- Fields are read by name, then by ID (`ni_().MgQ(owner, id)`) as a fallback.
- `ArrangementsBridge` caches decoded slots per (owner, slot) by raw text; `BY_CLIP` maps a detached clip to its
  `ParkedClip`.
- **Dedup across arrangements:** a parked clip's content can't be read, so it is matched by an alias: shallow tokens
  (no content walk) + `referenceKey` (SHA-256 of the serialized `content_timeline_reference`). Live clips register
  their full fingerprint under the alias first. Log: `Dedup: X of Y parked clip(s) matched an on-screen clip`.
- **Drag from a hidden arrangement (staging):** on drag start, decode a fresh copy, add it to its original track's
  timeline at `ceil(maxEnd/4)*4 + 64` in one Undo step, drag that (PFV copy), remove it on `dKo.beI(epD)`.
  `pendingStaged`/`unstagePending()` clean up a leftover from an earlier drag.
- `auto:` keys port the Arrangements `parameterKey` logic (atom_reference, atom_name, short_name /
  preset_identifier via `unz(atom, 65)`, `MgQ(atom, 237)`, atom_location_in_track, `#n` repeats).

### Parked clip content
- A parked clip's `ZRB()` content is an **empty shell**: only `shared_timeline_info` (`OV`, with
  `managed_object_ID=0, reference_count=0`) and `engine_shared_memory_helper` (`Wgi`). A live audio content also
  has `note_timeline` (`rDc`) → `events` (`poA`) → warp/onset timelines, `comp_regions`, etc.
- Notes still preview from the shell (the typed `x2C.beI()` path works). Automation previews work with the raw value
  fallback above.
- **Parked audio has no event objects at all:** `SdX.PJ3()` returns the same shell; a reachable walk (properties,
  references, lists, schema fields) from the reference sees 4 objects. Yet serializing the reference gives 11–20 KB
  including sample names: the events live engine-side and Bitwig builds them only on a track. The track's
  `clip_content_timelines.timelines` was empty, and `shared_timeline_info` carries no ID, so no match either.
- **Fix: `PreviewCache`.** Audio previews (spans + peaks) are recorded by `referenceKey` whenever an audio clip is on
  screen (on click, and `warmAudio`: 3 uncached clips per scan). Parked audio reads the cache (`cached=N` in the
  log). File: `preview-cache.bin` in `PreviewCache.directory()` — Windows `%LOCALAPPDATA%\clip-panel`, macOS
  `~/Library/Caches/clip-panel`, else `$XDG_CACHE_HOME` or `~/.cache`. 2000 entries, LRU, saved 3 s after a change.

## Other decisions
- **Sort:** `ClipDeduplicator.DISPLAY_ORDER`: name (natural, case-insensitive), kind, track, length, fingerprint.
  Walk order changed with every move and arrangement switch.
- The scan runs on Bitwig's UI thread in 4 ms slices every ~1.5 s; parked decoding is phase 2 in the same slices.
- Retarget rejects `getClass().getSimpleName()` ("looks Bitwig members up by name"): use `Names.simple(Class)`.
- On Windows, run the build through `powershell.exe -NoProfile -ExecutionPolicy Bypass -File build.ps1 [-Install]`
  from bash; PowerShell `*>&1` treats javac's stderr as an error.

## Ideas not taken
- **File-based audio preview for uncached parked clips:** sample paths can be read from the stored bytes (as
  `../arrangements/src/.../Samples.java` does), but drawing them correctly needs each event's layout (position,
  file section, warp). That would mean a read-only parser over Bitwig's tagged reader `com.bitwig.base.serial.PPR`
  (typed reads, field IDs from the schema at runtime). Declined: the cache covers it well enough.
- Linking a parked shell to a track content (by `shared_timeline_info` or ID), and decoding with the document's
  context (`ClS.Gef(jyE)` → `dgy.beI(oey)` → `dgy.H_()`): both found nothing; removed.
