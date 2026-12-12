package dev.redtile21.wigtable.bitwig;

// Bitwig names are macOS 6.1.10 (compile jar); retarget-mod.py translates them to Windows 6.1.4 for release.
import bitwig.obf.iK; // an RGB colour
import bitwig.obf.dws; // a widget
import com.bitwig.graphics.OMF; // a font
import com.bitwig.graphics.mew; // Bitwig's 2D graphics

/**
 * Text in our own painted widgets, in the widget's own font (as its labels use, so it follows Panel Scale).
 * Every call fails soft: no text rather than a broken paint.
 */
final class Ink {

    private Ink() {
    }

    /** The widget's font (its window's font for the widget's font spec), or null when not in a window yet. */
    static OMF font(dws widget) {
        try {
            return widget.kI_().sxw(widget.LCC(), widget);
        } catch (Throwable t) {
            return null;
        }
    }

    /** The font's ascent (baseline below the top), or 0. */
    static double ascent(OMF font) {
        try {
            return font == null ? 0 : font.sxw().sxw();
        } catch (Throwable t) {
            return 0;
        }
    }

    /** How wide {@code s} is in {@code font}, or 0. */
    static double width(OMF font, String s) {
        try {
            return font == null ? 0 : font.sxw(s).FUU();
        } catch (Throwable t) {
            return 0;
        }
    }

    /** Draws {@code s} with its baseline at {@code baseline}; returns where it ends. */
    static double text(mew g, OMF font, double x, double baseline, String s, iK colour) {
        if (font == null || s == null || s.isEmpty()) return x;
        try {
            g.sxw(font);
            g.sxw(x, baseline, s, colour);
            return x + width(font, s);
        } catch (Throwable t) {
            return x;
        }
    }
}
