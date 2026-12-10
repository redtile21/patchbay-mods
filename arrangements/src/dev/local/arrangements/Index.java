package dev.local.arrangements;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The arrangements of a project, in order, and which one is active. Stored as text in the global track's index
 * field:
 * <pre>
 * arrangements 1
 * active &lt;id&gt;
 * a &lt;id&gt; TAB &lt;slot&gt; TAB &lt;name&gt;
 * </pre>
 * The active arrangement's content is on the timelines; its slot holds only what couldn't be placed (Unplaced).
 * Every other arrangement's content is in its slot on each owner. A project without an index has one arrangement,
 * "Arrangement 1", in slot 0.
 */
final class Index {
    // The format number. Raising it (any change to what the index or slots hold) needs Clip Panel's
    // ArrangementsBridge.FORMAT raised too, with its reading updated: it lists stored clips only up to its FORMAT.
    static final String HEADER = "arrangements 1";

    record Arrangement(String id, int slot, String name) {
        Arrangement renamed(String newName) { return new Arrangement(id, slot, newName); }
    }

    final List<Arrangement> arrangements = new ArrayList<>();
    String active;

    static Index parse(String text) {
        Index index = new Index();
        if (text != null && !text.isBlank()) {
            String[] lines = text.split("\n");
            if (!lines[0].startsWith("arrangements ")) throw new IllegalStateException("unknown arrangement index: " + lines[0]);
            int version = Integer.parseInt(lines[0].substring("arrangements ".length()).trim());
            if (version > 1) throw new IllegalStateException("this project was saved by a newer Arrangements mod (format " + version + ")");
            for (int i = 1; i < lines.length; i++) {
                String line = lines[i];
                if (line.startsWith("active ")) index.active = line.substring(7).trim();
                else if (line.startsWith("a ")) {
                    String[] parts = line.substring(2).split("\t", 3);
                    if (parts.length == 3) index.arrangements.add(new Arrangement(parts[0], Integer.parseInt(parts[1]), parts[2]));
                }
            }
        }
        if (index.arrangements.isEmpty()) {
            Arrangement first = new Arrangement(newId(), 0, "Arrangement 1");
            index.arrangements.add(first);
            index.active = first.id();
        }
        if (index.find(index.active) == null) index.active = index.arrangements.get(0).id();
        return index;
    }

    String format() {
        StringBuilder out = new StringBuilder(HEADER).append('\n').append("active ").append(active);
        for (Arrangement a : arrangements) {
            out.append("\na ").append(a.id()).append('\t').append(a.slot()).append('\t').append(clean(a.name()));
        }
        return out.toString();
    }

    Arrangement active() { return find(active); }

    Arrangement find(String id) {
        for (Arrangement a : arrangements) if (a.id().equals(id)) return a;
        return null;
    }

    int position(String id) {
        for (int i = 0; i < arrangements.size(); i++) if (arrangements.get(i).id().equals(id)) return i;
        return -1;
    }

    /** A slot no arrangement uses, or -1 when all {@link Fields#SLOTS} are taken. */
    int freeSlot() {
        for (int s = 0; s < Fields.SLOTS; s++) {
            final int slot = s;
            if (arrangements.stream().noneMatch(a -> a.slot() == slot)) return s;
        }
        return -1;
    }

    /** "Arrangement N" with the first N not in use. */
    String nextName() {
        for (int n = 1; ; n++) {
            String name = "Arrangement " + n;
            if (arrangements.stream().noneMatch(a -> a.name().equalsIgnoreCase(name))) return name;
        }
    }

    Index copy() {
        Index c = new Index();
        c.arrangements.addAll(arrangements);
        c.active = active;
        return c;
    }

    static String newId() { return UUID.randomUUID().toString().substring(0, 8); }

    private static String clean(String name) {
        String n = name == null ? "" : name.replaceAll("[\\t\\r\\n]", " ").trim();
        return n.isEmpty() ? "Arrangement" : n;
    }
}
