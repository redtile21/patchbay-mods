package dev.local.arrangements;

import bitwig.obf.NVD; // property listener
import bitwig.obf.dfZ; // a field descriptor
import bitwig.obf.ZdL; // the generic schema the track schemas pass unknown field IDs up to
import bitwig.obf.dgR; // Bitwig's change recorder (Undo)
import bitwig.obf.dgs; // a text field descriptor
import bitwig.obf.drf; // Bitwig's UI thread
import bitwig.obf.uLF; // listener list
import bml.api.AddField;
import bml.api.Arg;
import bml.api.At;
import bml.api.Bml;
import bml.api.Hook;
import bml.api.This;
import com.bitwig.flt.document.core.master.WNY; // the schema tracks and the global track share
import com.bitwig.flt.document.core.master.kd; // its text-field accessors, which tracks and the global track inherit
import com.bitwig.ramona.core.IqI; // a document object (interface)
import com.bitwig.ramona.core.ytz; // a document object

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

    private static final dgs[] PROPERTIES = new dgs[COUNT];

    private Fields() {}

    static dgs index() { return property(0); }

    static dgs slot(int n) {
        if (n < 0 || n >= SLOTS) throw new IllegalArgumentException("slot " + n);
        return property(n + 1);
    }

    private static dgs property(int i) {
        dgs p = PROPERTIES[i];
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
    @Hook(target = WNY.class, method = "beI(Ljava/util/List;)V", at = At.BEFORE_RETURN, id = "arrangement-fields")
    public static void trackFields(@This WNY schema, @Arg(0) List<dfZ> fields) {
        try {
            for (dfZ field : fields) {
                if (field.ymo() == INDEX_ID) return; // already declared (a schema that inherits from another)
            }
            for (int i = 0; i < COUNT; i++) {
                if (PROPERTIES[i] == null) {
                    dgs p = new dgs(key(i), id(i), WNY.beI, "", null, 0, MAX_CHARACTERS, 410);
                    p.beI("not_engine", Boolean.TRUE);         // project data, never sent to the audio engine
                    p.beI("dont_send_to_slave", Boolean.TRUE);
                    PROPERTIES[i] = p;
                }
                schema.beI(PROPERTIES[i], fields);
            }
        } catch (Throwable t) {
            MOD.log("declaring the arrangement fields failed", t);
        }
    }

    // ---------- Backup on save ----------

    // Bitwig's save to a file: Save, Save As and Save New Version all pass through it, after asking where to save.
    @Hook(target = com.bitwig.flt.app.gEH.class, method = "Gef(LaCG;Ljava/io/File;ZZLcom/bitwig/base/async/Pv;)V",
            at = At.ENTRY, id = "backup-on-save")
    public static void beforeSave(@Arg(0) bitwig.obf.aCG open, @Arg(1) java.io.File file) {
        Backup.onSave(open, file);
    }

    // ---------- The six generic accessors, for these fields only ----------

    private static int ours(IqI object, int field) {
        return object instanceof com.bitwig.flt.document.core.master.YjF ? position(field) : -1;
    }

    // The track schemas' text-field accessors (kd, which every track kind's schema and the global track's inherit)
    // handle Bitwig's own field IDs and pass any other ID up to the generic schema, which throws "unknown field".
    // These hooks replace that pass-up call, so only IDs nobody else handles reach the mod. (0.5.0 hooked the text
    // field's own calls to the schema instead; Lock States hooks those same calls, and two mods can't both replace
    // one call, so the two mods couldn't load together.) Anything not ours throws exactly what Bitwig throws.

    @Hook(target = kd.class, method = "MgQ(Lcom/bitwig/flt/document/core/master/gEH;I)Ljava/lang/String;", at = At.REPLACE_CALL,
            callOwner = ZdL.class, call = "MgQ(Lcom/bitwig/ramona/core/IqI;I)Ljava/lang/String;", id = "read-arrangement-field")
    public static String readField(ZdL schema, IqI object, int field) {
        int i = ours(object, field);
        if (i < 0) throw schema.BBg(field);
        return cell(object).values[i];
    }

    @Hook(target = kd.class, method = "beI(Lcom/bitwig/flt/document/core/master/gEH;ILjava/lang/String;)V", at = At.REPLACE_CALL,
            callOwner = ZdL.class, call = "beI(Lcom/bitwig/ramona/core/IqI;ILjava/lang/String;)V", id = "edit-arrangement-field")
    public static void editField(ZdL schema, IqI object, int field, String value) {
        int i = ours(object, field);
        if (i < 0) throw schema.BBg(field);
        set(object, i, value, true);
    }

    @Hook(target = kd.class, method = "Gef(Lcom/bitwig/flt/document/core/master/gEH;ILjava/lang/String;)V", at = At.REPLACE_CALL,
            callOwner = ZdL.class, call = "sCA(Lcom/bitwig/ramona/core/IqI;ILjava/lang/String;)V", id = "restore-arrangement-field")
    public static void restoreField(ZdL schema, IqI object, int field, String value) {
        int i = ours(object, field);
        if (i < 0) throw schema.BBg(field);
        set(object, i, value, true);
    }

    @Hook(target = kd.class, method = "sCA(Lcom/bitwig/flt/document/core/master/gEH;ILjava/lang/String;)V", at = At.REPLACE_CALL,
            callOwner = ZdL.class, call = "Gef(Lcom/bitwig/ramona/core/IqI;ILjava/lang/String;)V", id = "initialize-arrangement-field")
    public static void initializeField(ZdL schema, IqI object, int field, String value) {
        int i = ours(object, field);
        if (i < 0) throw schema.BBg(field);
        set(object, i, value, false);
    }

    @Hook(target = kd.class, method = "BBg(Lcom/bitwig/flt/document/core/master/gEH;ILNVD;)V", at = At.REPLACE_CALL,
            callOwner = ZdL.class, call = "byf(Lcom/bitwig/ramona/core/IqI;ILNVD;)V", id = "observe-arrangement-field")
    public static void addListener(ZdL schema, IqI object, int field, NVD listener) {
        int i = ours(object, field);
        if (i < 0) throw schema.BBg(field);
        cell(object).listeners(i).addListener(listener);
    }

    @Hook(target = kd.class, method = "unz(Lcom/bitwig/flt/document/core/master/gEH;ILNVD;)V", at = At.REPLACE_CALL,
            callOwner = ZdL.class, call = "Anf(Lcom/bitwig/ramona/core/IqI;ILNVD;)V", id = "unobserve-arrangement-field")
    public static void removeListener(ZdL schema, IqI object, int field, NVD listener) {
        int i = ours(object, field);
        if (i < 0) throw schema.BBg(field);
        cell(object).listeners(i).removeListener(listener);
    }

    // ---------- Storage ----------

    private static void set(IqI object, int i, String value, boolean guarded) {
        Objects.requireNonNull(value);
        if (value.length() > MAX_CHARACTERS) throw new IllegalArgumentException("arrangement data exceeds the size limit");
        Cell cell = cell(object);
        if (value.equals(cell.values[i])) return;
        ytz owner = (ytz) object;
        dgs property = PROPERTIES[i];
        if (guarded && dgR.sCA) { // as a generated setter does while Bitwig validates a change
            dgR.beI(owner, property, () -> set(object, i, value, false));
            return;
        }
        owner.beI(property, owner, value); // records the old value for Undo and marks the project changed
        String before = cell.values[i];
        cell.values[i] = value;
        uLF listeners = cell.listeners[i];
        if (listeners != null) listeners.fireValueChanged(property.beI(owner), value, before);
        if (i == 0) indexChanged();
    }

    // ---------- Telling the Arrangements block that the index changed (any change: ours, Undo, Redo, loading) ----------

    /** The most recently built blocks' refreshers; older blocks are gone from the Inspector, so a few are enough. */
    private static final java.util.Deque<Runnable> INDEX_WATCHERS = new java.util.concurrent.ConcurrentLinkedDeque<>();
    private static volatile boolean indexNoticePending;

    static void watchIndex(Runnable refresh) {
        INDEX_WATCHERS.addFirst(refresh);
        while (INDEX_WATCHERS.size() > 8) INDEX_WATCHERS.pollLast();
    }

    /** Runs the refreshers once, after Bitwig has finished the change (an Undo step may set the index mid-way). */
    private static void indexChanged() {
        if (INDEX_WATCHERS.isEmpty() || indexNoticePending) return;
        indexNoticePending = true;
        try {
            drf.EO().asyncExec(() -> {
                indexNoticePending = false;
                for (Runnable refresh : INDEX_WATCHERS) {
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
        final uLF[] listeners = new uLF[COUNT];

        Cell() { java.util.Arrays.fill(values, ""); }

        synchronized uLF listeners(int i) {
            if (listeners[i] == null) listeners[i] = new uLF();
            return listeners[i];
        }
    }

    private static final class Storage {
        // The base class of tracks (PiT) and the global track (yrG).
        @AddField(target = com.bitwig.flt.document.core.master.YjF.class, name = "arrangements$data", type = Object.class)
        static final VarHandle DATA = handle();

        private static VarHandle handle() {
            try {
                Class<?> base = com.bitwig.flt.document.core.master.YjF.class;
                return MethodHandles.privateLookupIn(base, MethodHandles.lookup())
                        .findVarHandle(base, "arrangements$data", Object.class);
            } catch (ReflectiveOperationException error) {
                throw new ExceptionInInitializerError(error);
            }
        }
    }
}
