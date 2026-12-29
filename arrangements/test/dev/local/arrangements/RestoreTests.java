package dev.local.arrangements;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** Offline checks of the backup format and of what Restore does to the list of arrangements. Run by run-tests.sh. */
public final class RestoreTests {
    private static int failed;

    private static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (!ok) failed++;
    }

    private static Index list(String active, String... idSlot) {
        Index index = new Index();
        for (String s : idSlot) {
            String[] p = s.split(":");
            index.arrangements.add(new Index.Arrangement(p[0], Integer.parseInt(p[1]), "name " + p[0]));
        }
        index.active = active;
        return index;
    }

    private static Backup.OwnerCopy track(String id, String name, String live, String... slots) {
        Map<String, List<byte[]>> events = live == null ? Map.of() : Map.of("clips", List.of(live.getBytes()));
        String[] all = new String[Fields.SLOTS];
        java.util.Arrays.fill(all, "");
        System.arraycopy(slots, 0, all, 0, slots.length);
        return new Backup.OwnerCopy(id, name, id.equals("id2") ? "ff7f19" : "", !id.equals("global"), events, all);
    }

    private static Backup.Snapshot save(Index index, Backup.OwnerCopy... owners) {
        return new Backup.Snapshot(java.time.Instant.EPOCH, index.format(), List.of(owners), true);
    }

    private static long keptCopies(File dir) { return java.util.Arrays.stream(dir.list()).filter(n -> n.contains("(kept ")).count(); }

    /** What runs in the background after a save, on files in {@code dir}. */
    private static void backgroundWrite(File dir) throws Exception {
        Index index = list("b", "a:0", "b:1");
        File song = new File(dir, "Song.bwproject"), backup = Backup.fileFor(song), trash = Trash.fileFor(song);
        Backup.OwnerCopy bass = track("id1", "Bass", "bass now", "clips\tT~x"), keys = track("id2", "Keys\tL", "keys now", "clips\tT~y");
        Backup.OwnerCopy global = track("global", "Global", null), empty = track("id3", "Empty", null);
        Backup.Snapshot first = save(index, bass, keys, empty, global);
        String bassNow = Codec.writeTagged("bass now".getBytes()), keysNow = Codec.writeTagged("keys now".getBytes());
        check(Backup.format(first).equals("arrangements-backup 1\nsaved 1970-01-01T00:00:00Z\nindex\n\t"
                + index.format().replace("\n", "\n\t") + "\nowner id1\tBass\nlive\n\tclips\t" + bassNow + "\nslot 0\n\tclips\tT~x\n"
                + "owner id2\tKeys L\ncolor ff7f19\nlive\n\tclips\t" + keysNow + "\nslot 0\n\tclips\tT~y\ntimelines all\n"),
                "the backup's text is what 0.5.4-dev.1 wrote, plus the track's color");
        check(first.ids().equals(java.util.Set.of("id1", "id2", "id3")), "every track counts as present, an empty one too");

        Backup.write(first, song, song, 0);
        Backup.Contents read = Backup.read(backup);
        check(read.owners().get(1).color().equals("ff7f19") && read.owners().get(0).color().isEmpty(), "a track's color reads back");
        check(read.owners().size() == 2 && new String(Codec.decode(bassNow)).equals("bass now") && read.allLive()
                && !trash.exists() && keptCopies(dir) == 0, "the first backup reads back, with no trash and no copies");

        Backup.write(save(index, bass, global), song, song, 0);
        List<Trash.Entry> entries = Trash.read(trash);
        check(entries.size() == 1 && entries.get(0).title().equals("Keys L") && entries.get(0).items() == 2
                && entries.get(0).color().equals("ff7f19")
                && Backup.read(backup).owners().size() == 1 && keptCopies(dir) == 0, "a deleted track goes to the trash, once");
        Backup.write(save(index, bass, global), song, song, 0);
        check(Trash.read(trash).size() == 1, "the next save doesn't add it again");

        Files.delete(trash.toPath());
        Files.createDirectories(new File(trash, "in the way").toPath()); // the trash can't be written
        Backup.write(save(index, global), song, song, 0);
        check(keptCopies(dir) == 1 && Backup.read(backup).owners().isEmpty(),
                "a deleted track that can't go to the trash: the previous backup is kept");
        Files.writeString(backup.toPath(), "damaged");
        Backup.write(save(index, bass, global), song, song, 0);
        check(keptCopies(dir) == 2 && Backup.read(backup).owners().size() == 1, "a damaged backup is kept and replaced");
        Backup.write(save(list("y", "x:0", "y:1"), bass, global), song, song, 0);
        check(keptCopies(dir) == 3, "a backup with other arrangements is kept");

        File moved = new File(dir, "New/Song 2.bwproject");
        Files.createDirectories(moved.getParentFile().toPath());
        Backup.write(save(list("y", "x:0", "y:1"), global), song, moved, 0);
        check(Backup.fileFor(moved).isFile() && Trash.read(Trash.fileFor(moved)).size() == 1 && keptCopies(moved.getParentFile()) == 0,
                "Save As: the new folder gets the backup, and the track deleted since goes to its trash");
        check(Samples.stored(list("a", "a:0", "b:2", "c:99"), track("id", "T", null, "s0", "s1", "s2").slots()).equals(List.of("s0", "s2")),
                "samples are looked for in the listed arrangements only");
    }

    private static void waiting() {
        List<Integer> order = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        for (int i = 0; i < 3; i++) {
            int n = i;
            Backup.inBackground(() -> {
                try { Thread.sleep(60); } catch (InterruptedException ignored) { }
                order.add(n);
            });
        }
        check(Backup.finishPending() && order.equals(List.of(0, 1, 2)), "closing waits for every backup, written in order");
        check(Backup.finishPending(), "with nothing to wait for it goes on");
    }

    private static void messages() {
        Engine.Journal clean = new Engine.Journal();
        clean.push(() -> { });
        clean.rollBack(new Exception("test"));
        check(clean.outcome().startsWith("nothing changed"), "a complete rollback: nothing changed");
        Engine.Journal stuck = new Engine.Journal();
        stuck.push(() -> { });
        stuck.push(() -> { throw new IllegalStateException("test"); });
        stuck.rollBack(new Exception("test"));
        check(stuck.outcome().startsWith("not everything"), "a failed rollback step is said");
        Engine.Journal done = new Engine.Journal();
        done.push(() -> { });
        done.done();
        check(done.outcome().startsWith("the change itself was made"), "a failure after the change doesn't say nothing changed");
    }

    public static void main(String[] args) throws Exception {
        Index backup = list("b", "a:0", "b:1", "c:2");

        RestorePlan lost = RestorePlan.of(backup, null);
        check(lost.index.format().equals(backup.format()) && lost.liveSlot == -1 && lost.kept.isEmpty(),
                "a project without a list gets the backup's list as it was");

        RestorePlan same = RestorePlan.of(backup, list("b", "a:0", "b:1", "c:2"));
        check(same.index.active.equals("b") && same.liveSlot == -1 && same.kept.equals(Map.of(1, 1)),
                "the same arrangement showing: its timeline stays, the others come from the backup");

        RestorePlan switched = RestorePlan.of(backup, list("a", "a:0", "b:1", "c:2"));
        check(switched.index.active.equals("a"), "after a switch the arrangement on screen keeps its name");
        check(switched.liveSlot == 1 && switched.liveSlotNow == 1,
                "after a switch the backup's timelines go to the arrangement that was showing");
        check(switched.kept.equals(Map.of(0, 0)), "after a switch the shown arrangement's older stored copy isn't restored over it");

        RestorePlan started = RestorePlan.of(backup, list("y", "x:0", "y:1"));
        check(started.added == 2 && started.index.arrangements.size() == 5 && started.index.active.equals("y"),
                "a new list started without restoring is kept next to the backup's");
        check(started.kept.equals(Map.of(3, 0, 4, 1)), "its arrangements move to free slots");
        check(started.liveSlot == 1 && started.liveSlotNow == -1, "the backup's timelines still find their arrangement");
        check(started.index.arrangements.stream().map(Index.Arrangement::slot).distinct().count() == 5, "no two share a slot");

        Index full = new Index();
        for (int i = 0; i < Fields.SLOTS; i++) full.arrangements.add(new Index.Arrangement("f" + i, i, "f" + i));
        full.active = "f0";
        check(RestorePlan.of(full, list("x", "x:0")) == null, "more arrangements than slots: refused");
        check(backup.arrangements.size() == 3 && backup.active.equals("b"), "planning leaves the backup's list alone");

        check(RestorePlan.related(backup, list("c", "c:4")), "one shared arrangement: the same project");
        check(!RestorePlan.related(backup, list("x", "x:0", "y:1")), "a list started anew isn't the backup's");

        Path dir = Files.createTempDirectory("arrangements-test");
        Path file = dir.resolve("Song.arrangements");
        String body = "arrangements-backup 1\nsaved now\nindex\n\t" + backup.format().replace("\n", "\n\t")
                + "\nowner id1\tBass\nlive\n\tclips\tT~one\nslot 0\n\tclips\tT~two\n\tclips\tT~three\n";
        Files.writeString(file, body);
        Backup.Contents old = Backup.read(file.toFile());
        check(!old.allLive() && old.index().format().equals(backup.format()) && old.parkedItems() == 2
                && old.owners().get(0).live().equals("clips\tT~one"), "a backup from 0.5.3 reads as before");
        Files.writeString(file, body + "owner global\tGlobal\nlive\n\tcue\tT~cue\ntimelines all\n");
        Backup.Contents now = Backup.read(file.toFile());
        check(now.allLive() && now.owners().size() == 2 && now.owners().get(1).live().equals("cue\tT~cue"),
                "a new backup holds the global track's timelines and says so");
        Files.delete(file);

        backgroundWrite(dir.toFile());
        waiting();
        messages();
        try (var all = Files.walk(dir)) { all.sorted(java.util.Comparator.reverseOrder()).forEach(f -> f.toFile().delete()); }

        System.out.println(failed == 0 ? "TESTS_OK" : "TESTS_FAILED " + failed);
        if (failed > 0) System.exit(1);
    }
}
