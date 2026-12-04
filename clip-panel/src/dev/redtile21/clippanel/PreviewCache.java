package dev.redtile21.clippanel;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Audio previews remembered by content, for clips in hidden arrangements.
 *
 * <p>A parked (hidden-arrangement) audio clip can't be previewed directly: while it is detached its events live
 * only in Bitwig's engine-side storage, and Bitwig builds the event objects only once the clip is on a track. So
 * whenever an audio clip is on screen its preview (event spans and waveform peaks) is stored here, keyed by
 * {@link ArrangementsBridge#referenceKey}: a hash of the clip's serialized content reference, which is the same for
 * the on-screen clip and its parked copies. Kept in memory and in a small file in the OS's per-user cache folder
 * ({@link #directory()}), so previews survive a restart.
 */
final class PreviewCache {
    /** One event: start and length in beats, and min/max peak pairs (null: no waveform). */
    record Span(double time, double duration, float[] peaks) {
    }

    private static final int MAX_ENTRIES = 2000;
    private static final int FILE_VERSION = 1;
    private static final Map<String, List<Span>> AUDIO = Collections.synchronizedMap(
            new LinkedHashMap<>(256, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, List<Span>> eldest) {
                    return size() > MAX_ENTRIES;
                }
            });
    private static final AtomicBoolean LOADED = new AtomicBoolean();
    private static final AtomicBoolean SAVE_PENDING = new AtomicBoolean();
    private static final ScheduledExecutorService SAVER = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "clip-panel-preview-cache");
        t.setDaemon(true);
        return t;
    });

    private PreviewCache() {
    }

    static List<Span> audio(String key) {
        if (key == null) return null;
        load();
        return AUDIO.get(key);
    }

    static boolean hasAudio(String key) {
        return audio(key) != null;
    }

    static void putAudio(String key, List<Span> spans) {
        if (key == null || spans == null || spans.isEmpty()) return;
        load();
        List<Span> copy = List.copyOf(spans);
        List<Span> old = AUDIO.put(key, copy);
        if (old == null || !sameShape(old, copy)) scheduleSave();
    }

    private static boolean sameShape(List<Span> a, List<Span> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            if (a.get(i).time() != b.get(i).time() || a.get(i).duration() != b.get(i).duration()) return false;
        }
        return true;
    }

    /**
     * The per-user cache folder each OS provides (it's rebuildable data, so a cache folder the OS may clear is right):
     * Windows {@code %LOCALAPPDATA%\clip-panel}, macOS {@code ~/Library/Caches/clip-panel},
     * elsewhere {@code $XDG_CACHE_HOME/clip-panel} or {@code ~/.cache/clip-panel}.
     */
    static File directory() {
        String home = System.getProperty("user.home", ".");
        String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
        File base;
        if (os.startsWith("windows")) {
            String local = System.getenv("LOCALAPPDATA");
            base = local != null && !local.isEmpty() ? new File(local) : new File(home, "AppData" + File.separator + "Local");
        } else if (os.startsWith("mac") || os.contains("darwin")) {
            base = new File(home, "Library" + File.separator + "Caches");
        } else {
            String xdg = System.getenv("XDG_CACHE_HOME");
            base = xdg != null && !xdg.isEmpty() ? new File(xdg) : new File(home, ".cache");
        }
        return new File(base, "clip-panel");
    }

    private static File file() {
        return new File(directory(), "preview-cache.bin");
    }

    private static void load() {
        if (!LOADED.compareAndSet(false, true)) return;
        File f = file();
        if (!f.isFile()) return;
        int read = 0;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(f)))) {
            if (in.readInt() != FILE_VERSION) return;
            int entries = in.readInt();
            for (int e = 0; e < entries; e++) {
                String key = in.readUTF();
                int n = in.readInt();
                List<Span> spans = new ArrayList<>(n);
                for (int i = 0; i < n; i++) {
                    double time = in.readDouble();
                    double dur = in.readDouble();
                    int len = in.readInt();
                    float[] peaks = null;
                    if (len >= 0) {
                        peaks = new float[len];
                        for (int k = 0; k < len; k++) peaks[k] = in.readFloat();
                    }
                    spans.add(new Span(time, dur, peaks));
                }
                AUDIO.putIfAbsent(key, List.copyOf(spans));
                read++;
            }
            ClipPanelHooks.log("Preview cache: loaded " + read + " audio preview(s)");
        } catch (Throwable t) {
            ClipPanelHooks.log("Preview cache: couldn't read " + f + " (" + t + "); starting empty");
        }
    }

    private static void scheduleSave() {
        if (SAVE_PENDING.compareAndSet(false, true)) SAVER.schedule(PreviewCache::save, 3, TimeUnit.SECONDS);
    }

    private static void save() {
        SAVE_PENDING.set(false);
        Map<String, List<Span>> snapshot;
        synchronized (AUDIO) {
            snapshot = new LinkedHashMap<>(AUDIO);
        }
        File f = file();
        File tmp = new File(f.getPath() + ".tmp");
        try {
            File dir = f.getParentFile();
            if (dir != null && !dir.isDirectory() && !dir.mkdirs()) throw new java.io.IOException("can't create " + dir);
            try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)))) {
                out.writeInt(FILE_VERSION);
                out.writeInt(snapshot.size());
                for (Map.Entry<String, List<Span>> e : snapshot.entrySet()) {
                    out.writeUTF(e.getKey());
                    out.writeInt(e.getValue().size());
                    for (Span s : e.getValue()) {
                        out.writeDouble(s.time());
                        out.writeDouble(s.duration());
                        float[] p = s.peaks();
                        out.writeInt(p == null ? -1 : p.length);
                        if (p != null) for (float v : p) out.writeFloat(v);
                    }
                }
            }
            if (f.exists() && !f.delete()) throw new java.io.IOException("can't replace " + f);
            if (!tmp.renameTo(f)) throw new java.io.IOException("can't rename " + tmp);
        } catch (Throwable t) {
            ClipPanelHooks.log("Preview cache: couldn't save " + f + " (" + t + ")");
        }
    }
}
