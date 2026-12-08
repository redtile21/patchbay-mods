package dev.redtile21.wavetableeditor.core;

import java.util.ArrayList;
import java.util.List;

/** Whole-frame and whole-table operations. Pure functions over float arrays; no Bitwig types. */
public final class FrameOps {

    private FrameOps() {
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
