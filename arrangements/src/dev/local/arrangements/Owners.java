package dev.local.arrangements;

import bitwig.obf.PiT; // a track
import bitwig.obf.aCG; // an open project
import bitwig.obf.aDs; // a project window
import bitwig.obf.dwe; // a window
import bitwig.obf.spA; // an arranger lane
import bitwig.obf.yrG; // the global track (tempo, time signature, cue markers)
import com.bitwig.flt.app.Hvv; // the application's file handling: knows the active project
import com.bitwig.flt.document.core.iface.bMt; // a project's document model
import com.bitwig.flt.document.core.iface.uVN; // a track container
import com.bitwig.flt.document.core.master.CmH; // the project document, which opens and closes Undo steps
import com.bitwig.flt.document.core.master.GJy; // a track tree (the project's tracks, a group)
import com.bitwig.flt.document.core.master.sJU; // a node of a track tree
import com.bitwig.ramona.core.ytz; // a document object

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
    static CmH project(Object widget) { return project(widget, true); }

    /** {@code log}: false for the Arrangements block, which asks often and before it's in a window. */
    static CmH project(Object widget, boolean log) {
        boolean wasQuiet = quiet;
        quiet = !log;
        try { return find(widget); } finally { quiet = wasQuiet; }
    }

    private static boolean quiet; // only Bitwig's UI thread looks for projects

    private static void say(String line) { if (!quiet) Fields.MOD.log(line); }

    private static CmH find(Object widget) {
        dwe window = null;
        try { window = TrackSelection.findWindow(widget); } catch (Throwable t) { say("finding the window failed: " + t); }
        CmH project = null;
        if (window instanceof aDs projectWindow) {
            try { project = fromOpen(projectWindow.DYQ(), "window project"); } catch (Throwable t) { say("window project failed: " + t); }
        }
        if (project == null) {
            try { project = fromOpen(Hvv.mEL().bvF(), "active project"); } catch (Throwable t) { say("active project failed: " + t); }
        }
        if (project == null && window != null) {
            try {
                for (Object o : TrackSelection.tracksIn(TrackSelection.windowSelection(window))) {
                    PiT track = track(o);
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
    static aCG open(Object widget) {
        try {
            dwe window = TrackSelection.findWindow(widget);
            if (window instanceof aDs projectWindow && projectWindow.DYQ() != null) return projectWindow.DYQ();
        } catch (Throwable ignored) {
            // fall back to the active project
        }
        try { return Hvv.mEL().bvF(); } catch (Throwable t) { return null; }
    }

    /** The open project whose document is this project: the active one, else any open project window's. */
    static aCG openOf(CmH project) {
        aCG seen = OPEN.get(project);
        if (seen != null) return seen;
        try {
            aCG active = Hvv.mEL().bvF();
            if (active != null && projectOf(active) == project) return active;
        } catch (Throwable ignored) {
            // not the active one
        }
        return null;
    }

    /** The project document of an open project, or null. */
    static CmH projectOf(aCG open) {
        boolean wasQuiet = quiet;
        quiet = true;
        try { return fromOpen(open, "open project"); } catch (Throwable t) { return null; } finally { quiet = wasQuiet; }
    }

    /** The project's file, or null while it has never been saved. */
    static java.io.File file(aCG open) {
        try {
            String path = open == null ? null : open.Anf().iEE();
            return path == null || path.isEmpty() ? null : new java.io.File(path);
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * Each owner's saved identity: Bitwig's own track UUID (track_id, field 2641), which every track keeps in the
     * project file, read through the schema's UUID getter. The global track has none (it's matched as "global").
     */
    static Map<ytz, String> ids(CmH project) {
        Map<ytz, String> ids = new IdentityHashMap<>();
        int missing = 0;
        for (ytz owner : all(project)) {
            if (owner instanceof yrG) continue;
            String id = ownId(owner);
            if (id != null) ids.put(owner, id); else missing++;
        }
        if (missing > 0) Fields.MOD.log("track identity: " + missing + " track(s) have no UUID; they're matched by name");
        return ids;
    }

    private static String ownId(ytz owner) {
        try {
            java.util.UUID id = owner.nh_().Anf(owner, TRACK_ID);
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
    static String label(ytz owner) {
        if (owner instanceof yrG) return "Global";
        try {
            String own = owner.nh_().MgQ(owner, NAME_ID);
            if (own != null && !own.isBlank()) return own;
        } catch (Throwable ignored) {
            // try the shown name
        }
        try {
            if (owner instanceof PiT track) {
                String shown = track.iVK();
                if (shown != null && !shown.isBlank()) return shown;
            }
        } catch (Throwable ignored) {
            // no name
        }
        return "Track";
    }

    /** Which open project each project document belongs to, seen whenever one is found (for its file). */
    private static final Map<CmH, aCG> OPEN = Collections.synchronizedMap(new java.util.WeakHashMap<>());

    private static CmH fromOpen(aCG open, String route) {
        if (open == null) { say(route + ": none"); return null; }
        bMt document = open.Anf();
        uVN root = document == null ? null : document.vNR().GwM();
        if (root instanceof GJy tracks) {
            CmH project = tracks.cc_();
            if (project != null) OPEN.put(project, open);
            return project;
        }
        CmH found = search(open, 0, Collections.newSetFromMap(new IdentityHashMap<>()));
        if (found != null) OPEN.put(found, open);
        if (found == null) say(route + ": root is " + name(root) + ", no project in " + name(open));
        return found;
    }

    /** Looks through an object's fields (not its methods, which could have effects) for a project or a track. */
    private static CmH search(Object o, int depth, Set<Object> seen) {
        if (o == null || depth > 3 || !seen.add(o)) return null;
        if (o instanceof CmH project) return project;
        if (o instanceof GJy tree) { try { return tree.cc_(); } catch (Throwable t) { return null; } }
        if (o instanceof PiT track) { try { return track.bU_().cc_(); } catch (Throwable t) { return null; } }
        String pkg = o.getClass().getName();
        if (!(pkg.startsWith("bitwig.") || pkg.startsWith("com.bitwig."))) return null;
        for (Class<?> c = o.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (java.lang.reflect.Field f : c.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                try {
                    f.setAccessible(true);
                    CmH found = search(f.get(o), depth + 1, seen);
                    if (found != null) { say("project found through " + c.getSimpleName() + "." + f.getName()); return found; }
                } catch (Throwable ignored) {
                    // not readable: try the next field
                }
            }
        }
        return null;
    }

    private static String name(Object o) { return o == null ? "null" : o.getClass().getName(); }

    /**
     * Every track of the project (group channels, effect tracks and the master included), then the global track.
     * Sources: the project's own walk (whose nodes give their track through ocs()), both track trees and the
     * project's own track. Spike dev.8 found all 64 tracks of a big project this way.
     */
    static List<ytz> all(CmH project) {
        List<ytz> owners = new ArrayList<>();
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        Map<String, Integer> sources = new LinkedHashMap<>();
        BiConsumer<String, Object> take = (source, node) -> {
            PiT track = track(node);
            if (track != null && seen.add(track)) {
                owners.add(track);
                sources.merge(source, 1, Integer::sum);
            }
        };
        try (Stream<?> nodes = project.y3f(true)) { nodes.forEach(n -> take.accept("walk", n)); }
        catch (Throwable t) { Fields.MOD.log("project walk failed: " + t); }
        for (GJy tree : new GJy[] { project.svk(), project.mum() }) {
            if (tree == null) continue;
            try (Stream<?> nodes = tree.ogS(true)) { nodes.forEach(n -> take.accept("tree", n)); }
            catch (Throwable t) { Fields.MOD.log("tree walk failed: " + t); }
        }
        try { take.accept("project track", project.YuE()); } catch (Throwable t) { Fields.MOD.log("project track failed: " + t); }
        yrG global = project.jPe();
        if (global != null && seen.add(global)) owners.add(global);
        Fields.MOD.log("owners: " + owners.size() + " " + sources + (global != null ? " + global track" : ""));
        return owners;
    }

    /** The track behind a node: a track itself, a lane's track, or a tree node's track (a group's channel). */
    static PiT track(Object node) {
        if (node instanceof PiT track) return track;
        if (node instanceof spA lane) {
            try { return track(lane.HGy()); } catch (Throwable t) { return null; }
        }
        if (node instanceof sJU treeNode) {
            try { return treeNode.ocs(); } catch (Throwable t) { return null; }
        }
        return null;
    }
}
