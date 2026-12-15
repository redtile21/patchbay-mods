package dev.redtile21.wigtable.bitwig;

// Bitwig names are macOS 6.1.10 (compile jar); retarget-mod.py translates them to Windows 6.1.4 for release.
// Windows 6.1.4 names (as Framework: Panels' sources use them) in brackets.
import bitwig.obf.aCO; // a window's project view [aBW]: its view settings sxy() [RDJ()]
import bitwig.obf.akU; // a part of a window's layout [akw]: its parent part aLZ() [uva()]
import bitwig.obf.aly; // a splitter between two parts [akZ]: upper/left byo() [E3()], lower/right Nr() [wGc()],
                       // left/right KvU() [lYc()], which side keeps its size BEU() [LaE()],
                       // its saved position in a view's settings sxw(settings) [cfM(gJi)]
import bitwig.obf.dXp; // which side of a splitter keeps its size [dVx]
import bitwig.obf.umn; // a saved number (a divider position) [mcu]
import bml.panels.Views;

import java.util.List;

/**
 * Opens the WigTable panel at a usable height: when it becomes shown and the part of the window holding it (Bitwig's
 * lower panel, or its place in a view stack) is shorter than {@link #MIN_UNITS}, the divider above it moves up so it is
 * that tall. It only ever grows the panel, and only when it opens: a height the user drags it to while it is shown
 * stays, and a taller panel is left alone.
 *
 * <p>How a splitter's saved position reads, from Bitwig's splitter widget (6.1.10 {@code dXr}, the part sizes from the
 * mode {@code KvU}): with a size mode (SETS_FIRST_SIZE {@code dXp.sxw}, SETS_SECOND_SIZE {@code dXp.PDZ}) it is that
 * side's size in layout units (Bitwig scales it to pixels); with a proportion mode (FIRST {@code dXp.oUy}, SECOND
 * {@code dXp.upb}) it is that side's share, 0..1. Framework: Panels reads them the same way
 * ({@code Stack.equalise}, {@code ColumnSplit.mode}).
 */
final class PanelHeight {

    /** The height the panel opens to at least, in layout units: its fixed rows (~300) and a frame view to draw in. */
    static final double MIN_UNITS = 600;
    /**
     * With a proportional divider (Bitwig's lower panel in Single Large Monitor, 6.1.10: SECOND_PROPORTION, 0.333 by
     * default): the share of the split the panel opens to at least. 0.75 is what the user dragged it to on a laptop.
     */
    static final double MIN_SHARE = 0.75;

    private PanelHeight() {
    }

    /** Grows the panel in this window's view ({@code window}: an {@code aCO}) to the minimum, if it is shorter. */
    static void ensure(Object window) {
        try {
            if (!(window instanceof aCO view)) return;
            List<Object> nodes = Views.nodes(view, WigTableMod.ID, WavetablePanels.VIEW_ID);
            if (nodes == null) return;
            for (Object n : nodes) {
                if (n instanceof akU part) grow(view, part);
            }
        } catch (Throwable t) {
            WigTableMod.log("setting the panel's height failed", t);
        }
    }

    /** The nearest top/bottom splitter above {@code part}: the panel's side of it gets the minimum height. */
    private static void grow(aCO view, akU part) {
        akU child = part;
        for (int depth = 0; depth < 12; depth++) {
            akU parent = child.aLZ();
            if (parent == null) return;
            if (parent instanceof aly split && !split.KvU()) {
                boolean upper = split.byo() == child; // the panel is the upper part (else the lower)
                umn position = split.sxw(view.sxy());
                dXp mode = split.BEU();
                if (position == null || mode == null) return;
                double v = position.getDoubleValue();
                String was = String.format(java.util.Locale.ROOT, "%.3f", v);
                if (mode == (upper ? dXp.sxw : dXp.PDZ)) { // our side keeps its size: v is its height in units
                    if (v < MIN_UNITS) position.setDoubleValue(MIN_UNITS);
                } else if (mode == (upper ? dXp.oUy : dXp.upb)) { // our side keeps its share
                    if (v < MIN_SHARE) position.setDoubleValue(MIN_SHARE);
                } else if (mode == (upper ? dXp.upb : dXp.oUy)) { // the other side's share
                    if (1 - v < MIN_SHARE) position.setDoubleValue(1 - MIN_SHARE);
                } else {
                    // the other side keeps its size: our height is the window's rest, unknown here
                    WigTableMod.log("panel height: the divider sets the other side's size (" + was + "), left as is");
                    return;
                }
                if (!was.equals(String.format(java.util.Locale.ROOT, "%.3f", position.getDoubleValue()))) {
                    WigTableMod.log("panel height: " + (upper ? "upper" : "lower") + " part, mode " + mode + ", position "
                            + was + " -> " + position.getDoubleValue());
                }
                return;
            }
            child = parent;
        }
    }
}
