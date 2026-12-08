package dev.local.arrangements;

import bitwig.obf.MAM; // an event timeline (clips, automation points and clips, cue markers)
import bitwig.obf.fwd; // a track
import bitwig.obf.dfU; // a field descriptor
import bitwig.obf.pqI; // an audio clip's content reference
import bitwig.obf.iun; // a note clip's content reference
import bitwig.obf.dgb; // an owned list field
import bitwig.obf.dgc; // an object field (owned or a reference)
import bitwig.obf.dgp; // a text field
import bitwig.obf.Rxc; // a timed event
import bitwig.obf.wli; // the global track
import com.bitwig.ramona.core.hjh; // a document object

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The timelines an arrangement consists of, per owner, under keys that survive a reload. Everything here was found
 * in saved projects with the blueprint's bwmodule-parser and tested live in the spike (see DESIGN.md):
 *
 * - a track's clips: its arranger timeline ({@code bV_()}), key {@code clips};
 * - the global track's cue markers: {@code cue_marker_timeline}, key {@code cue};
 * - automation, on tracks and the global track (tempo, time signature): {@code automation_lanes -> lanes}; each
 *   lane's {@code arrangement_timeline} holds automation clips, its {@code outside_timeline} the points. Key
 *   {@code auto:<device>|<parameter>|<parameter ID>#<n>}, plus {@code :points} for the points.
 *
 * Never the global track's measure or beat-marker timelines: Bitwig derives them from the tempo and time-signature
 * lanes, doesn't save them, and editing them froze it.
 */
final class Timelines {
    private Timelines() {}

    /** A timeline of an owner. {@code points}: Bitwig puts a stand-in point back on it when emptied. */
    record Slot(String key, MAM timeline, boolean points) {}

    static List<Slot> of(hjh owner) {
        List<Slot> slots = new ArrayList<>();
        if (owner instanceof fwd track) add(slots, "clips", track.bV_(), false);
        if (owner instanceof wli) add(slots, "cue", object(owner, "cue_marker_timeline"), false);
        if (object(owner, "automation_lanes") instanceof hjh lanes) {
            Map<String, Integer> repeats = new HashMap<>();
            for (Object item : list(lanes, "lanes")) {
                if (!(item instanceof hjh lane)) continue;
                String param = parameterKey(lane);
                int n = repeats.merge(param, 1, Integer::sum);
                String key = "auto:" + param + "#" + n;
                Object arrangement = object(lane, "arrangement_timeline");
                add(slots, key, arrangement, false);
                if (arrangement instanceof hjh timeline) add(slots, key + ":points", object(timeline, "outside_timeline"), true);
            }
        }
        return slots;
    }

    private static void add(List<Slot> slots, String key, Object timeline, boolean points) {
        if (timeline instanceof MAM events) slots.add(new Slot(key, events, points));
    }

    static List<Rxc> events(Slot slot) {
        List<Rxc> out = new ArrayList<>();
        for (Object o : slot.timeline().sxw()) if (o instanceof Rxc event) out.add(event);
        return out;
    }

    // ---------- Lane keys ----------

    /** "Polysynth|Filter Frequency|CONTENTS/F1FREQ": what a saved lane's atom_reference records. */
    private static String parameterKey(hjh lane) {
        Object ref = object(lane, "atom_reference");
        if (!(ref instanceof hjh atom)) return "lane";
        String name = text(atom, "atom_name");
        if (name.isEmpty()) {
            // A send's lane can be saved with an empty atom_name (its name comes from the target track); its
            // parameter object (field #65) keeps short_name ("Delay+") and preset_identifier ("AMOUNT").
            try {
                hjh parameter = atom.nh_().cyM(atom, 65);
                if (parameter != null) {
                    name = text(parameter, "short_name");
                    if (name.isEmpty()) name = text(parameter, "preset_identifier");
                }
            } catch (Throwable t) {
                Fields.MOD.log("reading a lane's parameter failed: " + t);
            }
        }
        return text(atom, "atom_location_in_track") + "|" + name + "|" + textById(atom, 237);
    }

    // ---------- Clip contents ----------

    /**
     * A clip doesn't own its content: it refers to it ({@code content_timeline_reference}), and the track owns
     * every content in {@code clip_content_timelines -> timelines}. Taking a clip off the timeline leaves its content
     * there (spike: 193 clips, 363 contents). This removes the contents of the given parked clips that no clip left on
     * the track uses, arranger or launcher. Returns the list's old value for rollback, or null if nothing changed.
     */
    static Runnable dropContents(fwd track, List<Rxc> parked) {
        Object container = object(track, "clip_content_timelines");
        if (!(container instanceof hjh contents)) { cleanupNote("no content container (" + kind(container) + ")"); return null; }
        dfU field = contents.nh_().sxw("timelines");
        if (!(field instanceof dgb timelines)) { cleanupNote("no content list (" + kind(field) + ")"); return null; }
        Set<Object> candidates = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Rxc clip : parked) {
            Object content = entry(object(clip, "content_timeline_reference"));
            if (content != null) candidates.add(content);
        }
        if (candidates.isEmpty()) { cleanupNote(parked.size() + " parked clip(s) gave no content reference (" + kind(parked.get(0)) + ")"); return null; }
        int found = candidates.size();
        Set<Object> inUse = contentsInUse(track);
        candidates.removeAll(inUse);
        List<?> before = new ArrayList<>(timelines.oUy(contents));
        if (candidates.isEmpty()) { cleanupNote(found + " content(s), all still in use (" + inUse.size() + " in use, " + before.size() + " on the track)"); return null; }
        List<Object> after = new ArrayList<>();
        for (Object item : before) if (!candidates.contains(item)) after.add(item);
        if (after.size() == before.size()) {
            cleanupNote(candidates.size() + " unused content(s) not found in the track's list of " + before.size()
                    + " (" + kind(candidates.iterator().next()) + " vs " + (before.isEmpty() ? "nothing" : kind(before.get(0))) + ")");
            return null;
        }
        timelines.sxw(contents, after);
        Fields.MOD.log("dropped " + (before.size() - after.size()) + " unused clip content(s) of a track");
        return () -> timelines.sxw(contents, before);
    }

    /**
     * The track's content entry a clip's content reference points to: a note clip's reference ({@code YyC}) gives
     * its {@code xdF} entry, an audio clip's ({@code SdX}) its {@code Epk} entry. Anything else is returned as it is.
     */
    static Object entry(Object reference) {
        try {
            if (reference instanceof iun note) return note.cAX();
            if (reference instanceof pqI audio) return audio.cAX();
        } catch (Throwable t) {
            cleanupNote("reading a content reference failed: " + t);
        }
        return reference;
    }

    /** How many of these clips have no content entry on the track: a clip that came back empty. */
    static int withoutContent(fwd track, List<Rxc> clips) {
        Object container = object(track, "clip_content_timelines");
        if (!(container instanceof hjh contents) || !(contents.nh_().sxw("timelines") instanceof dgb timelines)) return 0;
        Set<Object> entries = Collections.newSetFromMap(new IdentityHashMap<>());
        entries.addAll(timelines.oUy(contents));
        int missing = 0;
        for (Rxc clip : clips) {
            Object reference = object(clip, "content_timeline_reference");
            if (reference == null) continue; // not a clip with content (no reference field)
            Object e = entry(reference);
            if (e == null || (e != reference && !entries.contains(e))) missing++;
        }
        return missing;
    }

    private static int cleanupNotes;

    /** Why a cleanup didn't happen: logged a few times per session, to find out without flooding the log. */
    private static void cleanupNote(String why) {
        if (cleanupNotes++ < 12) Fields.MOD.log("clip-content cleanup skipped: " + why);
    }

    private static String kind(Object o) { return Names.of(o); }

    /** The contents the track's remaining clips use: arranger clips and launcher clips. */
    private static Set<Object> contentsInUse(fwd track) {
        Set<Object> used = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Object o : track.bV_().sxw()) {
            Object content = entry(object(o, "content_timeline_reference"));
            if (content != null) used.add(content);
        }
        if (object(track, "main_note_clip_lane") instanceof hjh lane && object(lane, "launcher_slots") instanceof hjh launcher) {
            for (Object slot : list(launcher, "slots")) {
                Object clip = object(slot, "clip");
                Object content = entry(object(clip, "content_timeline_reference"));
                if (content != null) used.add(content);
            }
        }
        return used;
    }

    // ---------- Fields by name ----------

    /** The value of an object field (owned or a reference), found by its serialized name. */
    static Object object(Object owner, String name) {
        if (!(owner instanceof hjh o)) return null;
        try {
            if (o.nh_().sxw(name) instanceof dgc field) return field.oUy(o);
        } catch (Throwable t) {
            Fields.MOD.log("reading " + name + " failed: " + t);
        }
        return null;
    }

    /** The items of a list field, found by its serialized name. */
    static List<?> list(Object owner, String name) {
        if (!(owner instanceof hjh o)) return List.of();
        try {
            if (o.nh_().sxw(name) instanceof dgb field) return field.oUy(o);
        } catch (Throwable t) {
            Fields.MOD.log("reading " + name + " failed: " + t);
        }
        return List.of();
    }

    static String text(hjh owner, String name) {
        try {
            if (owner.nh_().sxw(name) instanceof dgp field) {
                String value = field.VWV(owner);
                return value == null ? "" : value;
            }
        } catch (Throwable t) {
            Fields.MOD.log("reading " + name + " failed: " + t);
        }
        return "";
    }

    /** A text field read by its ID through the schema's generic getter (no name known for field 237). */
    private static String textById(hjh owner, int id) {
        try {
            String value = owner.nh_().upb(owner, id);
            return value == null ? "" : value;
        } catch (Throwable t) {
            return "";
        }
    }
}
