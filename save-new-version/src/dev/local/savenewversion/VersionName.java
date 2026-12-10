package dev.local.savenewversion;

import java.io.File;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Works out the file name of the next version of a project file. Plain Java, no Bitwig names. */
final class VersionName {
    private static final String EXT = ".bwproject";
    private static final Pattern SUFFIX = Pattern.compile("^(.*?)(?:-(\\d{12}|\\d{10}|\\d{1,4}))?$");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("ddMMyyHHmm");
    /** With seconds, for a second save within the same minute (which would otherwise overwrite the first). */
    private static final DateTimeFormatter STAMP_SECONDS = DateTimeFormatter.ofPattern("ddMMyyHHmmss");

    private VersionName() {}

    /** The file to save the next version to, or {@code current} when the name isn't a .bwproject. */
    static File next(File current, boolean byDate) {
        String name = current.getName();
        // case-insensitive, as on macOS and Windows; the file keeps the extension as it was written
        if (!name.toLowerCase(java.util.Locale.ROOT).endsWith(EXT)) return current;
        String ext = name.substring(name.length() - EXT.length());
        String stem = name.substring(0, name.length() - EXT.length());
        Matcher m = SUFFIX.matcher(stem);
        String base = m.matches() && !m.group(1).isEmpty() ? m.group(1) : stem;
        File dir = current.getParentFile();
        if (byDate) {
            LocalDateTime now = LocalDateTime.now();
            File minute = new File(dir, base + "-" + STAMP.format(now) + ext);
            if (!minute.exists()) return minute;
            File second = new File(dir, base + "-" + STAMP_SECONDS.format(now) + ext);
            if (!second.exists()) return second;
            // two saves in the same second: fall through to the next free number
        }
        int highest = 1;
        File[] siblings = dir == null ? null : dir.listFiles();
        if (siblings != null) {
            Pattern mine = Pattern.compile(Pattern.quote(base) + "-(\\d{1,4})" + Pattern.quote(EXT), Pattern.CASE_INSENSITIVE);
            for (File f : siblings) {
                Matcher n = mine.matcher(f.getName());
                if (n.matches()) highest = Math.max(highest, Integer.parseInt(n.group(1)));
            }
        }
        File next = new File(dir, base + "-" + (highest + 1) + ext);
        while (next.exists()) next = new File(dir, base + "-" + (++highest + 1) + ext); // e.g. a name the pattern misses
        return next;
    }
}
