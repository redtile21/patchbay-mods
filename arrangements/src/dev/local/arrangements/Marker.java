package dev.local.arrangements;

import com.bitwig.flt.document.core.master.nB3;

/**
 * A line in the project's comment (Bitwig's project info) saying the project holds arrangements, so someone who
 * opens it without the mod can tell content is hidden. The user's own comment is kept: only the line starting with
 * {@link #PREFIX} is replaced. Written in the same Undo step as each index change.
 */
final class Marker {
    private Marker() {}

    static final String PREFIX = "[Arrangements mod]";

    /** The comment with the marker for this index; the comment unchanged when there's nothing to mark. */
    static String comment(String current, Index index, String backupName) {
        String own = strip(current == null ? "" : current);
        if (index.arrangements.size() < 2) return own; // one arrangement: nothing is hidden
        Index.Arrangement active = index.active();
        String line = PREFIX + " " + index.arrangements.size() + " arrangements, showing \"" + active.name()
                + "\". The others are stored in this project and need the Arrangements mod for Patchbay"
                + (backupName == null ? "." : "; a backup is in " + backupName + ".");
        return own.isEmpty() ? line : own + "\n" + line;
    }

    private static String strip(String comment) {
        StringBuilder out = new StringBuilder();
        for (String line : comment.split("\n", -1)) {
            if (line.startsWith(PREFIX)) continue;
            if (out.length() > 0) out.append('\n');
            out.append(line);
        }
        return out.toString().strip();
    }

    /** Writes the marker for {@code index}, recording how to put the old comment back. */
    static void write(nB3 project, Index index, Engine.Journal journal) {
        try {
            String before = project.CJw();
            java.io.File file = Owners.file(Owners.openOf(project));
            String after = comment(before, index, file == null ? null : Backup.fileFor(file).getName());
            if (after.equals(before == null ? "" : before)) return;
            project.DjA(after);
            journal.push(() -> project.DjA(before == null ? "" : before));
        } catch (Throwable t) {
            Fields.MOD.log("updating the project comment failed (the arrangements are unaffected): " + t);
        }
    }
}
