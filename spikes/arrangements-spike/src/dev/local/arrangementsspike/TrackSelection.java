package dev.local.arrangementsspike;

import bitwig.obf.YCD;
import bitwig.obf.aDs; // a project window
import bitwig.obf.dwF; // a widget
import bitwig.obf.dwe; // a window
import com.bitwig.flt.document.core.master.GJy;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Finds the tracks inside whatever Bitwig hands over as "the selection". The selection object's class is
 * Bitwig's own, so this looks for tracks without naming it, and logs what it saw to make a miss easy to diagnose.
 */
final class TrackSelection {
    private TrackSelection() {}

    /**
     * The tracks an action was run on. The track menu's own selection object doesn't hold them in 6.1.7, so this
     * falls back to the project window's selection, as Default Tracks does.
     */
    static List<Object> forAction(Object menuSelection, Object widget) {
        List<Object> found = tracksIn(menuSelection);
        if (found.isEmpty()) found = tracksIn(windowSelection(findWindow(widget)));
        return found;
    }

    /** The project window: the widget itself, the window owning a clicked widget, or the active window. */
    private static dwe findWindow(Object widget) {
        if (widget instanceof aDs window) return window;
        try {
            if (widget instanceof dwF clicked && clicked.jg_() instanceof aDs owner) return owner;
        } catch (Throwable t) {
            Spike.MOD.log("no owning window: " + t);
        }
        try {
            for (Field f : dwe.class.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) && dwe.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    if (f.get(null) instanceof aDs window) return window;
                }
            }
        } catch (Throwable t) {
            Spike.MOD.log("no active window: " + t);
        }
        return null;
    }

    /** What Bitwig's debug tooling calls the window's selection. */
    private static Object windowSelection(dwe window) {
        if (window == null) return null;
        for (Class<?> c = window.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Method m = c.getDeclaredMethod("scr");
                m.setAccessible(true);
                return m.invoke(window);
            } catch (NoSuchMethodException next) {
                // look in the superclass
            } catch (Throwable t) {
                Spike.MOD.log("window selection failed: " + t);
                return null;
            }
        }
        return null;
    }

    static List<Object> tracksIn(Object selection) {
        List<Object> found = new ArrayList<>();
        if (selection == null) return found;
        collect(selection, found, 0);
        Spike.MOD.log("selection " + selection.getClass().getName() + " -> " + found.size() + " track(s)");
        if (found.isEmpty()) describe(selection);
        return found;
    }

    private static void collect(Object o, List<Object> out, int depth) {
        if (o == null || depth > 3) return;
        if (o instanceof YCD || o instanceof GJy || o instanceof com.bitwig.flt.document.core.master.sJU) { // a track, a group, any track-tree node
            if (!out.contains(o)) out.add(o);
            return;
        }
        if (o instanceof Collection<?> items) {
            for (Object item : items) collect(item, out, depth + 1);
            return;
        }
        if (o instanceof Object[] items) {
            for (Object item : items) collect(item, out, depth + 1);
            return;
        }
        if (depth > 1 || o instanceof CharSequence || o instanceof Number || o instanceof Boolean || o.getClass().isEnum()) return;
        for (Class<?> c = o.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || !holdsTracks(f.getType())) continue;
                try {
                    f.setAccessible(true);
                    collect(f.get(o), out, depth + 1);
                } catch (Throwable ignored) {
                    // not readable: try the next member
                }
            }
            for (Method m : c.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers()) || m.getParameterCount() != 0 || !holdsTracks(m.getReturnType())) continue;
                try {
                    m.setAccessible(true);
                    collect(m.invoke(o), out, depth + 1);
                } catch (Throwable ignored) {
                    // not callable: try the next member
                }
            }
        }
    }

    /** Logs the shape of a selection object we could not read, so the next version can. */
    private static void describe(Object o) {
        StringBuilder sb = new StringBuilder("selection shape:");
        for (Class<?> c = o.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            sb.append("\n  ").append(c.getName());
            for (Field f : c.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers())) sb.append("\n    field ").append(f.getType().getName()).append(' ').append(f.getName());
            }
            for (Method m : c.getDeclaredMethods()) {
                if (!Modifier.isStatic(m.getModifiers()) && m.getParameterCount() == 0 && !m.getReturnType().isPrimitive()) {
                    sb.append("\n    method ").append(m.getReturnType().getName()).append(' ').append(m.getName()).append("()");
                }
            }
        }
        Spike.MOD.log(sb.toString());
    }

    private static boolean holdsTracks(Class<?> type) {
        return YCD.class.isAssignableFrom(type) || GJy.class.isAssignableFrom(type)
                || com.bitwig.flt.document.core.master.sJU.class.isAssignableFrom(type) || Collection.class.isAssignableFrom(type)
                || (type.isArray() && !type.getComponentType().isPrimitive());
    }
}
