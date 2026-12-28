package dev.redtile21.wigtable.core;

import java.util.Locale;

/**
 * A Bitwig curve ({@code .bwcurve}: the Curves modulator, Grid Curves, Segments, Transfer) as its file holds it, and as
 * a {@link Curve}. The mod reads the file with Bitwig's own loader ({@code bitwig/CurveFiles}); this is the part
 * without Bitwig types.
 *
 * <p>Points have a phase, a value (0..1) and the curvature (−1..1) of the segment after them. How Bitwig 6.1.10 reads
 * them between points: {@link Drawn#bitwigShape}. Before the first point's phase (always 0) there is nothing; after
 * the last one a CYCLE goes on to the first point (with the last point's curvature), the others stay at the last value.
 * An ENVELOPE's phases may pass 1: its last point is its end, and it is scaled to one cycle here as Bitwig scales it
 * when it turns an envelope into a cycle.
 *
 * @param hold,loopStart,loopEnd the envelope's marked points (indices), −1 for none
 */
public record BwCurve(Kind kind, double[] phase, double[] value, double[] curvature, String name, String creator,
        String description, String category, String tags, int gridX, int gridY, boolean gridOn, int hold, int loopStart,
        int loopEnd) {

    public enum Kind {
        CYCLE, ENVELOPE, TRANSFER;

        public String label() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * Every point, segment and property as an editable curve whose render is what Bitwig draws. Values 0..1 become
     * samples −1..1. A curve that ends before phase 1 gets one more point there, where Bitwig continues it.
     *
     * @throws IllegalArgumentException when it has no points, or more than a {@link Curve} holds
     */
    public Curve toCurve() {
        int n = phase.length;
        if (n == 0) throw new IllegalArgumentException("the curve has no points");
        double end = kind == Kind.ENVELOPE && phase[n - 1] > 0 ? phase[n - 1] : 1;
        boolean close = phase[n - 1] / end < 1;
        int k = close ? n + 1 : n;
        if (k > Curve.MAX) {
            throw new IllegalArgumentException("the curve has " + n + " points; a frame holds up to " + Curve.MAX);
        }
        double[] x = new double[k];
        double[] y = new double[k];
        for (int i = 0; i < n; i++) {
            x[i] = phase[i] / end;
            y[i] = 2 * value[i] - 1;
        }
        if (close) {
            x[k - 1] = 1;
            y[k - 1] = kind == Kind.CYCLE ? y[0] : y[n - 1];
        }
        double[] bends = new double[k - 1];
        boolean[] bitwig = new boolean[k - 1];
        for (int j = 0; j < k - 1; j++) {
            // Bitwig's curvature hurries toward the next point; ours bulges up, whichever way the segment goes.
            bends[j] = y[j + 1] < y[j] ? -curvature[j] : curvature[j];
            bitwig[j] = true;
        }
        CurveInfo info = new CurveInfo(name, creator, description, category, tags, kind, gridX, gridY, gridOn,
                at(hold, end), at(loopStart, end), at(loopEnd, end));
        return new Curve(x, y, bends, new boolean[k - 1], bitwig, kind != Kind.TRANSFER && y[0] == y[k - 1], info);
    }

    /** This curve called {@code n}. */
    public BwCurve named(String n) {
        return new BwCurve(kind, phase, value, curvature, n, creator, description, category, tags, gridX, gridY, gridOn,
                hold, loopStart, loopEnd);
    }

    private double at(int point, double end) {
        return point >= 0 && point < phase.length ? phase[point] / end : -1;
    }
}
