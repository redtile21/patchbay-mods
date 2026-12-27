package dev.redtile21.wigtable.bitwig;

// Bitwig names are macOS 6.1.10 (compile jar); retarget-mod.py translates them to Windows 6.1.4 for release.
import bitwig.obf.BQw; // a curve's kind: sxw a cycle, PDZ an envelope, oUy a transfer curve
import bitwig.obf.dws; // a widget
import bitwig.obf.iuv; // a curve's point
import bitwig.obf.kS; // a curve, as its editors and .bwcurve files hold it
import bitwig.obf.pP; // the .bwcurve file type
import bitwig.obf.siX; // a path
import com.bitwig.windowing_system.fSU; // a file dialog
import com.bitwig.windowing_system.jkG; // what hears a file dialog's answer
import dev.redtile21.wigtable.core.BwCurve;

import java.io.File;
import java.util.List;
import java.util.Locale;

/**
 * Bitwig's curve files ({@code .bwcurve}), read with Bitwig's own loader: it knows both the plain form and the encoded
 * one its factory curves are in. Offline, on 229 factory and library curves (macOS 6.1.10, 2026-12-25), every point and
 * property came through and {@link BwCurve#toCurve} rendered what Bitwig's own evaluator gives.
 */
final class CurveFiles {

    static final String EXTENSION = ".bwcurve";

    private CurveFiles() {
    }

    static boolean is(File f) {
        return f != null && f.getName().toLowerCase(Locale.ROOT).endsWith(EXTENSION);
    }

    /** Reads a curve file. Throws when Bitwig can't. */
    static BwCurve read(File file) {
        kS curve = kS.PDZ(siX.PDZ(file)); // the curve in a file
        if (curve == null) throw new IllegalStateException("Bitwig could not read it");
        BwCurve c = of(curve);
        if (!c.name().isBlank()) return c;
        String n = file.getName();
        return c.named(n.substring(0, n.length() - EXTENSION.length()));
    }

    /** One of Bitwig's curves, from a file or a drag. */
    static BwCurve of(kS c) {
        List<?> points = c.nQn(); // its points, in order
        int n = points.size();
        double[] phase = new double[n];
        double[] value = new double[n];
        double[] curvature = new double[n];
        for (int i = 0; i < n; i++) {
            iuv p = (iuv) points.get(i);
            phase[i] = p.upb();
            value[i] = p.sxw();
            curvature[i] = p.FUU(); // of the segment after it
        }
        BQw k = c.Dmn(); // its kind
        BwCurve.Kind kind = k == BQw.PDZ ? BwCurve.Kind.ENVELOPE : k == BQw.oUy ? BwCurve.Kind.TRANSFER
                : BwCurve.Kind.CYCLE;
        // name, creator, description, category, tags; grid X, Y and whether it is on; the hold and loop points
        return new BwCurve(kind, phase, value, curvature, c.QOQ(), c.oWP(), c.i(), c.yzu(), c.DDn(), c.o1j(), c.nRx(),
                c.BEU(), c.KoX(), c.KBl(), c.i3E());
    }

    /** Bitwig's own file dialog over {@code anchor}'s window; {@code chosen} gets the file, unless it was cancelled. */
    static void choose(dws anchor, File folder, java.util.function.Consumer<File> chosen) {
        fSU dialog = anchor.uRT(); // a file dialog for the widget's window
        dialog.sxw("Import Curve"); // its title
        dialog.sxw(com.bitwig.windowing_system.IBR.PDZ); // files only
        dialog.sxw(pP.hHo()); // of this type
        if (folder != null && folder.isDirectory()) dialog.sxw(folder); // where it opens
        dialog.sxw((jkG) d -> {
            if (d.hHo()) return; // cancelled
            File f = d.cyM(); // the file chosen
            if (f != null) EditorSession.run("importing a curve", () -> chosen.accept(f));
        });
        dialog.Cwy(); // show it
    }
}
