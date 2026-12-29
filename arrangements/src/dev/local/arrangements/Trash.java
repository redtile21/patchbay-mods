package dev.local.arrangements;

import bitwig.obf.fwd;
import bitwig.obf.pqI; // an audio clip's content reference
import bitwig.obf.kDX; // a track, as the track tree creates it
import bitwig.obf.iun; // a note clip's content reference
import bitwig.obf.aCy; // an open project
import bitwig.obf.fB;  // a track kind: beI instrument, Gef audio, sCA hybrid
import com.bitwig.flt.document.core.iface.esF; // a project's document model
import com.bitwig.flt.document.core.iface.LI; // a track container
import com.bitwig.flt.document.core.master.tTS; // the project's track tree
import com.bitwig.ramona.serial.Ygq; // read options
import bitwig.obf.Rxc; // a timed event
import bitwig.obf.wli; // the global track
import com.bitwig.flt.document.core.master.nB3;
import com.bitwig.ramona.core.hjh;
import com.bitwig.ramona.serial.Myd; // write options

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * {@code <Project>.arrangements-trash}, next to the project: what would otherwise be lost for good, kept 30 days.
 * <ul>
 * <li>A deleted arrangement, with everything it had on every track.</li>
 * <li>A deleted track's content in the arrangements that weren't showing: found on save, by comparing the project
 *     with the previous backup (content isn't lost before a save: Undo brings the track back until then).</li>
 * </ul>
 * <pre>
 * arrangements-trash 1
 * entry &lt;epoch ms&gt; TAB &lt;arrangement|track&gt; TAB &lt;title&gt;
 * color ff7f19                          (a deleted track's, since 0.5.4; older versions skip the line)
 * part &lt;track uuid or "-" or "global"&gt; TAB &lt;track name&gt; TAB &lt;arrangement name&gt;
 * TAB &lt;key TAB data&gt;
 * </pre>
 */
final class Trash {
    private Trash() {}

    static final String HEADER = "arrangements-trash 1";
    private static final Duration KEPT = Duration.ofDays(30);

    record Part(String ownerId, String ownerName, String arrangement, String data) {}
    record Entry(long time, String kind, String title, String color, List<Part> parts) {
        Entry(long time, String kind, String title, List<Part> parts) { this(time, kind, title, "", parts); }
        int items() { int n = 0; for (Part p : parts) n += Codec.count(Codec.parse(p.data())); return n; }
    }

    static File fileFor(File project) {
        File backup = Backup.fileFor(project);
        return new File(backup.getParentFile(), backup.getName() + "-trash");
    }

    // ---------- Reading and writing ----------

    static List<Entry> read(File trash) throws IOException {
        List<Entry> entries = new ArrayList<>();
        if (!trash.isFile()) return entries;
        List<String> lines = Files.readAllLines(trash.toPath(), StandardCharsets.UTF_8);
        if (lines.isEmpty() || !lines.get(0).startsWith("arrangements-trash ")) throw new IOException("not an arrangements trash file");
        Entry entry = null;
        String[] part = null;
        StringBuilder data = null;
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.startsWith("\t")) {
                if (data != null) { if (data.length() > 0) data.append('\n'); data.append(line.substring(1)); }
                continue;
            }
            if (entry != null && part != null) entry.parts().add(new Part(part[0], part[1], part[2], data.toString()));
            part = null;
            data = null;
            if (line.startsWith("entry ")) {
                String[] f = line.substring(6).split("\t", 3);
                entry = new Entry(Long.parseLong(f[0]), f[1], f.length > 2 ? f[2] : "", new ArrayList<>());
                entries.add(entry);
            } else if (line.startsWith("color ") && entry != null) {
                entry = new Entry(entry.time(), entry.kind(), entry.title(), line.substring(6).trim(), entry.parts());
                entries.set(entries.size() - 1, entry);
            } else if (line.startsWith("part ") && entry != null) {
                String[] f = line.substring(5).split("\t", 3);
                part = new String[] { f[0], f.length > 1 ? f[1] : "", f.length > 2 ? f[2] : "" };
                data = new StringBuilder();
            }
        }
        if (entry != null && part != null) entry.parts().add(new Part(part[0], part[1], part[2], data.toString()));
        return entries;
    }

    /** Writes the trash, dropping entries older than 30 days; an empty trash deletes the file. */
    static void write(File trash, List<Entry> entries) throws IOException {
        long cutoff = Instant.now().minus(KEPT).toEpochMilli();
        StringBuilder out = new StringBuilder(HEADER).append('\n');
        int kept = 0;
        for (Entry e : entries) {
            if (e.time() < cutoff) continue;
            kept++;
            out.append("entry ").append(e.time()).append('\t').append(e.kind()).append('\t').append(clean(e.title())).append('\n');
            if (!e.color().isEmpty()) out.append("color ").append(e.color()).append('\n');
            for (Part p : e.parts()) {
                out.append("part ").append(p.ownerId()).append('\t').append(clean(p.ownerName())).append('\t')
                   .append(clean(p.arrangement())).append('\n');
                for (String line : p.data().split("\n", -1)) out.append('\t').append(line).append('\n');
            }
        }
        if (kept == 0) { Files.deleteIfExists(trash.toPath()); return; }
        File temp = new File(trash.getParentFile(), trash.getName() + ".tmp");
        Files.writeString(temp.toPath(), out.toString(), StandardCharsets.UTF_8);
        Replace.file(temp, trash);
    }

    /** From the UI thread and from the backup's: one at a time, so neither loses the other's entry. */
    static synchronized void add(File project, Entry entry) throws IOException {
        File trash = fileFor(project);
        List<Entry> entries = read(trash);
        entries.add(entry);
        write(trash, entries);
        Fields.MOD.log("trash: kept " + entry.kind() + " \"" + entry.title() + "\" (" + entry.items() + " item(s)) in " + trash);
    }

    private static String clean(String s) { return s == null ? "" : s.replaceAll("[\\t\\r\\n]", " "); }

    // ---------- Filling it ----------

    /**
     * Keeps the active arrangement, about to be deleted: everything on the timelines plus what was unplaced in its
     * slot.
     */
    static Kept keepArrangement(nB3 project, Index index) {
        try {
            aCy open = Owners.openOf(project);
            if (open == null) throw new IllegalStateException("the open project wasn't found");
            File file = Owners.file(open);
            if (file == null) return Kept.UNSAVED;
            Index.Arrangement active = index.active();
            Map<hjh, String> ids = Owners.ids(project);
            List<Part> parts = new ArrayList<>();
            for (hjh owner : Owners.all(project)) {
                Map<String, List<String>> data = Codec.parse(Fields.slot(active.slot()).VWV(owner));
                for (Timelines.Slot s : Timelines.of(owner)) {
                    for (Rxc event : Timelines.events(s)) {
                        data.computeIfAbsent(s.key(), k -> new ArrayList<>()).add(Codec.write(event));
                    }
                }
                if (data.isEmpty()) continue;
                parts.add(new Part(idOf(owner, ids), Owners.label(owner), active.name(), Codec.format(data)));
            }
            add(file, new Entry(System.currentTimeMillis(), "arrangement", active.name(), parts));
            return Kept.KEPT;
        } catch (Throwable t) {
            Fields.MOD.log("keeping the deleted arrangement in the trash failed", t);
            return Kept.FAILED;
        }
    }

    /** UNSAVED: the project was never saved, so there's no folder for a trash yet. */
    enum Kept { KEPT, UNSAVED, FAILED }

    /**
     * On save: tracks in the previous backup that are gone now. Each goes to the trash whole (devices, settings,
     * timeline and stored arrangements, as of the previous save) with the arrangement list of that time, so Restore
     * Deleted Track can bring it back as it was. Tracks without a saved identity can't be told apart and are skipped.
     * {@code present}: the identities of the tracks in the project. Runs on the backup's thread. False when a track
     * couldn't be written to the trash.
     */
    static boolean keepDeletedTracks(Set<String> present, File file, Backup.Contents previous) {
        // Each kept track: its stored arrangements, plus what was on its timelines (the arrangement showing then).
        Map<Integer, String> slotNames = new HashMap<>();
        for (Index.Arrangement a : previous.index().arrangements) slotNames.put(a.slot(), a.name());
        int tracks = 0;
        boolean all = true;
        for (Backup.Owner o : previous.owners()) {
            if (o.id().equals("global") || o.id().equals("-") || present.contains(o.id()) || o.slots().isEmpty()) continue;
            List<Part> parts = new ArrayList<>();
            if (o.live() != null && !o.live().isBlank()) {
                parts.add(new Part(o.id(), o.name(), previous.index().active().name(), o.live())); // showing then
            }
            for (Map.Entry<Integer, String> slot : o.slots().entrySet()) {
                if (slot.getKey() < 0 || slot.getValue().isBlank()) continue;
                parts.add(new Part(o.id(), o.name(), slotNames.getOrDefault(slot.getKey(), "Arrangement"), slot.getValue()));
            }
            if (parts.isEmpty()) continue;
            try {
                add(file, new Entry(System.currentTimeMillis(), "track", o.name(), o.color(), parts));
                tracks++;
            } catch (Throwable t) {
                Fields.MOD.log("keeping a deleted track in the trash failed", t);
                all = false;
            }
        }
        if (tracks > 0) {
            Engine.toastLater(tracks == 1 ? "a deleted track is kept in the trash (Restore Deleted Track brings it back)"
                    : tracks + " deleted tracks are kept in the trash (Restore Deleted Track brings them back)");
        }
        return all;
    }

    private static final String WHOLE = "@whole";
    private static final String INDEX = "@index";

    private static String idOf(hjh owner, Map<hjh, String> ids) {
        return owner instanceof wli ? "global" : ids.getOrDefault(owner, "-");
    }

    // ---------- Bringing things back ----------

    static void show(nB3 project) {
        File file = Owners.file(Owners.openOf(project));
        if (file == null) { Engine.toast("the trash needs a saved project"); return; }
        if (!Backup.ready()) return;
        try {
            List<Entry> entries = read(fileFor(file));
            if (entries.isEmpty()) { Engine.toast("the trash is empty"); return; }
            StringBuilder sb = new StringBuilder("trash: ");
            for (int i = entries.size() - 1, shown = 0; i >= 0 && shown < 5; i--, shown++) {
                Entry e = entries.get(i);
                if (shown > 0) sb.append(" · ");
                sb.append(e.kind().startsWith("track") ? "track " : "").append(e.title())
                  .append(e.kind().endsWith("-restored") ? " [restored]" : "").append(" (").append(e.items()).append(")");
            }
            if (entries.size() > 5) sb.append(" · ").append(entries.size() - 5).append(" more");
            Engine.toast(sb.toString());
        } catch (Throwable t) {
            Fields.MOD.log("reading the trash failed", t);
            Engine.toast("the trash couldn't be read (see the log)");
        }
    }

    /** The most recently deleted arrangement comes back as a new arrangement after the active one. */
    static void restoreArrangement(nB3 project) {
        if (Engine.recording(project, "restoring from the trash")) return;
        File file = Owners.file(Owners.openOf(project));
        if (file == null) { Engine.toast("the trash needs a saved project"); return; }
        if (!Backup.ready()) return;
        Engine.Journal journal = new Engine.Journal();
        try {
            File trash = fileFor(file);
            List<Entry> entries = read(trash);
            Entry entry = null;
            for (int i = entries.size() - 1; i >= 0 && entry == null; i--) if (entries.get(i).kind().equals("arrangement")) entry = entries.get(i);
            if (entry == null) { Engine.toast("no deleted arrangement in the trash"); return; }
            Index index = Engine.index(project);
            int slot = index.freeSlot();
            if (slot < 0) { Engine.toast("all " + Fields.SLOTS + " arrangements are in use"); return; }
            Map<hjh, Map<String, List<String>>> planned = place(project, entry.parts(), null);
            Index after = index.copy();
            String title = entry.title();
            boolean taken = index.arrangements.stream().anyMatch(a -> a.name().equalsIgnoreCase(title));
            Index.Arrangement restored = new Index.Arrangement(Index.newId(), slot, taken ? title + " (restored)" : title);
            after.arrangements.add(index.position(index.active) + 1, restored);
            project.sxw("Restore Deleted Arrangement", false);
            try {
                for (Map.Entry<hjh, Map<String, List<String>>> e : planned.entrySet()) {
                    journal.set(Fields.slot(slot), e.getKey(), Codec.format(e.getValue()));
                }
                journal.set(Fields.index(), project.Vyi(), after.format());
                Marker.write(project, after, journal);
            } catch (Throwable t) {
                journal.rollBack(t);
                throw t;
            } finally {
                project.sxw(false);
            }
            journal.done();
            markRestored(trash, entry);
            Engine.toast(restored.name() + " is back (" + entry.items() + " item(s)); switch to it to see it");
        } catch (Throwable t) {
            Fields.MOD.log("restoring a deleted arrangement failed", t);
            Engine.toast("Restore failed; " + journal.outcome());
        }
    }

    /**
     * The most recently deleted track comes back as a new track at the end of the project, named "<name>
     * (restored)", of the kind its clips need: note clips an instrument track, audio clips an audio track, both a
     * hybrid track. Its content goes back into the arrangements it came from (by name); content for an arrangement
     * that no longer exists goes into the one showing. Content for the arrangement showing is placed after
     * switching away and back. Devices aren't restored, so their automation stays Unplaced on the new track. One
     * Undo step.
     */
    static void restoreTrack(nB3 project, List<Object> selected) {
        if (Engine.recording(project, "restoring from the trash")) return;
        aCy open = Owners.openOf(project);
        File file = Owners.file(open);
        if (file == null) { Engine.toast("the trash needs a saved project"); return; }
        if (!Backup.ready()) return;
        Engine.Journal journal = new Engine.Journal();
        try {
            File trash = fileFor(file);
            List<Entry> entries = read(trash);
            Entry entry = null;
            for (int i = entries.size() - 1; i >= 0 && entry == null; i--) if (entries.get(i).kind().equals("track")) entry = entries.get(i);
            if (entry == null) { Engine.toast("no deleted track in the trash"); return; }
            Index index = Engine.index(project);
            Map<String, Index.Arrangement> byName = new HashMap<>();
            for (Index.Arrangement arr : index.arrangements) byName.putIfAbsent(base(arr.name()), arr);
            Map<Integer, Map<String, List<String>>> planned = new LinkedHashMap<>();
            List<String> intoActive = new ArrayList<>();
            int placed = 0;
            for (Part p : entry.parts()) {
                if (p.ownerId().startsWith("@")) continue; // dev.6's whole-track copy: never read back (it crashed)
                Index.Arrangement arr = byName.get(base(p.arrangement()));
                if (arr == null) { arr = index.active(); intoActive.add(p.arrangement()); }
                Map<String, List<String>> into = planned.computeIfAbsent(arr.slot(), k -> new LinkedHashMap<>());
                for (Map.Entry<String, List<String>> e : Codec.parse(p.data()).entrySet()) {
                    into.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).addAll(e.getValue());
                    placed += e.getValue().size();
                }
            }
            if (planned.isEmpty()) { Engine.toast(entry.title() + " had nothing to restore"); return; }
            fB kind = kindFor(project, planned);
            esF document = open.t3();
            if (!(document.stE().nRx() instanceof tTS root)) { Engine.toast("couldn't find the project's tracks"); return; }
            String name = entry.title() + " (restored)";
            kDX created;
            project.sxw("Restore Deleted Track", false);
            try {
                created = root.sxw(kind);
                if (kind != fB.PDZ) created.sxw(document.beK()); // instrument defaults, as Bitwig's own creation does
                Place place = placeAfter(root, selected);
                place.container().sxw(created, place.index(), true, null); // below the selected track
                journal.push(() -> { throw new IllegalStateException("only Undo takes the new track away again"); });
                if (!(created instanceof fwd track)) throw new IllegalStateException("the new track is a " + Names.of(created));
                try { track.nh_().sxw(track, 347, name); } catch (Throwable t) { Fields.MOD.log("naming the restored track failed: " + t); }
                Owners.setColor(track, entry.color());
                for (Map.Entry<Integer, Map<String, List<String>>> e : planned.entrySet()) {
                    Map<String, List<String>> data = e.getValue();
                    if (e.getKey() == index.active().slot()) data = placeAll(track, data, journal); // showing now
                    journal.set(Fields.slot(e.getKey()), track, Codec.format(data));
                }
            } catch (Throwable t) {
                journal.rollBack(t);
                throw t;
            } finally {
                project.sxw(false);
            }
            journal.done();
            markRestored(trash, entry);
            String kindName = kind == fB.PDZ ? "audio" : kind == fB.oUy ? "hybrid" : "instrument";
            Fields.MOD.log("restored deleted track " + entry.title() + " as a new " + kindName + " track (" + selected.size() + " selected): " + placed + " item(s)");
            Engine.toast(name + " is back as a new " + kindName + " track with its clips and automation (" + placed
                    + " item(s)); its instruments and effects can't be restored yet"
                    + (intoActive.isEmpty() ? "" : ". Content from " + String.join(", ", intoActive)
                       + " (no longer there) went into " + index.active().name()));
        } catch (Throwable t) {
            Fields.MOD.log("restoring a deleted track failed", t);
            Engine.toast("Restore failed; " + journal.outcome());
        }
    }

    private static Part part(Entry entry, String id) {
        for (Part p : entry.parts()) if (p.ownerId().equals(id)) return p;
        return null;
    }

    private static Map<String, List<String>> merge(Map<String, List<String>> a, Map<String, List<String>> b) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        for (Map<String, List<String>> m : List.of(a, b)) {
            for (Map.Entry<String, List<String>> e : m.entrySet()) out.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).addAll(e.getValue());
        }
        return out;
    }

    private static Map<String, List<String>> placeAll(fwd track, Map<String, List<String>> data, Engine.Journal journal) {
        return placeAll(track, data, journal, Map.of());
    }

    /**
     * Puts stored lines straight onto the track's timelines (the arrangement showing). Lines with no timeline on the
     * track, or that Bitwig doesn't take, are returned to be kept as Unplaced, together with {@code alsoKeep}.
     */
    private static Map<String, List<String>> placeAll(fwd track, Map<String, List<String>> data, Engine.Journal journal,
                                                      Map<String, List<String>> alsoKeep) {
        Map<String, List<String>> left = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> e : alsoKeep.entrySet()) left.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).addAll(e.getValue());
        Map<String, Timelines.Slot> byKey = new HashMap<>();
        for (Timelines.Slot s : Timelines.of(track)) byKey.put(s.key(), s);
        bitwig.obf.dfV registry = track.nh_().RfK();
        for (Map.Entry<String, List<String>> e : data.entrySet()) {
            Timelines.Slot s = byKey.get(e.getKey());
            if (s == null) { left.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).addAll(e.getValue()); continue; }
            if (s.points()) for (Rxc standIn : Timelines.events(s)) journal.remove(s, standIn);
            for (String line : e.getValue()) {
                boolean ok = false;
                try {
                    if (Codec.read(registry, line) instanceof Rxc event) {
                        journal.add(s, event);
                        ok = Timelines.events(s).contains(event)
                                && (!e.getKey().equals("clips") || Timelines.withoutContent(track, List.of(event)) == 0);
                        if (!ok && Timelines.events(s).contains(event)) journal.remove(s, event);
                    }
                } catch (Throwable t) {
                    Fields.MOD.log("placing a restored item failed: " + t);
                }
                if (!ok) left.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).add(line);
            }
        }
        return left;
    }

    /** A track container (the project or a group) and a position in it. */
    private record Place(LI container, int index) {}

    /**
     * Right below the selected track, in the group that holds it; a selected group gets it at the end of its own
     * tracks; nothing selected, the end of the project. As Default Tracks places new tracks.
     */
    private static Place placeAfter(tTS root, List<Object> selected) {
        for (int i = selected.size() - 1; i >= 0; i--) {
            Object track = selected.get(i);
            if (track instanceof tTS group && group != root) return new Place(group, group.J3n());
            Place found = locate(root, track, 0);
            if (found != null) return new Place(found.container(), found.index() + 1);
        }
        return new Place(root, root.J3n());
    }

    private static Place locate(LI container, Object track, int depth) {
        List<?> children = container.aLZ();
        for (int i = 0; i < children.size(); i++) {
            Object child = children.get(i);
            if (child == track || child.equals(track) || same(child, track)) return new Place(container, i);
        }
        if (depth > 6) return null;
        for (Object child : children) {
            if (child instanceof LI sub) {
                Place found = locate(sub, track, depth + 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    /** A tree node and the track behind it count as the same track. */
    private static boolean same(Object a, Object b) {
        fwd x = Owners.track(a), y = Owners.track(b);
        return x != null && x == y;
    }

    /** Instrument, audio or hybrid, from the clips: their content reference says note or audio. */
    private static fB kindFor(nB3 project, Map<Integer, Map<String, List<String>>> planned) {
        boolean notes = false, audio = false;
        hjh reader = project.Vyi();
        for (Map<String, List<String>> slot : planned.values()) {
            for (String line : slot.getOrDefault("clips", List.of())) {
                try {
                    Object clip = Codec.read(reader.nh_().RfK(), line);
                    Object reference = Timelines.object(clip, "content_timeline_reference");
                    if (reference instanceof pqI) audio = true;
                    else if (reference instanceof iun) notes = true;
                } catch (Throwable t) {
                    Fields.MOD.log("reading a stored clip's kind failed: " + t);
                }
            }
        }
        return notes && audio ? fB.oUy : audio ? fB.PDZ : fB.sxw;
    }

    /**
     * A restored entry stays in the trash until it expires, marked restored ("arrangement-restored",
     * "track-restored"), so a restore that goes wrong can be done again; restores pick the latest unrestored one.
     * Never throws: the content is back by now, whatever happens to the trash file.
     */
    private static synchronized void markRestored(File trash, Entry entry) {
        try {
            List<Entry> entries = read(trash);
            int at = entries.indexOf(entry);
            if (at < 0) return;
            entries.set(at, new Entry(entry.time(), entry.kind() + "-restored", entry.title(), entry.color(), entry.parts()));
            write(trash, entries);
        } catch (Throwable t) {
            Fields.MOD.log("restored, but marking \"" + entry.title() + "\" as restored in the trash failed", t);
        }
    }

    /** An arrangement's name without the " (restored)" a restore adds, for matching. */
    private static String base(String name) {
        String n = name == null ? "" : name.trim();
        while (n.endsWith(" (restored)")) n = n.substring(0, n.length() - " (restored)".length()).trim();
        return n.toLowerCase(java.util.Locale.ROOT);
    }

    /** Where each part goes: its track by identity, then by a unique name, else the global track as Unplaced. */
    private static Map<hjh, Map<String, List<String>>> place(nB3 project, List<Part> parts, Void unused) {
        Map<hjh, String> ids = Owners.ids(project);
        Map<String, hjh> byId = new HashMap<>();
        Map<String, List<hjh>> byName = new HashMap<>();
        wli global = project.Vyi();
        for (hjh o : Owners.all(project)) {
            if (o instanceof wli) continue;
            String id = ids.get(o);
            if (id != null) byId.put(id, o);
            byName.computeIfAbsent(Owners.label(o), k -> new ArrayList<>()).add(o);
        }
        Map<hjh, Map<String, List<String>>> planned = new LinkedHashMap<>();
        for (Part p : parts) {
            hjh target = p.ownerId().equals("global") ? global : byId.get(p.ownerId());
            if (target == null) {
                List<hjh> named = byName.getOrDefault(p.ownerName(), List.of());
                if (named.size() == 1) target = named.get(0);
            }
            boolean lost = target == null;
            if (lost) target = global;
            Map<String, List<String>> into = planned.computeIfAbsent(target, k -> new LinkedHashMap<>());
            for (Map.Entry<String, List<String>> e : Codec.parse(p.data()).entrySet()) {
                String key = lost ? "missing track " + clean(p.ownerName()) + "|" + e.getKey() : e.getKey();
                into.computeIfAbsent(key, k -> new ArrayList<>()).addAll(e.getValue());
            }
        }
        return planned;
    }
}
