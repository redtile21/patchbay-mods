package dev.redtile21.wigtable.bitwig;

// Bitwig names are macOS 6.1.10 (compile jar); retarget-mod.py translates them to Windows 6.1.4 for release.
import bitwig.obf.iK; // an RGB colour
import bitwig.obf.dKW; // a mouse press
import bitwig.obf.dKX; // a mouse release
import bitwig.obf.dXX; // a container that paints itself
import bitwig.obf.dtg; // a mouse gesture controller
import bitwig.obf.eqJ; // modifier keys
import bitwig.obf.eqK; // a mouse button
import com.bitwig.base.geom.Gvk; // a widget size
import com.bitwig.graphics.mew; // Bitwig's 2D graphics
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * The panel's main action, painted: an orange block with "APPLY TO DEVICE" and, under it, where it goes. Dimmed when
 * there is no device to apply to (a click then says why, through the action). Runs on release, as a button does.
 */
final class ApplyButton extends dXX {

    private static final iK ORANGE = new iK(0.98f, 0.55f, 0.10f);
    private static final iK PRESSED = new iK(0.85f, 0.45f, 0.06f);
    private static final iK DIM = new iK(0.30f, 0.27f, 0.22f);
    private static final iK INK = new iK(0.10f, 0.08f, 0.06f);
    private static final iK INK_DIM = new iK(0.62f, 0.58f, 0.52f);

    private Runnable action;
    private Supplier<String> where;
    private BooleanSupplier ready;
    private boolean down;

    static ApplyButton create(Runnable action, Supplier<String> where, BooleanSupplier ready) {
        ApplyButton b = new ApplyButton();
        b.Caa();
        b.H_();
        b.action = action;
        b.where = where;
        b.ready = ready;
        return b;
    }

    void repaint() {
        try {
            Gcw();
        } catch (Throwable ignored) {
            // not showing
        }
    }

    @Override
    public Gvk iH_() {
        return FUU(190L, 40L);
    }

    @Override
    public Gvk mL_() {
        return FUU(150L, 36L);
    }

    @Override
    public Gvk nj_() {
        return new Gvk(Cwy(180L), Cwy(48L)); // its text is cut to fit (fit)
    }

    @Override
    public boolean iO_() {
        return true;
    }

    @Override
    public boolean h_(double x, double y) {
        return true;
    }

    @Override
    public void sxw(mew g) {
        try {
            double w = vN();
            double h = COd();
            boolean on = ready.getAsBoolean();
            WaveCanvas.rect(g, 0, 0, w, h, !on ? DIM : down ? PRESSED : ORANGE);
            var font = Ink.font(this);
            double asc = Ink.ascent(font);
            String sub = where.get();
            double pad = Cwy(10L);
            iK ink = on ? INK : INK_DIM;
            if (sub == null || sub.isEmpty()) {
                Ink.text(g, font, pad, (h + asc) / 2 - 1, "APPLY TO DEVICE", ink);
            } else {
                Ink.text(g, font, pad, h / 2 - 2, "APPLY TO DEVICE", ink);
                Ink.text(g, font, pad, h / 2 + asc, fit(font, sub, w - 2 * pad), ink);
            }
        } catch (Throwable t) {
            WigTableMod.log("painting the Apply button failed", t);
        }
    }

    /** {@code s}, cut with "…" so it fits in {@code width}. */
    private static String fit(com.bitwig.graphics.OMF font, String s, double width) {
        if (Ink.width(font, s) <= width) return s;
        for (int n = s.length() - 1; n > 1; n--) {
            String t = s.substring(0, n) + "…";
            if (Ink.width(font, t) <= width) return t;
        }
        return s;
    }

    @Override
    public dtg sxw(eqK button, double x, double y, eqJ mods, int clickCount) {
        if (button != eqK.sxw) return super.sxw(button, x, y, mods, clickCount);
        return press();
    }

    @Override
    public dtg PDZ(eqK button, double x, double y, eqJ mods, int clickCount) {
        if (button != eqK.sxw) return super.PDZ(button, x, y, mods, clickCount);
        return press();
    }

    private dtg press() {
        return new dtg() {
            @Override
            public boolean jC_() {
                return true; // a gesture: the release comes to us
            }

            @Override
            public void sxw(dKW press) {
                super.sxw(press);
                down = true;
                repaint();
            }

            @Override
            public void sxw(dKX release) {
                super.sxw(release);
                down = false;
                repaint();
                EditorSession.run("Apply to Device", action);
            }
        };
    }
}
