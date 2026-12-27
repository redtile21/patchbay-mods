package dev.redtile21.wigtable.bitwig;

// Bitwig names are macOS 6.1.10 (compile jar); retarget-mod.py translates them to Windows 6.1.4 for release.
import bitwig.obf.iK; // an RGB colour
import bitwig.obf.dKW; // a mouse press, delivered to the controller only on a real press (not a hover probe)
import bitwig.obf.dKX; // a mouse release
import bitwig.obf.dLb; // a mouse drag
import bitwig.obf.dXX; // a container that paints itself (iP_() true, beI(ijY) paints)
import bitwig.obf.dtg; // a mouse gesture controller
import bitwig.obf.eqG; // a key-down event
import bitwig.obf.eqJ; // modifier keys
import bitwig.obf.eqK; // a mouse button (eqw.beI: the left button)
import com.bitwig.base.geom.Gvk; // a widget size
import com.bitwig.graphics.OMF; // a font
import com.bitwig.graphics.mew; // Bitwig's 2D graphics
import com.bitwig.graphics.fIB; // how stroked path segments join
import bitwig.obf.eqD; // a key (sCA: its name)
import dev.redtile21.wigtable.core.Curve;
import dev.redtile21.wigtable.core.Drawn;
import dev.redtile21.wigtable.core.Waveform;
import dev.redtile21.wigtable.core.EditorModel;
import dev.redtile21.wigtable.core.Grid;
import dev.redtile21.wigtable.core.Harmonics;
import dev.redtile21.wigtable.core.FilterGuides;
import dev.redtile21.wigtable.core.ShaperGuides;
import dev.redtile21.wigtable.core.Steps;

/**
 * The selected frame, large, drawn into with the mouse. Freehand: each drag step draws a straight segment from the
 * last point. Line: one straight segment from the press to the pointer, redrawn as it moves. With Snap, points land
 * on the grid ({@link #gridX} across, {@link #gridY} down, set from the panel), and harmonic levels on its rows. The
 * grid's lines are labelled: values down the left, step numbers along the bottom. One stroke is one Undo step.
 *
 * <p>In the Harmonics display the frame shows as bars, one per harmonic (1 to {@link #BARS}); dragging across them
 * sets their levels and keeps their phases. Bar height is the square root of the level, so quiet upper harmonics stay
 * visible and drawable. A Filter table shows instead the response EB WaveFilter reads, |X_h| · h over harmonics 1 to
 * 1023, in dB on an octave axis ({@link #paintResponse}).
 *
 * <p>In the Steps display the frame is N equal steps: a press or drag sets the levels of the steps under the pointer
 * (with Snap, on the grid's rows), Alt-click turns a step's glide off or on. A frame that isn't steps yet becomes
 * steps on the first press, quantized from what is drawn ({@link #stepCount} and the glide settings come from the
 * panel).
 *
 * <p>In the Curve display the frame is breakpoints with curved or held segments, as in Bitwig's curve editors:
 * double-click adds a point (or removes the one under the pointer), dragging a point moves it and any other selected
 * ones (Shift: fine, Snap: on the grid), Ctrl-click adds a point to the selection, dragging empty space selects a box,
 * dragging a segment's diamond up or down bends it, Alt-click on a diamond holds that segment, Delete removes the
 * selected points. A plain frame becomes a curve through {@link #gridX} segments on the first press.
 *
 * <p>Sizes are in layout units turned into device pixels with {@code wGt}, so the panel follows Panel Scale and HiDPI.
 */
final class WaveCanvas extends dXX {

    static final iK BG = new iK(0.09f, 0.09f, 0.10f);
    static final iK GRID = new iK(0.17f, 0.17f, 0.19f);
    static final iK AXIS = new iK(0.30f, 0.30f, 0.34f);
    static final iK BORDER = new iK(0.30f, 0.30f, 0.34f);
    static final iK WAVE = new iK(0.98f, 0.62f, 0.20f);
    static final iK LIMIT = new iK(0.80f, 0.22f, 0.18f);
    static final iK MAJOR = new iK(0.23f, 0.23f, 0.26f);
    static final iK LABEL = new iK(0.45f, 0.45f, 0.50f);
    /** Points per stroke call: long paths are stroked in pieces. */
    private static final int CHUNK = 512;

    static final iK BAR = new iK(0.36f, 0.70f, 0.98f);
    static final iK BAR_BG = new iK(0.13f, 0.13f, 0.15f);
    /** Harmonics shown and editable, at most (fewer when the frame is small). */
    static final int BARS = 64;

    enum Tool { FREEHAND, LINE, SHAPE }

    enum Display { WAVE, STEPS, CURVE, HARMONICS }

    static final iK POINT = new iK(0.55f, 0.85f, 1.00f);
    static final iK POINT_PICKED = new iK(1.00f, 1.00f, 1.00f);
    static final iK BEND = new iK(0.40f, 0.62f, 0.80f);
    static final iK BEND_HOLD = new iK(0.85f, 0.45f, 0.75f);
    static final iK BOX = new iK(0.70f, 0.70f, 0.75f);
    private static final int SHIFT = 1;
    private static final long DOUBLE_NS = 400_000_000L;

    static final iK STEP_LINE = new iK(0.30f, 0.42f, 0.55f);
    static final iK STEP_HANDLE = new iK(0.55f, 0.85f, 1.00f);
    static final iK STEP_NO_GLIDE = new iK(0.85f, 0.45f, 0.75f);
    private static final int ALT = 8;

    private EditorModel model;
    Tool tool = Tool.FREEHAND;
    /** What the Shape tool paints: one cycle per grid cell dragged across. */
    Waveform paintWith = Waveform.SINE;
    /** The Curve display paints {@link #paintPreset} into grid cells instead of editing points. */
    boolean curvePaint;
    Curve.Preset paintPreset = Curve.Preset.TRIANGLE;
    /** Most points a frame gets when it becomes a curve. */
    static final int FIT_POINTS = 128;
    /** The last change between steps and a curve: switching back before any edit restores what was there. */
    private Drawn convertedFrom;
    private Drawn convertedTo;
    Display display = Display.WAVE;
    boolean snap;
    /** An LFO table: rows are labelled 0..1 (the samples are the same). */
    boolean lfo;
    /** The table's mode: Filter shows harmonics in dB with WaveFilter's bands, Shaper the transfer-curve guides. */
    EditorModel.TableMode mode = EditorModel.TableMode.AUDIO;
    int gridX = Grid.DEFAULT_X;
    int gridY = Grid.DEFAULT_Y;
    /** For a frame that becomes steps on the first press: how many, and the glide settings (from the panel). */
    int stepCount = 8;
    double stepGlide;
    double stepCurve;
    int stepEdge;
    /** Told when a press turns a plain frame into steps or a curve, or changes something worth saying. */
    java.util.function.Consumer<String> stepNews = s -> { };
    /** The curve's selected points (indices). */
    final java.util.SortedSet<Integer> picked = new java.util.TreeSet<>();
    /** A box being dragged out to select points, in widget pixels (null when none). */
    private double[] box;
    private long lastCurvePress;
    private double lastCurveX;
    private double lastCurveY;
    private static boolean dragLogged;

    static WaveCanvas create(EditorModel model) {
        WaveCanvas c = new WaveCanvas();
        c.Caa(); // dXM init
        c.H_(); // widget init
        c.model = model;
        return c;
    }

    @Override
    public Gvk iH_() {
        return FUU(640L, 260L); // preferred, in layout units scaled to device pixels
    }

    @Override
    public Gvk mL_() {
        return FUU(160L, 100L); // minimum
    }

    @Override
    public Gvk nj_() {
        return new Gvk(Integer.MAX_VALUE, Integer.MAX_VALUE); // grows with the panel
    }

    @Override
    public boolean iO_() {
        return true; // paints itself
    }

    @Override
    public boolean h_(double x, double y) {
        return true; // the whole area takes the mouse
    }

    void repaint() {
        try {
            Gcw(); // repaint
        } catch (Throwable ignored) {
            // not showing
        }
    }

    private double pad() {
        return Cwy(6L);
    }

    // ----- painting -----

    @Override
    public void sxw(mew g) {
        try {
            double w = vN();
            double h = COd();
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
            WigTableMod.log("painting the waveform failed", t);
        }
    }

    private void paintWave(mew g, double pad, double iw, double ih) {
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
        boolean shaper = mode == EditorModel.TableMode.SHAPER;
        if (shaper) paintShaperGuides(g, pad, iw, ih, range);
        else paintLabels(g, pad, iw, ih, range);
        if (display == Display.STEPS) paintSteps(g, pad, iw, ih, range);
        fillWave(g, model.selectedFrame(), pad, pad, iw, ih, range, lfo, shaper);
        drawWave(g, model.selectedFrame(), pad, pad, iw, ih, WAVE, Math.max(1.0, Cwy(2L)), range, shaper);
        paintFrameName(g, pad);
        if (shaper) paintShaperReadout(g, pad, iw);
        if (display == Display.CURVE) paintCurve(g);
    }

    /** The points (selected ones white), a diamond on each segment (pink when held) and the selection box. */
    private void paintCurve(mew g) {
        Curve c = model.selectedCurve();
        if (c != null) {
            double r = Math.max(3, Cwy(4L));
            for (int j = 0; j < c.count() - 1; j++) {
                if (!bendable(c, j)) continue;
                double[] h = handle(c, j);
                iK col = c.hold(j) ? BEND_HOLD : BEND;
                rect(g, h[0] - r * 0.7, h[1] - r * 0.7, r * 1.4, r * 1.4, col);
            }
            for (int i = 0; i < c.count(); i++) {
                rect(g, px(c.x(i)) - r, py(c.y(i)) - r, 2 * r, 2 * r, picked.contains(i) ? POINT_PICKED : POINT);
            }
        }
        if (box != null) {
            double x0 = Math.min(box[0], box[2]);
            double y0 = Math.min(box[1], box[3]);
            double x1 = Math.max(box[0], box[2]);
            double y1 = Math.max(box[1], box[3]);
            rect(g, x0, y0, x1 - x0, 1, BOX);
            rect(g, x0, y1, x1 - x0, 1, BOX);
            rect(g, x0, y0, 1, y1 - y0, BOX);
            rect(g, x1, y0, 1, y1 - y0 + 1, BOX);
        }
    }

    /** Widget pixels for x (0..1) and a sample level. */
    private double px(double x) {
        double pad = pad();
        return pad + x * Math.max(1, vN() - 2 * pad);
    }

    private double py(double y) {
        double pad = pad();
        return Grid.levelY(y, pad, Math.max(1, COd() - 2 * pad), range());
    }

    /** Where segment j's bend handle sits: its middle, on the curve. */
    private double[] handle(Curve c, int j) {
        return new double[] {px((c.x(j) + c.x(j + 1)) / 2), py(c.middle(j))};
    }

    /** Whether segment j is wide enough on screen for a handle beside its points (a curve can have thousands). */
    private boolean bendable(Curve c, int j) {
        return px(c.x(j + 1)) - px(c.x(j)) >= Math.max(3, Cwy(4L));
    }

    private double hitRadius() {
        return Math.max(5, Cwy(9L));
    }

    /** The point under (x, y) in widget pixels, nearest first; −1 when none. */
    private int pointAt(Curve c, double x, double y) {
        int best = -1;
        double bestD = hitRadius();
        for (int i = 0; i < c.count(); i++) {
            double d = Math.hypot(px(c.x(i)) - x, py(c.y(i)) - y);
            if (d <= bestD) {
                best = i;
                bestD = d;
            }
        }
        return best;
    }

    /** The segment whose bend handle is under (x, y); −1 when none. */
    private int handleAt(Curve c, double x, double y) {
        for (int j = 0; j < c.count() - 1; j++) {
            if (!bendable(c, j)) continue;
            double[] h = handle(c, j);
            if (Math.hypot(h[0] - x, h[1] - y) <= hitRadius()) return j;
        }
        return -1;
    }

    /** The selected curve; a plain frame first becomes one through the grid's columns (as its own Undo step). */
    private Curve curve() {
        Curve c = model.selectedCurve();
        if (c != null) return c;
        Drawn was = model.drawn(model.selected());
        String how;
        if (was != null && was.equals(convertedTo) && convertedFrom instanceof Curve back) {
            c = back;
            how = "its curve again";
        } else if (was instanceof Steps st) {
            c = Curve.fromSteps(st);
            how = "a curve with the same shape as its steps (" + c.count() + " points)";
        } else {
            c = Curve.fit(model.selectedFrame(), Curve.FIT_TOLERANCE, FIT_POINTS);
            how = "a curve of " + c.count() + " points following what was drawn";
        }
        model.changeDrawn(null, c);
        if (was != null) {
            convertedFrom = was;
            convertedTo = c;
        }
        picked.clear();
        stepNews.accept("Frame " + (model.selected() + 1) + " is now " + how + " (Undo puts it back).");
        return c;
    }

    /**
     * The cells a paint drag covers, from the press (ax, ay) to the pointer (bx, by), in widget pixels: {x0, x1,
     * cycles, yFrom, yTo}. One cycle per grid column crossed (without Snap and past one column: exactly between the
     * two, one cycle); bottom at the press height, top at the pointer's, the full height for a sideways drag.
     */
    double[] cells(double ax, double ay, double bx, double by) {
        double pad = pad();
        double iw = Math.max(1, vN() - 2 * pad);
        double a = Math.max(0, Math.min(1, (ax - pad) / iw));
        double b = Math.max(0, Math.min(1, (bx - pad) / iw));
        int c0 = Math.min(gridX - 1, (int) Math.floor(a * gridX));
        int c1 = Math.min(gridX - 1, (int) Math.floor(b * gridX));
        double x0;
        double x1;
        int cycles;
        if (snap || Math.abs(b - a) < 1.0 / gridX) {
            x0 = (double) Math.min(c0, c1) / gridX;
            x1 = (double) (Math.max(c0, c1) + 1) / gridX;
            cycles = Math.abs(c1 - c0) + 1;
        } else {
            x0 = Math.min(a, b);
            x1 = Math.max(a, b);
            cycles = 1;
        }
        double yFrom = toY(ay);
        double yTo = toY(by);
        if (Math.abs(yTo - yFrom) < range() / gridY) { // a sideways drag: the full height
            yFrom = -range();
            yTo = range();
        }
        return new double[] {x0, x1, cycles, Math.max(-1, yFrom), Math.min(1, yTo)};
    }

    /** Removes the selected points (never the ends). False when nothing was removed. */
    boolean deletePicked() {
        Curve c = model.selectedCurve();
        if (c == null) return false;
        Curve next = c.removed(picked);
        picked.clear();
        if (next == c) return false;
        model.changeDrawn(null, next);
        return true;
    }

    private void keepPickedValid() {
        Curve c = model.selectedCurve();
        int n = c == null ? 0 : c.count();
        picked.removeIf(i -> i >= n);
    }

    /**
     * The steps: a line at each step boundary and a handle at each level (pink where a step doesn't glide). A frame
     * that isn't steps yet shows only the boundaries it would get.
     */
    private void paintSteps(mew g, double pad, double iw, double ih, double range) {
        Steps st = model.selectedSteps();
        int count = st != null ? st.count() : stepCount;
        for (int s = 1; s < count; s++) rect(g, Math.floor(pad + iw * s / count), pad, 1, ih, STEP_LINE);
        if (st == null) return;
        double half = ih / 2 / range;
        double thick = Math.max(3, Cwy(4L));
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
    private void paintLabels(mew g, double pad, double iw, double ih, double range) {
        OMF font = Ink.font(this);
        if (font == null) return;
        double ascent = Ink.ascent(font);
        double gap = Cwy(3L);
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
    private void paintBars(mew g, double pad, double iw, double ih) {
        if (mode == EditorModel.TableMode.FILTER) {
            paintResponse(g, pad, iw, ih);
            return;
        }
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

    /** The bar (0 = harmonic 1) under {@code px} (not in a Filter table: see {@link #filterHarmonicsAt}). */
    private int barAt(double px) {
        double pad = pad();
        int n = bars();
        return (int) Math.max(0, Math.min(n - 1, Math.floor((px - pad) / Math.max(1, vN() - 2 * pad) * n)));
    }

    /**
     * The level for a pointer at {@code py}: the square of its height (with Snap, the height on the grid's rows). In a
     * Filter table the height is dB below the loudest band as the drag began ({@link #dbRef}), Snap on 6 dB steps.
     */
    private double levelAt(double py) {
        double pad = pad();
        double v = Math.max(0, Math.min(1, 1 - (py - pad) / Math.max(1, COd() - 2 * pad)));
        if (mode == EditorModel.TableMode.FILTER) {
            v = Math.max(0, Math.min(1, 1 - (py - pad) / Math.max(1, COd() - 2 * pad - gutterBottom())));
            // the response |X_h| · h, in dB below the loudest as the drag began
            double db = (v - 1) * FilterGuides.FLOOR_DB;
            if (snap) db = Math.rint(db / 6) * 6;
            return db <= -FilterGuides.FLOOR_DB + 0.01 ? 0 : dbRef * Math.pow(10, db / 20);
        }
        if (snap) v = Grid.snapLevel(v, gridY);
        return v * v;
    }

    /** A Filter table's 0 dB, as the drag began: the loudest response |X_h| · h (or a level for a silent frame). */
    private double dbRef = 0.5;

    // ----- Filter tables: the response EB WaveFilter reads, |X_h| · h over harmonics 1..1023, in dB -----

    /** The last harmonic a Filter view shows: 1023, fewer for frames under 2048 points. */
    private int filterTop() {
        return FilterGuides.top(model.table().frameSize());
    }

    /** The response of the selected frame, r[h] = |X_h| · h. */
    private double[] filterCurve() {
        return FilterGuides.curve(Harmonics.analyze(model.selectedFrame()).amp(), filterTop());
    }

    /** The harmonics (first, last) under the pixel at {@code px}: several where one pixel holds many. */
    private int[] filterHarmonicsAt(double px) {
        double pad = pad();
        double bw = Math.max(1, vN() - 2 * pad - gutterLeft());
        double x = Math.floor(px) - pad - gutterLeft();
        return FilterGuides.harmonicsIn(x / bw, (x + 1) / bw, filterTop());
    }

    private static final iK RESPONSE = new iK(0.40f, 0.86f, 0.70f);
    private static final iK CUTOFF = new iK(0.36f, 0.50f, 0.62f);

    private static final iK SPIKE = new iK(0.95f, 0.75f, 0.30f);
    private static final iK GHOST = new iK(0.60f, 0.60f, 0.66f);

    /** A Filter view's margin on the left, for the dB labels (the bars start after it). */
    private double gutterLeft() {
        return Cwy(46L);
    }

    /** A Filter view's margin at the bottom, for the band labels (the bars end above it). */
    private double gutterBottom() {
        return Cwy(16L);
    }

    /**
     * The frame as EB WaveFilter reads it: harmonic h's response |X_h| · h (a saw is flat), harmonics 1 to 1023, on an
     * octave axis (each octave the same width, as an EQ draws it; each harmonic centred on its own pitch), its height in dB below the loudest (−72 dB at the
     * bottom). Where a harmonic is at least 3 pixels wide it is a bar of its own; further up, where a pixel holds
     * several, each pixel column shows the loudest of them. Guides: dB rows labelled in a margin on the left; octave
     * lines, labelled in a margin below with the harmonic and its pitch at WaveFilter's default Cutoff (h/20 × 1 kHz);
     * a brighter line at harmonic 20, where Cutoff sits; the previous frame's response as a thin line; harmonics that
     * spike away from their neighbours in amber. No text sits over the bars: the readout is in the Harmonics card.
     */
    private void paintResponse(mew g, double pad, double iw0, double ih0) {
        int n = filterTop();
        double[] r = filterCurve();
        double ref = FilterGuides.loudest(r, n);
        boolean[] spikes = FilterGuides.spikes(r, n);
        double x0v = pad + gutterLeft(); // the bars' area
        double bw = Math.max(1, iw0 - gutterLeft());
        double ih = Math.max(1, ih0 - gutterBottom());
        rect(g, x0v, pad, bw, ih, BAR_BG);
        int cols = (int) Math.ceil(bw) + 1;
        double[] colMax = new double[cols]; // narrow harmonics: the loudest per pixel column
        boolean[] colSpike = new boolean[cols];
        for (int h = 1; h <= n; h++) {
            double x0 = Math.floor(x0v + bw * FilterGuides.x(FilterGuides.lowEdge(h), n));
            double x1 = Math.floor(x0v + bw * FilterGuides.x(FilterGuides.highEdge(h), n));
            double bh = Math.floor(FilterGuides.height(r[h], ref) * ih);
            if (x1 - x0 >= 3) {
                double gap = x1 - x0 >= 5 ? Math.max(1, Math.floor((x1 - x0) * 0.15)) : 1;
                double bwi = Math.max(1, x1 - x0 - gap);
                rect(g, x0, pad + ih - bh, bwi, bh, spikes[h] ? SPIKE : RESPONSE);
            } else {
                int c = (int) Math.max(0, Math.min(cols - 1, x0 - x0v));
                colMax[c] = Math.max(colMax[c], bh);
                colSpike[c] |= spikes[h];
            }
        }
        for (int c = 0; c < cols; c++) {
            if (colMax[c] > 0) rect(g, x0v + c, pad + ih - colMax[c], 1, colMax[c], colSpike[c] ? SPIKE : RESPONSE);
        }
        // The previous frame, for continuity across the table.
        int sel = model.selected();
        if (sel > 0 && !model.hasRange()) {
            double[] prev = FilterGuides.curve(Harmonics.analyze(model.table().frame(sel - 1)).amp(), n);
            double pref = FilterGuides.loudest(prev, n);
            if (pref > 0) {
                g.Dmn();
                try {
                    g.oUy(GHOST);
                    g.FUU(Math.max(1.0, Cwy(1L)));
                    g.Ac();
                    double lastX = Double.NEGATIVE_INFINITY;
                    for (int h = 1; h <= n; h++) {
                        double x = x0v + bw * FilterGuides.x(h, n);
                        if (h > 1 && h < n && x - lastX < 1) continue; // one point per pixel is enough
                        double y = pad + ih - FilterGuides.height(prev[h], pref) * ih;
                        if (h == 1) g.PDZ(x, y);
                        else g.sxw(x, y);
                        lastX = x;
                    }
                    g.dKC();
                } finally {
                    g.Jib();
                }
            }
        }
        for (int db : FilterGuides.ROWS_DB) {
            double y = Math.floor(pad + ih * (-db / FilterGuides.FLOOR_DB));
            rect(g, x0v, y, bw, 1, db == 0 ? AXIS : db == -6 ? MAJOR : GRID);
        }
        for (int h = 2; h <= n; h *= 2) {
            double x = Math.floor(x0v + bw * FilterGuides.x(h, n));
            rect(g, x, pad, 1, ih, MAJOR);
        }
        rect(g, Math.floor(x0v + bw * FilterGuides.x(FilterGuides.CUTOFF_HARMONIC, n)), pad, 1, ih, CUTOFF);
        OMF font = Ink.font(this);
        if (font == null) return;
        double ascent = Ink.ascent(font);
        double gapT = Cwy(3L);
        double lastLabel = Double.NEGATIVE_INFINITY;
        for (int db : FilterGuides.ROWS_DB) { // in the left margin, right-aligned against the bars
            double y = Math.floor(pad + ih * (-db / FilterGuides.FLOOR_DB));
            String t = db == 0 ? "0 dB" : db + " dB";
            double base = Math.min(pad + ih, Math.max(pad + ascent, y + ascent / 2 - 1));
            if (base - lastLabel < ascent + gapT) continue; // a short view: skip labels that would overlap
            Ink.text(g, font, x0v - gapT - Ink.width(font, t), base, t, db == -6 ? NAME : LABEL);
            lastLabel = base;
        }
        double octave = bw * (FilterGuides.x(2, n) - FilterGuides.x(1, n));
        boolean withHz = octave > Ink.width(font, "h16 800 Hz") + 3 * gapT;
        int every = 1; // octaves between labels, when even "h512" doesn't fit
        while (every < 8 && octave * every < Ink.width(font, "h512") + 3 * gapT) every *= 2;
        double below = pad + ih + ascent + Cwy(3L);
        double right = x0v + bw;
        int k = 0;
        for (int h = 1; h <= n; h *= 2, k++) { // in the bottom margin
            if (k % every != 0) continue;
            double x = Math.floor(x0v + bw * FilterGuides.x(h, n));
            String label = "h" + h + (withHz ? " " + FilterGuides.freq(FilterGuides.hz(h)) : "");
            double tx = h == 1 ? x0v : x - Ink.width(font, label) / 2;
            if (tx + Ink.width(font, label) > right) continue;
            Ink.text(g, font, tx, below, label, LABEL);
        }
    }

    // ----- Shaper tables: the transfer curve's guides -----

    private static final iK CLEAN = new iK(0.40f, 0.62f, 0.86f);

    /**
     * Behind a Shaper frame: the clean diagonal (output = input), the input-0 line, output rows labelled on the left and
     * the input along the bottom (−1 at the left edge, +1 at the right).
     */
    private void paintShaperGuides(mew g, double pad, double iw, double ih, double range) {
        double half = ih / 2 / range;
        double mid = pad + ih / 2;
        rect(g, Math.floor(pad + iw / 2), pad, 1, ih, AXIS); // input 0
        g.Dmn();
        try { // the clean line, dashed
            g.oUy(CLEAN);
            g.FUU(Math.max(1.0, Cwy(1L)));
            int dashes = 32;
            for (int d = 0; d < dashes; d += 2) {
                double u0 = d / (double) dashes;
                double u1 = (d + 1) / (double) dashes;
                g.Ac();
                g.PDZ(pad + iw * u0, mid - (2 * u0 - 1) * half);
                g.sxw(pad + iw * u1, mid - (2 * u1 - 1) * half);
                g.dKC();
            }
        } finally {
            g.Jib();
        }
        OMF font = Ink.font(this);
        if (font == null) return;
        double ascent = Ink.ascent(font);
        double gap = Cwy(3L);
        double rowH = ih / gridY;
        int everyY = Math.max(1, (int) Math.ceil((ascent + gap) / Math.max(1, rowH)));
        for (int i = 0; i <= gridY; i += everyY) {
            double y = pad + rowH * i;
            double base = i == 0 ? y + ascent + 1 : i == gridY ? y - 2 - ascent - gap : y + ascent / 2 - 1;
            Ink.text(g, font, pad + gap, base, Grid.yLabel(Grid.yValue(i, gridY, range)), LABEL);
        }
        String[] ins = {"in -1", "-0.5", "0", "+0.5", "+1"};
        for (int k = 0; k < ins.length; k++) {
            double x = pad + iw * k / 4.0;
            double tw = Ink.width(font, ins[k]);
            double tx = k == 0 ? x + gap : k == 4 ? x - tw - gap : x - tw / 2;
            Ink.text(g, font, tx, pad + ih - 2, ins[k], LABEL);
        }
    }

    /** Top right of a Shaper frame: what input 0 gives, the gain there, and its symmetry. */
    private void paintShaperReadout(mew g, double pad, double iw) {
        OMF font = Ink.font(this);
        if (font == null) return;
        String s = ShaperGuides.readout(model.selectedFrame());
        double right = pad + iw - Ink.width(font, s) - Cwy(6L);
        Ink.text(g, font, right, pad + Ink.ascent(font) + Cwy(6L), s, s.startsWith("!") ? LIMIT : LABEL);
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

    static void drawWave(mew g, float[] f, double x, double y, double w, double h, iK colour, double width,
            double range) {
        drawWave(g, f, x, y, w, h, colour, width, range, false);
    }

    /** As above; {@code curve}: a transfer curve, first sample at the left edge and last at the right, not a cycle. */
    static void drawWave(mew g, float[] f, double x, double y, double w, double h, iK colour, double width,
            double range, boolean curve) {
        int n = f.length;
        int cols = Math.max(1, (int) Math.floor(w));
        g.Dmn(); // save
        try {
            g.oUy(colour);
            g.FUU(width); // line width
            g.sxw(fIB.oUy); // bevel joins
            g.Ac(); // new path
            Path p = new Path(g);
            if (n <= 2 * cols) {
                if (curve) for (int i = 0; i < n; i++) p.to(x + w * i / Math.max(1, n - 1), Grid.levelY(clamp(f[i], range), y, h, range));
                else for (int i = 0; i <= n; i++) p.to(x + w * i / n, Grid.levelY(clamp(f[i % n], range), y, h, range));
            } else {
                double lastY = Grid.levelY(clamp(f[0], range), y, h, range);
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
                    double yLo = Grid.levelY(clamp(lo, range), y, h, range);
                    double yHi = Grid.levelY(clamp(hi, range), y, h, range);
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
                p.to(x + w, Grid.levelY(clamp(f[curve ? n - 1 : 0], range), y, h, range));
            }
            g.dKC(); // stroke what is left
        } finally {
            g.Jib(); // restore
        }
    }

    /** Builds a polyline, stroking it every {@link #CHUNK} points and carrying on from the last point. */
    private static final class Path {
        private final mew g;
        private int count;
        private double lx;
        private double ly;

        Path(mew g) {
            this.g = g;
        }

        void to(double x, double y) {
            if (count == 0) g.PDZ(x, y); // move to
            else g.sxw(x, y); // line to
            count++;
            lx = x;
            ly = y;
            if (count % CHUNK == 0) {
                g.dKC(); // stroke
                g.Ac();
                g.PDZ(lx, ly); // the line carries on from here
            }
        }
    }

    static void rect(mew g, double x, double y, double w, double h, iK colour) {
        if (w <= 0 || h <= 0) return;
        g.oUy(colour);
        g.PDZ(x, y, w, h);
        g.Nr();
    }

    /** The wave's area, faint orange: down to the zero line (audio) or the bottom (LFO). */
    static final iK WAVE_FILL = new iK(0.98f, 0.62f, 0.20f, 0.13f);

    static void fillWave(mew g, float[] f, double x, double y, double w, double h, double range, boolean toBottom) {
        fillWave(g, f, x, y, w, h, range, toBottom, false);
    }

    static void fillWave(mew g, float[] f, double x, double y, double w, double h, double range, boolean toBottom,
            boolean curve) {
        int n = f.length;
        double floor = toBottom ? y + h : Grid.levelY(0, y, h, range);
        int cols = Math.max(2, Math.min(n, (int) Math.floor(w / 2)));
        g.Dmn(); // save
        try {
            g.Ac(); // new path
            g.PDZ(x, floor); // move to
            for (int c = 0; c <= cols; c++) {
                int s = curve ? (int) Math.min(n - 1, (long) c * (n - 1) / cols) : (int) ((long) c * n / cols) % n;
                g.sxw(x + w * c / cols, Grid.levelY(clamp(f[s], range), y, h, range)); // line to
            }
            g.sxw(x + w, floor);
            g.oUy(WAVE_FILL);
            g.Nr(); // fill
        } finally {
            g.Jib(); // restore
        }
    }

    /** "Frame 3 of 16 (Key Frame)" or "Frames 2-5 of 16", top left, past the row labels. */
    private void paintFrameName(mew g, double pad) {
        OMF font = Ink.font(this);
        if (font == null) return;
        int n = model.table().frameCount();
        String s = model.hasRange() ? "Frames " + (model.rangeStart() + 1) + "-" + (model.rangeEnd() + 1) + " of " + n
                : "Frame " + (model.selected() + 1) + " of " + n + (model.isKeyframe(model.selected()) ? " (Key Frame)" : "");
        Ink.text(g, font, pad + Cwy(56L), pad + Ink.ascent(font) + Cwy(6L), s, NAME);
    }

    static final iK NAME = new iK(0.86f, 0.86f, 0.88f);

    private static double clamp(double v, double range) {
        return Double.isFinite(v) ? Math.max(-range, Math.min(range, v)) : 0;
    }

    // ----- drawing with the mouse -----

    /** The selected frame's steps; a plain frame is quantized into {@link #stepCount} steps first. */
    private Steps steps() {
        Steps st = model.selectedSteps();
        if (st != null) return st;
        Drawn was = model.drawn(model.selected());
        if (was != null && was.equals(convertedTo) && convertedFrom instanceof Steps back) {
            stepNews.accept("Frame " + (model.selected() + 1) + " is its steps again.");
            return back;
        }
        if (was != null) {
            Steps made = Steps.fromFrame(model.selectedFrame(), stepCount, stepGlide, stepCurve, stepEdge);
            convertedFrom = was;
            convertedTo = made;
            stepNews.accept("Frame " + (model.selected() + 1) + " is now " + stepCount + " steps, each at the average of "
                    + "the curve there (switch back before editing to get the curve again).");
            return made;
        }
        stepNews.accept("Frame " + (model.selected() + 1) + " is now " + stepCount + " steps, quantized from what was "
                + "drawn (Undo puts the samples back).");
        return Steps.fromFrame(model.selectedFrame(), stepCount, stepGlide, stepCurve, stepEdge);
    }

    /** The step under {@code px}, of {@code count}. */
    private int stepAt(double px, int count) {
        double pad = pad();
        double x = Math.max(0, Math.min(1, (px - pad) / Math.max(1, vN() - 2 * pad)));
        return Math.min(count - 1, (int) Math.floor(x * count));
    }

    private void toggleGlide(double px) {
        boolean plain = model.selectedSteps() == null;
        Steps st = steps();
        int s = stepAt(px, st.count());
        Steps next = st.withGlideFlag(s, !st.glides(s));
        model.changeDrawn(null, next);
        if (!plain) {
            stepNews.accept("Step " + (s + 1) + (next.glides(s) ? " glides in from the step before"
                    : " jumps straight to its level") + (next.glide() == 0 ? " (once Glide is above 0)." : "."));
        }
    }

    /** 0..1 across the frame. */
    private double toX(double px) {
        double pad = pad();
        double x = Math.max(0, Math.min(1, (px - pad) / Math.max(1, vN() - 2 * pad)));
        return snap ? Grid.snapX(x, gridX) : x;
    }

    /** -1..1, up is positive. */
    private double toY(double py) {
        double pad = pad();
        double y = Math.max(-1, Math.min(1, 1 - 2 * (py - pad) / Math.max(1, COd() - 2 * pad)));
        y = snap ? Grid.snapY(y, gridY, 1) : y;
        return y * range(); // the view may reach past full scale
    }

    /** Keys while the waveform has keyboard focus: Delete in the Curve display, then {@link EditorKeys}. */
    @Override
    public boolean PDZ(eqG key) {
        if (model != null && display == Display.CURVE && isDelete(key)) {
            boolean[] done = {false};
            EditorSession.run("deleting points", () -> {
                done[0] = deletePicked();
                stepNews.accept(done[0] ? "Removed the selected points."
                        : "Select points to delete (click, " + Platform.cmd() + "-click or drag a box); in the Curve tab Delete never "
                        + "removes the frame (Delete Frame does).");
            });
            return true;
        }
        return model != null && EditorKeys.keyDown(key, model) || super.PDZ(key);
    }

    private static boolean isDelete(eqG e) {
        try {
            eqD key = e.Nr() != null ? e.Nr() : e.FUU();
            String name = key == null || key.oUy == null ? "" : key.oUy.toLowerCase(java.util.Locale.ROOT);
            return name.equals("delete") || name.equals("backspace") || name.equals("del");
        } catch (Throwable t) {
            return false;
        }
    }

    /** Takes keyboard focus (a click), so Ctrl+Z here undoes the editor's strokes. */
    void takeFocus() {
        try {
            ju_();
        } catch (Throwable ignored) {
            // not in a window
        }
    }

    // Bitwig asks for the primary gesture (beI) before the fallback (Gef); both start a stroke.
    @Override
    public dtg sxw(eqK button, double x, double y, eqJ mods, int clickCount) {
        if (button != eqK.sxw || model == null) return super.sxw(button, x, y, mods, clickCount);
        // Bitwig also calls this while hovering, to ask whether a click would be handled; only act on the press.
        return new Stroke(x, y);
    }

    @Override
    public dtg PDZ(eqK button, double x, double y, eqJ mods, int clickCount) {
        if (button != eqK.sxw || model == null) return super.PDZ(button, x, y, mods, clickCount);
        return new Stroke(x, y);
    }

    /**
     * One stroke. The press position (x, y) is in this widget's own coordinates; later points add how far the pointer
     * has moved since the press, which is the same in any coordinate space.
     */
    private final class Stroke extends dtg {
        private final double pressX;
        private final double pressY;
        private double startEvX;
        private double startEvY;
        private double lastX;
        private double lastY;
        private boolean active;
        private int lastBar;
        /** A Filter drag's last harmonics (first, last) under the pointer. */
        private int[] lastRange = {1, 1};
        private double lastLevel;
        private int lastStep;
        /** In the Curve display: what the drag does, and the curve as it was at the press. */
        private int curveMode; // 0 none, 1 move points, 2 bend, 3 box
        private Curve base;
        private int grabbed;
        private boolean boxAdds;

        Stroke(double x, double y) {
            pressX = x;
            pressY = y;
        }

        /** A drag gesture: keep sending the drag events after the press (without this, none arrive). */
        @Override
        public boolean jC_() {
            return true;
        }

        @Override
        public void sxw(dKW press) {
            super.sxw(press);
            EditorSession.run("starting a stroke", () -> {
                startEvX = press.dKC();
                startEvY = press.beK();
                active = true;
                lastX = toX(pressX);
                lastY = toY(pressY);
                takeFocus();
                eqJ mods = press.byo();
                if (display == Display.CURVE) {
                    pressCurve(mods == null ? 0 : mods.byo());
                    return;
                }
                if (display == Display.STEPS && mods != null && (mods.byo() & ALT) != 0) {
                    active = false; // Alt-click: a step's glide, no drag
                    toggleGlide(pressX);
                    return;
                }
                model.beginEdit();
                if (display == Display.STEPS) {
                    lastStep = stepAt(pressX, steps().count());
                    lastLevel = toY(pressY);
                    model.setDrawn(steps().withLevel(lastStep, lastLevel));
                } else if (display == Display.HARMONICS) {
                    if (mode == EditorModel.TableMode.FILTER) {
                        double ref = FilterGuides.loudest(filterCurve(), filterTop());
                        dbRef = ref > 1e-9 ? ref : 0.5;
                        lastRange = filterHarmonicsAt(pressX);
                        lastLevel = levelAt(pressY);
                        setResponse(lastRange[0], lastRange[1], lastRange, lastLevel, lastRange, lastLevel);
                        return;
                    }
                    lastBar = barAt(pressX);
                    lastLevel = levelAt(pressY);
                    model.setHarmonic(lastBar + 1, lastLevel);
                } else if (tool == Tool.SHAPE) {
                    paintCells(pressX, pressY);
                } else if (tool == Tool.FREEHAND) {
                    model.drawSegment(lastX, lastY, lastX, lastY);
                }
            });
        }

        @Override
        public void sxw(dLb drag) {
            super.sxw(drag);
            if (!active) return;
            EditorSession.run("drawing", () -> {
                double px = pressX + (drag.dKC() - startEvX);
                double py = pressY + (drag.beK() - startEvY);
                if (!dragLogged) {
                    dragLogged = true;
                    WigTableMod.log("first drag: press local " + pressX + "," + pressY + " press event "
                            + startEvX + "," + startEvY + " drag event " + drag.dKC() + "," + drag.beK()
                            + " -> local " + px + "," + py + " of " + vN() + "x" + COd());
                }
                if (display == Display.HARMONICS) {
                    if (mode == EditorModel.TableMode.FILTER) dragResponse(filterHarmonicsAt(px), levelAt(py));
                    else dragBars(barAt(px), levelAt(py));
                    return;
                }
                if (display == Display.STEPS) {
                    dragSteps(px, toY(py));
                    return;
                }
                if (display == Display.CURVE) {
                    eqJ mods = drag.byo();
                    dragCurve(px, py, mods != null && (mods.byo() & SHIFT) != 0);
                    return;
                }
                double x = toX(px);
                double y = toY(py);
                if (tool == Tool.SHAPE) {
                    paintCells(px, py);
                    return;
                }
                if (tool == Tool.LINE) {
                    model.redrawLine(toX(pressX), toY(pressY), x, y);
                } else {
                    model.drawSegment(lastX, lastY, x, y);
                    lastX = x;
                    lastY = y;
                }
            });
        }

        private void pressCurve(int bits) {
            long now = System.nanoTime();
            boolean twice = now - lastCurvePress < DOUBLE_NS
                    && Math.hypot(pressX - lastCurveX, pressY - lastCurveY) <= hitRadius();
            lastCurvePress = twice ? 0 : now;
            lastCurveX = pressX;
            lastCurveY = pressY;
            if (curvePaint) {
                lastCurvePress = 0;
                base = curve();
                model.beginEdit();
                curveMode = 4;
                active = true;
                paintPreset(pressX, pressY);
                return;
            }
            boolean hadCurve = model.selectedCurve() != null;
            Curve c = curve();
            keepPickedValid();
            int point = pointAt(c, pressX, pressY);
            int seg = point < 0 ? handleAt(c, pressX, pressY) : -1;
            curveMode = 0;
            active = false;
            if (twice && hadCurve) {
                if (point > 0 && point < c.count() - 1) {
                    model.changeDrawn(null, c.removed(java.util.Set.of(point)));
                    picked.clear();
                } else if (point < 0 && c.count() < Curve.MAX) {
                    double x = toX(pressX);
                    model.changeDrawn(null, c.inserted(x, toY(pressY)));
                    picked.clear();
                    picked.add(c.insertIndex(x));
                }
                return;
            }
            if (point >= 0) {
                if (Platform.shortcutHeld(bits)) {
                    if (!picked.remove(point)) picked.add(point);
                    repaint();
                    return;
                }
                if (!picked.contains(point)) {
                    picked.clear();
                    picked.add(point);
                }
                curveMode = 1;
                grabbed = point;
            } else if (seg >= 0) {
                if ((bits & ALT) != 0) {
                    Curve next = c.withHold(seg, !c.hold(seg));
                    model.changeDrawn(null, next);
                    stepNews.accept("Segment " + (seg + 1) + (next.hold(seg) ? " holds its first point's level, then "
                            + "jumps." : " is a curve again."));
                    return;
                }
                curveMode = 2;
                grabbed = seg;
            } else {
                curveMode = 3;
                boxAdds = Platform.shortcutHeld(bits);
                if (!boxAdds) picked.clear();
                box = new double[] {pressX, pressY, pressX, pressY};
                active = true;
                repaint();
                return;
            }
            base = model.selectedCurve();
            model.beginEdit();
            active = true;
        }

        private void dragCurve(double x, double y, boolean fine) {
            double scale = fine ? 0.1 : 1;
            double pad = pad();
            double iw = Math.max(1, vN() - 2 * pad);
            double ih = Math.max(1, COd() - 2 * pad);
            if (curveMode == 4) {
                paintPreset(x, y);
                return;
            }
            if (curveMode == 3) {
                box[2] = x;
                box[3] = y;
                repaint();
                return;
            }
            if (base == null) return;
            if (curveMode == 1) {
                double dx = (x - pressX) / iw * scale;
                double dy = -(y - pressY) / (ih / 2) * range() * scale;
                if (snap && !fine) { // the grabbed point lands on the grid; the others keep their distance
                    dx = Grid.snapX(base.x(grabbed) + dx, gridX) - base.x(grabbed);
                    dy = Grid.snapY((base.y(grabbed) + dy) / range(), gridY, 1) * range() - base.y(grabbed);
                }
                model.setDrawn(base.moved(picked, dx, dy));
            } else if (curveMode == 2) {
                double bend = base.bend(grabbed) - (y - pressY) / (ih / 2) * (fine ? 0.25 : 1.5);
                model.setDrawn(base.withBend(grabbed, bend));
            }
        }

        /** Selects the points inside the box. */
        private void endBox() {
            Curve c = model.selectedCurve();
            if (c != null && box != null) {
                double x0 = Math.min(box[0], box[2]);
                double x1 = Math.max(box[0], box[2]);
                double y0 = Math.min(box[1], box[3]);
                double y1 = Math.max(box[1], box[3]);
                for (int i = 0; i < c.count(); i++) {
                    double px = px(c.x(i));
                    double py = py(c.y(i));
                    if (px >= x0 && px <= x1 && py >= y0 && py <= y1) picked.add(i);
                }
                if (!picked.isEmpty()) stepNews.accept(picked.size() + " point" + (picked.size() == 1 ? "" : "s")
                        + " selected: drag one to move them together, Delete removes them.");
            }
            box = null;
            repaint();
        }

        /**
         * The Shape tool: one cycle of {@link #paintWith} in each grid column from the press to the pointer (without
         * Snap: exactly between them, one cycle). Vertically it runs from the press height (its bottom) to the
         * pointer's (its top); a drag that stays within half a row fills the full height.
         */
        private void paintCells(double px, double py) {
            double[] c = cells(pressX, pressY, px, py);
            model.repaintShape(paintWith, c[0], c[1], (int) c[2], c[3], c[4]);
        }

        /** The Curve display's paint mode: {@link #paintPreset} into the cells, over the curve at the press. */
        private void paintPreset(double px, double py) {
            if (base == null) return;
            double[] c = cells(pressX, pressY, px, py);
            Curve next = base.painted(paintPreset.curve(), c[0], c[1], (int) c[2], c[3], c[4]);
            if (next == null) {
                stepNews.accept("That would take the curve past " + Curve.MAX + " points; paint fewer cells.");
                return;
            }
            model.setDrawn(next);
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
            model.setDrawn(st);
            lastStep = step;
            lastLevel = level;
        }

        /** Sets every bar from the last one to this one, the levels in a straight line between, so none are skipped. */
        /** A level between two dragged-over bars: in dB in a Filter table (the heights drawn), else linear. */
        private double between(double from, double to, double t) {
            if (mode != EditorModel.TableMode.FILTER) return from + (to - from) * t;
            double h = FilterGuides.height(from, dbRef) + (FilterGuides.height(to, dbRef) - FilterGuides.height(from, dbRef)) * t;
            return h <= 0 ? 0 : dbRef * Math.pow(10, (h - 1) * FilterGuides.FLOOR_DB / 20);
        }

        /**
         * A Filter drag from the last pointer position to this one: every harmonic between them (and under either) is
         * set, the response in a straight line in dB along the octave axis, so none are skipped however fast it moves.
         */
        private void dragResponse(int[] range, double level) {
            int lo = Math.min(lastRange[0], range[0]);
            int hi = Math.max(lastRange[1], range[1]);
            setResponse(lo, hi, lastRange, lastLevel, range, level);
            lastRange = range;
            lastLevel = level;
        }

        /** Sets the response of harmonics lo..hi, from {@code l0} at range {@code r0} to {@code l1} at range {@code r1}. */
        private void setResponse(int lo, int hi, int[] r0, double l0, int[] r1, double l1) {
            double c0 = Math.log(Math.sqrt((double) r0[0] * r0[1]));
            double c1 = Math.log(Math.sqrt((double) r1[0] * r1[1]));
            double[] amps = new double[hi - lo + 1];
            for (int h = lo; h <= hi; h++) {
                double t = Math.abs(c1 - c0) < 1e-12 ? 1 : Math.max(0, Math.min(1, (Math.log(h) - c0) / (c1 - c0)));
                boolean inNew = h >= r1[0] && h <= r1[1];
                double v = inNew ? l1 : between(l0, l1, t);
                amps[h - lo] = FilterGuides.levelFor(h, v);
            }
            model.setHarmonics(lo, amps);
        }

        private void dragBars(int bar, double level) {
            int step = bar >= lastBar ? 1 : -1;
            int span = Math.abs(bar - lastBar);
            for (int i = span == 0 ? 0 : 1; i <= span; i++) {
                int b = lastBar + i * step;
                double v = span == 0 ? level : between(lastLevel, level, (double) i / span);
                model.setHarmonic(b + 1, v);
            }
            lastBar = bar;
            lastLevel = level;
        }

        @Override
        public void sxw(dKX release) {
            active = false;
            if (curveMode == 3) EditorSession.run("selecting points", this::endBox);
            curveMode = 0;
            super.sxw(release);
            takeFocus(); // Bitwig's own click handling can take focus back after the press
        }

        /** The gesture was cancelled (focus lost, Escape): the stroke so far stays, as one Undo step. */
        @Override
        public void jV_() {
            active = false;
            if (curveMode == 3) {
                box = null;
                repaint();
            }
            curveMode = 0;
            super.jV_();
        }
    }
}
