package dev.redtile21.wigtable.core;

/**
 * A frame kept as what it was drawn from ({@link Steps}, {@link Curve}), so it stays editable: the frame is its
 * render, exact, never band-limited. The model keeps one per frame and counts it only while the frame still
 * {@link #matches} it.
 */
public sealed interface Drawn permits Steps, Curve {

    /** A frame still counts as drawn while it matches the render this closely (a 15-bit save rounds by 1/16384). */
    double MATCH = 2e-4;

    /** The frame, {@code n} samples. */
    float[] render(int n);

    /** Whether {@code frame} is (still) this render: false once it was drawn over or processed. */
    default boolean matches(float[] frame) {
        float[] r = render(frame.length);
        for (int i = 0; i < r.length; i++) if (!(Math.abs(r[i] - frame[i]) <= MATCH)) return false;
        return true;
    }

    /** A segment's progress at {@code t} (0..1): straight at 0; above 0 it starts slowly, below 0 quickly. */
    static double shape(double t, double curve) {
        double k = 6 * curve;
        return Math.abs(k) < 1e-9 ? t : Math.expm1(k * t) / Math.expm1(k);
    }

    /**
     * Bitwig's own curvature, as its curve editor and Curves modules draw it: t·(1 + c) − c·t², applied twice.
     * {@code c} −1..1, above 0 quickly at first (the other way round from {@link #shape}).
     */
    static double bitwigShape(double t, double c) {
        double once = t * (1 + c) - c * t * t;
        return once * (1 + c) - c * once * once;
    }
}
