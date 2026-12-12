package dev.redtile21.wigtable.bitwig;

// Bitwig names are Windows 6.1.7 (compile jar); retarget.py translates them to Windows 6.1.4 for release.
import bitwig.obf.SZB; // an RGB colour
import bitwig.obf.dLf; // a mouse press
import bitwig.obf.dLk; // a mouse drag
import bitwig.obf.dXM; // a container that paints itself
import bitwig.obf.dtt; // a mouse gesture controller
import bitwig.obf.dLg; // a mouse release
import bitwig.obf.eqr; // a key-down event
import bitwig.obf.eqv; // modifier keys
import bitwig.obf.eqw; // a mouse button
import com.bitwig.base.geom.uXa; // a widget size
import com.bitwig.graphics.ijY; // Bitwig's 2D graphics
import dev.redtile21.wigtable.core.EditorModel;
import dev.redtile21.wigtable.core.Wavetable;

/**
 * Every frame of the table side by side, the selected one lit and key frames marked with a bar along the top. Click
 * or drag across it to choose a frame.
 */
final class FrameStrip extends dXM {

    static final long HEIGHT = 64L;
    private static final SZB CELL = new SZB(0.12f, 0.12f, 0.13f);
    private static final SZB SELECTED = new SZB(0.26f, 0.24f, 0.20f);
    private static final SZB IN_RANGE = new SZB(0.19f, 0.18f, 0.16f);
    private static final int SHIFT = 1;
    private static final SZB THUMB = new SZB(0.70f, 0.70f, 0.74f);
    private static final SZB KEY = WaveCanvas.BAR;

    private EditorModel model;

    static FrameStrip create(EditorModel model) {
        FrameStrip s = new FrameStrip();
        s.VsA();
        s.I_();
        s.model = model;
        return s;
    }

    @Override
    public uXa iI_() {
        return BBg(640L, HEIGHT);
    }

    @Override
    public uXa mM_() {
        return BBg(160L, HEIGHT);
    }

    @Override
    public uXa nk_() {
        return new uXa(Integer.MAX_VALUE, wGt(HEIGHT));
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

    @Override
    public void beI(ijY g) {
        try {
            double w = rtK();
            double h = cBV();
            if (w <= 2 || h <= 2 || model == null) return;
            WaveCanvas.rect(g, 0, 0, w, h, WaveCanvas.BG);
            Wavetable t = model.table();
            int n = t.frameCount();
            double range = WaveCanvas.viewRange(model.peak());
            double cw = w / n;
            double gap = cw >= 6 ? 1 : 0;
            double inset = wGt(4L);
            double line = Math.max(1.0, wGt(1L));
            var font = Ink.font(this);
            double ascent = Ink.ascent(font);
            for (int i = 0; i < n; i++) {
                double x0 = Math.floor(i * cw);
                double x1 = Math.floor((i + 1) * cw);
                boolean sel = i == model.selected();
                boolean inRange = model.hasRange() && i >= model.rangeStart() && i <= model.rangeEnd();
                double cellW = Math.max(1, x1 - x0 - gap);
                WaveCanvas.rect(g, x0, 0, cellW, h, sel ? SELECTED : inRange ? IN_RANGE : CELL);
                boolean labels = font != null && cellW >= Ink.width(font, "888") + 2 * inset;
                double top = labels ? ascent + inset + 2 : inset;
                if (cellW >= 3) {
                    WaveCanvas.drawWave(g, t.frame(i), x0 + 1, top, cellW - 2, h - top - inset,
                            sel ? WaveCanvas.WAVE : inRange ? IN_RANGE_WAVE : THUMB, line, range);
                }
                if (labels) Ink.text(g, font, x0 + inset, inset + ascent, String.valueOf(i + 1), sel ? NUMBER_SEL : NUMBER);
                if (model.isKeyframe(i)) {
                    double d = Math.max(3, wGt(4L));
                    double kx = x0 + cellW - inset - d;
                    if (labels && cellW >= Ink.width(font, "88 KEY") + 4 * inset + 2 * d) {
                        double kw = Ink.width(font, "KEY");
                        kx = x0 + cellW - inset - kw - 2 * d - 2;
                        Ink.text(g, font, kx + 2 * d + 2, inset + ascent, "KEY", KEY);
                    }
                    diamond(g, kx + d, inset + (labels ? ascent / 2 + 1 : d), d, KEY);
                }
                if (sel) outline(g, x0, 0, cellW, h, Math.max(1.0, wGt(2L)), WaveCanvas.WAVE);
            }
        } catch (Throwable t) {
            WigTableMod.log("painting the frame strip failed", t);
        }
    }

    private static final SZB NUMBER = new SZB(0.55f, 0.55f, 0.58f);
    private static final SZB NUMBER_SEL = new SZB(0.95f, 0.95f, 0.95f);
    private static final SZB IN_RANGE_WAVE = new SZB(0.95f, 0.80f, 0.55f);

    /** A filled diamond of half-size {@code r} centred on (x, y). */
    static void diamond(ijY g, double x, double y, double r, SZB colour) {
        g.ZRB();
        try {
            g.gNZ();
            g.Gef(x, y - r);
            g.beI(x + r, y);
            g.beI(x, y + r);
            g.beI(x - r, y);
            g.beI(x, y - r);
            g.sCA(colour);
            g.scr(); // fill
        } finally {
            g.jTs();
        }
    }

    /** A rectangle's outline, {@code t} thick, inside its bounds. */
    static void outline(ijY g, double x, double y, double w, double h, double t, SZB colour) {
        WaveCanvas.rect(g, x, y, w, t, colour);
        WaveCanvas.rect(g, x, y + h - t, w, t, colour);
        WaveCanvas.rect(g, x, y, t, h, colour);
        WaveCanvas.rect(g, x + w - t, y, t, h, colour);
    }

    private void selectAt(double px, boolean extend) {
        int n = model.table().frameCount();
        int f = (int) Math.floor(px / Math.max(1, rtK()) * n);
        if (extend) model.selectRange(f);
        else model.select(f);
    }

    @Override
    public dtt beI(eqw button, double x, double y, eqv mods, int clickCount) {
        if (button != eqw.beI || model == null) return super.beI(button, x, y, mods, clickCount);
        return chooser(x);
    }

    @Override
    public dtt Gef(eqw button, double x, double y, eqv mods, int clickCount) {
        if (button != eqw.beI || model == null) return super.Gef(button, x, y, mods, clickCount);
        return chooser(x);
    }

    /** Keys while the strip has keyboard focus (Left/Right step through frames): see {@link EditorKeys}. */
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

    private dtt chooser(double x) {
        return new dtt() {
            private double startEvX;
            private boolean extend;

            @Override
            public boolean jD_() {
                return true; // keep sending drag events
            }

            @Override
            public void beI(dLf press) {
                super.beI(press);
                startEvX = press.wLf();
                eqv mods = press.ymo();
                extend = mods != null && (mods.ymo() & SHIFT) != 0;
                EditorSession.run("choosing a frame", () -> selectAt(x, extend));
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
                // A drag scrubs through the frames; with Shift held at the press, it sweeps out a range.
                EditorSession.run("choosing frames", () -> selectAt(x + drag.wLf() - startEvX, extend));
            }
        };
    }
}
