package dev.redtile21.wavetableeditor.bitwig;

// Bitwig names are Windows 6.1.7 (compile jar); retarget.py translates them to Windows 6.1.4 for release.
import bitwig.obf.Uzf; // a wavetable reference held by a wavetable atom (file + frame size + frame count)
import bitwig.obf.VPK; // the wavetable atom: Polymer's Wavetable oscillator, Grid Wavetable module, Wavetable LFO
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
