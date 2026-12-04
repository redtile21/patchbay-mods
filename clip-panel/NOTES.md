# Clip Panel — developer notes

Working notes for continuing Clip Panel: what was found inside Bitwig, the traps, and where things stand.
Rebuilt on 2026-12-04 from the development session (the original NOTES.md was lost to an endpoint-security
quarantine on the Windows work machine).

## Status (0.1.0, 2026-12-04)

Released as `releases/clip-panel-0.1.0.zip` (built on Windows, tested live on Bitwig 6.1.7 Windows only).
Working: list, dedup, filter/search, click-to-select details, previews (notes, audio, automation with curve
shapes), drag to timeline, Arrangements mod support (all arrangements listed, dedup across them, drag from a hidden
arrangement), name sort, audio preview cache.

Open / ideas:
- macOS: not tested live. The preview cache path on macOS (`~/Library/Caches/clip-panel`) is untested.
- Audio previews of clips in hidden arrangements only come from the cache (see "Parked audio" below). A file-based
  fallback was discussed and declined as not worth it (see "Ideas not taken").
- Each drag of a hidden-arrangement clip adds two "Clip Panel: Drag Clip" Undo steps (staging and cleanup).

## Continuing on macOS — READ FIRST

**The source is written against Windows 6.1.7 obfuscated names**, not macOS 6.1.7 names like the other mods in this
repo. It was developed on a Windows machine with `build.ps1` (Windows only) and `retarget.py` (Windows 6.1.7 →
Windows 6.1.4). On a Mac:

1. **Port the source to macOS 6.1.7 names** (or keep Windows names and compile against a Windows-names jar).
   Patchbay's map pack has the remap: `maps/<build>-map1/remap/macos-6.1.7__windows-6.1.7.tsv.gz`
   (also in `loader/mod-runtime/map-snapshot/...`). Format, as `retarget.py`'s `load()` reads it:
   - `C <mac name> <win name>`: classes (internal names, e.g. `com/bitwig/flt/document/core/master/CmH`).
   - `F|M <mac owner> <mac name> <mac desc> <win owner> <win name> <win desc>`: fields / methods, keyed by the
     **declaring** owner; follow `H <class> <parent>` lines to resolve a call made through a subclass.
   - Obfuscated member names repeat across classes (`beI`, `Gef`, `sCA`...), so rename per call site, not by search
     and replace. The reliable way: compile the Windows-names source (classes keep line numbers), list each
     Bitwig reference per line from the bytecode, and map it through the remap. Also rename **overriding method
     declarations** (e.g. `dKo.beI(dLf)` in `ClipPanelView.ClipRow`) and imports.
   - Known shifts between macOS and Windows 6.1.7: `bU_`→`bV_` (arranger lane), `bV_`→`bW_` (clip timeline),
     `nh_`→`ni_` (schema). Method names around the track API move by one; check every one.
2. **Add a `build.sh`** like `default-tracks/build.sh`: compile against `build-cache/bitwig-compile.jar` (macOS),
   `libs.jar`, `bml-api.jar` (no framework jars: Clip Panel uses only `bml.api` hooks, and `requires` is empty),
   `bml-modkit finish`, `jar`, `finish_manifest.py`, then `../retarget-mod.py out/clip-panel` (macOS 6.1.7 →
   Windows 6.1.4), then copy `README.md` and `package/*`. Then `sh ../package-mod.sh clip-panel` makes the release.
3. `build.ps1` / `retarget.py` become Windows-only leftovers once the source is in macOS names; delete or keep them
   for Windows work (they only work with Windows-names source).
4. Re-run the offline check (`PREPARE_OK`, 0 remap warnings) and test live; then bump `mod.version`.

Everything below uses **Windows 6.1.7 names**.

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
