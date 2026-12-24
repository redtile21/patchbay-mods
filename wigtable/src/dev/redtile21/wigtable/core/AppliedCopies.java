package dev.redtile21.wigtable.core;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Copies of a table made for Apply. Bitwig's engine keeps a table by its file name (the Wavetable LFO always, the
 * oscillators too): loading a changed file under the same name changes the display but not the sound. So each Apply
 * loads a copy with a name it hasn't seen: {@code <folder>/<name> #<n>.wt} (with its sidecar). The newest {@link #KEEP} copies of each
 * table are kept, so projects saved with a recent copy still find it.
 */
public final class AppliedCopies {
    public static final String SUBFOLDER = "Applied";
    /** Where build 5.4.2 put LFO copies; projects saved then still point there. */
    private static final String OLD_SUBFOLDER = "LFO Applies";
    public static final int KEEP = 8;
    private static final Pattern COPY = Pattern.compile("(.*) #(\\d+)\\.wt", Pattern.CASE_INSENSITIVE);

    private AppliedCopies() {
    }

    /**
     * Copies {@code file} (and its sidecar) to the next free {@code <name> #n.wt} in {@code folder}; prunes old ones.
     * A copy of a copy is numbered with its table's own name.
     */
    public static File copy(File file, File folder) throws IOException {
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("couldn't create " + folder);
        File of = original(file);
        String base = EditorModel.baseName(of != null ? of : file);
        int next = 1;
        for (Copy c : copiesOf(base, folder)) next = Math.max(next, c.number + 1);
        File out = new File(folder, base + " #" + next + ".wt");
        Files.copy(file.toPath(), out.toPath(), StandardCopyOption.REPLACE_EXISTING);
        File side = Sidecar.fileFor(file);
        File outSide = Sidecar.fileFor(out);
        if (side.isFile()) Files.copy(side.toPath(), outSide.toPath(), StandardCopyOption.REPLACE_EXISTING);
        else Files.deleteIfExists(outSide.toPath());
        prune(base, folder);
        return out;
    }

    /** The table a copy was made from ({@code <name>.wt} in the folder above), or null when {@code f} isn't a copy. */
    public static File original(File f) {
        File dir = f.getParentFile();
        if (dir == null || !(dir.getName().equalsIgnoreCase(SUBFOLDER) || dir.getName().equalsIgnoreCase(OLD_SUBFOLDER)) || dir.getParentFile() == null) return null;
        Matcher m = COPY.matcher(f.getName());
        return m.matches() ? new File(dir.getParentFile(), m.group(1) + ".wt") : null;
    }

    /**
     * True when {@code original} is there but isn't what {@code copy} was made from any more (its table or its sidecar
     * changed since, or it's another table of that name), so saving the copy over it would lose work.
     */
    public static boolean differs(File copy, File original) {
        if (!original.isFile()) return false;
        try {
            if (Files.mismatch(copy.toPath(), original.toPath()) != -1) return true;
            File a = Sidecar.fileFor(copy);
            File b = Sidecar.fileFor(original);
            if (a.isFile() != b.isFile()) return true;
            return a.isFile() && Files.mismatch(a.toPath(), b.toPath()) != -1;
        } catch (IOException e) {
            return true; // can't tell: ask before overwriting
        }
    }

    private static void prune(String base, File folder) {
        List<Copy> all = copiesOf(base, folder);
        all.sort(Comparator.comparingInt((Copy c) -> c.number).reversed());
        for (int i = KEEP; i < all.size(); i++) {
            File f = all.get(i).file;
            f.delete();
            Sidecar.fileFor(f).delete();
        }
    }

    private record Copy(File file, int number) {
    }

    private static List<Copy> copiesOf(String base, File folder) {
        List<Copy> out = new ArrayList<>();
        File[] files = folder.listFiles();
        if (files == null) return out;
        // Exact: on Linux "Bass" and "bass" are two tables with their own copies.
        for (File f : files) {
            Matcher m = COPY.matcher(f.getName());
            if (!m.matches() || !m.group(1).equals(base)) continue;
            try {
                out.add(new Copy(f, Integer.parseInt(m.group(2))));
            } catch (NumberFormatException ignored) {
                // a number too big to be ours
            }
        }
        return out;
    }
}
