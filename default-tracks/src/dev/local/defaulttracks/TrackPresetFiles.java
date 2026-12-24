package dev.local.defaulttracks;

import bitwig.obf.FD;
import bitwig.obf.kNU;
import bitwig.obf.KfO;
import bitwig.obf.zqh;
import bitwig.obf.eKH;
import bitwig.obf.fB;
import bitwig.obf.qmP;
import bitwig.obf.DM;
import bml.notifications.Notifications;
import com.bitwig.base.async.xF;
import com.bitwig.flt.document.core.iface.clipboard.track.TrackHeaderInsertionPoint;
import com.bitwig.flt.document.core.iface.y1s;
import com.bitwig.flt.document.core.master.nB3;
import com.bitwig.flt.document.core.master.tTS;
import com.bitwig.flt.document.file.jkG;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Whole-track default presets: a track saved with its devices, plug-in states, mixer settings and color.
 *
 * The technique is the one noctaur's Track Presets mod (NocTweaks, MIT license) found: a preset is a small Bitwig
 * project holding just the saved track. Saving copies the track into a new, unopened project (as Bitwig does when
 * tracks are dragged onto a new project tab) and writes that; loading opens the file and inserts its track.
 */
final class TrackPresetFiles {
    static final String EXT = ".bwproject";

    private TrackPresetFiles() {}

    /** <user library>/Default Tracks, or the custom folder when the settings say so. */
    static File folder() {
        if (Settings.useCustomFolder() && !Settings.customFolder().isBlank()) return new File(Settings.customFolder());
        return new File(PresetFinder.userLibrary(), "Default Tracks");
    }

    static File file(Kind kind) { return new File(folder(), kind.presetName + EXT); }

    /** The kind of track this is, or null for one the mod can't make (a group, an FX track, the master). */
    static Kind kindOf(Object track) {
        if (!(track instanceof DM t)) return null;
        fB type = t.HYB();
        for (Kind kind : Kind.values()) if (kind.type == type) return kind;
        return null;
    }

    // ------------------------------------------------------------------ save

    /** Saves the track from the given project as the default track of its kind (replacing the last one). */
    static void save(Object track, nB3 source, Kind kind) throws Exception {
        File dir = folder();
        File target = file(kind);
        DefaultTracks.MOD.log("saving the " + kind.label + " track to " + target);
        if (!dir.isDirectory() && !dir.mkdirs()) {
            DefaultTracks.MOD.log("could not create the folder " + dir);
            Notifications.toast("Default Tracks: could not create the folder " + dir);
            return;
        }
        nB3 doc = nB3.uLg();      // a new, unopened project
        doc.VWV(source.xnp());
        AtomicBoolean written = new AtomicBoolean();
        java.util.concurrent.atomic.AtomicReference<java.util.concurrent.ScheduledFuture<?>> fallback =
                new java.util.concurrent.atomic.AtomicReference<>();
        Runnable write = () -> {
            if (!written.compareAndSet(false, true)) return;
            java.util.concurrent.ScheduledFuture<?> pending = fallback.get();
            if (pending != null) pending.cancel(false);
            try {
                int n = doc.eZk().J3n();
                if (n == 0) {
                    DefaultTracks.MOD.log("the copy of the track is empty; nothing saved");
                    notSaved(kind);
                    return;
                }
                // Written beside the saved default and checked first, so a failed write can't damage it.
                File keep = new File(dir, ".previous");
                File temp = new File(keep.isDirectory() || keep.mkdirs() ? keep : dir, kind.presetName + ".new" + EXT);
                Files.deleteIfExists(temp.toPath());
                jkG.oUy().PDZ(doc, temp);
                if (!isProject(temp)) {
                    DefaultTracks.MOD.log("Bitwig reported no error but " + temp + " holds no project");
                    Files.deleteIfExists(temp.toPath());
                    notSaved(kind);
                    return;
                }
                keepPrevious(target, keep);
                replace(temp, target);
                DefaultTracks.MOD.log("saved " + kind.presetName + " (" + n + " track) to " + target);
                // plug-in states live in separate files; put them inside the preset like a saved project does
                Thread t = new Thread(() -> embedPluginStates(target), "Default track plug-in states");
                t.setDaemon(true);
                t.start();
                Notifications.toast("Default Tracks: saved as the Default " + kind.label + " Track");
            } catch (Throwable t) {
                DefaultTracks.MOD.log("writing " + target + " failed", t);
                notSaved(kind);
            }
        };
        // copying can finish later (plug-in states come from the audio engine): write when it reports back
        doc.eZk().sxw(new ArrayList<Object>(List.of(track)), 0, true, new xF() {
            @Override
            public void sxw(Object result) { FD.PDZ(write); }

            @Override
            public void sxw(Exception e) {
                DefaultTracks.MOD.log("copying the track failed; nothing saved", e);
                if (!written.compareAndSet(false, true)) return;
                java.util.concurrent.ScheduledFuture<?> pending = fallback.get();
                if (pending != null) pending.cancel(false);
                FD.PDZ(() -> notSaved(kind));
            }
        }, null);
        // In case the copy never reports back. Long enough for big plug-in states (8 s could write a preset whose
        // copy hadn't finished); cancelled as soon as Bitwig reports back. One shared thread, not a Timer per save.
        if (!written.get()) {
            fallback.set(FALLBACK.schedule(() -> {
                if (!written.get()) DefaultTracks.MOD.log("copying the track didn't report back in 30 s; writing it anyway");
                FD.sxw(write);
            }, 30, java.util.concurrent.TimeUnit.SECONDS));
        }
    }

    private static void notSaved(Kind kind) {
        Notifications.toast("Default Tracks: could not save the track; your Default " + kind.label
                + " Track is unchanged (see the log)");
    }

    /**
     * Keeps the default about to be replaced, in case the new one was saved by mistake. Copied, not moved: Windows
     * won't move a file Bitwig still has open, and a failed backup mustn't stop the save.
     */
    private static void keepPrevious(File target, File keep) {
        if (!target.exists()) return;
        try {
            Files.copy(target.toPath(), new File(keep, target.getName()).toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            DefaultTracks.MOD.log("could not keep the previous " + target.getName(), e);
        }
    }

    /** Whether the file starts like a Bitwig project and holds more than the 40-character header. */
    private static boolean isProject(File file) throws java.io.IOException {
        if (!file.isFile() || file.length() <= 40) return false;
        try (java.io.InputStream in = Files.newInputStream(file.toPath())) {
            return new String(in.readNBytes(4), StandardCharsets.US_ASCII).equals("BtWg");
        }
    }

    private static final java.util.concurrent.ScheduledExecutorService FALLBACK =
            java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "default-tracks-save-fallback");
                t.setDaemon(true);
                return t;
            });

    private static final Pattern STATE_FILE = Pattern.compile(
            "([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})\\.[A-Za-z]");

    /**
     * A Bitwig project file is a header, the document, then a zip of "plugin-states/<file>" entries whose start is
     * stored in the header (characters 24-40, hex). Bitwig's plain document writer leaves the zip out, so this adds
     * the plug-in state files the document names (waiting a few seconds for ones the audio engine is still writing).
     */
    static void embedPluginStates(File target) {
        try {
            File dir = eKH.tUk();
            byte[] data = Files.readAllBytes(target.toPath());
            if (data.length < 40 || data[0] != 'B' || data[1] != 't' || data[2] != 'W' || data[3] != 'g') {
                DefaultTracks.MOD.log(target.getName() + " has an unexpected header; plug-in states not added");
                return;
            }
            long resources = Long.parseLong(new String(data, 24, 16, StandardCharsets.US_ASCII), 16);
            if (resources != 0) return;   // already has them
            LinkedHashSet<String> ids = new LinkedHashSet<>();
            Matcher m = STATE_FILE.matcher(new String(data, StandardCharsets.ISO_8859_1));
            while (m.find()) ids.add(m.group(1).toLowerCase(Locale.ROOT));
            if (ids.isEmpty()) return;
            List<File> files = new ArrayList<>();
            List<String> missing = new ArrayList<>();
            for (int wait = 0; wait < 40; wait++) {
                files.clear();
                missing.clear();
                File[] all = dir.listFiles();
                for (String id : ids) {
                    File found = null;
                    if (all != null) {
                        for (File f : all) {
                            if (f.isFile() && f.getName().toLowerCase(Locale.ROOT).startsWith(id + ".")) found = f;
                        }
                    }
                    if (found == null) missing.add(id); else files.add(found);
                }
                if (missing.isEmpty()) break;
                Thread.sleep(250);
            }
            ByteArrayOutputStream zipBytes = new ByteArrayOutputStream();
            try (ZipOutputStream zip = new ZipOutputStream(zipBytes)) {
                for (File f : files) {
                    zip.putNextEntry(new ZipEntry("plugin-states/" + f.getName()));
                    zip.write(Files.readAllBytes(f.toPath()));
                    zip.closeEntry();
                }
            }
            if (files.isEmpty()) {
                DefaultTracks.MOD.log("no plug-in state files found for " + target.getName() + " (missing " + missing + ")");
                return;
            }
            byte[] header = String.format("%016x", (long) data.length).getBytes(StandardCharsets.US_ASCII);
            System.arraycopy(header, 0, data, 24, 16);
            File tmp = new File(target.getParentFile(), target.getName() + ".tmp");
            try (OutputStream out = new FileOutputStream(tmp)) {
                out.write(data);
                zipBytes.writeTo(out);
            }
            replace(tmp, target);
            DefaultTracks.MOD.log("added " + files.size() + " plug-in state(s) to " + target.getName()
                    + (missing.isEmpty() ? "" : " (still missing " + missing + ")"));
        } catch (Throwable t) {
            DefaultTracks.MOD.log("could not add plug-in states to " + target, t);
        }
    }

    /**
     * Puts the temporary file in place of the target. macOS replaces a file that is open; Windows refuses while
     * anything (Bitwig, a virus scanner, a sync client) has it open, so this retries and then copies over it.
     */
    private static void replace(File tmp, File target) throws Exception {
        Exception last = null;
        for (int attempt = 0; attempt < 5; attempt++) {
            try {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
                return;
            } catch (Exception e) {
                last = e;
                Thread.sleep(200);
            }
        }
        DefaultTracks.MOD.log("could not move " + tmp.getName() + " into place (" + last + "); copying instead");
        Files.copy(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        if (!tmp.delete()) tmp.deleteOnExit();
    }

    // ------------------------------------------------------------------ load

    /** The saved track, read from its file (in a project of its own), or null when the file holds none. */
    static Object read(File file) {
        try {
            qmP.sxw(file);   // unpack the preset's plug-in states, as Bitwig does for packaged files
        } catch (Throwable ignored) {
            // none inside
        }
        nB3 preset = nB3.sxw(file, eKH.cyM());
        tTS tracks = preset.eZk();
        for (Object child : tracks.aLZ()) {
            if (child instanceof DM) return child;
        }
        return null;
    }

    /** Puts the saved track into the container at the index (Bitwig copies it over from the preset's project). */
    static void insert(Object track, tTS into, int index) {
        into.upb(new ArrayList<Object>(List.of(track)), index, true, null);
    }

    /**
     * Puts the saved track right after another track, in that track's group. Bitwig's paste inserts at the insertion
     * point's index, before the track there (its "drop onto" and "insert before" flags made no difference). So: at the
     * next track's index when there is one, otherwise at the end of the project or of the group.
     */
    static void insertAfter(Object track, tTS parent, y1s after, tTS root) {
        int at = parent.sxw(after);
        int count = parent.J3n();
        if (at >= 0 && at + 1 < count) {
            paste(track, parent, new TrackHeaderInsertionPoint(parent, kNU.sxw, at + 1, false, false), "before the next track");
        } else if (parent == root) {
            DefaultTracks.MOD.log("pasting at the end of the project (" + count + ")");
            insert(track, parent, count);
        } else {
            insertIntoGroup(track, parent);
        }
    }

    /**
     * Adds the saved track at the end of a group: a paste into the group at its track count. (Bitwig's paste here
     * ignores "drop onto": pointing at the group from outside put the track above the group.)
     */
    static void insertIntoGroup(Object track, tTS group) {
        paste(track, group, new TrackHeaderInsertionPoint(group, kNU.sxw, group.J3n(), false, false), "at the end of the group");
    }

    private static void paste(Object track, tTS receiver, TrackHeaderInsertionPoint point, String what) {
        com.bitwig.flt.document.core.iface.clipboard.track.xF clip =
                com.bitwig.flt.document.core.iface.clipboard.track.xF.sxw(new ArrayList<Object>(List.of(track)), kNU.sxw);
        DefaultTracks.MOD.log("pasting " + what + ": " + point);
        // the paste comes back as an operation to run, as in Bitwig's own insert (GJy's List/int/boolean/PPR insert)
        com.bitwig.flt.document.core.master.m2G paste = receiver.oUy(clip, point, KfO.sxw.sxw(zqh.PDZ, true));
        if (paste == null) {
            DefaultTracks.MOD.log("Bitwig could not paste the saved track " + what + "; adding it at the end instead");
            insert(track, receiver, receiver.J3n());
            return;
        }
        paste.PDZ(null);
    }
}
