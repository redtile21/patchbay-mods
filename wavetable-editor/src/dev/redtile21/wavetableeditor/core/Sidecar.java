package dev.redtile21.wavetableeditor.core;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The editor's own data for a table, beside it as {@code <name>.wt.json}: keyframes, the morph mode and whether it is
 * an LFO table. Bitwig never reads it; a table without one opens with no keyframes, as an audio table. Small, fixed JSON, written and read without a library.
 */
public final class Sidecar {

    public static final int VERSION = 1;

    /** What the sidecar holds. */
    public record Data(SortedSet<Integer> keyframes, Morph.Mode mode, boolean lfo) {
        public Data(SortedSet<Integer> keyframes, Morph.Mode mode) {
            this(keyframes, mode, false);
        }

        /** Nothing an audio table without keyframes wouldn't have: no sidecar needed. */
        boolean plain() {
            return keyframes.isEmpty() && !lfo;
        }
    }

    private Sidecar() {
    }

    public static File fileFor(File wt) {
        return new File(wt.getParentFile(), wt.getName() + ".json");
    }

    public static String toJson(Data d) {
        StringBuilder k = new StringBuilder();
        for (int i : d.keyframes()) k.append(k.length() == 0 ? "" : ", ").append(i);
        return "{\n  \"editor\": \"wavetable-editor\",\n  \"version\": " + VERSION + ",\n  \"keyframes\": [" + k
                + "],\n  \"morph\": \"" + d.mode().name().toLowerCase(java.util.Locale.ROOT) + "\",\n  \"table\": \""
                + (d.lfo() ? "lfo" : "audio") + "\"\n}\n";
    }

    /** Lenient: whatever can't be read is left at its default (no keyframes, spectral morph, audio). */
    public static Data fromJson(String json) {
        SortedSet<Integer> keys = new TreeSet<>();
        Matcher km = Pattern.compile("\"keyframes\"\\s*:\\s*\\[([^\\]]*)\\]").matcher(json);
        if (km.find()) {
            Matcher num = Pattern.compile("\\d+").matcher(km.group(1));
            while (num.find()) keys.add(Integer.parseInt(num.group()));
        }
        Morph.Mode mode = Morph.Mode.SPECTRAL;
        Matcher mm = Pattern.compile("\"morph\"\\s*:\\s*\"(\\w+)\"").matcher(json);
        if (mm.find() && mm.group(1).equalsIgnoreCase("crossfade")) mode = Morph.Mode.CROSSFADE;
        Matcher tm = Pattern.compile("\"table\"\\s*:\\s*\"(\\w+)\"").matcher(json);
        boolean lfo = tm.find() && tm.group(1).equalsIgnoreCase("lfo");
        return new Data(keys, mode, lfo);
    }

    /** The sidecar for {@code wt}, or null when there is none or it can't be read. */
    public static Data read(File wt) {
        File f = fileFor(wt);
        if (!f.isFile()) return null;
        try {
            return fromJson(Files.readString(f.toPath(), StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** Writes it (atomically); with nothing to keep (audio, no keyframes), removes an old one instead. */
    public static void write(File wt, Data d) throws IOException {
        File f = fileFor(wt);
        if (d.plain()) {
            Files.deleteIfExists(f.toPath());
            return;
        }
        File tmp = new File(f.getParentFile(), f.getName() + ".tmp");
        Files.writeString(tmp.toPath(), toJson(d), StandardCharsets.UTF_8);
        Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }
}
