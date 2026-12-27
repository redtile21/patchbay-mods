package dev.redtile21.wigtable.core;

import java.util.Locale;

/**
 * The editor's grid: X divisions across one cycle, Y divisions over the view's height. Snap puts points on the
 * grid's lines. X offers straight and triplet sets (3, 6, 12, 24, 48) so step sequences in threes line up.
 * Pure arithmetic, no Bitwig types: tested offline.
 */
public final class Grid {

    /** X divisions offered, in order. */
    public static final int[] X_DIVISIONS = {2, 3, 4, 6, 8, 12, 16, 24, 32, 48, 64};
    /** Y divisions offered, in order (12 and 24 for pitch steps later). */
    public static final int[] Y_DIVISIONS = {2, 3, 4, 6, 8, 10, 12, 16, 20, 24};
    public static final int DEFAULT_X = 16;
    public static final int DEFAULT_Y = 8;

    private Grid() {
    }

    /** {@code value} if it is one of {@code offered}, else {@code fallback}. */
    public static int valid(int value, int[] offered, int fallback) {
        for (int v : offered) if (v == value) return value;
        return fallback;
    }

    /** {@code x} (0..1 across the cycle) on the nearest of {@code divisions} lines. */
    public static double snapX(double x, int divisions) {
        return clamp01(Math.round(clamp01(x) * divisions) / (double) divisions);
    }

    /**
     * {@code v} (−range..+range, up positive) on the nearest of the lines that split the view's height into
     * {@code divisions}. With an odd count the centre is not a line; the top and bottom always are.
     */
    public static double snapY(double v, int divisions, double range) {
        double t = clamp01((v / range + 1) / 2); // 0 at the bottom, 1 at the top
        return (Math.round(t * divisions) / (double) divisions * 2 - 1) * range;
    }

    /** {@code level} (0..1, bottom to top) on the nearest of {@code divisions} lines. */
    public static double snapLevel(double level, int divisions) {
        return Math.round(clamp01(level) * divisions) / (double) divisions;
    }

    /**
     * How many X lines apart the stronger lines are: quarters of the cycle when the divisions split into four,
     * thirds for triplet sets, halves otherwise; 0 when every line is already a main one.
     */
    public static int majorEvery(int divisions) {
        int parts = divisions % 4 == 0 ? 4 : divisions % 3 == 0 ? 3 : divisions % 2 == 0 ? 2 : 1;
        int every = divisions / parts;
        return every <= 1 ? 0 : every;
    }

    /** The value at Y line {@code i} (0 at the top) of {@code divisions}, in a view reaching ±{@code range}. */
    public static double yValue(int i, int divisions, double range) {
        return range * (1 - 2.0 * i / divisions);
    }

    /** A Y label: signed, with as few decimals as the value needs (at most two). */
    public static String yLabel(double v) {
        if (Math.abs(v) < 5e-4) return "0";
        String s = String.format(Locale.ROOT, "%.2f", v);
        if (s.contains(".")) s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
        return v > 0 ? "+" + s : s;
    }

    /** A sample's label in an LFO table: its 0..1 value, (v + 1)/2, unsigned and short ("0", "0.25", "1"). */
    public static String lfoLabel(double v) {
        double u = (v + 1) / 2;
        if (Math.abs(u) < 5e-4) return "0";
        String s = String.format(Locale.ROOT, "%.2f", u);
        if (s.contains(".")) s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
        return s;
    }

    private static double clamp01(double v) {
        return Double.isFinite(v) ? Math.max(0, Math.min(1, v)) : 0;
    }

    /** Where level {@code v} is drawn in a view {@code h} high from {@code top} that reaches ±{@code range}. */
    public static double levelY(double v, double top, double h, double range) {
        return top + h / 2 - v / range * h / 2;
    }
}
