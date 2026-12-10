package dev.redtile21.wavetableeditor.bitwig;

// Bitwig names are Windows 6.1.7 (compile jar); retarget.py translates them to Windows 6.1.4 for release.
import bitwig.obf.SZB; // an RGB colour
import bitwig.obf.dLf; // a mouse press
import bitwig.obf.dLg; // a mouse release
import bitwig.obf.dLk; // a mouse drag (ymo(): the modifier keys held now)
import bitwig.obf.dXM; // a container that paints itself
import bitwig.obf.dtt; // a mouse gesture controller
import bitwig.obf.eqv; // modifier keys (ymo(): bits)
import bitwig.obf.eqw; // a mouse button (eqw.beI: the left button)
import com.bitwig.base.geom.uXa; // a widget size
import com.bitwig.graphics.iiG; // a font
import com.bitwig.graphics.ijY; // Bitwig's 2D graphics

import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

/**
 * An amount: a small bar with its name on the left and its value on the right, filled to the value. Drag sideways or
 * up and down to change it (Shift: finer, also mid-drag: ten times for a range, one value per short distance for a
 * list); double-click resets it. Either a range (optionally whole numbers) or a list of offered values. Bitwig's own knobs are tied to device parameters, so the
 * editor has this one of its own.
 */
final class Amount extends dXM {

    private static final SZB FILL_BG = new SZB(0.11f, 0.11f, 0.12f);
    private static final SZB FILL = new SZB(0.19f, 0.31f, 0.47f);
    private static final SZB EDGE = new SZB(0.36f, 0.36f, 0.39f);
    private static final SZB TEXT = new SZB(0.86f, 0.86f, 0.88f);
    private static final SZB NAME = new SZB(0.80f, 0.80f, 0.84f);
    private static final int SHIFT = 1;
    /** Layout units of drag for the whole range. */
    private static final long SPAN = 240L;
    /** Layout units of drag per value of a list, with Shift. */
    private static final long FINE_STEP = 40L;
    /** Two presses closer than this are a double-click. */
    private static final long DOUBLE_NS = 400_000_000L;

    private String name;
    private double min;
    private double max;
    private double reset;
    private boolean whole;
    private double[] offered; // when not null: the values offered, in order
    private DoubleFunction<String> format = v -> String.valueOf(v);
    private DoubleConsumer onChange = v -> { };
    private Runnable onRelease = () -> { };
    private long widthUnits = 120L;
    private double value;
    private long lastPress;

    private Amount() {
    }

    /** A range from {@code min} to {@code max}; double-click goes back to {@code reset}. */
    static Amount range(String name, double min, double max, double reset) {
        Amount a = create(name);
        a.min = min;
        a.max = max;
        a.reset = reset;
        a.value = reset;
        return a;
    }

    /** One of {@code values}, in order; double-click goes back to {@code reset}. */
    static Amount choice(String name, int[] values, int reset) {
        Amount a = create(name);
        a.offered = new double[values.length];
        for (int i = 0; i < values.length; i++) a.offered[i] = values[i];
        a.min = 0;
        a.max = values.length - 1;
        a.reset = reset;
        a.value = reset;
        a.format = v -> String.valueOf((int) v);
        return a;
    }

    private static Amount create(String name) {
        Amount a = new Amount();
        a.VsA(); // dXM init
        a.I_(); // widget init
        a.name = name;
        return a;
    }

    Amount whole() {
        whole = true;
        format = v -> String.valueOf((long) Math.rint(v));
        return this;
    }

    Amount format(DoubleFunction<String> f) {
        format = f;
        return this;
    }

    Amount onChange(DoubleConsumer c) {
        onChange = c;
        return this;
    }

    /** After a drag or a reset ends (to commit what was previewed while dragging). */
    Amount onRelease(Runnable r) {
        onRelease = r;
        return this;
    }

    Amount width(long units) {
        widthUnits = units;
        return this;
    }

    double value() {
        return value;
    }

    /** Shows {@code v} (snapped to what is offered) without telling anyone. */
    void set(double v) {
        value = fit(v);
        repaint();
    }

    private double fit(double v) {
        if (!Double.isFinite(v)) return reset;
        if (offered != null) {
            double best = offered[0];
            for (double o : offered) if (Math.abs(o - v) < Math.abs(best - v)) best = o;
            return best;
        }
        double c = Math.max(min, Math.min(max, v));
        return whole ? Math.rint(c) : c;
    }

    /** 0..1: where the value sits along the bar. */
    private double position() {
        if (offered != null) {
            int i = 0;
            while (i < offered.length - 1 && offered[i] != value) i++;
            return offered.length <= 1 ? 1 : i / (double) (offered.length - 1);
        }
        return max > min ? (value - min) / (max - min) : 0;
    }

    private double at(double position) {
        double p = Math.max(0, Math.min(1, position));
        if (offered != null) return offered[(int) Math.round(p * (offered.length - 1))];
        return fit(min + p * (max - min));
    }

    private void change(double v) {
        double f = fit(v);
        if (f == value) return;
        value = f;
        repaint();
        try {
            onChange.accept(f);
        } catch (Throwable t) {
            WavetableEditorMod.log("changing " + name + " failed", t);
        }
    }

    private void released() {
        try {
            onRelease.run();
        } catch (Throwable t) {
            WavetableEditorMod.log("releasing " + name + " failed", t);
        }
    }

    void repaint() {
        try {
            OCx(); // repaint
        } catch (Throwable ignored) {
            // not showing
        }
    }

    // ----- layout and painting -----

    @Override
    public uXa iI_() {
        return BBg(widthUnits, 18L);
    }

    @Override
    public uXa mM_() {
        return BBg(widthUnits, 18L);
    }

    @Override
    public uXa nk_() {
        return BBg(widthUnits, 18L);
    }

    @Override
    public boolean iP_() {
        return true; // paints itself
    }

    @Override
    public boolean g_(double x, double y) {
        return true;
    }

    @Override
    public void beI(ijY g) {
        try {
            double w = rtK();
            double h = cBV();
            if (w <= 2 || h <= 2) return;
            WaveCanvas.rect(g, 0, 0, w, h, EDGE);
            WaveCanvas.rect(g, 1, 1, w - 2, h - 2, FILL_BG);
            WaveCanvas.rect(g, 1, 1, Math.floor((w - 2) * position()), h - 2, FILL);
            iiG font = Ink.font(this);
            double base = Math.floor((h + Ink.ascent(font)) / 2) - 1;
            double pad = wGt(5L);
            Ink.text(g, font, pad, base, name, NAME);
            String v = format.apply(value);
            Ink.text(g, font, w - pad - Ink.width(font, v), base, v, TEXT);
        } catch (Throwable t) {
            WavetableEditorMod.log("painting " + name + " failed", t);
        }
    }

    // ----- the mouse -----

    @Override
    public dtt beI(eqw button, double x, double y, eqv mods, int clickCount) {
        if (button != eqw.beI) return super.beI(button, x, y, mods, clickCount);
        return new Drag();
    }

    @Override
    public dtt Gef(eqw button, double x, double y, eqv mods, int clickCount) {
        if (button != eqw.beI) return super.Gef(button, x, y, mods, clickCount);
        return new Drag();
    }

    /**
     * One press: a double-click resets; a drag moves the value from where it was. Bitwig asks for the gesture while
     * the pointer hovers, before any click, so the click count it passes then is stale: double-clicks are timed here.
     */
    private final class Drag extends dtt {
        private double lastX;
        private double lastY;
        private double pos;
        private boolean active;


        @Override
        public boolean jD_() {
            return true; // keep sending drags
        }

        @Override
        public void beI(dLf press) {
            super.beI(press);
            EditorSession.run("pressing " + name, () -> {
                long now = System.nanoTime();
                boolean twice = lastPress != 0 && now - lastPress < DOUBLE_NS;
                lastPress = twice ? 0 : now;
                if (twice) {
                    change(reset);
                    released();
                    return;
                }
                active = true;
                lastX = press.wLf();
                lastY = press.dvk();
                pos = position();
            });
        }

        @Override
        public void beI(dLk drag) {
            super.beI(drag);
            if (!active) return;
            EditorSession.run("dragging " + name, () -> {
                double dx = drag.wLf() - lastX;
                double dy = drag.dvk() - lastY;
                lastX = drag.wLf();
                lastY = drag.dvk();
                eqv mods = drag.ymo();
                boolean fine = mods != null && (mods.ymo() & SHIFT) != 0;
                double units = (dx - dy) / Math.max(1e-6, wGt(1L)); // layout units moved
                double perUnit = !fine ? 1.0 / SPAN
                        : offered != null ? 1.0 / Math.max(1, offered.length - 1) / FINE_STEP
                        : 0.1 / SPAN;
                pos = Math.max(0, Math.min(1, pos + units * perUnit));
                change(at(pos));
            });
        }

        @Override
        public void beI(dLg release) {
            super.beI(release);
            if (!active) return;
            active = false;
            released();
        }

        @Override
        public void jW_() {
            super.jW_();
            if (!active) return;
            active = false;
            released();
        }
    }
}
