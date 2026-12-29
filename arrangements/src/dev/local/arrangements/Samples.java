package dev.local.arrangements;

import com.bitwig.flt.document.core.master.nB3;
import com.bitwig.ramona.core.hjh;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Audio files that only stored arrangements use. Bitwig doesn't know about them, so Save As to a new folder leaves
 * them behind (and an unsaved project's recordings stay in Bitwig's temp folder). On every save, the mod makes
 * sure each one is in the project where the clip expects it, copying it if needed.
 *
 * A file reference (saved class 1190) holds the file's name (field 1298), its path inside the project (3386, such
 * as "samples/x.wav" or "recordings/x.wav"; empty for library and outside files, which Bitwig finds on its own),
 * its original location (3387 → 59, an absolute path) and the places it's known to be (21 → 3163 → 59).
 */
final class Samples {
    private Samples() {}

    record Ref(String name, String projectPath, Set<String> absolutes) {}

    /** The slots of the listed arrangements, out of an owner's {@code slots} (by number). */
    static List<String> stored(Index index, String[] slots) {
        List<String> out = new ArrayList<>();
        for (Index.Arrangement a : index.arrangements) {
            if (a.slot() < 0 || a.slot() >= slots.length) continue;
            String value = slots[a.slot()];
            if (value != null && !value.isEmpty()) out.add(value);
        }
        return out;
    }

    /** Every file reference in stored slots (and their Unplaced), by project path. Slow: it unpacks every clip. */
    static Map<String, Ref> refs(List<String> slots) {
        Map<String, Ref> refs = new LinkedHashMap<>();
        for (String slot : slots) {
            for (String line : Codec.parse(slot).getOrDefault("clips", List.of())) {
                try {
                    scan(Codec.decode(line), Codec.isTagged(line), refs);
                } catch (Throwable t) {
                    Fields.MOD.log("reading a stored clip's files failed: " + t);
                }
            }
        }
        return refs;
    }

    /**
     * Reads file references straight from a stored clip's bytes, in either stored format (see {@link Codec}).
     * Strings are collected both ways they can be written: a 4-byte big-endian length and UTF-8 (the compact
     * format, and non-ASCII strings in the tagged one), and ASCII text ending in a zero byte (the tagged format).
     * A file reference holds the file's name and its path inside the project ("samples/x.wav"), so a path is a
     * string that doesn't start with "/", has a folder, and ends with a name that is itself one of the strings.
     * Its absolute locations are the strings that are absolute paths (macOS or Windows) ending in that name; a file with none is a
     * library file, which Bitwig finds on its own. The zero-ending text is collected only from tagged data: in
     * compact data a printable length byte would join the string after it. (dev.1 read the clip back
     * as objects and found nothing: the files sit behind reference fields.)
     */
    static void scan(byte[] b, boolean tagged, Map<String, Ref> refs) {
        Set<String> strings = new LinkedHashSet<>();
        for (int i = 0; i + 4 <= b.length; i++) {
            int len = int32(b, i);
            if (len < 2 || len > 4096 || i + 4 + len > b.length) continue;
            String str = utf8(b, i + 4, len);
            if (str != null) strings.add(str);
        }
        for (int i = 0, start = 0; tagged && i < b.length; i++) {
            int c = b[i] & 0xff;
            if (c >= 0x20 && c < 0x7f) continue;
            if (c == 0 && i - start >= 2 && !lengthPrefixed(b, start, i)) {
                strings.add(new String(b, start, i - start, java.nio.charset.StandardCharsets.US_ASCII));
            }
            start = i + 1;
        }
        for (String path : strings) {
            // a project path has a folder: "samples/x.wav" (or "samples\\x.wav", if Bitwig on Windows writes it so)
            int slash = Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\'));
            if (absolute(path) || slash <= 0 || slash == path.length() - 1) continue;
            // a stray byte in front of a real string ("{/Users/…", "-samples/…"): never a project path
            if (path.charAt(1) == '/' || path.charAt(1) == '\\' || strings.contains(path.substring(1))) continue;
            String name = path.substring(slash + 1);
            if (!strings.contains(name)) continue;
            Set<String> absolutes = new LinkedHashSet<>();
            for (String str : strings) {
                if (absolute(str) && (str.endsWith("/" + name) || str.endsWith("\\" + name))) absolutes.add(str);
            }
            if (absolutes.isEmpty()) continue; // a library file (its path is inside the package): Bitwig finds it
            Ref known = refs.get(path);
            if (known != null) known.absolutes().addAll(absolutes);
            else refs.put(path, new Ref(name, path, absolutes));
        }
    }

    /**
     * True when the printable run {@code b[start..end)} is really the end of a string with a 4-byte length: three zero
     * bytes, then a length byte that happens to be printable and was read as the run's first character (a 123-byte
     * path gives "{/Users/…", a 45-byte one "-samples/…"). The first pass already reads that string correctly.
     * 0.5.0-dev.5 to dev.9 kept these, and Save copied samples into folders named "{", "|", "y", "z" and "-samples".
     */
    private static boolean lengthPrefixed(byte[] b, int start, int end) {
        return start >= 3 && b[start - 1] == 0 && b[start - 2] == 0 && b[start - 3] == 0
                && (b[start] & 0xff) == end - start - 1;
    }

    /** An absolute path: "/Users/…" on macOS, a drive letter or a network share on Windows. */
    static boolean absolute(String s) {
        if (s.startsWith("/") || s.startsWith("\\\\")) return true;
        return s.length() > 2 && Character.isLetter(s.charAt(0)) && s.charAt(1) == ':' && (s.charAt(2) == '\\' || s.charAt(2) == '/');
    }

    private static int int32(byte[] b, int i) {
        return ((b[i] & 0xff) << 24) | ((b[i + 1] & 0xff) << 16) | ((b[i + 2] & 0xff) << 8) | (b[i + 3] & 0xff);
    }

    /** The bytes as UTF-8 text with no control characters, or null. */
    private static String utf8(byte[] b, int from, int len) {
        try {
            String s = java.nio.charset.StandardCharsets.UTF_8.newDecoder()
                    .decode(java.nio.ByteBuffer.wrap(b, from, len)).toString();
            for (int k = 0; k < s.length(); k++) if (s.charAt(k) < 0x20) return null;
            return s;
        } catch (Throwable t) {
            return null;
        }
    }

    /** Where a file can be copied from: the old project folder, then each recorded absolute location. */
    private static File source(Ref ref, File oldFolder) {
        if (oldFolder != null) {
            File f = new File(oldFolder, ref.projectPath());
            if (f.isFile()) return f;
        }
        for (String p : ref.absolutes()) {
            File f = new File(p);
            if (f.isFile()) return f;
        }
        return null;
    }

    /** One thread for the copies, so two quick saves don't copy the same file at once. */
    private static final java.util.concurrent.ExecutorService COPIER =
            java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "arrangements-samples");
                t.setDaemon(true);
                return t;
            });

    /**
     * After a save into {@code target}: copies each file that only {@code storedClips} (see {@link #stored}) use and
     * that isn't in the target project yet. All of it runs on {@link #COPIER}: finding the files means unpacking every
     * stored clip (about 350 ms for ten arrangements of 377 clips, which froze Bitwig on every save up to 0.5.3), and
     * a Save As can bring large samples along. Each file is copied to a temporary name first, so an interrupted copy
     * never leaves a half file under the real name.
     */
    static void afterSave(List<String> storedClips, File oldFile, File target) {
        COPIER.execute(() -> {
            try { bring(storedClips, oldFile, target); }
            catch (Throwable t) { Fields.MOD.log("checking stored arrangements' samples failed", t); }
        });
    }

    /** Runs on {@link #COPIER}. */
    private static void bring(List<String> storedClips, File oldFile, File target) {
        long t0 = System.nanoTime();
        List<String> missing = new ArrayList<>();
        File folder = target.getParentFile();
        File oldFolder = oldFile == null ? null : oldFile.getParentFile();
        Map<String, Ref> refs = refs(storedClips);
        Map<File, File> copies = new LinkedHashMap<>();
        for (Ref ref : refs.values()) {
            File dest = new File(folder, ref.projectPath());
            if (!isInside(folder, dest)) continue; // a path leaving the project: not ours to write
            if (dest.isFile()) continue;
            File from = source(ref, oldFolder);
            if (from == null) { missing.add(ref.projectPath()); continue; }
            copies.put(dest, from);
        }
        if (!missing.isEmpty()) Engine.toastLater(missing.size() + " sample(s) used by other arrangements can't be found (see the log)");
        copy(refs.size(), copies, missing, (System.nanoTime() - t0) / 1_000_000);
    }

    /** Runs on {@link #COPIER}. */
    private static void copy(int total, Map<File, File> copies, List<String> missing, long plannedMs) {
        long t0 = System.nanoTime();
        int copied = 0;
        long bytes = 0;
        List<String> failed = new ArrayList<>();
        for (Map.Entry<File, File> c : copies.entrySet()) {
            File dest = c.getKey(), from = c.getValue();
            if (dest.isFile()) continue; // an earlier save's copy got there first
            File temp = new File(dest.getParentFile(), dest.getName() + ".arrangements-copy");
            try {
                Files.createDirectories(dest.getParentFile().toPath());
                Files.copy(from.toPath(), temp.toPath(), StandardCopyOption.COPY_ATTRIBUTES, StandardCopyOption.REPLACE_EXISTING);
                Files.move(temp.toPath(), dest.toPath());
                copied++;
                bytes += dest.length();
            } catch (Throwable t) {
                Fields.MOD.log("copying " + from + " to " + dest + " failed: " + t);
                failed.add(dest.getName());
                try { Files.deleteIfExists(temp.toPath()); } catch (Throwable ignored) { }
            }
        }
        Fields.MOD.log("samples: " + total + " file(s) only stored arrangements use; " + copied + " copied ("
                + bytes / 1024 + " KB), " + missing.size() + " not found" + (missing.isEmpty() ? "" : " " + missing)
                + (failed.isEmpty() ? "" : ", " + failed.size() + " failed " + failed)
                + " (" + plannedMs + " ms to plan, " + (System.nanoTime() - t0) / 1_000_000 + " ms to copy)");
        int done = copied, bad = failed.size();
        if (done > 0) Engine.toastLater(done + " sample(s) used only by other arrangements copied into the project");
        if (bad > 0) Engine.toastLater(bad + " sample(s) used by other arrangements couldn't be copied (see the log)");
    }

    /** For Check: the stored-only files missing from the project (none of their known places has them). */
    static List<String> missing(nB3 project, File projectFile) {
        List<String> missing = new ArrayList<>();
        if (projectFile == null) return missing;
        File folder = projectFile.getParentFile();
        Index index = Engine.index(project);
        List<String> clips = new ArrayList<>();
        for (hjh owner : Owners.all(project)) {
            if (!(owner instanceof bitwig.obf.fwd)) continue; // only tracks hold audio clips
            String[] slots = new String[Fields.SLOTS];
            for (int n = 0; n < Fields.SLOTS; n++) slots[n] = Fields.slot(n).VWV(owner);
            clips.addAll(stored(index, slots));
        }
        for (Ref ref : refs(clips).values()) {
            if (!new File(folder, ref.projectPath()).isFile() && source(ref, null) == null) missing.add(ref.projectPath());
        }
        return missing;
    }

    private static boolean isInside(File folder, File f) {
        try {
            return f.getCanonicalPath().startsWith(folder.getCanonicalPath() + File.separator);
        } catch (Throwable t) {
            return false;
        }
    }
}
