package dev.redtile21.wigtable.bitwig;

// Bitwig names are Windows 6.1.7 (compile jar); retarget.py translates them to Windows 6.1.4 for release.
import bitwig.obf.SZB; // an RGB colour
import bitwig.obf.dLf; // a mouse press
import bitwig.obf.dLg; // a mouse release
import bitwig.obf.dLk; // a mouse drag
import bitwig.obf.dXM; // a container that paints itself
import bitwig.obf.dtt; // a mouse gesture controller
import bitwig.obf.eqr; // a key-down event
import bitwig.obf.eqv; // modifier keys
import bitwig.obf.eqw; // a mouse button
import com.bitwig.base.geom.uXa; // a widget size
import com.bitwig.graphics.ijY; // Bitwig's 2D graphics
import com.bitwig.graphics.uDD; // how stroked path segments join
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
final class Table3D extends dXM {

    static final long WIDTH = 300L;
    /** The far and near frames' colours (r, g, b); the ones between blend by depth. */
    private static final float[] BACK = {0.30f, 0.30f, 0.34f};
    private static final float[] FRONT = {0.78f, 0.78f, 0.82f};
    private static final SZB RANGE = new SZB(0.95f, 0.80f, 0.55f);
    private static final SZB KEY = WaveCanvas.BAR;
    /** The card's fill around the view (as the panel's cards). */
    private static final SZB CARD = new SZB(0.15f, 0.15f, 0.16f);
    private static final int SHIFT = 1;

    private EditorModel model;

    static Table3D create(EditorModel model) {
        Table3D t = new Table3D();
        t.VsA();
        t.I_();
        t.model = model;
        return t;
    }

    @Override
    public uXa iI_() {
        return BBg(WIDTH, 260L);
    }

    @Override
    public uXa mM_() {
        return BBg(WIDTH, 100L);
    }

    @Override
    public uXa nk_() {
        return new uXa(wGt(WIDTH), Integer.MAX_VALUE);
    }

    @Override
    public boolean iP_() {
        return true;
    }

    @Override
    public boolean g_(double x, double y) {
        return true;
    }

    void repaint() {
        try {
            OCx();
        } catch (Throwable ignored) {
            // not showing
        }
    }

    // ----- geometry: frame i sits at depth d = i / (n - 1), 0 at the front -----

    private double pad() {
        return wGt(6L);
    }

    /** Room at the top for the "3D WAVETABLE" heading. */
    private double head() {
        return wGt(22L);
    }

    /** {frame width, half height, depth run across, depth run up} in pixels, below the heading. */
    private double[] box() {
        double pad = pad();
        double iw = Math.max(1, rtK() - 2 * pad);
        double ih = Math.max(1, cBV() - 2 * pad - head());
        double fw = iw * 0.62;
        double half = ih * 0.15;
        return new double[] {fw, half, iw - fw, Math.max(0, ih - 2 * half)};
    }

    /** The depth (0..1) of the frame nearest a point, along the depth direction. */
    private double depthAt(double x, double y) {
        double pad = pad();
        double[] b = box();
        double ox = x - (pad + b[0] / 2);
        double oy = (pad + (cBV() - 2 * pad) - b[1]) - y;
        double len2 = b[2] * b[2] + b[3] * b[3];
        if (len2 <= 0) return 0;
        return Math.max(0, Math.min(1, (ox * b[2] + oy * b[3]) / len2));
    }

    // ----- painting -----

    @Override
    public void beI(ijY g) {
        try {
            double w = rtK();
            double h = cBV();
            if (w <= 2 || h <= 2 || model == null) return;
            WaveCanvas.rect(g, 0, 0, w, h, CARD);
            WaveCanvas.rect(g, pad(), head(), w - 2 * pad(), h - head() - pad(), WaveCanvas.BG);
            var font = Ink.font(this);
            Ink.text(g, font, pad() + wGt(2L), (head() + Ink.ascent(font)) / 2, "3D WAVETABLE", Caption.MUTED);
            Wavetable t = model.table();
            int n = t.frameCount();
            double pad = pad();
            double[] b = box();
            double range = WaveCanvas.viewRange(model.peak());
            double baseY = pad + (h - 2 * pad) - b[1];
            int maxLines = Math.max(8, Math.min(64, (int) (b[3] / Math.max(1.0, wGt(3L)))));
            int every = Math.max(1, (int) Math.ceil(n / (double) maxLines));
            int points = Math.max(16, (int) (b[0] / Math.max(1.0, wGt(2L))));
            double line = Math.max(1.0, wGt(1L));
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
                SZB colour = i == sel ? WaveCanvas.WAVE : key ? KEY : inRange ? RANGE : mix(BACK, FRONT, 1 - d);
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
    private static void frame(ijY g, float[] f, double x0, double mid, double fw, double half, int points, SZB colour,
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
        g.ZRB(); // save
        try {
            g.gNZ(); // new path
            g.Gef(xs[0], floor); // move to
            for (int k = 0; k <= p; k++) g.beI(xs[k], ys[k]); // line to
            g.beI(xs[p], floor);
            g.sCA(WaveCanvas.BG);
            g.scr(); // fill
            if (tint) {
                g.gNZ();
                g.Gef(xs[0], floor);
                for (int k = 0; k <= p; k++) g.beI(xs[k], ys[k]);
                g.beI(xs[p], floor);
                g.sCA(WaveCanvas.WAVE_FILL);
                g.scr();
            }
            g.gNZ();
            g.sCA(colour);
            g.BBg(width); // line width
            g.beI(uDD.sCA); // bevel joins
            g.Gef(xs[0], ys[0]);
            for (int k = 1; k <= p; k++) g.beI(xs[k], ys[k]);
            g.wLf(); // stroke
        } finally {
            g.jTs(); // restore
        }
    }

    private static SZB mix(float[] a, float[] b, double t) {
        float u = (float) Math.max(0, Math.min(1, t));
        return new SZB(a[0] + (b[0] - a[0]) * u, a[1] + (b[1] - a[1]) * u, a[2] + (b[2] - a[2]) * u);
    }

    // ----- choosing frames -----

    private void selectAt(double x, double y, boolean extend) {
        int n = model.table().frameCount();
        int f = (int) Math.round(depthAt(x, y) * (n - 1));
        if (extend) model.selectRange(f);
        else model.select(f);
    }

    @Override
    public dtt beI(eqw button, double x, double y, eqv mods, int clickCount) {
        if (button != eqw.beI || model == null) return super.beI(button, x, y, mods, clickCount);
        return chooser(x, y);
    }

    @Override
    public dtt Gef(eqw button, double x, double y, eqv mods, int clickCount) {
        if (button != eqw.beI || model == null) return super.Gef(button, x, y, mods, clickCount);
        return chooser(x, y);
    }

    /** Keys while the view has keyboard focus: see {@link EditorKeys}. */
    @Override
    public boolean Gef(eqr key) {
        return model != null && EditorKeys.keyDown(key, model) || super.Gef(key);
    }

    private void takeFocus() {
        try {
            jv_();
        } catch (Throwable ignored) {
            // not in a window
        }
    }

    private dtt chooser(double x, double y) {
        return new dtt() {
            private double startEvX;
            private double startEvY;
            private boolean extend;

            @Override
            public boolean jD_() {
                return true; // keep sending drag events
            }

            @Override
            public void beI(dLf press) {
                super.beI(press);
                startEvX = press.wLf();
                startEvY = press.dvk();
                eqv mods = press.ymo();
                extend = mods != null && (mods.ymo() & SHIFT) != 0;
                EditorSession.run("choosing a frame in 3D", () -> selectAt(x, y, extend));
                takeFocus();
            }

            @Override
            public void beI(dLg release) {
                super.beI(release);
                takeFocus();
            }

            @Override
            public void beI(dLk drag) {
                super.beI(drag);
                EditorSession.run("choosing frames in 3D",
                        () -> selectAt(x + drag.wLf() - startEvX, y + drag.dvk() - startEvY, extend));
            }
        };
    }
}
