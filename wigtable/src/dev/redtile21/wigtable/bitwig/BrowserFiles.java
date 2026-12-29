package dev.redtile21.wigtable.bitwig;

// Bitwig names are macOS 6.1.10 (compile jar); retarget-mod.py translates them to Windows 6.1.4 for release.
import bitwig.obf.Dd; // a result in the browser's list (a file, a preset, a device...)
import bitwig.obf.Dh; // a browser item that stands for a result (Dd)

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The .wt, .wav, .flac or .bwcurve file behind an item in Bitwig's browser. Search results are {@code Dd} rows; the browser's folder
 * view lists plain {@code java.io.File}s (live test 7, macOS 6.1.10), in the same results list, so Framework: Actions
 * and Menus offers Open in WigTable on both once the file is found here.
 */
final class BrowserFiles {

    private BrowserFiles() {
    }

    /** The .wt, .wav or .flac file an item in Bitwig's browser stands for, or null. */
    static File of(Object item) {
        File f = file(item);
        if (f == null) return null;
        String n = f.getName().toLowerCase(Locale.ROOT);
        return n.endsWith(".wt") || n.endsWith(".wav") || n.endsWith(".flac") ? f : null;
    }

    /** The Bitwig curve files among items in Bitwig's browser. */
    static List<File> curves(List<?> items) {
        List<File> out = new ArrayList<>();
        for (Object item : items) {
            File f = file(item);
            if (CurveFiles.is(f)) out.add(f);
        }
        return out;
    }

    private static File file(Object item) {
        try {
            File f = null;
            if (item instanceof File file) f = file; // the folder view
            else if (item instanceof com.bitwig.base.io.IBR path) f = path.sxw();
            else {
                Dd row = item instanceof Dd d ? d : item instanceof Dh h ? h.oWP() : null; // Dh: what it stands for
                if (row != null) {
                    com.bitwig.base.io.IBR path = row.z31(); // the result's file, when it has one
                    f = path != null ? path.sxw() : row.beK();
                }
            }
            return f == null || !f.isFile() ? null : f;
        } catch (Throwable t) {
            WigTableMod.log("reading a browser item's file failed on " + Names.of(item), t);
            return null;
        }
    }
}
