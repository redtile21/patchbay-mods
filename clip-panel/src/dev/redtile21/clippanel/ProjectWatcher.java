package dev.redtile21.clippanel;

import java.util.concurrent.atomic.AtomicBoolean;

import bitwig.obf.AFx; // editor panel state (cursor clip / lane / layer, selected mode)
import bitwig.obf.ALM; // editor note / audio / automation groups
import bitwig.obf.Muq; // selection (cursor_position, selected_items, time selection)
import bitwig.obf.Qa;  // editor layer lists
import bitwig.obf.SZB; // color
import bitwig.obf.eet; // timeline zoom and scroll (time_per_dip, timeline_scroll_position)
import bitwig.obf.gpe; // vertical zoom and scroll (dips_per_value, scroll_position)
import bitwig.obf.dfB; // boolean attribute
import bitwig.obf.dfC; // byte[] attribute
import bitwig.obf.dfF; // color attribute
import bitwig.obf.dfH; // attribute descriptor base (PfH() = name)
import bitwig.obf.dfJ; // double[] attribute
import bitwig.obf.dfK; // double attribute
import bitwig.obf.dfL; // WG attribute
import bitwig.obf.dfP; // float[] attribute
import bitwig.obf.dfQ; // float attribute
import bitwig.obf.dfR; // short[] attribute
import bitwig.obf.dfS; // int[] attribute
import bitwig.obf.dfT; // int attribute
import bitwig.obf.dfV; // long attribute
import bitwig.obf.dgf; // list
import bitwig.obf.dgm; // attribute flags (tWW() = transient)
import bitwig.obf.dgg; // one-to-one relationship
import bitwig.obf.dgq; // signal
import bitwig.obf.dgr; // String[] attribute
import bitwig.obf.dgs; // String attribute
import bitwig.obf.dgt; // UUID attribute
import com.bitwig.ramona.core.WG;  // Ramona value
import com.bitwig.ramona.core.haN; // Ramona change listener
import com.bitwig.ramona.core.ytz; // Ramona model object

/**
 * Tells the panel when its project changed, so it rescans only then instead of on every timer tick.
 *
 * A Ramona object passes each change notification on to its parent (ytz.K_()), so one listener on the project root
 * (ytz.beI(haN) adds it, ytz.Gef(haN) removes it) hears every change in the project. Changes inside devices are
 * ignored: the scan skips devices too, and knob moves would otherwise rescan the project all the time.
 *
 * Transient attributes are ignored too: dgm.tWW() (flag bit 1) marks an attribute that is never saved (Bitwig's
 * serializer skips it, and its own change listener ignores it for the "project modified" state). Playback writes
 * many of them all the time (transport_phase, gui_value, a clip's current_seed / current_loop_iteration), and so does
 * the selection (cursor, can_copy, ...). None of them changes the clip list.
 *
 * View state is saved, so it isn't transient, but it doesn't change the clip list either: the selection (Muq),
 * editor panels (AFx, ALM, Qa) and zoom / scroll (eet, gpe). Clicking a clip writes dozens of these. A change counts
 * when its own object is one of them; the real clips and tracks they point at are not. Some view state sits on other
 * objects, so it is also recognised by attribute name (cursor_*, selected_*, last_used_*, ...; see isViewStateName).
 *
 * A change doesn't rescan at once: the panel waits until the project has been quiet for QUIET_NANOS, so typing a
 * clip's name (one change per keystroke) rescans once, after the last key. MAX_WAIT_NANOS bounds the wait.
 */
final class ProjectWatcher implements haN {
    private static final long QUIET_NANOS = 1_000_000_000L;
    private static final long MAX_WAIT_NANOS = 15_000_000_000L;

    private static final Class<?>[] VIEW_STATE = {Muq.class, AFx.class, ALM.class, Qa.class, eet.class, gpe.class};

    /** Objects whose changes can't change the clip list: devices and view state. */
    private static final ClassValue<Boolean> IGNORED = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> type) {
            if (Names.of(type).startsWith(ClipScanner.DEVICE_PACKAGE)) return true;
            for (Class<?> base : VIEW_STATE) if (base.isAssignableFrom(type)) return true;
            return false;
        }
    };

    private final AtomicBoolean dirty = new AtomicBoolean(true);
    private volatile long firstChange;
    private volatile long lastChange;
    private ytz watched;
    private String lastSource = "";

    /**
     * Called on the UI thread before a timer scan: true when the project needs scanning (it changed and has been quiet
     * since, or the browser now shows another project). Clears the flag, so changes made during the scan set it again.
     */
    boolean needsScan(Object project) {
        if (watch(project)) return true;
        if (!dirty.get()) return false;
        long now = System.nanoTime();
        if (now - lastChange < QUIET_NANOS && now - firstChange < MAX_WAIT_NANOS) return false;
        return dirty.getAndSet(false);
    }

    /** Follows the browser's project; true when it is a different one than before. */
    boolean watch(Object project) {
        ytz root = project instanceof ytz y ? y : null;
        if (root == watched) return false;
        stop();
        if (root != null) {
            try {
                root.beI(this);
                watched = root;
            } catch (Throwable t) {
                ClipPanelHooks.logError("Watching the project for changes failed", t);
            }
        }
        dirty.set(false);
        return true;
    }

    /** Removes the listener (panel closed or hidden). The next watch() starts over. */
    void stop() {
        ytz old = watched;
        watched = null;
        if (old != null) {
            try {
                old.Gef(this);
            } catch (Throwable t) {
                ClipPanelHooks.logError("Removing the project listener failed", t);
            }
        }
    }

    /** The class of the object whose change set the flag last (for the log). */
    String lastSource() {
        return lastSource;
    }

    private void changed(ytz source, String op, dfH attr) {
        if (attr instanceof dgm m && m.tWW()) return; // transient: never saved, can't change the clip list
        if (source != null && IGNORED.get(source.getClass())) return;
        String name = "?";
        try {
            if (attr != null) name = attr.PfH();
        } catch (Throwable ignored) {
        }
        if (isViewStateName(name)) return;
        long now = System.nanoTime();
        lastChange = now;
        if (dirty.compareAndSet(false, true)) {
            firstChange = now;
            lastSource = op + name + "@" + (source == null ? "null" : Names.simple(source.getClass()));
        }
    }

    /**
     * View state found by attribute name, for objects outside the VIEW_STATE classes (an editor's cursor and
     * selection stored on a track, the automation lane shown, the play-start marker, a group's open state).
     */
    private static final java.util.Set<String> VIEW_STATE_NAMES = java.util.Set.of(
            "automation_layer", "audio_lanes", "note_lanes", // the editor's lanes
            "playback_start_time",             // play-start marker
            "is_expanded",                     // a group opened or closed
            "properties_description",          // inspector text
            "observed_value", "is_observed",   // a value shown by the UI
            "is_compressed",                   // a shown value's display state
            "value_type",                      // a parameter's value type (set while devices load)
            "block_ranges_to_prime",           // audio engine preloading
            "last_undo_id");                   // undo bookkeeping (the edit itself is reported on its own object)

    private static boolean isViewStateName(String name) {
        return name.startsWith("cursor_") || name.startsWith("selected_") || name.startsWith("last_selected_")
                || name.startsWith("last_used_") || VIEW_STATE_NAMES.contains(name);
    }

    @Override public void aboutToChangeAttributeValue(dfB a, ytz o, boolean v) { changed(o, "", a); }
    @Override public void aboutToChangeAttributeValue(dfT a, ytz o, int v) { changed(o, "", a); }
    @Override public void aboutToChangeAttributeValue(dfV a, ytz o, long v) { changed(o, "", a); }
    @Override public void aboutToChangeAttributeValue(dfK a, ytz o, double v) { changed(o, "", a); }
    @Override public void aboutToChangeAttributeValue(dfQ a, ytz o, float v) { changed(o, "", a); }
    @Override public void aboutToChangeAttributeValue(dgs a, ytz o, String v) { changed(o, "", a); }
    @Override public void aboutToChangeAttributeValue(dfL a, ytz o, WG v) { changed(o, "", a); }
    @Override public void aboutToChangeAttributeValue(dfF a, ytz o, SZB v) { changed(o, "", a); }
    @Override public void aboutToChangeAttributeValue(dgt a, ytz o, java.util.UUID v) { changed(o, "", a); }
    @Override public void aboutToChangeAttributeValue(dfC a, ytz o, byte[] v) { changed(o, "", a); }
    @Override public void aboutToChangeAttributeValue(dfR a, ytz o, short[] v) { changed(o, "", a); }
    @Override public void aboutToChangeAttributeValue(dfS a, ytz o, int[] v) { changed(o, "", a); }
    @Override public void aboutToChangeAttributeValue(dfP a, ytz o, float[] v) { changed(o, "", a); }
    @Override public void aboutToChangeAttributeValue(dfJ a, ytz o, double[] v) { changed(o, "", a); }
    @Override public void aboutToChangeAttributeValue(dgr a, ytz o, String[] v) { changed(o, "", a); }
    @Override public void aboutToInsertItem(dgf l, ytz owner, ytz item, int index) { changed(owner, "insert ", l); }
    @Override public void aboutToRemoveItem(dgf l, ytz owner, ytz item, int index, boolean b) { changed(owner, "remove ", l); }
    @Override public void aboutToRemoveAllItems(dgf l, ytz owner) { changed(owner, "clear ", l); }
    @Override public void aboutToChangeOneToOneRelationship(dgg r, ytz owner, ytz value, boolean b) { changed(owner, "ref ", r); }
    @Override public void signalFired(dgq s, ytz o, Object value) {
        // Signals are events (no stored data), so they don't change the clip list.
    }
}
