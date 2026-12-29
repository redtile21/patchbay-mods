package dev.local.arrangements;

import bitwig.obf.BVh; // property listener
import bitwig.obf.dfU; // a field descriptor
import bitwig.obf.wYu; // the generic schema the track schemas pass unknown field IDs up to
import bitwig.obf.dgS; // Bitwig's change recorder (Undo)
import bitwig.obf.dgp; // a text field descriptor
import bitwig.obf.dqY; // Bitwig's UI thread
import bitwig.obf.xKW; // listener list
import bml.api.AddField;
import bml.api.Arg;
import bml.api.At;
import bml.api.Bml;
import bml.api.Hook;
import bml.api.This;
import com.bitwig.flt.document.core.master.uZU; // the schema tracks and the global track share
import com.bitwig.flt.document.core.master.TEe; // its text-field accessors, which tracks and the global track inherit
import com.bitwig.ramona.core.hYU; // a document object (interface)
import com.bitwig.ramona.core.hjh; // a document object

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;

/**
 * The mod's hidden text fields on every track and on the global track: one index (used on the global track) and
 * {@link #SLOTS} arrangement slots. Bitwig saves them with the project and records them for Undo like its own
 * fields. Ported from the spike, which ported Polarity's Lock States (NativeStorage).
 *
 * Bitwig's generated track class has no storage for fields it doesn't know, so the values live in a Java field
 * this mod adds to the tracks' shared base class, and the track schema's six text-field accessors send these IDs
 * here instead of to the generic schema's "unknown field" error.
 */
public final class Fields {
    static final Bml.Mod MOD = Bml.mod("arrangements");

    /** Arrangement slots per project. Raising it later is safe; lowering it would orphan saved slots. */
    static final int SLOTS = 32;
    /** Mod-owned field IDs, outside Bitwig's range ("AR" + 0x40nn). The serialized keys are the names below. */
    static final int INDEX_ID = 0x41524000;
    static final int SLOT_BASE_ID = 0x41524100;
    static final int MAX_CHARACTERS = 64 * 1024 * 1024;
    private static final int COUNT = SLOTS + 1; // index + slots

    private static final dgp[] PROPERTIES = new dgp[COUNT];

    private Fields() {}

    static dgp index() { return property(0); }

    static dgp slot(int n) {
        if (n < 0 || n >= SLOTS) throw new IllegalArgumentException("slot " + n);
        return property(n + 1);
    }

    private static dgp property(int i) {
        dgp p = PROPERTIES[i];
        if (p == null) throw new IllegalStateException("Arrangements fields were not declared; restart Bitwig with the mod on");
        return p;
    }

    private static int position(int field) {
        if (field == INDEX_ID) return 0;
        int n = field - SLOT_BASE_ID;
        return n >= 0 && n < SLOTS ? n + 1 : -1;
    }

    private static String key(int i) { return i == 0 ? "arrangements_index" : String.format("arrangements_slot_%02d", i - 1); }

    private static int id(int i) { return i == 0 ? INDEX_ID : SLOT_BASE_ID + i - 1; }

    // ---------- Declaring the fields ----------

    // WNY declares the fields every track kind shares; the track schema (bgS) and the global track's (Bi) both
    // call it first, so the fields land on tracks (group channels, effect tracks, the master) and the global track.
    @Hook(target = uZU.class, method = "sxw(Ljava/util/List;)V", at = At.BEFORE_RETURN, id = "arrangement-fields")
    public static void trackFields(@This uZU schema, @Arg(0) List<dfU> fields) {
        try {
            for (dfU field : fields) {
                if (field.byo() == INDEX_ID) return; // already declared (a schema that inherits from another)
            }
            for (int i = 0; i < COUNT; i++) {
                if (PROPERTIES[i] == null) {
                    dgp p = new dgp(key(i), id(i), uZU.sxw, "", null, 0, MAX_CHARACTERS, 410);
                    p.sxw("not_engine", Boolean.TRUE);         // project data, never sent to the audio engine
                    p.sxw("dont_send_to_slave", Boolean.TRUE);
                    PROPERTIES[i] = p;
                }
                schema.sxw(PROPERTIES[i], fields);
            }
        } catch (Throwable t) {
            MOD.log("declaring the arrangement fields failed", t);
        }
    }

    // ---------- Backup on save ----------

    // Bitwig's save to a file: Save, Save As and Save New Version all pass through it, after asking where to save.
    @Hook(target = com.bitwig.flt.app.OMF.class, method = "PDZ(LaCy;Ljava/io/File;ZZLcom/bitwig/base/async/jQN;)V",
            at = At.ENTRY, id = "backup-on-save")
    public static void beforeSave(@Arg(0) bitwig.obf.aCy open, @Arg(1) java.io.File file) {
        Backup.onSave(open, file);
    }

    /** A project closing: the backup of its last save is finished first, then nothing here keeps it in memory. */
    @Hook(target = bitwig.obf.aCy.class, method = "iy_()V", at = At.ENTRY, id = "project-closing")
    public static void projectClosing(@This bitwig.obf.aCy open) {
        try {
            Backup.closing(open);
            Owners.closing(open);
        } catch (Throwable t) {
            MOD.log("tidying up after a closing project failed", t);
        }
    }

    // ---------- Project Panel > Sections ----------

    // cMr is the Sections tab of the Project Panel (holding Launcher Scenes and Arrangement in a vertical column).
    @Hook(target = bitwig.obf.cMe.class, method = "PDZ(Lcom/bitwig/flt/document/core/iface/esF;)V",
            at = At.BEFORE_RETURN, id = "project-panel-sections")
    public static void projectPanelSections(@This bitwig.obf.cMe sections,
                                            @Arg(0) com.bitwig.flt.document.core.iface.esF document) {
        ArrangementBlock.attachToProjectSections(sections, document);
    }

    // ---------- The six generic accessors, for these fields only ----------

    private static int ours(hYU object, int field) {
        return object instanceof com.bitwig.flt.document.core.master.ht3 ? position(field) : -1;
    }

    // The track schemas' text-field accessors (kd, which every track kind's schema and the global track's inherit)
    // handle Bitwig's own field IDs and pass any other ID up to the generic schema, which throws "unknown field".
    // These hooks replace that pass-up call, so only IDs nobody else handles reach the mod. (0.5.0 hooked the text
    // field's own calls to the schema instead; Lock States hooks those same calls, and two mods can't both replace
    // one call, so the two mods couldn't load together.) Anything not ours throws exactly what Bitwig throws.

    @Hook(target = TEe.class, method = "upb(Lcom/bitwig/flt/document/core/master/OMF;I)Ljava/lang/String;", at = At.REPLACE_CALL,
            callOwner = wYu.class, call = "upb(Lcom/bitwig/ramona/core/hYU;I)Ljava/lang/String;", id = "read-arrangement-field")
    public static String readField(wYu schema, hYU object, int field) {
        int i = ours(object, field);
        if (i < 0) throw schema.FUU(field);
        return cell(object).values[i];
    }

    @Hook(target = TEe.class, method = "sxw(Lcom/bitwig/flt/document/core/master/OMF;ILjava/lang/String;)V", at = At.REPLACE_CALL,
            callOwner = wYu.class, call = "sxw(Lcom/bitwig/ramona/core/hYU;ILjava/lang/String;)V", id = "edit-arrangement-field")
    public static void editField(wYu schema, hYU object, int field, String value) {
        int i = ours(object, field);
        if (i < 0) throw schema.FUU(field);
        set(object, i, value, true);
    }

    @Hook(target = TEe.class, method = "PDZ(Lcom/bitwig/flt/document/core/master/OMF;ILjava/lang/String;)V", at = At.REPLACE_CALL,
            callOwner = wYu.class, call = "oUy(Lcom/bitwig/ramona/core/hYU;ILjava/lang/String;)V", id = "restore-arrangement-field")
    public static void restoreField(wYu schema, hYU object, int field, String value) {
        int i = ours(object, field);
        if (i < 0) throw schema.FUU(field);
        set(object, i, value, true);
    }

    @Hook(target = TEe.class, method = "oUy(Lcom/bitwig/flt/document/core/master/OMF;ILjava/lang/String;)V", at = At.REPLACE_CALL,
            callOwner = wYu.class, call = "PDZ(Lcom/bitwig/ramona/core/hYU;ILjava/lang/String;)V", id = "initialize-arrangement-field")
    public static void initializeField(wYu schema, hYU object, int field, String value) {
        int i = ours(object, field);
        if (i < 0) throw schema.FUU(field);
        set(object, i, value, false);
    }

    @Hook(target = TEe.class, method = "FUU(Lcom/bitwig/flt/document/core/master/OMF;ILBVh;)V", at = At.REPLACE_CALL,
            callOwner = wYu.class, call = "VWV(Lcom/bitwig/ramona/core/hYU;ILBVh;)V", id = "observe-arrangement-field")
    public static void addListener(wYu schema, hYU object, int field, BVh listener) {
        int i = ours(object, field);
        if (i < 0) throw schema.FUU(field);
        cell(object).listeners(i).addListener(listener);
    }

    @Hook(target = TEe.class, method = "cyM(Lcom/bitwig/flt/document/core/master/OMF;ILBVh;)V", at = At.REPLACE_CALL,
            callOwner = wYu.class, call = "t3(Lcom/bitwig/ramona/core/hYU;ILBVh;)V", id = "unobserve-arrangement-field")
    public static void removeListener(wYu schema, hYU object, int field, BVh listener) {
        int i = ours(object, field);
        if (i < 0) throw schema.FUU(field);
        cell(object).listeners(i).removeListener(listener);
    }

    // ---------- Storage ----------

    private static void set(hYU object, int i, String value, boolean guarded) {
        Objects.requireNonNull(value);
        if (value.length() > MAX_CHARACTERS) throw new IllegalArgumentException("arrangement data exceeds the size limit");
        Cell cell = cell(object);
        if (value.equals(cell.values[i])) return;
        hjh owner = (hjh) object;
        dgp property = PROPERTIES[i];
        if (guarded && dgS.oUy) { // as a generated setter does while Bitwig validates a change
            dgS.sxw(owner, property, () -> set(object, i, value, false));
            return;
        }
        owner.sxw(property, owner, value); // records the old value for Undo and marks the project changed
        String before = cell.values[i];
        cell.values[i] = value;
        xKW listeners = cell.listeners[i];
        if (listeners != null) listeners.fireValueChanged(property.sxw(owner), value, before);
        if (i == 0) indexChanged();
    }

    // ---------- Telling the Arrangements block that the index changed (any change: ours, Undo, Redo, loading) ----------

    /**
     * The most recently built blocks' refreshers. Weak, because each holds its block's project: the block's own buttons
     * keep it as long as the block exists. (Up to 0.5.3 the last eight stayed, with their closed projects.)
     */
    private static final java.util.Deque<java.lang.ref.WeakReference<Runnable>> INDEX_WATCHERS =
            new java.util.concurrent.ConcurrentLinkedDeque<>();
    private static volatile boolean indexNoticePending;

    static void watchIndex(Runnable refresh) {
        INDEX_WATCHERS.removeIf(w -> w.get() == null);
        INDEX_WATCHERS.addFirst(new java.lang.ref.WeakReference<>(refresh));
        while (INDEX_WATCHERS.size() > 8) INDEX_WATCHERS.pollLast();
    }

    /** Runs the refreshers once, after Bitwig has finished the change (an Undo step may set the index mid-way). */
    private static void indexChanged() {
        if (INDEX_WATCHERS.isEmpty() || indexNoticePending) return;
        indexNoticePending = true;
        try {
            dqY.qXe().asyncExec(() -> {
                indexNoticePending = false;
                for (java.lang.ref.WeakReference<Runnable> watcher : INDEX_WATCHERS) {
                    Runnable refresh = watcher.get();
                    if (refresh == null) continue;
                    try { refresh.run(); } catch (Throwable t) { MOD.log("refreshing after an index change failed: " + t); }
                }
            });
        } catch (Throwable t) {
            indexNoticePending = false;
            MOD.log("couldn't post the index change: " + t);
        }
    }

    /** Used only if the added field is missing: a hook must never throw into Bitwig's startup. */
    private static final Map<Object, Cell> FALLBACK = Collections.synchronizedMap(new WeakHashMap<>());
    private static volatile boolean fieldMissing;

    private static Cell cell(Object object) {
        if (!fieldMissing) {
            try {
                Object existing = Storage.DATA.get(object);
                if (existing instanceof Cell cell) return cell;
                Cell created = new Cell();
                Object previous = Storage.DATA.compareAndExchange(object, null, created);
                return previous == null ? created : (Cell) previous;
            } catch (Throwable t) {
                fieldMissing = true;
                MOD.log("the added track field is missing; arrangement data is kept in memory only", t);
            }
        }
        return FALLBACK.computeIfAbsent(object, ignored -> new Cell());
    }

    private static final class Cell {
        final String[] values = new String[COUNT];
        final xKW[] listeners = new xKW[COUNT];

        Cell() { java.util.Arrays.fill(values, ""); }

        synchronized xKW listeners(int i) {
            if (listeners[i] == null) listeners[i] = new xKW();
            return listeners[i];
        }
    }

    private static final class Storage {
        // The base class of tracks (PiT) and the global track (yrG).
        @AddField(target = com.bitwig.flt.document.core.master.ht3.class, name = "arrangements$data", type = Object.class)
        static final VarHandle DATA = handle();

        private static VarHandle handle() {
            try {
                Class<?> base = com.bitwig.flt.document.core.master.ht3.class;
                return MethodHandles.privateLookupIn(base, MethodHandles.lookup())
                        .findVarHandle(base, "arrangements$data", Object.class);
            } catch (ReflectiveOperationException error) {
                throw new ExceptionInInitializerError(error);
            }
        }
    }
}
