package dev.local.arrangements;

import com.bitwig.flt.document.core.master.CmH;
import com.bitwig.ramona.core.ytz;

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

    /** Every file reference in the stored arrangements (and the Unplaced), by project path. */
    static Map<String, Ref> parked(CmH project) {
        Map<String, Ref> refs = new LinkedHashMap<>();
        Index index = Engine.index(project);
        for (ytz owner : Owners.all(project)) {
            if (!(owner instanceof bitwig.obf.PiT)) continue; // only tracks hold audio clips
            for (Index.Arrangement a : index.arrangements) {
                for (String line : Codec.parse(Fields.slot(a.slot()).byf(owner)).getOrDefault("clips", List.of())) {
                    try {
                        scan(Codec.decode(line), refs);
                    } catch (Throwable t) {
                        Fields.MOD.log("reading a stored clip's files failed: " + t);
                    }
                }
            }
        }
        return refs;
    }

    /** The saved class ID of a file reference, as it appears before the reference's fields. */
    private static final int FILE_REFERENCE = 1190;

    /**
     * Reads file references straight from a stored clip's bytes. A string is a 4-byte big-endian length and its
     * UTF-8 bytes; a file reference is its class ID (1190) followed by its name, its path inside the project and
     * its library package ID. Its absolute locations are the clip's strings that start with "/" and end with
     * "/" + name. (dev.1 read the clip back as objects and found nothing: the files sit behind reference fields.)
     */
    static void scan(byte[] b, Map<String, Ref> refs) {
        List<String> strings = new ArrayList<>();
        for (int i = 0; i + 4 <= b.length; i++) {
            int len = int32(b, i);
            if (len < 2 || len > 4096 || i + 4 + len > b.length) continue;
            String str = utf8(b, i + 4, len);
            if (str != null && str.startsWith("/")) strings.add(str);
        }
        for (int i = 0; i + 4 <= b.length; i++) {
            if (int32(b, i) != FILE_REFERENCE) continue;
            int at = i + 4;
            String name = stringAt(b, at);
            if (name == null || name.isEmpty()) continue;
            at += 4 + name.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
            String path = stringAt(b, at);
            if (path == null || path.isEmpty() || path.startsWith("/") || !path.endsWith(name)) continue;
            Set<String> absolutes = new LinkedHashSet<>();
            for (String str : strings) if (str.endsWith("/" + name)) absolutes.add(str);
            Ref known = refs.get(path);
            if (known != null) known.absolutes().addAll(absolutes);
            else refs.put(path, new Ref(name, path, absolutes));
        }
    }

    private static int int32(byte[] b, int i) {
        return ((b[i] & 0xff) << 24) | ((b[i + 1] & 0xff) << 16) | ((b[i + 2] & 0xff) << 8) | (b[i + 3] & 0xff);
    }

    private static String stringAt(byte[] b, int at) {
        if (at + 4 > b.length) return null;
        int len = int32(b, at);
        if (len < 0 || len > 4096 || at + 4 + len > b.length) return null;
        return len == 0 ? "" : utf8(b, at + 4, len);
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

    /**
     * Called as Bitwig starts saving into {@code target}: copies each stored-only file that isn't in the target
     * project yet. Never throws. Returns the paths that couldn't be found anywhere.
     */
    static List<String> beforeSave(CmH project, File oldFile, File target) {
        List<String> missing = new ArrayList<>();
        long t0 = System.nanoTime();
        int copied = 0;
        long bytes = 0;
        try {
            File folder = target.getParentFile();
            File oldFolder = oldFile == null ? null : oldFile.getParentFile();
            Map<String, Ref> refs = parked(project);
            for (Ref ref : refs.values()) {
                File dest = new File(folder, ref.projectPath());
                if (!isInside(folder, dest)) continue; // a path leaving the project: not ours to write
                if (dest.isFile()) continue;
                File from = source(ref, oldFolder);
                if (from == null) { missing.add(ref.projectPath()); continue; }
                try {
                    Files.createDirectories(dest.getParentFile().toPath());
                    Files.copy(from.toPath(), dest.toPath(), StandardCopyOption.COPY_ATTRIBUTES);
                    copied++;
                    bytes += dest.length();
                } catch (Throwable t) {
                    Fields.MOD.log("copying " + from + " to " + dest + " failed: " + t);
                    missing.add(ref.projectPath());
                }
            }
            Fields.MOD.log("samples: " + refs.size() + " file(s) only stored arrangements use; " + copied + " copied ("
                    + bytes / 1024 + " KB), " + missing.size() + " not found" + (missing.isEmpty() ? "" : " " + missing)
                    + " (" + (System.nanoTime() - t0) / 1_000_000 + " ms)");
            if (copied > 0) Engine.toast(copied + " sample(s) used only by other arrangements copied into the project");
            if (!missing.isEmpty()) Engine.toast(missing.size() + " sample(s) used by other arrangements can't be found (see the log)");
        } catch (Throwable t) {
            Fields.MOD.log("checking stored arrangements' samples failed", t);
        }
        return missing;
    }

    /** For Check: the stored-only files missing from the project (none of their known places has them). */
    static List<String> missing(CmH project, File projectFile) {
        List<String> missing = new ArrayList<>();
        if (projectFile == null) return missing;
        File folder = projectFile.getParentFile();
        for (Ref ref : parked(project).values()) {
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
