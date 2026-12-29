# Browser: Clip Panel

Adds a **Project Clips** quick source icon to Bitwig Studio's Side Browser toolbar.

## What's New in 0.1.4

- **Search works:** typing in the search box now filters the list.
- **Arrow keys** move through the clips, from the list and from the search box.
- **Failed scans say so** instead of showing an old or empty list, and searching a long list is faster.

## What's New in 0.1.3

- **Safe with future Arrangements versions:** Clip Panel reads Arrangements' stored data only in the format it knows. If a newer Arrangements stores it differently, Clip Panel lists just the clips on screen (and says why in the log) instead of misreading them.

## What's New in 0.1.2

- **No more background rescans:** Clip Panel now rescans only when the project changes. Before, it re-read the whole project every 1.5 seconds, which on big projects made the playhead stutter and typing lag.
- **Smooth after edits:** a rename, recolor or note edit causes one rescan, once you stop, and it runs in small steps so Bitwig doesn't freeze.

## Features

- **Quick Source Integration:** Appears right alongside Bitwig's native Quick Sources in the Side Browser toolbar. Clicking any normal Quick Source returns to Bitwig's standard browser immediately.
- **Native Icon Filter Bar:** Filter by **All**, **Note**, **Audio**, or **Automation** (Bitwig 6 native Automation Clips) with full-color clip icons and a native search box (no extra filter clutter).
- **Automatic Full-Property Deduplication:** Identical clips in the project — including their note, audio, and automation contents — are automatically collapsed into a single entry with a replicate count badge (e.g. `×3`). Editing the notes/content inside one copy splits it into its own entry automatically.
- **Sorted by Name:** Clips are listed by name (numbers in numeric order, so "Clip 2" comes before "Clip 10"), then by type, track and length. The list keeps its order when clips move or arrangements change.
- **Selection, Details & Preview:** Click a clip to select it. The pane below the list shows its type, track, length (beats & bars), replicate count, and a preview: notes in a mini piano roll, the audio waveform, or the automation curve with its curve shapes.
- **Live Auto-Refresh:** Updates automatically as clips are added, edited, duplicated, or deleted (with zero `.bwproject` schema modifications). It rescans only when the project actually changes, a moment after you stop editing, and in small steps that don't hold up Bitwig.
- **Drag to Timeline (Copy):** Drag any Note, Audio, or Automation clip directly from Clip Panel onto Bitwig's Arranger timeline to insert a copy aligned with the cursor.

## Arrangements Mod Support

With **Arranger: Arrangements** installed, Clip Panel lists the clips of **every arrangement** in the project, not just the one on screen:

- Each clip appears once, with an **Arrangement(s)** line in the details (● marks the arrangement on screen).
- Drag a clip from another arrangement onto the timeline, for example to fill a new empty arrangement. Clip Panel briefly places a temporary copy on the clip's original track so Bitwig can drag it, then removes it. This adds two "Clip Panel: Drag Clip" steps to the Undo history.
- Note and automation previews work for every arrangement. **Audio previews** of clips in other arrangements come from a cache: Bitwig only loads an audio clip's events once it is on a track, so Clip Panel remembers each audio clip's waveform while it is on screen. Show each arrangement once and its audio clips will preview from anywhere. The cache is a small file in your user cache folder (Windows `%LOCALAPPDATA%\clip-panel`, macOS `~/Library/Caches/clip-panel`) and can be deleted at any time.

## Quick Source Icon FAQ

- **Can I accidentally remove Clip Panel from the Quick Sources bar?**
  No — unlike Bitwig's built-in Quick Source tiles, Clip Panel's button is injected directly into the Side Browser toolbar beside the Quick Sources row, so it cannot be dragged off or removed accidentally.
- **What if the icon isn't visible?**
  1. Make sure **Browser: Clip Panel** is enabled in Patchbay Launcher.
  2. If you use **Browser: Hide Parts** (or another `browser-framework` mod), ensure the Side Browser's **Quick Sources toolbar** is not hidden.
  3. In **Settings → Mods → Browser → Browser view**, make sure a custom view isn't replacing the Side Browser content.

## Compatibility

- **Built & retargeted against:** `windows 6.1.4 x64` (Patchbay reference build for cross-platform Windows & macOS support).
- **Tested on:** Bitwig Studio 6.1.10 on macOS (0.1.4, 0.1.3), 6.1.7 on macOS (0.1.1, 0.1.2) and Windows (0.1.0).
