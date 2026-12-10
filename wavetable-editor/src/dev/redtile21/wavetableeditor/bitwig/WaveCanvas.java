package dev.redtile21.wavetableeditor.bitwig;

// Bitwig names are Windows 6.1.7 (compile jar); retarget.py translates them to Windows 6.1.4 for release.
import bitwig.obf.SZB; // an RGB colour
import bitwig.obf.dLf; // a mouse press, delivered to the controller only on a real press (not a hover probe)
import bitwig.obf.dLg; // a mouse release
import bitwig.obf.dLk; // a mouse drag
import bitwig.obf.dXM; // a container that paints itself (iP_() true, beI(ijY) paints)
import bitwig.obf.dtt; // a mouse gesture controller
import bitwig.obf.eqr; // a key-down event
import bitwig.obf.eqv; // modifier keys
import bitwig.obf.eqw; // a mouse button (eqw.beI: the left button)
import com.bitwig.base.geom.uXa; // a widget size
import com.bitwig.graphics.iiG; // a font
import com.bitwig.graphics.ijY; // Bitwig's 2D graphics
import com.bitwig.graphics.uDD; // how stroked path segments join
import dev.redtile21.wavetableeditor.core.EditorModel;
import dev.redtile21.wavetableeditor.core.Grid;
import dev.redtile21.wavetableeditor.core.Harmonics;
import dev.redtile21.wavetableeditor.core.Steps;

/**
 * The selected frame, large, drawn into with the mouse. Freehand: each drag step draws a straight segment from the
 * last point. Line: one straight segment from the press to the pointer, redrawn as it moves. With Snap, points land
 * on the grid ({@link #gridX} across, {@link #gridY} down, set from the panel), and harmonic levels on its rows. The
 * grid's lines are labelled: values down the left, step numbers along the bottom. One stroke is one Undo step.
 *
 * <p>In the Harmonics display the frame shows as bars, one per harmonic (1 to {@link #BARS}); dragging across them
 * sets their levels and keeps their phases. Bar height is the square root of the level, so quiet upper harmonics stay
 * visible and drawable.
 *
 * <p>In the Steps display the frame is N equal steps: a press or drag sets the levels of the steps under the pointer
 * (with Snap, on the grid's rows), Alt-click turns a step's glide off or on. A frame that isn't steps yet becomes
 * steps on the first press, quantized from what is drawn ({@link #stepCount} and the glide settings come from the
 * panel).
 *
 * <p>Sizes are in layout units turned into device pixels with {@code wGt}, so the panel follows Panel Scale and HiDPI.
 */
final class WaveCanvas extends dXM {

    static final SZB BG = new SZB(0.09f, 0.09f, 0.10f);
    static final SZB GRID = new SZB(0.17f, 0.17f, 0.19f);
    static final SZB AXIS = new SZB(0.30f, 0.30f, 0.34f);
    static final SZB BORDER = new SZB(0.30f, 0.30f, 0.34f);
    static final SZB WAVE = new SZB(0.98f, 0.62f, 0.20f);
    static final SZB LIMIT = new SZB(0.80f, 0.22f, 0.18f);
    static final SZB MAJOR = new SZB(0.23f, 0.23f, 0.26f);
    static final SZB LABEL = new SZB(0.45f, 0.45f, 0.50f);
    /** Points per stroke call: long paths are stroked in pieces. */
    private static final int CHUNK = 512;

    static final SZB BAR = new SZB(0.36f, 0.70f, 0.98f);
    static final SZB BAR_BG = new SZB(0.13f, 0.13f, 0.15f);
    /** Harmonics shown and editable, at most (fewer when the frame is small). */
    static final int BARS = 64;

    enum Tool { FREEHAND, LINE }

    enum Display { WAVE, STEPS, HARMONICS }

    static final SZB STEP_LINE = new SZB(0.30f, 0.42f, 0.55f);
    static final SZB STEP_HANDLE = new SZB(0.55f, 0.85f, 1.00f);
    static final SZB STEP_NO_GLIDE = new SZB(0.85f, 0.45f, 0.75f);
    private static final int ALT = 8;

    private EditorModel model;
    Tool tool = Tool.FREEHAND;
    Display display = Display.WAVE;
    boolean snap;
    /** An LFO table: rows are labelled 0..1 (the samples are the same). */
    boolean lfo;
    int gridX = Grid.DEFAULT_X;
    int gridY = Grid.DEFAULT_Y;
    /** For a frame that becomes steps on the first press: how many, and the glide settings (from the panel). */
    int stepCount = 8;
    double stepGlide;
    double stepCurve;
    int stepEdge;
    /** Told when a press turns a plain frame into steps, or toggles a step's glide. */
    java.util.function.Consumer<String> stepNews = s -> { };
    private static boolean dragLogged;

    static WaveCanvas create(EditorModel model) {
        WaveCanvas c = new WaveCanvas();
        c.VsA(); // dXM init
        c.I_(); // widget init
        c.model = model;
        return c;
    }

    @Override
    public uXa iI_() {
        return BBg(640L, 260L); // preferred, in layout units scaled to device pixels
    }

    @Override
    public uXa mM_() {
        return BBg(160L, 100L); // minimum
    }

    @Override
    public uXa nk_() {
        return new uXa(Integer.MAX_VALUE, Integer.MAX_VALUE); // grows with the panel
    }

    @Override
    public boolean iP_() {
        return true; // paints itself
    }

    @Override
    public boolean g_(double x, double y) {
        return true; // the whole area takes the mouse
    }

    void repaint() {
        try {
            OCx(); // repaint
        } catch (Throwable ignored) {
            // not showing
        }
    }

    private double pad() {
        return wGt(6L);
    }

    // ----- painting -----

    @Override
    public void beI(ijY g) {
        try {
            double w = rtK();
            double h = cBV();
            if (w <= 2 || h <= 2 || model == null) return;
            double pad = pad();
            rect(g, 0, 0, w, h, BG);
            double iw = w - 2 * pad;
            double ih = h - 2 * pad;
            if (display == Display.HARMONICS) paintBars(g, pad, iw, ih);
            else paintWave(g, pad, iw, ih);
            rect(g, 0, 0, w, 1, BORDER);
            rect(g, 0, h - 1, w, 1, BORDER);
            rect(g, 0, 0, 1, h, BORDER);
            rect(g, w - 1, 0, 1, h, BORDER);
        } catch (Throwable t) {
            WavetableEditorMod.log("painting the waveform failed", t);
        }
    }

    private void paintWave(ijY g, double pad, double iw, double ih) {
        int major = Grid.majorEvery(gridX);
        for (int i = 1; i < gridX; i++) {
            rect(g, Math.floor(pad + iw * i / gridX), pad, 1, ih, major > 0 && i % major == 0 ? MAJOR : GRID);
        }
        for (int i = 1; i < gridY; i++) rect(g, pad, Math.floor(pad + ih * i / gridY), iw, 1, GRID);
        rect(g, pad, Math.floor(pad + ih / 2), iw, 1, AXIS);
        double range = range();
        if (range > 1) { // the full-scale lines, inside a view zoomed out to show a louder table
            rect(g, pad, Math.floor(pad + ih / 2 * (1 - 1 / range)), iw, 1, LIMIT);
            rect(g, pad, Math.floor(pad + ih / 2 * (1 + 1 / range)), iw, 1, LIMIT);
        }
        paintLabels(g, pad, iw, ih, range);
        if (display == Display.STEPS) paintSteps(g, pad, iw, ih, range);
        drawWave(g, model.selectedFrame(), pad, pad, iw, ih, WAVE, Math.max(1.0, wGt(2L)), range);
    }

    /**
     * The steps: a line at each step boundary and a handle at each level (pink where a step doesn't glide). A frame
     * that isn't steps yet shows only the boundaries it would get.
     */
    private void paintSteps(ijY g, double pad, double iw, double ih, double range) {
        Steps st = model.selectedSteps();
        int count = st != null ? st.count() : stepCount;
        for (int s = 1; s < count; s++) rect(g, Math.floor(pad + iw * s / count), pad, 1, ih, STEP_LINE);
        if (st == null) return;
        double half = ih / 2 / range;
        double thick = Math.max(2, wGt(3L));
        for (int s = 0; s < count; s++) {
            double x0 = Math.floor(pad + iw * s / count) + 2;
            double x1 = Math.floor(pad + iw * (s + 1) / count) - 2;
            double y = pad + half * range - clamp(st.level(s), range) * half;
            boolean glides = st.glides(s) && st.glide() > 0;
            rect(g, x0, Math.floor(y - thick / 2), Math.max(1, x1 - x0), thick,
                    glides || st.glide() == 0 ? STEP_HANDLE : STEP_NO_GLIDE);
        }
    }

    /**
     * The grid's labels, dim, inside the edges: each row's value on the left (as many as fit without touching),
     * and step numbers along the bottom, centred in their columns (every second, fourth... when narrow).
     */
    private void paintLabels(ijY g, double pad, double iw, double ih, double range) {
        iiG font = Ink.font(this);
        if (font == null) return;
        double ascent = Ink.ascent(font);
        double gap = wGt(3L);
        double rowH = ih / gridY;
        int everyY = Math.max(1, (int) Math.ceil((ascent + gap) / Math.max(1, rowH)));
        for (int i = 0; i <= gridY; i += everyY) {
            double y = pad + rowH * i;
            double base = i == 0 ? y + ascent + 1 : i == gridY ? y - 2 : y + ascent / 2 - 1;
            Ink.text(g, font, pad + gap, base, (lfo ? Grid.lfoLabel(Grid.yValue(i, gridY, range))
                    : Grid.yLabel(Grid.yValue(i, gridY, range))), LABEL);
        }
        double colW = iw / gridX;
        double widest = Ink.width(font, String.valueOf(gridX)) + 2 * gap;
        int everyX = 1;
        while (everyX < gridX && colW * everyX < widest) everyX *= 2;
        for (int i = 0; i < gridX; i += everyX) {
            String n = String.valueOf(i + 1);
            double x = pad + colW * i + (colW - Ink.width(font, n)) / 2;
            Ink.text(g, font, x, pad + ih - 2, n, LABEL);
        }
    }

    private int bars() {
        return Math.max(1, Math.min(BARS, model.table().frameSize() / 2));
    }

    /** One bar per harmonic, its height the square root of the harmonic's level (full height: level 1). */
    private void paintBars(ijY g, double pad, double iw, double ih) {
        double[] amp = Harmonics.analyze(model.selectedFrame()).amp();
        int n = bars();
        double bw = iw / n;
        double gap = bw >= 5 ? Math.max(1, Math.floor(bw * 0.2)) : 0;
        for (int i = 0; i < n; i++) {
            double x0 = Math.floor(pad + i * bw);
            double x1 = Math.floor(pad + (i + 1) * bw);
            double bwi = Math.max(1, x1 - x0 - gap);
            rect(g, x0, pad, bwi, ih, BAR_BG);
            double a = i + 1 < amp.length ? amp[i + 1] : 0;
            double bh = Math.floor(Math.sqrt(Math.max(0, Math.min(1, a))) * ih);
            rect(g, x0, pad + ih - bh, bwi, bh, BAR);
        }
        for (int i = 1; i < gridY; i++) rect(g, pad, Math.floor(pad + ih * i / gridY), iw, 1, GRID); // the rows Snap uses
    }

    /** The bar (0 = harmonic 1) under {@code px}. */
    private int barAt(double px) {
        double pad = pad();
        int n = bars();
        return (int) Math.max(0, Math.min(n - 1, Math.floor((px - pad) / Math.max(1, rtK() - 2 * pad) * n)));
    }

    /** The level for a pointer at {@code py}: the square of its height (with Snap, the height on the grid's rows). */
    private double levelAt(double py) {
        double pad = pad();
        double v = Math.max(0, Math.min(1, 1 - (py - pad) / Math.max(1, cBV() - 2 * pad)));
        if (snap) v = Grid.snapLevel(v, gridY);
        return v * v;
    }

    /**
     * One frame as a stroked line across {@code w}, ending on the first sample again (a frame is one cycle). With more
     * samples than pixel columns, each column contributes its lowest and highest sample, in the order that continues
     * the line, so narrow peaks stay visible. Bevel joins keep sharp corners from spiking past the peaks.
     */
    /** How far the view reaches up and down: 1.0 (full scale), or more to show a table that peaks above it. */
    double range() {
        return viewRange(model.peak());
    }

    static double viewRange(double peak) {
        return peak > 1.0005 ? Math.ceil(peak * 4) / 4 : 1.0;
    }

    static void drawWave(ijY g, float[] f, double x, double y, double w, double h, SZB colour, double width,
            double range) {
        int n = f.length;
        double half = h / 2 / range;
        double mid = y + half;
        int cols = Math.max(1, (int) Math.floor(w));
        g.ZRB(); // save
        try {
            g.sCA(colour);
            g.BBg(width); // line width
            g.beI(uDD.sCA); // bevel joins
            g.gNZ(); // new path
            Path p = new Path(g);
            if (n <= 2 * cols) {
                for (int i = 0; i <= n; i++) p.to(x + w * i / n, mid - clamp(f[i % n], range) * half);
            } else {
                double lastY = mid - clamp(f[0], range) * half;
                p.to(x, lastY);
                for (int c = 0; c < cols; c++) {
                    int s0 = (int) ((long) c * n / cols);
                    int s1 = (int) ((long) (c + 1) * n / cols);
                    float lo = Float.MAX_VALUE;
                    float hi = -Float.MAX_VALUE;
                    for (int s = s0; s < Math.max(s0 + 1, s1); s++) {
                        float v = f[s];
                        if (v < lo) lo = v;
                        if (v > hi) hi = v;
                    }
                    double yLo = mid - clamp(lo, range) * half;
                    double yHi = mid - clamp(hi, range) * half;
                    double cx = x + c + 0.5;
                    // From the previous point, visit the nearer extreme first.
                    if (Math.abs(yLo - lastY) < Math.abs(yHi - lastY)) {
                        p.to(cx, yLo);
                        p.to(cx, yHi);
                        lastY = yHi;
                    } else {
                        p.to(cx, yHi);
                        p.to(cx, yLo);
                        lastY = yLo;
                    }
                }
                p.to(x + w, mid - clamp(f[0], range) * half);
            }
            g.wLf(); // stroke what is left
        } finally {
            g.jTs(); // restore
        }
    }

    /** Builds a polyline, stroking it every {@link #CHUNK} points and carrying on from the last point. */
    private static final class Path {
        private final ijY g;
        private int count;
        private double lx;
        private double ly;

        Path(ijY g) {
            this.g = g;
        }

        void to(double x, double y) {
            if (count == 0) g.Gef(x, y); // move to
            else g.beI(x, y); // line to
            count++;
            lx = x;
            ly = y;
            if (count % CHUNK == 0) {
                g.wLf(); // stroke
                g.gNZ();
                g.Gef(lx, ly); // the line carries on from here
            }
        }
    }

    static void rect(ijY g, double x, double y, double w, double h, SZB colour) {
        if (w <= 0 || h <= 0) return;
        g.sCA(colour);
        g.Gef(x, y, w, h);
        g.scr();
    }

    private static double clamp(double v, double range) {
        return Double.isFinite(v) ? Math.max(-range, Math.min(range, v)) : 0;
    }

    // ----- drawing with the mouse -----

    /** The selected frame's steps; a plain frame is quantized into {@link #stepCount} steps first. */
    private Steps steps() {
        Steps st = model.selectedSteps();
        if (st != null) return st;
        stepNews.accept("Frame " + (model.selected() + 1) + " is now " + stepCount + " steps, quantized from what was "
                + "drawn (Undo puts the samples back).");
        return Steps.fromFrame(model.selectedFrame(), stepCount, stepGlide, stepCurve, stepEdge);
    }

    /** The step under {@code px}, of {@code count}. */
    private int stepAt(double px, int count) {
        double pad = pad();
        double x = Math.max(0, Math.min(1, (px - pad) / Math.max(1, rtK() - 2 * pad)));
        return Math.min(count - 1, (int) Math.floor(x * count));
    }

    private void toggleGlide(double px) {
        boolean plain = model.selectedSteps() == null;
        Steps st = steps();
        int s = stepAt(px, st.count());
        Steps next = st.withGlideFlag(s, !st.glides(s));
        model.changeSteps(null, next);
        if (!plain) {
            stepNews.accept("Step " + (s + 1) + (next.glides(s) ? " glides in from the step before"
                    : " jumps straight to its level") + (next.glide() == 0 ? " (once Glide is above 0)." : "."));
        }
    }

    /** 0..1 across the frame. */
    private double toX(double px) {
        double pad = pad();
        double x = Math.max(0, Math.min(1, (px - pad) / Math.max(1, rtK() - 2 * pad)));
        return snap ? Grid.snapX(x, gridX) : x;
    }

    /** -1..1, up is positive. */
    private double toY(double py) {
        double pad = pad();
        double y = Math.max(-1, Math.min(1, 1 - 2 * (py - pad) / Math.max(1, cBV() - 2 * pad)));
        y = snap ? Grid.snapY(y, gridY, 1) : y;
        return y * range(); // the view may reach past full scale
    }

    /** Keys while the waveform has keyboard focus: see {@link EditorKeys}. */
    @Override
    public boolean Gef(eqr key) {
        return model != null && EditorKeys.keyDown(key, model) || super.Gef(key);
    }

    /** Takes keyboard focus (a click), so Ctrl+Z here undoes the editor's strokes. */
    void takeFocus() {
        try {
            jv_();
        } catch (Throwable ignored) {
            // not in a window
        }
    }

    // Bitwig asks for the primary gesture (beI) before the fallback (Gef); both start a stroke.
    @Override
    public dtt beI(eqw button, double x, double y, eqv mods, int clickCount) {
        if (button != eqw.beI || model == null) return super.beI(button, x, y, mods, clickCount);
        // Bitwig also calls this while hovering, to ask whether a click would be handled; only act on the press.
        return new Stroke(x, y);
    }

    @Override
    public dtt Gef(eqw button, double x, double y, eqv mods, int clickCount) {
        if (button != eqw.beI || model == null) return super.Gef(button, x, y, mods, clickCount);
        return new Stroke(x, y);
    }

    /**
     * One stroke. The press position (x, y) is in this widget's own coordinates; later points add how far the pointer
     * has moved since the press, which is the same in any coordinate space.
     */
    private final class Stroke extends dtt {
        private final double pressX;
        private final double pressY;
        private double startEvX;
        private double startEvY;
        private double lastX;
        private double lastY;
        private boolean active;
        private int lastBar;
        private double lastLevel;
        private int lastStep;

        Stroke(double x, double y) {
            pressX = x;
            pressY = y;
        }

        /** A drag gesture: keep sending the drag events after the press (without this, none arrive). */
        @Override
        public boolean jD_() {
            return true;
        }

        @Override
        public void beI(dLf press) {
            super.beI(press);
            EditorSession.run("starting a stroke", () -> {
                startEvX = press.wLf();
                startEvY = press.dvk();
                active = true;
                lastX = toX(pressX);
                lastY = toY(pressY);
                takeFocus();
                eqv mods = press.ymo();
                if (display == Display.STEPS && mods != null && (mods.ymo() & ALT) != 0) {
                    active = false; // Alt-click: a step's glide, no drag
                    toggleGlide(pressX);
                    return;
                }
                model.beginEdit();
                if (display == Display.STEPS) {
                    lastStep = stepAt(pressX, steps().count());
                    lastLevel = toY(pressY);
                    model.setSteps(steps().withLevel(lastStep, lastLevel));
                } else if (display == Display.HARMONICS) {
                    lastBar = barAt(pressX);
                    lastLevel = levelAt(pressY);
                    model.setHarmonic(lastBar + 1, lastLevel);
                } else if (tool == Tool.FREEHAND) {
                    model.drawSegment(lastX, lastY, lastX, lastY);
                }
            });
        }

        @Override
        public void beI(dLk drag) {
            super.beI(drag);
            if (!active) return;
            EditorSession.run("drawing", () -> {
                double px = pressX + (drag.wLf() - startEvX);
                double py = pressY + (drag.dvk() - startEvY);
                if (!dragLogged) {
                    dragLogged = true;
                    WavetableEditorMod.log("first drag: press local " + pressX + "," + pressY + " press event "
                            + startEvX + "," + startEvY + " drag event " + drag.wLf() + "," + drag.dvk()
                            + " -> local " + px + "," + py + " of " + rtK() + "x" + cBV());
                }
                if (display == Display.HARMONICS) {
                    dragBars(barAt(px), levelAt(py));
                    return;
                }
                if (display == Display.STEPS) {
                    dragSteps(px, toY(py));
                    return;
                }
                double x = toX(px);
                double y = toY(py);
                if (tool == Tool.LINE) {
                    model.redrawLine(toX(pressX), toY(pressY), x, y);
                } else {
                    model.drawSegment(lastX, lastY, x, y);
                    lastX = x;
                    lastY = y;
                }
            });
        }

        /** Sets every step from the last one to this one, the levels in a straight line between. */
        private void dragSteps(double px, double level) {
            Steps st = steps();
            int step = stepAt(px, st.count());
            int dir = step >= lastStep ? 1 : -1;
            int span = Math.abs(step - lastStep);
            for (int i = span == 0 ? 0 : 1; i <= span; i++) {
                double v = span == 0 ? level : lastLevel + (level - lastLevel) * i / span;
                if (snap) v = Grid.snapY(v / range(), gridY, 1) * range();
                st = st.withLevel(lastStep + i * dir, v);
            }
            model.setSteps(st);
            lastStep = step;
            lastLevel = level;
        }

        /** Sets every bar from the last one to this one, the levels in a straight line between, so none are skipped. */
        private void dragBars(int bar, double level) {
            int step = bar >= lastBar ? 1 : -1;
            int span = Math.abs(bar - lastBar);
            for (int i = span == 0 ? 0 : 1; i <= span; i++) {
                int b = lastBar + i * step;
                double v = span == 0 ? level : lastLevel + (level - lastLevel) * i / span;
                model.setHarmonic(b + 1, v);
            }
            lastBar = bar;
            lastLevel = level;
        }

        @Override
        public void beI(dLg release) {
            active = false;
            super.beI(release);
            takeFocus(); // Bitwig's own click handling can take focus back after the press
        }

        /** The gesture was cancelled (focus lost, Escape): the stroke so far stays, as one Undo step. */
        @Override
        public void jW_() {
            active = false;
            super.jW_();
        }
    }
}
