package dev.redtile21.wigtable.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What the Harmonics display shows for a Filter table, as EB WaveFilter 0.9.0 reads a frame (docs/contracts.md,
 * "WigTable ↔ EB WaveFilter"): the response at harmonic h is |X_h| · h, so a band-limited saw is flat; harmonics 1 to
 * {@link #HARMONICS}; relative to the loudest (0 dB). Harmonic h plays at h/{@link #CUTOFF_HARMONIC} × the device's
 * Cutoff. The display draws those harmonics on an octave axis, in dB below the loudest, marks harmonics that jump away
 * from their neighbours, and reads out what the frame passes. Pure arithmetic, no Bitwig types.
 *
 * <p>{@code amp} arguments are a frame's harmonic levels |X_h| ({@link Harmonics#analyze}); {@link #curve} turns them
 * into the response. {@code top} is the last harmonic shown: {@link #top(int)} for a frame size.
 */
public final class FilterGuides {

    /** The harmonics EB WaveFilter reads: 1 to 1023 of a 2048-point frame. */
    public static final int HARMONICS = 1023;
    /** The harmonic EB WaveFilter puts at its Cutoff. */
    public static final double CUTOFF_HARMONIC = 20;
    /** EB WaveFilter's Cutoff as it loads (Hz): the pitch labels use it. */
    public static final double DEVICE_CUTOFF_HZ = 1000;
    /** EB WaveFilter floors the response this far below the loudest harmonic. */
    public static final double DEVICE_FLOOR_DB = 110;
    /** The display's floor: the bottom of the view is this many dB below the loudest harmonic. */
    public static final double FLOOR_DB = 72;
    /** Guide rows, in dB. */
    public static final int[] ROWS_DB = {0, -6, -12, -24, -36, -48, -60};
    /** A harmonic that stands this many dB away from both its neighbours (the same way) is marked as a spike. */
    public static final double SPIKE_DB = 12;

    private FilterGuides() {
    }

    /** The last harmonic a frame of {@code frameSize} points gives WaveFilter: n/2 − 1, at most {@link #HARMONICS}. */
    public static int top(int frameSize) {
        return Math.max(1, Math.min(HARMONICS, frameSize / 2 - 1));
    }

    /** The response WaveFilter reads: r[h] = |X_h| · h for h = 1..top (r[0] = 0; 0 past the frame's harmonics). */
    public static double[] curve(double[] amp, int top) {
        double[] r = new double[top + 1];
        for (int h = 1; h <= top && h < amp.length; h++) r[h] = amp[h] * h;
        return r;
    }

    /** The level |X_h| that gives harmonic h the response {@code r}: r / h. */
    public static double levelFor(int h, double r) {
        return r / h;
    }

    /** The pitch harmonic {@code h} plays at with Cutoff at {@code cutoffHz}: h/20 × Cutoff. */
    public static double hz(double h, double cutoffHz) {
        return h / CUTOFF_HARMONIC * cutoffHz;
    }

    /** The pitch harmonic {@code h} plays at with WaveFilter's default Cutoff (1 kHz). */
    public static double hz(double h) {
        return hz(h, DEVICE_CUTOFF_HZ);
    }

    /** The loudest of r[1..top]. */
    public static double loudest(double[] r, int top) {
        double m = 0;
        for (int h = 1; h <= top && h < r.length; h++) m = Math.max(m, r[h]);
        return m;
    }

    /** A harmonic's height, 0..1: its level in dB below {@code ref}, from −{@link #FLOOR_DB} (0) to 0 dB (1). */
    public static double height(double a, double ref) {
        if (!(a > 0) || !(ref > 0)) return 0;
        double db = 20 * Math.log10(a / ref);
        return Math.max(0, Math.min(1, 1 + db / FLOOR_DB));
    }

    /** dB below {@code ref}, floored at −{@link #FLOOR_DB}. */
    public static double db(double a, double ref) {
        if (!(a > 0) || !(ref > 0)) return -FLOOR_DB;
        return Math.max(-FLOOR_DB, 20 * Math.log10(a / ref));
    }

    // ----- the octave axis: harmonic h is centred on log h, its edges halfway (in octaves) to its neighbours, so
    // harmonic 1 is one octave wide and the axis runs from 1/√2 to √(top · (top + 1)) -----

    /** Harmonic h's left edge on the axis: √(h (h − 1)), and 1/√2 for harmonic 1. */
    public static double lowEdge(int h) {
        return h <= 1 ? Math.sqrt(0.5) : Math.sqrt((double) h * (h - 1));
    }

    /** Harmonic h's right edge on the axis: √(h (h + 1)). */
    public static double highEdge(int h) {
        return Math.sqrt((double) h * (h + 1));
    }

    /** Where (0..1 across the view) the point at harmonic number {@code e} sits (e.g. {@link #lowEdge}, or h itself). */
    public static double x(double e, int top) {
        double lo = lowEdge(1);
        return Math.log(e / lo) / Math.log(highEdge(top) / lo);
    }

    /** The harmonic number (1/√2 … √(top (top + 1))) at {@code u} (0..1 across the view): the inverse of {@link #x}. */
    public static double edgeAt(double u, int top) {
        double lo = lowEdge(1);
        return lo * Math.pow(highEdge(top) / lo, Math.max(0, Math.min(1, u)));
    }

    /** The harmonic whose span holds the point {@code e}: the h with √(h (h − 1)) ≤ e < √(h (h + 1)). */
    private static int harmonicHolding(double e, int top) {
        return clamp((int) Math.floor((1 + Math.sqrt(1 + 4 * e * e)) / 2), top);
    }

    /** The harmonic (1..top) at {@code u} (0..1 across the view). */
    public static int harmonicAt(double u, int top) {
        return harmonicHolding(edgeAt(u, top), top);
    }

    /**
     * The harmonics (first, last) whose spans meet the stretch {@code u0}..{@code u1} across the view: one harmonic where
     * they are wide, several where one pixel holds many (the top octaves).
     */
    public static int[] harmonicsIn(double u0, double u1, int top) {
        int lo = harmonicHolding(edgeAt(Math.min(u0, u1), top), top);
        int hi = harmonicHolding(edgeAt(Math.max(u0, u1), top) * (1 - 1e-12), top); // the right end is open
        return new int[] {lo, Math.max(lo, hi)};
    }

    private static int clamp(int h, int top) {
        return Math.max(1, Math.min(top, h));
    }

    /**
     * Harmonics that stand more than {@link #SPIKE_DB} above (or below) both neighbours, in the response {@code r}:
     * what makes a frame ring like a comb rather than filter. The first and last harmonics have one neighbour and are
     * never marked (a cut or a peak at the edge is how a high-pass or a low-pass looks).
     */
    public static boolean[] spikes(double[] r, int top) {
        boolean[] s = new boolean[top + 1];
        double ref = loudest(r, top);
        if (!(ref > 0)) return s;
        for (int h = 2; h < top; h++) {
            double d = db(at(r, h), ref);
            double l = d - db(at(r, h - 1), ref);
            double rr = d - db(at(r, h + 1), ref);
            s[h] = l > SPIKE_DB && rr > SPIKE_DB || l < -SPIKE_DB && rr < -SPIKE_DB;
        }
        return s;
    }

    private static double at(double[] r, int h) {
        return h < r.length ? r[h] : 0;
    }

    /**
     * The readout (shown in the Harmonics card) for a frame of {@code frameSize} points with harmonic levels
     * {@code amp}: what it passes (the harmonics within 6 dB of the loudest, as ranges, with their pitch at WaveFilter's
     * default Cutoff), or a warning (starting "!") for a silent frame. A second line follows when something needs
     * attention: a frame too short to reach harmonic 1023, or spikes.
     */
    public static List<String> readout(double[] amp, int frameSize) {
        List<String> lines = new ArrayList<>();
        int top = top(frameSize);
        double[] r = curve(amp, top);
        double ref = loudest(r, top);
        if (!(ref > 1e-9)) {
            lines.add("! Silent frame: WaveFilter passes the sound unfiltered");
            return lines;
        }
        List<int[]> runs = new ArrayList<>();
        int start = 0;
        for (int h = 1; h <= top + 1; h++) {
            boolean pass = h <= top && db(r[h], ref) >= -6;
            if (pass && start == 0) start = h;
            if (!pass && start != 0) {
                runs.add(new int[] {start, h - 1});
                start = 0;
            }
        }
        int count = 0;
        for (int[] run : runs) count += run[1] - run[0] + 1;
        String pass;
        if (count == top) {
            pass = "Flat (a plain saw): every harmonic within 6 dB of the loudest, so it hardly filters";
        } else if (runs.size() == 1) {
            int[] run = runs.get(0);
            String kind = run[0] == 1 ? "Low-pass" : run[1] == top ? "High-pass" : "Band-pass";
            pass = String.format(Locale.ROOT, "%s: h%s within 6 dB (%s at Cutoff 1 kHz)", kind, range(run),
                    pitches(run));
        } else if (runs.size() <= 3) {
            StringBuilder b = new StringBuilder(runs.size() + " peaks: h");
            for (int i = 0; i < runs.size(); i++) b.append(i == 0 ? "" : ", h").append(range(runs.get(i)));
            pass = b.append(" within 6 dB").toString();
        } else {
            pass = String.format(Locale.ROOT, "Comb-like: %d peaks between h%d and h%d", runs.size(),
                    runs.get(0)[0], runs.get(runs.size() - 1)[1]);
        }
        lines.add(pass);
        int spiky = 0;
        for (boolean s : spikes(r, top)) if (s) spiky++;
        if (top < HARMONICS) {
            lines.add(String.format(Locale.ROOT, "! %d-point frames stop at h%d: WaveFilter cuts above %s (use 2048)",
                    frameSize, top, freq(hz(top))));
        } else if (spiky > 0) {
            lines.add(String.format(Locale.ROOT, "%d harmonic%s marked amber ring%s like a comb: Modify > Smooth "
                    + "Levels evens them out", spiky, spiky == 1 ? "" : "s", spiky == 1 ? "s" : ""));
        }
        return lines;
    }

    private static String range(int[] r) {
        return r[0] == r[1] ? String.valueOf(r[0]) : r[0] + "-" + r[1];
    }

    private static String pitches(int[] r) {
        return r[0] == r[1] ? freq(hz(r[0])) : freq(hz(r[0])) + "-" + freq(hz(r[1]));
    }

    /** A pitch for a label: "50 Hz", "1.8 kHz", "20 kHz". */
    public static String freq(double hz) {
        if (hz < 1000) return String.format(Locale.ROOT, hz < 10 ? "%.1f Hz" : "%.0f Hz", hz);
        return String.format(Locale.ROOT, hz < 10000 ? "%.1f kHz" : "%.0f kHz", hz / 1000);
    }
}
