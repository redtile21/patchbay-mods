package dev.redtile21.wigtable.core;

import java.util.Arrays;
import java.util.Set;

/**
 * A frame as breakpoints, after Bitwig's curve editors: points from x = 0 to x = 1 (the ends stay at the edges), and
 * after each point but the last a segment that is either curved (its bend, −1..1: positive bulges up, negative down,
 * 0 straight) or held (flat at the point's level, then a jump). With {@link #loop}, the last point stays level with
 * the first so the cycle has no jump where it wraps. Immutable: every change makes a new one. {@link #render} is exact.
 *
 * <p>Levels are samples (−1..1; an LFO table shows them as 0..1). A segment's shape is {@link Drawn#shape} with
 * curve = −bend·sign(rise), so a positive bend bulges up whichever way the segment goes. Segments from a Bitwig curve
 * file ({@link BwCurve}) keep Bitwig's own bend ({@link Drawn#bitwigShape}), with the same sign rule, so they render
 * exactly as Bitwig draws them and still edit like the others.
 */
public final class Curve implements Drawn {

    public static final int MIN = 2;
    /** Enough for Bitwig's own curve files (one in use has 3,010 points). */
    public static final int MAX = 4096;

    private final double[] xs;
    private final double[] ys;
    private final double[] bends;
    private final boolean[] holds;
    /** Segments bent as Bitwig bends them ({@link Drawn#bitwigShape}); the others use {@link Drawn#shape}. */
    private final boolean[] bitwig;
    private final boolean loop;
    /** The Bitwig curve file it came from, or null. Edits keep it. */
    private final CurveInfo info;

    public Curve(double[] xs, double[] ys, double[] bends, boolean[] holds, boolean loop) {
        this(xs, ys, bends, holds, new boolean[holds.length], loop, null);
    }

    public Curve(double[] xs, double[] ys, double[] bends, boolean[] holds, boolean[] bitwig, boolean loop,
            CurveInfo info) {
        int n = xs.length;
        if (n < MIN || n > MAX || ys.length != n || bends.length != n - 1 || holds.length != n - 1
                || bitwig.length != n - 1) {
            throw new IllegalArgumentException("curve: " + n + " points");
        }
        this.xs = new double[n];
        this.ys = new double[n];
        for (int i = 0; i < n; i++) {
            double x = i == 0 ? 0 : i == n - 1 ? 1 : clamp(xs[i], 0, 1);
            this.xs[i] = i == 0 ? 0 : Math.max(this.xs[i - 1], x); // never before the point to its left
            this.ys[i] = clamp(ys[i], -1, 1);
        }
        this.xs[n - 1] = 1;
        if (loop) this.ys[n - 1] = this.ys[0];
        this.bends = new double[n - 1];
        for (int j = 0; j < n - 1; j++) this.bends[j] = clamp(bends[j], -1, 1);
        this.holds = holds.clone();
        this.bitwig = bitwig.clone();
        this.info = info;
        this.loop = loop;
    }

    /** Straight segments through {@code ys} at equal spacing. */
    public static Curve through(boolean loop, double... ys) {
        int n = ys.length;
        double[] xs = new double[n];
        for (int i = 0; i < n; i++) xs[i] = (double) i / (n - 1);
        return new Curve(xs, ys, new double[n - 1], new boolean[n - 1], loop);
    }

    /** {@code segments} straight segments through the frame, at equal spacing (a frame is one cycle, so it loops). */
    public static Curve fromFrame(float[] frame, int segments) {
        int n = frame.length;
        int k = Math.max(1, Math.min(MAX - 1, segments));
        double[] ys = new double[k + 1];
        for (int i = 0; i <= k; i++) ys[i] = frame[(int) (Math.round((double) i * n / k) % n)];
        return through(true, ys);
    }

    /**
     * The same shape as {@code st}: a held segment for each step and, where a step glides in, a bent segment before
     * it (bend = −curve·sign(rise), so it matches the glide exactly). Edge smoothing has no curve form and is dropped.
     */
    public static Curve fromSteps(Steps st) {
        int n = st.count();
        java.util.List<double[]> pts = new java.util.ArrayList<>(); // x, y, bend, hold
        for (int s = 0; s < n; s++) {
            double x = (double) s / n;
            double prev = st.level((s + n - 1) % n);
            double level = st.level(s);
            if (st.glides(s) && st.glide() > 0 && prev != level) {
                pts.add(new double[] {x, prev, -st.curve() * Math.signum(level - prev), 0});
                pts.add(new double[] {x + st.glide() / n, level, 0, 1});
            } else {
                pts.add(new double[] {x, level, 0, 1});
            }
        }
        int k = pts.size() + 1;
        double[] xs = new double[k];
        double[] ys = new double[k];
        double[] bends = new double[k - 1];
        boolean[] holds = new boolean[k - 1];
        for (int i = 0; i < k - 1; i++) {
            double[] p = pts.get(i);
            xs[i] = p[0];
            ys[i] = p[1];
            bends[i] = p[2];
            holds[i] = p[3] != 0;
        }
        xs[k - 1] = 1;
        ys[k - 1] = ys[0];
        return new Curve(xs, ys, bends, holds, true);
    }

    /** How far {@link #fit} lets the curve stray from the frame, in sample units (1 is half the height). */
    public static final double FIT_TOLERANCE = 0.004;

    /**
     * A curve with the frame's shape: points along it (Douglas–Peucker, as few as keep it within {@code tolerance},
     * loosened until it fits in {@code maxPoints}), a held segment wherever the frame jumps between two samples, and
     * each other segment bent where a bend follows the frame more closely. It loops (a frame is one cycle).
     */
    public static Curve fit(float[] frame, double tolerance, int maxPoints) {
        int n = frame.length;
        double[] v = new double[n + 1];
        for (int i = 0; i < n; i++) v[i] = frame[i];
        v[n] = frame[0];
        // Jumps: a step between neighbouring samples far bigger than the steps beside it.
        boolean[] jump = new boolean[n + 1]; // jump[i]: between sample i−1 and i
        for (int i = 1; i <= n; i++) {
            double d = Math.abs(v[i] - v[i - 1]);
            double before = i >= 2 ? Math.abs(v[i - 1] - v[i - 2]) : Math.abs(v[0] - v[n - 1]);
            double after = i < n ? Math.abs(v[i + 1] - v[i]) : Math.abs(v[1] - v[0]);
            jump[i] = d > 0.05 && d > 4 * Math.max(before, after);
        }
        int cap = Math.max(MIN, Math.min(MAX, maxPoints));
        double tol = Math.max(1e-6, tolerance);
        java.util.TreeSet<Integer> keep;
        while (true) {
            keep = new java.util.TreeSet<>();
            int start = 0;
            for (int i = 1; i <= n; i++) {
                if (jump[i]) {
                    simplify(v, n, start, i - 1, tol, keep);
                    start = i;
                }
            }
            simplify(v, n, start, n, tol, keep);
            if (keep.size() <= cap || tol > 2) break;
            tol *= 1.5;
        }
        int k = keep.size();
        double[] xs = new double[k];
        double[] ys = new double[k];
        boolean[] holds = new boolean[k - 1];
        int[] idx = new int[k];
        int c = 0;
        for (int i : keep) {
            idx[c] = i;
            xs[c] = (double) i / n;
            ys[c] = v[i];
            c++;
        }
        for (int j = 0; j < k - 1; j++) holds[j] = idx[j + 1] == idx[j] + 1 && jump[idx[j + 1]];
        double[] bends = new double[k - 1];
        for (int j = 0; j < k - 1; j++) if (!holds[j]) bends[j] = bestBend(v, idx[j], idx[j + 1], tol);
        return new Curve(xs, ys, bends, holds, true);
    }

    /** Adds the points Douglas–Peucker keeps for samples a..b (both kept) to {@code keep}. */
    private static void simplify(double[] v, int n, int a, int b, double tol, java.util.Set<Integer> keep) {
        keep.add(a);
        keep.add(b);
        java.util.ArrayDeque<int[]> todo = new java.util.ArrayDeque<>();
        todo.push(new int[] {a, b});
        while (!todo.isEmpty()) {
            int[] r = todo.pop();
            int lo = r[0];
            int hi = r[1];
            if (hi - lo < 2) continue;
            double worst = -1;
            int at = -1;
            for (int i = lo + 1; i < hi; i++) {
                double line = v[lo] + (v[hi] - v[lo]) * (i - lo) / (double) (hi - lo);
                double d = Math.abs(v[i] - line);
                if (d > worst) {
                    worst = d;
                    at = i;
                }
            }
            if (worst > tol) {
                keep.add(at);
                todo.push(new int[] {lo, at});
                todo.push(new int[] {at, hi});
            }
        }
    }

    /**
     * The bend (−1..1) that follows samples a..b most closely (squared error), if it stays within {@code tol} of
     * every sample; 0 when straight is as good.
     */
    private static double bestBend(double[] v, int a, int b, double tol) {
        if (b - a < 3 || v[a] == v[b]) return 0;
        java.util.function.DoubleUnaryOperator err = bend -> {
            double rise = v[b] - v[a];
            double e = 0;
            for (int i = a + 1; i < b; i++) {
                double t = (i - a) / (double) (b - a);
                double y = v[a] + rise * Drawn.shape(t, -bend * Math.signum(rise));
                e += (y - v[i]) * (y - v[i]);
            }
            return e;
        };
        double lo = -1;
        double hi = 1;
        double g = (Math.sqrt(5) - 1) / 2;
        for (int it = 0; it < 40; it++) { // golden section
            double m1 = hi - g * (hi - lo);
            double m2 = lo + g * (hi - lo);
            if (err.applyAsDouble(m1) < err.applyAsDouble(m2)) hi = m2;
            else lo = m1;
        }
        double best = (lo + hi) / 2;
        if (!(err.applyAsDouble(best) < err.applyAsDouble(0) * 0.98)) return 0;
        double rise = v[b] - v[a];
        for (int i = a + 1; i < b; i++) {
            double t = (i - a) / (double) (b - a);
            if (Math.abs(v[a] + rise * Drawn.shape(t, -best * Math.signum(rise)) - v[i]) > tol) return 0;
        }
        return best;
    }

    /**
     * This curve with {@code preset} painted between x0 and x1, {@code cycles} times across, its −1 at {@code yFrom}
     * and +1 at {@code yTo} (a downward drag flips it, and its bends with it). The points inside are replaced; the
     * curve outside keeps its shape up to the edges, where it jumps to the preset and back. Null when the result
     * would have more than {@link #MAX} points.
     */
    public Curve painted(Curve preset, double x0, double x1, int cycles, double yFrom, double yTo) {
        double lo = Math.max(0, Math.min(x0, x1));
        double hi = Math.min(1, Math.max(x0, x1));
        if (hi <= lo) return this;
        int reps = Math.max(1, cycles);
        java.util.List<double[]> pts = new java.util.ArrayList<>(); // x, y, then its segment: bend, hold, Bitwig's bend
        int n = xs.length;
        for (int i = 0; i < n && xs[i] < lo; i++) {
            pts.add(new double[] {xs[i], ys[i], i < n - 1 ? bends[i] : 0, i < n - 1 && holds[i] ? 1 : 0,
                    i < n - 1 && bitwig[i] ? 1 : 0});
        }
        if (lo > 0) pts.add(new double[] {lo, valueAt(Math.nextDown(lo)), 0, 0, 0}); // then a jump to the preset
        double scale = (yTo - yFrom) / 2;
        double flip = Math.signum(scale) == 0 ? 1 : Math.signum(scale);
        int pn = preset.count();
        for (int c = 0; c < reps; c++) {
            for (int k = 0; k < pn; k++) {
                double x = lo + (c + preset.x(k)) / reps * (hi - lo);
                double y = yFrom + (preset.y(k) + 1) * scale;
                boolean last = k == pn - 1;
                pts.add(new double[] {x, y, last ? 0 : preset.bend(k) * flip, !last && preset.hold(k) ? 1 : 0,
                        !last && preset.bitwig(k) ? 1 : 0});
            }
        }
        if (hi < 1) {
            int j = segmentAt(hi);
            pts.add(new double[] {hi, valueAt(hi), holds[j] ? 0 : bends[j], holds[j] ? 1 : 0, bitwig[j] ? 1 : 0});
            for (int i = 0; i < n; i++) {
                if (xs[i] <= hi) continue;
                pts.add(new double[] {xs[i], ys[i], i < n - 1 ? bends[i] : 0, i < n - 1 && holds[i] ? 1 : 0,
                    i < n - 1 && bitwig[i] ? 1 : 0});
            }
        }
        int k = pts.size();
        if (k > MAX) return null;
        double[] px = new double[k];
        double[] py = new double[k];
        double[] b = new double[k - 1];
        boolean[] h = new boolean[k - 1];
        boolean[] w = new boolean[k - 1];
        for (int i = 0; i < k; i++) {
            double[] p = pts.get(i);
            px[i] = p[0];
            py[i] = p[1];
            if (i < k - 1) {
                b[i] = p[2];
                h[i] = p[3] != 0;
                w[i] = p[4] != 0;
            }
        }
        boolean keepsLoop = loop && Math.abs(py[0] - py[k - 1]) < 1e-9;
        return new Curve(px, py, b, h, w, keepsLoop || loop && lo > 0 && hi < 1, info);
    }

    /** Ready-made curves. */
    public enum Preset {
        RAMP_UP("Ramp Up"), RAMP_DOWN("Ramp Down"), EXPONENTIAL("Exponential"), S_CURVE("S-Curve"),
        TRIANGLE("Triangle"), SINE("Sine-ish"), SQUARE("Square"), PULSE("Pulse (25 %)");

        public final String label;

        Preset(String label) {
            this.label = label;
        }

        public Curve curve() {
            return switch (this) {
                case RAMP_UP -> through(false, -1, 1);
                case RAMP_DOWN -> through(false, 1, -1);
                case EXPONENTIAL -> through(false, -1, 1).withBend(0, -0.6);
                case S_CURVE -> through(false, -1, 0, 1).withBend(0, -0.6).withBend(1, 0.6);
                case TRIANGLE -> through(true, -1, 1, -1);
                case SINE -> through(true, 0, 1, 0, -1, 0).withBend(0, 0.45).withBend(1, 0.45).withBend(2, -0.45)
                        .withBend(3, -0.45);
                case SQUARE -> through(true, 1, -1, 1).withHold(0, true).withHold(1, true);
                case PULSE -> new Curve(new double[] {0, 0.25, 1}, new double[] {1, -1, 1}, new double[2],
                        new boolean[] {true, true}, true);
            };
        }
    }

    public int count() {
        return xs.length;
    }

    public double x(int i) {
        return xs[i];
    }

    public double y(int i) {
        return ys[i];
    }

    public double bend(int segment) {
        return bends[segment];
    }

    public boolean hold(int segment) {
        return holds[segment];
    }

    /** Whether the segment bends as Bitwig's curves do (it came from a {@code .bwcurve}). */
    public boolean bitwig(int segment) {
        return bitwig[segment];
    }

    public boolean loop() {
        return loop;
    }

    /** What the {@code .bwcurve} this came from says about itself, or null. */
    public CurveInfo info() {
        return info;
    }

    // ----- rendering -----

    @Override
    public float[] render(int n) {
        float[] f = new float[n];
        int j = 0;
        for (int i = 0; i < n; i++) {
            double x = (double) i / n;
            while (j < xs.length - 2 && x >= xs[j + 1]) j++;
            f[i] = (float) at(j, x);
        }
        return f;
    }

    /** The level at {@code x} on segment {@code j}. */
    private double at(int j, double x) {
        double w = xs[j + 1] - xs[j];
        if (holds[j] || w <= 0) return ys[j];
        double t = Math.max(0, Math.min(1, (x - xs[j]) / w));
        double rise = ys[j + 1] - ys[j];
        double up = bends[j] * Math.signum(rise);
        return ys[j] + rise * (bitwig[j] ? Drawn.bitwigShape(t, up) : Drawn.shape(t, -up));
    }

    /** The level at {@code x} (0..1), as {@link #render} draws it. */
    public double valueAt(double x) {
        return at(segmentAt(x), x);
    }

    /** The level in the middle of segment {@code j}, where its bend handle sits. */
    public double middle(int j) {
        return at(j, (xs[j] + xs[j + 1]) / 2);
    }

    /** The segment that {@code x} falls in. */
    public int segmentAt(double x) {
        int j = 0;
        while (j < xs.length - 2 && x >= xs[j + 1]) j++;
        return j;
    }

    // ----- changes (each returns a new curve) -----

    /** Moves the points in {@code which} by dx, dy together; they stop at the points that aren't moving. */
    public Curve moved(Set<Integer> which, double dx, double dy) {
        int n = xs.length;
        double lo = -1;
        double hi = 1;
        for (int i : which) {
            if (i <= 0 || i >= n - 1) continue; // the ends stay at the edges
            if (!movesInX(which, i - 1)) lo = Math.max(lo, xs[i - 1] - xs[i]);
            if (!movesInX(which, i + 1)) hi = Math.min(hi, xs[i + 1] - xs[i]);
        }
        double mx = Math.max(lo, Math.min(hi, dx));
        double[] x = xs.clone();
        double[] y = ys.clone();
        for (int i : which) {
            if (i < 0 || i >= n) continue;
            if (i > 0 && i < n - 1) x[i] += mx;
            y[i] = clamp(ys[i] + dy, -1, 1);
        }
        if (loop) { // the ends move together
            if (which.contains(0)) y[n - 1] = y[0];
            else if (which.contains(n - 1)) y[0] = y[n - 1];
        }
        return new Curve(x, y, bends, holds, bitwig, loop, info);
    }

    private boolean movesInX(Set<Integer> which, int i) {
        return i > 0 && i < xs.length - 1 && which.contains(i);
    }

    /** Point {@code i} at (x, y): x stays between its neighbours (the ends stay at the edges). */
    public Curve withPoint(int i, double x, double y) {
        int n = xs.length;
        double[] px = xs.clone();
        double[] py = ys.clone();
        if (i > 0 && i < n - 1) px[i] = clamp(x, xs[i - 1], xs[i + 1]);
        py[i] = y;
        if (loop && i == 0) py[n - 1] = y;
        if (loop && i == n - 1) py[0] = y;
        return new Curve(px, py, bends, holds, bitwig, loop, info);
    }

    /** Where a point added at {@code x} would go: an index from 1 to count − 1. */
    public int insertIndex(double x) {
        return Math.max(1, Math.min(xs.length - 1, segmentAt(x) + 1));
    }

    /** A new point at (x, y), splitting the segment it falls in (both halves keep its bend and hold). */
    public Curve inserted(double x, double y) {
        int n = xs.length;
        if (n >= MAX) return this;
        int at = insertIndex(x);
        double[] px = new double[n + 1];
        double[] py = new double[n + 1];
        double[] b = new double[n];
        boolean[] h = new boolean[n];
        boolean[] w = new boolean[n];
        for (int i = 0, k = 0; i <= n; i++) {
            if (i == at) {
                px[i] = clamp(x, xs[at - 1], xs[at]);
                py[i] = y;
            } else {
                px[i] = xs[k];
                py[i] = ys[k];
                k++;
            }
        }
        for (int j = 0, k = 0; j < n; j++) { // segment at−1 is split into at−1 and at
            b[j] = bends[k];
            h[j] = holds[k];
            w[j] = bitwig[k];
            if (j != at - 1) k++;
        }
        return new Curve(px, py, b, h, w, loop, info);
    }

    /** Without the points in {@code which} (never the ends); the segment left over keeps the left one's bend. */
    public Curve removed(Set<Integer> which) {
        int n = xs.length;
        int keep = 0;
        for (int i = 0; i < n; i++) if (i == 0 || i == n - 1 || !which.contains(i)) keep++;
        if (keep == n) return this;
        double[] px = new double[keep];
        double[] py = new double[keep];
        double[] b = new double[keep - 1];
        boolean[] h = new boolean[keep - 1];
        boolean[] w = new boolean[keep - 1];
        int k = 0;
        for (int i = 0; i < n; i++) {
            if (i != 0 && i != n - 1 && which.contains(i)) continue;
            px[k] = xs[i];
            py[k] = ys[i];
            if (k < keep - 1) {
                b[k] = bends[i];
                h[k] = holds[i];
                w[k] = bitwig[i];
            }
            k++;
        }
        return new Curve(px, py, b, h, w, loop, info);
    }

    public Curve withBend(int segment, double bend) {
        double[] b = bends.clone();
        b[segment] = bend;
        return new Curve(xs, ys, b, holds, bitwig, loop, info);
    }

    public Curve withHold(int segment, boolean hold) {
        boolean[] h = holds.clone();
        h[segment] = hold;
        return new Curve(xs, ys, bends, h, bitwig, loop, info);
    }

    /** Loop on puts the last point level with the first. */
    public Curve withLoop(boolean on) {
        return new Curve(xs, ys, bends, holds, bitwig, on, info);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Curve c && Arrays.equals(xs, c.xs) && Arrays.equals(ys, c.ys)
                && Arrays.equals(bends, c.bends) && Arrays.equals(holds, c.holds)
                && Arrays.equals(bitwig, c.bitwig) && loop == c.loop && java.util.Objects.equals(info, c.info);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(xs) * 31 + Arrays.hashCode(ys);
    }

    private static double clamp(double v, double lo, double hi) {
        return Double.isFinite(v) ? Math.max(lo, Math.min(hi, v)) : lo;
    }
}
