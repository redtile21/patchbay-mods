package dev.local.arrangements;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Offline checks of what the mod stores: the list, the slots' text, the trash, sample paths, file names. Run by run-tests.sh. */
public final class FormatTests {
    private static int failed;

    private static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (!ok) failed++;
    }

    private interface Job { void run() throws Exception; }

    private static boolean fails(Job job) {
        try { job.run(); return false; } catch (Exception e) { return true; }
    }

    private static void index() {
        Index none = Index.parse(null);
        check(none.arrangements.size() == 1 && none.active().name().equals("Arrangement 1") && none.active().slot() == 0,
                "a project without a list has one arrangement, in slot 0");
        String text = "arrangements 1\nactive b\na a\t0\tVerse\na b\t2\tDrop\u00e9 \u2013 2";
        Index two = Index.parse(text);
        check(two.format().equals(text), "a list reads back as it was written");
        check(two.position("b") == 1 && two.position("x") == -1 && two.find("x") == null, "arrangements are found by id");
        check(two.freeSlot() == 1, "the first free slot is between two used ones");
        check(Index.parse(text + "\nlater something\n").format().equals(text), "a line from a later version is skipped");
        check(Index.parse("arrangements 1\nactive gone\na a\t0\tVerse").active.equals("a"), "an unknown active arrangement: the first one");
        check(fails(() -> Index.parse("arrangements 2\nactive a")), "a newer format is refused");
        check(fails(() -> Index.parse("something else")), "text that isn't a list is refused");
        Index odd = new Index();
        odd.arrangements.add(new Index.Arrangement("a", 0, "Tab\there\nand  "));
        odd.arrangements.add(new Index.Arrangement("b", 1, " "));
        odd.active = "a";
        Index back = Index.parse(odd.format());
        check(back.arrangements.size() == 2 && back.find("a").name().equals("Tab here and") && back.find("b").name().equals("Arrangement"),
                "names with tabs, line breaks or nothing in them can't break the list");
        Index copy = two.copy();
        copy.arrangements.remove(0);
        check(two.arrangements.size() == 2, "a copy can change without the original");
        Index names = new Index();
        names.arrangements.add(new Index.Arrangement("a", 0, "arrangement 1"));
        names.arrangements.add(new Index.Arrangement("b", 1, "Arrangement 3"));
        check(names.nextName().equals("Arrangement 2"), "a new arrangement gets the first free number");
        Index full = new Index();
        for (int i = 0; i < Fields.SLOTS; i++) full.arrangements.add(new Index.Arrangement("f" + i, i, "f"));
        check(full.freeSlot() == -1, "no free slot when every one is taken");
    }

    private static void codec() {
        byte[] bytes = new byte[5000];
        new java.util.Random(1).nextBytes(bytes);
        String tagged = Codec.writeTagged(bytes), compact = Codec.encode(bytes), plain = Base64.getEncoder().encodeToString(bytes);
        check(Codec.isTagged(tagged) && !Codec.isTagged(compact) && !Codec.isTagged(plain), "the three stored formats are told apart");
        check(java.util.Arrays.equals(Codec.decode(tagged), bytes) && java.util.Arrays.equals(Codec.decode(compact), bytes)
                && java.util.Arrays.equals(Codec.decode(plain), bytes), "all three give the same bytes back");
        check(tagged.indexOf('\n') < 0 && tagged.indexOf('\t') < 0, "a stored line has no tab or line break of its own");
        check(fails(() -> Codec.decode(tagged.substring(0, tagged.length() / 2 / 4 * 4))), "a line cut short is an error, not half a clip");
        Map<String, List<String>> data = new LinkedHashMap<>();
        data.put("clips", List.of("T~a", "T~b"));
        data.put("lane\u00a0x", List.of("T~c"));
        String text = Codec.format(data);
        check(Codec.parse(text).equals(data) && Codec.count(data) == 3 && text.equals("clips\tT~a\nclips\tT~b\nlane\u00a0x\tT~c"),
                "a slot reads back, its lines in order");
        check(Codec.parse(null).isEmpty() && Codec.parse("").isEmpty() && Codec.parse("\n \n").isEmpty(), "an empty slot holds nothing");
        check(Codec.parse("T~old").equals(Map.of("clips", List.of("T~old"))), "a line without a key is a clip");
    }

    private static void trash(File dir) throws Exception {
        File song = new File(dir, "My.Song.bwproject"), file = Trash.fileFor(song);
        check(file.getName().equals("My.Song.arrangements-trash") && Trash.read(file).isEmpty(), "no trash file: an empty trash");
        long now = System.currentTimeMillis(), day = 24L * 3600 * 1000;
        List<Trash.Part> parts = List.of(new Trash.Part("id1", "Bass\t1", "Verse", "clips\tT~x\nclips\tT~y"), new Trash.Part("-", "", "", ""));
        Trash.Entry track = new Trash.Entry(now - 29 * day, "track", "Bass\n1", parts);
        Trash.Entry old = new Trash.Entry(now - 31 * day, "arrangement", "Old", List.of(new Trash.Part("global", "Global", "Old", "cue\tT~z")));
        Trash.write(file, List.of(old, track));
        List<Trash.Entry> read = Trash.read(file);
        check(read.size() == 1 && read.get(0).title().equals("Bass 1") && read.get(0).time() == track.time(),
                "entries are kept for 30 days; the title's line break is gone");
        check(read.get(0).items() == 2 && read.get(0).parts().size() == 2 && read.get(0).parts().get(0).ownerName().equals("Bass 1")
                && read.get(0).parts().get(0).data().equals(parts.get(0).data()) && read.get(0).parts().get(1).data().isEmpty(),
                "its parts read back, an empty one too");
        Trash.add(song, new Trash.Entry(now, "arrangement", "Verse", List.of(new Trash.Part("id1", "Bass", "Verse", "clips\tT~v"))));
        check(Trash.read(file).size() == 2 && Trash.read(file).get(1).title().equals("Verse"), "a new entry goes after the others");
        Trash.write(file, List.of(old));
        check(!file.exists(), "a trash with nothing left in it is deleted");
        Files.writeString(file.toPath(), Trash.HEADER + "\nentry " + now + "\ttrack\tBass\ncolor ff7f19\npart id1\tBass\tVerse\n\tclips\tT~x\n");
        check(Trash.read(file).size() == 1 && Trash.read(file).get(0).items() == 1, "a dev build's deleted track with a color still reads");
        Files.writeString(file.toPath(), "something else");
        check(fails(() -> Trash.read(file)) && fails(() -> Trash.add(song, track)) && Files.readString(file.toPath()).equals("something else"),
                "a file that isn't a trash is refused and left alone");
        Files.delete(file.toPath());
    }

    private static void backup(File dir) throws Exception {
        File file = new File(dir, "b.arrangements");
        Files.writeString(file.toPath(), "arrangements-backup 2\n");
        check(fails(() -> Backup.read(file)), "a backup from a newer version is refused");
        Files.writeString(file.toPath(), "");
        check(fails(() -> Backup.read(file)), "an empty backup file is refused");
        Files.writeString(file.toPath(), "arrangements-backup 1\nindex\n\tarrangements 1\n\tactive a\n\ta a\t0\tVerse\nlater 1\n\twith data\n"
                + "owner id1\tBass\ntrack\n\twhole\nslot 0\n\tclips\tT~one\n");
        Backup.Contents c = Backup.read(file);
        check(c.owners().size() == 1 && c.parkedItems() == 1 && c.index().active().name().equals("Verse"),
                "unknown lines are skipped with their data, and an old whole-track copy isn't counted");
        check(Backup.fileFor(new File(dir, "Song")).getName().equals("Song.arrangements"), "a project name without an extension");
        Files.delete(file.toPath());
    }

    /** A string the way the compact format writes it: a 4-byte length and UTF-8. */
    private static void counted(ByteArrayOutputStream out, String s) throws IOException {
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        out.write(new byte[] { 0, 0, (byte) (b.length >> 8), (byte) b.length });
        out.write(b);
    }

    private static void ended(ByteArrayOutputStream out, String s) throws IOException {
        out.write(1);
        out.write(s.getBytes(StandardCharsets.US_ASCII));
        out.write(0);
    }

    private static void samples() throws Exception {
        ByteArrayOutputStream mac = new ByteArrayOutputStream();
        for (String s : List.of("K\u00efck.wav", "samples/K\u00efck.wav", "/Users/me/Song/samples/K\u00efck.wav", "Tom.wav", "drums/Tom.wav")) counted(mac, s);
        Map<String, Samples.Ref> refs = new LinkedHashMap<>();
        Samples.scan(mac.toByteArray(), false, refs);
        check(refs.keySet().equals(Set.of("samples/K\u00efck.wav"))
                && refs.get("samples/K\u00efck.wav").absolutes().equals(Set.of("/Users/me/Song/samples/K\u00efck.wav")),
                "a project's sample is found with its place on the disk; a library sample isn't one");
        ByteArrayOutputStream win = new ByteArrayOutputStream();
        for (String s : List.of("Snare.wav", "samples/Snare.wav", "C:\\Music\\Snare.wav", "\\\\nas\\music\\Snare.wav")) ended(win, s);
        refs.clear();
        Samples.scan(win.toByteArray(), true, refs);
        check(refs.size() == 1 && refs.get("samples/Snare.wav").absolutes().equals(Set.of("C:\\Music\\Snare.wav", "\\\\nas\\music\\Snare.wav")),
                "Windows drives and network folders count as places on the disk");
        String path = "/Users/me/" + "x".repeat(123 - 10 - 6) + "/a.wav";             // 123 bytes: its length byte is "{"
        ByteArrayOutputStream brace = new ByteArrayOutputStream();
        for (String s : List.of("a.wav", "samples/a.wav", path)) counted(brace, s);
        brace.write(0);
        refs.clear();
        Samples.scan(brace.toByteArray(), true, refs);
        check(refs.keySet().equals(Set.of("samples/a.wav")), "a length byte that looks like a letter doesn't make a folder of its own");
        String stored = "clips\t" + Codec.writeTagged(win.toByteArray()) + "\nclips\tT~damaged\ncue\tT~x";
        check(Samples.refs(List.of(stored)).size() == 1, "one damaged clip doesn't hide the others' samples");
    }

    private static void files(File dir) throws Exception {
        File song = new File(dir, "Song.bwproject");
        check(Export.target(song, "Verse").getName().equals("Song \u2013 Verse.bwproject"), "an export is named after its arrangement");
        check(Export.target(song, "A/B: \"x\"?").getName().equals("Song \u2013 A-B- -x--.bwproject")
                && Export.target(song, "..").getName().equals("Song \u2013 Arrangement...bwproject"), "names a file can't have are changed");
        File temp = new File(dir, "t.tmp"), target = new File(dir, "t.txt");
        Files.writeString(target.toPath(), "old");
        Files.writeString(temp.toPath(), "new");
        check(Replace.file(temp, target) == null && Files.readString(target.toPath()).equals("new") && !temp.exists(), "a finished file replaces the old one");
        check(fails(() -> Replace.file(temp, target)) && Files.readString(target.toPath()).equals("new"), "with nothing to put there, the old file stays");
        Files.delete(target.toPath());
    }

    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory("arrangements-formats");
        index();
        codec();
        trash(dir.toFile());
        backup(dir.toFile());
        samples();
        files(dir.toFile());
        List<String> left = new ArrayList<>(List.of(dir.toFile().list()));
        check(left.isEmpty(), "no temporary file is left behind " + left);
        Files.delete(dir);
        System.out.println(failed == 0 ? "FORMAT_TESTS_OK" : "TESTS_FAILED " + failed);
        if (failed > 0) System.exit(1);
    }
}
