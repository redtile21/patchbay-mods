package dev.local.arrangements;

import bitwig.obf.fwd; // a track
import bitwig.obf.dfV; // Bitwig's class registry: reads objects back from bytes
import bitwig.obf.dgp; // a text field
import bitwig.obf.Rxc; // a timed event
import bitwig.obf.wli; // the global track
import bml.notifications.Notifications;
import com.bitwig.flt.document.core.master.nB3; // the project document, which opens and closes Undo steps
import com.bitwig.ramona.core.hjh; // a document object
import com.bitwig.ramona.serial.Ygq; // read options
import com.bitwig.ramona.serial.Myd; // write options

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Switching, creating, duplicating and deleting arrangements. Every operation works out everything first (serialize
 * what leaves the timelines, read back what arrives), then applies it in one Undo step with a journal of inverse
 * operations (an error rolls back everything applied so far), then counts what's on each timeline it touched.
 */
final class Engine {
    private Engine() {}

    // ---------- Reading the project's state ----------

    static Index index(nB3 project) {
        wli global = project.Vyi();
        return Index.parse(global == null ? "" : Fields.index().VWV(global));
    }

    // ---------- Operations ----------

    static void next(nB3 project, int step) {
        if (recording(project, "switching arrangements")) return;
        Index index = index(project);
        int at = index.position(index.active) + step;
        if (at < 0 || at >= index.arrangements.size()) {
            toast(step > 0 ? "already the last arrangement" : "already the first arrangement");
            return;
        }
        Index after = index.copy();
        after.active = index.arrangements.get(at).id();
        apply(project, index, after, false, "Switch to " + after.active().name());
    }

    /** Shows the arrangement at {@code position} in the list (from 0). */
    static void switchTo(nB3 project, int position) {
        if (recording(project, "switching arrangements")) return;
        Index index = index(project);
        if (position < 0 || position >= index.arrangements.size()) return;
        Index.Arrangement target = index.arrangements.get(position);
        if (target.id().equals(index.active)) return;
        Index after = index.copy();
        after.active = target.id();
        apply(project, index, after, false, "Switch to " + target.name());
    }

    /** Renames the active arrangement. Only the index changes, in one Undo step. */
    static void rename(nB3 project, String name) {
        Index index = index(project);
        String clean = name == null ? "" : name.replaceAll("[\\t\\r\\n]", " ").trim();
        Index.Arrangement active = index.active();
        if (clean.isEmpty() || clean.equals(active.name())) return;
        Index after = index.copy();
        after.arrangements.set(index.position(active.id()), active.renamed(clean));
        if (Backup.askFirst(project, "rename")) return;
        writeIndex(project, after, "Rename Arrangement");
    }

    /** Moves the active arrangement earlier (-1) or later (+1) in the list. Only the index changes. */
    static void move(nB3 project, int step) {
        Index index = index(project);
        int at = index.position(index.active);
        int to = at + step;
        if (to < 0 || to >= index.arrangements.size()) return;
        Index after = index.copy();
        after.arrangements.add(to, after.arrangements.remove(at));
        writeIndex(project, after, step < 0 ? "Move Arrangement Earlier" : "Move Arrangement Later");
    }

    private static void writeIndex(nB3 project, Index after, String label) {
        Journal journal = new Journal();
        project.sxw(label, false);
        try {
            journal.set(Fields.index(), project.Vyi(), after.format());
            Marker.write(project, after, journal);
        } catch (Throwable t) {
            journal.rollBack(t);
            throw t;
        } finally {
            project.sxw(false);
        }
    }

    /** A new, empty arrangement after the active one; the current one is parked. */
    static void create(nB3 project) {
        if (recording(project, "making a new arrangement")) return;
        if (Backup.askFirst(project, "new")) return;
        Index index = index(project);
        int slot = index.freeSlot();
        if (slot < 0) { toast("all " + Fields.SLOTS + " arrangements are in use"); return; }
        Index after = index.copy();
        Index.Arrangement created = new Index.Arrangement(Index.newId(), slot, index.nextName());
        after.arrangements.add(index.position(index.active) + 1, created);
        after.active = created.id();
        apply(project, index, after, false, "New Arrangement");
    }

    /** Deletes the active arrangement (its content is discarded; Undo brings it back) and shows its neighbour. */
    static void delete(nB3 project) {
        if (recording(project, "deleting an arrangement")) return;
        Index index = index(project);
        if (index.arrangements.size() < 2) { toast("the only arrangement can't be deleted"); return; }
        int at = index.position(index.active);
        Index after = index.copy();
        after.arrangements.remove(at);
        after.active = after.arrangements.get(Math.max(0, at - 1)).id();
        switch (Trash.keepArrangement(project, index)) {
            case KEPT -> { }
            case UNSAVED -> Fields.MOD.log("delete: no trash for an unsaved project; Undo still brings it back");
            case FAILED -> {
                if (!Backup.again(project, "delete without the trash")) {
                    toast("not deleted: the trash couldn't be written (see the log). Delete again to do it anyway;"
                            + " then only Undo brings it back");
                    return;
                }
                Fields.MOD.log("delete: asked for again, so without a copy in the trash");
            }
        }
        apply(project, index, after, true, "Delete Arrangement " + index.active().name());
    }

    /**
     * A copy of the active arrangement, shown instead of it. Nothing moves on the timelines: the live content becomes
     * the copy's, and a serialized copy of it goes to a new slot, which becomes the original's.
     */
    static void duplicate(nB3 project) {
        if (recording(project, "duplicating an arrangement")) return;
        if (Backup.askFirst(project, "duplicate")) return;
        Index index = index(project);
        int slot = index.freeSlot();
        if (slot < 0) { toast("all " + Fields.SLOTS + " arrangements are in use"); return; }
        Index.Arrangement original = index.active();
        Journal journal = new Journal();
        try {
            List<hjh> owners = Owners.all(project);
            dgp live = Fields.slot(original.slot());
            dgp spare = Fields.slot(slot);
            List<String> copies = new ArrayList<>();
            int count = 0;
            for (hjh owner : owners) {
                Map<String, List<String>> data = Codec.parse(live.VWV(owner)); // its Unplaced move with it
                for (Timelines.Slot s : Timelines.of(owner)) {
                    for (Rxc event : Timelines.events(s)) {
                        data.computeIfAbsent(s.key(), k -> new ArrayList<>()).add(Codec.write(event));
                        count++;
                    }
                }
                copies.add(Codec.format(data));
            }
            Index after = index.copy();
            Index.Arrangement copy = new Index.Arrangement(Index.newId(), original.slot(), copyName(index, original.name()));
            after.arrangements.set(index.position(original.id()), new Index.Arrangement(original.id(), slot, original.name()));
            after.arrangements.add(index.position(original.id()) + 1, copy);
            after.active = copy.id();
            project.sxw("Duplicate Arrangement", false);
            try {
                for (int i = 0; i < owners.size(); i++) {
                    journal.set(spare, owners.get(i), copies.get(i));
                    journal.set(live, owners.get(i), "");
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
            Fields.MOD.log("duplicated " + original.name() + " as " + copy.name() + ": " + count + " event(s)");
            toast(copy.name() + " (" + (after.position(copy.id()) + 1) + " of " + after.arrangements.size() + ")");
        } catch (Throwable t) {
            Fields.MOD.log("duplicate failed", t);
            toast("Duplicate failed; " + journal.outcome());
        }
    }

    static void show(nB3 project) {
        Index index = index(project);
        int unplaced = 0;
        dgp live = Fields.slot(index.active().slot());
        for (hjh owner : Owners.all(project)) unplaced += Codec.count(Codec.parse(live.VWV(owner)));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < index.arrangements.size(); i++) {
            Index.Arrangement a = index.arrangements.get(i);
            if (i > 0) sb.append(" · ");
            sb.append(i + 1).append(' ').append(a.name()).append(a.id().equals(index.active) ? " ●" : "");
        }
        if (unplaced > 0) sb.append(" — ").append(unplaced).append(" unplaced item(s) in the active arrangement");
        Fields.MOD.log("arrangements: " + sb + "\n" + index.format());
        toast(sb.toString());
    }

    /**
     * Reads back every stored line of every arrangement and reports what doesn't read and what has no timeline to go
     * to (Unplaced). Lines in the old compact format that read are rewritten in the tagged format, in one Undo step
     * (nothing else changes). Runs after Restore, and on its own from the actions.
     */
    static void check(nB3 project) {
        long t0 = System.nanoTime();
        Index index = index(project);
        int ok = 0, unreadable = 0, unplaced = 0;
        List<String> problems = new ArrayList<>();
        // Lines in the old compact format that read: rewritten in the tagged format (see Codec), per owner and slot.
        List<Object[]> upgrades = new ArrayList<>();
        int upgradedLines = 0;
        for (hjh owner : Owners.all(project)) {
            java.util.Set<String> keys = new java.util.HashSet<>();
            for (Timelines.Slot s : Timelines.of(owner)) keys.add(s.key());
            dfV registry = owner.nh_().RfK();
            for (Index.Arrangement a : index.arrangements) {
                if (a.slot() < 0 || a.slot() >= Fields.SLOTS) continue;
                Map<String, List<String>> data = Codec.parse(Fields.slot(a.slot()).VWV(owner));
                boolean changed = false;
                for (Map.Entry<String, List<String>> e : data.entrySet()) {
                    boolean home = keys.contains(e.getKey()) && !a.id().equals(index.active);
                    for (int n = 0; n < e.getValue().size(); n++) {
                        String line = e.getValue().get(n);
                        hjh object = null;
                        try { object = Codec.read(registry, line); } catch (Throwable t) { object = null; }
                        boolean reads = object instanceof Rxc;
                        if (reads && !Codec.isTagged(line)) {
                            try { e.getValue().set(n, Codec.write(object)); changed = true; upgradedLines++; }
                            catch (Throwable t) { Fields.MOD.log("check: rewriting a stored item failed (it stays as it was): " + t); }
                        }
                        if (!reads) {
                            unreadable++;
                            if (problems.size() < 10) problems.add(a.name() + " / " + Owners.label(owner) + " / " + e.getKey());
                        } else if (home) ok++;
                        else unplaced++;
                    }
                }
                if (changed) upgrades.add(new Object[] {Fields.slot(a.slot()), owner, Codec.format(data)});
            }
        }
        if (!upgrades.isEmpty()) {
            Journal journal = new Journal();
            project.sxw("Update Stored Arrangements", false);
            try {
                for (Object[] u : upgrades) journal.set((dgp) u[0], (hjh) u[1], (String) u[2]);
            } catch (Throwable t) {
                journal.rollBack(t);
                upgradedLines = 0;
            } finally {
                project.sxw(false);
            }
        }
        for (Index.Arrangement a : index.arrangements) {
            if (a.slot() < 0 || a.slot() >= Fields.SLOTS) { unreadable++; problems.add(a.name() + ": slot " + a.slot() + " out of range"); }
        }
        Fields.MOD.log(String.format("check: %d arrangement(s), %d stored item(s) read back, %d unplaced, %d unreadable, %d rewritten in the tagged format (%d ms)%s",
                index.arrangements.size(), ok, unplaced, unreadable, upgradedLines, (System.nanoTime() - t0) / 1_000_000,
                problems.isEmpty() ? "" : "; first problems: " + problems));
        List<String> missingSamples = List.of();
        try { missingSamples = Samples.missing(project, Owners.file(Owners.openOf(project))); }
        catch (Throwable t) { Fields.MOD.log("check: samples failed: " + t); }
        if (!missingSamples.isEmpty()) Fields.MOD.log("check: samples used only by stored arrangements that can't be found: " + missingSamples);
        if (unreadable > 0) toast("Check: " + unreadable + " stored item(s) can't be read; see the log");
        else if (!missingSamples.isEmpty()) toast("Check: " + missingSamples.size() + " sample(s) used by other arrangements can't be found; see the log");
        else toast("Check: " + index.arrangements.size() + " arrangements, " + ok + " stored item(s) fine"
                + (unplaced > 0 ? ", " + unplaced + " unplaced (kept)" : "")
                + (upgradedLines > 0 ? "; " + upgradedLines + " updated to the new storage format" : ""));
    }

    // ---------- Switching ----------

    /** What switching does to one owner, worked out before anything changes. */
    private static final class Plan {
        final hjh owner;
        String outgoingValue;   // the slot of the arrangement being left
        String incomingValue;   // the slot of the arrangement being shown: what couldn't be placed
        final List<Timelines.Slot> removeFrom = new ArrayList<>();
        final List<List<Rxc>> removed = new ArrayList<>();
        final List<Timelines.Slot> addTo = new ArrayList<>();
        final List<List<Rxc>> added = new ArrayList<>();
        final List<List<String>> addedLines = new ArrayList<>(); // the stored line of each added event
        Map<String, List<String>> kept;                           // what stays in the incoming slot (Unplaced)
        int unplaced;
        Plan(hjh owner) { this.owner = owner; }
    }

    /**
     * Leaves {@code before.active()} and shows {@code after.active()}, writing {@code after} as the index.
     * {@code discard}: the left arrangement is being deleted, so its content isn't kept.
     */
    private static void apply(nB3 project, Index before, Index after, boolean discard, String label) {
        Index.Arrangement from = before.active();
        Index.Arrangement to = after.active();
        Journal journal = new Journal();
        try {
            long t0 = System.nanoTime();
            List<hjh> owners = Owners.all(project);
            dgp outgoing = Fields.slot(from.slot());
            dgp incoming = Fields.slot(to.slot());
            List<Plan> plans = new ArrayList<>();
            Set<String> samples = new TreeSet<>();
            int out = 0, in = 0, unplaced = 0;
            for (hjh owner : owners) {
                Plan plan = new Plan(owner);
                List<Timelines.Slot> slots = Timelines.of(owner);
                // Leaving: everything on the timelines, kept with what was already unplaced in the active slot.
                Map<String, List<String>> leaving = discard ? new LinkedHashMap<>() : Codec.parse(outgoing.VWV(owner));
                for (Timelines.Slot s : slots) {
                    List<Rxc> events = Timelines.events(s);
                    if (events.isEmpty()) continue;
                    if (!discard) {
                        for (Rxc event : events) {
                            byte[] bytes = Codec.bytes(event); // persistent fields, as a project save writes them
                            samples.addAll(Codec.samplePaths(bytes));
                            leaving.computeIfAbsent(s.key(), k -> new ArrayList<>()).add(Codec.writeTagged(bytes));
                        }
                    }
                    plan.removeFrom.add(s);
                    plan.removed.add(events);
                    out += events.size();
                }
                plan.outgoingValue = Codec.format(leaving);
                // Arriving: every parked line read back now, so a bad one stops the switch before anything changes.
                Map<String, List<String>> arriving = Codec.parse(incoming.VWV(owner));
                Map<String, Timelines.Slot> byKey = new LinkedHashMap<>();
                for (Timelines.Slot s : slots) byKey.put(s.key(), s);
                Map<String, List<String>> kept = new LinkedHashMap<>();
                dfV registry = owner.nh_().RfK();
                for (Map.Entry<String, List<String>> entry : arriving.entrySet()) {
                    Timelines.Slot s = byKey.get(entry.getKey());
                    if (s == null) { // no such timeline now: never dropped, kept as Unplaced
                        kept.put(entry.getKey(), entry.getValue());
                        plan.unplaced += entry.getValue().size();
                        Fields.MOD.log("no timeline " + entry.getKey() + " now; " + entry.getValue().size() + " item(s) unplaced");
                        continue;
                    }
                    List<Rxc> events = new ArrayList<>();
                    for (String line : entry.getValue()) {
                        hjh object = Codec.read(registry, line);
                        if (!(object instanceof Rxc event)) {
                            throw new IllegalStateException("parked data for " + entry.getKey() + " read back as "
                                    + (object == null ? "nothing" : Names.of(object)));
                        }
                        events.add(event);
                    }
                    plan.addTo.add(s);
                    plan.added.add(events);
                    plan.addedLines.add(entry.getValue());
                    in += events.size();
                }
                plan.kept = kept;
                plan.incomingValue = Codec.format(kept);
                unplaced += plan.unplaced;
                plans.add(plan);
            }
            long t1 = System.nanoTime();

            int rejected = 0;
            project.sxw(label, false);
            try {
                for (Plan plan : plans) {
                    journal.set(outgoing, plan.owner, plan.outgoingValue);
                    List<Rxc> parkedClips = new ArrayList<>();
                    for (int i = 0; i < plan.removeFrom.size(); i++) {
                        Timelines.Slot s = plan.removeFrom.get(i);
                        for (Rxc event : plan.removed.get(i)) journal.remove(s, event);
                        if (s.key().equals("clips")) parkedClips.addAll(plan.removed.get(i));
                    }
                    // Parked clips' content entries stay on the track: Bitwig doesn't let the list be set
                    // (dev.3: "timelines is not settable"), so they're left for Bitwig to manage. See DESIGN.md.
                    for (int i = 0; i < plan.addTo.size(); i++) {
                        Timelines.Slot s = plan.addTo.get(i);
                        if (s.points()) for (Rxc standIn : Timelines.events(s)) journal.remove(s, standIn);
                        for (Rxc event : plan.added.get(i)) journal.add(s, event);
                        rejected += keepRefused(plan, i, journal);
                    }
                    plan.incomingValue = Codec.format(plan.kept);
                    journal.set(incoming, plan.owner, plan.incomingValue);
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
            long t2 = System.nanoTime();

            // Verify: each timeline that received events holds exactly them, and every clip that came back has its
            // content on the track.
            int mismatches = 0;
            for (Plan plan : plans) {
                if (plan.owner instanceof fwd track) {
                    for (int i = 0; i < plan.addTo.size(); i++) {
                        if (!plan.addTo.get(i).key().equals("clips")) continue;
                        int empty = Timelines.withoutContent(track, plan.added.get(i));
                        // Bitwig lists a returning clip's entry right away (dev.4 live: 0 missing in every switch),
                        // so a missing one means the clip came back empty.
                        if (empty > 0) {
                            mismatches++;
                            Fields.MOD.log("verify: " + empty + " clip(s) on " + Owners.label(track) + " came back without content");
                        }
                    }
                }
                for (int i = 0; i < plan.addTo.size(); i++) {
                    int have = Timelines.events(plan.addTo.get(i)).size();
                    int want = plan.added.get(i).size();
                    if (have != want) {
                        mismatches++;
                        Fields.MOD.log("verify: " + plan.addTo.get(i).key() + " has " + have + " event(s), expected " + want);
                    }
                }
            }
            unplaced += rejected;
            Fields.MOD.log(String.format("%s: %d event(s) out, %d in, %d unplaced, %d owner(s); prepare %d ms, apply %d ms%s%s",
                    label, out, in - rejected, unplaced, owners.size(), (t1 - t0) / 1_000_000, (t2 - t1) / 1_000_000,
                    mismatches == 0 ? "" : ", " + mismatches + " mismatch(es)",
                    samples.isEmpty() ? "" : "; samples now only in parked data may include: " + samples));
            String where = to.name() + " (" + (after.position(to.id()) + 1) + " of " + after.arrangements.size() + ")";
            if (mismatches > 0) toast(where + " — " + mismatches + " timeline(s) didn't match; see the log");
            else if (unplaced > 0) toast(where + " — " + unplaced + " item(s) unplaced (kept, not lost)");
            else toast(where);
        } catch (Throwable t) {
            Fields.MOD.log(label + " failed", t);
            toast(label + " failed; " + journal.outcome());
        }
    }

    /**
     * Events of {@code plan.addTo[i]} that Bitwig didn't take (not on the timeline after adding, or a clip whose
     * content isn't on the track, as an audio clip put on an instrument track): taken off again and kept as Unplaced
     * in the incoming slot, so nothing is lost when the arrangement is left again. Returns how many.
     */
    private static int keepRefused(Plan plan, int i, Journal journal) {
        Timelines.Slot s = plan.addTo.get(i);
        List<Rxc> events = plan.added.get(i);
        List<String> lines = plan.addedLines.get(i);
        java.util.Set<Object> present = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        present.addAll(Timelines.events(s));
        boolean clips = s.key().equals("clips") && plan.owner instanceof fwd;
        List<Rxc> landed = new ArrayList<>();
        int refused = 0;
        for (int k = 0; k < events.size(); k++) {
            Rxc event = events.get(k);
            boolean ok = present.contains(event) && (!clips || Timelines.withoutContent((fwd) plan.owner, List.of(event)) == 0);
            if (ok) { landed.add(event); continue; }
            if (present.contains(event)) journal.remove(s, event);
            plan.kept.computeIfAbsent(s.key(), key -> new ArrayList<>()).add(lines.get(k));
            refused++;
        }
        if (refused > 0) {
            Fields.MOD.log("placing: " + refused + " item(s) on " + Owners.label(plan.owner) + " / " + s.key()
                    + " weren't taken by Bitwig; kept as unplaced");
            events.clear();
            events.addAll(landed);
        }
        return refused;
    }

    // ---------- Undo-safe changes ----------

    /** Applies changes and remembers how to reverse each, so an error can roll back what was applied. */
    static final class Journal {
        private final Deque<Runnable> inverse = new ArrayDeque<>();
        private int stuck;
        private boolean done;

        void set(dgp field, hjh owner, String value) {
            if (owner == null) return;
            String old = field.VWV(owner);
            if (value.equals(old)) return;
            field.sxw(owner, value);
            inverse.push(() -> field.sxw(owner, old));
        }

        void remove(Timelines.Slot s, Rxc event) {
            s.timeline().sxw(event, false); // off the timeline, as Bitwig's own cue move does
            inverse.push(() -> s.timeline().upb(event));
        }

        void add(Timelines.Slot s, Rxc event) {
            s.timeline().upb(event);
            inverse.push(() -> s.timeline().sxw(event, false));
        }

        void push(Runnable undo) { inverse.push(undo); }

        void rollBack(Throwable cause) {
            Fields.MOD.log("rolling back " + inverse.size() + " change(s) after: " + cause);
            while (!inverse.isEmpty()) {
                try { inverse.pop().run(); } catch (Throwable t) { stuck++; Fields.MOD.log("rollback step failed", t); }
            }
        }

        /** The change is complete and its Undo step closed: whatever fails from here on, it stays. */
        void done() { done = true; }

        /** For the message after a failure: what state the project is in. */
        String outcome() {
            if (done) return "the change itself was made, a check after it failed (see the log)";
            if (stuck > 0 || !inverse.isEmpty()) return "not everything could be put back: press Undo once (see the log)";
            return "nothing changed (see the log)";
        }
    }

    /** "Verse copy", or "Verse copy 2", 3 ... when that name is taken. */
    private static String copyName(Index index, String name) {
        String base = name + " copy";
        for (int n = 1; ; n++) {
            String candidate = n == 1 ? base : base + " " + n;
            if (index.arrangements.stream().noneMatch(a -> a.name().equalsIgnoreCase(candidate))) return candidate;
        }
    }

    static void toast(String text) { Notifications.toast("Arrangements: " + text); }

    /** A toast from a background thread. */
    static void toastLater(String text) {
        try { bitwig.obf.dqY.qXe().asyncExec(() -> toast(text)); }
        catch (Throwable t) { Fields.MOD.log("couldn't show \"" + text + "\": " + t); } // Bitwig is exiting
    }

    /**
     * True, with a toast, while Bitwig is recording into the arranger. Switching then would park the clip still being
     * recorded and take it off the timeline while Bitwig keeps writing to it, so every operation that moves content
     * on or off the timelines refuses (DESIGN.md, "How it works"). The flag is the project's own
     * "is_recording_in_progress"; if it can't be read, the operation goes ahead as before.
     */
    static boolean recording(nB3 project, String what) {
        try {
            if (project != null && project.KsU().idn().KvU(project)) {
                toast("stop recording before " + what);
                return true;
            }
        } catch (Throwable t) {
            Fields.MOD.log("could not read the recording state: " + t);
        }
        return false;
    }
}
