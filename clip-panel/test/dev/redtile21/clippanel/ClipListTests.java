package dev.redtile21.clippanel;

import java.util.List;

/** Offline checks of searching the list and of moving in it with the arrow keys. Run by run-tests.sh. */
public final class ClipListTests {
    private static int failed;

    private static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (!ok) failed++;
    }

    private static ClipEntry clip(String name, String track, ClipKind kind) {
        return new ClipEntry(new Object(), kind, name, track, 4, name, 1, List.of(), null);
    }

    public static void main(String[] args) {
        ClipEntry verse = clip("Verse Bass", "Synth", ClipKind.NOTE);
        check(ClipList.matches(verse, ClipKind.ALL, ""), "no search: every clip");
        check(ClipList.matches(verse, ClipKind.ALL, "bass") && ClipList.matches(verse, ClipKind.ALL, "synth"),
                "the clip's name and the track's name, in any case");
        check(!ClipList.matches(verse, ClipKind.ALL, "drum"), "no match");
        check(ClipList.matches(verse, ClipKind.NOTE, "bass") && !ClipList.matches(verse, ClipKind.AUDIO, "bass"),
                "the kind filter and the search both count");
        check(!verse.parked() && verse.origin() == null, "a clip on screen has no stored origin");

        boolean[] rows = {false, true, false, true, true, false};
        check(ClipList.step(rows, -1, 1) == 1 && ClipList.step(rows, -1, -1) == 1, "nothing selected: the first visible row");
        check(ClipList.step(rows, 1, 1) == 3 && ClipList.step(rows, 3, -1) == 1, "hidden rows are skipped");
        check(ClipList.step(rows, 4, 1) == 4 && ClipList.step(rows, 1, -1) == 1, "the ends stay where they are");
        check(ClipList.step(rows, 2, 1) == 1, "the selected row hidden by a search: the first visible row");
        check(ClipList.step(rows, 99, 1) == 1, "a selection from a longer list: the first visible row");
        check(ClipList.step(new boolean[3], 1, 1) == -1 && ClipList.step(new boolean[0], -1, 1) == -1, "nothing visible: none");
        System.out.println(failed == 0 ? "TESTS_OK" : "TESTS_FAILED " + failed);
        if (failed > 0) System.exit(1);
    }
}
