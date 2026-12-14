package dev.redtile21.wigtable.core;

import java.util.ArrayList;
import java.util.List;

/** Whole-frame and whole-table operations. Pure functions over float arrays; no Bitwig types. */
public final class FrameOps {

    private FrameOps() {
    }

    /**
     * Paints {@code shape} (its exact form, at its default amounts) into {@code frame} between x0 and x1 (0..1 of the
     * cycle), {@code cycles} times across, its −1 at {@code yFrom} and its +1 at {@code yTo}; the rest is left alone.
     */
    public static void paintShape(float[] frame, Waveform shape, double x0, double x1, int cycles, double yFrom,
            double yTo) {
        int n = frame.length;
        double lo = Math.max(0, Math.min(x0, x1));
        double hi = Math.min(1, Math.max(x0, x1));
        if (hi <= lo) return;
        double[] defaults = shape.defaults();
        int reps = Math.max(1, cycles);
        for (int i = (int) Math.ceil(lo * n); i < n && (double) i / n < hi; i++) {
            double t = ((double) i / n - lo) / (hi - lo) * reps;
            double v = shape.exact(t, defaults);
            frame[i] = (float) (yFrom + (v + 1) / 2 * (yTo - yFrom));
        }
    }

    /** Subtracts the frame's mean so it has no DC offset (several factory tables carry one). */
    public static void removeDc(float[] f) {
        double sum = 0;
        for (float v : f) sum += v;
        float mean = (float) (sum / f.length);
        for (int i = 0; i < f.length; i++) f[i] -= mean;
    }

    public static float peak(float[] f) {
        float p = 0;
        for (float v : f) p = Math.max(p, Math.abs(v));
        return p;
    }

    /** Scales one frame so its peak is {@code target}. Silent frames are left alone. */
    public static void normalize(float[] f, float target) {
        float p = peak(f);
        if (p < 1e-9f) return;
        float g = target / p;
        for (int i = 0; i < f.length; i++) f[i] *= g;
    }

    /** Scales the whole table by one gain so its loudest frame peaks at {@code target}; keeps the level ratios. */
    public static void normalizeTable(Wavetable w, float target) {
        float p = 0;
        for (float[] f : w.frames()) p = Math.max(p, peak(f));
        if (p < 1e-9f) return;
        float g = target / p;
        for (float[] f : w.frames()) {
            for (int i = 0; i < f.length; i++) f[i] *= g;
        }
    }

    /** Basic single-cycle shapes, band-limited to the frame's Nyquist. */
    public enum Shape {
        SINE, SAW, SQUARE, TRIANGLE
    }

    /** One frame of {@code shape}, peak-normalised to 0.98. */
    public static float[] shape(Shape shape, int frameSize) {
        int maxH = shape == Shape.SINE ? 1 : frameSize / 2 - 1;
        float[] f = new float[frameSize];
        for (int i = 0; i < frameSize; i++) {
            double x = 2 * Math.PI * i / frameSize;
            double s = 0;
            for (int h = 1; h <= maxH; h++) {
                switch (shape) {
                    case SINE -> s += Math.sin(x);
                    case SAW -> s += ((h & 1) == 1 ? 1 : -1) * Math.sin(h * x) / h;
                    case SQUARE -> s += (h & 1) == 1 ? Math.sin(h * x) / h : 0;
                    case TRIANGLE -> s += (h & 1) == 1 ? (((h - 1) / 2 & 1) == 0 ? 1 : -1) * Math.sin(h * x) / ((double) h * h) : 0;
                }
            }
            f[i] = (float) s;
        }
        normalize(f, 0.98f);
        return f;
    }

    /**
     * Resamples one cycle to {@code newSize} through its spectrum: harmonics both sizes can hold are kept exactly,
     * the rest dropped, so shrinking a frame never aliases and growing it adds nothing.
     */
    public static float[] resample(float[] frame, int newSize) {
        int n = frame.length;
        if (n == newSize) return frame.clone();
        double[] re = new double[n];
        double[] im = new double[n];
        for (int i = 0; i < n; i++) re[i] = frame[i];
        Fft.forward(re, im);
        double[] r2 = new double[newSize];
        double[] i2 = new double[newSize];
        int keep = Math.min(n, newSize) / 2 - 1; // highest harmonic kept (below both Nyquists)
        double scale = (double) newSize / n;
        r2[0] = re[0] * scale;
        for (int h = 1; h <= keep; h++) {
            r2[h] = re[h] * scale;
            i2[h] = im[h] * scale;
            r2[newSize - h] = re[n - h] * scale;
            i2[newSize - h] = im[n - h] * scale;
        }
        Fft.inverse(r2, i2);
        float[] out = new float[newSize];
        for (int i = 0; i < newSize; i++) out[i] = (float) r2[i];
        return out;
    }

    /**
     * Resamples one cycle to {@code newSize} in time, for LFO tables: growing holds each sample (a step stays a step,
     * exactly), shrinking averages each block of samples (steps on the new grid come through exactly). Frame sizes are
     * powers of two, so the blocks are whole.
     */
    public static float[] resampleTime(float[] frame, int newSize) {
        int n = frame.length;
        if (n == newSize) return frame.clone();
        float[] out = new float[newSize];
        if (newSize > n) {
            for (int i = 0; i < newSize; i++) out[i] = frame[(int) ((long) i * n / newSize)];
        } else {
            for (int i = 0; i < newSize; i++) {
                int a = (int) ((long) i * n / newSize);
                int b = (int) ((long) (i + 1) * n / newSize);
                double s = 0;
                for (int j = a; j < b; j++) s += frame[j];
                out[i] = (float) (s / (b - a));
            }
        }
        return out;
    }

    /**
     * Resamples a transfer curve (a Shaper frame) to {@code newSize} by straight lines between its samples, the first
     * and last samples staying at the ends (input −1 and +1), so a straight line stays exactly straight.
     */
    public static float[] resampleCurve(float[] frame, int newSize) {
        int n = frame.length;
        if (n == newSize) return frame.clone();
        float[] out = new float[newSize];
        for (int i = 0; i < newSize; i++) {
            double pos = newSize < 2 || n < 2 ? 0 : (double) i * (n - 1) / (newSize - 1);
            int a = (int) Math.min(n - 1, Math.floor(pos));
            int b = Math.min(n - 1, a + 1);
            double t = pos - a;
            out[i] = (float) (frame[a] + (frame[b] - frame[a]) * t);
        }
        return out;
    }

    /** Stretches the whole table, by one gain and offset, so its lowest sample is −1 and its highest 1 (LFO 0..1). */
    public static void fitRange(Wavetable w) {
        double lo = Double.MAX_VALUE;
        double hi = -Double.MAX_VALUE;
        for (float[] f : w.frames()) {
            for (float v : f) {
                lo = Math.min(lo, v);
                hi = Math.max(hi, v);
            }
        }
        if (!(hi - lo > 1e-9)) return;
        for (float[] f : w.frames()) {
            for (int i = 0; i < f.length; i++) f[i] = (float) (-1 + 2 * (f[i] - lo) / (hi - lo));
        }
    }

    /**
     * Draws a straight segment into a frame between two points in frame coordinates: x 0..1 across the cycle,
     * y -1..1. Every sample between the two x positions is set, so a fast mouse stroke leaves no gaps.
     */
    /** Plays the cycle backwards (sample 0 stays where it is, so the cycle still starts at the same point). */
    public static void reverse(float[] f) {
        int n = f.length;
        for (int i = 1, j = n - 1; i < j; i++, j--) {
            float t = f[i];
            f[i] = f[j];
            f[j] = t;
        }
    }

    /** Upside down. */
    public static void invert(float[] f) {
        for (int i = 0; i < f.length; i++) f[i] = -f[i];
    }

    /**
     * A Gaussian blur of one cycle, done on its harmonics: harmonic {@code h} is scaled by
     * {@code exp(-(h / width)^2 / 2)}, the DC level stays. In time that is a blur with a positive kernel, so it never
     * overshoots or rings, and it is the same at every frame size. Smoothing again smooths more (two passes at
     * {@code width} equal one at {@code width / sqrt 2}).
     */
    public static void smooth(float[] f, double width) {
        Harmonics.Spectrum s = Harmonics.analyze(f);
        int top = s.size() - 1;
        for (int h = 1; h <= top; h++) {
            double r = h / width;
            s.amp()[h] *= Math.exp(-0.5 * r * r);
        }
        float[] out = Harmonics.synthesize(s, f.length);
        System.arraycopy(out, 0, f, 0, f.length);
    }

    public static void drawSegment(float[] f, double x0, double y0, double x1, double y1) {
        int n = f.length;
        int i0 = index(x0, n);
        int i1 = index(x1, n);
        if (i0 > i1) {
            int ti = i0;
            i0 = i1;
            i1 = ti;
            double t = y0;
            y0 = y1;
            y1 = t;
        }
        for (int i = i0; i <= i1; i++) {
            double t = i1 == i0 ? 0 : (double) (i - i0) / (i1 - i0);
            f[i] = (float) clamp(y0 + (y1 - y0) * t, -1, 1);
        }
    }

    /**
     * Adds a segment to a stroke: {@code value} and {@code weight} (one per sample) get the line from (x0, y0) to
     * (x1, y1) at full weight and, {@code soft} samples beyond each end, the end's level fading out (a soft brush).
     * A sample keeps the strongest weight any part of the stroke gave it.
     */
    public static void strokeSegment(float[] value, float[] weight, double x0, double y0, double x1, double y1,
            int soft) {
        int n = value.length;
        int i0 = index(x0, n);
        int i1 = index(x1, n);
        if (i0 > i1) {
            int ti = i0;
            i0 = i1;
            i1 = ti;
            double t = y0;
            y0 = y1;
            y1 = t;
        }
        for (int i = i0; i <= i1; i++) {
            double t = i1 == i0 ? 0 : (double) (i - i0) / (i1 - i0);
            mark(value, weight, i, y0 + (y1 - y0) * t, 1);
        }
        for (int d = 1; d <= soft; d++) {
            double w = 1 - d / (soft + 1.0);
            mark(value, weight, i0 - d, y0, w);
            mark(value, weight, i1 + d, y1, w);
        }
    }

    private static void mark(float[] value, float[] weight, int i, double v, double w) {
        int j = Math.floorMod(i, value.length);
        if (w >= weight[j]) {
            weight[j] = (float) w;
            value[j] = (float) v;
        }
    }

    /**
     * The frame from {@code base} and a stroke: where the stroke has weight, the drawn value combined with the base in
     * {@code mode} (Replace: the value; Add: base + value; Multiply: base × value; Lift only: the higher; Lower only:
     * the lower), blended in by the weight; full scale at most.
     */
    public static void combine(float[] out, float[] base, float[] value, float[] weight, EditorModel.DrawMode mode) {
        for (int i = 0; i < out.length; i++) {
            if (weight[i] <= 0) {
                out[i] = base[i];
                continue;
            }
            double b = base[i];
            double v = value[i];
            double c = switch (mode) {
                case REPLACE -> v;
                case ADD -> b + v;
                case MULTIPLY -> b * v;
                case LIFT -> Math.max(b, v);
                case LOWER -> Math.min(b, v);
            };
            out[i] = (float) clamp(b + (c - b) * weight[i], -1, 1);
        }
    }

    private static int index(double x, int n) {
        return (int) Math.max(0, Math.min(n - 1, Math.round(x * n)));
    }

    static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /**
     * A band-limited sine-to-saw morph: frame 0 is a sine, the last frame a sawtooth with harmonics up to Nyquist of
     * the frame. Used by the M1 spike's "apply test table" and as a known signal for the offline cross-check.
     */
    public static Wavetable sineToSaw(int frameSize, int frameCount) {
        int maxH = frameSize / 2 - 1;
        float[] sine = new float[frameSize];
        float[] saw = new float[frameSize];
        for (int i = 0; i < frameSize; i++) {
            double x = 2 * Math.PI * i / frameSize;
            sine[i] = (float) Math.sin(x);
            double s = 0;
            for (int h = 1; h <= maxH; h++) s += ((h & 1) == 1 ? 1 : -1) * Math.sin(h * x) / h;
            saw[i] = (float) (2 / Math.PI * s);
        }
        List<float[]> frames = new ArrayList<>(frameCount);
        for (int k = 0; k < frameCount; k++) {
            float t = frameCount == 1 ? 0f : (float) k / (frameCount - 1);
            float[] f = new float[frameSize];
            for (int i = 0; i < frameSize; i++) f[i] = sine[i] + (saw[i] - sine[i]) * t;
            frames.add(f);
        }
        Wavetable w = new Wavetable(frameSize, frames);
        normalizeTable(w, 0.98f);
        return w;
    }
}
