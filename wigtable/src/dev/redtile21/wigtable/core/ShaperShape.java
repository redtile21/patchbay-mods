package dev.redtile21.wigtable.core;

import java.util.Arrays;

import static dev.redtile21.wigtable.core.Modifier.fmt;
import static dev.redtile21.wigtable.core.Modifier.p;
import static dev.redtile21.wigtable.core.Modifier.whole;

/**
 * Shaper shapes, for Shaper tables: each frame is a transfer curve. Sample i of n is the output for the input
 * x = −1 + 2i/(n − 1), so the first sample answers −1, the last +1 and the middle 0, and a straight line from −1 to +1
 * leaves the sound as it is. The curves are exact samples (not band-limited: a shaper's curve isn't played as a
 * wave). Every shape's first amount at 0 is that straight line (except Sine Fold and Chebyshev, which have their own
 * starting curve), so a Sweep from 0 builds a table that starts clean and grows into the effect; the last amount, Mix,
 * blends from the frame to the curve. Pure arithmetic, no Bitwig types; tools/py/crosscheck.py models each one.
 */
public enum ShaperShape implements Transform {

    /** y = x: the clean line (the start of a table, or a reset). */
    LINEAR("Linear"),
    /** tanh(gx)/tanh(g), g = 20·Drive (as the Drive modifier). */
    SOFT_CLIP("Soft Clip", p("Drive", 0, 1, 0.3, Modifier::percent)),
    /** Clipped at t = 1 − 0.99·Drive and scaled back to full scale: clamp(x, −t, t)/t. */
    HARD_CLIP("Hard Clip", p("Drive", 0, 1, 0.3, Modifier::percent)),
    /**
     * Soft clip around a moved centre: tanh(g(x + b)) − tanh(gb), g = 20·Drive, scaled so its larger end is full
     * scale. Odd and even harmonics; input 0 still gives 0.
     */
    ASYM_SATURATE("Asym Saturate", p("Drive", 0, 1, 0.3, Modifier::percent),
            p("Bias", -1, 1, 0.3, a -> fmt("%+.2f", a))),
    /** Triangle wavefolding: the line at gain 1 + 7·Folds, reflected back into −1..1 as often as needed. */
    FOLD("Fold", p("Folds", 0, 1, 0.3, a -> Modifier.times(1 + 7 * a))),
    /** sin(π/2 · (1 + 7·Folds) · x): a sine shaper (a gentle curve at 0) that folds smoothly as it rises. */
    SINE_FOLD("Sine Fold", p("Folds", 0, 1, 0.2, a -> Modifier.times(1 + 7 * a))),
    /** The line at gain 1 + 7·Gain, wrapped around (leaving the top, it comes back in at the bottom). */
    WRAP("Wrap", p("Gain", 0, 1, 0.2, a -> Modifier.times(1 + 7 * a))),
    /** round(x·L)/L with L = Steps/2: a staircase of Steps + 1 levels, 0 among them (bit reduction). */
    QUANTIZE("Quantize", whole("Steps", 2, 256, 8)),
    /** The negative half turned by 1 − 2·Amount: 0 keeps it, 50% silences it (half-wave), 100% flips it (full-wave). */
    RECTIFY("Rectify", p("Amount", 0, 1, 1, Modifier::percent)),
    /** Inputs below the threshold t = 0.95·Amount give 0, the rest start from there: sign(x)·max(0, |x| − t)/(1 − t). */
    DEAD_ZONE("Dead Zone", p("Amount", 0, 1, 0.2, Modifier::percent)),
    /** sign(x)·|x|^(4^−Curve): above 0 the quiet parts are lifted (compressing), below 0 pressed down (expanding). */
    CURVE("Curve", p("Curve", -1, 1, 0.5, Modifier::signed)),
    /**
     * The Chebyshev polynomial T_k(x) = cos(k·acos x): a full-scale sine through it comes out as exactly harmonic k
     * (1 is the line).
     */
    CHEBYSHEV("Chebyshev", whole("Harmonic", 1, 16, 3));

    public final String label;
    private final Param[] params;

    ShaperShape(String label, Param... shapeParams) {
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

    /** A Sweep starts clean (the first amount at its minimum) and ends strong. */
    @Override
    public double[] sweepStart() {
        double[] d = defaults();
        if (this == QUANTIZE) d[0] = 256;
        else if (this == CHEBYSHEV) d[0] = 1;
        else if (this != LINEAR) d[0] = 0;
        return d;
    }

    @Override
    public double[] sweepEnd() {
        double[] d = defaults();
        switch (this) {
            case SOFT_CLIP, HARD_CLIP, ASYM_SATURATE, FOLD, SINE_FOLD, WRAP, RECTIFY -> d[0] = 1;
            case DEAD_ZONE -> d[0] = 0.9;
            case QUANTIZE -> d[0] = 2;
            case CURVE -> d[0] = 1;
            case CHEBYSHEV -> d[0] = 8;
            default -> {
            }
        }
        return d;
    }

    /** The curve at {@code a}'s amounts, blended from {@code x} by Mix (the last amount). */
    @Override
    public float[] apply(float[] x, double... a) {
        double[] p = resolve(a);
        double mix = p[p.length - 1];
        float[] s = render(x.length, p);
        if (mix >= 1) return s;
        float[] y = new float[x.length];
        for (int i = 0; i < y.length; i++) y[i] = (float) (x[i] + (s[i] - x[i]) * mix);
        return y;
    }

    /** The input sample i stands for: −1 + 2i/(n − 1). */
    public static double input(int i, int n) {
        return n < 2 ? 0 : -1 + 2.0 * i / (n - 1);
    }

    /** The curve sampled at n inputs, −1 to +1 (Mix ignored). */
    public float[] render(int n, double... a) {
        double[] p = resolve(a);
        float[] y = new float[n];
        double norm = 1;
        if (this == ASYM_SATURATE) {
            double g = Math.max(1e-4, 20 * p[0]);
            double b = p[1];
            norm = Math.max(Math.abs(Math.tanh(g * (1 + b)) - Math.tanh(g * b)),
                    Math.abs(Math.tanh(g * (-1 + b)) - Math.tanh(g * b)));
        }
        for (int i = 0; i < n; i++) y[i] = (float) (Math.max(-1, Math.min(1, curve(input(i, n), p) / norm)) + 0.0); // no −0
        return y;
    }

    /** The curve's output for input x (−1..1). */
    double curve(double x, double[] p) {
        double a = p.length > 1 ? p[0] : 0;
        switch (this) {
            case LINEAR -> {
                return x;
            }
            case SOFT_CLIP -> {
                double g = 20 * a;
                return g < 1e-9 ? x : Math.tanh(g * x) / Math.tanh(g);
            }
            case HARD_CLIP -> {
                double t = 1 - 0.99 * a;
                return Math.max(-t, Math.min(t, x)) / t;
            }
            case ASYM_SATURATE -> {
                double g = Math.max(1e-4, 20 * a);
                return Math.tanh(g * (x + p[1])) - Math.tanh(g * p[1]);
            }
            case FOLD -> {
                return Modifier.fold((1 + 7 * a) * x);
            }
            case SINE_FOLD -> {
                return Math.sin(Math.PI / 2 * (1 + 7 * a) * x);
            }
            case WRAP -> {
                double v = (1 + 7 * a) * x;
                if (v >= -1 && v <= 1) return v;
                double u = (v + 1) % 2;
                if (u < 0) u += 2;
                return u - 1;
            }
            case QUANTIZE -> {
                double l = Math.rint(a) / 2;
                return Math.rint(x * l) / l;
            }
            case RECTIFY -> {
                return x >= 0 ? x : x * (1 - 2 * a);
            }
            case DEAD_ZONE -> {
                double t = 0.95 * a;
                return Math.signum(x) * Math.max(0, Math.abs(x) - t) / (1 - t);
            }
            case CURVE -> {
                return Math.signum(x) * Math.pow(Math.abs(x), Math.pow(4, -a));
            }
            case CHEBYSHEV -> {
                return Math.cos(Math.rint(a) * Math.acos(Math.max(-1, Math.min(1, x))));
            }
        }
        return x;
    }
}
