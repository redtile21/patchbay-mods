package dev.redtile21.wigtable.bitwig;

// Bitwig names are Windows 6.1.7 (compile jar); retarget.py translates them to Windows 6.1.4 for release.
import bitwig.obf.SZB; // an RGB colour
import bitwig.obf.dXM; // a container that paints itself
import com.bitwig.base.geom.uXa; // a widget size
import com.bitwig.graphics.ijY; // Bitwig's 2D graphics

/** A card's heading: short upper-case text in a muted grey, painted (Bitwig's labels have one colour). */
final class Caption extends dXM {

    static final SZB MUTED = new SZB(0.56f, 0.56f, 0.58f);

    private volatile String text;

    static Caption create(String text) {
        Caption c = new Caption();
        c.VsA();
        c.I_();
        c.text = text;
        return c;
    }

    void set(String s) {
        if (s.equals(text)) return;
        text = s;
        try {
            OCx(); // repaint
        } catch (Throwable ignored) {
            // not showing
        }
    }

    @Override
    public uXa iI_() {
        return BBg(Math.max(60L, 7L * text.length() + 8L), 16L);
    }

    @Override
    public uXa mM_() {
        return iI_();
    }

    @Override
    public uXa nk_() {
        return new uXa(Integer.MAX_VALUE, wGt(16L));
    }

    @Override
    public boolean iP_() {
        return true;
    }

    @Override
    public void beI(ijY g) {
        try {
            var font = Ink.font(this);
            double base = Math.max(Ink.ascent(font), (cBV() + Ink.ascent(font)) / 2 - 1);
            Ink.text(g, font, 0, base, text, MUTED);
        } catch (Throwable t) {
            WigTableMod.log("painting a caption failed", t);
        }
    }
}
