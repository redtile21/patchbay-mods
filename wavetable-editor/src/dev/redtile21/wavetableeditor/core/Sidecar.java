package dev.redtile21.wavetableeditor.core;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The editor's own data for a table, beside it as {@code <name>.wt.json}: keyframes, the morph mode, whether it is
 * an LFO table, and the frames drawn as steps (their levels and glide, so they stay editable). Bitwig never reads it;
 * a table without one opens with no keyframes, as an audio table. Small, fixed JSON, written and read without a
 * library.
 */
public final class Sidecar {

    public static final int VERSION = 1;

    /** What the sidecar holds. */
    public record Data(SortedSet<Integer> keyframes, Morph.Mode mode, boolean lfo, SortedMap<Integer, Steps> steps) {
        public Data {
            steps = Collections.unmodifiableSortedMap(new TreeMap<>(steps));
        }

        public Data(SortedSet<Integer> keyframes, Morph.Mode mode, boolean lfo) {
            this(keyframes, mode, lfo, new TreeMap<>());
        }

        public Data(SortedSet<Integer> keyframes, Morph.Mode mode) {
            this(keyframes, mode, false);
        }

        /** Nothing an audio table without keyframes or steps wouldn't have: no sidecar needed. */
        boolean plain() {
            return keyframes.isEmpty() && !lfo && steps.isEmpty();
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
                + (d.lfo() ? "lfo" : "audio") + "\"" + stepsJson(d.steps()) + "\n}\n";
    }

    private static String stepsJson(Map<Integer, Steps> steps) {
        if (steps.isEmpty()) return "";
        StringBuilder b = new StringBuilder(",\n  \"steps\": [");
        boolean first = true;
        for (Map.Entry<Integer, Steps> e : steps.entrySet()) {
            Steps st = e.getValue();
            StringBuilder l = new StringBuilder();
            StringBuilder g = new StringBuilder();
            for (int i = 0; i < st.count(); i++) {
                l.append(i == 0 ? "" : ", ").append(st.level(i)); // Double.toString reads back exactly
                g.append(i == 0 ? "" : ", ").append(st.glides(i) ? 1 : 0);
            }
            b.append(first ? "" : ",").append("\n    {\"frame\": ").append(e.getKey())
                    .append(", \"levels\": [").append(l).append("], \"glides\": [").append(g)
                    .append("], \"glide\": ").append(st.glide()).append(", \"curve\": ").append(st.curve())
                    .append(", \"edge\": ").append(st.edge()).append('}');
            first = false;
        }
        return b.append("\n  ]").toString();
    }

    private static final String NUMBER = "-?\\d+(?:\\.\\d+)?(?:[eE][-+]?\\d+)?";
    private static final Pattern STEP = Pattern.compile("\\{\\s*\"frame\"\\s*:\\s*(\\d+)([^{}]*)\\}");

    /** Lenient: whatever can't be read is left at its default (no keyframes, spectral morph, audio, no steps). */
    public static Data fromJson(String json) {
        String steps = "";
        int at = json.indexOf("\"steps\"");
        if (at >= 0) { // the step entries' own lists stay out of the lookups below
            steps = json.substring(at);
            json = json.substring(0, at);
        }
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
        return new Data(keys, mode, lfo, stepsFrom(steps));
    }

    /** The frames drawn as steps; an entry that can't be read is skipped (that frame opens as plain samples). */
    private static SortedMap<Integer, Steps> stepsFrom(String json) {
        SortedMap<Integer, Steps> out = new TreeMap<>();
        Matcher m = STEP.matcher(json);
        while (m.find()) {
            try {
                String body = m.group(2);
                double[] levels = numbers(list(body, "levels"));
                double[] g = numbers(list(body, "glides"));
                boolean[] glides = new boolean[levels.length];
                for (int i = 0; i < glides.length; i++) glides[i] = i >= g.length || g[i] != 0;
                out.put(Integer.parseInt(m.group(1)), new Steps(levels, glides, value(body, "glide"),
                        value(body, "curve"), (int) value(body, "edge")));
            } catch (RuntimeException ignored) {
                // a damaged entry
            }
        }
        return out;
    }

    private static String list(String body, String key) {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*\\[([^\\]]*)\\]").matcher(body);
        return m.find() ? m.group(1) : "";
    }

    private static double value(String body, String key) {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*(" + NUMBER + ")").matcher(body);
        return m.find() ? Double.parseDouble(m.group(1)) : 0;
    }

    private static double[] numbers(String s) {
        Matcher m = Pattern.compile(NUMBER).matcher(s);
        List<Double> v = new ArrayList<>();
        while (m.find()) v.add(Double.parseDouble(m.group()));
        double[] out = new double[v.size()];
        for (int i = 0; i < out.length; i++) out[i] = v.get(i);
        return out;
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

    /** Writes it (atomically); with nothing to keep (audio, no keyframes, no steps), removes an old one instead. */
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
