package dev.redtile21.wigtable.core;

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
 * an LFO, Filter or Shaper table, and the frames drawn as steps or curves (their levels, glide and points, so they stay editable). Bitwig never reads it;
 * a table without one opens with no keyframes, as an audio table. Small, fixed JSON, written and read without a
 * library.
 */
public final class Sidecar {

    public static final int VERSION = 1;

    /** What the sidecar holds. */
    public record Data(SortedSet<Integer> keyframes, Morph.Mode mode, EditorModel.TableMode table,
            SortedMap<Integer, Drawn> drawn) {
        public Data {
            drawn = Collections.unmodifiableSortedMap(new TreeMap<>(drawn));
            if (table == null) table = EditorModel.TableMode.AUDIO;
        }

        public Data(SortedSet<Integer> keyframes, Morph.Mode mode, boolean lfo, SortedMap<Integer, Drawn> drawn) {
            this(keyframes, mode, lfo ? EditorModel.TableMode.LFO : EditorModel.TableMode.AUDIO, drawn);
        }

        public Data(SortedSet<Integer> keyframes, Morph.Mode mode, boolean lfo) {
            this(keyframes, mode, lfo, new TreeMap<>());
        }

        public boolean lfo() {
            return table == EditorModel.TableMode.LFO;
        }

        public Data(SortedSet<Integer> keyframes, Morph.Mode mode) {
            this(keyframes, mode, false);
        }

        /** Nothing an audio table without keyframes or drawn frames wouldn't have: no sidecar needed. */
        boolean plain() {
            return keyframes.isEmpty() && table == EditorModel.TableMode.AUDIO && drawn.isEmpty();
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
        return "{\n  \"editor\": \"wigtable\",\n  \"version\": " + VERSION + ",\n  \"keyframes\": [" + k
                + "],\n  \"morph\": \"" + d.mode().name().toLowerCase(java.util.Locale.ROOT) + "\",\n  \"table\": \""
                + d.table().name().toLowerCase(java.util.Locale.ROOT) + "\"" + stepsJson(d.drawn()) + curvesJson(d.drawn()) + "\n}\n";
    }

    private static String curvesJson(Map<Integer, Drawn> drawn) {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<Integer, Drawn> e : drawn.entrySet()) {
            if (!(e.getValue() instanceof Curve c)) continue;
            StringBuilder x = new StringBuilder();
            StringBuilder y = new StringBuilder();
            StringBuilder bend = new StringBuilder();
            StringBuilder hold = new StringBuilder();
            for (int i = 0; i < c.count(); i++) {
                x.append(i == 0 ? "" : ", ").append(c.x(i));
                y.append(i == 0 ? "" : ", ").append(c.y(i));
                if (i < c.count() - 1) {
                    bend.append(i == 0 ? "" : ", ").append(c.bend(i));
                    hold.append(i == 0 ? "" : ", ").append(c.hold(i) ? 1 : 0);
                }
            }
            b.append(b.length() == 0 ? "" : ",").append("\n    {\"curve\": ").append(e.getKey())
                    .append(", \"x\": [").append(x).append("], \"y\": [").append(y).append("], \"bend\": [")
                    .append(bend).append("], \"hold\": [").append(hold).append("], \"loop\": ")
                    .append(c.loop() ? 1 : 0).append(bitwigJson(c)).append('}');
        }
        return b.length() == 0 ? "" : ",\n  \"curves\": [" + b + "\n  ]";
    }

    /** Which segments bend as Bitwig's do, and what the .bwcurve it came from says; nothing for other curves. */
    private static String bitwigJson(Curve c) {
        StringBuilder b = new StringBuilder();
        boolean any = false;
        for (int j = 0; j < c.count() - 1; j++) {
            b.append(j == 0 ? "" : ", ").append(c.bitwig(j) ? 1 : 0);
            any |= c.bitwig(j);
        }
        String out = any ? ", \"bitwig\": [" + b + "]" : "";
        CurveInfo i = c.info();
        if (i == null) return out;
        return out + ", \"kind\": " + text(i.kind().label()) + ", \"name\": " + text(i.name())
                + ", \"creator\": " + text(i.creator()) + ", \"description\": " + text(i.description())
                + ", \"category\": " + text(i.category()) + ", \"tags\": " + text(i.tags())
                + ", \"grid_x\": " + i.gridX() + ", \"grid_y\": " + i.gridY() + ", \"grid_on\": " + (i.gridOn() ? 1 : 0)
                + ", \"hold_at\": " + i.hold() + ", \"loop_from\": " + i.loopStart() + ", \"loop_to\": " + i.loopEnd();
    }

    private static CurveInfo info(String body) {
        String kind = string(body, "kind");
        if (kind == null) return null;
        BwCurve.Kind k = BwCurve.Kind.CYCLE;
        for (BwCurve.Kind one : BwCurve.Kind.values()) if (one.label().equals(kind)) k = one;
        return new CurveInfo(string(body, "name"), string(body, "creator"), string(body, "description"),
                string(body, "category"), string(body, "tags"), k, (int) value(body, "grid_x"),
                (int) value(body, "grid_y"), value(body, "grid_on") != 0, value(body, "hold_at"),
                value(body, "loop_from"), value(body, "loop_to"));
    }

    /**
     * A JSON string. Everything this reader looks for (quotes, brackets, braces, backslashes) is written as a
     * unicode escape, so text from a file can't be taken for the sidecar's own structure.
     */
    static String text(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char ch : s.toCharArray()) {
            if (ch < 0x20 || ch > 0x7e || "\"\\[]{}".indexOf(ch) >= 0) b.append(String.format("\\u%04x", (int) ch));
            else b.append(ch);
        }
        return b.append('"').toString();
    }

    private static String string(String body, String key) {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*\"([^\"]*)\"").matcher(body);
        if (!m.find()) return null;
        Matcher esc = Pattern.compile("\\\\u([0-9a-fA-F]{4})").matcher(m.group(1));
        return esc.replaceAll(r -> Matcher.quoteReplacement(String.valueOf((char) Integer.parseInt(r.group(1), 16))));
    }

    private static String stepsJson(Map<Integer, Drawn> drawn) {
        StringBuilder b = new StringBuilder(",\n  \"steps\": [");
        boolean first = true;
        for (Map.Entry<Integer, Drawn> e : drawn.entrySet()) {
            if (!(e.getValue() instanceof Steps st)) continue;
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
        return first ? "" : b.append("\n  ]").toString();
    }

    private static final String NUMBER = "-?\\d+(?:\\.\\d+)?(?:[eE][-+]?\\d+)?";
    private static final Pattern STEP = Pattern.compile("\\{\\s*\"frame\"\\s*:\\s*(\\d+)([^{}]*)\\}");
    private static final Pattern CURVE = Pattern.compile("\\{\\s*\"curve\"\\s*:\\s*(\\d+)([^{}]*)\\}");

    /** Lenient: whatever can't be read is left at its default (no keyframes, spectral morph, audio, no steps). */
    public static Data fromJson(String json) {
        String steps = "";
        int at = json.indexOf("\"steps\"");
        int curves = json.indexOf("\"curves\"");
        if (curves >= 0 && (at < 0 || curves < at)) at = curves;
        if (at >= 0) { // the entries' own lists stay out of the lookups below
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
        EditorModel.TableMode table = EditorModel.TableMode.AUDIO;
        if (tm.find()) {
            for (EditorModel.TableMode t : EditorModel.TableMode.values()) {
                if (t.name().equalsIgnoreCase(tm.group(1))) table = t;
            }
        }
        return new Data(keys, mode, table, drawnFrom(steps));
    }

    /** The frames drawn as steps or curves; an entry that can't be read is skipped (that frame opens as samples). */
    private static SortedMap<Integer, Drawn> drawnFrom(String json) {
        SortedMap<Integer, Drawn> out = new TreeMap<>();
        Matcher cm = CURVE.matcher(json);
        while (cm.find()) {
            try {
                String body = cm.group(2);
                double[] x = numbers(list(body, "x"));
                double[] y = numbers(list(body, "y"));
                double[] bend = numbers(list(body, "bend"));
                double[] h = numbers(list(body, "hold"));
                boolean[] hold = new boolean[Math.max(0, x.length - 1)];
                for (int i = 0; i < hold.length; i++) hold[i] = i < h.length && h[i] != 0;
                if (bend.length != hold.length) bend = java.util.Arrays.copyOf(bend, hold.length);
                double[] w = numbers(list(body, "bitwig"));
                boolean[] bitwig = new boolean[hold.length];
                for (int i = 0; i < bitwig.length; i++) bitwig[i] = i < w.length && w[i] != 0;
                out.put(Integer.parseInt(cm.group(1)), new Curve(x, y, bend, hold, bitwig, value(body, "loop") != 0,
                        info(body)));
            } catch (RuntimeException ignored) {
                // a damaged entry
            }
        }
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
        try {
            Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException atomicUnsupported) { // some network and FAT drives
            Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp.toPath());
        }
    }
}
