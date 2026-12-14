package dev.redtile21.wigtable.core;

import java.util.Locale;

/**
 * What the frame view says about a Shaper frame, a transfer curve with input −1..+1 across it ({@link ShaperShape}):
 * the output for silence (input 0), the gain for quiet sounds there, and whether the curve is symmetric. Pure
 * arithmetic, no Bitwig types.
 */
public final class ShaperGuides {

    private ShaperGuides() {
    }

    /** The output for input 0: the curve halfway along (between the two middle samples of an even-sized frame). */
    public static double atZero(float[] f) {
        int n = f.length;
        if (n == 0) return 0;
        return n % 2 == 1 ? f[n / 2] : (f[n / 2 - 1] + f[n / 2]) / 2.0;
    }

    /** The curve's slope around input 0 (1 = the clean line), over ±1/32 of the input range. */
    public static double gainAtZero(float[] f) {
        int n = f.length;
        if (n < 4) return 0;
        int k = Math.max(1, n / 64);
        double c = (n - 1) / 2.0;
        int lo = Math.max(0, (int) Math.floor(c - k));
        int hi = Math.min(n - 1, (int) Math.ceil(c + k));
        if (hi == lo) return 0;
        return (f[hi] - f[lo]) / (ShaperShape.input(hi, n) - ShaperShape.input(lo, n));
    }

    /** The largest difference between the curve and its point reflection, f(x) vs −f(−x): 0 for an odd curve. */
    public static double asymmetry(float[] f) {
        int n = f.length;
        double m = 0;
        for (int i = 0; i < n; i++) m = Math.max(m, Math.abs(f[i] + f[n - 1 - i]));
        return m / 2;
    }

    /** One line for the view: starts with "!" when input 0 doesn't give 0 (the curve adds an offset). */
    public static String readout(float[] f) {
        double z = atZero(f);
        String sym = asymmetry(f) < 0.005 ? "symmetric: odd harmonics" : "asymmetric: adds even harmonics";
        String gain = String.format(Locale.ROOT, "gain at 0 ×%.2f", gainAtZero(f));
        if (Math.abs(z) > 0.01) {
            return String.format(Locale.ROOT, "! in 0 → out %+.2f: adds an offset (DC)   ·   ", z) + gain + "   ·   " + sym;
        }
        return "in 0 → out 0   ·   " + gain + "   ·   " + sym;
    }
}
