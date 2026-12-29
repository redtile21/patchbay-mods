// Copied from shared/java/WindowSelection.java by tools/shared-code.py: edit that, then run it with --write.
package dev.local.defaulttracks;

import bitwig.obf.aDi; // a project window
import bitwig.obf.dws; // a widget
import bitwig.obf.dvT; // a window

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/** Which project window an action was run in, and what is selected there. */
final class WindowSelection {
    private WindowSelection() {}

    /** The project window: the widget itself, the window owning a clicked widget, or the active window. */
    static dvT window(Object widget) {
        if (widget instanceof aDi window) return window;
        try {
            if (widget instanceof dws clicked && clicked.jg_() instanceof aDi owner) return owner;
        } catch (Throwable t) {
            DefaultTracks.MOD.log("no owning window: " + t);
        }
        try {
            for (Field f : dvT.class.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) && dvT.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    if (f.get(null) instanceof aDi window) return window;
                }
            }
        } catch (Throwable t) {
            DefaultTracks.MOD.log("no active window: " + t);
        }
        return null;
    }

    /** What Bitwig's debug tooling calls the window's selection. */
    static Object of(dvT window) {
        if (window == null) return null;
        try {
            // a direct call, not a lookup by name: a name in a string isn't translated for other Bitwig builds
            return window.Nr();
        } catch (Throwable t) {
            DefaultTracks.MOD.log("window selection failed: " + t);
            return null;
        }
    }
}
