package dev.redtile21.wigtable.bitwig;

// Bitwig names are Windows 6.1.7 (compile jar); retarget.py translates them to Windows 6.1.4 for release.
import bitwig.obf.SZB; // an RGB colour
import bitwig.obf.dLf; // a mouse press
import bitwig.obf.dLg; // a mouse release
import bitwig.obf.dXM; // a container that paints itself
import bitwig.obf.dtt; // a mouse gesture controller
import bitwig.obf.eqv; // modifier keys
import bitwig.obf.eqw; // a mouse button
import com.bitwig.base.geom.uXa; // a widget size
import com.bitwig.graphics.ijY; // Bitwig's 2D graphics
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * The panel's main action, painted: an orange block with "APPLY TO DEVICE" and, under it, where it goes. Dimmed when
 * there is no device to apply to (a click then says why, through the action). Runs on release, as a button does.
 */
final class ApplyButton extends dXM {

    private static final SZB ORANGE = new SZB(0.98f, 0.55f, 0.10f);
    private static final SZB PRESSED = new SZB(0.85f, 0.45f, 0.06f);
    private static final SZB DIM = new SZB(0.30f, 0.27f, 0.22f);
    private static final SZB INK = new SZB(0.10f, 0.08f, 0.06f);
    private static final SZB INK_DIM = new SZB(0.62f, 0.58f, 0.52f);

    private Runnable action;
    private Supplier<String> where;
    private BooleanSupplier ready;
    private boolean down;

    static ApplyButton create(Runnable action, Supplier<String> where, BooleanSupplier ready) {
        ApplyButton b = new ApplyButton();
        b.VsA();
        b.I_();
        b.action = action;
        b.where = where;
        b.ready = ready;
        return b;
    }

    void repaint() {
        try {
            OCx();
        } catch (Throwable ignored) {
            // not showing
        }
    }

    @Override
    public uXa iI_() {
        return BBg(190L, 40L);
    }

    @Override
    public uXa mM_() {
        return BBg(150L, 36L);
    }

    @Override
    public uXa nk_() {
        return new uXa(wGt(260L), wGt(48L));
    }

    @Override
    public boolean iP_() {
        return true;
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
            boolean on = ready.getAsBoolean();
            WaveCanvas.rect(g, 0, 0, w, h, !on ? DIM : down ? PRESSED : ORANGE);
            var font = Ink.font(this);
            double asc = Ink.ascent(font);
            String sub = where.get();
            double pad = wGt(10L);
            SZB ink = on ? INK : INK_DIM;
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
    private static String fit(com.bitwig.graphics.iiG font, String s, double width) {
        if (Ink.width(font, s) <= width) return s;
        for (int n = s.length() - 1; n > 1; n--) {
            String t = s.substring(0, n) + "…";
            if (Ink.width(font, t) <= width) return t;
        }
        return s;
    }

    @Override
    public dtt beI(eqw button, double x, double y, eqv mods, int clickCount) {
        if (button != eqw.beI) return super.beI(button, x, y, mods, clickCount);
        return press();
    }

    @Override
    public dtt Gef(eqw button, double x, double y, eqv mods, int clickCount) {
        if (button != eqw.beI) return super.Gef(button, x, y, mods, clickCount);
        return press();
    }

    private dtt press() {
        return new dtt() {
            @Override
            public boolean jD_() {
                return true; // a gesture: the release comes to us
            }

            @Override
            public void beI(dLf press) {
                super.beI(press);
                down = true;
                repaint();
            }

            @Override
            public void beI(dLg release) {
                super.beI(release);
                down = false;
                repaint();
                EditorSession.run("Apply to Device", action);
            }
        };
    }
}
