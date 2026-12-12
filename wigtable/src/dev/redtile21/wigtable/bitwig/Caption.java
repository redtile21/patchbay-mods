package dev.redtile21.wigtable.bitwig;

// Bitwig names are macOS 6.1.10 (compile jar); retarget-mod.py translates them to Windows 6.1.4 for release.
import bitwig.obf.iK; // an RGB colour
import bitwig.obf.dXX; // a container that paints itself
import com.bitwig.base.geom.Gvk; // a widget size
import com.bitwig.graphics.mew; // Bitwig's 2D graphics

/** A card's heading: short upper-case text in a muted grey, painted (Bitwig's labels have one colour). */
final class Caption extends dXX {

    static final iK MUTED = new iK(0.56f, 0.56f, 0.58f);

    private volatile String text;

    static Caption create(String text) {
        Caption c = new Caption();
        c.Caa();
        c.H_();
        c.text = text;
        return c;
    }

    void set(String s) {
        if (s.equals(text)) return;
        text = s;
        try {
            Gcw(); // repaint
        } catch (Throwable ignored) {
            // not showing
        }
    }

    @Override
    public Gvk iH_() {
        return FUU(Math.max(60L, 7L * text.length() + 8L), 16L);
    }

    @Override
    public Gvk mL_() {
        return iH_();
    }

    @Override
    public Gvk nj_() {
        return new Gvk(Integer.MAX_VALUE, Cwy(16L));
    }

    @Override
    public boolean iO_() {
        return true;
    }

    @Override
    public void sxw(mew g) {
        try {
            var font = Ink.font(this);
            double base = Math.max(Ink.ascent(font), (COd() + Ink.ascent(font)) / 2 - 1);
            Ink.text(g, font, 0, base, text, MUTED);
        } catch (Throwable t) {
            WigTableMod.log("painting a caption failed", t);
        }
    }
}
