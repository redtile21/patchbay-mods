package dev.redtile21.wavetableeditor.core;

import java.util.Arrays;

import static dev.redtile21.wavetableeditor.core.Modifier.frac;
import static dev.redtile21.wavetableeditor.core.Modifier.p;
import static dev.redtile21.wavetableeditor.core.Modifier.random;
import static dev.redtile21.wavetableeditor.core.Modifier.whole;

/**
 * Frame shapes: each replaces the frame (its last amount, Mix, blends from the frame to the shape instead). Pure
 * arithmetic, no Bitwig types; tools/py/crosscheck.py models each one.
 *
 * <p>Every shape is defined exactly as e(t), t = 0..1 across the cycle, in −1..1 ({@link #exact}). For audio it is
 * <b>band-limited</b> ({@link #render} with {@code exact = false}): its own Fourier series up to harmonic n/2 − 1, no
 * DC, peak 0.98, so a pulse or a staircase doesn't alias however high it plays. Sine, the saws, square and triangle are
 * their series as {@link FrameOps#shape}; the additive shapes are their sums; noise is one value per sample (already
 * band-limited); every other shape's harmonics are worked out exactly from its jumps or its integral (sampling a
 * jump, even finely, folds harmonics back coherently and tilts the spectrum by about (h/m)²).
 */
public enum Waveform implements Transform {

    // ----- Waves -----
    SINE(Category.WAVES, "Sine"),
    TRIANGLE(Category.WAVES, "Triangle"),
    /** Rises through the cycle: 0 at the start, 1 just before the middle, jumps to −1, back up to 0. */
    SAW_UP(Category.WAVES, "Saw Up"),
    SAW_DOWN(Category.WAVES, "Saw Down"),
    SQUARE(Category.WAVES, "Square"),
    /** +1 for the first w of the cycle, −1 after. */
    PULSE(Category.WAVES, "Pulse", p("Width", 0.01, 0.99, 0.25, Modifier::percent)),
    /** The triangle scaled by 1/s and clipped: s = 1 is the triangle, towards 0 a square. */
    TRAPEZOID(Category.WAVES, "Trapezoid", p("Slope", 0, 1, 0.5, Modifier::percent)),
    /** The sine's first half, then silence. */
    HALF_SINE(Category.WAVES, "Half Sine"),

    // ----- More -----
    /** One arch: 2·sin(πt) − 1 (a full-wave rectified sine at the frame's pitch). */
    HUMP(Category.MORE, "Hump"),
    /** A ramp from −1 to 1, curved: u = (e^(kt) − 1)/(e^k − 1), k = 8c (c > 0 starts slowly, c < 0 fast). */
    RAMP(Category.MORE, "Ramp", p("Curve", -1, 1, 0.5, Modifier::signed)),
    /** 1 − 2(2t − 1)²: −1 at the ends, 1 in the middle. */
    PARABOLA(Category.MORE, "Parabola"),
    /** N equal steps from −1 up to 1. */
    STAIRS(Category.MORE, "Stairs", whole("Steps", 2, 32, 4)),
    /** N steps at seeded random levels (sample and hold). */
    RANDOM_STEPS(Category.MORE, "Random Steps", whole("Steps", 2, 64, 8), whole("Seed", 1, 99, 1)),
    /** A seeded random value per sample. */
    NOISE(Category.MORE, "Noise", whole("Seed", 1, 99, 1)),
    /** The first N odd harmonics at 1/h (a square, made from N harmonics). */
    ODD(Category.MORE, "Odd Harmonics", whole("Harmonics", 1, 64, 4)),
    /** The first N harmonics at 1/h²: rounder than a saw. */
    SOFT(Category.MORE, "Soft", whole("Harmonics", 1, 64, 16)),
    /** Harmonics 1, 2 and 3 at 1, 0.75 and 0.5 (drawbars 8′, 4′ and 2⅔′). */
    ORGAN(Category.MORE, "Organ");

    public enum Category {
        WAVES("Waves"), MORE("More");

        public final String label;

        Category(String label) {
            this.label = label;
        }
    }

    public final Category category;
    public final String label;
    private final Param[] params;

    Waveform(Category category, String label, Param... shapeParams) {
        this.category = category;
        this.label = label;
        this.params = Arrays.copyOf(shapeParams, shapeParams.length + 1);
        this.params[shapeParams.length] = p("Mix", 0, 1, 1, Modifier::percent);
    }

    @Override
    public String label() {
        return label;
    }

    @Override
    public Param[] params() {
        return params.clone();
    }

    @Override
    public boolean showsAtOnce() {
        return true;
    }

    /** The band-limited shape at {@code a}'s amounts, blended from {@code x} by Mix (the last amount). */
    @Override
    public float[] apply(float[] x, double... a) {
        return apply(x, false, a);
    }

    /** As {@link #apply(float[], double...)}, the exact shape when {@code exact} (LFO tables). */
    @Override
    public float[] apply(float[] x, boolean exact, double... a) {
        double[] p = resolve(a);
        double mix = p[p.length - 1];
        float[] s = render(x.length, exact, p);
        if (mix >= 1) return s;
        float[] y = new float[x.length];
        for (int i = 0; i < y.length; i++) y[i] = (float) (x[i] + (s[i] - x[i]) * mix);
        return y;
    }

    /** One frame of the shape: exact samples of e(t), or band-limited (no DC, peak 0.98). Mix is ignored. */
    public float[] render(int n, boolean exact, double... a) {
        double[] p = resolve(a);
        synchronized (Waveform.class) { // shapes repeat across a table: keep the last one
            if (cached == this && cachedN == n && cachedExact == exact && Arrays.equals(cachedAmounts, shapeAmounts(p))) {
                return cachedFrame.clone();
            }
        }
        float[] f = exact ? sampled(n, p) : bandLimited(n, p);
        synchronized (Waveform.class) {
            cached = this;
            cachedN = n;
            cachedExact = exact;
            cachedAmounts = shapeAmounts(p);
            cachedFrame = f.clone();
        }
        return f;
    }

    private static Waveform cached;
    private static int cachedN;
    private static boolean cachedExact;
    private static double[] cachedAmounts;
    private static float[] cachedFrame;

    private static double[] shapeAmounts(double[] p) {
        return Arrays.copyOf(p, p.length - 1);
    }

    /** e(t): the exact shape, t in 0..1 (wrapped), amounts resolved. */
    public double exact(double t, double... a) {
        return e(t, resolve(a));
    }

    private double e(double t, double[] p) {
        double a0 = p[0];
        double a1 = p.length > 1 ? p[1] : 0;
        t = frac(t);
        return switch (this) {
            case SINE -> Math.sin(2 * Math.PI * t);
            case TRIANGLE -> triangle(t);
            case SAW_UP -> 2 * frac(t + 0.5) - 1;
            case SAW_DOWN -> 1 - 2 * frac(t + 0.5);
            case SQUARE -> t < 0.5 ? 1 : -1;
            case PULSE -> t < a0 ? 1 : -1;
            case TRAPEZOID -> Math.max(-1, Math.min(1, triangle(t) / Math.max(a0, 1e-3)));
            case HALF_SINE -> t < 0.5 ? Math.sin(2 * Math.PI * t) : 0;
            case HUMP -> 2 * Math.sin(Math.PI * t) - 1;
            case RAMP -> {
                double k = 8 * a0;
                double u = Math.abs(k) < 1e-9 ? t : Math.expm1(k * t) / Math.expm1(k);
                yield 2 * u - 1;
            }
            case PARABOLA -> 1 - 2 * (2 * t - 1) * (2 * t - 1);
            case STAIRS -> {
                int steps = (int) a0;
                yield 2.0 * Math.min(steps - 1, (int) (t * steps)) / (steps - 1) - 1;
            }
            case RANDOM_STEPS -> random((int) a1, Math.min((int) a0 - 1, (int) (t * a0)));
            case NOISE -> random((int) a0, (int) (t * 1048576)); // exact noise at any size: per 2^-20 of the cycle
            case ODD, SOFT, ORGAN -> additive(t, p, 0);
        };
    }

    private static double triangle(double t) {
        return t < 0.25 ? 4 * t : t < 0.75 ? 2 - 4 * t : 4 * t - 4;
    }

    /** The additive shapes' sum at t, harmonics below {@code limit} (0: no limit). */
    private double additive(double t, double[] p, int limit) {
        double x = 2 * Math.PI * t;
        double s = 0;
        switch (this) {
            case ODD -> {
                for (int j = 0; j < (int) p[0]; j++) {
                    int h = 2 * j + 1;
                    if (limit > 0 && h >= limit) break;
                    s += Math.sin(h * x) / h;
                }
            }
            case SOFT -> {
                for (int h = 1; h <= (int) p[0] && (limit == 0 || h < limit); h++) s += Math.sin(h * x) / ((double) h * h);
            }
            case ORGAN -> {
                double[] amp = {1, 0.75, 0.5};
                for (int h = 1; h <= 3 && (limit == 0 || h < limit); h++) s += amp[h - 1] * Math.sin(h * x);
            }
            default -> throw new IllegalStateException();
        }
        return s;
    }

    /** Exact samples e(i/n); the additive shapes peak at 1, noise is one value per sample. */
    private float[] sampled(int n, double[] p) {
        float[] f = new float[n];
        if (this == NOISE) {
            for (int i = 0; i < n; i++) f[i] = (float) random((int) p[0], i);
            return f;
        }
        for (int i = 0; i < n; i++) f[i] = (float) e(i / (double) n, p);
        if (this == ODD || this == SOFT || this == ORGAN) FrameOps.normalize(f, 1f);
        return f;
    }

    private float[] bandLimited(int n, double[] p) {
        float[] f;
        switch (this) {
            case SINE -> f = FrameOps.shape(FrameOps.Shape.SINE, n);
            case TRIANGLE -> f = FrameOps.shape(FrameOps.Shape.TRIANGLE, n);
            case SAW_UP -> f = FrameOps.shape(FrameOps.Shape.SAW, n);
            case SAW_DOWN -> {
                f = FrameOps.shape(FrameOps.Shape.SAW, n);
                FrameOps.invert(f);
            }
            case SQUARE -> f = FrameOps.shape(FrameOps.Shape.SQUARE, n);
            case NOISE -> f = sampled(n, p);
            case ODD, SOFT, ORGAN -> {
                f = new float[n];
                for (int i = 0; i < n; i++) f[i] = (float) additive(i / (double) n, p, n / 2);
            }
            default -> f = series(n, p);
        }
        FrameOps.removeDc(f);
        FrameOps.normalize(f, 0.98f);
        return f;
    }

    /**
     * The shape's Fourier series up to harmonic n/2 − 1, worked out exactly (not from samples, so nothing aliases):
     * c_h = ∫ e(t)·e^(−2πiht) dt. Piecewise shapes from their jumps; the curved ones from their integrals.
     */
    private float[] series(int n, double[] p) {
        int top = n / 2 - 1;
        double[] cr = new double[top + 1];
        double[] ci = new double[top + 1];
        double a0 = p[0];
        switch (this) {
            case PULSE -> {
                jump(cr, ci, 0, 2, 0);
                jump(cr, ci, a0, -2, 0);
            }
            case TRAPEZOID -> { // ramps of slope 4/s around 0 and 0.5, flat between
                double s = Math.max(a0, 1e-3);
                jump(cr, ci, -s / 4, 0, 4 / s);
                jump(cr, ci, s / 4, 0, -4 / s);
                jump(cr, ci, 0.5 - s / 4, 0, -4 / s);
                jump(cr, ci, 0.5 + s / 4, 0, 4 / s);
            }
            case PARABOLA -> jump(cr, ci, 0, 0, 16); // −8t² + 8t − 1: slope −8 → 8 at the wrap (the curvature has no jump)
            case STAIRS, RANDOM_STEPS -> {
                int steps = (int) a0;
                double[] v = new double[steps];
                for (int k = 0; k < steps; k++) v[k] = e((k + 0.5) / steps, p);
                for (int k = 0; k < steps; k++) jump(cr, ci, k / (double) steps, v[k] - v[(k - 1 + steps) % steps], 0);
            }
            case RAMP -> { // 2(e^(kt) − 1)/(e^k − 1) − 1 on 0..1: c_h = 2/(k − 2πih)
                double k = 8 * a0;
                for (int h = 1; h <= top; h++) {
                    double w = 2 * Math.PI * h;
                    double d = k * k + w * w;
                    cr[h] = 2 * k / d;
                    ci[h] = 2 * w / d;
                }
            }
            case HUMP -> sine(cr, ci, 0.5, 1, 2); // 2·sin(πt) − 1
            case HALF_SINE -> sine(cr, ci, 1, 0.5, 1); // sin(2πt) for the first half
            default -> throw new IllegalStateException(name());
        }
        double[] re = new double[n];
        double[] im = new double[n];
        for (int h = 1; h <= top; h++) {
            re[h] = n * cr[h];
            im[h] = n * ci[h];
            re[n - h] = n * cr[h];
            im[n - h] = -n * ci[h];
        }
        Fft.inverse(re, im);
        float[] f = new float[n];
        for (int i = 0; i < n; i++) f[i] = (float) re[i];
        return f;
    }

    /**
     * Adds a jump at {@code t}: the value steps by {@code value} and the slope by {@code slope}. Integrating by parts,
     * each adds e^(−2πiht)·(value/(2πih) + slope/(2πih)²) to c_h.
     */
    private static void jump(double[] cr, double[] ci, double t, double value, double slope) {
        for (int h = 1; h < cr.length; h++) {
            double w = 2 * Math.PI * h;
            double a = Math.cos(w * t);
            double b = -Math.sin(w * t);
            double xr = -slope / (w * w); // value/(iw) + slope/(iw)² = −slope/w² − i·value/w
            double xi = -value / w;
            cr[h] += a * xr - b * xi;
            ci[h] += a * xi + b * xr;
        }
    }

    /** Adds {@code scale}·sin(2π·f·t) for 0 ≤ t < {@code length} (0 elsewhere in the cycle) to c_h. */
    private static void sine(double[] cr, double[] ci, double f, double length, double scale) {
        for (int h = 1; h < cr.length; h++) {
            // sin(2πft) = (e^(2πift) − e^(−2πift))/2i, so c_h = (I(f − h) − I(−f − h))/2i, I(a) = ∫ e^(2πiat) over 0..L
            double[] up = integral(f - h, length);
            double[] down = integral(-f - h, length);
            double xr = up[0] - down[0];
            double xi = up[1] - down[1];
            cr[h] += scale * xi / 2; // (x + iy)/2i = (y − ix)/2
            ci[h] += -scale * xr / 2;
        }
    }

    /** ∫ e^(2πiat) dt over 0..L, as {re, im}. */
    private static double[] integral(double a, double length) {
        if (Math.abs(a) < 1e-12) return new double[] {length, 0};
        double w = 2 * Math.PI * a;
        // (e^(iwL) − 1)/(iw) = (sin wL)/w + i(1 − cos wL)/w
        return new double[] {Math.sin(w * length) / w, (1 - Math.cos(w * length)) / w};
    }
}
