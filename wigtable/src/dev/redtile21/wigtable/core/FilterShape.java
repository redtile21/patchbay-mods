package dev.redtile21.wigtable.core;

import static dev.redtile21.wigtable.core.Modifier.fmt;
import static dev.redtile21.wigtable.core.Modifier.p;

/**
 * Filter shapes, for Filter tables: each frame is a filter response, read the way EB WaveFilter 0.9.0 reads it
 * (docs/contracts.md, "WigTable ↔ EB WaveFilter"): the response at harmonic h is |X_h| · h, relative to the loudest,
 * over harmonics 1 to 1023, so a band-limited saw is flat and every frame is a saw played through the filter (as
 * oscillator filter tables are made, so the same frames work in an oscillator). Only the levels matter to WaveFilter's
 * default Min Phase; the frames take the saw's phases, which Table Phase plays as written. Pure arithmetic, no Bitwig
 * types; tools/py/crosscheck.py models each one.
 *
 * <p>Each shape is a response g(h) ≥ 0 over the harmonic number h (continuous, h = 1 the fundamental), scaled so its
 * loudest harmonic is 1. The frame is built from it ({@link #render}): harmonic h at g(h)/h with the saw's phase,
 * harmonics 1 to n/2 − 1, no DC, peak 0.98. Cutoffs and centres are harmonics on a log scale, amount a: 1024^a
 * (h 1 to h 1024, ten octaves); WaveFilter plays harmonic h at h/20 × its Cutoff, so at its default 1 kHz, a = 0.5
 * (h 32) is 1.6 kHz.
 */
public enum FilterShape implements Transform {

    /** Butterworth low-pass of order 2·Slope (−3 dB at the cutoff); Resonance multiplies its sharpest section's Q by 20^r. */
    LOW_PASS("Low Pass", cutoff(0.6), resonance(), slope()),
    /** The low-pass mirrored: w = c/h. */
    HIGH_PASS("High Pass", cutoff(0.4), resonance(), slope()),
    /** Second-order band-passes, {@code Slope} in series, Q from the width in octaves: Q = √(2^N)/(2^N − 1). */
    BAND_PASS("Band Pass", p("Centre", 0, 1, 0.5, FilterShape::harmonic), width(1.5), slope()),
    /** A second-order notch of width N octaves, mixed: 1 − Depth·(1 − notch). */
    NOTCH("Notch", p("Centre", 0, 1, 0.5, FilterShape::harmonic), width(1),
            p("Depth", 0, 1, 1, Modifier::percent)),
    /**
     * A harmonic comb: peaks every {@code Spacing} harmonics, moved by Offset (a fraction of the spacing),
     * ((1 + cos 2π(h/P − o))/2)^(1 + 15·Sharpness), mixed by Depth. Sweeping Offset moves the peaks like a phaser.
     */
    COMB("Comb", p("Spacing", 1, 32, 4, a -> fmt("every %.2f", a) + " · " + FilterGuides.freq(FilterGuides.hz(a))), p("Offset", 0, 1, 0, Modifier::percent),
            p("Sharpness", 0, 1, 0.3, Modifier::percent), p("Depth", 0, 1, 1, Modifier::percent)),
    /**
     * Five vowel formants (A E I O U, a bass voice), each a resonance 1/√(1 + ((f² − F²)/(f·B))²) at its level, where
     * f = h/20 × Cutoff (where WaveFilter plays harmonic h); Vowel blends between neighbouring vowels, Shift moves every
     * formant by octaves, Width scales the bandwidths. Cutoff is WaveFilter's Cutoff the vowels are placed for.
     */
    FORMANT("Formant", p("Vowel", 0, 4, 0, FilterShape::vowel), p("Shift", -1, 1, 0, a -> fmt("%+.2f oct", a)),
            p("Width", 0.5, 3, 1, Modifier::times), p("Cutoff", 250, 4000, 1000, FilterGuides::freq)),
    /** h^(dB/6.02): a straight line in dB per octave, through harmonic 1. */
    TILT("Tilt", p("Slope", -12, 12, -3, a -> fmt("%+.1f dB/oct", a)));

    public final String label;
    private final Param[] params;

    FilterShape(String label, Param... shapeParams) {
        this.label = label;
        this.params = shapeParams;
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

    /** Where a Sweep ends by default: a filter moving across the table (the start is {@link #defaults()}). */
    @Override
    public double[] sweepEnd() {
        double[] d = defaults();
        switch (this) {
            case LOW_PASS -> d[0] = 0.2;
            case HIGH_PASS -> d[0] = 0.85;
            case BAND_PASS, NOTCH -> d[0] = 0.85;
            case COMB -> d[1] = 1;
            case FORMANT -> d[0] = 4;
            case TILT -> d[0] = -12;
        }
        return d;
    }

    /** The frame for these amounts (the input frame is ignored: a filter shape replaces it). */
    @Override
    public float[] apply(float[] x, double... a) {
        return render(x.length, a);
    }

    /** One frame: a saw through the response, harmonics 1 to n/2 − 1, as the class comment describes. */
    public float[] render(int n, double... a) {
        double[] p = resolve(a);
        int top = n / 2 - 1;
        double[] g = response(top, p);
        double[] amp = new double[n / 2 + 1];
        double[] phase = new double[n / 2 + 1];
        for (int h = 1; h <= top; h++) {
            amp[h] = FilterGuides.levelFor(h, g[h]);
            phase[h] = -Math.PI / 2;
        }
        float[] f = Harmonics.synthesize(new Harmonics.Spectrum(amp, phase), n);
        float peak = FrameOps.peak(f);
        if (peak > 1e-12f) for (int i = 0; i < n; i++) f[i] = f[i] * 0.98f / peak;
        return f;
    }

    /** g(h) for h = 0..top (g[0] = 0), its loudest harmonic 1 (all 0 when it passes nothing). */
    public double[] response(int top, double... a) {
        double[] p = resolve(a);
        double[] g = new double[top + 1];
        for (int h = 1; h <= top; h++) g[h] = level(h, p);
        double max = 0;
        for (double v : g) max = Math.max(max, v);
        if (max > 0) for (int h = 1; h <= top; h++) g[h] /= max;
        return g;
    }

    private double level(double h, double[] p) {
        switch (this) {
            case LOW_PASS, HIGH_PASS -> {
                double c = harmonicOf(p[0]);
                double w = this == LOW_PASS ? h / c : c / h;
                int sections = (int) p[2];
                double g = 1;
                for (int k = 1; k <= sections; k++) { // Butterworth of order 2·sections; Resonance lifts the sharpest
                    double q = 1 / (2 * Math.sin((2 * k - 1) * Math.PI / (4 * sections)));
                    g *= section(w, k == 1 ? q * Math.pow(20, p[1]) : q);
                }
                return g;
            }
            case BAND_PASS -> {
                double w = h / harmonicOf(p[0]);
                double q = qOf(p[1]);
                double num = w / q;
                return Math.pow(num / Math.hypot(1 - w * w, num), (int) p[2]);
            }
            case NOTCH -> {
                double w = h / harmonicOf(p[0]);
                double q = qOf(p[1]);
                double notch = Math.abs(1 - w * w) / Math.hypot(1 - w * w, w / q);
                return 1 - p[2] * (1 - notch);
            }
            case COMB -> {
                double peak = Math.pow((1 + Math.cos(2 * Math.PI * (h / p[0] - p[1]))) / 2, 1 + 15 * p[2]);
                return 1 - p[3] * (1 - peak);
            }
            case FORMANT -> {
                return formant(FilterGuides.hz(h, p[3]), p[0], p[1], p[2]);
            }
            case TILT -> {
                return Math.pow(h, p[0] / (20 * Math.log10(2)));
            }
        }
        return 1;
    }

    /** One second-order low-pass section's gain at w = f/fc. */
    private static double section(double w, double q) {
        return 1 / Math.hypot(1 - w * w, w / q);
    }

    /** The top of the Cutoff and Centre scale: amount 1 is harmonic 1024 (ten octaves above harmonic 1). */
    public static final double SCALE_TOP = 1024;

    /** A cutoff or centre amount (0..1) as a harmonic: 1024^a. */
    public static double harmonicOf(double a) {
        return Math.pow(SCALE_TOP, a);
    }

    /** Q of a band N octaves wide (between its −3 dB points). */
    static double qOf(double octaves) {
        double r = Math.pow(2, octaves);
        return Math.sqrt(r) / (r - 1);
    }

    // Formants of a bass voice (Hz, dB, bandwidth Hz), five per vowel: the classic Csound formant table.
    private static final double[][] F = {
            {600, 1040, 2250, 2450, 2750}, {400, 1620, 2400, 2800, 3100}, {250, 1750, 2600, 3050, 3340},
            {400, 750, 2400, 2600, 2900}, {350, 600, 2400, 2675, 2950}};
    private static final double[][] DB = {
            {0, -7, -9, -9, -20}, {0, -12, -9, -12, -18}, {0, -30, -16, -22, -28},
            {0, -11, -21, -20, -40}, {0, -20, -32, -28, -36}};
    private static final double[][] BW = {
            {60, 70, 110, 120, 130}, {40, 80, 100, 120, 120}, {60, 90, 100, 120, 120},
            {40, 80, 100, 120, 120}, {40, 80, 100, 120, 120}};

    /** The vowel blend's response at f Hz: the sum of its five formants. */
    static double formant(double f, double vowel, double shiftOct, double width) {
        int v0 = (int) Math.max(0, Math.min(3, Math.floor(vowel)));
        double t = Math.max(0, Math.min(1, vowel - v0));
        double shift = Math.pow(2, shiftOct);
        double sum = 0;
        for (int i = 0; i < 5; i++) {
            double fc = (F[v0][i] + (F[v0 + 1][i] - F[v0][i]) * t) * shift;
            double db = DB[v0][i] + (DB[v0 + 1][i] - DB[v0][i]) * t;
            double bw = (BW[v0][i] + (BW[v0 + 1][i] - BW[v0][i]) * t) * width * shift;
            double u = (f * f - fc * fc) / (f * bw);
            sum += Math.pow(10, db / 20) / Math.sqrt(1 + u * u);
        }
        return sum;
    }

    private static Param cutoff(double reset) {
        return p("Cutoff", 0, 1, reset, FilterShape::harmonic);
    }

    private static Param resonance() {
        return p("Resonance", 0, 1, 0, Modifier::percent);
    }

    private static Param slope() {
        return new Param("Slope", 1, 4, 2, true, a -> fmt("%.0f dB/oct", 12 * Math.rint(a)));
    }

    private static Param width(double reset) {
        return p("Width", 0.1, 4, reset, a -> fmt("%.2f oct", a));
    }

    /** "h 32 · 1.6 kHz": the harmonic, and where WaveFilter plays it at its default Cutoff (1 kHz). */
    static String harmonic(double a) {
        double h = harmonicOf(a);
        return (h < 10 ? fmt("h %.1f", h) : fmt("h %.0f", h)) + " · " + FilterGuides.freq(FilterGuides.hz(h));
    }

    private static final String[] VOWELS = {"A", "E", "I", "O", "U"};

    static String vowel(double a) {
        int i = (int) Math.floor(a);
        double t = a - i;
        if (i >= 4 || t < 0.05) return VOWELS[Math.min(4, i)];
        if (t > 0.95) return VOWELS[i + 1];
        return VOWELS[i] + "→" + VOWELS[i + 1] + fmt(" %.0f%%", t * 100);
    }
}
