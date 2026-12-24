package dev.local.arrangements;

import java.nio.file.Files;
import java.nio.file.Path;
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
        Files.delete(dir);

        System.out.println(failed == 0 ? "TESTS_OK" : "TESTS_FAILED " + failed);
        if (failed > 0) System.exit(1);
    }
}
