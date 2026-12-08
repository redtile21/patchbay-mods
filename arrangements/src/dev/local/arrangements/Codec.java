package dev.local.arrangements;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * The text stored in a slot: one line per event, {@code key TAB data}. The key names the timeline the event belongs
 * to (see {@link Timelines}); the data is Bitwig's serialized event, gzip-compressed and Base64-encoded.
 *
 * Formats, told apart by the data's start:
 * <ul>
 * <li>{@code T~}: Bitwig's tagged binary format, the one its project files use ({@code binary.SJF}). Every value
 *     carries its field ID and type, so fields another mod or a Bitwig update adds or removes don't break reading.
 *     Written since 0.5.0-dev.5.</li>
 * <li>{@code ~} (and plain Base64, from the spike): Bitwig's compact format ({@code ramona.serial.Pv}), which writes
 *     each field in the order of the current schema without IDs. Any schema change shifts it: with Lock States on,
 *     every stored note failed to read, because Lock States adds a field to notes. Still read, for old data: if a
 *     line doesn't read as the schema is now, it's read again expecting Bitwig's own fields only, so data stored
 *     before a mod added a field still reads (Check Arrangements then rewrites it in the tagged format).</li>
 * </ul>
 */
final class Codec {
    private Codec() {}

    static Map<String, List<String>> parse(String text) {
        Map<String, List<String>> data = new LinkedHashMap<>();
        if (text == null || text.isEmpty()) return data;
        for (String line : text.split("\n")) {
            if (line.isBlank()) continue;
            int tab = line.indexOf('\t');
            String key = tab < 0 ? "clips" : line.substring(0, tab);
            data.computeIfAbsent(key, k -> new ArrayList<>()).add(tab < 0 ? line : line.substring(tab + 1));
        }
        return data;
    }

    static String format(Map<String, List<String>> data) {
        StringBuilder out = new StringBuilder();
        for (Map.Entry<String, List<String>> entry : data.entrySet()) {
            for (String value : entry.getValue()) {
                if (out.length() > 0) out.append('\n');
                out.append(entry.getKey()).append('\t').append(value);
            }
        }
        return out.toString();
    }

    static int count(Map<String, List<String>> data) {
        int n = 0;
        for (List<String> lines : data.values()) n += lines.size();
        return n;
    }

    private static final String TAGGED = "T~";

    /** {@code object}'s persistent fields in the tagged format, as a project save writes them. */
    static byte[] bytes(com.bitwig.ramona.core.hjh object) {
        return object.sxw(com.bitwig.base.serial.binary.nkx.sxw(), com.bitwig.ramona.serial.Myd.oUy);
    }

    /** A stored line for {@code object}. */
    static String write(com.bitwig.ramona.core.hjh object) { return TAGGED + encode(bytes(object)).substring(1); }

    /** A stored line for bytes from {@link #bytes}. */
    static String writeTagged(byte[] tagged) { return TAGGED + encode(tagged).substring(1); }

    /** Reads a stored line back into an object, in whichever format it was written. */
    static com.bitwig.ramona.core.hjh read(bitwig.obf.dfV registry, String line) {
        byte[] bytes = decode(line);
        if (line.startsWith(TAGGED)) {
            return registry.sxw(com.bitwig.base.serial.binary.nkx.sxw().sxw(new ByteArrayInputStream(bytes)),
                    com.bitwig.ramona.serial.Ygq.PDZ);
        }
        try {
            return registry.sxw(bytes, com.bitwig.ramona.serial.Ygq.PDZ);
        } catch (Throwable first) {
            // Written before a mod added a field to this kind of object (Lock States adds one to notes and to
            // automation): read again expecting Bitwig's own fields only. Bitwig's read errors are checked
            // exceptions (SerializationException extends Exception), so catch them all; the stub jar hides that.
            if (first instanceof Error) throw (Error) first;
            try { return registry.sxw(bytes, BITWIG_FIELDS_ONLY); } catch (Throwable second) { throw Codec.<RuntimeException>sneaky(first); }
        }
    }

    @SuppressWarnings("unchecked")
    private static <T extends Throwable> T sneaky(Throwable t) throws T { throw (T) t; }

    /** Field IDs from here up are mods' (Arrangements uses 0x415240nn, Lock States 0x4c5300nn); Bitwig's are small. */
    private static final int MOD_FIELD_IDS = 0x01000000;

    /** Bitwig's standard read options, without any field a mod added. For old compact lines only. */
    private static final com.bitwig.ramona.serial.Ygq BITWIG_FIELDS_ONLY = new com.bitwig.ramona.serial.Ygq(
            field -> com.bitwig.ramona.serial.Ygq.PDZ.sxw.accepts(field)
                    && !(field instanceof bitwig.obf.dfU f && (f.byo() >= MOD_FIELD_IDS || f.byo() < 0)));

    static boolean isTagged(String line) { return line.startsWith(TAGGED); }

    static String encode(byte[] bytes) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream(bytes.length / 3 + 16);
            try (GZIPOutputStream gz = new GZIPOutputStream(out)) { gz.write(bytes); }
            return "~" + Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static byte[] decode(String data) {
        if (data.startsWith(TAGGED)) data = data.substring(1);
        if (!data.startsWith("~")) return Base64.getDecoder().decode(data);
        try (GZIPInputStream gz = new GZIPInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(data.substring(1))))) {
            return gz.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static final Pattern SAMPLE = Pattern.compile(
            "(?:samples/|recordings/|/Users/|/Volumes/)[\\x20-\\x7e]{1,240}?\\.(?i:wav|aiff?|flac|mp3|ogg|wv)");

    /** Sample paths in serialized data: Bitwig writes a sample reference's project-relative and absolute paths as text. */
    static Set<String> samplePaths(byte[] bytes) {
        Set<String> out = new TreeSet<>();
        Matcher m = SAMPLE.matcher(new String(bytes, StandardCharsets.ISO_8859_1));
        while (m.find()) out.add(m.group());
        return out;
    }
}
