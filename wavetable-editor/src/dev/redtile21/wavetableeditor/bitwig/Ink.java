package dev.redtile21.wavetableeditor.bitwig;

// Bitwig names are Windows 6.1.7 (compile jar); retarget.py translates them to Windows 6.1.4 for release.
import bitwig.obf.SZB; // an RGB colour
import bitwig.obf.dwF; // a widget
import com.bitwig.graphics.iiG; // a font
import com.bitwig.graphics.ijY; // Bitwig's 2D graphics

/**
 * Text in our own painted widgets, in the widget's own font (as its labels use, so it follows Panel Scale).
 * Every call fails soft: no text rather than a broken paint.
 */
final class Ink {

    private Ink() {
    }

    /** The widget's font (its window's font for the widget's font spec), or null when not in a window yet. */
    static iiG font(dwF widget) {
        try {
            return widget.kJ_().beI(widget.fxI(), widget);
        } catch (Throwable t) {
            return null;
        }
    }

    /** The font's ascent (baseline below the top), or 0. */
    static double ascent(iiG font) {
        try {
            return font == null ? 0 : font.beI().beI();
        } catch (Throwable t) {
            return 0;
        }
    }

    /** How wide {@code s} is in {@code font}, or 0. */
    static double width(iiG font, String s) {
        try {
            return font == null ? 0 : font.beI(s).BBg();
        } catch (Throwable t) {
            return 0;
        }
    }

    /** Draws {@code s} with its baseline at {@code baseline}; returns where it ends. */
    static double text(ijY g, iiG font, double x, double baseline, String s, SZB colour) {
        if (font == null || s == null || s.isEmpty()) return x;
        try {
            g.beI(font);
            g.beI(x, baseline, s, colour);
            return x + width(font, s);
        } catch (Throwable t) {
            return x;
        }
    }
}
