package dev.local.arrangements;

import bitwig.obf.aCy; // an open project
import bitwig.obf.Rxc; // a timed event
import bitwig.obf.wli; // the global track
import com.bitwig.flt.document.core.master.nB3;
import com.bitwig.ramona.core.hjh;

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

/**
 * {@code <Project>.arrangements-trash}, next to the project: every deleted arrangement, with everything it had on
 * every track, kept 30 days.
 * <p>
 * Up to 0.5.4-dev.4 a save also put deleted tracks' clips here ("track" entries, some with a "color" line), for a
 * Restore Deleted Track action that is gone: Bitwig's Undo brings the whole track back. Those entries are read, but not
 * shown, and expire like the others.
 * <pre>
 * arrangements-trash 1
 * entry &lt;epoch ms&gt; TAB arrangement TAB &lt;title&gt;
 * part &lt;track uuid or "-" or "global"&gt; TAB &lt;track name&gt; TAB &lt;arrangement name&gt;
 * TAB &lt;key TAB data&gt;
 * </pre>
 */
final class Trash {
    private Trash() {}

    static final String HEADER = "arrangements-trash 1";
    private static final Duration KEPT = Duration.ofDays(30);

    record Part(String ownerId, String ownerName, String arrangement, String data) {}
    record Entry(long time, String kind, String title, List<Part> parts) {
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
            for (Part p : e.parts()) {
                out.append("part ").append(p.ownerId()).append('\t').append(clean(p.ownerName())).append('\t')
                   .append(clean(p.arrangement())).append('\n');
                for (String line : p.data().split("\n", -1)) out.append('\t').append(line).append('\n');
            }
        }
        if (kept == 0) { Files.deleteIfExists(trash.toPath()); return; }
        File temp = new File(trash.getParentFile(), trash.getName() + ".tmp");
        Files.writeString(temp.toPath(), out.toString(), StandardCharsets.UTF_8);
        IOException stuck = Replace.file(temp, trash);
        if (stuck != null) Fields.MOD.log("could not move " + temp.getName() + " into place (" + stuck + "); copied over it instead");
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
            entries.removeIf(e -> !e.kind().startsWith("arrangement"));
            if (entries.isEmpty()) { Engine.toast("the trash is empty"); return; }
            StringBuilder sb = new StringBuilder("trash: ");
            for (int i = entries.size() - 1, shown = 0; i >= 0 && shown < 5; i--, shown++) {
                Entry e = entries.get(i);
                if (shown > 0) sb.append(" · ");
                sb.append(e.title())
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
     * A restored entry stays in the trash until it expires, marked "arrangement-restored", so a restore that goes wrong can be done again; restores pick the latest unrestored one.
     * Never throws: the content is back by now, whatever happens to the trash file.
     */
    private static synchronized void markRestored(File trash, Entry entry) {
        try {
            List<Entry> entries = read(trash);
            int at = entries.indexOf(entry);
            if (at < 0) return;
            entries.set(at, new Entry(entry.time(), entry.kind() + "-restored", entry.title(), entry.parts()));
            write(trash, entries);
        } catch (Throwable t) {
            Fields.MOD.log("restored, but marking \"" + entry.title() + "\" as restored in the trash failed", t);
        }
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
