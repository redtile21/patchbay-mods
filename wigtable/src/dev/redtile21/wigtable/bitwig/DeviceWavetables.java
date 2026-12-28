package dev.redtile21.wigtable.bitwig;

// Bitwig names are macOS 6.1.10 (compile jar); retarget-mod.py translates them to Windows 6.1.4 for release.
import bitwig.obf.bV; // a wavetable reference held by a wavetable atom (file + frame size + frame count)
import bitwig.obf.cZl; // the wavetable atom: Polymer's Wavetable oscillator, Grid Wavetable module, Wavetable LFO
import bitwig.obf.bjf; // the Wavetable LFO's atom (schema "wavetable_lfo_atom")
import bitwig.obf.dmw; // a parsed wavetable file
import bitwig.obf.dWr; // a selection (right-click menus of modules, modulators, device sections)
import bitwig.obf.dmA; // a wavetable file reader (one per format: .wt, WAV clm chunk, ...)
import bitwig.obf.PdY; // a device (what the device right-click menu is opened on)
import com.bitwig.base.io.IBR; // Bitwig's file path
import com.bitwig.flt.document.core.master.iXv; // a library item: file, metadata, origin
import com.bitwig.flt.document.core.master.device.Uek; // a module: a Grid module, or a Polymer section
import com.bitwig.flt.document.core.master.zVN; // the document value inside a wavetable reference
import com.bitwig.flt.document.core.master.I2M; // a loaded library item: the loaded object + its library item
import com.bitwig.flt.document.core.master.JqT; // the wavetable resource: file, frame size, frame count
import com.bitwig.ramona.core.hjh; // base of every document object (parent, children by schema)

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
    public static List<cZl> find(Object target) {
        List<cZl> out = new ArrayList<>();
        collect(target, out, 0);
        return out;
    }

    private static void collect(Object target, List<cZl> out, int depth) {
        if (target == null || depth > 2) return;
        if (target instanceof dWr selection) {
            // A selection menu (Grid module, modulator, device section): the object the selection is about, as
            // Bitwig's own module selection reads it for its menu entries.
            collect(selection.Qlb().getValue(), out, depth + 1);
            return;
        }
        if (target instanceof hjh node) {
            Object up = node.cyM(cZl.class); // nearest ancestor-or-self that is a wavetable atom
            if (up instanceof cZl atom) {
                if (!out.contains(atom)) out.add(atom);
                return;
            }
            // A knob sits beside its wavetable, not inside it: knob < parameter group < module, with the wavetable
            // atom another child of the module (Polymer's oscillator and Grid modules are both modules). Search
            // outwards level by level and stop at the knob's own module, so a filter knob never finds the
            // oscillator next door. A device or modulator target is searched whole.
            for (hjh level = node; level != null; level = level.K_()) { // L_(): the owner
                descend(level, out);
                if (!out.isEmpty() || level instanceof Uek || level instanceof PdY) return;
            }
            return;
        }
        if (target instanceof Iterable<?> items) {
            for (Object item : items) collect(item, out, depth + 1);
        }
    }

    /** Breadth-first through the document's owned children (each object's schema lists its child fields). */
    private static void descend(hjh root, List<cZl> out) {
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        ArrayDeque<hjh> queue = new ArrayDeque<>();
        queue.add(root);
        seen.add(root);
        while (!queue.isEmpty() && seen.size() < MAX_VISITED) {
            hjh node = queue.poll();
            if (node instanceof cZl atom) {
                if (!out.contains(atom)) out.add(atom);
                continue; // a wavetable atom holds no further atoms
            }
            List<?> children = node.wql(null); // every owned child, all child fields of the schema
            if (children == null) continue;
            for (Object c : children) {
                if (c instanceof hjh child && seen.add(child)) queue.add(child);
            }
        }
    }

    /**
     * The active window's selected device: the cursor device of the current track, as the controller API's cursor
     * device follows it (the path bo3k's insert-device-via-shortcut uses, in 6.1.7 names). Null when there is none.
     */
    public static PdY selectedDevice() {
        com.bitwig.flt.app.ZCd app = com.bitwig.flt.app.ZCd.z31(); // the application
        if (app == null) return null;
        bitwig.obf.aDt active = app.tUk(); // the active window
        if (active == null) return null;
        bitwig.obf.aDi window = active.BEU(); // its project window
        if (window == null) return null;
        bitwig.obf.aCy project = window.MEj(); // the window's project (document and selections)
        if (project == null) return null;
        bitwig.obf.bki tracks = project.KBl(); // its track selection
        if (tracks == null) return null;
        bitwig.obf.Jpn selection = tracks.FUU(); // the selection with its cursor
        if (selection == null) return null;
        Object cursor = selection.BEU(); // the current track
        if (!(cursor instanceof com.bitwig.flt.document.core.iface.iAY track)) return null;
        bitwig.obf.kDX holder = track.z31(); // what holds the track's devices
        if (holder == null || holder.rrw() == null) return null;
        bitwig.obf.GBD devices = holder.rrw().Nr(); // its device selection
        return devices == null ? null : devices.sxw(); // the cursor device
    }

    /**
     * The top of the atom's owner chain. While the device is in a project this is the project's document; a deleted
     * device is detached, so its chain ends lower down (and Bitwig's Undo puts it back under the same top).
     */
    public static Object root(cZl atom) {
        hjh node = atom;
        for (int i = 0; i < 10_000; i++) {
            hjh up = node.K_(); // the owner
            if (up == null) return node;
            node = up;
        }
        return node;
    }

    /** The atom's place under its owner-chain top: the index of each object among its owner's children. */
    public static int[] path(cZl atom) {
        ArrayDeque<Integer> steps = new ArrayDeque<>();
        hjh node = atom;
        for (int guard = 0; guard < 10_000; guard++) {
            hjh up = node.K_(); // the owner
            if (up == null) break;
            List<?> children = up.wql(null); // every owned child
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
    public static cZl resolve(Object root, int[] path) {
        if (!(root instanceof hjh node) || path == null) return null;
        for (int step : path) {
            List<?> children = node.wql(null);
            if (children == null || step >= children.size() || !(children.get(step) instanceof hjh child)) return null;
            node = child;
        }
        return node instanceof cZl atom ? atom : null;
    }

    /**
     * Where the atom is, by the names Bitwig shows: its track, the devices it is nested in and its module, as in
     * "Bass › Polymer › Wavetable". Falls back to "a wavetable device".
     */
    public static String place(cZl atom) {
        ArrayDeque<String> parts = new ArrayDeque<>();
        try {
            hjh o = atom;
            for (int guard = 0; o != null && guard < 64; guard++) {
                boolean track = o instanceof com.bitwig.flt.document.core.iface.iAY && !(o instanceof PdY);
                // The project's root group is a channel with no channel above it: not shown.
                if (track && o.K_() != null && o.K_().cyM(com.bitwig.flt.document.core.iface.iAY.class) == null) break;
                if ((track || o instanceof PdY || o instanceof Uek) && o instanceof bitwig.obf.xrs named) {
                    String n = named.aG_(); // the display name
                    if (n != null && !n.isBlank() && !n.trim().equals(parts.peekFirst())) parts.addFirst(n.trim());
                }
                if (track) break; // the track is the outermost part
                o = o.K_();
            }
        } catch (Throwable t) {
            WigTableMod.log("naming a wavetable's place failed", t);
        }
        // A Wavetable LFO (modulator or Grid module) sits inside its device without a module name of its own: say so,
        // or it reads as the device's oscillator.
        if (isLfo(atom) && !"Wavetable LFO".equals(parts.peekLast())) parts.addLast("Wavetable LFO");
        return parts.isEmpty() ? "a wavetable device" : String.join(" › ", parts);
    }

    /** A Wavetable LFO's atom (the modulator or the Grid module), not an oscillator's. */
    public static boolean isLfo(cZl atom) {
        return atom instanceof bjf;
    }

    /** The file the atom's current table came from, or null when it has none. */
    public static File currentFile(cZl atom) {
        return fileOf(atom.kl()); // the atom's current wavetable reference
    }

    /** The file a wavetable reference was loaded from, or null when it has none. */
    public static File fileOf(bV ref) {
        if (ref == null) return null;
        zVN value = ref.KvU(); // the reference's document value
        if (value == null) return null;
        JqT resource = value.FUU(); // the wavetable resource
        if (resource == null) return null;
        IBR path = resource.sxw(); // the resource's file
        return path == null ? null : path.sxw(); // as a java.io.File
    }

    /** A line for the log and the toast: the atom's kind and its current table. */
    public static String describe(cZl atom) {
        File f = null;
        try {
            f = currentFile(atom);
        } catch (Throwable t) {
            WigTableMod.log("reading current wavetable failed", t);
        }
        return Names.of(atom) + ": " + (f == null ? "(no wavetable)" : f.getPath());
    }

    /**
     * The frame size Bitwig cuts {@code file} at, from the reader that loads it for a device (so whatever decides it
     * there decides it here); 0 when it can't read the file as a wavetable.
     */
    public static int frameSize(File file) {
        try {
            IBR path = new IBR(file);
            dmA reader = dmA.sxw(path.PDZ()); // the reader for the file's type
            dmw table = reader == null ? null : reader.PDZ(path.hHo()); // reads its header
            return table == null ? 0 : table.sxw(); // samples in one frame
        } catch (Throwable t) {
            WigTableMod.log("Bitwig can't read " + file.getName() + " as a wavetable (" + t + ")");
            return 0;
        }
    }

    /**
     * Loads {@code file} into the atom the way Bitwig does for a file picked in its browser. Runs on Bitwig's UI
     * thread; the atom opens and closes its own Undo step.
     *
     * @throws IllegalStateException when Bitwig has no reader for the file or can't parse it
     */
    public static void load(cZl atom, File file) {
        IBR path = new IBR(file); // Bitwig's path for a java.io.File
        dmA reader = dmA.sxw(path.PDZ()); // the reader for the file's type
        if (reader == null) throw new IllegalStateException("Bitwig has no wavetable reader for " + file);
        dmw table = reader.PDZ(path.hHo()); // parse it
        if (table == null) throw new IllegalStateException("Bitwig could not read " + file);
        JqT resource = JqT.sxw(path, table); // the document's wavetable resource for the parsed file
        bV ref = bV.sxw(resource); // a reference to it, as the atom holds
        I2M item = new I2M(ref, new iXv(path, null, null)); // "loaded from this file", no library metadata
        atom.sxw(ref, item, false); // load: Undo step "Load Wavetable Resource", set, notify the device
    }
}
