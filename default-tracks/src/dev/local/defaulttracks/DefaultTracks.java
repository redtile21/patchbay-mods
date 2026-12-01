package dev.local.defaulttracks;

import bitwig.obf.AZT;
import bitwig.obf.PiT;
import bitwig.obf.SZB;
import bitwig.obf.YCD;
import bitwig.obf.aCG;
import bitwig.obf.aDs;
import bitwig.obf.dwF;
import bitwig.obf.dwe;
import bml.api.Bml;
import bml.notifications.Notifications;
import com.bitwig.flt.document.core.iface.bMt;
import com.bitwig.flt.document.core.iface.uVN;
import com.bitwig.flt.document.core.iface.zCn;
import com.bitwig.flt.document.core.master.CmH;
import com.bitwig.flt.document.core.master.GJy;
import com.bitwig.flt.document.core.master.rMD;
import com.bitwig.flt.document.core.master.device.k3K;
import com.bitwig.flt.document.core.master.device.utt;
import com.bitwig.flt.packaging.core.SJF;
import com.bitwig.flt.packaging.core.odK;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

/** Creates a track after the selected one and loads the user's Chain preset into it. */
public final class DefaultTracks {
    static final Bml.Mod MOD = Bml.mod("default-tracks");

    private DefaultTracks() {}

    static void create(Kind kind, Object widget, Object menuSelection) {
        try {
            // a whole track saved with Save as Default Track wins over a Chain preset
            File saved = TrackPresetFiles.file(kind);
            boolean wholeTrack = saved.isFile();
            File preset = wholeTrack ? null : PresetFinder.find(kind.presetName);
            if (!wholeTrack && preset == null) {
                MOD.log("no " + saved + " and preset '" + kind.presetName + "' not found under " + PresetFinder.searchRoot());
                Notifications.toast("Default Tracks: no Default " + kind.label + " Track yet. Right-click a track > Save as Default Track");
                return;
            }
            dwe window = findWindow(widget);
            aCG project = window instanceof aDs projectWindow ? projectWindow.DYQ() : null;
            if (project == null) {
                MOD.log("no project (widget " + (Names.of(widget)) + ", window " + Names.of(window) + ")");
                Notifications.toast("Default Tracks: could not find the project window (see the log)");
                return;
            }
            bMt document = project.Anf();
            uVN root = document.vNR().GwM();
            if (!(root instanceof GJy rootTracks)) {
                MOD.log("unexpected track container " + Names.of(root));
                return;
            }
            Place place = placeAfterSelection(root, menuSelection, window);
            if (wholeTrack) {
                insertSaved(kind, saved, place, rootTracks);
                return;
            }
            uVN container = place.container();
            int index = place.index();
            CmH changes = rootTracks.cc_();
            YCD track;
            utt chain;
            changes.beI("New Default " + kind.label + " Track", false);
            try {
                track = container.beI(kind.type);
                if (kind.instrumentDefaults) track.beI(document.dvk());
                container.beI(track, index, true, null);
                inheritColor(track, place.colorSource());
                chain = insertChain(track);
            } finally {
                changes.beI(false);
            }
            chain.beI(preset);
            MOD.log("created " + kind.label + " track at " + index + " with " + preset);
        } catch (Throwable t) {
            MOD.log("creating a " + kind + " track failed", t);
            Notifications.toast("Default Tracks: could not create the track (see the log)");
        }
    }

    /** Adds the track saved with Save as Default Track at the place, with the color of its group or neighbor. */
    private static void insertSaved(Kind kind, File file, Place place, GJy root) {
        Object saved = TrackPresetFiles.read(file);
        if (saved == null) {
            MOD.log(file + " holds no track");
            Notifications.toast("Default Tracks: the saved Default " + kind.label + " Track is empty. Save it again");
            return;
        }
        GJy into = place.container() instanceof GJy group ? group : root;
        int index = into == place.container() ? place.index() : root.qaW();
        List<Object> before = new ArrayList<>(into.xDy());
        CmH changes = root.cc_();
        changes.beI("New Default " + kind.label + " Track", false);
        try {
            if (place.after() instanceof zCn after && after.oHY() instanceof GJy parent) {
                TrackPresetFiles.insertAfter(saved, parent, after, root);
            } else if (into != root) {
                TrackPresetFiles.insertIntoGroup(saved, into);
            } else {
                TrackPresetFiles.insert(saved, into, index);
            }
        } finally {
            changes.beI(false);
        }
        MOD.log("inserted the saved " + kind.label + " track from " + file.getName() + " at " + index);
        colorNewTrack(into, before, place.colorSource(), root, 0);
    }

    /** Colors the track that wasn't in the container before. The paste can land a little later, so this checks for a few seconds. */
    private static void colorNewTrack(GJy into, List<Object> before, Object colorSource, GJy root, int attempt) {
        if (colorSource == null) return;
        java.util.TimerTask[] self = new java.util.TimerTask[1];
        int[] polls = {0};
        Runnable check = () -> {
            try {
                Object added = null;
                for (Object child : into.xDy()) {
                    boolean old = false;
                    for (Object b : before) if (b == child) { old = true; break; }
                    if (!old) { added = child; break; }
                }
                if (added == null) {
                    if (++polls[0] >= 30) {
                        if (self[0] != null) self[0].cancel();
                        MOD.log("could not find the inserted track to color it");
                    }
                    return;
                }
                if (self[0] != null) self[0].cancel();
                MOD.log("the new track is at " + into.xDy().indexOf(added) + " of " + into.xDy().size());
                CmH changes = root.cc_();
                changes.beI("Default Track Color", false);
                try {
                    inheritColor(added, colorSource);
                } finally {
                    changes.beI(false);
                }
            } catch (Throwable t) {
                if (self[0] != null) self[0].cancel();
                MOD.log("coloring the inserted track failed", t);
            }
        };
        self[0] = bitwig.obf.drf.EO().beI(check, 100, 100);
    }

    /** Saves the selected (or right-clicked) track as the default track of its kind. */
    static void saveDefault(Object widget, Object menuSelection) {
        try {
            dwe window = findWindow(widget);
            Object track = null;
            for (Object source : new Object[] {menuSelection, windowSelection(window)}) {
                List<Object> tracks = TrackSelection.tracksIn(source);
                if (!tracks.isEmpty()) { track = tracks.get(tracks.size() - 1); break; }
            }
            if (track == null) {
                Notifications.toast("Default Tracks: select a track to save as the default");
                return;
            }
            Kind kind = TrackPresetFiles.kindOf(track);
            if (kind == null) {
                MOD.log("can't save a " + Names.of(track) + " as a default track");
                Notifications.toast("Default Tracks: only instrument, audio and hybrid tracks can be saved as default tracks");
                return;
            }
            CmH source = projectOf(track, window);
            if (source == null) {
                Notifications.toast("Default Tracks: could not find the track's project (see the log)");
                return;
            }
            TrackPresetFiles.save(track, source, kind);
        } catch (Throwable t) {
            MOD.log("saving the default track failed", t);
            Notifications.toast("Default Tracks: could not save the track (see the log)");
        }
    }

    /**
     * Gives bounced tracks that have no devices yet copies of the saved Default Audio Track's devices. Bitwig makes
     * the bounced track itself, so the saved track can't simply be inserted; its devices are copied over instead
     * (Bitwig copies devices that come from another project, plug-in states included).
     */
    static void giveSavedDevices(uVN root, List<PiT> bounced, File file) {
        try {
            if (!(root instanceof GJy rootTracks)) return;
            bounced = new ArrayList<>(bounced);
            bounced.removeIf(track -> !track.YQe().qJX().isEmpty());
            if (bounced.isEmpty()) return;
            Object saved = TrackPresetFiles.read(file);
            if (!(saved instanceof PiT savedTrack)) {
                MOD.log(file + " holds no audio track");
                Notifications.toast("Default Tracks: the saved Default Audio Track is empty. Save it again");
                return;
            }
            List<Object> devices = new ArrayList<>(savedTrack.YQe().qJX());
            if (devices.isEmpty()) {
                MOD.log("the saved Default Audio Track has no devices; bounced track left as is");
                return;
            }
            CmH changes = rootTracks.cc_();
            changes.beI("Default Audio Devices on Bounced Track", false);
            try {
                for (PiT track : bounced) {
                    k3K chain = track.YQe();
                    chain.beI(new ArrayList<>(devices), chain.qJX().size(), true, null);
                }
            } finally {
                changes.beI(false);
            }
            MOD.log("copied " + devices.size() + " device(s) from " + file.getName() + " to " + bounced.size() + " bounced track(s)");
        } catch (Throwable t) {
            MOD.log("copying the default devices failed", t);
            Notifications.toast("Default Tracks: could not update the bounced track (see the log)");
        }
    }

    /** Loads the default audio chain onto tracks that have no devices yet. */
    static void giveDefaultChain(uVN root, List<PiT> bounced, File preset) {
        try {
            if (!(root instanceof GJy rootTracks)) return;
            bounced = new ArrayList<>(bounced);
            bounced.removeIf(track -> track.YQe().XnJ() != 0);
            if (bounced.isEmpty()) return;
            List<utt> chains = new ArrayList<>();
            CmH changes = rootTracks.cc_();
            changes.beI("Default Audio Chain on Bounced Track", false);
            try {
                for (PiT track : bounced) chains.add(insertChain(track));
            } finally {
                changes.beI(false);
            }
            for (utt chain : chains) chain.beI(preset);
            MOD.log("applied " + preset.getName() + " to " + bounced.size() + " bounced track(s)");
        } catch (Throwable t) {
            MOD.log("applying the default chain failed", t);
            Notifications.toast("Default Tracks: could not update the bounced track (see the log)");
        }
    }

    /** Where the new track goes: a container (the project or a group) and a position in it. */
    private record Place(uVN container, int index, Object colorSource, Object after) {
        Place(uVN container, int index) { this(container, index, null, null); }
        Place(uVN container, int index, Object colorSource) { this(container, index, colorSource, null); }
    }

    /**
     * Right after the selected track, in the group that holds it. A selected group gets the track at the end
     * of its own tracks. With nothing selected, the end of the project.
     */
    private static Place placeAfterSelection(uVN root, Object menuSelection, dwe window) {
        List<Object> sources = new ArrayList<>();
        sources.add(menuSelection);
        sources.add(windowSelection(window));
        for (Object source : sources) {
            List<Object> tracks = TrackSelection.tracksIn(source);
            if (tracks.isEmpty()) continue;
            Object selected = tracks.get(tracks.size() - 1);
            if (selected instanceof GJy group) {
                MOD.log("selected a group; adding inside it");
                return new Place(group, group.qaW(), group);
            }
            Place found = locate(root, selected, 0);
            if (found != null) {
                // inside a group the track takes the group's color, otherwise the color of the track above it
                Object colorFrom = found.container() == root ? selected : found.container();
                return new Place(found.container(), found.index() + 1, colorFrom, selected instanceof GJy ? null : selected);
            }
            MOD.log("selected track " + Names.of(selected) + " is not in the track tree");
        }
        StringBuilder kinds = new StringBuilder();
        for (Object child : root.xDy()) kinds.append(' ').append(Names.simple(child.getClass()));
        MOD.log("no selected track found; project children:" + kinds);
        return new Place(root, root.qaW());
    }

    /** Gives the new track the color of its group or of the track above it; no source keeps Bitwig's default. */
    private static void inheritColor(Object track, Object source) {
        if (source == null) return;
        try {
            if (!(source instanceof rMD from) || !(track instanceof rMD to)) return;
            SZB color = from.mYH() != null ? from.mYH() : from.Gak();
            if (color == null) color = from.Gak();
            if (color != null) {
                to.beI(color);
                MOD.log("track color copied from " + Names.simple(source.getClass()) + ": " + color);
            }
        } catch (Throwable t) {
            MOD.log("could not copy the color: " + t);
        }
    }

    /** The container that directly holds the track, with the track's position in it. */
    private static Place locate(uVN container, Object track, int depth) {
        List<?> children = container.xDy();
        for (int i = 0; i < children.size(); i++) {
            if (same(children.get(i), track)) return new Place(container, i);
        }
        if (depth > 6) return null;
        for (Object child : children) {
            if (child instanceof uVN sub) {
                Place found = locate(sub, track, depth + 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static boolean same(Object a, Object b) {
        if (a == b || a.equals(b)) return true;
        return a instanceof PiT x && b instanceof PiT y && x.cb_() != null && x.cb_().equals(y.cb_());
    }

    /**
     * The project a track belongs to. The track knows it itself, so this doesn't depend on which window the click
     * came from (on Windows a right-click menu may not lead back to the project window); the window is the fallback.
     */
    private static CmH projectOf(Object track, dwe window) {
        try {
            if (track instanceof AZT node && node.cc_() instanceof CmH project) return project;
            MOD.log("the track has no project of its own (" + Names.of(track) + ")");
        } catch (Throwable t) {
            MOD.log("could not ask the track for its project", t);
        }
        try {
            aCG project = window instanceof aDs projectWindow ? projectWindow.DYQ() : null;
            Object document = project == null ? null : project.Anf();
            if (document instanceof CmH source) return source;
            MOD.log("no project to save from (window " + Names.of(window) + ", document " + Names.of(document) + ")");
        } catch (Throwable t) {
            MOD.log("could not get the project from the window", t);
        }
        return null;
    }

    /** The project window: the widget itself, or (for a menu click on some inner widget) the active window. */
    static dwe findWindowFor(Object widget) { return findWindow(widget); }

    private static dwe findWindow(Object widget) {
        if (widget instanceof aDs window) return window;
        try {
            if (widget instanceof dwF clicked && clicked.jg_() instanceof aDs owner) return owner;
        } catch (Throwable t) {
            MOD.log("no owning window: " + t);
        }
        try {
            for (Field f : dwe.class.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) && dwe.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    if (f.get(null) instanceof aDs window) return window;
                }
            }
        } catch (Throwable t) {
            MOD.log("no active window: " + t);
        }
        return null;
    }

    /** What Bitwig's debug tooling calls the window's selection. */
    private static Object windowSelection(dwe window) {
        if (window == null) return null;
        try {
            // a direct call, not a lookup by name: a name in a string isn't translated for other Bitwig builds
            return window.scr();
        } catch (Throwable t) {
            MOD.log("window selection failed: " + t);
            return null;
        }
    }

    /** Puts a Chain device at the end of the track's devices, as Bitwig's own insert-device tool does. */
    private static utt insertChain(YCD track) throws Exception {
        odK device = null;
        for (Object candidate : SJF.beI()) {
            if (((odK) candidate).Gef().equalsIgnoreCase("Chain")) { device = (odK) candidate; break; }
        }
        if (device == null) throw new IllegalStateException("no Chain device");
        utt chain = utt.Bqk(device.beI());
        k3K devices = ((PiT) track).YQe();
        devices.Gef(chain, devices.XnJ(), false, null);
        return chain;
    }
}
