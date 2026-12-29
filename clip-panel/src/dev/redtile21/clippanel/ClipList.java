package dev.redtile21.clippanel;

import java.util.Locale;

/** What the list shows and how the arrow keys move in it. No Bitwig classes, so {@code run-tests.sh} covers it. */
final class ClipList {
    private ClipList() {
    }

    /** {@code query}: trimmed and lower case; it may be anywhere in the clip's or the track's name. */
    static boolean matches(ClipEntry entry, ClipKind kind, String query) {
        if (kind != ClipKind.ALL && entry.kind() != kind) return false;
        return query.isEmpty() || entry.name().toLowerCase(Locale.ROOT).contains(query)
                || entry.trackName().toLowerCase(Locale.ROOT).contains(query);
    }

    /**
     * The row {@code by} (-1 or 1) visible rows from {@code selected}. With nothing visible selected, the first
     * visible row; at either end, the same row; -1 when no row is visible.
     */
    static int step(boolean[] visible, int selected, int by) {
        if (selected < 0 || selected >= visible.length || !visible[selected]) {
            for (int i = 0; i < visible.length; i++) if (visible[i]) return i;
            return -1;
        }
        for (int i = selected + by; i >= 0 && i < visible.length; i += by) if (visible[i]) return i;
        return selected;
    }
}
