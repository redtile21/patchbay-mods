package dev.redtile21.clippanel;

import java.lang.ref.WeakReference;
import java.util.List;
import java.util.Locale;

/**
 * One deduplicated clip entry in the live project index.
 */
public final class ClipEntry {
    private final WeakReference<Object> clipRef;
    private final ClipKind kind;
    private final String name;
    private final String trackName;
    private final double lengthBeats;
    private final String fingerprint;
    private final int count;
    private final List<String> arrangements;
    /** Where a clip decoded from a hidden arrangement came from; also what keeps it (nothing else in Bitwig does). */
    private final ArrangementsBridge.ParkedClip origin;

    public ClipEntry(
            Object clip,
            ClipKind kind,
            String name,
            String trackName,
            double lengthBeats,
            String fingerprint,
            int count,
            List<String> arrangements,
            ArrangementsBridge.ParkedClip origin) {
        this.clipRef = new WeakReference<>(clip);
        this.kind = kind;
        this.name = name == null || name.isBlank() ? "(Unnamed Clip)" : name;
        this.trackName = trackName == null ? "" : trackName;
        this.lengthBeats = Double.isFinite(lengthBeats) && lengthBeats > 0 ? lengthBeats : 0.0;
        this.fingerprint = fingerprint;
        this.count = Math.max(1, count);
        this.arrangements = arrangements == null ? List.of() : List.copyOf(arrangements);
        this.origin = origin;
    }

    /** Arrangements (Arrangements mod) that contain this clip, in index order; empty without that mod. */
    public List<String> arrangements() {
        return arrangements;
    }

    /** True when the representative clip is only in hidden arrangements (a detached, decoded copy). */
    public boolean parked() {
        return origin != null;
    }

    ArrangementsBridge.ParkedClip origin() {
        return origin;
    }

    public Object clip() {
        return clipRef.get();
    }

    public ClipKind kind() {
        return kind;
    }

    public String name() {
        return name;
    }

    public String trackName() {
        return trackName;
    }

    public double lengthBeats() {
        return lengthBeats;
    }

    public String formattedLength() {
        if (lengthBeats <= 0.0) return "—";
        double bars = lengthBeats / 4.0;
        String beatsStr = formatNum(lengthBeats);
        String barsStr = formatNum(bars);
        return beatsStr + " beats (" + barsStr + (bars == 1.0 ? " bar)" : " bars)");
    }

    private static String formatNum(double v) {
        if (Math.abs(v - Math.rint(v)) < 1e-4) {
            return Long.toString(Math.round(v));
        }
        return String.format(Locale.ROOT, "%.2f", v);
    }

    public String fingerprint() {
        return fingerprint;
    }

    public int count() {
        return count;
    }

    public String countBadge() {
        return count > 1 ? "×" + count : "";
    }
}
