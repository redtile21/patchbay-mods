package dev.redtile21.wigtable.core;

import java.util.Locale;
import java.util.function.DoubleFunction;

/**
 * Frame modifiers: each takes a frame and one or two amounts and returns a new frame (the input is not changed).
 * At its default amounts every modifier leaves the frame as it is, except Band (a band-pass is never "open") and Align
 * (no amount: it is the operation). Pure arithmetic, no Bitwig types; tools/py/crosscheck.py has an independent NumPy
 * model of each one.
 *
 * <p>Conventions: t = i / n is the position in the cycle (0..1); phase modifiers read the frame at a warped position
 * φ(t) with cyclic Catmull-Rom interpolation; spectrum modifiers work on {@link Harmonics} (DC kept, harmonic n/2 is
 * Nyquist) and the ones marked "peak-matched" scale the result back to the input's peak.
 */
public enum Modifier implements Transform {

    // ----- Distort -----
    /** tanh soft clip, gain g = 20a, scaled by 1/tanh(g) so full scale stays full scale. */
    DRIVE(Category.DISTORT, "Drive", p("Drive", 0, 1, 0, Modifier::percent)),
    /** Clips at t = 1 − 0.99a, then scales by 1/t. */
    CLIP(Category.DISTORT, "Hard Clip", p("Amount", 0, 1, 0, Modifier::percent)),
    /** Gain 1 + 7a, then folds back into ±1 (reflects at the edges, as often as needed). */
    FOLD(Category.DISTORT, "Fold", p("Gain", 0, 1, 0, a -> times(1 + 7 * a))),
    /** Rounds to 2^(16 − 15a) levels over ±1 (16 bits down to 1). */
    CRUSH(Category.DISTORT, "Crush", p("Bits", 0, 1, 0, a -> fmt("%.1f bit", 16 - 15 * a))),
    /** Sample and hold to P = n·(2/n)^a points per cycle (n down to 2). */
    DECIMATE(Category.DISTORT, "Decimate", p("Amount", 0, 1, 0, Modifier::percent)),
    /** Negative half scaled by 1 − 2a: 0.5 removes it (half-wave), 1 flips it up (full-wave). */
    RECTIFY(Category.DISTORT, "Rectify", p("Amount", 0, 1, 0,
            a -> a <= 0.5 ? fmt("half %.0f%%", a * 200) : fmt("full %.0f%%", (a - 0.5) * 200))),

    // ----- Phase -----
    /** Hard sync: φ = frac(k·t), k from 1 to 8. */
    SYNC(Category.PHASE, "Sync", p("Ratio", 1, 8, 1, Modifier::times)),
    /** φ = t^p, p = 4^a: content pushed towards the end (a > 0) or the start (a < 0). */
    BEND(Category.PHASE, "Bend", p("Bend", -1, 1, 0, Modifier::signed)),
    /** Symmetric around the middle: u = 2t − 1, φ = ½ + ½·sign(u)·|u|^p, p = 4^a. */
    SQUEEZE(Category.PHASE, "Squeeze", p("Squeeze", -1, 1, 0, Modifier::signed)),
    /** The whole cycle in the first w = 1 − 0.95a of it, then the start value held (pulse-width style). */
    PUSH(Category.PHASE, "Push", p("Push", 0, 1, 0, Modifier::percent)),
    /** First half of the cycle in the first m = ½ + 0.45a, the second half in the rest (phase distortion). */
    ASYM(Category.PHASE, "Asym", p("Asym", -1, 1, 0, Modifier::signed)),
    /** Blends towards the frame whose second half mirrors its first. */
    MIRROR(Category.PHASE, "Mirror", p("Amount", 0, 1, 0, Modifier::percent)),
    /** Rotates the cycle: φ = frac(t + a). */
    SHIFT(Category.PHASE, "Shift", p("Shift", 0, 1, 0, a -> fmt("%.0f°", a * 360))),

    // ----- Level -----
    GAIN(Category.LEVEL, "Gain", p("Gain", -24, 24, 0, a -> fmt("%+.1f dB", a))),
    /** Adds a DC offset. */
    BIAS(Category.LEVEL, "Bias", p("Bias", -1, 1, 0, a -> fmt("%+.2f", a))),
    /** Fades in and out over f = a/2 of the cycle at each end (sin² ramps; 1 is a full Hann window). */
    WINDOW(Category.LEVEL, "Window", p("Amount", 0, 1, 0, Modifier::percent)),
    /** Ring modulation: x·((1 − a) + a·sin(2π·k·t)). */
    RING(Category.LEVEL, "Ring", p("Mix", 0, 1, 0, Modifier::percent), whole("Harmonic", 1, 32, 1)),
    /** At most d = 2·(2/n)^a per sample, around the cycle twice so the wrap settles. */
    SLEW(Category.LEVEL, "Slew", p("Amount", 0, 1, 0, Modifier::percent)),
    /** Adds a·r, r uniform in −1..1 from a seeded hash (the same seed gives the same noise). */
    NOISE(Category.LEVEL, "Noise", p("Amount", 0, 1, 0, Modifier::percent), whole("Seed", 1, 99, 1)),

    // ----- Spectrum -----
    /** Gain 1/√(1 + (h/c)^8), c = (n/2)^a; 1 is open. */
    LOWPASS(Category.SPECTRUM, "Low-pass", p("Cutoff", 0, 1, 1, Modifier::harmonicLabel)),
    /** Gain 1/√(1 + (c/h)^8), c = (n/2)^a − 1; 0 is open. */
    HIGHPASS(Category.SPECTRUM, "High-pass", p("Cutoff", 0, 1, 0, Modifier::harmonicLabel)),
    /** Gain exp(−½·(log2(h/c)/w)²), c = (n/2)^a, w octaves. */
    BAND(Category.SPECTRUM, "Band", p("Centre", 0, 1, 0.3, Modifier::harmonicLabel),
            p("Width", 0.25, 8, 2, a -> fmt("%.2f oct", a))),
    /** Gain h^a (±6 dB per octave), peak-matched. */
    TILT(Category.SPECTRUM, "Tilt", p("Tilt", -1, 1, 0, a -> fmt("%+.1f dB/oct", 6 * a))),
    /**
     * Evens out the harmonic levels: each level, in dB (floored at −60 dB below the loudest), becomes the Gaussian-
     * weighted mean of its neighbours over log2 distance, σ = Width/2 octaves (to ±3σ). Harmonics above the last one
     * within 100 dB of the loudest stay as they are; phases are kept, except that a harmonic that was silent takes
     * the Newman phase π(h − 1)²/last; peak-matched. Turns jagged, hand-drawn filter
     * frames into smooth responses.
     */
    SMOOTH(Category.SPECTRUM, "Smooth Levels", p("Width", 0, 1, 0, a -> fmt("%.2f oct", a))),
    /** Odd harmonics × min(1, 1 − a), even × min(1, 1 + a): −1 odd only, +1 even only. */
    ODD_EVEN(Category.SPECTRUM, "Odd/Even", p("Balance", -1, 1, 0,
            a -> Math.abs(a) < 0.005 ? "level" : a < 0 ? fmt("odd %.0f%%", -a * 100) : fmt("even %.0f%%", a * 100))),
    /** Harmonic h moves to round(h^(2^a)) (summed where several land together), peak-matched. */
    STRETCH(Category.SPECTRUM, "Stretch", p("Stretch", -1, 1, 0, Modifier::signed)),
    /** Rotates the cycle so its lowest harmonic starts as a rising sine (phase −π/2). */
    ALIGN(Category.SPECTRUM, "Phase Align"),
    /** Each harmonic's phase moves by a·π·r(h), same levels, peak-matched. */
    SCRAMBLE(Category.SPECTRUM, "Scramble", p("Amount", 0, 1, 0, Modifier::percent), whole("Seed", 1, 99, 1));

    public enum Category {
        DISTORT("Distort"), PHASE("Phase"), LEVEL("Level"), SPECTRUM("Spectrum");

        public final String label;

        Category(String label) {
            this.label = label;
        }
    }

    public final Category category;
    public final String label;
    private final Param[] params;

    Modifier(Category category, String label, Param... params) {
        this.category = category;
        this.label = label;
        this.params = params;
    }

    @Override
    public String label() {
        return label;
    }

    @Override
    public Param[] params() {
        return params.clone();
    }

    /** Only a modifier with no amount (Phase Align) shows before an amount moves; the rest start as "off". */
    @Override
    public boolean showsAtOnce() {
        return params.length == 0;
    }

    /** {@code x} modified; {@code a} holds the amounts in {@link #params()} order (missing ones: defaults). */
    @Override
    public float[] apply(float[] x, double... a) {
        double[] p = resolve(a);
        int n = x.length;
        double a0 = p.length > 0 ? p[0] : 0;
        double a1 = p.length > 1 ? p[1] : 0;
        float[] y = new float[n];
        switch (this) {
            case DRIVE -> {
                double g = 20 * a0;
                if (g < 1e-9) return x.clone();
                double norm = Math.tanh(g);
                for (int i = 0; i < n; i++) y[i] = (float) (Math.tanh(g * x[i]) / norm);
            }
            case CLIP -> {
                double t = 1 - 0.99 * a0;
                for (int i = 0; i < n; i++) y[i] = (float) (Math.max(-t, Math.min(t, x[i])) / t);
            }
            case FOLD -> {
                if (a0 <= 0) return x.clone();
                double g = 1 + 7 * a0;
                for (int i = 0; i < n; i++) y[i] = (float) fold(g * x[i]);
            }
            case CRUSH -> {
                if (a0 <= 0) return x.clone();
                double q = Math.pow(2, 16 - 15 * a0) / 2;
                for (int i = 0; i < n; i++) y[i] = (float) (Math.rint(x[i] * q) / q);
            }
            case DECIMATE -> {
                long pts = Math.max(2, Math.round(n * Math.pow(2.0 / n, a0)));
                for (int i = 0; i < n; i++) {
                    long k = (long) i * pts / n;
                    y[i] = x[(int) (k * n / pts)];
                }
            }
            case RECTIFY -> {
                for (int i = 0; i < n; i++) y[i] = (float) (x[i] < 0 ? x[i] * (1 - 2 * a0) : x[i]);
            }
            case SYNC -> {
                if (Math.abs(a0 - 1) < 1e-12) return x.clone();
                for (int i = 0; i < n; i++) y[i] = read(x, frac(a0 * i / n) * n);
            }
            case BEND -> {
                if (a0 == 0) return x.clone();
                double e = Math.pow(4, a0);
                for (int i = 0; i < n; i++) y[i] = read(x, Math.pow(i / (double) n, e) * n);
            }
            case SQUEEZE -> {
                if (a0 == 0) return x.clone();
                double e = Math.pow(4, a0);
                for (int i = 0; i < n; i++) {
                    double u = 2.0 * i / n - 1;
                    y[i] = read(x, (0.5 + 0.5 * Math.signum(u) * Math.pow(Math.abs(u), e)) * n);
                }
            }
            case PUSH -> {
                if (a0 <= 0) return x.clone();
                double w = 1 - 0.95 * a0;
                for (int i = 0; i < n; i++) {
                    double t = i / (double) n;
                    y[i] = t < w ? read(x, t / w * n) : x[0];
                }
            }
            case ASYM -> {
                if (a0 == 0) return x.clone();
                double m = 0.5 + 0.45 * a0;
                for (int i = 0; i < n; i++) {
                    double t = i / (double) n;
                    double ph = t < m ? 0.5 * t / m : 0.5 + 0.5 * (t - m) / (1 - m);
                    y[i] = read(x, ph * n);
                }
            }
            case MIRROR -> {
                for (int i = 0; i < n; i++) {
                    float m = i < n / 2 ? x[i] : x[(n - i) % n];
                    y[i] = (float) (x[i] + (m - x[i]) * a0);
                }
            }
            case SHIFT -> {
                if (a0 <= 0 || a0 >= 1) return x.clone();
                for (int i = 0; i < n; i++) y[i] = read(x, frac(i / (double) n + a0) * n);
            }
            case GAIN -> {
                double g = Math.pow(10, a0 / 20);
                for (int i = 0; i < n; i++) y[i] = (float) (x[i] * g);
            }
            case BIAS -> {
                for (int i = 0; i < n; i++) y[i] = (float) (x[i] + a0);
            }
            case WINDOW -> {
                if (a0 <= 0) return x.clone();
                double f = 0.5 * a0;
                for (int i = 0; i < n; i++) {
                    double t = i / (double) n;
                    double w = t < f ? sin2(Math.PI * t / (2 * f)) : t > 1 - f ? sin2(Math.PI * (1 - t) / (2 * f)) : 1;
                    y[i] = (float) (x[i] * w);
                }
            }
            case RING -> {
                for (int i = 0; i < n; i++) {
                    y[i] = (float) (x[i] * ((1 - a0) + a0 * Math.sin(2 * Math.PI * a1 * i / n)));
                }
            }
            case SLEW -> {
                if (a0 <= 0) return x.clone();
                double d = 2 * Math.pow(2.0 / n, a0);
                double prev = x[n - 1];
                for (int pass = 0; pass < 2; pass++) {
                    for (int i = 0; i < n; i++) {
                        prev += Math.max(-d, Math.min(d, x[i] - prev));
                        y[i] = (float) prev;
                    }
                }
            }
            case NOISE -> {
                for (int i = 0; i < n; i++) y[i] = (float) (x[i] + a0 * random((int) a1, i));
            }
            case LOWPASS, HIGHPASS, BAND, TILT, SMOOTH, ODD_EVEN, STRETCH, ALIGN, SCRAMBLE -> {
                return spectrum(x, a0, a1);
            }
        }
        return y;
    }

    private float[] spectrum(float[] x, double a0, double a1) {
        int n = x.length;
        int half = n / 2;
        if (this == LOWPASS && a0 >= 1 || this == HIGHPASS && a0 <= 0) return x.clone();
        Harmonics.Spectrum s = Harmonics.analyze(x);
        double[] amp = s.amp();
        double[] ph = s.phase();
        boolean match = false;
        switch (this) {
            case LOWPASS -> {
                double c = Math.pow(half, a0);
                for (int h = 1; h <= half; h++) amp[h] /= Math.sqrt(1 + Math.pow(h / c, 8));
            }
            case HIGHPASS -> {
                double c = Math.pow(half, a0) - 1;
                for (int h = 1; h <= half; h++) amp[h] /= Math.sqrt(1 + Math.pow(c / h, 8));
            }
            case BAND -> {
                double c = Math.pow(half, a0);
                for (int h = 1; h <= half; h++) {
                    double o = Math.log(h / c) / Math.log(2) / a1;
                    amp[h] *= Math.exp(-0.5 * o * o);
                }
            }
            case TILT -> {
                if (a0 == 0) return x.clone();
                for (int h = 1; h <= half; h++) amp[h] *= Math.pow(h, a0);
                match = true;
            }
            case SMOOTH -> {
                if (a0 <= 0) return x.clone();
                double loud = 0;
                for (int h = 1; h <= half; h++) loud = Math.max(loud, amp[h]);
                int last = 0;
                for (int h = 1; h <= half; h++) if (amp[h] > loud * 1e-5) last = h;
                if (last < 2) return x.clone();
                double floor = loud * 1e-3;
                double[] d = new double[last + 1];
                double[] lg = new double[last + 1];
                for (int h = 1; h <= last; h++) {
                    d[h] = 20 * Math.log10(Math.max(amp[h], floor));
                    lg[h] = Math.log(h) / Math.log(2);
                }
                double sigma = a0 / 2;
                double reach = 3 * sigma;
                for (int h = 1; h <= last; h++) {
                    int lo = Math.max(1, (int) Math.floor(h * Math.pow(2, -reach)));
                    int hi = Math.min(last, (int) Math.ceil(h * Math.pow(2, reach)));
                    double sw = 0;
                    double sd = 0;
                    for (int j = lo; j <= hi; j++) {
                        double o = (lg[j] - lg[h]) / sigma;
                        if (Math.abs(o) > 3) continue;
                        double w = Math.exp(-0.5 * o * o);
                        sw += w;
                        sd += w * d[j];
                    }
                    if (amp[h] <= loud * 1e-5) ph[h] = Math.PI * (h - 1) * (double) (h - 1) / last; // was silent
                    amp[h] = Math.pow(10, sd / sw / 20);
                }
                match = true;
            }
            case ODD_EVEN -> {
                double odd = Math.min(1, 1 - a0);
                double even = Math.min(1, 1 + a0);
                for (int h = 1; h <= half; h++) amp[h] *= h % 2 == 1 ? odd : even;
            }
            case STRETCH -> {
                if (a0 == 0) return x.clone();
                double e = Math.pow(2, a0);
                double[] re = new double[half + 1];
                double[] im = new double[half + 1];
                for (int h = 1; h <= half; h++) {
                    long to = Math.round(Math.pow(h, e));
                    if (to < 1 || to > half) continue;
                    re[(int) to] += amp[h] * Math.cos(ph[h]);
                    im[(int) to] += amp[h] * Math.sin(ph[h]);
                }
                for (int h = 1; h <= half; h++) {
                    amp[h] = Math.hypot(re[h], im[h]);
                    ph[h] = Math.atan2(im[h], re[h]);
                }
                match = true;
            }
            case ALIGN -> {
                int h0 = 0;
                double loudest = 0;
                for (int h = 1; h <= half; h++) loudest = Math.max(loudest, amp[h]);
                for (int h = 1; h <= half && h0 == 0; h++) if (amp[h] > loudest * 1e-3) h0 = h;
                if (h0 == 0) return x.clone();
                double shift = (-Math.PI / 2 - ph[h0]) / h0; // phase per harmonic: a rotation of the cycle
                for (int h = 1; h <= half; h++) ph[h] += h * shift;
            }
            case SCRAMBLE -> {
                if (a0 <= 0) return x.clone();
                for (int h = 1; h <= half; h++) ph[h] += a0 * Math.PI * random((int) a1, h);
                match = true;
            }
            default -> {
                return x.clone();
            }
        }
        float[] y = Harmonics.synthesize(s, n);
        if (match) {
            float before = FrameOps.peak(x);
            float after = FrameOps.peak(y);
            if (after > 1e-9f) for (int i = 0; i < n; i++) y[i] = y[i] * before / after;
        }
        return y;
    }

    // ----- helpers (mirrored in tools/py/crosscheck.py) -----

    /** Reflects {@code v} back into −1..1 as often as needed. */
    static double fold(double v) {
        double u = (v + 1) % 4;
        if (u < 0) u += 4;
        return u < 2 ? u - 1 : 3 - u;
    }

    /** The frame at a fractional sample position, cyclic, by Catmull-Rom interpolation (exact at whole positions). */
    static float read(float[] x, double pos) {
        int n = x.length;
        double fl = Math.floor(pos);
        double t = pos - fl;
        int i = (int) Math.floorMod((long) fl, (long) n);
        float p0 = x[(i - 1 + n) % n];
        float p1 = x[i];
        float p2 = x[(i + 1) % n];
        float p3 = x[(i + 2) % n];
        double v = p1 + 0.5 * t * (p2 - p0 + t * (2 * p0 - 5 * p1 + 4 * p2 - p3 + t * (3 * (p1 - p2) + p3 - p0)));
        return (float) v;
    }

    /** −1..1 from a 32-bit integer hash of (seed, i): the same everywhere, so a seed always gives the same noise. */
    static double random(int seed, int i) {
        int h = seed * 0x9E3779B1 + i * 0x85EBCA77;
        h ^= h >>> 15;
        h *= 0x2C1B3C6D;
        h ^= h >>> 12;
        h *= 0x297A2D39;
        h ^= h >>> 15;
        return (h & 0xFFFFFFFFL) / 2147483648.0 - 1;
    }

    static double frac(double v) {
        return v - Math.floor(v);
    }

    private static double sin2(double v) {
        double s = Math.sin(v);
        return s * s;
    }

    static Param p(String name, double min, double max, double reset, DoubleFunction<String> format) {
        return new Param(name, min, max, reset, false, format);
    }

    static Param whole(String name, double min, double max, double reset) {
        return new Param(name, min, max, reset, true, v -> String.valueOf((long) Math.rint(v)));
    }

    static String fmt(String f, double v) {
        return String.format(Locale.ROOT, f, v);
    }

    static String percent(double a) {
        return fmt("%.0f%%", a * 100);
    }

    static String signed(double a) {
        return fmt("%+.0f%%", a * 100);
    }

    static String times(double a) {
        return fmt("×%.2f", a);
    }

    /** A cutoff (0..1) as the harmonic it reaches in a 2048 frame: 1024^a. */
    private static String harmonicLabel(double a) {
        return fmt("h %.0f", Math.pow(1024, a));
    }
}
