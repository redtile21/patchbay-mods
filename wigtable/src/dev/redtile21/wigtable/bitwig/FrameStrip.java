package dev.redtile21.wigtable.bitwig;

// Bitwig names are macOS 6.1.10 (compile jar); retarget-mod.py translates them to Windows 6.1.4 for release.
import bitwig.obf.iK; // an RGB colour
import bitwig.obf.dKW; // a mouse press
import bitwig.obf.dLb; // a mouse drag
import bitwig.obf.dXX; // a container that paints itself
import bitwig.obf.dtg; // a mouse gesture controller
import bitwig.obf.dKX; // a mouse release
import bitwig.obf.eqG; // a key-down event
import bitwig.obf.eqJ; // modifier keys
import bitwig.obf.eqK; // a mouse button
import com.bitwig.base.geom.Gvk; // a widget size
import com.bitwig.graphics.mew; // Bitwig's 2D graphics
import dev.redtile21.wigtable.core.EditorModel;
import dev.redtile21.wigtable.core.Wavetable;

/**
 * Every frame of the table side by side, the selected one lit and key frames marked with a bar along the top. Click
 * or drag across it to choose a frame.
 */
final class FrameStrip extends dXX {

    static final long HEIGHT = 48L;
    private static final iK CELL = new iK(0.12f, 0.12f, 0.13f);
    private static final iK SELECTED = new iK(0.26f, 0.24f, 0.20f);
    private static final iK IN_RANGE = new iK(0.19f, 0.18f, 0.16f);
    private static final int SHIFT = 1;
    private static final iK THUMB = new iK(0.70f, 0.70f, 0.74f);
    private static final iK KEY = WaveCanvas.BAR;

    private EditorModel model;

    static FrameStrip create(EditorModel model) {
        FrameStrip s = new FrameStrip();
        s.Caa();
        s.H_();
        s.model = model;
        return s;
    }

    @Override
    public Gvk iH_() {
        return FUU(640L, HEIGHT);
    }

    @Override
    public Gvk mL_() {
        return FUU(160L, HEIGHT);
    }

    @Override
    public Gvk nj_() {
        return new Gvk(Integer.MAX_VALUE, Cwy(HEIGHT));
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

    @Override
    public void sxw(mew g) {
        try {
            double w = vN();
            double h = COd();
            if (w <= 2 || h <= 2 || model == null) return;
            WaveCanvas.rect(g, 0, 0, w, h, WaveCanvas.BG);
            Wavetable t = model.table();
            int n = t.frameCount();
            double range = WaveCanvas.viewRange(model.peak());
            double cw = w / n;
            double gap = cw >= 6 ? 1 : 0;
            double inset = Cwy(4L);
            double line = Math.max(1.0, Cwy(1L));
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
                    double d = Math.max(3, Cwy(4L));
                    double kx = x0 + cellW - inset - d;
                    if (labels && cellW >= Ink.width(font, "88 KEY") + 4 * inset + 2 * d) {
                        double kw = Ink.width(font, "KEY");
                        kx = x0 + cellW - inset - kw - 2 * d - 2;
                        Ink.text(g, font, kx + 2 * d + 2, inset + ascent, "KEY", KEY);
                    }
                    diamond(g, kx + d, inset + (labels ? ascent / 2 + 1 : d), d, KEY);
                }
                if (sel) outline(g, x0, 0, cellW, h, Math.max(1.0, Cwy(2L)), WaveCanvas.WAVE);
            }
        } catch (Throwable t) {
            WigTableMod.log("painting the frame strip failed", t);
        }
    }

    private static final iK NUMBER = new iK(0.55f, 0.55f, 0.58f);
    private static final iK NUMBER_SEL = new iK(0.95f, 0.95f, 0.95f);
    private static final iK IN_RANGE_WAVE = new iK(0.95f, 0.80f, 0.55f);

    /** A filled diamond of half-size {@code r} centred on (x, y). */
    static void diamond(mew g, double x, double y, double r, iK colour) {
        g.Dmn();
        try {
            g.Ac();
            g.PDZ(x, y - r);
            g.sxw(x + r, y);
            g.sxw(x, y + r);
            g.sxw(x - r, y);
            g.sxw(x, y - r);
            g.oUy(colour);
            g.Nr(); // fill
        } finally {
            g.Jib();
        }
    }

    /** A rectangle's outline, {@code t} thick, inside its bounds. */
    static void outline(mew g, double x, double y, double w, double h, double t, iK colour) {
        WaveCanvas.rect(g, x, y, w, t, colour);
        WaveCanvas.rect(g, x, y + h - t, w, t, colour);
        WaveCanvas.rect(g, x, y, t, h, colour);
        WaveCanvas.rect(g, x + w - t, y, t, h, colour);
    }

    private void selectAt(double px, boolean extend) {
        int n = model.table().frameCount();
        int f = (int) Math.floor(px / Math.max(1, vN()) * n);
        if (extend) model.selectRange(f);
        else model.select(f);
    }

    @Override
    public dtg sxw(eqK button, double x, double y, eqJ mods, int clickCount) {
        if (button != eqK.sxw || model == null) return super.sxw(button, x, y, mods, clickCount);
        return chooser(x);
    }

    @Override
    public dtg PDZ(eqK button, double x, double y, eqJ mods, int clickCount) {
        if (button != eqK.sxw || model == null) return super.PDZ(button, x, y, mods, clickCount);
        return chooser(x);
    }

    /** Keys while the strip has keyboard focus (Left/Right step through frames): see {@link EditorKeys}. */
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

    private dtg chooser(double x) {
        return new dtg() {
            private double startEvX;
            private boolean extend;

            @Override
            public boolean jC_() {
                return true; // keep sending drag events
            }

            @Override
            public void sxw(dKW press) {
                super.sxw(press);
                startEvX = press.dKC();
                eqJ mods = press.byo();
                extend = mods != null && (mods.byo() & SHIFT) != 0;
                EditorSession.run("choosing a frame", () -> selectAt(x, extend));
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
                // A drag scrubs through the frames; with Shift held at the press, it sweeps out a range.
                EditorSession.run("choosing frames", () -> selectAt(x + drag.dKC() - startEvX, extend));
            }
        };
    }
}
