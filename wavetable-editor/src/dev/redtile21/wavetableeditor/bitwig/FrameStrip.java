package dev.redtile21.wavetableeditor.bitwig;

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
import dev.redtile21.wavetableeditor.core.EditorModel;
import dev.redtile21.wavetableeditor.core.Wavetable;

/**
 * Every frame of the table side by side, the selected one lit and key frames marked with a bar along the top. Click
 * or drag across it to choose a frame.
 */
final class FrameStrip extends dXM {

    static final long HEIGHT = 56L;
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
            for (int i = 0; i < n; i++) {
                double x0 = Math.floor(i * cw);
                double x1 = Math.floor((i + 1) * cw);
                boolean sel = i == model.selected();
                boolean inRange = model.hasRange() && i >= model.rangeStart() && i <= model.rangeEnd();
                WaveCanvas.rect(g, x0, 0, Math.max(1, x1 - x0 - gap), h, sel ? SELECTED : inRange ? IN_RANGE : CELL);
                if (x1 - x0 - gap >= 3) {
                    WaveCanvas.drawWave(g, t.frame(i), x0 + 1, inset, x1 - x0 - gap - 2, h - 2 * inset,
                            sel ? WaveCanvas.WAVE : THUMB, line, range);
                }
                if (model.isKeyframe(i)) WaveCanvas.rect(g, x0, 0, Math.max(1, x1 - x0 - gap), wGt(3L), KEY);
            }
        } catch (Throwable t) {
            WavetableEditorMod.log("painting the frame strip failed", t);
        }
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
