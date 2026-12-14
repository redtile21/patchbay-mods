package dev.redtile21.wigtable.core;

import java.util.function.DoubleFunction;

/**
 * Something that makes a new frame from a frame and a few amounts: a {@link Modifier} (changes the frame) or a
 * {@link Waveform} (replaces it with a shape). {@link EditorModel#preview} shows either one live, on one frame, every
 * frame or swept across the table.
 */
public interface Transform {

    /** One amount: its name, range, default and how its value reads. */
    record Param(String name, double min, double max, double reset, boolean whole, DoubleFunction<String> format) {
    }

    String label();

    Param[] params();

    /** {@code x} transformed into a new array (the input is not changed); {@code a} in {@link #params()} order. */
    float[] apply(float[] x, double... a);

    /**
     * As {@link #apply(float[], double...)}; {@code exact} asks for the exact shape rather than a band-limited one (LFO
     * tables). Only shapes differ.
     */
    default float[] apply(float[] x, boolean exact, double... a) {
        return apply(x, a);
    }

    /** True when the result is worth showing before any amount moves (a shape, or a modifier with no amount). */
    boolean showsAtOnce();

    /** The default amounts. */
    default double[] defaults() {
        Param[] ps = params();
        double[] d = new double[ps.length];
        for (int i = 0; i < d.length; i++) d[i] = ps[i].reset();
        return d;
    }

    /** Where a Sweep starts when the shape opens: the defaults, unless the shape knows a better start. */
    default double[] sweepStart() {
        return defaults();
    }

    /** Where a Sweep ends when the shape opens: the defaults (no sweep until an amount moves), unless the shape knows one. */
    default double[] sweepEnd() {
        return defaults();
    }

    /** The amounts at sweep position {@code t} (0..1) from {@code start} to {@code end}, whole where they must be. */
    default double[] between(double[] start, double[] end, double t) {
        Param[] ps = params();
        double[] d = new double[ps.length];
        for (int i = 0; i < d.length; i++) {
            double v = start[i] + (end[i] - start[i]) * t;
            d[i] = ps[i].whole() ? Math.rint(v) : v;
        }
        return d;
    }

    /** {@code a} completed with defaults where missing or not finite, clamped to each range, whole where it must be. */
    default double[] resolve(double... a) {
        Param[] ps = params();
        double[] p = defaults();
        for (int i = 0; i < Math.min(p.length, a == null ? 0 : a.length); i++) {
            if (!Double.isFinite(a[i])) continue;
            double v = Math.max(ps[i].min(), Math.min(ps[i].max(), a[i]));
            p[i] = ps[i].whole() ? Math.rint(v) : v;
        }
        return p;
    }
}
