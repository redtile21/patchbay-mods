package dev.local.defaulttracks;

import bitwig.obf.aba;
import bitwig.obf.fwd;
import bitwig.obf.iK;
import bitwig.obf.kDX;
import bitwig.obf.aCy;
import bitwig.obf.aDi;
import bitwig.obf.dws;
import bitwig.obf.dvT;
import bml.api.Bml;
import bml.notifications.Notifications;
import com.bitwig.flt.document.core.iface.esF;
import com.bitwig.flt.document.core.iface.LI;
import com.bitwig.flt.document.core.iface.y1s;
import com.bitwig.flt.document.core.master.nB3;
import com.bitwig.flt.document.core.master.tTS;
import com.bitwig.flt.document.core.master.UPl;
import com.bitwig.flt.document.core.master.device.IXS;
import com.bitwig.flt.document.core.master.device.OnC;
import com.bitwig.flt.packaging.core.nkx;
import com.bitwig.flt.packaging.core.HCJ;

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
            dvT window = findWindow(widget);
            aCy project = window instanceof aDi projectWindow ? projectWindow.MEj() : null;
            if (project == null) {
                MOD.log("no project (widget " + (Names.of(widget)) + ", window " + Names.of(window) + ")");
                Notifications.toast("Default Tracks: could not find the project window (see the log)");
                return;
            }
            esF document = project.t3();
            LI root = document.stE().nRx();
            if (!(root instanceof tTS rootTracks)) {
                MOD.log("unexpected track container " + Names.of(root));
                Notifications.toast("Default Tracks: could not create the track (see the log)");
                return;
            }
            Place place = placeAfterSelection(root, menuSelection, window);
            if (wholeTrack) {
                insertSaved(kind, saved, place, rootTracks);
                return;
            }
            LI container = place.container();
            int index = place.index();
            nB3 changes = rootTracks.cc_();
            kDX track;
            OnC chain;
            changes.sxw("New Default " + kind.label + " Track", false);
            try {
                track = container.sxw(kind.type);
                if (kind.instrumentDefaults) track.sxw(document.beK());
                container.sxw(track, index, true, null);
                inheritColor(track, place.colorSource());
                chain = insertChain(track);
            } finally {
                changes.sxw(false);
            }
            chain.sxw(preset);
            MOD.log("created " + kind.label + " track at " + index + " with " + preset);
        } catch (Throwable t) {
            MOD.log("creating a " + kind + " track failed", t);
            Notifications.toast("Default Tracks: could not create the track (see the log)");
        }
    }

    /** Adds the track saved with Save as Default Track at the place, with the color of its group or neighbor. */
    private static void insertSaved(Kind kind, File file, Place place, tTS root) {
        Object saved = TrackPresetFiles.read(file);
        if (saved == null) {
            MOD.log(file + " holds no track");
            Notifications.toast("Default Tracks: the saved Default " + kind.label + " Track is empty. Save it again");
            return;
        }
        tTS into = place.container() instanceof tTS group ? group : root;
        int index = into == place.container() ? place.index() : root.J3n();
        List<Object> before = new ArrayList<>(into.aLZ());
        boolean colored = false;
        nB3 changes = root.cc_();
        changes.sxw("New Default " + kind.label + " Track", false);
        try {
            if (place.after() instanceof y1s after && after.Qlb() instanceof tTS parent) {
                TrackPresetFiles.insertAfter(saved, parent, after, root);
            } else if (into != root) {
                TrackPresetFiles.insertIntoGroup(saved, into);
            } else {
                TrackPresetFiles.insert(saved, into, index);
            }
            // in the same undo step, when the track is there already
            Object added = addedTo(into, before);
            if (added != null) {
                inheritColor(added, place.colorSource());
                colored = true;
            }
        } finally {
            changes.sxw(false);
        }
        MOD.log("inserted the saved " + kind.label + " track from " + file.getName() + " at " + index);
        if (!colored) {
            MOD.log("the track isn't there yet; its color will be a second undo step");
            colorNewTrack(into, before, place.colorSource(), root);
        }
    }

    /** The track that wasn't in the container before; null if there is none yet. */
    private static Object addedTo(tTS into, List<Object> before) {
        for (Object child : into.aLZ()) {
            boolean old = false;
            for (Object b : before) if (b == child) { old = true; break; }
            if (!old) return child;
        }
        return null;
    }

    /** For a paste that lands later: looks for the new track for a few seconds and colors it, in an undo step of its own. */
    private static void colorNewTrack(tTS into, List<Object> before, Object colorSource, tTS root) {
        if (colorSource == null) return;
        java.util.TimerTask[] self = new java.util.TimerTask[1];
        int[] polls = {0};
        Runnable check = () -> {
            try {
                Object added = addedTo(into, before);
                if (added == null) {
                    if (++polls[0] >= 30) {
                        if (self[0] != null) self[0].cancel();
                        MOD.log("could not find the inserted track to color it");
                    }
                    return;
                }
                if (self[0] != null) self[0].cancel();
                MOD.log("the new track is at " + into.aLZ().indexOf(added) + " of " + into.aLZ().size());
                nB3 changes = root.cc_();
                changes.sxw("Default Track Color", false);
                try {
                    inheritColor(added, colorSource);
                } finally {
                    changes.sxw(false);
                }
            } catch (Throwable t) {
                if (self[0] != null) self[0].cancel();
                MOD.log("coloring the inserted track failed", t);
            }
        };
        self[0] = bitwig.obf.dqY.qXe().sxw(check, 100, 100);
    }

    /** Saves the selected (or right-clicked) track as the default track of its kind. */
    static void saveDefault(Object widget, Object menuSelection) {
        try {
            dvT window = findWindow(widget);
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
            nB3 source = projectOf(track, window);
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
    static void giveSavedDevices(LI root, List<fwd> bounced, File file) {
        try {
            if (!(root instanceof tTS rootTracks)) return;
            bounced = new ArrayList<>(bounced);
            bounced.removeIf(track -> !track.LQO().bDu().isEmpty());
            if (bounced.isEmpty()) return;
            Object saved = TrackPresetFiles.read(file);
            if (!(saved instanceof fwd savedTrack)) {
                MOD.log(file + " holds no audio track");
                Notifications.toast("Default Tracks: the saved Default Audio Track is empty. Save it again");
                return;
            }
            List<Object> devices = new ArrayList<>(savedTrack.LQO().bDu());
            if (devices.isEmpty()) {
                MOD.log("the saved Default Audio Track has no devices; bounced track left as is");
                Notifications.toast("Default Tracks: the saved Default Audio Track has no devices to add");
                return;
            }
            nB3 changes = rootTracks.cc_();
            changes.sxw("Default Audio Devices on Bounced Track", false);
            try {
                for (fwd track : bounced) {
                    IXS chain = track.LQO();
                    chain.sxw(new ArrayList<>(devices), chain.bDu().size(), true, null);
                }
            } finally {
                changes.sxw(false);
            }
            MOD.log("copied " + devices.size() + " device(s) from " + file.getName() + " to " + bounced.size() + " bounced track(s)");
        } catch (Throwable t) {
            MOD.log("copying the default devices failed", t);
            Notifications.toast("Default Tracks: could not update the bounced track (see the log)");
        }
    }

    /** Loads the default audio chain onto tracks that have no devices yet. */
    static void giveDefaultChain(LI root, List<fwd> bounced, File preset) {
        try {
            if (!(root instanceof tTS rootTracks)) return;
            bounced = new ArrayList<>(bounced);
            bounced.removeIf(track -> track.LQO().yzu() != 0);
            if (bounced.isEmpty()) return;
            List<OnC> chains = new ArrayList<>();
            nB3 changes = rootTracks.cc_();
            changes.sxw("Default Audio Chain on Bounced Track", false);
            try {
                for (fwd track : bounced) chains.add(insertChain(track));
            } finally {
                changes.sxw(false);
            }
            for (OnC chain : chains) chain.sxw(preset);
            MOD.log("applied " + preset.getName() + " to " + bounced.size() + " bounced track(s)");
        } catch (Throwable t) {
            MOD.log("applying the default chain failed", t);
            Notifications.toast("Default Tracks: could not update the bounced track (see the log)");
        }
    }

    /** Where the new track goes: a container (the project or a group) and a position in it. */
    private record Place(LI container, int index, Object colorSource, Object after) {
        Place(LI container, int index) { this(container, index, null, null); }
        Place(LI container, int index, Object colorSource) { this(container, index, colorSource, null); }
    }

    /**
     * Right after the selected track, in the group that holds it. A selected group gets the track at the end
     * of its own tracks. With nothing selected, the end of the project.
     */
    private static Place placeAfterSelection(LI root, Object menuSelection, dvT window) {
        List<Object> sources = new ArrayList<>();
        sources.add(menuSelection);
        sources.add(windowSelection(window));
        for (Object source : sources) {
            List<Object> tracks = TrackSelection.tracksIn(source);
            if (tracks.isEmpty()) continue;
            Object selected = tracks.get(tracks.size() - 1);
            if (selected instanceof tTS group) {
                MOD.log("selected a group; adding inside it");
                return new Place(group, group.J3n(), group);
            }
            Place found = locate(root, selected, 0);
            if (found != null) {
                // inside a group the track takes the group's color, otherwise the color of the track above it
                Object colorFrom = found.container() == root ? selected : found.container();
                return new Place(found.container(), found.index() + 1, colorFrom, selected instanceof tTS ? null : selected);
            }
            MOD.log("selected track " + Names.of(selected) + " is not in the track tree");
        }
        StringBuilder kinds = new StringBuilder();
        for (Object child : root.aLZ()) kinds.append(' ').append(Names.simple(child.getClass()));
        MOD.log("no selected track found; project children:" + kinds);
        return new Place(root, root.J3n());
    }

    /** Gives the new track the color of its group or of the track above it; no source keeps Bitwig's default. */
    private static void inheritColor(Object track, Object source) {
        if (source == null) return;
        try {
            if (!(source instanceof UPl from) || !(track instanceof UPl to)) return;
            iK color = from.E1x() != null ? from.E1x() : from.Rik();
            if (color == null) color = from.Rik();
            if (color != null) {
                to.sxw(color);
                MOD.log("track color copied from " + Names.simple(source.getClass()) + ": " + color);
            }
        } catch (Throwable t) {
            MOD.log("could not copy the color: " + t);
        }
    }

    /** The container that directly holds the track, with the track's position in it. */
    private static Place locate(LI container, Object track, int depth) {
        List<?> children = container.aLZ();
        for (int i = 0; i < children.size(); i++) {
            if (same(children.get(i), track)) return new Place(container, i);
        }
        if (depth > 6) return null;
        for (Object child : children) {
            if (child instanceof LI sub) {
                Place found = locate(sub, track, depth + 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static boolean same(Object a, Object b) {
        if (a == b || a.equals(b)) return true;
        return a instanceof fwd x && b instanceof fwd y && x.cb_() != null && x.cb_().equals(y.cb_());
    }

    /**
     * The project a track belongs to. The track knows it itself, so this doesn't depend on which window the click
     * came from (on Windows a right-click menu may not lead back to the project window); the window is the fallback.
     */
    private static nB3 projectOf(Object track, dvT window) {
        try {
            if (track instanceof aba node && node.cc_() instanceof nB3 project) return project;
            MOD.log("the track has no project of its own (" + Names.of(track) + ")");
        } catch (Throwable t) {
            MOD.log("could not ask the track for its project", t);
        }
        try {
            aCy project = window instanceof aDi projectWindow ? projectWindow.MEj() : null;
            Object document = project == null ? null : project.t3();
            if (document instanceof nB3 source) return source;
            MOD.log("no project to save from (window " + Names.of(window) + ", document " + Names.of(document) + ")");
        } catch (Throwable t) {
            MOD.log("could not get the project from the window", t);
        }
        return null;
    }

    /** The project window: the widget itself, or (for a menu click on some inner widget) the active window. */
    static dvT findWindowFor(Object widget) { return findWindow(widget); }

    private static dvT findWindow(Object widget) {
        if (widget instanceof aDi window) return window;
        try {
            if (widget instanceof dws clicked && clicked.jg_() instanceof aDi owner) return owner;
        } catch (Throwable t) {
            MOD.log("no owning window: " + t);
        }
        try {
            for (Field f : dvT.class.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) && dvT.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    if (f.get(null) instanceof aDi window) return window;
                }
            }
        } catch (Throwable t) {
            MOD.log("no active window: " + t);
        }
        return null;
    }

    /** What Bitwig's debug tooling calls the window's selection. */
    private static Object windowSelection(dvT window) {
        if (window == null) return null;
        try {
            // a direct call, not a lookup by name: a name in a string isn't translated for other Bitwig builds
            return window.Nr();
        } catch (Throwable t) {
            MOD.log("window selection failed: " + t);
            return null;
        }
    }

    /** Bitwig's Chain device, by the id saved in presets and projects (the same in every build), not by its shown name. */
    private static final java.util.UUID CHAIN = java.util.UUID.fromString("c86d21fb-d544-4daf-a1bf-57de22aa320c");

    /** Puts a Chain device at the end of the track's devices, as Bitwig's own insert-device tool does. */
    private static OnC insertChain(kDX track) throws Exception {
        HCJ device = null;
        for (Object candidate : nkx.sxw()) {
            if (CHAIN.equals(((HCJ) candidate).sxw())) { device = (HCJ) candidate; break; }
        }
        if (device == null) { // by name only if the id ever changes
            for (Object candidate : nkx.sxw()) {
                if (((HCJ) candidate).PDZ().equalsIgnoreCase("Chain")) { device = (HCJ) candidate; break; }
            }
        }
        if (device == null) throw new IllegalStateException("no Chain device");
        OnC chain = OnC.KvU(device.sxw());
        IXS devices = ((fwd) track).LQO();
        devices.PDZ(chain, devices.yzu(), false, null);
        return chain;
    }
}
