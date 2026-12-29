package dev.local.arrangements;

import bitwig.obf.aCy; // an open project
import bitwig.obf.dgp; // a text field
import bitwig.obf.wli; // the global track
import com.bitwig.flt.document.core.master.nB3;
import com.bitwig.ramona.core.hjh;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * The backup next to the project: {@code <Project>.arrangements}, written on every save. Bitwig never reads it, so
 * it survives a session without the mod, which drops the hidden fields on save. Plain text:
 * <pre>
 * arrangements-backup 1
 * saved 2026-11-28T18:00:00Z
 * index
 * TAB arrangements 1
 * TAB active ...
 * owner &lt;uuid or "-"&gt; TAB &lt;track name&gt;     ("global" for the global track)
 * color ff7f19                          (since 0.5.4, tracks only; older versions skip the line)
 * slot &lt;n&gt;
 * TAB &lt;key TAB data&gt;
 * live                                  (what was on the owner's timelines)
 * TAB &lt;key TAB data&gt;
 * timelines all                         (since 0.5.4: "live" was written for every owner, the global track too)
 * </pre>
 * Every value line starts with a TAB, so the data's own TABs are kept.
 */
final class Backup {
    private Backup() {}

    static final String HEADER = "arrangements-backup 1";

    static File fileFor(File project) {
        String name = project.getName();
        int dot = name.lastIndexOf('.');
        return new File(project.getParentFile(), (dot > 0 ? name.substring(0, dot) : name) + ".arrangements");
    }

    // ---------- Writing (on save) ----------

    /**
     * Called as Bitwig starts saving {@code file}. Never throws: a failed backup must not stop a save.
     *
     * A plain save passes the project's own file, so the work happens now. Save As (and a first save) passes the
     * folder the user picked plus the name ("Projects/Song.bwproject"); Bitwig then makes the project's own folder
     * ("Projects/Song/Song.bwproject"). So for those the mod waits until the project's file has changed, and works
     * in the folder Bitwig actually used. (dev.2 wrote into the picked folder.)
     */
    static void onSave(aCy open, File file) {
        try {
            if (open == null || file == null) return;
            File oldFile = Owners.file(open);
            if (file.equals(oldFile)) { afterSave(open, oldFile, file); return; }
            long deadline = System.currentTimeMillis() + 5 * 60_000;
            Thread waiter = new Thread(() -> {
                try {
                    while (System.currentTimeMillis() < deadline) {
                        Thread.sleep(250);
                        File now = Owners.file(open);
                        if (now != null && !now.equals(oldFile) && now.getParentFile() != null && now.getParentFile().isDirectory()) {
                            bitwig.obf.dqY.qXe().asyncExec(() -> afterSave(open, oldFile, now));
                            return;
                        }
                    }
                    Fields.MOD.log("the save to " + file + " didn't finish within 5 minutes; no backup written");
                } catch (Throwable t) {
                    Fields.MOD.log("waiting for the save to finish failed", t);
                }
            }, "arrangements-after-save");
            waiter.setDaemon(true);
            waiter.start();
        } catch (Throwable t) {
            Fields.MOD.log("preparing the arrangements backup failed", t);
        }
    }

    /**
     * The backup and the stored arrangements' samples, for the project now saved as {@code file}. Only the copy of the
     * project's data is made here, on the UI thread: everything slow (compressing, looking for samples in every stored
     * clip, reading the previous backup, writing) runs on {@link #WRITER}. Never throws.
     */
    private static void afterSave(aCy open, File oldFile, File file) {
        try {
            nB3 project = Owners.projectOf(open);
            if (project == null || file == null) return;
            wli global = project.Vyi();
            String index = global == null ? "" : Fields.index().VWV(global);
            if (index.isBlank()) return; // the mod was never used in this project: nothing to back up
            long t0 = System.nanoTime();
            Snapshot snapshot = snapshot(project, index);
            long copied = (System.nanoTime() - t0) / 1_000_000;
            inBackground(() -> write(snapshot, oldFile, file, copied));
            // Samples only stored arrangements use: into the project's folder, from the old one if it moved.
            Samples.afterSave(snapshot.storedClips(), oldFile, file);
        } catch (Throwable t) {
            failed(t);
        }
    }

    private static void failed(Throwable t) {
        Fields.MOD.log("writing the arrangements backup failed", t);
        Engine.toastLater("the backup couldn't be written (see the log); the project itself is saved as usual");
    }

    // ---------- Writing in the background ----------

    /** One thread, so backups are written in the order of the saves. It never waits for the UI thread. */
    private static final ExecutorService WRITER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "arrangements-backup");
        t.setDaemon(true);
        return t;
    });
    private static volatile Future<?> last;

    static void inBackground(Runnable job) { last = WRITER.submit(job); }

    static {
        // "Save changes before quitting?": the backup of that save must still be finished.
        try { Runtime.getRuntime().addShutdownHook(new Thread(Backup::finishPending, "arrangements-finish-backup")); }
        catch (Throwable t) { Fields.MOD.log("no wait for the backup at exit: " + t); }
    }

    /**
     * Waits (10 seconds at most) until the backups of all saves so far are written: before a project closes, before
     * Bitwig exits, and before anything reads the backup or the trash. False if it isn't finished by then.
     */
    static boolean finishPending() {
        Future<?> pending = last;
        if (pending == null || pending.isDone()) return true;
        long t0 = System.nanoTime();
        try {
            pending.get(10, TimeUnit.SECONDS);
            Fields.MOD.log("waited " + (System.nanoTime() - t0) / 1_000_000 + " ms for the backup");
            return true;
        } catch (Throwable t) {
            Fields.MOD.log("the backup isn't finished after " + (System.nanoTime() - t0) / 1_000_000 + " ms: " + t);
            return false;
        }
    }

    /** {@link #finishPending} for an action, with a toast when it has to be tried again. */
    static boolean ready() {
        if (finishPending()) return true;
        Engine.toast("the last save's backup is still being written; try again in a moment");
        return false;
    }

    /** A closing project: its backup is finished and nothing here keeps it in memory. */
    static void closing(aCy open) {
        finishPending();
        File file = Owners.file(open);
        if (file != null) CACHE.remove(fileFor(file).getPath());
    }

    /** An owner's data as it was at the save: its timelines' events as bytes, its slots' text by number. */
    record OwnerCopy(String id, String name, String color, boolean track, Map<String, List<byte[]>> live, String[] slots) {}

    /** The project's data as it was at the save. Nothing in it belongs to the open project, so any thread can use it. */
    record Snapshot(Instant time, String index, List<OwnerCopy> owners, boolean allLive) {
        /** The identities of the tracks in the project. */
        Set<String> ids() {
            Set<String> ids = new HashSet<>();
            for (OwnerCopy o : owners) if (o.track() && !o.id().equals("-")) ids.add(o.id());
            return ids;
        }

        /** The slots that can hold audio clips: those of the listed arrangements, on tracks. */
        List<String> storedClips() {
            List<String> out = new ArrayList<>();
            Index list = Index.parse(index);
            for (OwnerCopy o : owners) if (o.track()) out.addAll(Samples.stored(list, o.slots()));
            return out;
        }
    }

    /** Copies everything the backup needs. On the UI thread. */
    private static Snapshot snapshot(nB3 project, String index) {
        Map<hjh, String> ids = Owners.ids(project);
        List<OwnerCopy> owners = new ArrayList<>();
        boolean allLive = true;
        for (hjh owner : Owners.all(project)) {
            // What's on the track's timelines now (the arrangement showing), as switching stores it, so a track
            // deleted before the next save can get it back. (dev.6 kept the whole track; reading that back crashed
            // Bitwig, because devices read that way miss what Bitwig sets up when it loads them.) The global track's
            // (tempo, time signature, cue markers) too, since 0.5.4: Restore needs it after a switch.
            Map<String, List<byte[]>> live = new LinkedHashMap<>();
            try {
                for (Timelines.Slot s : Timelines.of(owner)) {
                    for (bitwig.obf.Rxc event : Timelines.events(s)) {
                        live.computeIfAbsent(s.key(), k -> new ArrayList<>()).add(Codec.bytes(event));
                    }
                }
            } catch (Throwable t) {
                allLive = false;
                live = new LinkedHashMap<>();
                Fields.MOD.log("keeping " + Owners.label(owner) + "'s timeline in the backup failed: " + t);
            }
            String[] slots = new String[Fields.SLOTS];
            for (int n = 0; n < Fields.SLOTS; n++) slots[n] = Fields.slot(n).VWV(owner);
            boolean global = owner instanceof wli;
            owners.add(new OwnerCopy(global ? "global" : ids.getOrDefault(owner, "-"), Owners.label(owner), Owners.color(owner), !global, live, slots));
        }
        return new Snapshot(Instant.now(), index, owners, allLive);
    }

    /** Runs on {@link #WRITER}. */
    static void write(Snapshot snapshot, File oldFile, File file, long copiedMs) {
        try {
            long t0 = System.nanoTime();
            File target = fileFor(file);
            File previousFile = target.isFile() ? target : fileFor(oldFile == null ? file : oldFile);
            Contents previous = null;
            Throwable unreadable = null;
            if (previousFile.isFile()) {
                try { previous = read(previousFile); } catch (Throwable t) { unreadable = t; }
            }
            // Tracks deleted since the last backup: their content in other arrangements goes to the trash first.
            boolean kept = previous == null || Trash.keepDeletedTracks(snapshot.ids(), file, previous);
            if (target.isFile()) keepIfNeeded(target, previous, unreadable, kept, Index.parse(snapshot.index()));
            String text = format(snapshot);
            File temp = new File(target.getParentFile(), target.getName() + ".tmp");
            Files.writeString(temp.toPath(), text, StandardCharsets.UTF_8);
            Replace.file(temp, target);
            Fields.MOD.log("backup written: " + target + " (" + text.length() / 1024 + " KB; copied in " + copiedMs
                    + " ms, written in the background in " + (System.nanoTime() - t0) / 1_000_000 + " ms)");
        } catch (Throwable t) {
            failed(t);
        }
    }

    /**
     * Before the backup is replaced: a copy of it when this project's arrangements don't come from it (the project
     * lost its list and started a new one without restoring, or another project had this name), when it can't be
     * read, or when a deleted track in it couldn't be put in the trash. Otherwise the only record of them would go.
     * Throws when the copy can't be made, so the old backup stays.
     */
    private static void keepIfNeeded(File target, Contents old, Throwable unreadable, boolean tracksKept, Index now)
            throws IOException {
        String why;
        if (old == null) {
            Fields.MOD.log("the previous backup can't be read, so a copy of it is kept: " + unreadable);
            why = "the previous backup can't be read";
        } else if (!tracksKept) {
            why = "a deleted track couldn't be put in the trash, but the previous backup has its content";
        } else {
            if (RestorePlan.related(old.index(), now)) return;
            if (old.index().arrangements.size() < 2 && old.parkedItems() == 0) return; // nothing but what was showing
            why = "the previous backup has other arrangements";
        }
        File copy = keepCopy(target);
        Engine.toastLater(why + "; it's kept as " + copy.getName());
    }

    /** Copies the backup beside itself: {@code <Project> (kept 2026-12-23 14.05.12).arrangements}. */
    static File keepCopy(File backup) throws IOException {
        String name = backup.getName().substring(0, backup.getName().length() - ".arrangements".length());
        String when = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm.ss"));
        for (int n = 1; ; n++) {
            File copy = new File(backup.getParentFile(), name + " (kept " + when + (n > 1 ? " " + n : "") + ").arrangements");
            if (copy.exists()) continue;
            Files.copy(backup.toPath(), copy.toPath());
            Fields.MOD.log("kept a copy of the backup: " + copy);
            return copy;
        }
    }

    /** The backup file's text. Compresses the timelines' events, so not on the UI thread. */
    static String format(Snapshot snapshot) {
        StringBuilder out = new StringBuilder(HEADER).append('\n');
        out.append("saved ").append(snapshot.time()).append('\n');
        out.append("index\n");
        lines(out, snapshot.index());
        for (OwnerCopy owner : snapshot.owners()) {
            StringBuilder slots = new StringBuilder();
            if (!owner.live().isEmpty()) {
                Map<String, List<String>> live = new LinkedHashMap<>();
                for (Map.Entry<String, List<byte[]>> e : owner.live().entrySet()) {
                    List<String> stored = new ArrayList<>();
                    for (byte[] event : e.getValue()) stored.add(Codec.writeTagged(event));
                    live.put(e.getKey(), stored);
                }
                slots.append("live\n");
                lines(slots, Codec.format(live));
            }
            for (int n = 0; n < owner.slots().length; n++) {
                String value = owner.slots()[n];
                if (value == null || value.isEmpty()) continue;
                slots.append("slot ").append(n).append('\n');
                lines(slots, value);
            }
            if (slots.length() == 0) continue;
            out.append("owner ").append(owner.id()).append('\t').append(clean(owner.name())).append('\n');
            if (!owner.color().isEmpty()) out.append("color ").append(owner.color()).append('\n');
            out.append(slots);
        }
        if (snapshot.allLive()) out.append(ALL_TIMELINES).append('\n');
        return out.toString();
    }

    private static void lines(StringBuilder out, String value) {
        for (String line : value.split("\n", -1)) out.append('\t').append(line).append('\n');
    }

    private static String clean(String s) { return s.replaceAll("[\\t\\r\\n]", " "); }

    // ---------- Reading ----------

    /**
     * A backed-up owner: its slots by number, and under {@link #LIVE} what was on its timelines (the arrangement
     * showing at that save). {@link #WHOLE} is what dev.6 wrote (the whole track); it's read but never used.
     */
    record Owner(String id, String name, String color, Map<Integer, String> slots) {
        String live() { return slots.get(LIVE); }
    }

    private static final String ALL_TIMELINES = "timelines all";

    static final int WHOLE = -1;
    static final int LIVE = -2;

    /** {@code allLive}: "live" was written for every owner, so an owner without one had empty timelines. */
    record Contents(String saved, Index index, String indexText, List<Owner> owners, boolean allLive) {
        int parkedItems() {
            int n = 0;
            for (Owner o : owners) for (Map.Entry<Integer, String> e : o.slots().entrySet()) if (e.getKey() >= 0) n += Codec.count(Codec.parse(e.getValue()));
            return n;
        }
    }

    static Contents read(File file) throws IOException {
        List<String> lines = Files.readAllLines(file.toPath(), StandardCharsets.UTF_8);
        if (lines.isEmpty() || !lines.get(0).startsWith("arrangements-backup ")) throw new IOException("not an arrangements backup");
        int version = Integer.parseInt(lines.get(0).substring("arrangements-backup ".length()).trim());
        if (version > 1) throw new IOException("this backup was written by a newer Arrangements mod (format " + version + ")");
        String saved = "";
        boolean allLive = false;
        StringBuilder index = new StringBuilder();
        List<Owner> owners = new ArrayList<>();
        StringBuilder value = null;
        Owner owner = null;
        int slot = NONE;
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.startsWith("\t")) {
                if (value != null) { if (value.length() > 0) value.append('\n'); value.append(line.substring(1)); }
                continue;
            }
            if (owner != null && slot != NONE && value != null) owner.slots().put(slot, value.toString());
            value = null;
            slot = NONE;
            if (line.startsWith("saved ")) saved = line.substring(6).trim();
            else if (line.equals(ALL_TIMELINES)) allLive = true;
            else if (line.equals("index")) value = index;
            else if (line.startsWith("owner ")) {
                String[] parts = line.substring(6).split("\t", 2);
                owner = new Owner(parts[0], parts.length > 1 ? parts[1] : "", "", new LinkedHashMap<>());
                owners.add(owner);
            } else if (line.startsWith("color ") && owner != null) {
                owner = new Owner(owner.id(), owner.name(), line.substring(6).trim(), owner.slots());
                owners.set(owners.size() - 1, owner);
            } else if (line.startsWith("slot ") && owner != null) {
                slot = Integer.parseInt(line.substring(5).trim());
                value = new StringBuilder();
            } else if (line.equals("track") && owner != null) {
                slot = WHOLE;
                value = new StringBuilder();
            } else if (line.equals("live") && owner != null) {
                slot = LIVE;
                value = new StringBuilder();
            }
        }
        if (owner != null && slot != NONE && value != null) owner.slots().put(slot, value.toString());
        String indexText = index.toString();
        return new Contents(saved, Index.parse(indexText), indexText, owners, allLive);
    }

    private static final int NONE = Integer.MIN_VALUE;

    // ---------- Offering and restoring ----------

    private record Seen(long modified, Contents contents) {}
    private static final Map<String, Seen> CACHE = new HashMap<>();

    /**
     * The backup to offer for this project, or null: only when the project has no arrangement index (it was saved
     * without the mod, which drops the hidden fields) and its backup holds more than the one arrangement shown.
     */
    static Contents offered(aCy open) {
        File file = Owners.file(open);
        nB3 project = Owners.projectOf(open);
        if (file == null || project == null || project.Vyi() == null) return null;
        if (!Fields.index().VWV(project.Vyi()).isBlank()) return null;
        File backup = fileFor(file);
        if (!backup.isFile()) return null;
        Seen seen = CACHE.get(backup.getPath());
        if (seen == null || seen.modified() != backup.lastModified()) {
            try { seen = new Seen(backup.lastModified(), read(backup)); }
            catch (Throwable t) { Fields.MOD.log("reading " + backup + " failed: " + t); seen = new Seen(backup.lastModified(), null); }
            CACHE.put(backup.getPath(), seen);
        }
        Contents c = seen.contents();
        return c != null && (c.index().arrangements.size() > 1 || c.parkedItems() > 0) ? c : null;
    }

    /**
     * True when the project lost its arrangements and this is the first try at {@code what}: says so instead. The same
     * action again within half a minute goes ahead (the next save then keeps a copy of the backup, see
     * {@link #keepUnrelated}).
     */
    static boolean askFirst(nB3 project, String what) {
        Contents backup;
        try { backup = offered(Owners.openOf(project)); } catch (Throwable t) { return false; }
        if (backup == null) return false;
        if (again(project, what)) return false;
        Engine.toast("this project lost its arrangements: choose Restore from Backup first to get "
                + backup.index().arrangements.size() + " back, or do this again to start new ones");
        return true;
    }

    /** True when the same thing was asked for within the last half minute; otherwise remembers this first try. */
    static boolean again(nB3 project, String what) {
        long now = System.currentTimeMillis();
        String asking = what + "@" + System.identityHashCode(project);
        if (asking.equals(asked) && now - askedAt < 30_000) { asked = null; return true; }
        asked = asking;
        askedAt = now;
        return false;
    }

    private static String asked;
    private static long askedAt;

    /**
     * Restores the backup next to the project, in one Undo step. Tracks are matched by identity, then by name. The
     * timelines aren't touched: see {@link RestorePlan} for which arrangement ends up where.
     */
    static void restore(aCy open) {
        File file = Owners.file(open);
        nB3 project = Owners.projectOf(open);
        if (file == null || project == null) { Engine.toast("save the project first: the backup sits next to its file"); return; }
        if (Engine.recording(project, "restoring the backup")) return;
        if (!ready()) return;
        File backupFile = fileFor(file);
        if (!backupFile.isFile()) { Engine.toast("no backup next to this project (" + backupFile.getName() + ")"); return; }
        Contents backup;
        try { backup = read(backupFile); }
        catch (Throwable t) { Fields.MOD.log("reading the backup failed", t); Engine.toast("the backup couldn't be read: " + t.getMessage()); return; }

        String listNow = project.Vyi() == null ? "" : Fields.index().VWV(project.Vyi());
        boolean hasList = listNow != null && !listNow.isBlank();
        RestorePlan plan = RestorePlan.of(backup.index(), hasList ? Index.parse(listNow) : null);
        if (plan == null) {
            Engine.toast("no room to restore: this project and its backup have more than " + Fields.SLOTS
                    + " arrangements together; delete some first");
            return;
        }
        if (hasList) {
            // The next save replaces the backup with the project as restored: keep it as it was.
            try { keepCopy(backupFile); }
            catch (Throwable t) {
                Fields.MOD.log("keeping a copy of the backup failed", t);
                Engine.toast("not restored: a copy of the backup couldn't be written first (see the log)");
                return;
            }
        }

        List<hjh> owners = Owners.all(project);
        Map<hjh, String> ids = Owners.ids(project);
        Map<String, hjh> byId = new HashMap<>();
        Map<String, List<hjh>> byName = new HashMap<>();
        wli global = project.Vyi();
        for (hjh o : owners) {
            if (o instanceof wli) continue;
            String id = ids.get(o);
            if (id != null) byId.put(id, o);
            byName.computeIfAbsent(Owners.label(o), k -> new ArrayList<>()).add(o);
        }
        // Where each backed-up owner's slots go. Tracks that no longer exist: onto the global track, under keys no
        // timeline has, so they stay Unplaced (kept, reported) instead of being lost.
        Map<hjh, Map<Integer, Map<String, List<String>>>> planned = new LinkedHashMap<>();
        int matchedById = 0, matchedByName = 0, missing = 0;
        for (Owner o : backup.owners()) {
            hjh target;
            if (o.id().equals("global")) target = global;
            else if ((target = byId.get(o.id())) != null) matchedById++;
            else {
                List<hjh> named = byName.getOrDefault(o.name(), List.of());
                target = named.size() == 1 ? named.get(0) : null;
                if (target != null) matchedByName++;
            }
            boolean lost = target == null;
            if (lost) { target = global; missing++; }
            for (Map.Entry<Integer, String> slot : o.slots().entrySet()) {
                int to = slot.getKey();
                if (to == LIVE) to = plan.liveSlot; // what was showing then, unless it still is
                if (to < 0 || plan.kept.containsKey(to)) continue; // (the whole track is never read back, see WHOLE)
                Map<String, List<String>> into = planned.computeIfAbsent(target, k -> new LinkedHashMap<>())
                        .computeIfAbsent(to, k -> new LinkedHashMap<>());
                for (Map.Entry<String, List<String>> e : Codec.parse(slot.getValue()).entrySet()) {
                    String key = lost ? "missing track " + clean(o.name()) + "|" + e.getKey() : e.getKey();
                    into.computeIfAbsent(key, k -> new ArrayList<>()).addAll(e.getValue());
                }
            }
        }
        // Every value first: kept slots are read from the project before anything is written to it.
        boolean anyLive = backup.owners().stream().anyMatch(o -> o.live() != null);
        boolean unrecorded = false;
        Map<hjh, String[]> values = new LinkedHashMap<>();
        for (hjh owner : owners) {
            Map<Integer, Map<String, List<String>>> slots = planned.getOrDefault(owner, Map.of());
            String[] value = new String[Fields.SLOTS];
            for (int n = 0; n < Fields.SLOTS; n++) {
                Integer now = plan.kept.get(n);
                Map<String, List<String>> data = slots.get(n);
                value[n] = now != null ? Fields.slot(now).VWV(owner) : data == null ? "" : Codec.format(data);
                if (value[n] == null) value[n] = "";
            }
            // Backups before 0.5.4 don't have the global track's timelines (and the oldest have none): what the
            // project itself has stored for that arrangement since is the best there is.
            boolean recorded = backup.allLive() || (anyLive && !(owner instanceof wli));
            if (plan.liveSlot >= 0 && !recorded) {
                if (plan.liveSlotNow >= 0) {
                    String now = Fields.slot(plan.liveSlotNow).VWV(owner);
                    value[plan.liveSlot] = now == null ? "" : now;
                } else unrecorded = true;
            }
            values.put(owner, value);
        }
        Engine.Journal journal = new Engine.Journal();
        project.sxw("Restore Arrangements from Backup", false);
        try {
            for (hjh owner : owners) {
                for (int n = 0; n < Fields.SLOTS; n++) journal.set(Fields.slot(n), owner, values.get(owner)[n]);
            }
            journal.set(Fields.index(), global, plan.index.format());
            Marker.write(project, plan.index, journal);
        } catch (Throwable t) {
            journal.rollBack(t);
            Fields.MOD.log("restoring the backup failed", t);
            Engine.toast("Restore failed; " + journal.outcome());
            return;
        } finally {
            project.sxw(false);
        }
        Fields.MOD.log("restored " + backupFile + " (saved " + backup.saved() + "): " + matchedById + " track(s) by identity, "
                + matchedByName + " by name, " + missing + " missing; showing " + plan.index.active().name() + ", " + plan.added
                + " arrangement(s) kept that the backup didn't have");
        if (unrecorded) {
            Fields.MOD.log("this older backup doesn't hold everything " + backup.index().active().name()
                    + " had on the timelines (tempo, time signature, cue markers)");
        }
        Engine.toast("restored " + backup.index().arrangements.size() + " arrangements from the backup"
                + (plan.added > 0 ? "; " + plan.added + " newer one(s) kept" : "")
                + (unrecorded ? "; tempo, time signature and cue markers of " + backup.index().active().name() + " weren't in it" : "")
                + (missing > 0 ? "; " + missing + " track(s) no longer exist, their content is kept as unplaced" : ""));
        Engine.check(project);
    }
}
