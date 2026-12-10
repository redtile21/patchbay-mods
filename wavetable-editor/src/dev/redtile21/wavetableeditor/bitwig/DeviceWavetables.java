package dev.redtile21.wavetableeditor.bitwig;

// Bitwig names are Windows 6.1.7 (compile jar); retarget.py translates them to Windows 6.1.4 for release.
import bitwig.obf.Uzf; // a wavetable reference held by a wavetable atom (file + frame size + frame count)
import bitwig.obf.VPK; // the wavetable atom: Polymer's Wavetable oscillator, Grid Wavetable module, Wavetable LFO
import bitwig.obf.Zic; // the Wavetable LFO's atom (schema "wavetable_lfo_atom")
import bitwig.obf.dmA; // a parsed wavetable file
import bitwig.obf.dWk; // a selection (right-click menus of modules, modulators, device sections)
import bitwig.obf.dmF; // a wavetable file reader (one per format: .wt, WAV clm chunk, ...)
import bitwig.obf.sgf; // a device (what the device right-click menu is opened on)
import com.bitwig.base.io.Lpf; // Bitwig's file path
import com.bitwig.flt.document.core.master.Awj; // a library item: file, metadata, origin
import com.bitwig.flt.document.core.master.device.ZFS; // a module: a Grid module, or a Polymer section
import com.bitwig.flt.document.core.master.GqW; // the document value inside a wavetable reference
import com.bitwig.flt.document.core.master.guI; // a loaded library item: the loaded object + its library item
import com.bitwig.flt.document.core.master.lYN; // the wavetable resource: file, frame size, frame count
import com.bitwig.ramona.core.ytz; // base of every document object (parent, children by schema)

import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * Finds the wavetable atoms behind what the user right-clicked, reads their current table and loads a new one.
 *
 * <p>Loading follows Bitwig's own path when a wavetable is picked from a file: the file's reader parses it, the result
 * becomes a wavetable resource and reference, and the atom's own load method installs it inside its own Undo step
 * ("Load Wavetable Resource").
 */
public final class DeviceWavetables {

    /** A device's whole object tree is small (hundreds of objects); this only guards against a cycle we missed. */
    private static final int MAX_VISITED = 20_000;

    private DeviceWavetables() {
    }

    /**
     * The wavetable atoms for a right-click target: the atom above it (a knob of a Wavetable oscillator), or every atom
     * below it (a Polymer device, a Grid device, a modulator). Selections that are lists are searched item by item.
     */
    public static List<VPK> find(Object target) {
        List<VPK> out = new ArrayList<>();
        collect(target, out, 0);
        return out;
    }

    private static void collect(Object target, List<VPK> out, int depth) {
        if (target == null || depth > 2) return;
        if (target instanceof dWk selection) {
            // A selection menu (Grid module, modulator, device section): the object the selection is about, as
            // Bitwig's own module selection reads it for its menu entries.
            collect(selection.oHY().getValue(), out, depth + 1);
            return;
        }
        if (target instanceof ytz node) {
            Object up = node.unz(VPK.class); // nearest ancestor-or-self that is a wavetable atom
            if (up instanceof VPK atom) {
                if (!out.contains(atom)) out.add(atom);
                return;
            }
            // A knob sits beside its wavetable, not inside it: knob < parameter group < module, with the wavetable
            // atom another child of the module (Polymer's oscillator and Grid modules are both modules). Search
            // outwards level by level and stop at the knob's own module, so a filter knob never finds the
            // oscillator next door. A device or modulator target is searched whole.
            for (ytz level = node; level != null; level = level.L_()) { // L_(): the owner
                descend(level, out);
                if (!out.isEmpty() || level instanceof ZFS || level instanceof sgf) return;
            }
            return;
        }
        if (target instanceof Iterable<?> items) {
            for (Object item : items) collect(item, out, depth + 1);
        }
    }

    /** Breadth-first through the document's owned children (each object's schema lists its child fields). */
    private static void descend(ytz root, List<VPK> out) {
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        ArrayDeque<ytz> queue = new ArrayDeque<>();
        queue.add(root);
        seen.add(root);
        while (!queue.isEmpty() && seen.size() < MAX_VISITED) {
            ytz node = queue.poll();
            if (node instanceof VPK atom) {
                if (!out.contains(atom)) out.add(atom);
                continue; // a wavetable atom holds no further atoms
            }
            List<?> children = node.vUU(null); // every owned child, all child fields of the schema
            if (children == null) continue;
            for (Object c : children) {
                if (c instanceof ytz child && seen.add(child)) queue.add(child);
            }
        }
    }

    /**
     * The active window's selected device: the cursor device of the current track, as the controller API's cursor
     * device follows it (the path bo3k's insert-device-via-shortcut uses, in 6.1.7 names). Null when there is none.
     */
    public static sgf selectedDevice() {
        com.bitwig.flt.app.Hvv app = com.bitwig.flt.app.Hvv.mEL(); // the application
        if (app == null) return null;
        bitwig.obf.aDE active = app.cCV(); // the active window
        if (active == null) return null;
        bitwig.obf.aDs window = active.tWW(); // its project window
        if (window == null) return null;
        bitwig.obf.aCG project = window.DYQ(); // the window's project (document and selections)
        if (project == null) return null;
        bitwig.obf.bkE tracks = project.nhI(); // its track selection
        if (tracks == null) return null;
        bitwig.obf.AuR selection = tracks.BBg(); // the selection with its cursor
        if (selection == null) return null;
        Object cursor = selection.tWW(); // the current track
        if (!(cursor instanceof com.bitwig.flt.document.core.iface.Pb1 track)) return null;
        bitwig.obf.YCD holder = track.mEL(); // what holds the track's devices
        if (holder == null || holder.rcd() == null) return null;
        bitwig.obf.xKO devices = holder.rcd().scr(); // its device selection
        return devices == null ? null : devices.beI(); // the cursor device
    }

    /**
     * The top of the atom's owner chain. While the device is in a project this is the project's document; a deleted
     * device is detached, so its chain ends lower down (and Bitwig's Undo puts it back under the same top).
     */
    public static Object root(VPK atom) {
        ytz node = atom;
        for (int i = 0; i < 10_000; i++) {
            ytz up = node.L_(); // the owner
            if (up == null) return node;
            node = up;
        }
        return node;
    }

    /** The atom's place under its owner-chain top: the index of each object among its owner's children. */
    public static int[] path(VPK atom) {
        ArrayDeque<Integer> steps = new ArrayDeque<>();
        ytz node = atom;
        for (int guard = 0; guard < 10_000; guard++) {
            ytz up = node.L_(); // the owner
            if (up == null) break;
            List<?> children = up.vUU(null); // every owned child
            int index = -1;
            for (int i = 0; children != null && i < children.size(); i++) {
                if (children.get(i) == node) {
                    index = i;
                    break;
                }
            }
            if (index < 0) return null;
            steps.addFirst(index);
            node = up;
        }
        int[] out = new int[steps.size()];
        int i = 0;
        for (int step : steps) out[i++] = step;
        return out;
    }

    /** What is at {@code path} under {@code root} now, if it is a wavetable atom. */
    public static VPK resolve(Object root, int[] path) {
        if (!(root instanceof ytz node) || path == null) return null;
        for (int step : path) {
            List<?> children = node.vUU(null);
            if (children == null || step >= children.size() || !(children.get(step) instanceof ytz child)) return null;
            node = child;
        }
        return node instanceof VPK atom ? atom : null;
    }

    /**
     * Where the atom is, by the names Bitwig shows: its track, the devices it is nested in and its module, as in
     * "Bass › Polymer › Wavetable". Falls back to "a wavetable device".
     */
    public static String place(VPK atom) {
        ArrayDeque<String> parts = new ArrayDeque<>();
        try {
            ytz o = atom;
            for (int guard = 0; o != null && guard < 64; guard++) {
                boolean track = o instanceof com.bitwig.flt.document.core.iface.Pb1 && !(o instanceof sgf);
                // The project's root group is a channel with no channel above it: not shown.
                if (track && o.L_() != null && o.L_().unz(com.bitwig.flt.document.core.iface.Pb1.class) == null) break;
                if ((track || o instanceof sgf || o instanceof ZFS) && o instanceof bitwig.obf.lNI named) {
                    String n = named.aH_(); // the display name
                    if (n != null && !n.isBlank() && !n.trim().equals(parts.peekFirst())) parts.addFirst(n.trim());
                }
                if (track) break; // the track is the outermost part
                o = o.L_();
            }
        } catch (Throwable t) {
            WavetableEditorMod.log("naming a wavetable's place failed", t);
        }
        // A Wavetable LFO (modulator or Grid module) sits inside its device without a module name of its own: say so,
        // or it reads as the device's oscillator.
        if (isLfo(atom) && !"Wavetable LFO".equals(parts.peekLast())) parts.addLast("Wavetable LFO");
        return parts.isEmpty() ? "a wavetable device" : String.join(" › ", parts);
    }

    /** A Wavetable LFO's atom (the modulator or the Grid module), not an oscillator's. */
    public static boolean isLfo(VPK atom) {
        return atom instanceof Zic;
    }

    /** The file the atom's current table came from, or null when it has none. */
    public static File currentFile(VPK atom) {
        Uzf ref = atom.TaR(); // the atom's current wavetable reference
        if (ref == null) return null;
        GqW value = ref.Bqk(); // the reference's document value
        if (value == null) return null;
        lYN resource = value.BBg(); // the wavetable resource
        if (resource == null) return null;
        Lpf path = resource.beI(); // the resource's file
        return path == null ? null : path.beI(); // as a java.io.File
    }

    /** A line for the log and the toast: the atom's kind and its current table. */
    public static String describe(VPK atom) {
        File f = null;
        try {
            f = currentFile(atom);
        } catch (Throwable t) {
            WavetableEditorMod.log("reading current wavetable failed", t);
        }
        return Names.of(atom) + ": " + (f == null ? "(no wavetable)" : f.getPath());
    }

    /**
     * Loads {@code file} into the atom the way Bitwig does for a file picked in its browser. Runs on Bitwig's UI
     * thread; the atom opens and closes its own Undo step.
     *
     * @throws IllegalStateException when Bitwig has no reader for the file or can't parse it
     */
    public static void load(VPK atom, File file) {
        Lpf path = new Lpf(file); // Bitwig's path for a java.io.File
        dmF reader = dmF.beI(path.Gef()); // the reader for the file's type
        if (reader == null) throw new IllegalStateException("Bitwig has no wavetable reader for " + file);
        dmA table = reader.Gef(path.Heb()); // parse it
        if (table == null) throw new IllegalStateException("Bitwig could not read " + file);
        lYN resource = lYN.beI(path, table); // the document's wavetable resource for the parsed file
        Uzf ref = Uzf.beI(resource); // a reference to it, as the atom holds
        guI item = new guI(ref, new Awj(path, null, null)); // "loaded from this file", no library metadata
        atom.beI(ref, item, false); // load: Undo step "Load Wavetable Resource", set, notify the device
    }
}
