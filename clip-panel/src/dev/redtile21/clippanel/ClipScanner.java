package dev.redtile21.clippanel;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import bitwig.obf.fuq; // clip interface (Note, Audio, Automation)
import bitwig.obf.aGL; // Note clip
import bitwig.obf.fgE; // Audio clip
import bitwig.obf.fwd; // channel
import bitwig.obf.dqY; // Bitwig UI event loop
import bitwig.obf.OfM; // Automation clip (Bitwig 6)
import bitwig.obf.wli; // global track (tempo, time signature, cue markers; not a user track)
import com.bitwig.flt.document.core.iface.iAY; // track displayed name
import com.bitwig.flt.document.core.master.nB3; // project document (jPe() = its global track)
import com.bitwig.flt.document.core.master.tTS; // group track
import com.bitwig.flt.document.core.master.file_preview.xF; // browser file preview (skip!)
import com.bitwig.flt.document.core.master.J1X; // track
import com.bitwig.ramona.core.XVw;  // Ramona property
import com.bitwig.ramona.core.hYU; // Ramona list element
import com.bitwig.ramona.core.u3l; // Ramona reference
import com.bitwig.ramona.core.WJi; // Ramona list
import com.bitwig.ramona.core.hjh; // Ramona model object

/**
 * Walks the open project's Ramona model on Bitwig's UI thread in short 4 ms slices,
 * collects all Note, Audio, and Bitwig 6 Automation clips (skipping browser file previews),
 * then — when the Arrangements mod is in use — decodes the clips of every hidden arrangement
 * in the same slices, fingerprints the clips (also in slices) and returns the deduplicated {@link ClipEntry} list.
 */
public final class ClipScanner {
    /**
     * Safety net only. Was 50,000, which a 12-track project with a few instruments already exceeded (device
     * parameters), silently cutting off the tracks walked last: typically the ones inside groups.
     */
    private static final int MAX_OBJECTS = 2_000_000;
    /** Devices (and everything in them: parameters, modulators, chains) never hold arranger clips: not walked. */
    static final String DEVICE_PACKAGE =
            packageOf(Names.of(com.bitwig.flt.document.core.master.device.IXS.class)) + "."; // k3K: a group's devices
    private static final long SLICE_NANOS = 4_000_000L;

    /** {@code index}: the Arrangements mod's arrangements ({@link ArrangementsBridge#NONE} without that mod). */
    public record ScanResult(List<ClipEntry> uniqueClips, int totalClips, ArrangementsBridge.Index index, boolean failed) {
        /** The project couldn't be read, which isn't the same as a project without clips. */
        static final ScanResult FAILED = new ScanResult(List.of(), 0, ArrangementsBridge.NONE, true);
    }

    /** A track (or the global track) that may hold parked arrangements, with the name clips on it are listed under. */
    private record Owner(hjh track, String trackName) {
    }

    private record Node(hjh object, String trackName) {
    }

    private final hjh root;
    private final ArrangementsBridge.Cache cache;
    private final BooleanSupplier cancelled;
    private final Consumer<ScanResult> onDone;
    private final Deque<Node> stack = new ArrayDeque<>();
    private final Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
    private final List<ClipDeduplicator.RawClip> found = new ArrayList<>();
    private final List<Owner> owners = new ArrayList<>();
    private hjh global;
    private int looked;
    /** Phase 2 (after the walk): one task per (owner, hidden arrangement), run in the same time slices. */
    private Deque<Runnable> parkedWork;
    private ArrangementsBridge.Index index = ArrangementsBridge.NONE;
    /** Phase 3: fingerprinting the clips found, one clip at a time, in the same time slices. */
    private ClipDeduplicator.Session dedup;
    private int parkedFound;
    private int tracksSeen;
    private final long startedNanos = System.nanoTime();
    private int devicesSkipped;

    private static String packageOf(String className) {
        int dot = className.lastIndexOf('.');
        return dot < 0 ? "" : className.substring(0, dot);
    }

    private ClipScanner(hjh root, ArrangementsBridge.Cache cache, BooleanSupplier cancelled, Consumer<ScanResult> onDone) {
        this.root = root;
        this.cache = cache;
        this.cancelled = cancelled;
        this.onDone = onDone;
        this.stack.push(new Node(root, ""));
    }

    static void scan(Object project, ArrangementsBridge.Cache cache, BooleanSupplier cancelled, Consumer<ScanResult> onDone) {
        if (!(project instanceof hjh root)) {
            ClipPanelHooks.log("Scan: the browser has no project to read (" + (project == null ? "none" : Names.simple(project.getClass())) + ")");
            if (onDone != null) onDone.accept(ScanResult.FAILED);
            return;
        }
        ClipScanner scanner = new ClipScanner(root, cache, cancelled, onDone);
        dqY.qXe().asyncExec(scanner::slice);
    }

    private void slice() {
        try {
            if (cancelled != null && cancelled.getAsBoolean()) return;
            long until = System.nanoTime() + SLICE_NANOS;
            while (!stack.isEmpty() && looked < MAX_OBJECTS && System.nanoTime() < until) {
                step(stack.pop());
            }
            if (!stack.isEmpty() && looked < MAX_OBJECTS) {
                dqY.qXe().asyncExec(this::slice);
                return;
            }
            if (parkedWork == null) {
                logWalk();
                planParked();
            }
            while (!parkedWork.isEmpty() && System.nanoTime() < until) {
                parkedWork.pop().run();
            }
            if (!parkedWork.isEmpty()) {
                dqY.qXe().asyncExec(this::slice);
                return;
            }
            if (dedup == null) dedup = new ClipDeduplicator.Session(found);
            while (!dedup.done() && System.nanoTime() < until) {
                dedup.step();
            }
            if (!dedup.done()) {
                dqY.qXe().asyncExec(this::slice);
                return;
            }
            List<ClipEntry> deduped = dedup.finish(root);
            if (onDone != null && (cancelled == null || !cancelled.getAsBoolean())) {
                onDone.accept(new ScanResult(deduped, found.size(), index, false));
            }
        } catch (Throwable t) {
            ClipPanelHooks.logError("ClipScanner.slice failed", t);
            if (onDone != null && (cancelled == null || !cancelled.getAsBoolean())) {
                onDone.accept(ScanResult.FAILED);
            }
        }
    }

    private void step(Node node) {
        hjh obj = node.object();
        if (obj == null || !seen.add(obj)) return;
        looked++;

        // Skip browser file preview documents
        if (obj instanceof xF) return;

        String trackName = node.trackName();
        if (isUserTrack(obj)) {
            String tn = displayName(obj);
            if (!tn.isEmpty()) trackName = tn;
            tracksSeen++;
        }

        if (obj instanceof wli) {
            global = obj;
        } else if (obj instanceof fwd channel && !isCueChannel(channel)) {
            owners.add(new Owner(obj, trackName));
        }

        if (obj instanceof fuq clip) {
            ClipKind kind = classify(clip);
            if (kind != null) {
                String name = clipName(clip, obj);
                double len = 0.0;
                try {
                    len = clip.nRx();
                } catch (Throwable ignored) {
                }
                found.add(new ClipDeduplicator.RawClip(clip, kind, name, trackName, len));
            }
            // Do not walk into clip contents during project scan (ClipDeduplicator walks them directly)
            return;
        }

        String className = Names.of(obj);
        if (className.startsWith(DEVICE_PACKAGE)) {
            devicesSkipped++;
            return;
        }

        List<hjh> children = childrenOf(obj);
        for (int i = children.size() - 1; i >= 0; i--) {
            stack.push(new Node(children.get(i), trackName));
        }
    }

    /**
     * After the walk: if the Arrangements mod is in use, tag the on-screen clips with the active arrangement and
     * queue decoding of every hidden arrangement's clips on every owner.
     */
    private void planParked() {
        parkedWork = new ArrayDeque<>();
        hjh projectGlobal = projectGlobalTrack();
        if (projectGlobal != null) {
            if (global != projectGlobal && global != null && !globalMismatchLogged) {
                globalMismatchLogged = true;
                ClipPanelHooks.log("Arrangements: the walk's global track differs from the project's; using the project's");
            }
            global = projectGlobal;
        }
        index = ArrangementsBridge.readIndex(global);
        if (!index.present()) {
            logOnce(global == null
                    ? "Arrangements: no global track found in the scan"
                    : "Arrangements: no arrangement index on the global track (" + Names.simple(global.getClass()) + ")");
            return;
        }
        String activeName = index.activeName();
        for (int i = 0; i < found.size(); i++) {
            ClipDeduplicator.RawClip r = found.get(i);
            found.set(i, new ClipDeduplicator.RawClip(r.clip(), r.kind(), r.name(), r.trackName(), r.lengthBeats(),
                    activeName, null));
        }
        List<Owner> all = new ArrayList<>(owners);
        if (global != null) all.add(new Owner(global, "Global"));
        List<hjh> present = new ArrayList<>();
        for (Owner owner : all) present.add(owner.track());
        cache.keepOnly(present);
        for (ArrangementsBridge.Arrangement a : index.arrangements()) {
            if (a.id().equals(index.activeId())) continue; // on screen: already found by the walk
            for (Owner owner : all) {
                parkedWork.add(() -> {
                    for (ArrangementsBridge.ParkedClip c : ArrangementsBridge.parkedClips(cache, owner.track(), a)) {
                        String name = c.name() == null || c.name().isBlank() ? "" : c.name();
                        found.add(new ClipDeduplicator.RawClip(c.clip(), c.kind(), name, owner.trackName(),
                                c.lengthBeats(), a.name(), c));
                        parkedFound++;
                    }
                });
            }
        }
        parkedWork.add(() -> logOnce("Arrangements: " + index.arrangements().size() + " arrangement(s), "
                + all.size() + " owner(s), " + parkedFound + " parked clip(s) found"));
    }

    /**
     * The project's own global track, the one the Arrangements mod writes its index to (it uses CmH.jPe()):
     * track -> arranger lane (bV_) -> project (cd_) -> global track (jPe). Null if no track gives one.
     */
    private hjh projectGlobalTrack() {
        for (Owner owner : owners) {
            try {
                if (owner.track() instanceof fwd track && track.bU_() != null) {
                    nB3 project = track.bU_().cc_();
                    if (project != null && project.Vyi() != null) return project.Vyi();
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    /** Last logged walk / summary per project (several projects can be open), so each logs only its changes. */
    private static final java.util.Map<Object, String> lastWalkKey = new java.util.WeakHashMap<>();
    private static final java.util.Map<Object, String> lastSummary = new java.util.WeakHashMap<>();

    /**
     * Logs one line when the walk's result changes (tracks, clips, whether the cap cut it short). The cap is a safety
     * net: reaching it means tracks were left out, which is how the group bug showed up.
     */
    private void logWalk() {
        boolean capped = looked >= MAX_OBJECTS;
        String key = tracksSeen + "/" + found.size() + "/" + capped;
        if (key.equals(lastWalkKey.put(root, key))) return;
        ClipPanelHooks.log("Walk: " + tracksSeen + " track(s), " + found.size() + " clip(s), " + looked + " object(s), "
                + devicesSkipped + " device(s) skipped, " + (System.nanoTime() - startedNanos) / 1_000_000 + " ms"
                + (capped ? " - CAP REACHED, " + stack.size() + " left unvisited: some tracks are missing" : ""));
    }
    private static boolean globalMismatchLogged;

    /** Logs a summary only when it differs from this project's previous one. */
    private void logOnce(String message) {
        if (!message.equals(lastSummary.put(root, message))) ClipPanelHooks.log(message);
    }

    private static boolean isCueChannel(fwd channel) {
        try {
            return channel.Eix();
        } catch (Throwable t) {
            return false;
        }
    }

    private static ClipKind classify(fuq clip) {
        if (clip instanceof aGL) return ClipKind.NOTE;
        if (clip instanceof fgE) return ClipKind.AUDIO;
        if (clip instanceof OfM) return ClipKind.AUTOMATION;
        return null;
    }

    private static boolean isUserTrack(hjh obj) {
        if (!(obj instanceof J1X track)) return false;
        if (obj instanceof wli) return false; // global track
        tTS group = track.gCR();
        if (group == null) return false; // root group
        if (obj instanceof fwd ch && ch.Eix()) return false; // cue channel
        if (obj instanceof fwd && group.hwQ() == obj) {
            return group.gCR() == null; // master channel
        }
        return true;
    }

    private static String clipName(fuq clip, hjh obj) {
        try {
            String shown = clip.dH_();
            if (shown != null && !shown.isBlank()) return shown;
        } catch (Throwable ignored) {
        }
        return displayName(obj);
    }

    private static String displayName(hjh obj) {
        try {
            if (obj instanceof iAY track) {
                String shown = track.cb_();
                if (shown != null && !shown.isBlank()) return shown;
            }
            List<?> props = obj.VvC();
            if (props != null) {
                for (Object f : props) {
                    if (f instanceof XVw prop && "name".equals(prop.byo())
                            && prop.getValue() instanceof String s && !s.isBlank()) {
                        return s;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    private static List<hjh> childrenOf(hjh obj) {
        List<hjh> children = new ArrayList<>();
        try {
            List<?> lists = obj.ZiQ();
            if (lists != null) {
                for (Object field : lists) {
                    if (!(field instanceof WJi list)) continue;
                    int size = list.PDZ();
                    for (int i = 0; i < size; i++) {
                        hYU elem = list.oUy(i);
                        if (elem instanceof hjh child && child.K_() == obj) {
                            children.add(child);
                        }
                    }
                }
            }
            List<?> refs = obj.UMN();
            if (refs != null) {
                for (Object field : refs) {
                    if (!(field instanceof u3l ref)) continue;
                    Object val = ref.getValue();
                    if (val instanceof hjh child && child.K_() == obj) {
                        children.add(child);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return children;
    }
}
