import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.GZIPInputStream;

/**
 * A Patchbay remap file `<old build>__<new build>.tsv.gz`, as in a map pack's `remap/` folder:
 * {@code C old new}, {@code M|F oldOwner oldName oldDesc newOwner newName newDesc}, {@code H class parent}.
 * Names are Bitwig's raw internal names: classes with no package have none (the compile jar moves them to
 * {@code bitwig/obf}, see {@link #jar}).
 */
final class Remap {
    /** old internal name → new internal name */
    final Map<String, String> classes = new HashMap<>();
    /** "M|F TAB owner TAB name TAB desc" (old) → the same (new) */
    final Map<String, String> members = new HashMap<>();

    static Remap load(Path file) throws IOException {
        Remap r = new Remap();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(
                new GZIPInputStream(Files.newInputStream(file)), StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null; ) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] p = line.split("\t", -1);
                switch (p[0]) {
                    case "C" -> r.classes.put(p[1], p[2]);
                    case "M", "F" -> r.members.put(p[0] + "\t" + p[1] + "\t" + p[2] + "\t" + p[3],
                            p[0] + "\t" + p[4] + "\t" + p[5] + "\t" + p[6]);
                    default -> { }
                }
            }
        }
        return r;
    }

    /** A raw internal name as the compile jar has it: package-less classes are in bitwig/obf. */
    static String jar(String raw) { return raw.contains("/") ? raw : "bitwig/obf/" + raw; }

    /** The compile jar's internal name back to Bitwig's raw one. */
    static String raw(String jar) { return jar.startsWith("bitwig/obf/") ? jar.substring("bitwig/obf/".length()) : jar; }

    private static final Pattern REF = Pattern.compile("L([^;]+);");

    static String jarDesc(String desc) { return map(desc, Remap::jar); }

    static String rawDesc(String desc) { return map(desc, Remap::raw); }

    static String map(String desc, java.util.function.Function<String, String> f) {
        Matcher m = REF.matcher(desc);
        StringBuilder out = new StringBuilder();
        while (m.find()) m.appendReplacement(out, Matcher.quoteReplacement("L" + f.apply(m.group(1)) + ";"));
        return m.appendTail(out).toString();
    }
}
