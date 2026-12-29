package dev.redtile21.wigtable.bitwig;

// Bitwig names are macOS 6.1.10 (compile jar); retarget-mod.py translates them to Windows 6.1.4 for release.
import bitwig.obf.INJ; // an insert that runs when the drop lands (synchronous)
import bitwig.obf.J1X; // a drag's data source
import bitwig.obf.KfO; // insert options
import bitwig.obf.MI2; // Bitwig's curve data source: the curves a drag carries
import bitwig.obf.bV; // a wavetable reference (file + frame size + frame count)
import bitwig.obf.dKL; // where a drag is, over a drop target
import bitwig.obf.dKc; // a drop target
import bitwig.obf.dpL; // a widget wrapped as a drop area (schema data_source_drop_area_widget)
import bitwig.obf.dws; // a widget
import bitwig.obf.epR; // a drag's data (from the system or from Bitwig), by type
import bitwig.obf.kS; // one of Bitwig's curves
import bitwig.obf.gTr; // Bitwig's wavetable data source: the references a drag carries
import bitwig.obf.waJ; // an insert (what a drop does)
import bitwig.obf.zVN; // an insertion point (where a drop goes)

import dev.redtile21.wigtable.core.BwCurve;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Dropping curves ({@code .bwcurve}, from Finder, Explorer or Bitwig's browser) replaces the selected frame, or with several
 * adds each as a frame after it.
 * Dropping a wavetable on the WigTable panel opens it: a {@code .wt}, {@code .wav} or {@code .flac} file dragged from
 * Finder or Explorer, or a wavetable dragged from Bitwig's browser. The panel is wrapped in Bitwig's own drop area
 * ({@code dpL}), which asks this target for an insertion point while the drag is over it and runs that point's
 * insert when the drop lands. Live test 7 (macOS 6.1.10): Finder drags arrive as files in the drag's data (the
 * source is {@code rLQ}); drags from Bitwig's browser open too.
 */
final class FileDrop implements dKc {

    private FileDrop() {
    }

    /** {@code content} as a drop area that opens dropped wavetables in WigTable. */
    static Object wrap(dws content) {
        try {
            return dpL.sxw(content, new FileDrop());
        } catch (Throwable t) {
            WigTableMod.log("making the panel a drop area failed; drag and drop is off", t);
            return content;
        }
    }

    @Override
    public zVN sxw(J1X source, dKL where) {
        try {
            List<File> outside = ours(osFiles(where));
            boolean known = source instanceof gTr || source instanceof MI2 || canBe(source) || canBeCurves(source);
            if (outside.isEmpty() && !known) return null; // not ours: no highlight, no drop
            return new Point(outside);
        } catch (Throwable t) {
            WigTableMod.log("reading a drag over the panel failed", t);
            return null;
        }
    }

    /** The files of a drag from Finder or Explorer; empty for a drag inside Bitwig. */
    private static List<File> osFiles(dKL where) {
        // Only epR here: Bitwig's own helper for this (epW on macOS 6.1.10) has no counterpart in Windows 6.1.4.
        List<File> out = new ArrayList<>();
        try {
            epR data = where == null ? null : where.PDZ(); // the drag's data, when the system carries one
            if (data == null) return out;
            List<?> files = data.oUy(File.class); // as files, when Bitwig can convert it
            if (files != null) for (Object f : files) if (f instanceof File file) out.add(file);
            if (!out.isEmpty()) return out;
            String uris = data.sxw("text/uri-list"); // else the list of file URIs itself
            if (uris != null) {
                for (String line : uris.split("\r?\n")) {
                    line = line.strip();
                    if (line.isEmpty() || line.startsWith("#") || !line.startsWith("file:")) continue;
                    try {
                        out.add(new File(new java.net.URI(line)));
                    } catch (IllegalArgumentException | java.net.URISyntaxException bad) {
                        // not a local file
                    }
                }
            }
        } catch (Throwable t) {
            WigTableMod.log("reading the system's drag data failed", t);
        }
        return out;
    }

    /** Whether Bitwig can turn the drag into wavetables (a .wt or wavetable WAV from its browser, say). */
    private static boolean canBe(J1X source) {
        try {
            return source != null
                    && source.PDZ(com.bitwig.flt.document.core.iface.clipboard.wavetable.A1A.class);
        } catch (Throwable t) {
            return false;
        }
    }

    /** Whether Bitwig can turn the drag into curves (a .bwcurve from its browser, or a curve from an editor). */
    private static boolean canBeCurves(J1X source) {
        try {
            return source != null && source.PDZ(com.bitwig.flt.document.core.iface.clipboard.curve.A1A.class);
        } catch (Throwable t) {
            return false;
        }
    }

    /** The curves a drag inside Bitwig carries; empty when it carries none. */
    private static List<BwCurve> curves(J1X source) {
        List<BwCurve> out = new ArrayList<>();
        Object data = source instanceof MI2 ? source : null;
        if (data == null && canBeCurves(source)) {
            try {
                data = source.oUy(com.bitwig.flt.document.core.iface.clipboard.curve.A1A.class);
            } catch (Throwable t) {
                WigTableMod.log("converting a drag to curves failed on " + Names.of(source), t);
            }
        }
        if (data instanceof MI2 m) {
            for (Object o : m.pHP()) if (o instanceof kS c) out.add(CurveFiles.of(c));
        }
        return out;
    }

    /** The files among {@code files} that a drop takes: wavetables and curves. */
    private static List<File> ours(List<File> files) {
        List<File> out = tables(files);
        for (File f : files) if (f.isFile() && CurveFiles.is(f)) out.add(f);
        return out;
    }

    /** Curves go into the open table; otherwise the first wavetable opens. Runs on Bitwig's UI thread. */
    private static void drop(J1X source, List<File> outside) {
        if (!outside.isEmpty()) {
            List<File> curves = outside.stream().filter(CurveFiles::is).toList();
            if (curves.isEmpty()) open(outside);
            else EditorSession.INSTANCE.addCurves(curves);
            return;
        }
        List<File> tables = source instanceof MI2 ? List.of() : tables(files(source));
        List<BwCurve> curves = tables.isEmpty() ? curves(source) : List.of();
        if (curves.isEmpty()) open(tables);
        else EditorSession.INSTANCE.addBitwigCurves(curves);
    }

    /** The .wt, .wav and .flac files among {@code files}. */
    static List<File> tables(List<File> files) {
        List<File> out = new ArrayList<>();
        for (File f : files) {
            String n = f.getName().toLowerCase(Locale.ROOT);
            if (f.isFile() && (n.endsWith(".wt") || n.endsWith(".wav") || n.endsWith(".flac"))) out.add(f);
        }
        return out;
    }

    /** The files a wavetable data source carries: from the drag itself, else converted by Bitwig. */
    private static List<File> files(J1X source) {
        Object tables = source instanceof gTr ? source : null;
        if (tables == null) {
            try {
                tables = source.oUy(com.bitwig.flt.document.core.iface.clipboard.wavetable.A1A.class);
            } catch (Throwable t) {
                WigTableMod.log("converting a drag to wavetables failed on " + Names.of(source), t);
            }
        }
        List<File> out = new ArrayList<>();
        if (tables instanceof gTr g) {
            for (Object o : g.pHP()) {
                File f = o instanceof bV ref ? DeviceWavetables.fileOf(ref) : null;
                if (f != null) out.add(f);
            }
        }
        return out;
    }

    /** Opens the first table dropped; says so when there were more. Runs on Bitwig's UI thread. */
    private static void open(List<File> files) {
        if (files.isEmpty()) {
            EditorSession.INSTANCE.setStatus("Nothing to open: WigTable takes .wt, .wav and .flac files, and .bwcurve files "
                    + "as frames.");
            return;
        }
        File first = files.get(0);
        EditorSession.INSTANCE.openFile(first);
        if (files.size() > 1) {
            EditorSession.INSTANCE.setStatus("Opened " + first.getName() + "; WigTable edits one table at a time, so the "
                    + (files.size() - 1) + " other file" + (files.size() > 2 ? "s were" : " was") + " left out.");
        }
    }

    /** Where a drop on the panel goes. Any data source: the insert sorts out what it carries. */
    private static final class Point extends zVN {
        private final List<File> outside;

        Point(List<File> outside) {
            this.outside = outside;
        }

        @Override
        public boolean sxw(zVN other) { // the same place
            return other instanceof Point p && p.outside.equals(outside);
        }

        @Override
        public Class<?> oUy() { // what it takes
            return J1X.class;
        }

        @Override
        public waJ PDZ(J1X source, KfO options) { // what the drop does
            return new Open(source, this, options, outside);
        }
    }

    /** The drop itself: open what it carries. */
    private static final class Open extends INJ {
        private final J1X source;
        private final List<File> outside;

        Open(J1X source, zVN point, KfO options, List<File> outside) {
            super(source, point, options);
            this.source = source;
            this.outside = outside;
        }

        @Override
        public void sxw(com.bitwig.base.async.xF done) {
            try {
                drop(source, outside);
            } catch (Throwable t) {
                WigTableMod.log("opening a dropped file failed", t);
                EditorSession.INSTANCE.setStatus("Couldn't open the dropped file; see the log.");
            }
        }
    }
}
