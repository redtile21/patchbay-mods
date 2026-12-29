package dev.redtile21.clippanel;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import bitwig.obf.fuq; // clip interface
import bitwig.obf.dgj; // Ramona property schema (tWW() == true means transient/not serialized)
import com.bitwig.flt.document.core.iface.iAY; // track interface (never walk into tracks)
import com.bitwig.flt.document.core.iface.esF; // project interface (never walk into project)
import com.bitwig.flt.document.core.master.tTS; // group track
import com.bitwig.flt.document.core.master.file_preview.xF; // file preview
import com.bitwig.flt.document.core.master.J1X; // track
import com.bitwig.ramona.core.XVw;  // a property of a Ramona model object
import com.bitwig.ramona.core.hYU; // a Ramona list element
import com.bitwig.ramona.core.u3l; // a reference of a Ramona model object
import com.bitwig.ramona.core.WJi; // a list of a Ramona model object
import com.bitwig.ramona.core.hjh; // a Ramona model object

/**
 * Computes a full-property canonical SHA-256 fingerprint for any Bitwig clip ({@code ytz})
 * — including its shared content timeline (notes, audio events, automation points) — and
 * collapses identical replicates into a single {@link ClipEntry} with a replicate count.
 */
public final class ClipDeduplicator {
    private static final int MAX_DEPTH = 18;
    private static final int MAX_NODES = 25_000;

    /** Properties that are unique per Ramona object instance or editor viewport state at ANY depth. */
    private static final Set<String> IGNORED_ANY_DEPTH_PROPS = Set.of(
            "managed_object_id",
            "uid",
            "uuid",
            "id",
            "identifier",
            "object_id",
            "clip_id",
            "alias_id",
            "creation_time",
            "referencing_clips",
            "referenced_by",
            "clips",
            "owners",
            "owner",
            "displayed_title",
            "has_been_initialized"
    );

    private static volatile boolean loggedDiff;

    /** Top-level clip properties that vary by timeline/launcher placement or live playback state. */
    private static final Set<String> IGNORED_ROOT_PROPS = Set.of(
            "time",
            "start",
            "start_time",
            "clip_start",
            "timeline_time",
            "beat_time",
            "start_beat",
            "position",
            "slot_index",
            "displayed_title",
            "original_event",
            "is_queued",
            "queued_start_position",
            "queued_start_marker",
            "is_playing",
            "is_overdubbing",
            "current_seed",
            "current_loop_iteration",
            "current_seed_pdc_delayed",
            "current_loop_iteration_pdc_delayed"
    );

    /** Reference/property names that point to a clip's shared content timeline (notes/audio/automation). */
    private static final Set<String> CONTENT_REF_KEYS = Set.of(
            "content_timeline_reference",
            "content_timeline",
            "referenced_timeline",
            "timeline",
            "content",
            "target",
            "clip_content"
    );

    private ClipDeduplicator() {
    }

    /**
     * Raw scanned clip before deduplication. {@code arrangement}: the Arrangements-mod arrangement it's in
     * ("" when that mod isn't in use); {@code origin}: where a clip decoded from a hidden (not shown) arrangement came
     * from, null for a clip on screen.
     */
    public record RawClip(Object clip, ClipKind kind, String name, String trackName, double lengthBeats,
                          String arrangement, ArrangementsBridge.ParkedClip origin) {
        public RawClip(Object clip, ClipKind kind, String name, String trackName, double lengthBeats) {
            this(clip, kind, name, trackName, lengthBeats, "", null);
        }

        public boolean parked() {
            return origin != null;
        }
    }

    /**
     * Deduplicates scanned clips, counts identical replicates, and sorts the result for display
     * ({@link #DISPLAY_ORDER}). Fingerprinting is the expensive part (a live clip's whole content is hashed), so it
     * runs one clip per {@link #step()}: the scanner calls it in its UI-thread time slices, so a big project doesn't
     * freeze the screen. {@link #finish} then only groups the keys.
     *
     * Live clips first: their full fingerprint (content included) is registered under an alias key that a parked copy
     * of the same clip can also compute (its content can't be read while detached).
     */
    public static final class Session {
        private final List<RawClip> ordered;
        private final String[] aliases;
        private final String[] fingerprints;
        private final Map<String, String> fpByAlias = new java.util.HashMap<>();
        private final Map<String, List<String>> sampleTokensByKey = new java.util.HashMap<>();
        private final Set<String> liveFingerprints = new java.util.HashSet<>();
        private int next;

        public Session(List<RawClip> rawClips) {
            ordered = new ArrayList<>(rawClips == null ? 0 : rawClips.size());
            if (rawClips != null) {
                for (RawClip raw : rawClips) if (!raw.parked()) ordered.add(raw);
                for (RawClip raw : rawClips) if (raw.parked()) ordered.add(raw);
            }
            aliases = new String[ordered.size()];
            fingerprints = new String[ordered.size()];
        }

        public boolean done() {
            return next >= ordered.size();
        }

        /** Keys one clip. Parked clips are keyed after all live ones (ordered), so their lookup sees every live clip. */
        public void step() {
            int i = next++;
            RawClip raw = ordered.get(i);
            String alias = aliasKey(raw);
            aliases[i] = alias;
            if (raw.parked()) {
                String live = alias == null ? null : fpByAlias.get(alias);
                fingerprints[i] = live != null ? live : "P:" + hashTokens(List.of("PARKED", alias == null ? "" : alias));
                return;
            }
            List<String> tokens = collectAllTokens(raw.clip(), raw.kind(), raw.name());
            String fp = hashTokens(tokens);
            fingerprints[i] = fp;
            if (alias != null) fpByAlias.putIfAbsent(alias, fp);
            // Log once why two same-named clips didn't merge (keeps one sample per name, only until that happens).
            if (!loggedDiff) {
                String nameKey = raw.kind() + ":" + (raw.name() == null ? "" : raw.name());
                List<String> sample = sampleTokensByKey.get(nameKey);
                if (sample == null) {
                    sampleTokensByKey.put(nameKey, tokens);
                } else if (!liveFingerprints.contains(fp)) {
                    loggedDiff = true;
                    logFirstDiff(nameKey, sample, tokens);
                    sampleTokensByKey.clear();
                }
            }
            liveFingerprints.add(fp);
        }

        /** Groups the keyed clips. project: only a key for logging each project's summary once. */
        public List<ClipEntry> finish(Object project) {
            while (!done()) step();
            sampleTokensByKey.clear();
            if (ordered.isEmpty()) return List.of();
            Map<String, RawClip> representatives = new LinkedHashMap<>();
            Map<String, Integer> counts = new LinkedHashMap<>();
            Map<String, java.util.LinkedHashSet<String>> arrangementsByKey = new LinkedHashMap<>();
            int parkedMatched = 0, parkedTotal = 0;
            for (int i = 0; i < ordered.size(); i++) {
                RawClip raw = ordered.get(i);
                String fp = fingerprints[i];
                if (raw.parked()) {
                    parkedTotal++;
                    if (!fp.startsWith("P:")) parkedMatched++;
                }
                // Prefer an on-screen clip as the representative (native drag & live preview), else the first parked one.
                RawClip current = representatives.get(fp);
                if (current == null || (current.parked() && !raw.parked())) representatives.put(fp, raw);
                counts.merge(fp, 1, Integer::sum);
                if (raw.arrangement() != null && !raw.arrangement().isEmpty()) {
                    arrangementsByKey.computeIfAbsent(fp, k -> new java.util.LinkedHashSet<>()).add(raw.arrangement());
                }
            }

            if (parkedTotal > 0) {
                String summary = "Dedup: " + parkedMatched + " of " + parkedTotal + " parked clip(s) matched an on-screen clip";
                if (!summary.equals(lastParkedSummary.put(project, summary))) ClipPanelHooks.log(summary);
            }
            List<ClipEntry> result = new ArrayList<>(representatives.size());
            for (Map.Entry<String, RawClip> entry : representatives.entrySet()) {
                String fp = entry.getKey();
                RawClip rep = entry.getValue();
                result.add(new ClipEntry(
                        rep.clip(),
                        rep.kind(),
                        rep.name(),
                        rep.trackName(),
                        rep.lengthBeats(),
                        fp,
                        counts.getOrDefault(fp, 1),
                        List.copyOf(arrangementsByKey.getOrDefault(fp, new java.util.LinkedHashSet<>())),
                        rep.origin()
                ));
            }
            result.sort(DISPLAY_ORDER);
            return Collections.unmodifiableList(result);
        }
    }

    /**
     * The panel's order: by name (case-insensitive, numbers by value: "Clip 2" before "Clip 10"), then kind, track
     * and length. It depends only on what the user sees, so it doesn't change when clips move, arrangements switch
     * or a scan finds them in a different order. The fingerprint is the last tie-break, for a total order.
     */
    private static final Comparator<ClipEntry> DISPLAY_ORDER = Comparator
            .comparing((ClipEntry e) -> e.name() == null ? "" : e.name(), ClipDeduplicator::compareNatural)
            .thenComparing(ClipEntry::kind)
            .thenComparing((ClipEntry e) -> e.trackName() == null ? "" : e.trackName(), ClipDeduplicator::compareNatural)
            .thenComparingDouble(ClipEntry::lengthBeats)
            .thenComparing(e -> e.fingerprint() == null ? "" : e.fingerprint());

    /** Case-insensitive compare where runs of digits compare by numeric value. */
    static int compareNatural(String a, String b) {
        int i = 0, j = 0, na = a.length(), nb = b.length();
        while (i < na && j < nb) {
            char ca = a.charAt(i), cb = b.charAt(j);
            if (Character.isDigit(ca) && Character.isDigit(cb)) {
                int si = i, sj = j;
                while (i < na && Character.isDigit(a.charAt(i))) i++;
                while (j < nb && Character.isDigit(b.charAt(j))) j++;
                String da = a.substring(si, i).replaceFirst("^0+(?=.)", "");
                String db = b.substring(sj, j).replaceFirst("^0+(?=.)", "");
                if (da.length() != db.length()) return da.length() - db.length();
                int c = da.compareTo(db);
                if (c != 0) return c;
                continue;
            }
            int c = Character.compare(Character.toLowerCase(Character.toUpperCase(ca)),
                    Character.toLowerCase(Character.toUpperCase(cb)));
            if (c != 0) return c;
            i++;
            j++;
        }
        int c = (na - i) - (nb - j);
        return c != 0 ? c : a.compareTo(b);
    }

    private static final Map<Object, String> lastParkedSummary = new java.util.WeakHashMap<>();

    /** True while computing shallow tokens: no content walk, and the clip's content reference is left out. */
    private static boolean shallowMode;

    /**
     * Key shared by a live clip and a parked copy of it: the clip's own properties without its content (shallow
     * tokens) plus the identity of the content it refers to ({@link ArrangementsBridge#referenceKey}). Null if the
     * clip has no content reference.
     */
    private static String aliasKey(RawClip raw) {
        String ref = ArrangementsBridge.referenceKey(raw.clip());
        if (ref == null) return null;
        shallowMode = true;
        try {
            return hashTokens(collectAllTokens(raw.clip(), raw.kind(), raw.name())) + "|" + ref;
        } finally {
            shallowMode = false;
        }
    }

    /** Computes a canonical SHA-256 hex digest of the clip's type, name, properties, and content. */
    public static String fingerprint(Object clipObj, ClipKind kind, String displayedName) {
        return hashTokens(collectAllTokens(clipObj, kind, displayedName));
    }

    private static List<String> collectAllTokens(Object clipObj, ClipKind kind, String displayedName) {
        List<String> tokens = new ArrayList<>(64);
        tokens.add("KIND:" + (kind == null ? "UNKNOWN" : kind.name()));
        tokens.add("DISPLAY:" + (displayedName == null ? "" : displayedName));
        try {
            Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<>());
            int[] budget = new int[] {MAX_NODES};
            if (clipObj instanceof hjh root) {
                collectObject(tokens, root, 0, visited, budget);
            } else if (clipObj != null) {
                tokens.add("OBJ:" + clipObj);
            }
            // Explicitly hash the clip's content timeline (BVS.ZRB() -> oxD: notes, audio events, automation points)
            if (clipObj instanceof fuq bvs && !shallowMode) {
                try {
                    Object content = bvs.Dmn();
                    if (content instanceof hjh contentObj && !isContainerBoundary(contentObj)) {
                        tokens.add("CLIP_CONTENT:");
                        collectObject(tokens, contentObj, 1, visited, budget);
                    }
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable t) {
            tokens.add("ERR:" + System.identityHashCode(clipObj));
        }
        return tokens;
    }

    private static void logFirstDiff(String nameKey, List<String> a, List<String> b) {
        try {
            StringBuilder sb = new StringBuilder();
            sb.append("Dedup diff for ").append(nameKey)
                    .append(" (len ").append(a.size()).append(" vs ").append(b.size()).append("): ");
            int max = Math.min(a.size(), b.size());
            int shown = 0;
            for (int i = 0; i < max && shown < 5; i++) {
                if (!a.get(i).equals(b.get(i))) {
                    String prev = i > 0 ? a.get(i - 1) : "";
                    sb.append("[@").append(i).append(" after ").append(prev).append(": ")
                            .append(a.get(i)).append(" != ").append(b.get(i)).append("] ");
                    shown++;
                }
            }
            ClipPanelHooks.log(sb.toString());
        } catch (Throwable ignored) {
        }
    }

    private static boolean isIgnoredAtAnyDepth(String lower) {
        return IGNORED_ANY_DEPTH_PROPS.contains(lower)
                || lower.endsWith("_id")
                || lower.endsWith("_uuid")
                || lower.endsWith("_uid")
                || lower.contains("scroll")
                || lower.contains("per_pixel")
                || lower.contains("zoom")
                || lower.contains("viewport")
                || lower.contains("visible_range")
                || lower.contains("cursor")
                || lower.contains("playhead");
    }

    private static boolean isContainerBoundary(Object obj) {
        return obj instanceof esF || obj instanceof J1X || obj instanceof tTS
                || obj instanceof iAY || obj instanceof xF;
    }

    private static String hashTokens(List<String> tokens) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (String s : tokens) {
                byte[] bytes = s.getBytes(StandardCharsets.UTF_8);
                md.update(bytes);
                md.update((byte) 0x1F);
            }
            return toHex(md.digest());
        } catch (Throwable t) {
            return "ERR:" + tokens.hashCode();
        }
    }

    private static void collectObject(List<String> out, hjh obj, int depth, Set<Object> visited, int[] budget) {
        if (obj == null || depth > MAX_DEPTH || budget[0] <= 0) return;
        if (depth > 0 && isContainerBoundary(obj)) {
            out.add("BOUNDARY:" + Names.simple(obj.getClass()));
            return;
        }
        if (!visited.add(obj)) {
            out.add("REF_SEEN");
            return;
        }
        budget[0]--;
        out.add("OBJ_START:" + Names.simple(obj.getClass()));

        // 1. All Ramona properties (sorted by property name for determinism)
        try {
            List<?> props = obj.VvC();
            if (props != null && !props.isEmpty()) {
                List<XVw> sorted = new ArrayList<>(props.size());
                for (Object p : props) {
                    if (p instanceof XVw prop) sorted.add(prop);
                }
                sorted.sort(Comparator.comparing(ClipDeduplicator::propName));
                for (XVw prop : sorted) {
                    // Skip all transient (non-serialized) Ramona runtime/engine properties!
                    try {
                        dgj schema = prop.FUU();
                        if (schema != null && schema.BEU()) continue;
                    } catch (Throwable ignored) {
                    }
                    String key = propName(prop);
                    String lower = key.toLowerCase(Locale.ROOT);
                    if (isIgnoredAtAnyDepth(lower)) continue;
                    if (depth == 0 && IGNORED_ROOT_PROPS.contains(lower)) continue;
                    if (shallowMode && depth == 0 && CONTENT_REF_KEYS.contains(lower)) continue;
                    out.add("P:" + key);
                    collectValue(out, prop.getValue(), obj, depth + 1, false, visited, budget);
                }
            }
        } catch (Throwable ignored) {
        }

        // 2. Owned Ramona references only (skip EO properties already hashed in step 1)
        try {
            List<?> refs = obj.UMN();
            if (refs != null) {
                for (Object r : refs) {
                    if (!(r instanceof u3l ref) || r instanceof XVw) continue;
                    if (shallowMode && depth == 0) continue; // a root reference may be the (unresolved) content
                    Object val = ref.getValue();
                    if (val instanceof hjh child && !isContainerBoundary(child) && child.K_() == obj) {
                        out.add("OWNED_REF:");
                        collectObject(out, child, depth + 1, visited, budget);
                    }
                }
            }
        } catch (Throwable ignored) {
        }

        // 3. All owned Ramona lists (notes, audio events, automation points, etc.)
        try {
            List<?> lists = obj.ZiQ();
            if (lists != null) {
                int listIdx = 0;
                for (Object l : lists) {
                    if (!(l instanceof WJi list)) continue;
                    int size = list.PDZ();
                    out.add("LIST:" + (listIdx++) + ":" + size);
                    for (int i = 0; i < size && budget[0] > 0; i++) {
                        hYU elem = list.oUy(i);
                        if (elem instanceof hjh child && !isContainerBoundary(child) && child.K_() == obj) {
                            collectObject(out, child, depth + 1, visited, budget);
                        } else if (elem != null && !(elem instanceof hjh)) {
                            collectValue(out, elem, obj, depth + 1, false, visited, budget);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }

        out.add("OBJ_END");
    }

    private static void collectValue(
            List<String> out,
            Object value,
            hjh owner,
            int depth,
            boolean followExternal,
            Set<Object> visited,
            int[] budget) {
        if (value == null) {
            out.add("NULL");
        } else if (value instanceof Number n) {
            double d = n.doubleValue();
            if (d == 0.0) d = 0.0;
            out.add("NUM:" + Double.doubleToLongBits(d));
        } else if (value instanceof Boolean || value instanceof String || value instanceof Enum<?>) {
            out.add("VAL:" + value);
        } else if (value instanceof byte[] arr) {
            out.add("BYTES:" + arr.length + ":" + toHex(arr));
        } else if (value instanceof int[] arr) {
            out.add("INTS:" + Arrays.toString(arr));
        } else if (value instanceof long[] arr) {
            out.add("LONGS:" + Arrays.toString(arr));
        } else if (value instanceof double[] arr) {
            out.add("DOUBLES:" + Arrays.toString(arr));
        } else if (value instanceof float[] arr) {
            out.add("FLOATS:" + Arrays.toString(arr));
        } else if (value instanceof boolean[] arr) {
            out.add("BOOLS:" + Arrays.toString(arr));
        } else if (value instanceof Object[] arr) {
            out.add("ARR:" + arr.length);
            for (Object item : arr) {
                if (budget[0] <= 0) break;
                collectValue(out, item, owner, depth + 1, false, visited, budget);
            }
        } else if (value instanceof Collection<?> col) {
            out.add("COL:" + col.size());
            for (Object item : col) {
                if (budget[0] <= 0) break;
                collectValue(out, item, owner, depth + 1, false, visited, budget);
            }
        } else if (value instanceof hjh child) {
            if (!isContainerBoundary(child) && (child.K_() == owner || followExternal)) {
                collectObject(out, child, depth, visited, budget);
            } else {
                out.add("EXT_REF:" + Names.simple(child.getClass()));
            }
        } else {
            out.add("OTHER:" + Names.simple(value.getClass()) + ":" + value);
        }
    }

    private static String propName(XVw prop) {
        try {
            String n = prop.byo();
            return n == null ? "" : n;
        } catch (Throwable t) {
            return "";
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >>> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }
}
