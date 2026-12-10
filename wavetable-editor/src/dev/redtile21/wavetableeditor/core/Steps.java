package dev.redtile21.wavetableeditor.core;

import java.util.Arrays;
import java.util.Random;

/**
 * A frame as N equal steps, kept so the steps stay editable: each step's level (a sample value, −1..1; an LFO table
 * shows it as 0..1), which steps glide in from the step before, how much of a step a glide takes and its curve, and
 * how many samples of slew soften each jump (for audio, so steps don't click). Immutable: every change makes a new
 * one. {@link #render} is exact, never band-limited.
 *
 * <p>Sample {@code i} of {@code n} belongs to step {@code floor(i·N/n)}, as in the Stairs shape and the LFO generator's
 * blocks when N divides n.
 */
public final class Steps {

    public static final int MIN = 2;
    public static final int MAX = 64;
    public static final int MAX_EDGE = 64;
    /** A frame still shows its steps while it matches their render this closely (a 15-bit save rounds by 1/16384). */
    public static final double MATCH = 2e-4;

    private final double[] levels;
    private final boolean[] glides;
    private final double glide;
    private final double curve;
    private final int edge;

    public Steps(double[] levels, boolean[] glides, double glide, double curve, int edge) {
        if (levels.length < MIN || levels.length > MAX || glides.length != levels.length) {
            throw new IllegalArgumentException("steps: " + levels.length);
        }
        this.levels = levels.clone();
        this.glides = glides.clone();
        this.glide = clamp(glide, 0, 1);
        this.curve = clamp(curve, -1, 1);
        this.edge = (int) clamp(edge, 0, MAX_EDGE);
    }

    /** {@code count} steps at {@code level}, every step gliding when there is glide. */
    public static Steps flat(int count, double level, double glide, double curve, int edge) {
        double[] l = new double[count];
        Arrays.fill(l, level);
        boolean[] g = new boolean[count];
        Arrays.fill(g, true);
        return new Steps(l, g, glide, curve, edge);
    }

    /** Quantizes a frame into {@code count} steps: each step's level is the mean of its samples. */
    public static Steps fromFrame(float[] frame, int count, double glide, double curve, int edge) {
        int n = frame.length;
        double[] l = new double[count];
        for (int s = 0; s < count; s++) {
            int a = start(s, count, n);
            int b = Math.max(a + 1, start(s + 1, count, n));
            double sum = 0;
            for (int i = a; i < b; i++) sum += frame[Math.min(i, n - 1)];
            l[s] = sum / (b - a);
        }
        boolean[] g = new boolean[count];
        Arrays.fill(g, true);
        return new Steps(l, g, glide, curve, edge);
    }

    /** The first sample of step {@code s}: {@code ceil(s·n/count)}. */
    static int start(int s, int count, int n) {
        return (int) (((long) s * n + count - 1) / count);
    }

    public int count() {
        return levels.length;
    }

    public double level(int s) {
        return levels[s];
    }

    public double[] levels() {
        return levels.clone();
    }

    public boolean glides(int s) {
        return glides[s];
    }

    public boolean[] glideFlags() {
        return glides.clone();
    }

    public double glide() {
        return glide;
    }

    public double curve() {
        return curve;
    }

    public int edge() {
        return edge;
    }

    // ----- rendering -----

    /** The frame these steps make, {@code n} samples. */
    public float[] render(int n) {
        int count = levels.length;
        double[] out = new double[n];
        for (int i = 0; i < n; i++) {
            double p = (double) i * count / n;
            int s = Math.min(count - 1, (int) Math.floor(p));
            double u = p - s; // where in the step, 0..1
            double v = levels[s];
            if (glides[s] && glide > 0 && u < glide) {
                double prev = levels[(s + count - 1) % count];
                v = prev + (v - prev) * shape(u / glide, curve);
            }
            out[i] = v;
        }
        if (edge >= 2) out = slew(out, Math.min(edge, n));
        float[] f = new float[n];
        for (int i = 0; i < n; i++) f[i] = (float) out[i];
        return f;
    }

    /** A glide's progress at {@code t} (0..1): straight at curve 0; above 0 it starts slowly, below 0 quickly. */
    static double shape(double t, double curve) {
        double k = 6 * curve;
        return Math.abs(k) < 1e-9 ? t : Math.expm1(k * t) / Math.expm1(k);
    }

    /** A cyclic moving average {@code w} samples wide: a jump becomes a straight ramp of {@code w} samples. */
    static double[] slew(double[] x, int w) {
        int n = x.length;
        double[] out = new double[n];
        int back = w / 2;
        double sum = 0;
        for (int k = 0; k < w; k++) sum += x[Math.floorMod(k - back, n)];
        for (int i = 0; i < n; i++) {
            out[i] = sum / w;
            sum += x[Math.floorMod(i - back + w, n)] - x[Math.floorMod(i - back, n)];
        }
        return out;
    }

    /** Whether {@code frame} is (still) these steps' render: false once it was drawn on or processed. */
    public boolean matches(float[] frame) {
        float[] r = render(frame.length);
        for (int i = 0; i < r.length; i++) if (!(Math.abs(r[i] - frame[i]) <= MATCH)) return false;
        return true;
    }

    // ----- changes (each returns new steps) -----

    public Steps withLevel(int s, double level) {
        double[] l = levels.clone();
        l[s] = level;
        return new Steps(l, glides, glide, curve, edge);
    }

    public Steps withGlideFlag(int s, boolean on) {
        boolean[] g = glides.clone();
        g[s] = on;
        return new Steps(levels, g, glide, curve, edge);
    }

    public Steps withGlide(double g) {
        return new Steps(levels, glides, g, curve, edge);
    }

    public Steps withCurve(double c) {
        return new Steps(levels, glides, glide, c, edge);
    }

    public Steps withEdge(int e) {
        return new Steps(levels, glides, glide, curve, e);
    }

    /** {@code count} steps: each new step takes the level (and glide) of the old step under its middle. */
    public Steps withCount(int count) {
        count = (int) clamp(count, MIN, MAX);
        if (count == levels.length) return this;
        double[] l = new double[count];
        boolean[] g = new boolean[count];
        for (int s = 0; s < count; s++) {
            int from = Math.min(levels.length - 1, (int) Math.floor((s + 0.5) * levels.length / count));
            l[s] = levels[from];
            g[s] = glides[from];
        }
        return new Steps(l, g, glide, curve, edge);
    }

    /** Rotates the steps by {@code by} (positive: to the right, the last step wraps to the start). */
    public Steps shifted(int by) {
        int count = levels.length;
        double[] l = new double[count];
        boolean[] g = new boolean[count];
        for (int s = 0; s < count; s++) {
            l[Math.floorMod(s + by, count)] = levels[s];
            g[Math.floorMod(s + by, count)] = glides[s];
        }
        return new Steps(l, g, glide, curve, edge);
    }

    /** The steps in reverse order; each glide stays on the same pair of neighbouring levels. */
    public Steps reversed() {
        int count = levels.length;
        double[] l = new double[count];
        boolean[] g = new boolean[count];
        for (int s = 0; s < count; s++) {
            l[s] = levels[count - 1 - s];
            g[s] = glides[(count - s) % count]; // into new s from new s−1 was into old count−s from old count−1−s
        }
        return new Steps(l, g, glide, curve, edge);
    }

    /** Upside down: each level becomes its negative (in an LFO table, v becomes 1 − v). */
    public Steps inverted() {
        double[] l = levels.clone();
        for (int s = 0; s < l.length; s++) l[s] = -l[s];
        return new Steps(l, glides, glide, curve, edge);
    }

    /**
     * Random levels from {@code seed}, −1..1; with {@code rows} &gt; 0, on the lines that split −1..1 into that many
     * rows (the grid's Y divisions), as Snap places them.
     */
    public Steps randomized(long seed, int rows) {
        Random r = new Random(seed);
        double[] l = new double[levels.length];
        for (int s = 0; s < l.length; s++) {
            double v = r.nextDouble() * 2 - 1;
            l[s] = rows > 0 ? Grid.snapY(v, rows, 1) : v;
        }
        return new Steps(l, glides, glide, curve, edge);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Steps s && Arrays.equals(levels, s.levels) && Arrays.equals(glides, s.glides)
                && glide == s.glide && curve == s.curve && edge == s.edge;
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(levels) * 31 + Arrays.hashCode(glides);
    }

    private static double clamp(double v, double lo, double hi) {
        return Double.isFinite(v) ? Math.max(lo, Math.min(hi, v)) : lo;
    }
}
