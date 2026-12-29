# Arranger: Default Tracks

A Patchbay mod for Bitwig Studio. It adds actions that create a track after the selected one (or at the end when no track is selected):

- **New Default Instrument Track** adds a copy of the instrument track you saved with **Save as Default Track**, or else an instrument track with the Chain preset named `Default Instrument Track`
- **New Default Audio Track** and **New Default Hybrid Track** do the same for audio tracks (`Default Audio Track`) and hybrid tracks (`Default Hybrid Track`)

Each action can be given a shortcut (Settings > Shortcuts > "Default Tracks"), is in the Commander, and is in the right-click menu of a track.

A new track takes the color of the group it lands in, or else the color of the track above it. With nothing selected it keeps Bitwig's default color.

- **Bounce to Default Audio Track** is in the right-click menu of a clip and of a time selection. It runs Bitwig's own Bounce, then gives the track Bitwig creates for the bounced audio the devices of your saved Default Audio Track (or else the `Default Audio Track` chain) (right after the source track, in its group, with its color). It only works from the right-click menu: a shortcut cannot start Bounce safely, so the action shows a notification instead.

## Save as Default Track

Right-click a track header and choose **Save as Default Track**. The track (its devices, plug-in states, mixer settings, color, name and any clips) becomes the default for its type: an instrument track becomes the Default Instrument Track, an audio track the Default Audio Track, a hybrid track the Default Hybrid Track. From then on the matching **New Default ... Track** action adds a copy of it. Saving again replaces it (the one before is kept in `.previous/`). If the track can't be copied or written, your saved default stays as it was and a message says so. Saved tracks go in a `Default Tracks` folder in your Bitwig user library, or in your custom folder when Preset location is set to Custom folder.

Saved tracks are small Bitwig projects in `<your user library>/Default Tracks/` (`Default Instrument Track.bwproject`, `Default Audio Track.bwproject`, `Default Hybrid Track.bwproject`), or in your custom folder when Preset location is set to Custom folder. Delete a file to go back to the Chain preset below. The technique (a track saved as a one-track project and inserted back) comes from noctaur's [Track Presets](https://github.com/noctaur-dev/noctweaks) mod.

Groups, FX tracks and the master can't be saved as default tracks.

## Chain presets

Without a saved track, the actions load a Chain preset into an empty track instead: save a Chain device as a preset named `Default Instrument Track`, `Default Audio Track` or `Default Hybrid Track`. The mod looks for `<name>.bwpreset` anywhere under your user library (`Documents/Bitwig Studio/Library` in your home folder, unless you moved it in Bitwig's Locations settings), the shallowest match winning. To use another folder, set Settings > Mods > Default Tracks > Preset location to Custom folder: a folder dialog opens to choose it. To change the folder later, run **Choose Default Track Preset Folder...** from the Commander (or give it a shortcut), or switch Preset location to User library and back.

**Bounce to Default Audio Track:** Bitwig makes the bounced track itself, so the saved Default Audio Track can't be put in its place. The mod copies the saved track's devices (with their plug-in states) onto the bounced track instead; its volume, pan and other mixer settings aren't copied. Without a saved track it loads the `Default Audio Track` Chain preset.

If neither a saved track nor a preset is there, Bitwig shows a notification and no track is created.

## New in 0.1.1

- **One Undo step** takes a new default track away again.
- **Your saved default is safe:** a copy that fails or comes out empty never replaces it.
- **Messages when something stops it:** a bounce or a saved track that can't be used now says why, instead of nothing happening.

## New in 0.1.0

- **Folder picker on macOS** opens without asking Bitwig for permission to control System Events, and says so when it can't open.
- **Save as Default Track** no longer gives up early on tracks with large plug-ins, and no longer leaves a timer running after each save.
- **Bounce to Default Audio Track** only changes the track Bitwig made for the bounce, not another track added meanwhile.
- **Faster preset lookup:** a Chain preset's location is remembered, and the search goes at most eight folders deep.
- The Chain device is found by its id, so it works whatever Bitwig's language.

## Requirements

Patchbay, Bitwig Studio 6.1 on macOS or Windows (developed on macOS 6.1.7, 0.1.0 and 0.1.1 tested on macOS 6.1.10; it ships with Windows 6.1.4 names, which Patchbay translates for any Bitwig it has a map for), and the Actions and Menus, Settings and Notifications frameworks (Patchbay ticks them with this mod).

## Not yet built

Group tracks.
