package dev.local.arrangements;

import bitwig.obf.fwd; // a track
import bitwig.obf.aCy; // an open project
import bitwig.obf.aDi; // a project window
import bitwig.obf.dvT; // a window
import bitwig.obf.wPZ; // an arranger lane
import bitwig.obf.wli; // the global track (tempo, time signature, cue markers)
import com.bitwig.flt.app.ZCd; // the application's file handling: knows the active project
import com.bitwig.flt.document.core.iface.esF; // a project's document model
import com.bitwig.flt.document.core.iface.LI; // a track container
import com.bitwig.flt.document.core.master.nB3; // the project document, which opens and closes Undo steps
import com.bitwig.flt.document.core.master.tTS; // a track tree (the project's tracks, a group)
import com.bitwig.flt.document.core.master.J1X; // a node of a track tree
import com.bitwig.ramona.core.hjh; // a document object

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.stream.Stream;

/** Finds the project an action runs on, and every owner of arrangement data in it. */
final class Owners {
    private Owners() {}

    /**
     * The project of the window the action ran in. Tries, in order: the window's open project, the application's
     * active project, the tracks of the window's selection (the route the spike proved), and finally any track or
     * project held in the window's fields. Each miss is logged.
     */
    static nB3 project(Object widget) { return project(widget, true); }

    /** {@code log}: false for the Arrangements block, which asks often and before it's in a window. */
    static nB3 project(Object widget, boolean log) {
        boolean wasQuiet = quiet;
        quiet = !log;
        try { return find(widget); } finally { quiet = wasQuiet; }
    }

    private static boolean quiet; // only Bitwig's UI thread looks for projects

    private static void say(String line) { if (!quiet) Fields.MOD.log(line); }

    private static nB3 find(Object widget) {
        dvT window = null;
        try { window = TrackSelection.findWindow(widget); } catch (Throwable t) { say("finding the window failed: " + t); }
        nB3 project = null;
        if (window instanceof aDi projectWindow) {
            try { project = fromOpen(projectWindow.MEj(), "window project"); } catch (Throwable t) { say("window project failed: " + t); }
        }
        if (project == null) {
            try { project = fromOpen(ZCd.z31().zGS(), "active project"); } catch (Throwable t) { say("active project failed: " + t); }
        }
        if (project == null && window != null) {
            try {
                for (Object o : TrackSelection.tracksIn(TrackSelection.windowSelection(window))) {
                    fwd track = track(o);
                    if (track != null && (project = track.bU_().cc_()) != null) break;
                }
                if (project == null) say("selection gave no project");
            } catch (Throwable t) { say("selection route failed: " + t); }
        }
        if (project == null && window != null) project = search(window, 0, Collections.newSetFromMap(new IdentityHashMap<>()));
        if (project == null) say("no project found (widget " + name(widget) + ", window " + name(window) + ")");
        return project;
    }

    /** The open project (file and window state) of the window a widget is in, else the active one; null if none. */
    static aCy open(Object widget) {
        try {
            dvT window = TrackSelection.findWindow(widget);
            if (window instanceof aDi projectWindow && projectWindow.MEj() != null) return projectWindow.MEj();
        } catch (Throwable ignored) {
            // fall back to the active project
        }
        try { return ZCd.z31().zGS(); } catch (Throwable t) { return null; }
    }

    /** The open project whose document is this project: the active one, else any open project window's. */
    static aCy openOf(nB3 project) {
        java.lang.ref.WeakReference<aCy> known = OPEN.get(project);
        aCy seen = known == null ? null : known.get();
        if (seen != null) return seen;
        try {
            aCy active = ZCd.z31().zGS();
            if (active != null && projectOf(active) == project) return active;
        } catch (Throwable ignored) {
            // not the active one
        }
        return null;
    }

    /** The project document of an open project, or null. */
    static nB3 projectOf(aCy open) {
        boolean wasQuiet = quiet;
        quiet = true;
        try { return fromOpen(open, "open project"); } catch (Throwable t) { return null; } finally { quiet = wasQuiet; }
    }

    /** The project's file, or null while it has never been saved. */
    static java.io.File file(aCy open) {
        try {
            String path = open == null ? null : open.t3().Vll();
            return path == null || path.isEmpty() ? null : new java.io.File(path);
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * Each owner's saved identity: Bitwig's own track UUID (track_id, field 2641), which every track keeps in the
     * project file, read through the schema's UUID getter. The global track has none (it's matched as "global").
     */
    static Map<hjh, String> ids(nB3 project) {
        Map<hjh, String> ids = new IdentityHashMap<>();
        int missing = 0;
        for (hjh owner : all(project)) {
            if (owner instanceof wli) continue;
            String id = ownId(owner);
            if (id != null) ids.put(owner, id); else missing++;
        }
        if (missing > 0) Fields.MOD.log("track identity: " + missing + " track(s) have no UUID; they're matched by name");
        return ids;
    }

    private static String ownId(hjh owner) {
        try {
            java.util.UUID id = owner.nh_().t3(owner, TRACK_ID);
            return id == null ? null : id.toString();
        } catch (Throwable t) {
            return null;
        }
    }

    private static final int TRACK_ID = 2641;
    private static final int NAME_ID = 347;

    /**
     * A track's name as the user sees it, for matching tracks with no identity and for messages: its own name
     * (field 347), else the name Bitwig shows for it (derived from its instrument when the user never named it).
     */
    static String label(hjh owner) {
        if (owner instanceof wli) return "Global";
        try {
            String own = owner.nh_().upb(owner, NAME_ID);
            if (own != null && !own.isBlank()) return own;
        } catch (Throwable ignored) {
            // try the shown name
        }
        try {
            if (owner instanceof fwd track) {
                String shown = track.PfW();
                if (shown != null && !shown.isBlank()) return shown;
            }
        } catch (Throwable ignored) {
            // no name
        }
        return "Track";
    }

    /** A track's color as Bitwig writes it ("ff7f19"), or "" (the global track has none). */
    static String color(hjh owner) {
        try {
            if (!(owner instanceof com.bitwig.flt.document.core.master.UPl track)) return "";
            bitwig.obf.iK color = track.E1x() != null ? track.E1x() : track.Rik();
            return color == null ? "" : color.Ac();
        } catch (Throwable t) {
            Fields.MOD.log("reading a track's color failed: " + t);
            return "";
        }
    }

    /** Gives a track a color from {@link #color}. Never throws: a track in Bitwig's default color is still a track. */
    static void setColor(Object track, String color) {
        if (color == null || color.isEmpty()) return;
        try {
            if (track instanceof com.bitwig.flt.document.core.master.UPl to) to.sxw(bitwig.obf.iK.PDZ(color));
        } catch (Throwable t) {
            Fields.MOD.log("coloring a restored track (" + color + ") failed: " + t);
        }
    }

    /**
     * Which open project each project document belongs to, seen whenever one is found (for its file). Both sides are
     * weak: an open project holds its document, so a strong value would keep its own key, and the project, in memory.
     */
    private static final Map<nB3, java.lang.ref.WeakReference<aCy>> OPEN = Collections.synchronizedMap(new java.util.WeakHashMap<>());

    private static void remember(nB3 project, aCy open) { OPEN.put(project, new java.lang.ref.WeakReference<>(open)); }

    /** A closing project is forgotten. */
    static void closing(aCy open) {
        synchronized (OPEN) { OPEN.values().removeIf(o -> o.get() == null || o.get() == open); }
    }

    private static nB3 fromOpen(aCy open, String route) {
        if (open == null) { say(route + ": none"); return null; }
        esF document = open.t3();
        LI root = document == null ? null : document.stE().nRx();
        if (root instanceof tTS tracks) {
            nB3 project = tracks.cc_();
            if (project != null) remember(project, open);
            return project;
        }
        nB3 found = search(open, 0, Collections.newSetFromMap(new IdentityHashMap<>()));
        if (found != null) remember(found, open);
        if (found == null) say(route + ": root is " + name(root) + ", no project in " + name(open));
        return found;
    }

    /** Looks through an object's fields (not its methods, which could have effects) for a project or a track. */
    private static nB3 search(Object o, int depth, Set<Object> seen) {
        if (o == null || depth > 3 || !seen.add(o)) return null;
        if (o instanceof nB3 project) return project;
        if (o instanceof tTS tree) { try { return tree.cc_(); } catch (Throwable t) { return null; } }
        if (o instanceof fwd track) { try { return track.bU_().cc_(); } catch (Throwable t) { return null; } }
        String pkg = Names.of(o);
        if (!(pkg.startsWith("bitwig.") || pkg.startsWith("com.bitwig."))) return null;
        for (Class<?> c = o.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (java.lang.reflect.Field f : c.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                try {
                    f.setAccessible(true);
                    nB3 found = search(f.get(o), depth + 1, seen);
                    if (found != null) { say("project found through " + Names.simple(c) + "." + f.getName()); return found; }
                } catch (Throwable ignored) {
                    // not readable: try the next field
                }
            }
        }
        return null;
    }

    private static String name(Object o) { return Names.of(o); }

    /**
     * Every track of the project (group channels, effect tracks and the master included), then the global track.
     * Sources: the project's own walk (whose nodes give their track through ocs()), both track trees and the
     * project's own track. Spike dev.8 found all 64 tracks of a big project this way.
     */
    static List<hjh> all(nB3 project) {
        List<hjh> owners = new ArrayList<>();
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        Map<String, Integer> sources = new LinkedHashMap<>();
        BiConsumer<String, Object> take = (source, node) -> {
            fwd track = track(node);
            if (track != null && seen.add(track)) {
                owners.add(track);
                sources.merge(source, 1, Integer::sum);
            }
        };
        try (Stream<?> nodes = project.G3A(true)) { nodes.forEach(n -> take.accept("walk", n)); }
        catch (Throwable t) { Fields.MOD.log("project walk failed: " + t); }
        for (tTS tree : new tTS[] { project.eZk(), project.iEL() }) {
            if (tree == null) continue;
            try (Stream<?> nodes = tree.Riv(true)) { nodes.forEach(n -> take.accept("tree", n)); }
            catch (Throwable t) { Fields.MOD.log("tree walk failed: " + t); }
        }
        try { take.accept("project track", project.EuM()); } catch (Throwable t) { Fields.MOD.log("project track failed: " + t); }
        wli global = project.Vyi();
        if (global != null && seen.add(global)) owners.add(global);
        Fields.MOD.log("owners: " + owners.size() + " " + sources + (global != null ? " + global track" : ""));
        return owners;
    }

    /** The track behind a node: a track itself, a lane's track, or a tree node's track (a group's channel). */
    static fwd track(Object node) {
        if (node instanceof fwd track) return track;
        if (node instanceof wPZ lane) {
            try { return track(lane.yWs()); } catch (Throwable t) { return null; }
        }
        if (node instanceof J1X treeNode) {
            try { return treeNode.dmb(); } catch (Throwable t) { return null; }
        }
        return null;
    }
}
