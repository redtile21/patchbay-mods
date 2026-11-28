package dev.local.arrangementsspike;

import bitwig.obf.PiG; // an event timeline (clips, automation, cue markers, measures)
import bitwig.obf.PiT; // a track
import bitwig.obf.dfZ; // a field descriptor
import bitwig.obf.dga; // Bitwig's class registry: reads objects back from bytes
import bitwig.obf.dgf; // an owned list field
import bitwig.obf.dgg; // an owned object field
import bitwig.obf.dgs; // a text field descriptor
import bitwig.obf.gZu; // a timed event
import bitwig.obf.spA; // an arranger lane
import bitwig.obf.yrG; // the global track (tempo, time signature, cue markers)
import bml.notifications.Notifications;
import com.bitwig.flt.document.core.master.CmH; // the project, which opens and closes Undo steps
import com.bitwig.ramona.core.ytz; // a document object
import com.bitwig.ramona.serial.VcC; // read options
import com.bitwig.ramona.serial.qAF; // write options

import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Park: every event of the owner's timelines is written with Bitwig's own serializer (the persistent fields, as a
 * project save writes them) into the owner's hidden field, one "key TAB Base64" line each, and taken off its
 * timeline. Unpark reads each line back into a new event and puts it on the timeline its key names. One Undo step
 * each. The owner is a track (its clips and automation lanes) or the global track (its tempo and other transport
 * automation, cue markers, time-signature measures and beat markers).
 */
final class Parking {
    private Parking() {}

    /** A timeline of the owner, under a key that finds it again after a reload. */
    private record Slot(String key, PiG timeline, boolean keepFirst) {}

    // ---------- Actions ----------

    static void parkTracks(List<Object> tracks) {
        for (Object o : tracks) { PiT track = track(o); if (track != null) park(track, track.bU_().cc_(), "track"); } // a group gives its channel track
    }

    static void unparkTracks(List<Object> tracks) {
        for (Object o : tracks) { PiT track = track(o); if (track != null) unpark(track, track.bU_().cc_(), "track"); } // a group gives its channel track
    }

    static void reportTracks(List<Object> tracks) {
        for (Object o : tracks) { PiT track = track(o); if (track != null) report(track, "track"); } // a group gives its channel track
    }

    static void parkGlobal(List<Object> tracks) {
        CmH project = project(tracks);
        if (project != null) park(project.jPe(), project, "global track");
    }

    static void unparkGlobal(List<Object> tracks) {
        CmH project = project(tracks);
        if (project != null) unpark(project.jPe(), project, "global track");
    }

    static void dumpTracks(List<Object> tracks) {
        for (Object o : tracks) { PiT track = track(o); if (track != null) dump(track, "track"); } // a group gives its channel track
    }

    static void dumpGlobal(List<Object> tracks) {
        CmH project = project(tracks);
        if (project != null) dump(project.jPe(), "global track");
    }

    static void reportGlobal(List<Object> tracks) {
        CmH project = project(tracks);
        if (project != null) report(project.jPe(), "global track");
    }

    private static CmH project(List<Object> tracks) {
        for (Object o : tracks) { PiT track = track(o); if (track != null) return track.bU_().cc_(); }
        Notifications.toast("Arrangements Spike: select a track of the project first");
        return null;
    }

    // ---------- The owner's timelines ----------

    private static List<Slot> slots(ytz owner) {
        List<Slot> slots = new ArrayList<>();
        if (owner instanceof PiT track) add(slots, "clips", track.bV_(), false);
        if (owner instanceof yrG) {
            add(slots, "cue", object(owner, "cue_marker_timeline"), false);
            // Not arranger_measure_timeline (time signatures) or beat_marker_timeline: they make up the tempo map,
            // and restoring their events one by one froze Bitwig's timeline drawing (dev.2, 2026-11-27).
        }
        // Arranger automation (on the global track, the transport lanes: tempo and the like). Read from a saved
        // project (arange 2, 2026-11-27): automation_lanes.lanes holds references to the lanes; each lane's
        // arrangement_timeline holds automation clips in its own events, and the points drawn outside clips
        // in its outside_timeline.
        Object lanes = object(owner, "automation_lanes");
        if (lanes instanceof ytz lanesObject) {
            Map<String, Integer> seenKeys = new java.util.HashMap<>();
            for (Object item : list(lanesObject, "lanes")) {
                if (!(item instanceof ytz lane)) continue;
                // The lane's internal ID changes on reload (457 -> 470, dev.5), so key it by its parameter:
                // device location, parameter name and parameter ID, plus a count for repeats.
                String param = parameterKey(lane);
                int n = seenKeys.merge(param, 1, Integer::sum);
                String key = "auto:" + param + "#" + n;
                Object arrangement = object(lane, "arrangement_timeline");
                add(slots, key, arrangement, false);
                if (arrangement instanceof ytz timeline) add(slots, key + ":points", object(timeline, "outside_timeline"), false);
            }
        } else {
            Spike.MOD.log("no automation_lanes on " + owner.getClass().getName() + ": " + lanes);
        }
        return slots;
    }

    /** "Polysynth|Filter Frequency|CONTENTS/F1FREQ": what a saved lane's atom_reference records. */
    private static String parameterKey(ytz lane) {
        Object ref = object(lane, "atom_reference");
        if (!(ref instanceof ytz atom)) return "lane" + lane.EN1();
        String name = text(atom, "atom_name");
        if (name.isEmpty()) {
            // A send's lane can be saved with an empty atom_name (its name comes from the target track); its
            // parameter object (field #65) keeps short_name ("Delay+") and preset_identifier ("AMOUNT").
            try {
                ytz parameter = atom.nh_().unz(atom, 65);
                if (parameter != null) {
                    name = text(parameter, "short_name");
                    if (name.isEmpty()) name = text(parameter, "preset_identifier");
                }
            } catch (Throwable t) {
                Spike.MOD.log("reading the lane's parameter failed: " + t);
            }
        }
        return text(atom, "atom_location_in_track") + "|" + name + "|" + textById(atom, 237);
    }

    private static String text(ytz owner, String name) {
        try {
            if (owner.nh_().beI(name) instanceof dgs field) return field.byf(owner);
        } catch (Throwable t) {
            Spike.MOD.log("reading " + name + " failed: " + t);
        }
        return "";
    }

    /** A text field read by its ID through the schema's generic getter (no name known for field 237). */
    private static String textById(ytz owner, int id) {
        try {
            String value = owner.nh_().MgQ(owner, id);
            return value == null ? "" : value;
        } catch (Throwable t) {
            return "";
        }
    }

    /** A timeline found by the walk, with the field path from the owner. */
    private record Found(String path, PiG timeline) {}

    private static boolean automation(String path) {
        if (path.contains("measure_timeline") || path.contains("beat_marker")) return false; // the tempo map
        return path.contains("automation") || path.contains("clip_content_timelines");
    }

    /** Logs every timeline the owner owns, with its event count and whether Park takes it. */
    static void dump(ytz owner, String label) {
        List<Found> found = new ArrayList<>();
        walk(owner, "", 0, found, java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>()));
        StringBuilder sb = new StringBuilder("timelines of the " + label + " (" + found.size() + "):");
        for (Found f : found) {
            sb.append("\n  ").append(f.path()).append("  ").append(f.timeline().getClass().getName())
              .append("  events=").append(f.timeline().beI().size())
              .append(automation(f.path()) ? "  [parked by Park]" : "");
        }
        Spike.MOD.log(sb.toString());
        Notifications.toast("Arrangements Spike: " + found.size() + " timeline(s) of the " + label + " written to the log");
    }

    /**
     * Walks the fields of what the object owns (children whose parent is the object), stopping at timelines so
     * it never reaches into clips' contents. Devices, launcher clips and preview or deleted-event data are skipped.
     */
    private static void walk(ytz object, String path, int depth, List<Found> out, java.util.Set<Object> seen) {
        if (depth > 8 || !seen.add(object)) return;
        List<?> fields;
        try { fields = object.nh_().GaZ(); } catch (Throwable t) { return; }
        for (Object f : fields) {
            if (!(f instanceof dfZ field)) continue;
            String name;
            try { name = field.PfH(); } catch (Throwable t) { continue; }
            if (name == null || name.startsWith("preview") || name.startsWith("obliterated") || name.contains("launcher")
                    || name.equals("device_chain") || name.equals("recorder")) continue;
            try {
                if (field instanceof dgg owned) {
                    visit(object, owned.sCA(object), path + "/" + name, depth, out, seen);
                } else if (field instanceof dgf owned) {
                    List<?> items = owned.sCA(object);
                    for (int i = 0; i < items.size(); i++) visit(object, items.get(i), path + "/" + name + "[" + i + "]", depth, out, seen);
                }
            } catch (Throwable t) {
                Spike.MOD.log("walk " + path + "/" + name + " failed: " + t);
            }
        }
    }

    private static void visit(ytz parent, Object child, String path, int depth, List<Found> out, java.util.Set<Object> seen) {
        if (!(child instanceof ytz c) || c.K_() != parent) return; // only what the parent owns
        if (c instanceof PiG timeline) out.add(new Found(path, timeline));
        else walk(c, path, depth + 1, out, seen);
    }

    private static void add(List<Slot> slots, String key, Object timeline, boolean keepFirst) {
        if (timeline instanceof PiG events) slots.add(new Slot(key, events, keepFirst));
        else Spike.MOD.log("slot " + key + ": not a timeline: " + (timeline == null ? "null" : timeline.getClass().getName()));
    }

    /** The value of an owned object field, found by its serialized name. */
    private static Object object(ytz owner, String name) {
        try {
            dfZ field = owner.nh_().beI(name);
            if (field instanceof dgg owned) return owned.sCA(owner);
            Spike.MOD.log(owner.getClass().getName() + "." + name + " is " + (field == null ? "missing" : field.getClass().getName()));
        } catch (Throwable t) {
            Spike.MOD.log("reading " + name + " failed", t);
        }
        return null;
    }

    /** The items of an owned list field, found by its serialized name. */
    private static List<?> list(ytz owner, String name) {
        try {
            dfZ field = owner.nh_().beI(name);
            if (field instanceof dgf owned) return owned.sCA(owner);
            Spike.MOD.log(owner.getClass().getName() + "." + name + " is " + (field == null ? "missing" : field.getClass().getName()));
        } catch (Throwable t) {
            Spike.MOD.log("reading " + name + " failed", t);
        }
        return List.of();
    }

    private static List<gZu> events(Slot slot) {
        List<gZu> out = new ArrayList<>();
        for (Object o : slot.timeline().beI()) if (o instanceof gZu event) out.add(event);
        if (slot.keepFirst() && !out.isEmpty()) out.remove(0);
        return out;
    }

    // ---------- Park and unpark ----------

    /** What parking or unparking one owner will do, worked out before anything changes. */
    private static final class Plan {
        final ytz owner;
        String newValue;
        final List<Slot> slots = new ArrayList<>();
        final List<List<gZu>> events = new ArrayList<>();
        int count;
        long rawBytes;
        int unmatched;
        Plan(ytz owner) { this.owner = owner; }
    }

    private static void park(ytz owner, CmH project, String label) { parkMany(List.of(owner), project, label); }

    private static void unpark(ytz owner, CmH project, String label) { unparkMany(List.of(owner), project, label); }

    /** Parks every owner in one Undo step. Serializing happens first; nothing changes if it fails. */
    static void parkMany(List<? extends ytz> owners, CmH project, String label) {
        try {
            long t0 = System.nanoTime();
            List<Plan> plans = new ArrayList<>();
            java.util.Set<String> samples = new java.util.TreeSet<>();
            int count = 0; long raw = 0; long stored = 0;
            for (ytz owner : owners) {
                Plan plan = new Plan(owner);
                Map<String, List<String>> data = parse(property().byf(owner));
                for (Slot slot : slots(owner)) {
                    List<gZu> events = events(slot);
                    if (events.isEmpty()) continue;
                    for (gZu event : events) {
                        byte[] bytes = event.MgQ(qAF.sCA); // persistent fields, as a project save writes them
                        plan.rawBytes += bytes.length;
                        samples.addAll(samplePaths(bytes));
                        data.computeIfAbsent(slot.key(), k -> new ArrayList<>()).add(encode(bytes));
                    }
                    plan.slots.add(slot);
                    plan.events.add(events);
                    plan.count += events.size();
                }
                plan.newValue = format(data);
                if (plan.count > 0) plans.add(plan);
                count += plan.count; raw += plan.rawBytes; stored += plan.newValue.length();
            }
            long t1 = System.nanoTime();
            if (count == 0) {
                Notifications.toast("Arrangements Spike: nothing to park on the " + label);
                return;
            }
            project.beI("Park " + label, false);
            try {
                for (Plan plan : plans) {
                    property().beI(plan.owner, plan.newValue); // the tracked setter: recorded for Undo
                    for (int i = 0; i < plan.slots.size(); i++) {
                        for (gZu event : plan.events.get(i)) plan.slots.get(i).timeline().beI(event, false); // off the timeline
                    }
                }
            } finally {
                project.beI(false);
            }
            long t2 = System.nanoTime();
            String summary = String.format("parked %d event(s) on %d of %d owner(s) of the %s: %,d bytes raw, %,d characters stored, "
                    + "serialize %d ms, apply %d ms", count, plans.size(), owners.size(), label, raw, stored,
                    (t1 - t0) / 1_000_000, (t2 - t1) / 1_000_000);
            Spike.MOD.log(summary + (samples.isEmpty() ? "" : "; samples referenced by parked data: " + samples));
            Notifications.toast("Arrangements Spike: " + summary);
        } catch (Throwable t) {
            Spike.MOD.log("park " + label + " failed", t);
            Notifications.toast("Arrangements Spike: Park failed (see the log)");
        }
    }

    /** Unparks every owner in one Undo step. Reading back happens first; nothing changes if it fails. */
    static void unparkMany(List<? extends ytz> owners, CmH project, String label) {
        try {
            long t0 = System.nanoTime();
            List<Plan> plans = new ArrayList<>();
            int count = 0; int unmatched = 0;
            for (ytz owner : owners) {
                Map<String, List<String>> data = parse(property().byf(owner));
                if (data.isEmpty()) continue;
                Plan plan = new Plan(owner);
                Map<String, Slot> byKey = new LinkedHashMap<>();
                for (Slot slot : slots(owner)) byKey.put(slot.key(), slot);
                // Rescue data parked by dev.5 under an internal lane ID ("auto:457:points").
                List<String> oldKeys = data.keySet().stream().filter(k -> k.matches("auto:\\d+:points")).toList();
                List<String> freeLanes = byKey.keySet().stream().filter(k -> k.endsWith(":points") && !data.containsKey(k)).toList();
                if (oldKeys.size() == 1 && freeLanes.size() == 1) data.put(freeLanes.get(0), data.remove(oldKeys.get(0)));
                dga registry = owner.nh_().sUk();
                Map<String, List<String>> kept = new LinkedHashMap<>();
                for (Map.Entry<String, List<String>> entry : data.entrySet()) {
                    Slot slot = byKey.get(entry.getKey());
                    if (slot == null) {
                        kept.put(entry.getKey(), entry.getValue());
                        plan.unmatched++;
                        Spike.MOD.log("unpark: no timeline " + entry.getKey() + " now; keeping " + entry.getValue().size() + " event(s) parked");
                        continue;
                    }
                    List<gZu> read = new ArrayList<>();
                    for (String line : entry.getValue()) {
                        ytz object = registry.beI(decode(line), VcC.Gef);
                        if (object instanceof gZu event) read.add(event);
                        else Spike.MOD.log("unpark: read " + (object == null ? "null" : object.getClass().getName()) + ", not an event");
                    }
                    plan.slots.add(slot);
                    plan.events.add(read);
                    plan.count += read.size();
                }
                plan.newValue = format(kept);
                plans.add(plan);
                count += plan.count; unmatched += plan.unmatched;
            }
            long t1 = System.nanoTime();
            if (plans.isEmpty()) {
                Notifications.toast("Arrangements Spike: nothing parked on the " + label);
                return;
            }
            project.beI("Unpark " + label, false);
            try {
                for (Plan plan : plans) {
                    for (int i = 0; i < plan.slots.size(); i++) {
                        Slot slot = plan.slots.get(i);
                        if (slot.key().endsWith(":points")) {
                            // Bitwig puts a stand-in point back on an emptied lane: replace it, don't add to it.
                            for (gZu event : events(slot)) slot.timeline().beI(event, false);
                        }
                        for (gZu event : plan.events.get(i)) slot.timeline().MgQ(event); // back on the timeline
                    }
                    property().beI(plan.owner, plan.newValue);
                }
            } finally {
                project.beI(false);
            }
            long t2 = System.nanoTime();
            String summary = String.format("unparked %d event(s) on %d owner(s) of the %s, %d key(s) kept unmatched, "
                    + "read %d ms, apply %d ms", count, plans.size(), label, unmatched, (t1 - t0) / 1_000_000, (t2 - t1) / 1_000_000);
            Spike.MOD.log(summary);
            Notifications.toast("Arrangements Spike: " + summary);
        } catch (Throwable t) {
            Spike.MOD.log("unpark " + label + " failed", t);
            Notifications.toast("Arrangements Spike: Unpark failed (see the log)");
        }
    }

    // ---------- Whole project ----------

    /** Every track of the project (with group channels, effect tracks and the master), then the global track. */
    static List<ytz> allOwners(CmH project) {
        List<ytz> owners = new ArrayList<>();
        java.util.Set<Object> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        Map<String, Integer> sources = new LinkedHashMap<>();
        java.util.function.BiConsumer<String, Object> take = (source, node) -> {
            PiT track = track(node);
            if (track != null && seen.add(track)) {
                owners.add(track);
                sources.merge(source, 1, Integer::sum);
            }
        };
        // The project's own walk yields track-tree nodes and lanes; ocs() gives a node's actual track.
        try (java.util.stream.Stream<?> nodes = project.y3f(true)) { nodes.forEach(n -> take.accept("walk", n)); }
        catch (Throwable t) { Spike.MOD.log("project walk failed: " + t); }
        for (com.bitwig.flt.document.core.master.GJy tree : new com.bitwig.flt.document.core.master.GJy[] { project.svk(), project.mum() }) {
            if (tree == null) continue;
            try (java.util.stream.Stream<?> nodes = tree.ogS(true)) { nodes.forEach(n -> take.accept("tree", n)); }
            catch (Throwable t) { Spike.MOD.log("tree walk failed: " + t); }
        }
        try { take.accept("project track", project.YuE()); } catch (Throwable t) { Spike.MOD.log("project track failed: " + t); }
        yrG global = project.jPe();
        if (global != null && seen.add(global)) owners.add(global);
        Spike.MOD.log("whole project: " + owners.size() + " owner(s) " + sources + (global != null ? " + global track" : ""));
        return owners;
    }

    /** The track behind a selection or tree node: a track itself, or a node's track (a group's channel). */
    static PiT track(Object node) {
        if (node instanceof PiT track) return track;
        if (node instanceof spA lane) {
            try { return track(lane.HGy()); } catch (Throwable t) { return null; }
        }
        if (node instanceof com.bitwig.flt.document.core.master.sJU treeNode) {
            try { return treeNode.ocs(); } catch (Throwable t) { return null; }
        }
        return null;
    }

    static void parkAll(List<Object> tracks) {
        CmH project = project(tracks);
        if (project == null) return;
        List<ytz> owners = allOwners(project);
        Spike.MOD.log("park all: " + owners.size() + " owner(s)");
        parkMany(owners, project, "project");
    }

    static void unparkAll(List<Object> tracks) {
        CmH project = project(tracks);
        if (project != null) unparkMany(allOwners(project), project, "project");
    }

    static void reportAll(List<Object> tracks) {
        CmH project = project(tracks);
        if (project == null) return;
        List<ytz> owners = allOwners(project);
        int live = 0, parked = 0, parkedOwners = 0; long chars = 0;
        java.util.Set<String> samples = new java.util.TreeSet<>();
        for (ytz owner : owners) {
            String value = property().byf(owner);
            Map<String, List<String>> data = parse(value);
            for (Slot slot : slots(owner)) live += slot.timeline().beI().size();
            int n = data.values().stream().mapToInt(List::size).sum();
            parked += n; chars += value.length();
            if (n > 0) parkedOwners++;
            for (List<String> lines : data.values()) for (String line : lines) samples.addAll(samplePaths(decode(line)));
        }
        String text = String.format("project: %d owner(s), %d event(s) live, %d parked on %d owner(s), %,d characters stored, "
                + "%d sample file(s) referenced by parked data", owners.size(), live, parked, parkedOwners, chars, samples.size());
        Spike.MOD.log(text + (samples.isEmpty() ? "" : ": " + samples));
        Notifications.toast("Arrangements Spike: " + text);
    }

    // ---------- Encoding and samples ----------

    /** "~" + Base64 of gzip ("~" is not a Base64 character, so older plain-Base64 lines still read). */
    private static String encode(byte[] bytes) {
        try {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(bytes.length / 3 + 16);
            try (java.util.zip.GZIPOutputStream gz = new java.util.zip.GZIPOutputStream(out)) { gz.write(bytes); }
            return "~" + Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] decode(String line) {
        if (!line.startsWith("~")) return Base64.getDecoder().decode(line);
        try (java.util.zip.GZIPInputStream gz = new java.util.zip.GZIPInputStream(
                new java.io.ByteArrayInputStream(Base64.getDecoder().decode(line.substring(1))))) {
            return gz.readAllBytes();
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final java.util.regex.Pattern SAMPLE = java.util.regex.Pattern.compile(
            "(?:samples/|recordings/|/Users/|/Volumes/)[\\x20-\\x7e]{1,240}?\\.(?i:wav|aiff?|flac|mp3|ogg|wv)");

    /** File paths in serialized data: Bitwig writes a sample reference's name and project-relative path as text. */
    private static List<String> samplePaths(byte[] bytes) {
        List<String> out = new ArrayList<>();
        java.util.regex.Matcher m = SAMPLE.matcher(new String(bytes, java.nio.charset.StandardCharsets.ISO_8859_1));
        while (m.find()) out.add(m.group());
        return out;
    }

    private static void report(ytz owner, String label) {
        try {
            Map<String, List<String>> data = parse(property().byf(owner));
            StringBuilder msg = new StringBuilder();
            for (Slot slot : slots(owner)) {
                int parked = data.getOrDefault(slot.key(), List.of()).size();
                int live = slot.timeline().beI().size();
                if (live > 0 || parked > 0) msg.append(slot.key()).append(' ').append(live).append('/').append(parked).append("  ");
            }
            String text = label + " (key live/parked): " + (msg.length() == 0 ? "empty" : msg.toString().trim());
            Spike.MOD.log(text);
            Notifications.toast("Arrangements Spike: " + text);
        } catch (Throwable t) {
            Spike.MOD.log("report failed", t);
        }
    }

    // ---------- The stored text ----------

    /** "key TAB base64" per line. A line without a key (the first spike's format) is a clip. */
    private static Map<String, List<String>> parse(String text) {
        Map<String, List<String>> data = new LinkedHashMap<>();
        for (String line : text.split("\n")) {
            if (line.isBlank()) continue;
            int tab = line.indexOf('\t');
            String key = tab < 0 ? "clips" : line.substring(0, tab);
            data.computeIfAbsent(key, k -> new ArrayList<>()).add(tab < 0 ? line : line.substring(tab + 1));
        }
        return data;
    }

    private static String format(Map<String, List<String>> data) {
        StringBuilder out = new StringBuilder();
        for (Map.Entry<String, List<String>> entry : data.entrySet()) {
            for (String value : entry.getValue()) {
                if (out.length() > 0) out.append('\n');
                out.append(entry.getKey()).append('\t').append(value);
            }
        }
        return out.toString();
    }

    private static dgs property() {
        dgs p = Spike.property();
        if (p == null) throw new IllegalStateException("the parked field was not declared; restart Bitwig with the mod on");
        return p;
    }
}
