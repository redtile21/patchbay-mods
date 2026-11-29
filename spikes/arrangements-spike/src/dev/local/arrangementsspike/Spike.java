package dev.local.arrangementsspike;

import bitwig.obf.NVD; // property listener
import bitwig.obf.dfZ; // a field descriptor
import bitwig.obf.dge; // a document object schema (generic field access)
import bitwig.obf.dgR; // Bitwig's change recorder (Undo)
import bitwig.obf.dgs; // a text field descriptor
import bitwig.obf.uLF; // listener list
import bml.api.AddField;
import bml.api.Arg;
import bml.api.At;
import bml.api.Bml;
import bml.api.Hook;
import bml.api.This;
import com.bitwig.flt.document.core.master.WNY; // the schema tracks and the global track share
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
 * A text field on every track, saved with the project and recorded by Undo like Bitwig's own fields.
 * Ported from Polarity's Lock States (NativeStorage), which adds the same kind of field to devices.
 *
 * Bitwig's generated track class has no storage for a field it doesn't know, so the field's value lives in a
 * Java field this mod adds to the track class, and the text-field descriptor's six calls to the schema's
 * generic accessors are rerouted here for this field only.
 */
public final class Spike {
    static final Bml.Mod MOD = Bml.mod("arrangements-spike");

    static final String KEY = "arrangements_spike_parked";
    /** A mod-owned field ID outside Bitwig's range ("AR" + 1). The serialized key is the name above. */
    static final int ID = 0x41520001;
    static final int MAX_CHARACTERS = 64 * 1024 * 1024;

    private static dgs property;

    private Spike() {}

    static dgs property() { return property; }

    // ---------- Declaring the field ----------

    // WNY declares the fields every track kind shares; the track schema (bgS) and the global track's (Bi) both
    // call it first, so the field lands on tracks and on the global track (tempo, signature, cue markers).
    @Hook(target = WNY.class, method = "beI(Ljava/util/List;)V", at = At.BEFORE_RETURN, id = "track-parked-field")
    public static void trackFields(@This WNY schema, @Arg(0) List<dfZ> fields) {
        try {
            for (dfZ field : fields) {
                if (field.ymo() == ID) return; // already declared (a schema that inherits from bgS)
            }
            if (property == null) {
                property = new dgs(KEY, ID, WNY.beI, "", null, 0, MAX_CHARACTERS, 410);
                property.beI("not_engine", Boolean.TRUE);         // project data, never sent to the audio engine
                property.beI("dont_send_to_slave", Boolean.TRUE);
            }
            schema.beI(property, fields);
            MOD.log("declared " + KEY + " on " + schema.getClass().getName());
        } catch (Throwable t) {
            MOD.log("declaring the parked field failed", t);
        }
    }

    // ---------- The six generic accessors, for this field only ----------

    static boolean owns(IqI object, int field) { return field == ID && object instanceof com.bitwig.flt.document.core.master.YjF; }

    @Hook(target = dgs.class, method = "byf(Lcom/bitwig/ramona/core/ytz;)Ljava/lang/String;", at = At.REPLACE_CALL,
            callOwner = dge.class, call = "MgQ(Lcom/bitwig/ramona/core/IqI;I)Ljava/lang/String;", id = "read-parked")
    public static String readField(dge schema, IqI object, int field) {
        return owns(object, field) ? cell(object).value : schema.MgQ(object, field);
    }

    @Hook(target = dgs.class, method = "beI(Lcom/bitwig/ramona/core/ytz;Ljava/lang/String;)V", at = At.REPLACE_CALL,
            callOwner = dge.class, call = "beI(Lcom/bitwig/ramona/core/IqI;ILjava/lang/String;)V", id = "edit-parked")
    public static void editField(dge schema, IqI object, int field, String value) {
        if (owns(object, field)) set(object, value, true); else schema.beI(object, field, value);
    }

    @Hook(target = dgs.class, method = "Gef(Lcom/bitwig/ramona/core/ytz;Ljava/lang/String;)V", at = At.REPLACE_CALL,
            callOwner = dge.class, call = "sCA(Lcom/bitwig/ramona/core/IqI;ILjava/lang/String;)V", id = "restore-parked")
    public static void restoreField(dge schema, IqI object, int field, String value) {
        if (owns(object, field)) set(object, value, true); else schema.sCA(object, field, value);
    }

    @Hook(target = dgs.class, method = "sCA(Lcom/bitwig/ramona/core/ytz;Ljava/lang/String;)V", at = At.REPLACE_CALL,
            callOwner = dge.class, call = "Gef(Lcom/bitwig/ramona/core/IqI;ILjava/lang/String;)V", id = "initialize-parked")
    public static void initializeField(dge schema, IqI object, int field, String value) {
        if (owns(object, field)) set(object, value, false); else schema.Gef(object, field, value);
    }

    @Hook(target = dgs.class, method = "beI(Lcom/bitwig/ramona/core/ytz;LNVD;)V", at = At.REPLACE_CALL,
            callOwner = dge.class, call = "byf(Lcom/bitwig/ramona/core/IqI;ILNVD;)V", id = "observe-parked")
    public static void addListener(dge schema, IqI object, int field, NVD listener) {
        if (owns(object, field)) cell(object).listeners.addListener(listener); else schema.byf(object, field, listener);
    }

    @Hook(target = dgs.class, method = "Gef(Lcom/bitwig/ramona/core/ytz;LNVD;)V", at = At.REPLACE_CALL,
            callOwner = dge.class, call = "Anf(Lcom/bitwig/ramona/core/IqI;ILNVD;)V", id = "unobserve-parked")
    public static void removeListener(dge schema, IqI object, int field, NVD listener) {
        if (owns(object, field)) cell(object).listeners.removeListener(listener); else schema.Anf(object, field, listener);
    }

    // ---------- Storage ----------

    private static void set(IqI object, String value, boolean guarded) {
        Objects.requireNonNull(value);
        if (value.length() > MAX_CHARACTERS) throw new IllegalArgumentException("parked clips exceed the size limit");
        Cell cell = cell(object);
        if (value.equals(cell.value)) return;
        ytz owner = (ytz) object;
        if (guarded && dgR.sCA) { // as a generated setter does while Bitwig validates a change
            dgR.beI(owner, property, () -> set(object, value, false));
            return;
        }
        owner.beI(property, owner, value); // records the old value for Undo and marks the project changed
        String before = cell.value;
        cell.value = value;
        cell.listeners.fireValueChanged(property.beI(owner), value, before);
    }

    /** Used only if the added field is missing: a hook must never throw into Bitwig's startup. */
    private static final Map<Object, Cell> FALLBACK = Collections.synchronizedMap(new WeakHashMap<>());
    private static volatile boolean fieldMissing;

    private static Cell cell(Object object) {
        if (!fieldMissing) {
            try {
                Object existing = Fields.DATA.get(object);
                if (existing instanceof Cell cell) return cell;
                Cell created = new Cell();
                Object previous = Fields.DATA.compareAndExchange(object, null, created);
                return previous == null ? created : (Cell) previous;
            } catch (Throwable t) {
                fieldMissing = true;
                MOD.log("the added track field is missing; parked clips are kept in memory only", t);
            }
        }
        return FALLBACK.computeIfAbsent(object, ignored -> new Cell());
    }

    private static final class Cell {
        volatile String value = "";
        final uLF listeners = new uLF();
    }

    private static final class Fields {
        // The base class of tracks (PiT) and the global track (yrG).
        @AddField(target = com.bitwig.flt.document.core.master.YjF.class, name = "arrangements_spike$data", type = Object.class)
        static final VarHandle DATA = handle();

        private static VarHandle handle() {
            try {
                Class<?> base = com.bitwig.flt.document.core.master.YjF.class;
                return MethodHandles.privateLookupIn(base, MethodHandles.lookup())
                        .findVarHandle(base, "arrangements_spike$data", Object.class);
            } catch (ReflectiveOperationException error) {
                throw new ExceptionInInitializerError(error);
            }
        }
    }
}
