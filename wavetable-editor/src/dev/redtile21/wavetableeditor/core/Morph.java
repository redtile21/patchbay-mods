package dev.redtile21.wavetableeditor.core;

import java.util.ArrayList;
import java.util.List;
import java.util.SortedSet;

/**
 * Fills the frames between keyframes. Frames before the first keyframe copy it, frames after the last copy that.
 * <ul>
 * <li>{@link Mode#CROSSFADE}: sample by sample, {@code (1 - t) a + t b}. Exact, but where the two frames' harmonics
 * are out of phase the middle frames lose level (a hollow sound halfway).</li>
 * <li>{@link Mode#SPECTRAL}: harmonic by harmonic, level and phase each move from a to b (phase the short way round),
 * so the level stays up through the morph.</li>
 * </ul>
 */
public final class Morph {

    public enum Mode { CROSSFADE, SPECTRAL }

    private Morph() {
    }

    /** One in-between frame, {@code t} from 0 (a) to 1 (b). */
    public static float[] between(float[] a, float[] b, double t, Mode mode) {
        int n = a.length;
        if (b.length != n) throw new IllegalArgumentException("frames differ in size");
        if (mode == Mode.CROSSFADE) {
            float[] out = new float[n];
            for (int i = 0; i < n; i++) out[i] = (float) ((1 - t) * a[i] + t * b[i]);
            return out;
        }
        Harmonics.Spectrum sa = Harmonics.analyze(a);
        Harmonics.Spectrum sb = Harmonics.analyze(b);
        int size = sa.size();
        double[] amp = new double[size];
        double[] phase = new double[size];
        double quiet = 1e-6;
        for (int h = 0; h < size; h++) {
            double ma = sa.amp()[h];
            double mb = sb.amp()[h];
            amp[h] = (1 - t) * ma + t * mb;
            double pa = sa.phase()[h];
            double pb = sb.phase()[h];
            if (ma < quiet) pa = pb; // a silent harmonic has no phase of its own: take the other's
            if (mb < quiet) pb = pa;
            phase[h] = pa + t * wrap(pb - pa);
        }
        return Harmonics.synthesize(new Harmonics.Spectrum(amp, phase), n);
    }

    /** Replaces every frame that isn't a keyframe; keyframes stay exactly as they are. Needs one keyframe or more. */
    public static void fill(Wavetable w, SortedSet<Integer> keys, Mode mode) {
        List<Integer> k = new ArrayList<>();
        for (int i : keys) if (i >= 0 && i < w.frameCount()) k.add(i);
        if (k.isEmpty()) return;
        for (int i = 0; i < w.frameCount(); i++) {
            if (keys.contains(i)) continue;
            float[] out;
            if (i < k.get(0)) {
                out = w.frame(k.get(0)).clone();
            } else if (i > k.get(k.size() - 1)) {
                out = w.frame(k.get(k.size() - 1)).clone();
            } else {
                int j = 0;
                while (k.get(j + 1) < i) j++;
                int a = k.get(j);
                int b = k.get(j + 1);
                out = between(w.frame(a), w.frame(b), (double) (i - a) / (b - a), mode);
            }
            System.arraycopy(out, 0, w.frame(i), 0, out.length);
        }
    }

    /** An angle in (-pi, pi]. */
    static double wrap(double a) {
        double r = Math.IEEEremainder(a, 2 * Math.PI);
        return r <= -Math.PI ? r + 2 * Math.PI : r;
    }
}
