package dev.local.ebstrip;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * A strip's A/B sides and slot memory as text, for the strip's hidden MOD_MEMORY item (docs/contracts.md).
 *
 * <pre>
 * EB strip memory 1
 * [A]                      one side: its six unit types, then the strip's own settings
 * types=EQ|Compressor|...
 * MATCH=b:true
 * [A 1]                    that side's unit in slot 1
 * LOW_GAIN=d:-2.5
 * [slot 1|eb eq]           what slot 1 remembers for a unit type
 * </pre>
 * Values: d: decimal, i: whole number, b: switch, s: text. Plain Java, so the test runs without Bitwig.
 */
final class Saved {
    static final String HEADER = "EB strip memory 1";
    static final int SLOTS = 6;
    private static final String[] SIDES = {"A", "B"};

    /** One side of A/B. types and units count from 1; a unit without settings (Bypass) has an empty map. */
    record Side(String[] types, List<Map<String, Object>> units, Map<String, Object> strip) {}

    /** Both sides (null: never stored) and "slot|unit" -> identifier -> value. */
    record Content(Side[] sides, Map<String, Map<String, Object>> memory) {
        static Content empty() { return new Content(new Side[2], new LinkedHashMap<>()); }
    }

    private Saved() {}

    /** True for text this version may replace: none yet, or its own. A later version's text is left alone. */
    static boolean replaceable(String text) {
        return text == null || text.isEmpty() || text.startsWith(HEADER + "\n");
    }

    /** The same content always gives the same text; nothing stored gives "". */
    static String write(Side[] sides, Map<String, Map<String, Object>> memory) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < 2; i++) {
            Side side = sides[i];
            if (side == null) continue;
            out.append('[').append(SIDES[i]).append("]\ntypes=");
            for (int n = 1; n <= SLOTS; n++) out.append(n > 1 ? "|" : "").append(escape(side.types[n]));
            out.append('\n');
            values(out, side.strip);
            for (int n = 1; n <= SLOTS; n++) {
                Map<String, Object> unit = side.units.get(n);
                if (unit == null || unit.isEmpty()) continue;
                out.append('[').append(SIDES[i]).append(' ').append(n).append("]\n");
                values(out, unit);
            }
        }
        for (Map.Entry<String, Map<String, Object>> e : new TreeMap<>(memory).entrySet()) {
            if (e.getValue() == null || e.getValue().isEmpty()) continue;
            out.append("[slot ").append(e.getKey()).append("]\n");
            values(out, e.getValue());
        }
        return out.length() == 0 ? "" : HEADER + "\n" + out;
    }

    private static void values(StringBuilder out, Map<String, Object> values) {
        for (Map.Entry<String, Object> e : new TreeMap<>(values).entrySet()) {
            Object v = e.getValue();
            String text = v instanceof Double d ? (Double.isFinite(d) ? "d:" + d : null) : v instanceof Integer i ? "i:" + i
                    : v instanceof Boolean b ? "b:" + b : v instanceof String s ? "s:" + escape(s) : null;
            if (text != null) out.append(e.getKey()).append('=').append(text).append('\n');
        }
    }

    /** Never throws: lines it can't read are skipped, and a side with incomplete types is left out. */
    static Content read(String text) {
        Content out = Content.empty();
        if (text == null || !text.startsWith(HEADER + "\n")) return out;
        Side[] sides = new Side[2];
        Map<String, Object> into = null;
        Side side = null;       // set while its own lines (types, strip settings) are read
        for (String line : text.substring(HEADER.length() + 1).split("\n")) {
            if (line.startsWith("[") && line.endsWith("]")) {
                String name = line.substring(1, line.length() - 1);
                side = null;
                into = null;
                if (name.startsWith("slot ")) {
                    if (name.matches("slot [1-6]\\|.+")) out.memory.put(name.substring(5), into = new LinkedHashMap<>());
                } else if (name.matches("[AB]")) {
                    side = side(sides, name.charAt(0) - 'A');
                    into = side.strip;
                } else if (name.matches("[AB] [1-6]")) {
                    into = side(sides, name.charAt(0) - 'A').units.get(name.charAt(2) - '0');
                }
                continue;
            }
            int eq = line.indexOf('=');
            if (into == null || eq <= 0) continue;
            String key = line.substring(0, eq), value = line.substring(eq + 1);
            if (side != null && key.equals("types")) {
                String[] types = value.split("\\|", -1);
                if (types.length == SLOTS) for (int n = 1; n <= SLOTS; n++) side.types[n] = unescape(types[n - 1]);
                continue;
            }
            Object parsed = parse(value);
            if (parsed != null) into.put(key, parsed);
        }
        for (int i = 0; i < 2; i++) if (sides[i] != null && sides[i].types[1] != null) out.sides[i] = sides[i];
        return out;
    }

    private static Side side(Side[] sides, int i) {
        if (sides[i] == null) {
            List<Map<String, Object>> units = new ArrayList<>();
            for (int n = 0; n <= SLOTS; n++) units.add(new LinkedHashMap<>());
            sides[i] = new Side(new String[SLOTS + 1], units, new LinkedHashMap<>());
        }
        return sides[i];
    }

    private static Object parse(String value) {
        if (value.length() < 2 || value.charAt(1) != ':') return null;
        String v = value.substring(2);
        try {
            switch (value.charAt(0)) {
                case 'd': { double d = Double.parseDouble(v); return Double.isFinite(d) ? (Object) d : null; }
                case 'i': return Integer.valueOf(v);
                case 'b': return v.equals("true") ? Boolean.TRUE : v.equals("false") ? Boolean.FALSE : null;
                case 's': return unescape(v);
                default: return null;
            }
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "\\r").replace("|", "\\p");
    }

    private static String unescape(String s) {
        if (s.indexOf('\\') < 0) return s;
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char e = s.charAt(++i);
                out.append(e == 'n' ? '\n' : e == 'r' ? '\r' : e == 'p' ? '|' : e);
            } else out.append(c);
        }
        return out.toString();
    }
}
