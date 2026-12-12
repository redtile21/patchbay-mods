package dev.redtile21.wigtable.bitwig;

// Bitwig names are macOS 6.1.10 (compile jar); retarget-mod.py translates them to Windows 6.1.4 for release.
import bitwig.obf.iK; // an RGB colour
import bitwig.obf.dKW; // a mouse press
import bitwig.obf.dKX; // a mouse release
import bitwig.obf.dLb; // a mouse drag
import bitwig.obf.dXX; // a container that paints itself
import bitwig.obf.dtg; // a mouse gesture controller
import bitwig.obf.eqG; // a key-down event
import bitwig.obf.eqJ; // modifier keys
import bitwig.obf.eqK; // a mouse button
import com.bitwig.base.geom.Gvk; // a widget size
import com.bitwig.graphics.mew; // Bitwig's 2D graphics
import com.bitwig.graphics.fIB; // how stroked path segments join
import dev.redtile21.wigtable.core.EditorModel;
import dev.redtile21.wigtable.core.Wavetable;

/**
 * The whole table in 3D: every frame as a line, the first at the front (bottom left), the last at the back (top
 * right), drawn back to front with each frame's area filled so it hides the frames behind it. The selected frame is
 * lit, a range is lighter, key frames are blue. Click or drag to choose a frame (Shift: a range), as on the strip.
 *
 * <p>Large tables draw a subset of the frames (every k-th, plus the selected, the range's ends and key frames), and
 * each line at about one point per two pixels, so repainting while drawing stays cheap.
 */
final class Table3D extends dXX {

    static final long WIDTH = 300L;
    /** The far and near frames' colours (r, g, b); the ones between blend by depth. */
    private static final float[] BACK = {0.30f, 0.30f, 0.34f};
    private static final float[] FRONT = {0.78f, 0.78f, 0.82f};
    private static final iK RANGE = new iK(0.95f, 0.80f, 0.55f);
    private static final iK KEY = WaveCanvas.BAR;
    /** The card's fill around the view (as the panel's cards). */
    private static final iK CARD = new iK(0.15f, 0.15f, 0.16f);
    private static final int SHIFT = 1;

    private EditorModel model;

    static Table3D create(EditorModel model) {
        Table3D t = new Table3D();
        t.Caa();
        t.H_();
        t.model = model;
        return t;
    }

    @Override
    public Gvk iH_() {
        return FUU(WIDTH, 260L);
    }

    @Override
    public Gvk mL_() {
        return FUU(WIDTH, 100L);
    }

    @Override
    public Gvk nj_() {
        return new Gvk(Cwy(WIDTH), Integer.MAX_VALUE);
    }

    @Override
    public boolean iO_() {
        return true;
    }

    @Override
    public boolean h_(double x, double y) {
        return true;
    }

    void repaint() {
        try {
            Gcw();
        } catch (Throwable ignored) {
            // not showing
        }
    }

    // ----- geometry: frame i sits at depth d = i / (n - 1), 0 at the front -----

    private double pad() {
        return Cwy(6L);
    }

    /** Room at the top for the "3D WAVETABLE" heading. */
    private double head() {
        return Cwy(22L);
    }

    /** {frame width, half height, depth run across, depth run up} in pixels, below the heading. */
    private double[] box() {
        double pad = pad();
        double iw = Math.max(1, vN() - 2 * pad);
        double ih = Math.max(1, COd() - 2 * pad - head());
        double fw = iw * 0.62;
        double half = ih * 0.15;
        return new double[] {fw, half, iw - fw, Math.max(0, ih - 2 * half)};
    }

    /** The depth (0..1) of the frame nearest a point, along the depth direction. */
    private double depthAt(double x, double y) {
        double pad = pad();
        double[] b = box();
        double ox = x - (pad + b[0] / 2);
        double oy = (pad + (COd() - 2 * pad) - b[1]) - y;
        double len2 = b[2] * b[2] + b[3] * b[3];
        if (len2 <= 0) return 0;
        return Math.max(0, Math.min(1, (ox * b[2] + oy * b[3]) / len2));
    }

    // ----- painting -----

    @Override
    public void sxw(mew g) {
        try {
            double w = vN();
            double h = COd();
            if (w <= 2 || h <= 2 || model == null) return;
            WaveCanvas.rect(g, 0, 0, w, h, CARD);
            WaveCanvas.rect(g, pad(), head(), w - 2 * pad(), h - head() - pad(), WaveCanvas.BG);
            var font = Ink.font(this);
            Ink.text(g, font, pad() + Cwy(2L), (head() + Ink.ascent(font)) / 2, "3D WAVETABLE", Caption.MUTED);
            Wavetable t = model.table();
            int n = t.frameCount();
            double pad = pad();
            double[] b = box();
            double range = WaveCanvas.viewRange(model.peak());
            double baseY = pad + (h - 2 * pad) - b[1];
            int maxLines = Math.max(8, Math.min(64, (int) (b[3] / Math.max(1.0, Cwy(3L)))));
            int every = Math.max(1, (int) Math.ceil(n / (double) maxLines));
            int points = Math.max(16, (int) (b[0] / Math.max(1.0, Cwy(2L))));
            double line = Math.max(1.0, Cwy(1L));
            int sel = model.selected();
            for (int i = n - 1; i >= 0; i--) {
                boolean inRange = model.hasRange() && i >= model.rangeStart() && i <= model.rangeEnd();
                boolean key = model.isKeyframe(i);
                boolean shown = i % every == 0 || i == n - 1 || i == sel || key
                        || model.hasRange() && (i == model.rangeStart() || i == model.rangeEnd());
                if (!shown) continue;
                double d = n > 1 ? i / (double) (n - 1) : 0;
                double x0 = pad + b[2] * d;
                double mid = baseY - b[3] * d;
                iK colour = i == sel ? WaveCanvas.WAVE : key ? KEY : inRange ? RANGE : mix(BACK, FRONT, 1 - d);
                if (i == sel) { // a faint orange slab behind the selected frame, outlined
                    FrameStrip.outline(g, x0, mid - b[1], b[0], 2 * b[1], line, WaveCanvas.WAVE);
                }
                frame(g, t.frame(i), x0, mid, b[0], b[1] / range, points, colour, i == sel ? 2 * line : line, range,
                        i == sel);
            }
            WaveCanvas.rect(g, 0, 0, w, 1, WaveCanvas.BORDER);
            WaveCanvas.rect(g, 0, h - 1, w, 1, WaveCanvas.BORDER);
            WaveCanvas.rect(g, 0, 0, 1, h, WaveCanvas.BORDER);
            WaveCanvas.rect(g, w - 1, 0, 1, h, WaveCanvas.BORDER);
        } catch (Throwable t) {
            WigTableMod.log("painting the 3D view failed", t);
        }
    }

    /** One frame: its area down to the slab's floor filled with the background, then its line. */
    private static void frame(mew g, float[] f, double x0, double mid, double fw, double half, int points, iK colour,
            double width, double range, boolean tint) {
        int n = f.length;
        int p = Math.min(n, points);
        double[] xs = new double[p + 1];
        double[] ys = new double[p + 1];
        for (int k = 0; k <= p; k++) {
            int s = (int) ((long) k * n / p) % n;
            double v = Math.max(-range, Math.min(range, f[s]));
            xs[k] = x0 + fw * k / p;
            ys[k] = mid - v * half;
        }
        double floor = mid + half * range + 1;
        g.Dmn(); // save
        try {
            g.Ac(); // new path
            g.PDZ(xs[0], floor); // move to
            for (int k = 0; k <= p; k++) g.sxw(xs[k], ys[k]); // line to
            g.sxw(xs[p], floor);
            g.oUy(WaveCanvas.BG);
            g.Nr(); // fill
            if (tint) {
                g.Ac();
                g.PDZ(xs[0], floor);
                for (int k = 0; k <= p; k++) g.sxw(xs[k], ys[k]);
                g.sxw(xs[p], floor);
                g.oUy(WaveCanvas.WAVE_FILL);
                g.Nr();
            }
            g.Ac();
            g.oUy(colour);
            g.FUU(width); // line width
            g.sxw(fIB.oUy); // bevel joins
            g.PDZ(xs[0], ys[0]);
            for (int k = 1; k <= p; k++) g.sxw(xs[k], ys[k]);
            g.dKC(); // stroke
        } finally {
            g.Jib(); // restore
        }
    }

    private static iK mix(float[] a, float[] b, double t) {
        float u = (float) Math.max(0, Math.min(1, t));
        return new iK(a[0] + (b[0] - a[0]) * u, a[1] + (b[1] - a[1]) * u, a[2] + (b[2] - a[2]) * u);
    }

    // ----- choosing frames -----

    private void selectAt(double x, double y, boolean extend) {
        int n = model.table().frameCount();
        int f = (int) Math.round(depthAt(x, y) * (n - 1));
        if (extend) model.selectRange(f);
        else model.select(f);
    }

    @Override
    public dtg sxw(eqK button, double x, double y, eqJ mods, int clickCount) {
        if (button != eqK.sxw || model == null) return super.sxw(button, x, y, mods, clickCount);
        return chooser(x, y);
    }

    @Override
    public dtg PDZ(eqK button, double x, double y, eqJ mods, int clickCount) {
        if (button != eqK.sxw || model == null) return super.PDZ(button, x, y, mods, clickCount);
        return chooser(x, y);
    }

    /** Keys while the view has keyboard focus: see {@link EditorKeys}. */
    @Override
    public boolean PDZ(eqG key) {
        return model != null && EditorKeys.keyDown(key, model) || super.PDZ(key);
    }

    private void takeFocus() {
        try {
            ju_();
        } catch (Throwable ignored) {
            // not in a window
        }
    }

    private dtg chooser(double x, double y) {
        return new dtg() {
            private double startEvX;
            private double startEvY;
            private boolean extend;

            @Override
            public boolean jC_() {
                return true; // keep sending drag events
            }

            @Override
            public void sxw(dKW press) {
                super.sxw(press);
                startEvX = press.dKC();
                startEvY = press.beK();
                eqJ mods = press.byo();
                extend = mods != null && (mods.byo() & SHIFT) != 0;
                EditorSession.run("choosing a frame in 3D", () -> selectAt(x, y, extend));
                takeFocus();
            }

            @Override
            public void sxw(dKX release) {
                super.sxw(release);
                takeFocus();
            }

            @Override
            public void sxw(dLb drag) {
                super.sxw(drag);
                EditorSession.run("choosing frames in 3D",
                        () -> selectAt(x + drag.dKC() - startEvX, y + drag.beK() - startEvY, extend));
            }
        };
    }
}
