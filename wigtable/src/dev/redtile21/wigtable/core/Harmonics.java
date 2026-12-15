package dev.redtile21.wigtable.core;

/**
 * A frame as harmonics: for each harmonic h (cycles per frame) its amplitude and phase, so that the frame is
 * {@code sum over h of amp[h] * cos(2 pi h t / n + phase[h])}. A sine of amplitude a at harmonic h has
 * {@code amp[h] == a} and {@code phase[h] == -pi/2}. Index 0 is DC; the last index, n/2, is Nyquist.
 */
public final class Harmonics {

    private Harmonics() {
    }

    /** Amplitudes and phases, each of length n/2 + 1. */
    public record Spectrum(double[] amp, double[] phase) {
        public int size() {
            return amp.length;
        }

        public Spectrum copy() {
            return new Spectrum(amp.clone(), phase.clone());
        }
    }

    public static Spectrum analyze(float[] frame) {
        int n = frame.length;
        double[] re = new double[n];
        double[] im = new double[n];
        for (int i = 0; i < n; i++) re[i] = frame[i];
        Fft.forward(re, im);
        int half = n / 2;
        double[] amp = new double[half + 1];
        double[] phase = new double[half + 1];
        for (int h = 0; h <= half; h++) {
            double scale = h == 0 || h == half ? 1.0 / n : 2.0 / n;
            amp[h] = Math.hypot(re[h], im[h]) * scale;
            phase[h] = Math.atan2(im[h], re[h]);
        }
        return new Spectrum(amp, phase);
    }

    public static float[] synthesize(Spectrum s, int n) {
        int half = n / 2;
        double[] re = new double[n];
        double[] im = new double[n];
        for (int h = 0; h <= half && h < s.size(); h++) {
            double scale = h == 0 || h == half ? n : n / 2.0;
            re[h] = s.amp()[h] * scale * Math.cos(s.phase()[h]);
            im[h] = s.amp()[h] * scale * Math.sin(s.phase()[h]);
            if (h == 0 || h == half) {
                im[h] = 0; // real-valued at DC and Nyquist
            } else {
                re[n - h] = re[h];
                im[n - h] = -im[h];
            }
        }
        Fft.inverse(re, im);
        float[] out = new float[n];
        for (int i = 0; i < n; i++) out[i] = (float) re[i];
        return out;
    }

    /**
     * Sets one harmonic's amplitude in place, keeping its phase; a harmonic that was silent starts as a sine
     * (phase -pi/2), so drawing harmonics on an empty frame builds the familiar additive shapes.
     */
    public static void setHarmonic(float[] frame, int h, double amplitude) {
        Spectrum s = analyze(frame);
        if (h < 1 || h >= s.size()) return;
        if (s.amp()[h] < 1e-6) s.phase()[h] = -Math.PI / 2;
        s.amp()[h] = Math.max(0, amplitude);
        float[] out = synthesize(s, frame.length);
        System.arraycopy(out, 0, frame, 0, frame.length);
    }

    /**
     * Sets harmonics {@code lo} … {@code lo + amplitudes.length − 1} to these amplitudes in one pass (one analysis, one
     * synthesis), phases kept; a harmonic that was silent takes the saw's phase. Harmonics past the frame are skipped.
     */
    public static void setHarmonics(float[] frame, int lo, double[] amplitudes) {
        Spectrum s = analyze(frame);
        for (int i = 0; i < amplitudes.length; i++) {
            int h = lo + i;
            if (h < 1 || h >= s.size()) continue;
            if (s.amp()[h] < 1e-6) s.phase()[h] = -Math.PI / 2;
            s.amp()[h] = Math.max(0, amplitudes[i]);
        }
        float[] out = synthesize(s, frame.length);
        System.arraycopy(out, 0, frame, 0, frame.length);
    }
}
