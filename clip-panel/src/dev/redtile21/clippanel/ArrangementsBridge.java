package dev.redtile21.clippanel;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

import bitwig.obf.fuq; // clip interface
import bitwig.obf.aGL; // Note clip
import bitwig.obf.fgE; // Audio clip
import bitwig.obf.dfU; // a field descriptor (ymo() = field ID)
import bitwig.obf.dfV; // class registry: reads objects back from bytes
import bitwig.obf.dgp; // a text field descriptor (byf(owner) = value)
import bitwig.obf.MAM; // an event timeline (add MgQ(gZu), remove beI(gZu, false), list beI())
import bitwig.obf.fwd; // a track (bV_() = its arranger lane)
import bitwig.obf.dgb; // an owned list field
import bitwig.obf.dgc; // an object field (owned or a reference)
import bitwig.obf.OfM; // Automation clip (Bitwig 6)
import bitwig.obf.Rxc; // a timed event (JrT(t) sets its start, oiY() its end)
import com.bitwig.flt.document.core.master.nB3; // the project document (beI(label, false) / beI(false) = one Undo step)
import com.bitwig.ramona.core.hjh; // Ramona model object

/**
 * Read-only, zero-coupling bridge to the "Arranger: Arrangements" mod.
 *
 * <p>That mod keeps every arrangement except the one on screen in hidden text fields it adds to each track and to
 * the global track: {@code arrangements_index} (global track) and {@code arrangements_slot_00..31}. Each slot holds
 * {@code key TAB data} lines; {@code data} is one serialized timeline event (gzip + Base64; {@code T~} = Bitwig's
 * tagged binary format, {@code ~} or bare = the older compact format). Keys: {@code clips} (a track's arranger
 * clips), {@code auto:...} (automation clips of a lane), {@code auto:...:points} (automation points, skipped),
 * {@code cue} (cue markers, skipped).
 *
 * <p>Fields are found by their serialized name through Bitwig's schema, so when the mod isn't loaded they simply
 * don't exist and this bridge reports nothing. Nothing is ever written. Decoded clips are detached copies: each
 * panel caches them per (owner, slot) ({@link Cache}) and only decoded again when that slot's text changes.
 */
final class ArrangementsBridge {
    static final int SLOTS = 32;
    private static final String INDEX_FIELD = "arrangements_index";
    /** The Arrangements mod's field IDs ("AR" + 0x40nn): index, then slot n at SLOT_BASE_ID + n. */
    private static final int INDEX_ID = 0x41524000;
    private static final int SLOT_BASE_ID = 0x41524100;
    private static final String TAGGED = "T~";
    /** Field IDs from here up are mods' (Arrangements 0x415240nn, Lock States 0x4c5300nn); Bitwig's are small. */
    private static final int MOD_FIELD_IDS = 0x01000000;

    /** Bitwig's standard read options without any mod-added field: for old compact-format lines only. */
    private static final com.bitwig.ramona.serial.Ygq BITWIG_FIELDS_ONLY = new com.bitwig.ramona.serial.Ygq(
            field -> com.bitwig.ramona.serial.Ygq.PDZ.sxw.accepts(field)
                    && !(field instanceof dfU f && (f.byo() >= MOD_FIELD_IDS || f.byo() < 0)));

    private ArrangementsBridge() {
    }

    /** One arrangement from the index. */
    record Arrangement(String id, int slot, String name) {
    }

    /** The project's arrangements, or {@link #NONE} when the Arrangements mod isn't in use. */
    record Index(List<Arrangement> arrangements, String activeId) {
        boolean present() {
            return !arrangements.isEmpty();
        }

        String activeName() {
            for (Arrangement a : arrangements) if (a.id().equals(activeId)) return a.name();
            return "";
        }
    }

    static final Index NONE = new Index(List.of(), "");

    /**
     * A clip decoded from a parked arrangement. Holds the detached clip strongly (ClipEntry only holds it weakly), and
     * where it came from: the owner track, the timeline key ({@code clips} or {@code auto:...}) and the stored line,
     * so a fresh copy can be staged for dragging.
     */
    record ParkedClip(Object clip, ClipKind kind, String name, double lengthBeats, hjh owner, String key, String line) {
    }

    private record Decoded(String raw, List<ParkedClip> clips) {
    }

    /**
     * One panel's decoded clips: owner -> slot -> last decoded text and its clips. It belongs to the panel, not to a
     * static map: every clip refers to its owner, and so to the whole project. (Up to 0.1.3 two static maps kept every
     * closed project in memory; a WeakHashMap doesn't help when the values refer to the keys.)
     */
    static final class Cache {
        private final Map<hjh, Decoded[]> decoded = new IdentityHashMap<>();

        /** Drops the clips of tracks that weren't in the last scan. */
        void keepOnly(java.util.Collection<hjh> owners) {
            java.util.Set<hjh> present = Collections.newSetFromMap(new IdentityHashMap<>());
            present.addAll(owners);
            decoded.keySet().removeIf(owner -> !present.contains(owner));
        }

        int size() {
            int n = 0;
            for (Decoded[] slots : decoded.values()) for (Decoded d : slots) if (d != null) n += d.clips().size();
            return n;
        }

        void clear() {
            decoded.clear();
        }
    }

    private static int problemsLogged;

    /**
     * The newest Arrangements index format ("arrangements N", first line) this bridge understands. Arrangements
     * refuses formats newer than its own; this keeps Clip Panel from misreading one it doesn't know either.
     */
    static final int FORMAT = 1;
    private static volatile boolean newerFormatLogged;

    // ---------- Index ----------

    static Index readIndex(hjh global) {
        if (global == null) return NONE;
        String text = readText(global, INDEX_FIELD, INDEX_ID);
        if (text == null || text.isBlank()) return NONE;
        try {
            String[] lines = text.split("\n");
            if (!lines[0].startsWith("arrangements ")) return NONE;
            int format = Integer.parseInt(lines[0].substring("arrangements ".length()).trim());
            if (format > FORMAT) {
                // A newer Arrangements stores things this bridge may misread: list only the clips on screen.
                if (!newerFormatLogged) {
                    newerFormatLogged = true;
                    ClipPanelHooks.log("Arrangements: this project uses arrangements format " + format + "; this Clip Panel"
                            + " reads up to " + FORMAT + ", so stored arrangements' clips aren't listed. Update Clip Panel.");
                }
                return NONE;
            }
            String active = "";
            List<Arrangement> list = new ArrayList<>();
            for (int i = 1; i < lines.length; i++) {
                String line = lines[i];
                if (line.startsWith("active ")) {
                    active = line.substring(7).trim();
                } else if (line.startsWith("a ")) {
                    String[] parts = line.substring(2).split("\t", 3);
                    if (parts.length == 3) list.add(new Arrangement(parts[0], Integer.parseInt(parts[1].trim()), parts[2]));
                }
            }
            return list.isEmpty() ? NONE : new Index(List.copyOf(list), active);
        } catch (Throwable t) {
            note("reading the arrangements index failed: " + t);
            return NONE;
        }
    }

    // ---------- Parked clips ----------

    /**
     * The Note, Audio and Automation clips parked in {@code arrangement}'s slot on {@code owner}. Cached: decodes
     * only when the slot's text changed since the last call.
     */
    static List<ParkedClip> parkedClips(Cache cache, hjh owner, Arrangement arrangement) {
        int slot = arrangement.slot();
        if (owner == null || slot < 0 || slot >= SLOTS) return List.of();
        String raw = readText(owner, slotField(slot), SLOT_BASE_ID + slot);
        if (raw == null || raw.isEmpty()) return List.of();

        Decoded[] perSlot = cache.decoded.computeIfAbsent(owner, k -> new Decoded[SLOTS]);
        Decoded cached = perSlot[slot];
        if (cached != null && (cached.raw() == raw || cached.raw().equals(raw))) return cached.clips();

        List<ParkedClip> clips = decode(owner, raw);
        perSlot[slot] = new Decoded(raw, clips);
        return clips;
    }

    private static List<ParkedClip> decode(hjh owner, String raw) {
        List<ParkedClip> out = new ArrayList<>();
        dfV registry;
        try {
            registry = owner.nh_().RfK();
        } catch (Throwable t) {
            note("no class registry for a track: " + t);
            return out;
        }
        int unreadable = 0;
        for (String line : raw.split("\n")) {
            if (line.isBlank()) continue;
            int tab = line.indexOf('\t');
            String key = tab < 0 ? "clips" : line.substring(0, tab);
            if (!isClipKey(key)) continue;
            String data = tab < 0 ? line : line.substring(tab + 1);
            hjh object;
            try {
                object = read(registry, data);
            } catch (Throwable t) {
                if (unreadable++ == 0) note("a parked " + key + " line didn't read: " + t);
                continue;
            }
            if (!(object instanceof fuq clip)) continue;
            ClipKind kind = classify(clip);
            if (kind == null) continue;
            String name = "";
            try {
                String shown = clip.dH_();
                if (shown != null) name = shown;
            } catch (Throwable ignored) {
            }
            double len = 0.0;
            try {
                len = clip.nRx();
            } catch (Throwable ignored) {
            }
            out.add(new ParkedClip(clip, kind, name, len, owner, key, data));
        }
        return List.copyOf(out);
    }

    /** {@code clips} (arranger clips) and {@code auto:...} automation-clip lanes; never points or cue markers. */
    private static boolean isClipKey(String key) {
        return key.equals("clips") || (key.startsWith("auto:") && !key.endsWith(":points"));
    }

    private static ClipKind classify(fuq clip) {
        if (clip instanceof aGL) return ClipKind.NOTE;
        if (clip instanceof fgE) return ClipKind.AUDIO;
        if (clip instanceof OfM) return ClipKind.AUTOMATION;
        return null;
    }

    // ---------- Staging a parked clip for dragging ----------

    /** A fresh copy of a parked clip put on its owner's timeline so Bitwig's own clip drag (PFV) can use it. */
    record Staged(Rxc clip, MAM timeline, nB3 project) {
    }

    /**
     * Decodes a fresh copy of {@code parked} and adds it to the same timeline of the same track it was parked from,
     * which is what the Arrangements mod does when it shows an arrangement, so Bitwig resolves its content the same
     * way. It's placed past the end of everything on that timeline, so it can't overlap a real clip. One Undo step.
     * Returns null when it can't be staged (the reason is logged).
     */
    static Staged stage(ParkedClip parked) {
        try {
            if (!(parked.owner() instanceof fwd track)) {
                ClipPanelHooks.log("drag: can't stage a clip parked on " + Names.simple(parked.owner().getClass()));
                return null;
            }
            MAM timeline = timelineFor(parked.owner(), parked.key());
            if (timeline == null) {
                ClipPanelHooks.log("drag: no timeline " + parked.key() + " on the clip's track now");
                return null;
            }
            nB3 project = track.bU_() == null ? null : track.bU_().cc_();
            if (project == null) {
                ClipPanelHooks.log("drag: no project for the clip's track");
                return null;
            }
            hjh object = read(parked.owner().nh_().RfK(), parked.line());
            if (!(object instanceof Rxc fresh)) {
                ClipPanelHooks.log("drag: the parked line read back as " + (object == null ? "nothing" : Names.simple(object.getClass())));
                return null;
            }
            double end = 0.0;
            for (Object o : timeline.sxw()) {
                if (o instanceof Rxc e) {
                    double t = e.nOX();
                    if (Double.isFinite(t)) end = Math.max(end, t);
                }
            }
            double stageAt = Math.ceil(end / 4.0) * 4.0 + 64.0; // a bar boundary well past the last event
            project.sxw("Clip Panel: Drag Clip", false);
            try {
                timeline.upb(fresh);
                fresh.ugg(stageAt);
            } finally {
                project.sxw(false);
            }
            ClipPanelHooks.log("drag: staged a parked " + parked.kind() + " clip at beat " + stageAt);
            return new Staged(fresh, timeline, project);
        } catch (Throwable t) {
            ClipPanelHooks.logError("drag: staging a parked clip failed", t);
            return null;
        }
    }

    /** Takes a staged copy off its timeline again (after the drag), if it's still there. One Undo step. */
    static void unstage(Staged staged) {
        if (staged == null) return;
        try {
            boolean present = false;
            for (Object o : staged.timeline().sxw()) {
                if (o == staged.clip()) {
                    present = true;
                    break;
                }
            }
            if (!present) return;
            staged.project().sxw("Clip Panel: Drag Clip", false);
            try {
                staged.timeline().sxw(staged.clip(), false);
            } finally {
                staged.project().sxw(false);
            }
        } catch (Throwable t) {
            ClipPanelHooks.logError("drag: removing a staged clip failed", t);
        }
    }

    /** The owner's timeline for a stored key: {@code clips} = the arranger lane; {@code auto:...} = that lane's clips. */
    static MAM timelineFor(hjh owner, String key) {
        if (key.equals("clips")) {
            // Windows 6.1.7: PiT.bW_() is the track's clip timeline (the Arrangements source's macOS name is bV_();
            // on Windows bV_() is the arranger lane, spA, which leads to the project instead).
            return owner instanceof fwd track && ((Object) track.bV_()) instanceof MAM timeline ? timeline : null;
        }
        if (!key.startsWith("auto:") || !(object(owner, "automation_lanes") instanceof hjh lanes)) return null;
        Map<String, Integer> repeats = new java.util.HashMap<>();
        for (Object item : list(lanes, "lanes")) {
            if (!(item instanceof hjh lane)) continue;
            String param = parameterKey(lane);
            int n = repeats.merge(param, 1, Integer::sum);
            if (key.equals("auto:" + param + "#" + n)) {
                return object(lane, "arrangement_timeline") instanceof MAM timeline ? timeline : null;
            }
        }
        return null;
    }

    /** As the Arrangements mod keys a lane: "location|name|parameter ID" from its atom_reference. */
    private static String parameterKey(hjh lane) {
        if (!(object(lane, "atom_reference") instanceof hjh atom)) return "lane";
        String name = text(atom, "atom_name");
        if (name.isEmpty()) {
            try {
                hjh parameter = atom.nh_().cyM(atom, 65);
                if (parameter != null) {
                    name = text(parameter, "short_name");
                    if (name.isEmpty()) name = text(parameter, "preset_identifier");
                }
            } catch (Throwable ignored) {
            }
        }
        String id;
        try {
            id = atom.nh_().upb(atom, 237);
        } catch (Throwable t) {
            id = null;
        }
        return text(atom, "atom_location_in_track") + "|" + name + "|" + (id == null ? "" : id);
    }

    static Object object(Object owner, String name) {
        if (!(owner instanceof hjh o)) return null;
        try {
            if (o.nh_().sxw(name) instanceof dgc field) return field.oUy(o);
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static List<?> list(Object owner, String name) {
        if (!(owner instanceof hjh o)) return List.of();
        try {
            if (o.nh_().sxw(name) instanceof dgb field) return field.oUy(o);
        } catch (Throwable ignored) {
        }
        return List.of();
    }

    private static String text(hjh owner, String name) {
        try {
            if (owner.nh_().sxw(name) instanceof dgp field) {
                String value = field.VWV(owner);
                return value == null ? "" : value;
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    // ---------- Matching parked clips to live ones ----------

    /**
     * A key for the content a clip refers to: the serialized bytes of its {@code content_timeline_reference}
     * object, which carry the referenced content's identity whether or not the reference is resolved (a parked
     * clip is detached, so its content can't be read). Null if the clip has no such reference.
     */
    static String referenceKey(Object clip) {
        try {
            if (!(object(clip, "content_timeline_reference") instanceof hjh reference)) return null;
            byte[] bytes = reference.sxw(com.bitwig.base.serial.binary.nkx.sxw(), com.bitwig.ramona.serial.Myd.oUy);
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            return Base64.getEncoder().encodeToString(md.digest(bytes));
        } catch (Throwable t) {
            return null;
        }
    }

    // ---------- Decoding (mirrors the Arrangements mod's Codec, read side only) ----------

    private static hjh read(dfV registry, String line) throws Exception {
        byte[] bytes = decodeData(line);
        if (line.startsWith(TAGGED)) {
            return registry.sxw(com.bitwig.base.serial.binary.nkx.sxw().sxw(new ByteArrayInputStream(bytes)),
                    com.bitwig.ramona.serial.Ygq.PDZ);
        }
        try {
            return registry.sxw(bytes, com.bitwig.ramona.serial.Ygq.PDZ);
        } catch (Throwable first) {
            // Compact lines written before a mod (e.g. Lock States) added a field: read with Bitwig's fields only.
            if (first instanceof Error e) throw e;
            return registry.sxw(bytes, BITWIG_FIELDS_ONLY);
        }
    }

    private static byte[] decodeData(String data) throws Exception {
        if (data.startsWith(TAGGED)) data = data.substring(1);
        if (!data.startsWith("~")) return Base64.getDecoder().decode(data);
        try (GZIPInputStream gz = new GZIPInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(data.substring(1))))) {
            return gz.readAllBytes();
        }
    }

    // ---------- Fields by serialized name ----------

    static String slotField(int slot) {
        return String.format("arrangements_slot_%02d", slot);
    }

    /**
     * A text field's value; null when the owner has no such field (mod not loaded). Tries the field by its serialized
     * name, then by ID through the schema's generic text getter ({@code dfD.MgQ(object, id)}, which is what
     * {@code dgs.byf} calls and what the Arrangements mod hooks): fields a mod adds to a schema's field list are not
     * necessarily in its name lookup.
     */
    private static String readText(hjh owner, String name, int id) {
        Throwable byName = null;
        try {
            dfU field = owner.nh_().sxw(name);
            if (field instanceof dgp text) {
                route("by name");
                return text.VWV(owner);
            }
        } catch (Throwable t) {
            byName = t;
        }
        try {
            String value = owner.nh_().upb(owner, id);
            route("by field ID");
            return value;
        } catch (Throwable byId) {
            if (!missingLogged) {
                missingLogged = true;
                ClipPanelHooks.log("Arrangements: no " + name + " field on " + Names.simple(owner.getClass())
                        + " (by name: " + (byName == null ? "not found" : byName) + "; by ID: " + byId
                        + ") — Arrangements mod not loaded?");
            }
            return null;
        }
    }

    private static volatile String lastRoute = "";
    private static volatile boolean missingLogged;

    private static void route(String how) {
        if (!how.equals(lastRoute)) {
            lastRoute = how;
            ClipPanelHooks.log("Arrangements: reading the mod's fields " + how);
        }
    }

    private static void note(String message) {
        if (problemsLogged++ < 12) ClipPanelHooks.log("Arrangements: " + message);
    }
}
