package dev.redtile21.clippanel;

import java.util.concurrent.atomic.AtomicBoolean;

import bitwig.obf.puS; // editor panel state (cursor clip / lane / layer, selected mode)
import bitwig.obf.Uzl; // editor note / audio / automation groups
import bitwig.obf.wSp; // selection (cursor_position, selected_items, time selection)
import bitwig.obf.JzX;  // editor layer lists
import bitwig.obf.iK; // color
import bitwig.obf.LXU; // timeline zoom and scroll (time_per_dip, timeline_scroll_position)
import bitwig.obf.Czi; // vertical zoom and scroll (dips_per_value, scroll_position)
import bitwig.obf.dft; // boolean attribute
import bitwig.obf.dfu; // byte[] attribute
import bitwig.obf.dfx; // color attribute
import bitwig.obf.dfz; // attribute descriptor base (PfH() = name)
import bitwig.obf.dfB; // double[] attribute
import bitwig.obf.dfC; // double attribute
import bitwig.obf.dfD; // WG attribute
import bitwig.obf.dfK; // float[] attribute
import bitwig.obf.dfL; // float attribute
import bitwig.obf.dfM; // short[] attribute
import bitwig.obf.dfN; // int[] attribute
import bitwig.obf.dfO; // int attribute
import bitwig.obf.dfQ; // long attribute
import bitwig.obf.dgb; // list
import bitwig.obf.dgj; // attribute flags (tWW() = transient)
import bitwig.obf.dgc; // one-to-one relationship
import bitwig.obf.dgn; // signal
import bitwig.obf.dgo; // String[] attribute
import bitwig.obf.dgp; // String attribute
import bitwig.obf.dgq; // UUID attribute
import com.bitwig.ramona.core.QOD;  // Ramona value
import com.bitwig.ramona.core.mXe; // Ramona change listener
import com.bitwig.ramona.core.hjh; // Ramona model object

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
final class ProjectWatcher implements mXe {
    private static final long QUIET_NANOS = 1_000_000_000L;
    private static final long MAX_WAIT_NANOS = 15_000_000_000L;

    private static final Class<?>[] VIEW_STATE = {wSp.class, puS.class, Uzl.class, JzX.class, LXU.class, Czi.class};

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
    private hjh watched;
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
        hjh root = project instanceof hjh y ? y : null;
        if (root == watched) return false;
        stop();
        if (root != null) {
            try {
                root.sxw(this);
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
        hjh old = watched;
        watched = null;
        if (old != null) {
            try {
                old.PDZ(this);
            } catch (Throwable t) {
                ClipPanelHooks.logError("Removing the project listener failed", t);
            }
        }
    }

    /** The class of the object whose change set the flag last (for the log). */
    String lastSource() {
        return lastSource;
    }

    private void changed(hjh source, String op, dfz attr) {
        if (attr instanceof dgj m && m.BEU()) return; // transient: never saved, can't change the clip list
        if (source != null && IGNORED.get(source.getClass())) return;
        String name = "?";
        try {
            if (attr != null) name = attr.iwf();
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

    @Override public void aboutToChangeAttributeValue(dft a, hjh o, boolean v) { changed(o, "", a); }
    @Override public void aboutToChangeAttributeValue(dfO a, hjh o, int v) { changed(o, "", a); }
    @Override public void aboutToChangeAttributeValue(dfQ a, hjh o, long v) { changed(o, "", a); }
    @Override public void aboutToChangeAttributeValue(dfC a, hjh o, double v) { changed(o, "", a); }
    @Override public void aboutToChangeAttributeValue(dfL a, hjh o, float v) { changed(o, "", a); }
    @Override public void aboutToChangeAttributeValue(dgp a, hjh o, String v) { changed(o, "", a); }
    @Override public void aboutToChangeAttributeValue(dfD a, hjh o, QOD v) { changed(o, "", a); }
    @Override public void aboutToChangeAttributeValue(dfx a, hjh o, iK v) { changed(o, "", a); }
    @Override public void aboutToChangeAttributeValue(dgq a, hjh o, java.util.UUID v) { changed(o, "", a); }
    @Override public void aboutToChangeAttributeValue(dfu a, hjh o, byte[] v) { changed(o, "", a); }
    @Override public void aboutToChangeAttributeValue(dfM a, hjh o, short[] v) { changed(o, "", a); }
    @Override public void aboutToChangeAttributeValue(dfN a, hjh o, int[] v) { changed(o, "", a); }
    @Override public void aboutToChangeAttributeValue(dfK a, hjh o, float[] v) { changed(o, "", a); }
    @Override public void aboutToChangeAttributeValue(dfB a, hjh o, double[] v) { changed(o, "", a); }
    @Override public void aboutToChangeAttributeValue(dgo a, hjh o, String[] v) { changed(o, "", a); }
    @Override public void aboutToInsertItem(dgb l, hjh owner, hjh item, int index) { changed(owner, "insert ", l); }
    @Override public void aboutToRemoveItem(dgb l, hjh owner, hjh item, int index, boolean b) { changed(owner, "remove ", l); }
    @Override public void aboutToRemoveAllItems(dgb l, hjh owner) { changed(owner, "clear ", l); }
    @Override public void aboutToChangeOneToOneRelationship(dgc r, hjh owner, hjh value, boolean b) { changed(owner, "ref ", r); }
    @Override public void signalFired(dgn s, hjh o, Object value) {
        // Signals are events (no stored data), so they don't change the clip list.
    }
}
