package dev.redtile21.wigtable.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What the Harmonics display shows for a Filter table: EB WaveFilter's 64 bands on an octave axis, each band's height
 * in dB below the loudest band (as WaveFilter normalises a frame), what is above band 64 (not played), bands that
 * jump away from their neighbours, and a readout of what the frame passes. Pure arithmetic, no Bitwig types.
 */
public final class FilterGuides {

    /** The display's floor: the bottom of the view is this many dB below the loudest band. */
    public static final double FLOOR_DB = 60;
    /** Guide rows, in dB. */
    public static final int[] ROWS_DB = {0, -6, -12, -24, -36, -48};
    /** EB WaveFilter's Frequency as it loads: band 1's pitch, used for the Hz labels. */
    public static final double DEVICE_HZ = 110;
    /** A band that stands this many dB away from both its neighbours (the same way) is marked as a spike. */
    public static final double SPIKE_DB = 12;

    private FilterGuides() {
    }

    /** The loudest of harmonics 1..bands ({@code amp} from {@link Harmonics#analyze}). */
    public static double loudest(double[] amp, int bands) {
        double m = 0;
        for (int h = 1; h <= bands && h < amp.length; h++) m = Math.max(m, amp[h]);
        return m;
    }

    /** The loudest harmonic above band {@code bands}: what WaveFilter doesn't play. */
    public static double beyond(double[] amp, int bands) {
        double m = 0;
        for (int h = bands + 1; h < amp.length; h++) m = Math.max(m, amp[h]);
        return m;
    }

    /** A band's height, 0..1: its level in dB below {@code ref}, from −{@link #FLOOR_DB} (0) to 0 dB (1). */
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

    // ----- the octave axis: band h spans h − ½ … h + ½, on a log scale from ½ to bands + ½ -----

    /** Where (0..1 across the view) the edge at harmonic {@code e} (e.g. h − 0.5) sits. */
    public static double x(double e, int bands) {
        return Math.log(e / 0.5) / Math.log((bands + 0.5) / 0.5);
    }

    /** The band (1..bands) at {@code u} (0..1 across the view). */
    public static int bandAt(double u, int bands) {
        double e = 0.5 * Math.pow((bands + 0.5) / 0.5, Math.max(0, Math.min(1, u)));
        return (int) Math.max(1, Math.min(bands, Math.floor(e + 0.5)));
    }

    /**
     * Bands that stand more than {@link #SPIKE_DB} above (or below) both neighbours: what makes a frame sound like a
     * ringing comb rather than a filter. Band 1 and the last band have one neighbour and are never marked (a cut or
     * a peak at the edge is how a high-pass or a low-pass looks).
     */
    public static boolean[] spikes(double[] amp, int bands) {
        boolean[] s = new boolean[bands + 1];
        double ref = loudest(amp, bands);
        if (!(ref > 0)) return s;
        for (int h = 2; h < bands; h++) {
            double d = db(at(amp, h), ref);
            double l = d - db(at(amp, h - 1), ref);
            double r = d - db(at(amp, h + 1), ref);
            s[h] = l > SPIKE_DB && r > SPIKE_DB || l < -SPIKE_DB && r < -SPIKE_DB;
        }
        return s;
    }

    private static double at(double[] amp, int h) {
        return h < amp.length ? amp[h] : 0;
    }

    /**
     * The readout (shown in the Harmonics card): what the frame passes (the bands within 6 dB of the loudest, as ranges, with their
     * pitch at {@link #DEVICE_HZ}), or a warning (starting "!") for a silent frame. A second line follows when
     * something needs attention: spikes, or level above band {@code bands}.
     */
    public static List<String> readout(double[] amp, int bands) {
        List<String> lines = new ArrayList<>();
        double ref = loudest(amp, bands);
        double over = beyond(amp, bands);
        if (!(ref > 1e-9)) {
            lines.add(over > 1e-9 ? "! Every band is silent: only level above band " + bands + ", which isn't played"
                    : "! Silent frame: WaveFilter passes every band equally");
            return lines;
        }
        List<int[]> runs = new ArrayList<>();
        int start = 0;
        for (int h = 1; h <= bands + 1; h++) {
            boolean pass = h <= bands && db(at(amp, h), ref) >= -6;
            if (pass && start == 0) start = h;
            if (!pass && start != 0) {
                runs.add(new int[] {start, h - 1});
                start = 0;
            }
        }
        int count = 0;
        for (int[] r : runs) count += r[1] - r[0] + 1;
        String pass;
        if (count == bands) {
            pass = "Flat: every band within 6 dB of the loudest, so it hardly filters";
        } else if (runs.size() == 1) {
            int[] r = runs.get(0);
            String kind = r[0] == 1 ? "Low-pass" : r[1] == bands ? "High-pass" : "Band-pass";
            pass = String.format(Locale.ROOT, "%s: bands %s within 6 dB of the loudest (%s at Frequency %.0f Hz)",
                    kind, range(r), hz(r), DEVICE_HZ);
        } else if (runs.size() <= 3) {
            StringBuilder b = new StringBuilder(runs.size() + " peaks: bands ");
            for (int i = 0; i < runs.size(); i++) b.append(i == 0 ? "" : ", ").append(range(runs.get(i)));
            pass = b.append(" within 6 dB of the loudest").toString();
        } else {
            pass = String.format(Locale.ROOT, "Comb-like: %d peaks between bands %d and %d", runs.size(),
                    runs.get(0)[0], runs.get(runs.size() - 1)[1]);
        }
        lines.add(pass);
        int spiky = 0;
        for (boolean s : spikes(amp, bands)) if (s) spiky++;
        if (db(over, ref) > -24) {
            lines.add(String.format(Locale.ROOT, "! Level above band %d (orange column, %.0f dB) isn't played by "
                    + "WaveFilter", bands, db(over, ref)));
        } else if (spiky > 0) {
            lines.add(String.format(Locale.ROOT, "%d band%s marked amber ring%s like a comb: Modify > Smooth Levels "
                    + "evens them out", spiky, spiky == 1 ? "" : "s", spiky == 1 ? "s" : ""));
        }
        return lines;
    }

    private static String range(int[] r) {
        return r[0] == r[1] ? String.valueOf(r[0]) : r[0] + "-" + r[1];
    }

    private static String hz(int[] r) {
        return r[0] == r[1] ? freq(r[0] * DEVICE_HZ) : freq(r[0] * DEVICE_HZ) + "-" + freq(r[1] * DEVICE_HZ);
    }

    /** A pitch for a label: "110 Hz", "1.8 kHz". */
    public static String freq(double hz) {
        if (hz < 1000) return String.format(Locale.ROOT, "%.0f Hz", hz);
        return String.format(Locale.ROOT, hz < 10000 ? "%.1f kHz" : "%.0f kHz", hz / 1000);
    }
}
