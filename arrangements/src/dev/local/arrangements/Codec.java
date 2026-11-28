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
 * to (see {@link Timelines}); the data is Bitwig's serialized event, gzip-compressed and Base64-encoded, after a
 * {@code ~} (not a Base64 character, so plain-Base64 lines from the spike still read).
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
