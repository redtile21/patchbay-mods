package dev.local.savenewversion;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

/** The names Save New Version gives, in a temporary folder. Run through tools/check.py ("save new version"). */
public final class VersionNameTest {
    private static int failures;

    public static void main(String[] args) throws Exception {
        number("Song.bwproject", "Song-2.bwproject");
        number("Song-2.bwproject", "Song-3.bwproject");
        number("Song.bwproject", "Song-8.bwproject", "Song-2.bwproject", "Song-7.bwproject"); // after the highest, no gap filled
        number("Song-2.bwproject", "Song-8.bwproject", "Song-7.bwproject");                   // from an older version too
        number("Song.BWPROJECT", "Song-2.BWPROJECT");
        number("Song.bwproject", "Song-4.bwproject", "song-3.BWPROJECT");
        number("Song.bwproject", "Song-2.bwproject", "Songs-9.bwproject", "My Song-9.bwproject"); // other projects don't count
        number("A+B (mix).bwproject", "A+B (mix)-2.bwproject");
        number("Song-1411260633.bwproject", "Song-2.bwproject"); // a dated version goes on by number
        number("-5.bwproject", "-5-2.bwproject");
        number("notes.txt", "notes.txt");

        Path dir = Files.createTempDirectory("version-name");
        File song = touch(dir, "Song-3.bwproject");
        File first = VersionName.next(song, true);
        check("dated name " + first.getName(), first.getName().matches("Song-\\d{10}\\.bwproject"));
        for (int i = 0; i < 4; i++) { // saves in quick succession never meet an existing file
            File next = VersionName.next(song, true);
            check("a new file each time: " + next.getName(), next.createNewFile());
        }
        clear(dir);
        if (failures > 0) { System.out.println("VERSION_NAME_TESTS_FAILED " + failures); System.exit(1); }
        System.out.println("VERSION_NAME_TESTS_OK");
    }

    private static void number(String current, String expected, String... others) throws Exception {
        Path dir = Files.createTempDirectory("version-name");
        File file = touch(dir, current);
        for (String other : others) touch(dir, other);
        String got = VersionName.next(file, false).getName();
        check(current + " -> " + got + ", expected " + expected, got.equals(expected));
        clear(dir);
    }

    private static File touch(Path dir, String name) throws Exception {
        File f = dir.resolve(name).toFile();
        f.createNewFile();
        return f;
    }

    private static void clear(Path dir) throws Exception {
        for (File f : dir.toFile().listFiles()) f.delete();
        Files.delete(dir);
    }

    private static void check(String what, boolean ok) {
        if (!ok) { failures++; System.out.println("FAILED " + what); }
    }
}
