package dev.redtile21.wigtable.core;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

/**
 * Offline tests for core/, run by run-tests.ps1. No test framework: each check prints PASS/FAIL and the runner exits
 * non-zero on any failure.
 *
 * <p>Args: [0] output folder for generated tables (read by tools/py/crosscheck.py), [1..] folders to scan for factory
 * .wt files. Factory files are only read, in place: never copied, modified or committed.
 */
public final class CoreTests {

    private static int failures;

    public static void main(String[] args) throws Exception {
        Path out = Paths.get(args.length > 0 ? args[0] : "build/test-out");
        Files.createDirectories(out);
        List<Path> roots = new ArrayList<>();
        for (int i = 1; i < args.length; i++) roots.add(Paths.get(args[i]));

        factoryRoundTrip(roots);
        synthetic(out);
        float32RoundTrip();
        rejectsBadFiles();
        frameOps();
        fftAndResample();
        shapes(out);
        model(out);
        harmonics();
        morph(out);
        processing(out);
        grid();
        smoothWidth();
        modifiers(out);
        waveforms(out);
        preview(out);
        frameCount();
        lfoTables(out);
        sidecar(out);
        appliedCopies(out);
        undoSharing();
        unknownWavLength();
        flacHeaders();
        fileNames();
        steps(out);
        curves(out);
        bitwigCurves(out);
        saveNames(out);
        wavFrameSizes(out);
        editorOptions();
        wavImport(out);
        keyframeModel(out);
        saveFormats(out);
        filterShapes(out);
        shaperShapes(out);
        tableModes(out);

        System.out.println(failures == 0 ? "CORE_TESTS_OK" : "CORE_TESTS_FAILED " + failures);
        System.exit(failures == 0 ? 0 : 1);
    }

    private static void grid() {
        check(Grid.snapX(0.49, 16) == 0.5 && Grid.snapX(-0.2, 16) == 0 && Grid.snapX(1.3, 16) == 1,
                "snap X: nearest line, clamped to the cycle");
        check(Math.abs(Grid.snapX(0.34, 3) - 1.0 / 3) < 1e-12, "snap X: triplet lines");
        check(Grid.snapY(0.3, 8, 1) == 0.25 && Grid.snapY(-1.4, 8, 1) == -1 && Grid.snapY(0.99, 8, 1) == 1,
                "snap Y: nearest row, clamped to the view");
        check(Math.abs(Grid.snapY(0.6, 8, 2) - 0.5) < 1e-12, "snap Y: rows split a zoomed-out view (range 2)");
        check(Math.abs(Grid.snapY(0.1, 3, 1) - 1.0 / 3) < 1e-12, "snap Y: odd rows have no centre line");
        check(Grid.snapLevel(0.62, 4) == 0.5 && Grid.snapLevel(2, 4) == 1, "snap level: rows from 0 to 1");
        check(Grid.majorEvery(16) == 4 && Grid.majorEvery(12) == 3 && Grid.majorEvery(6) == 2
                && Grid.majorEvery(3) == 0 && Grid.majorEvery(4) == 0 && Grid.majorEvery(2) == 0,
                "major lines on quarters, thirds or halves");
        check(Grid.yLabel(1).equals("+1") && Grid.yLabel(-0.25).equals("-0.25") && Grid.yLabel(1e-9).equals("0")
                && Grid.yLabel(0.5).equals("+0.5") && Grid.yLabel(Grid.yValue(1, 3, 1)).equals("+0.33"),
                "Y labels: signed, short");
        check(Grid.valid(24, Grid.X_DIVISIONS, 16) == 24 && Grid.valid(5, Grid.X_DIVISIONS, 16) == 16,
                "stored grid values are checked against the offered ones");
    }

    private static void smoothWidth() {
        EditorModel m = new EditorModel();
        m.newTable(FrameOps.Shape.SQUARE, 1024, 2);
        float[] before = m.selectedFrame().clone();
        m.process(EditorModel.Process.SMOOTH, false, 4);
        double narrow = Harmonics.analyze(m.selectedFrame()).amp()[15];
        m.undo();
        check(Arrays.equals(before, m.selectedFrame()), "smooth with a width undoes");
        m.process(EditorModel.Process.SMOOTH, false, 32);
        double wide = Harmonics.analyze(m.selectedFrame()).amp()[15];
        double orig = Harmonics.analyze(before).amp()[15];
        double expectWide = orig * Math.exp(-0.5 * Math.pow(15 / 32.0, 2));
        check(narrow < wide * 0.01 && Math.abs(wide - expectWide) < 1e-4,
                "smooth width: narrow cuts harmonic 15, wide keeps exp(-0.5(15/32)^2) of it (" + wide + ")");
    }

    /** A test frame with several harmonics, a phase offset and no symmetry. */
    private static float[] testFrame(int n) {
        float[] x = new float[n];
        for (int i = 0; i < n; i++) {
            double t = i / (double) n;
            x[i] = (float) (0.6 * Math.sin(2 * Math.PI * t) + 0.3 * Math.sin(2 * Math.PI * 3 * t + 0.5)
                    + 0.2 * Math.cos(2 * Math.PI * 7 * t));
        }
        return x;
    }

    private static double maxDiff(float[] a, float[] b) {
        double d = 0;
        for (int i = 0; i < a.length; i++) d = Math.max(d, Math.abs(a[i] - b[i]));
        return d;
    }

    private static void modifiers(Path out) throws IOException {
        int n = 1024;
        float[] x = testFrame(n);
        // At their defaults, modifiers leave the frame alone (Band and Align have no "off").
        StringBuilder notIdentity = new StringBuilder();
        boolean finite = true;
        boolean fresh = true;
        for (Modifier m : Modifier.values()) {
            if (m != Modifier.BAND && m != Modifier.ALIGN && maxDiff(m.apply(x, m.defaults()), x) > 1e-5) {
                notIdentity.append(m).append(' ');
            }
            Transform.Param[] ps = m.params();
            for (int k = 0; k < ps.length; k++) {
                for (double v : new double[] {ps[k].min(), ps[k].max()}) {
                    double[] a = m.defaults();
                    a[k] = v;
                    for (float s : m.apply(x, a)) finite &= Float.isFinite(s);
                }
            }
            fresh &= m.apply(x, m.defaults()) != x;
        }
        check(notIdentity.length() == 0, "default amounts change nothing (" + notIdentity + ")");
        check(finite, "no NaN or infinity at any amount's ends");
        check(fresh, "modifiers return a new frame, never the input");

        float[] full = new float[n];
        Arrays.fill(full, 1f);
        check(Math.abs(Modifier.DRIVE.apply(full, 0.7)[0] - 1) < 1e-6, "drive keeps full scale at full scale");
        check(Math.abs(Modifier.CLIP.apply(new float[] {0.5f, -0.9f}, 0.5)[1] + 1) < 1e-6,
                "hard clip: past the threshold is full scale");
        check(Math.abs(Modifier.fold(1.5) - 0.5) < 1e-12 && Math.abs(Modifier.fold(-3.2) - 0.8) < 1e-12
                && Math.abs(Modifier.fold(0.3) - 0.3) < 1e-12, "fold reflects at +/-1");
        boolean three = true;
        for (float v : Modifier.CRUSH.apply(x, 1)) three &= v == -1 || v == 0 || v == 1;
        check(three, "crush at full: three levels (-1, 0, 1)");
        float[] dec = Modifier.DECIMATE.apply(x, 1);
        check(dec[0] == x[0] && dec[n / 2 - 1] == x[0] && dec[n / 2] == x[n / 2] && dec[n - 1] == x[n / 2],
                "decimate at full: two held points");
        float[] rect = Modifier.RECTIFY.apply(x, 1);
        boolean abs = true;
        for (int i = 0; i < n; i++) abs &= rect[i] == Math.abs(x[i]);
        check(abs, "rectify at full is |x|");
        float[] sync = Modifier.SYNC.apply(x, 2);
        boolean twice = true;
        for (int i = 0; i < n; i++) twice &= Math.abs(sync[i] - x[(2 * i) % n]) < 1e-6;
        check(twice, "sync x2 plays the cycle twice");
        float[] shifted = Modifier.SHIFT.apply(x, 0.25);
        boolean rotated = true;
        for (int i = 0; i < n; i++) rotated &= Math.abs(shifted[i] - x[(i + n / 4) % n]) < 1e-6;
        check(rotated, "shift by a quarter rotates exactly");
        boolean ends = true;
        for (Modifier m : new Modifier[] {Modifier.BEND, Modifier.SQUEEZE, Modifier.ASYM, Modifier.PUSH}) {
            for (double a : new double[] {m.params()[0].min(), m.params()[0].max()}) ends &= m.apply(x, a)[0] == x[0];
        }
        check(ends, "phase warps keep the cycle's start");
        float[] sawFrame = FrameOps.shape(FrameOps.Shape.SAW, n);
        Harmonics.Spectrum saw = Harmonics.analyze(sawFrame);
        Harmonics.Spectrum oddOnly = Harmonics.analyze(Modifier.ODD_EVEN.apply(sawFrame, -1));
        check(oddOnly.amp()[2] < 1e-6 && Math.abs(oddOnly.amp()[3] - saw.amp()[3]) < 1e-6,
                "odd/even at -1: odd harmonics only");
        Harmonics.Spectrum low = Harmonics.analyze(Modifier.LOWPASS.apply(sawFrame, 0.5));
        check(low.amp()[100] < saw.amp()[100] * 3e-3 && low.amp()[10] > saw.amp()[10] * 0.99,
                "low-pass at h 22 (24 dB/oct): keeps h 10, h 100 down 50 dB");
        Harmonics.Spectrum aligned = Harmonics.analyze(Modifier.ALIGN.apply(x));
        Harmonics.Spectrum orig = Harmonics.analyze(x);
        check(Math.abs(aligned.phase()[1] + Math.PI / 2) < 1e-4 && Math.abs(aligned.amp()[3] - orig.amp()[3]) < 1e-5,
                "phase align: harmonic 1 starts as a sine, levels kept");
        float[] scr = Modifier.SCRAMBLE.apply(x, 1, 7);
        check(Arrays.equals(scr, Modifier.SCRAMBLE.apply(x, 1, 7)) && !Arrays.equals(scr, Modifier.SCRAMBLE.apply(x, 1, 8))
                && Math.abs(FrameOps.peak(scr) - FrameOps.peak(x)) < 1e-5, "scramble: seeded, peak-matched");
        double[] mid = Modifier.RING.between(new double[] {0, 1}, new double[] {1, 4}, 0.5);
        check(mid[0] == 0.5 && mid[1] == 2, "sweep: amounts in between, whole ones rounded");

        // Fixed cases for the NumPy model: frame 0 is the input, frame k+1 is case k (listed in the .txt).
        Object[][] cases = {
                {Modifier.DRIVE, 0.6}, {Modifier.CLIP, 0.4}, {Modifier.FOLD, 0.5}, {Modifier.CRUSH, 0.8},
                {Modifier.DECIMATE, 0.6}, {Modifier.RECTIFY, 0.75}, {Modifier.SYNC, 2.7}, {Modifier.BEND, 0.6},
                {Modifier.SQUEEZE, -0.5}, {Modifier.PUSH, 0.5}, {Modifier.ASYM, 0.7}, {Modifier.MIRROR, 0.8},
                {Modifier.SHIFT, 0.3}, {Modifier.GAIN, -6.0}, {Modifier.BIAS, 0.2}, {Modifier.WINDOW, 0.5},
                {Modifier.RING, 0.7, 5.0}, {Modifier.SLEW, 0.7}, {Modifier.NOISE, 0.3, 4.0}, {Modifier.LOWPASS, 0.4},
                {Modifier.HIGHPASS, 0.3}, {Modifier.BAND, 0.3, 1.0}, {Modifier.TILT, -0.5}, {Modifier.SMOOTH, 0.6}, {Modifier.ODD_EVEN, 0.4},
                {Modifier.STRETCH, 0.5}, {Modifier.ALIGN}, {Modifier.SCRAMBLE, 0.8, 3.0},
        };
        List<float[]> frames = new ArrayList<>();
        frames.add(x);
        StringBuilder list = new StringBuilder();
        for (Object[] c : cases) {
            Modifier m = (Modifier) c[0];
            double[] a = new double[c.length - 1];
            for (int i = 1; i < c.length; i++) a[i - 1] = (Double) c[i];
            frames.add(m.apply(x, a));
            list.append(m.name());
            for (double v : a) list.append(' ').append(v);
            list.append('\n');
        }
        Wavetable w = new Wavetable(n, frames);
        w.format = Wavetable.SampleFormat.FLOAT32;
        Files.write(out.resolve("modifiers-1024.wt"), WtCodec.encode(w));
        Files.writeString(out.resolve("modifiers-1024.txt"), list.toString());
    }

    private static void waveforms(Path out) throws IOException {
        int n = 1024;
        float[] x = testFrame(n);
        boolean finite = true;
        boolean level = true;
        boolean noDc = true;
        boolean inRange = true;
        StringBuilder bad = new StringBuilder();
        for (Waveform w : Waveform.values()) {
            Transform.Param[] ps = w.params();
            check(ps[ps.length - 1].name().equals("Mix") && ps[ps.length - 1].reset() == 1, w + ": last amount is Mix, at full");
            for (int k = 0; k < ps.length - 1; k++) {
                for (double v : new double[] {ps[k].min(), ps[k].reset(), ps[k].max()}) {
                    double[] a = w.defaults();
                    a[k] = v;
                    float[] f = w.apply(x, a);
                    for (float s : f) finite &= Float.isFinite(s);
                    if (Math.abs(FrameOps.peak(f) - 0.98) > 1e-5) {
                        level = false;
                        bad.append(w).append(' ').append(v).append(' ');
                    }
                    double mean = 0;
                    for (float s : f) mean += s;
                    noDc &= Math.abs(mean / n) < 1e-5;
                    for (float s : w.render(n, true, a)) inRange &= s >= -1 && s <= 1;
                }
            }
            if (ps.length == 1) {
                float[] f = w.apply(x);
                for (float s : f) finite &= Float.isFinite(s);
                if (Math.abs(FrameOps.peak(f) - 0.98) > 1e-5) {
                    level = false;
                    bad.append(w).append(' ');
                }
                for (float s : w.render(n, true)) inRange &= s >= -1 && s <= 1;
            }
        }
        check(finite, "shapes: finite at every amount's ends");
        check(level, "band-limited shapes peak at 0.98 (" + bad + ")");
        check(noDc, "band-limited shapes have no DC");
        check(inRange, "exact shapes stay in -1..1");

        check(maxDiff(Waveform.SAW_UP.apply(x), FrameOps.shape(FrameOps.Shape.SAW, n)) < 1e-6
                && maxDiff(Waveform.SQUARE.apply(x), FrameOps.shape(FrameOps.Shape.SQUARE, n)) < 1e-6,
                "saw and square are the basic shapes' series");
        float[] ramp = Waveform.RAMP.apply(x, 0);
        float[] saw = FrameOps.shape(FrameOps.Shape.SAW, n);
        double rampDev = 0;
        for (int i = 0; i < n; i++) rampDev = Math.max(rampDev, Math.abs(ramp[i] - saw[(i + n / 2) % n]));
        check(rampDev < 1e-5, "a straight ramp is the saw series half a cycle on (max dev " + rampDev + ")");
        float[] stairs2 = Waveform.STAIRS.apply(x, 2);
        float[] square = FrameOps.shape(FrameOps.Shape.SQUARE, n);
        double stairsDev = 0;
        for (int i = 0; i < n; i++) stairsDev = Math.max(stairsDev, Math.abs(stairs2[i] + square[i]));
        check(stairsDev < 1e-5, "two stairs are an upside-down square (max dev " + stairsDev + ")");
        float[] trap = Waveform.TRAPEZOID.apply(x, 1);
        check(maxDiff(trap, FrameOps.shape(FrameOps.Shape.TRIANGLE, n)) < 1e-5, "a trapezoid at full slope is the triangle");
        Harmonics.Spectrum ps = Harmonics.analyze(Waveform.PULSE.apply(x, 0.5));
        check(ps.amp()[2] < 1e-4 * ps.amp()[1] && Math.abs(ps.amp()[3] * 3 - ps.amp()[1]) < 2e-3 * ps.amp()[1],
                "a 50% pulse is a square: no even harmonics, h3 at 1/3");

        float[] pulse = Waveform.PULSE.render(8, true, 0.25);
        check(pulse[0] == 1 && pulse[1] == 1 && pulse[2] == -1 && pulse[7] == -1, "exact pulse: high for its width");
        float[] stairs = Waveform.STAIRS.render(8, true, 4);
        check(stairs[0] == -1 && Math.abs(stairs[2] + 1 / 3f) < 1e-6 && Math.abs(stairs[5] - 1 / 3f) < 1e-6
                && stairs[7] == 1, "exact stairs: equal steps from -1 to 1");
        check(Waveform.STAIRS.render(8, true, 4.4)[7] == 1 && Waveform.STAIRS.resolve(4.6)[0] == 5,
                "whole amounts round");
        check(Arrays.equals(Waveform.RANDOM_STEPS.apply(x, 8, 3), Waveform.RANDOM_STEPS.apply(x, 8, 3))
                && !Arrays.equals(Waveform.RANDOM_STEPS.apply(x, 8, 3), Waveform.RANDOM_STEPS.apply(x, 8, 4)),
                "random steps: seeded");
        check(Arrays.equals(Waveform.TRIANGLE.apply(x, 0), x), "mix 0 keeps the frame");
        float[] half = Waveform.SINE.apply(x, 0.5);
        float[] sine = Waveform.SINE.apply(x);
        check(Math.abs(half[100] - (x[100] + sine[100]) / 2) < 1e-6, "mix 0.5 is halfway from the frame to the shape");
        float[] r1 = Waveform.TRAPEZOID.render(n, false, 0.3);
        r1[0] = 99;
        check(Waveform.TRAPEZOID.render(n, false, 0.3)[0] != 99, "the shape cache hands out copies");
        Harmonics.Spectrum odd = Harmonics.analyze(Waveform.ODD.apply(x, 3));
        check(odd.amp()[7] < 1e-6 && odd.amp()[5] > 0.1 * odd.amp()[1] && odd.amp()[2] < 1e-6,
                "odd harmonics: the first N odd ones only");

        // In the model: a pulse-width sweep from this frame is a PWM table, one Undo step.
        EditorModel m = new EditorModel();
        m.newTable(FrameOps.Shape.SINE, 256, 5);
        m.select(2);
        m.preview(Waveform.PULSE, new double[] {0.1, 1}, new double[] {0.9, 1}, EditorModel.Scope.SWEEP, false);
        check(Arrays.equals(m.table().frame(0), Waveform.PULSE.apply(new float[256], 0.1))
                && Arrays.equals(m.table().frame(4), Waveform.PULSE.apply(new float[256], 0.9))
                && Arrays.equals(m.table().frame(2), Waveform.PULSE.apply(new float[256], 0.5)),
                "pulse sweep: width 10% on the first frame, 90% on the last");
        m.applyPreview();
        m.undo();
        check(!m.canUndo() && Arrays.equals(m.table().frame(0), FrameOps.shape(FrameOps.Shape.SINE, 256)),
                "a shape is one Undo step");

        // Fixed cases for the NumPy model: frame 0 is the input, frame k+1 is case k (listed in the .txt).
        Object[][] cases = {
                {Waveform.SINE}, {Waveform.TRIANGLE}, {Waveform.SAW_UP}, {Waveform.SAW_DOWN}, {Waveform.SQUARE},
                {Waveform.PULSE, 0.2}, {Waveform.PULSE, 0.73}, {Waveform.TRAPEZOID, 0.35}, {Waveform.HALF_SINE},
                {Waveform.HUMP}, {Waveform.RAMP, 0.6}, {Waveform.RAMP, -0.4}, {Waveform.PARABOLA},
                {Waveform.STAIRS, 5.0}, {Waveform.RANDOM_STEPS, 6.0, 9.0}, {Waveform.NOISE, 4.0},
                {Waveform.ODD, 5.0}, {Waveform.SOFT, 12.0}, {Waveform.ORGAN}, {Waveform.PULSE, 0.3, 0.4},
        };
        List<float[]> frames = new ArrayList<>();
        frames.add(x);
        StringBuilder list = new StringBuilder();
        for (Object[] c : cases) {
            Waveform w = (Waveform) c[0];
            double[] a = new double[c.length - 1];
            for (int i = 1; i < c.length; i++) a[i - 1] = (Double) c[i];
            frames.add(w.apply(x, a));
            list.append(w.name());
            for (double v : w.resolve(a)) list.append(' ').append(v);
            list.append('\n');
        }
        Wavetable w = new Wavetable(n, frames);
        w.format = Wavetable.SampleFormat.FLOAT32;
        Files.write(out.resolve("waveforms-1024.wt"), WtCodec.encode(w));
        Files.writeString(out.resolve("waveforms-1024.txt"), list.toString());
    }

    private static void frameCount() {
        EditorModel m = new EditorModel();
        m.newTable(FrameOps.Shape.SAW, 256, 4);
        m.select(3);
        m.process(EditorModel.Process.INVERT, false); // frame 4 differs from the rest
        float[] last = m.table().frame(3).clone();
        float[] first = m.table().frame(0).clone();
        m.select(2);
        m.toggleKeyframe();
        check(m.setFrameCount(7, false) && m.table().frameCount() == 7 && Arrays.equals(m.table().frame(6), last)
                && Arrays.equals(m.table().frame(4), last) && m.isKeyframe(2), "more frames: copies of the last one, keys stay");
        m.undo();
        check(m.table().frameCount() == 4 && !m.setFrameCount(4, false), "a new frame count is one Undo step; the same count does nothing");
        check(m.setFrameCount(2, false) && m.table().frameCount() == 2 && m.keyframes().isEmpty() && m.selected() == 1,
                "fewer frames: cut from the end, key frames past it dropped");
        m.undo();

        // Stretch 4 -> 7: frame i reads position i/2, so even frames are the old frames, odd ones halfway blends.
        m.select(2);
        m.toggleKeyframe(); // frame 3 (index 2) off again
        m.select(3);
        m.toggleKeyframe(); // key on the last frame
        m.setMorphMode(Morph.Mode.CROSSFADE);
        check(m.setFrameCount(7, true) && Arrays.equals(m.table().frame(6), last) && Arrays.equals(m.table().frame(0), first)
                && Math.abs(m.table().frame(5)[10] - (first[10] + last[10]) / 2) < 1e-6
                && m.isKeyframe(6) && m.keyframes().size() == 1, "stretch: the evolution spread out, the key frame moved with it");
        m.undo();
        check(m.setFrameCount(1, true) && m.table().frameCount() == 1 && Arrays.equals(m.table().frame(0), first),
                "stretch to one frame keeps the first");
    }

    private static void lfoTables(Path out) throws IOException {
        check(Grid.lfoLabel(-1).equals("0") && Grid.lfoLabel(0).equals("0.5") && Grid.lfoLabel(1).equals("1")
                && Grid.lfoLabel(-0.5).equals("0.25"), "LFO labels: 0..1");
        Sidecar.Data d = Sidecar.fromJson(Sidecar.toJson(new Sidecar.Data(new java.util.TreeSet<>(), Morph.Mode.CROSSFADE, true)));
        check(d.lfo() && d.mode() == Morph.Mode.CROSSFADE && !Sidecar.fromJson("{}").lfo(), "sidecar keeps the table mode");

        EditorModel m = new EditorModel();
        m.newTable(FrameOps.Shape.SINE, 2048, 3);
        m.setTableMode(EditorModel.TableMode.LFO);
        check(m.lfo() && m.dirty() && m.morphMode() == Morph.Mode.CROSSFADE
                && m.table().format == Wavetable.SampleFormat.FLOAT32, "LFO table: crossfade morph, 32-bit float");

        m.select(0);
        m.preview(Waveform.STAIRS, new double[] {4, 1}, new double[] {4, 1}, EditorModel.Scope.FRAME, false);
        m.applyPreview();
        float[] stairs = m.table().frame(0).clone();
        boolean exact = true;
        for (int i = 0; i < 2048; i++) exact &= stairs[i] == (float) (-1 + 2.0 * (i / 512) / 3);
        check(exact, "LFO shapes are exact: four flat steps at 0, 1/3, 2/3, 1");
        m.select(2);
        m.preview(Waveform.PULSE, new double[] {0.25, 1}, new double[] {0.25, 1}, EditorModel.Scope.FRAME, false);
        m.applyPreview();
        float[] pulse = m.table().frame(2);
        check(pulse[0] == 1 && pulse[511] == 1 && pulse[512] == -1 && pulse[2047] == -1, "LFO pulse: exactly 1 then 0");

        m.select(0);
        m.toggleKeyframe();
        m.select(2);
        m.toggleKeyframe();
        m.morph();
        boolean blend = true;
        for (int i = 0; i < 2048; i++) blend &= Math.abs(m.table().frame(1)[i] - (stairs[i] + pulse[i]) / 2) < 1e-6;
        check(blend, "LFO morph: the frame between two key frames is their crossfade");
        Path f = out.resolve("lfo-steps.wt");
        m.saveTo(f.toFile());
        EditorModel back = new EditorModel();
        back.open(f.toFile(), false);
        check(back.lfo() && back.keyframes().size() == 2 && Arrays.equals(back.table().frame(0), stairs),
                "an LFO table reopens as one, exactly (sidecar + float)");

        back.setFrameSize(256);
        boolean held = true;
        for (int i = 0; i < 256; i++) held &= back.table().frame(0)[i] == stairs[i * 8];
        back.setFrameSize(2048);
        check(held && Arrays.equals(back.table().frame(0), stairs), "LFO resize works in time: steps survive 2048 -> 256 -> 2048");
        back.process(EditorModel.Process.INVERT, true);
        for (float[] fr : back.table().frames()) for (int i = 0; i < fr.length; i++) fr[i] = fr[i] * 0.3f + 0.1f;
        back.normalizeTable();
        float lo = 1;
        float hi = -1;
        for (float[] fr : back.table().frames()) for (float v : fr) {
            lo = Math.min(lo, v);
            hi = Math.max(hi, v);
        }
        check(Math.abs(lo + 1) < 1e-6 && Math.abs(hi - 1) < 1e-6, "LFO normalize fills 0..1");

        EditorModel audio = new EditorModel();
        audio.newTable(FrameOps.Shape.SAW, 256, 2);
        Path a = out.resolve("audio-plain.wt");
        Files.deleteIfExists(Sidecar.fileFor(a.toFile()).toPath());
        audio.saveTo(a.toFile());
        check(!Sidecar.fileFor(a.toFile()).exists(), "an audio table without key frames needs no sidecar");
    }

    private static void preview(Path out) throws IOException {
        EditorModel m = new EditorModel();
        m.newTable(FrameOps.Shape.SAW, 256, 5);
        m.saveTo(out.resolve("preview-test.wt").toFile());
        m.select(2);
        List<float[]> before = new ArrayList<>();
        for (float[] f : m.table().frames()) before.add(f.clone());
        double half = Math.pow(10, -6 / 20.0);

        m.preview(Modifier.GAIN, new double[] {-6}, new double[] {0}, EditorModel.Scope.FRAME, false);
        check(m.previewing() && m.dirty() && Math.abs(m.table().frame(2)[10] - before.get(2)[10] * half) < 1e-6
                && Arrays.equals(m.table().frame(1), before.get(1)), "preview: only the selected frame changes");
        m.preview(Modifier.GAIN, new double[] {-12}, new double[] {0}, EditorModel.Scope.FRAME, false);
        check(Math.abs(m.table().frame(2)[10] - before.get(2)[10] * Math.pow(10, -12 / 20.0)) < 1e-6,
                "a new amount replaces the preview (no stacking)");
        m.cancelPreview();
        boolean same = true;
        for (int i = 0; i < 5; i++) same &= Arrays.equals(m.table().frame(i), before.get(i));
        check(same && !m.dirty() && !m.previewing() && !m.canUndo(), "cancel: table, unsaved mark and Undo as before");

        m.preview(Modifier.GAIN, new double[] {0}, new double[] {-6}, EditorModel.Scope.SWEEP, false);
        check(Arrays.equals(m.table().frame(0), before.get(0))
                && Math.abs(m.table().frame(4)[10] - before.get(4)[10] * half) < 1e-6, "sweep: start amount on the first frame, end on the last");
        check(m.applyPreview() && !m.previewing() && m.canUndo(), "apply keeps it");
        m.undo();
        same = true;
        for (int i = 0; i < 5; i++) same &= Arrays.equals(m.table().frame(i), before.get(i));
        check(same && !m.canUndo(), "an applied modifier is one Undo step");

        m.select(1);
        m.preview(Modifier.BIAS, new double[] {0}, new double[] {0}, EditorModel.Scope.ALL, true);
        boolean copies = true;
        for (int i = 0; i < 5; i++) copies &= Arrays.equals(m.table().frame(i), before.get(1));
        check(copies, "from this frame: every frame starts as the selected one");
        m.undo();
        check(!m.previewing() && Arrays.equals(m.table().frame(3), before.get(3)), "Undo while previewing cancels it");

        m.preview(Modifier.GAIN, new double[] {-6}, new double[] {0}, EditorModel.Scope.FRAME, false);
        m.select(3);
        check(!m.previewing() && Math.abs(m.table().frame(1)[10] - before.get(1)[10] * half) < 1e-6,
                "picking another frame applies the preview");
    }

    private static void check(boolean ok, String what) {
        if (!ok) failures++;
        System.out.println((ok ? "PASS " : "FAIL ") + what);
    }

    /** Every factory table decodes and encodes back to identical bytes. */
    private static void factoryRoundTrip(List<Path> roots) throws IOException {
        List<Path> files = new ArrayList<>();
        for (Path r : roots) {
            if (!Files.isDirectory(r)) continue;
            try (Stream<Path> s = Files.walk(r)) {
                s.filter(p -> p.toString().toLowerCase().endsWith(".wt")).forEach(files::add);
            }
        }
        int ok = 0;
        int[] formats = new int[Wavetable.SampleFormat.values().length];
        for (Path f : files) {
            byte[] orig = Files.readAllBytes(f);
            try {
                Wavetable w = WtCodec.decode(orig);
                formats[w.format.ordinal()]++;
                if (Arrays.equals(orig, WtCodec.encode(w))) ok++;
                else System.out.println("  differs: " + f.getFileName());
            } catch (IOException e) {
                System.out.println("  unreadable: " + f.getFileName() + ": " + e.getMessage());
            }
        }
        check(!files.isEmpty(), "found factory .wt files to test (" + files.size() + ")");
        check(ok == files.size(), "factory byte-identical round trip " + ok + "/" + files.size()
                + " (int16 full " + formats[0] + ", int16 15-bit " + formats[1] + ", float32 " + formats[2] + ")");
    }

    /** Writes a generated table for the Python cross-check and reads it back. */
    private static void synthetic(Path out) throws IOException {
        Wavetable w = FrameOps.sineToSaw(2048, 64);
        Path f = out.resolve("sine-to-saw-2048x64.wt");
        WtCodec.write(w, f);
        Wavetable r = WtCodec.read(f);
        check(r.frameSize() == 2048 && r.frameCount() == 64, "synthetic header 2048 x 64");
        check(r.format == Wavetable.SampleFormat.INT16_FULL, "new tables are int16 full range (flags 0x0C)");
        check(Files.size(f) == 12 + 2048L * 64 * 2, "synthetic file size");
        float maxErr = 0;
        for (int k = 0; k < 64; k++) {
            for (int i = 0; i < 2048; i++) maxErr = Math.max(maxErr, Math.abs(w.frame(k)[i] - r.frame(k)[i]));
        }
        check(maxErr <= 0.5f / 32768f + 1e-7f, "int16 quantisation error <= half an LSB (" + maxErr + ")");
        float pk = 0;
        for (float[] fr : r.frames()) pk = Math.max(pk, FrameOps.peak(fr));
        check(Math.abs(pk - 0.98f) < 1e-3f, "table peak normalised to 0.98 (" + pk + ")");
    }

    private static void float32RoundTrip() throws IOException {
        Wavetable w = FrameOps.sineToSaw(256, 5);
        w.format = Wavetable.SampleFormat.FLOAT32;
        byte[] b = WtCodec.encode(w);
        check(b[10] == 0 && b[11] == 0, "float32 tables have flags 0x00");
        Wavetable r = WtCodec.decode(b);
        boolean same = true;
        for (int k = 0; k < 5; k++) same &= Arrays.equals(w.frame(k), r.frame(k));
        check(same && Arrays.equals(b, WtCodec.encode(r)), "float32 exact round trip");
    }

    private static void rejectsBadFiles() {
        check(throwsIo(new byte[] {'R', 'I', 'F', 'F', 0, 0, 0, 0, 0, 0, 0, 0}), "rejects a non-vawt header");
        byte[] good = WtCodec.encode(FrameOps.sineToSaw(64, 2));
        check(throwsIo(Arrays.copyOf(good, good.length - 1)), "rejects a truncated file");
        byte[] badSize = good.clone();
        badSize[4] = 100; // frame size 100: not a power of two
        check(throwsIo(badSize), "rejects a non-power-of-two frame size");
    }

    private static boolean throwsIo(byte[] b) {
        try {
            WtCodec.decode(b);
            return false;
        } catch (IOException e) {
            return true;
        }
    }

    private static void fftAndResample() {
        double[] re = new double[64];
        double[] im = new double[64];
        for (int i = 0; i < 64; i++) re[i] = Math.sin(i * 0.37) + 0.1 * i;
        double[] orig = re.clone();
        Fft.forward(re, im);
        Fft.inverse(re, im);
        double err = 0;
        for (int i = 0; i < 64; i++) err = Math.max(err, Math.abs(re[i] - orig[i]));
        check(err < 1e-12, "FFT round trip (" + err + ")");

        // A band-limited saw survives 2048 -> 256 -> 2048 for every harmonic both sizes hold.
        float[] saw = FrameOps.shape(FrameOps.Shape.SAW, 2048);
        float[] small = FrameOps.resample(saw, 256);
        float[] lowSaw = FrameOps.shape(FrameOps.Shape.SAW, 256);
        float[] lowFromBig = FrameOps.resample(FrameOps.resample(saw, 256), 2048);
        check(small.length == 256 && lowFromBig.length == 2048, "resample lengths");
        // 256 keeps harmonics 1..127; the 256-point saw has the same shape up to its own normalisation.
        double ratio = FrameOps.peak(lowSaw) / FrameOps.peak(small);
        float maxDev = 0;
        for (int i = 0; i < 256; i++) maxDev = Math.max(maxDev, Math.abs(lowSaw[i] - (float) (small[i] * ratio)));
        check(maxDev < 1e-3f, "2048 saw resampled to 256 equals a 256 saw (" + maxDev + ")");
        float[] sine = FrameOps.shape(FrameOps.Shape.SINE, 2048);
        float[] sine2 = FrameOps.resample(FrameOps.resample(sine, 512), 2048);
        float d = 0;
        for (int i = 0; i < 2048; i++) d = Math.max(d, Math.abs(sine[i] - sine2[i]));
        check(d < 1e-5f, "sine survives 2048 -> 512 -> 2048 unchanged (" + d + ")");
    }

    private static void shapes(Path out) throws IOException {
        // For the NumPy cross-check: the four shapes, and a 2048 saw resampled to 256 (float32, no quantisation).
        List<float[]> four = new ArrayList<>();
        for (FrameOps.Shape s : FrameOps.Shape.values()) four.add(FrameOps.shape(s, 1024));
        Wavetable shapesTable = new Wavetable(1024, four);
        shapesTable.format = Wavetable.SampleFormat.FLOAT32;
        WtCodec.write(shapesTable, out.resolve("shapes-1024x4.wt"));
        Wavetable small = new Wavetable(256, List.of(FrameOps.resample(FrameOps.shape(FrameOps.Shape.SAW, 2048), 256)));
        small.format = Wavetable.SampleFormat.FLOAT32;
        WtCodec.write(small, out.resolve("saw-2048-resampled-256.wt"));

        for (FrameOps.Shape s : FrameOps.Shape.values()) {
            float[] f = FrameOps.shape(s, 1024);
            double sum = 0;
            for (float v : f) sum += v;
            check(Math.abs(FrameOps.peak(f) - 0.98f) < 1e-5f && Math.abs(sum / 1024) < 1e-4,
                    "shape " + s + ": peak 0.98, no DC");
        }
        float[] tri = FrameOps.shape(FrameOps.Shape.TRIANGLE, 1024);
        check(tri[256] > 0.95f && tri[768] < -0.95f, "triangle peaks at a quarter and three quarters of the cycle");
        float[] sq = FrameOps.shape(FrameOps.Shape.SQUARE, 1024);
        check(sq[256] > 0.7f && sq[768] < -0.7f, "square is high then low");
    }

    private static void model(Path out) throws IOException {
        EditorModel m = new EditorModel();
        int[] events = {0};
        m.addListener(() -> events[0]++);
        m.newTable(FrameOps.Shape.SAW, 2048, 4);
        check(m.table().frameCount() == 4 && m.dirty() && events[0] == 1, "new table: 4 frames, dirty, one change event");

        m.beginEdit();
        m.drawSegment(0.0, 0.5, 0.5, 0.5);
        check(Math.abs(m.selectedFrame()[0] - 0.5f) < 1e-6f && Math.abs(m.selectedFrame()[1024] - 0.5f) < 1e-6f,
                "drawSegment fills every sample between its ends");
        m.drawSegment(0.75, 2.0, 0.75, 2.0);
        check(m.selectedFrame()[1536] == 1f, "drawing clamps to full scale");
        m.undo();
        check(Math.abs(m.selectedFrame()[0]) < 1e-6f && m.canRedo(), "one Undo reverts the whole stroke");
        m.redo();
        check(Math.abs(m.selectedFrame()[0] - 0.5f) < 1e-6f, "Redo restores it");

        m.beginEdit();
        m.redrawLine(0.0, 0.9, 0.1, 0.9);
        m.redrawLine(0.0, -0.9, 0.1, -0.9);
        check(Math.abs(m.selectedFrame()[0] + 0.9f) < 1e-6f && Math.abs(m.selectedFrame()[1024] - 0.5f) < 1e-6f,
                "the line tool replaces its previous line and keeps the rest of the frame");
        m.undo();

        m.select(2);
        check(m.duplicateFrame() && m.table().frameCount() == 5 && m.selected() == 3, "duplicate inserts after and selects");
        check(m.deleteFrame() && m.table().frameCount() == 4, "delete removes the selected frame");
        m.setFrameSize(512);
        check(m.table().frameSize() == 512 && m.selectedFrame().length == 512, "frame size change resamples every frame");
        m.undo();
        check(m.table().frameSize() == 2048, "frame size change undoes");

        File folder = out.resolve("model").toFile();
        File[] old = folder.listFiles();
        if (old != null) for (File o : old) o.delete(); // a clean folder: the name tests count files
        File target = m.saveTarget(folder);
        check(target.getName().equals("Untitled.wt"), "a new table saves as <name>.wt in the folder");
        m.saveTo(target);
        check(!m.dirty() && target.isFile() && m.saveTarget(folder).equals(target), "after saving, Save writes the same file");
        File next = m.newNameTarget(folder);
        check(next.getName().equals("Untitled 2.wt"), "Save under a new name picks '<name> 2'");
        m.saveTo(next);
        check(m.newNameTarget(folder).getName().equals("Untitled 3.wt"), "and then '<name> 3'");

        EditorModel f = new EditorModel();
        f.open(target, true); // as if it were Bitwig's own content
        check(!f.saveTarget(folder).equals(target) || f.sourceReadOnly(), "read-only source is never a save target");
        check(f.saveTarget(folder).getName().equals("Untitled 2.wt".replace(" 2", "")) && f.sourceReadOnly(),
                "a read-only table saves under its name in the user's folder");
        check(EditorModel.isBitwigContent(new File("C:/Users/x/AppData/Local/Bitwig Studio/installed-packages/5.0/a.wt")),
                "installed packages count as Bitwig content");
        check(EditorModel.safeFileName("a/b:c*?").equals("a-b-c--") && EditorModel.safeFileName("  ").equals("Untitled"),
                "file names are made safe");
    }

    private static void harmonics() {
        int n = 1024;
        float[] f = new float[n];
        for (int i = 0; i < n; i++) f[i] = (float) (0.5 * Math.sin(2 * Math.PI * 3 * i / n) + 0.25 * Math.cos(2 * Math.PI * 7 * i / n));
        Harmonics.Spectrum s = Harmonics.analyze(f);
        check(Math.abs(s.amp()[3] - 0.5) < 1e-6 && Math.abs(s.amp()[7] - 0.25) < 1e-6 && s.amp()[5] < 1e-6,
                "harmonic amplitudes read as drawn (h3 0.5, h7 0.25)");
        check(Math.abs(s.phase()[3] + Math.PI / 2) < 1e-6 && Math.abs(s.phase()[7]) < 1e-6, "a sine has phase -pi/2, a cosine 0");
        float[] back = Harmonics.synthesize(s, n);
        float d = 0;
        for (int i = 0; i < n; i++) d = Math.max(d, Math.abs(back[i] - f[i]));
        check(d < 1e-6f, "analyze then synthesize gives the frame back (" + d + ")");
        Harmonics.setHarmonic(f, 5, 0.3);
        Harmonics.Spectrum s2 = Harmonics.analyze(f);
        check(Math.abs(s2.amp()[5] - 0.3) < 1e-6 && Math.abs(s2.phase()[5] + Math.PI / 2) < 1e-6
                && Math.abs(s2.amp()[3] - 0.5) < 1e-6, "setting a silent harmonic adds a sine there and leaves the rest");
        Harmonics.setHarmonic(f, 3, 0.1);
        check(Math.abs(Harmonics.analyze(f).amp()[3] - 0.1) < 1e-6
                && Math.abs(Harmonics.analyze(f).phase()[3] + Math.PI / 2) < 1e-6, "changing a harmonic keeps its phase");
    }

    private static void morph(Path out) throws IOException {
        int n = 512;
        float[] a = FrameOps.shape(FrameOps.Shape.SINE, n);
        float[] b = a.clone();
        FrameOps.invert(b); // the same sine, opposite phase: the worst case for a crossfade
        float[] cross = Morph.between(a, b, 0.5, Morph.Mode.CROSSFADE);
        float[] spec = Morph.between(a, b, 0.5, Morph.Mode.SPECTRAL);
        check(FrameOps.peak(cross) < 1e-6f, "crossfading a sine into its inverse is silent halfway");
        check(Math.abs(FrameOps.peak(spec) - 0.98f) < 1e-4f, "the spectral morph keeps the level halfway (" + FrameOps.peak(spec) + ")");
        float[] end = Morph.between(a, FrameOps.shape(FrameOps.Shape.SAW, n), 1.0, Morph.Mode.SPECTRAL);
        float d = 0;
        float[] saw = FrameOps.shape(FrameOps.Shape.SAW, n);
        for (int i = 0; i < n; i++) d = Math.max(d, Math.abs(end[i] - saw[i]));
        check(d < 1e-5f, "a spectral morph ends exactly on its target (" + d + ")");

        // Tables for the NumPy check: frame 0 sine, frame 15 saw, the rest filled.
        for (Morph.Mode mode : Morph.Mode.values()) {
            List<float[]> frames = new ArrayList<>();
            for (int i = 0; i < 16; i++) frames.add(new float[1024]);
            Wavetable w = new Wavetable(1024, frames);
            System.arraycopy(FrameOps.shape(FrameOps.Shape.SINE, 1024), 0, w.frame(0), 0, 1024);
            System.arraycopy(FrameOps.shape(FrameOps.Shape.SAW, 1024), 0, w.frame(15), 0, 1024);
            java.util.TreeSet<Integer> keys = new java.util.TreeSet<>(List.of(0, 15));
            Morph.fill(w, keys, mode);
            w.format = Wavetable.SampleFormat.FLOAT32;
            WtCodec.write(w, out.resolve("morph-" + mode.name().toLowerCase() + ".wt"));
        }
        List<float[]> three = new ArrayList<>();
        for (int i = 0; i < 5; i++) three.add(new float[64]);
        Wavetable w3 = new Wavetable(64, three);
        for (int i = 0; i < 64; i++) w3.frame(2)[i] = 0.5f;
        Morph.fill(w3, new java.util.TreeSet<>(List.of(2)), Morph.Mode.CROSSFADE);
        check(w3.frame(0)[10] == 0.5f && w3.frame(4)[10] == 0.5f, "frames outside the keyframes copy the nearest one");
    }

    private static void processing(Path out) throws IOException {
        float[] f = new float[8];
        for (int i = 0; i < 8; i++) f[i] = i;
        FrameOps.reverse(f);
        check(f[0] == 0 && f[1] == 7 && f[7] == 1, "reverse keeps sample 0 and runs the rest backwards");
        FrameOps.invert(f);
        check(f[1] == -7, "invert flips the sign");
        float[] sq = FrameOps.shape(FrameOps.Shape.SQUARE, 1024);
        Harmonics.Spectrum before = Harmonics.analyze(sq);
        float[] orig = sq.clone();
        FrameOps.smooth(sq, 16);
        Harmonics.Spectrum s = Harmonics.analyze(sq);
        boolean gaussian = true;
        for (int h : new int[] {1, 15, 31, 47}) {
            double want = before.amp()[h] * Math.exp(-0.5 * (h / 16.0) * (h / 16.0));
            gaussian &= Math.abs(s.amp()[h] - want) < 1e-5;
        }
        float peakBefore = 0, peakAfter = 0;
        for (int i = 0; i < sq.length; i++) {
            peakBefore = Math.max(peakBefore, Math.abs(orig[i]));
            peakAfter = Math.max(peakAfter, Math.abs(sq[i]));
        }
        check(gaussian, "smooth scales harmonic h by exp(-(h/16)^2/2)");
        check(peakAfter <= peakBefore + 1e-5f, "smooth never overshoots (peak " + peakBefore + " -> " + peakAfter + ")");
        check(s.amp()[15] < 0.7 * before.amp()[15] && s.amp()[47] < 0.02 * before.amp()[47],
                "smooth is audible: harmonic 15 down a third, 47 nearly gone");
        Wavetable sm = new Wavetable(1024, List.of(orig, sq));
        sm.format = Wavetable.SampleFormat.FLOAT32; // the NumPy check compares to 1e-5: int16 would round by 1.5e-5
        WtCodec.write(sm, out.resolve("smooth-square-1024.wt"));
    }

    private static void steps(Path out) throws IOException {
        // Rendering: flat levels are exact blocks, as the Stairs shape (sample i is in step floor(i*N/n)).
        double[] four = {-1, -1 / 3.0, 1 / 3.0, 1};
        Steps st = new Steps(four, new boolean[] {true, true, true, true}, 0, 0, 0);
        float[] r = st.render(2048);
        boolean blocks = true;
        for (int i = 0; i < 2048; i++) blocks &= r[i] == (float) four[i / 512];
        check(blocks, "steps render as exact blocks");
        float[] odd = Steps.flat(3, 0, 0, 0, 0).withLevel(1, 1).render(256);
        boolean edges = true;
        for (int i = 0; i < 256; i++) edges &= odd[i] == (i * 3 / 256 == 1 ? 1f : 0f);
        check(edges, "3 steps in 256 samples: step boundaries at floor(i*3/256)");
        double[] back4 = Steps.fromFrame(r, 4, 0, 0, 0).levels();
        boolean same = true;
        for (int s = 0; s < 4; s++) same &= Math.abs(back4[s] - four[s]) < 1e-7; // the frame holds floats
        check(same, "a frame of steps quantizes back to its levels");

        // Glide: the first half of step 1 ramps from step 0's level; step 0 glides in from the last step.
        Steps g = new Steps(new double[] {0, 1}, new boolean[] {true, true}, 0.5, 0, 0);
        float[] gr = g.render(1000);
        check(gr[0] == 1f && Math.abs(gr[125] - 0.5) < 1e-6 && gr[250] == 0f && gr[500] == 0f
                && Math.abs(gr[625] - 0.5) < 1e-6 && gr[750] == 1f && gr[999] == 1f, "glide ramps into each step");
        float[] noGlide = g.withGlideFlag(0, false).render(1000);
        check(noGlide[0] == 0f && Math.abs(noGlide[625] - 0.5) < 1e-6, "a step without glide jumps");
        float[] bent = g.withCurve(0.5).render(1000);
        check(bent[625] < 0.4f && bent[625] > 0f && bent[750] == 1f, "a curved glide starts slowly and still arrives");
        float[] soft = g.withGlide(0).withEdge(8).render(1000);
        double mean = 0;
        for (float v : soft) mean += v;
        check(soft[250] == 0f && soft[750] == 1f && soft[500] > 0f && soft[500] < 1f && Math.abs(mean / 1000 - 0.5) < 1e-6,
                "edge smoothing turns each jump into a short ramp and leaves the flats");

        // Commands.
        Steps five = new Steps(new double[] {-1, -0.5, 0, 0.5, 1}, new boolean[] {true, false, true, true, false}, 0.3, 0, 0);
        check(five.shifted(1).level(0) == 1 && five.shifted(1).shifted(-1).equals(five), "shift rotates the steps");
        check(five.reversed().level(0) == 1 && five.reversed().reversed().equals(five), "reverse, twice, is identity");
        check(five.withGlide(0).reversed().render(2000)[0] == five.withGlide(0).render(2000)[1999],
                "reversed steps are the frame backwards");
        check(five.inverted().level(1) == 0.5, "invert flips each level");
        Steps rnd = five.randomized(7, 12);
        boolean onGrid = true;
        for (double v : rnd.levels()) onGrid &= Math.abs(v * 6 - Math.round(v * 6)) < 1e-9;
        check(onGrid && rnd.equals(five.randomized(7, 12)) && !rnd.equals(five.randomized(8, 12)),
                "randomize is seeded and lands on the Y grid");
        check(five.withCount(10).level(1) == -1 && five.withCount(10).level(9) == 1 && five.withCount(10).count() == 10,
                "more steps keep the levels where they were");

        // The model: steps stay editable while the frame is theirs, with Undo.
        EditorModel m = new EditorModel();
        m.newTable(FrameOps.Shape.SINE, 2048, 3);
        m.setTableMode(EditorModel.TableMode.LFO);
        m.select(1);
        m.beginEdit();
        m.setDrawn(five);
        check(five.equals(m.selectedSteps()) && m.steps(0) == null, "the frame is now steps");
        m.changeDrawn("glide", five.withGlide(0.1));
        m.changeDrawn("glide", five.withGlide(0.2));
        m.undo();
        check(five.equals(m.selectedSteps()), "a run of one kind of change is one Undo step");
        m.beginEdit();
        m.drawSegment(0.1, 0.5, 0.2, 0.5);
        check(m.selectedSteps() == null, "drawing on the frame makes it plain samples");
        m.undo();
        check(five.equals(m.selectedSteps()), "Undo brings the steps back");
        m.duplicateFrame();
        check(five.equals(m.steps(1)) && five.equals(m.steps(2)) && m.selected() == 2, "a duplicated frame keeps its steps");
        m.deleteFrame();
        check(five.equals(m.steps(1)) && m.table().frameCount() == 3, "deleting a frame moves the steps with the frames");
        m.setFrameSize(256);
        check(five.equals(m.steps(1)) && Arrays.equals(m.table().frame(1), five.render(256)),
                "a new frame size draws the steps again, exactly");
        m.setFrameSize(2048);
        m.select(2);
        Steps seven = Steps.flat(7, -1, 0.25, -0.4, 6).withLevel(3, 1).withLevel(5, 0.2).withGlideFlag(5, false);
        m.beginEdit();
        m.setDrawn(seven);
        m.select(0);
        m.beginEdit();
        m.setDrawn(new Steps(new double[] {-1, 1, -0.5, 0.5}, new boolean[] {true, true, false, true}, 0.4, 0.7, 0));
        Path f = out.resolve("steps.wt");
        m.saveTo(f.toFile());
        EditorModel back = new EditorModel();
        back.open(f.toFile(), false);
        check(back.validDrawn().keySet().equals(java.util.Set.of(0, 1, 2)) && seven.equals(back.steps(2)),
                "steps reopen from the sidecar, still editable");

        EditorModel audio = new EditorModel();
        audio.newTable(FrameOps.Shape.SINE, 1024, 1);
        audio.beginEdit();
        audio.setDrawn(seven);
        Path a = out.resolve("steps-audio.wt");
        audio.saveTo(a.toFile(), EditorModel.SaveFormat.INT16);
        EditorModel aback = new EditorModel();
        aback.open(a.toFile(), false);
        check(seven.equals(aback.steps(0)), "steps in a 16-bit table still count as steps after reopening");

        Sidecar.Data d = Sidecar.fromJson(Sidecar.toJson(new Sidecar.Data(new java.util.TreeSet<>(List.of(4)),
                Morph.Mode.SPECTRAL, false, new java.util.TreeMap<>(java.util.Map.of(9, five)))));
        check(d.keyframes().equals(java.util.Set.of(4)) && five.equals(d.drawn().get(9)), "sidecar JSON keeps steps exactly");
    }

    private static void curves(Path out) throws IOException {
        float[] ramp = Curve.through(false, -1, 1).render(1000);
        boolean straight = true;
        for (int i = 0; i < 1000; i++) straight &= Math.abs(ramp[i] - (-1 + 2.0 * i / 1000)) < 1e-6;
        check(straight, "a two-point curve is a straight ramp");
        Curve exp = Curve.Preset.EXPONENTIAL.curve();
        check(exp.valueAt(0.5) < -0.3 && Math.abs(exp.valueAt(0.999) - 1) < 0.02, "a negative bend bulges down");
        Curve fall = Curve.through(false, 1, -1).withBend(0, 0.5);
        check(fall.valueAt(0.5) > 0.2, "a positive bend bulges up on a falling segment too");
        float[] sq = Curve.Preset.SQUARE.curve().render(512);
        check(sq[0] == 1 && sq[255] == 1 && sq[256] == -1 && sq[511] == -1, "held segments are flat, then jump");
        float[] pulse = Curve.Preset.PULSE.curve().render(2048);
        check(pulse[511] == 1 && pulse[512] == -1, "the pulse preset is high for a quarter");

        Curve tri = Curve.Preset.TRIANGLE.curve();
        Curve lifted = tri.withPoint(0, 0, 0.3);
        check(lifted.y(2) == 0.3 && tri.withLoop(false).withPoint(0, 0, 0.3).y(2) == -1,
                "with Loop the ends stay level; without it they move alone");
        check(tri.withPoint(1, 0.8, 1).x(1) == 0.8 && tri.withPoint(2, 0.5, -1).x(2) == 1, "the ends stay at the edges");
        Curve four = Curve.through(false, -1, 0, 0.5, 1);
        Curve pushed = four.moved(java.util.Set.of(1), 1, 0);
        check(pushed.x(1) == four.x(2), "a moved point stops at its neighbour");
        Curve both = four.moved(java.util.Set.of(1, 2), 0.2, -0.1);
        check(Math.abs(both.x(2) - four.x(2) - 0.2) < 1e-12 && Math.abs(both.x(1) - four.x(1) - 0.2) < 1e-12
                && Math.abs(both.y(2) - 0.4) < 1e-12, "selected points move together");

        Curve bent = tri.withBend(0, 0.4).withBend(1, -0.2);
        double y = bent.valueAt(0.3);
        Curve on = Curve.through(true, -1, 1, -1).inserted(0.3, Curve.through(true, -1, 1, -1).valueAt(0.3));
        float[] a = on.render(1024);
        float[] b = Curve.through(true, -1, 1, -1).render(1024);
        double dev = 0;
        for (int i = 0; i < a.length; i++) dev = Math.max(dev, Math.abs(a[i] - b[i]));
        check(on.count() == 4 && dev < 1e-6, "a point added on a straight line changes nothing");
        check(on.removed(java.util.Set.of(1)).equals(Curve.through(true, -1, 1, -1)), "removing it gives the curve back");
        check(tri.removed(java.util.Set.of(0, 2)).equals(tri), "the end points can't be removed");
        check(bent.inserted(0.3, y).bend(0) == 0.4 && bent.inserted(0.3, y).bend(1) == 0.4
                && bent.inserted(0.3, y).bend(2) == -0.2, "a split segment's halves keep its bend");

        // Steps become a curve with the same shape: holds, and a bent segment for each glide.
        Steps flat = new Steps(new double[] {-1, 0.5, 0.5, 1}, new boolean[] {true, true, true, true}, 0, 0, 0);
        check(Arrays.equals(Curve.fromSteps(flat).render(2048), flat.render(2048)), "steps as a curve: the same frame");
        Steps glided = new Steps(new double[] {-1, 0.5, -0.25, 1, 0.2}, new boolean[] {true, false, true, true, true},
                0.35, -0.6, 0);
        float[] gs = glided.render(2000);
        float[] gc = Curve.fromSteps(glided).render(2000);
        int off = 0;
        for (int i = 0; i < gs.length; i++) if (Math.abs(gs[i] - gc[i]) > 1e-5) off++;
        check(off <= 5, "gliding steps as a curve: the same frame (" + off + " boundary samples differ)");
        Steps all = Steps.flat(64, 0, 1, 0.3, 0).randomized(3, 0);
        check(Curve.fromSteps(all).count() <= Curve.MAX, "64 gliding steps fit in a curve");

        // A drawn frame becomes a curve that follows it: jumps as holds, the rest within the tolerance.
        float[] drawnFrame = new float[2048];
        FrameOps.paintShape(drawnFrame, Waveform.SINE, 0, 0.5, 2, -1, 1);
        FrameOps.paintShape(drawnFrame, Waveform.SQUARE, 0.5, 0.75, 1, -0.5, 0.5);
        FrameOps.paintShape(drawnFrame, Waveform.SAW_UP, 0.75, 1, 1, -1, 0);
        Curve fitted = Curve.fit(drawnFrame, Curve.FIT_TOLERANCE, 128);
        float[] fr = fitted.render(2048);
        double worst = 0;
        for (int i = 0; i < fr.length; i++) worst = Math.max(worst, Math.abs(fr[i] - drawnFrame[i]));
        int holdsFound = 0;
        for (int j = 0; j < fitted.count() - 1; j++) if (fitted.hold(j)) holdsFound++;
        check(worst <= Curve.FIT_TOLERANCE + 1e-6 && fitted.count() <= 128 && holdsFound >= 3,
                "a drawn frame becomes a curve that follows it (" + fitted.count() + " points, " + holdsFound
                        + " jumps, off by at most " + String.format(java.util.Locale.ROOT, "%.4f", worst) + ")");
        float[] st4 = Steps.flat(4, 0, 0, 0, 0).withLevel(1, 1).withLevel(3, -0.5).render(1024);
        check(Arrays.equals(Curve.fit(st4, Curve.FIT_TOLERANCE, 128).render(1024), st4)
                && Curve.fit(st4, Curve.FIT_TOLERANCE, 128).count() <= 9, "steps drawn as samples fit exactly, a point a side");
        check(Curve.fit(FrameOps.shape(FrameOps.Shape.SINE, 2048), 1e-5, 40).count() <= 40, "fitting respects the point cap");

        // Painting a preset into cells of a curve.
        Curve flatCurve = Curve.through(true, 0, 0);
        Curve withTri = flatCurve.painted(Curve.Preset.TRIANGLE.curve(), 0.25, 0.5, 1, -1, 1);
        check(Math.abs(withTri.valueAt(0.375) - 1) < 1e-9 && withTri.valueAt(0.1) == 0 && withTri.valueAt(0.7) == 0
                && withTri.loop(), "a preset painted into one cell leaves the curve outside it");
        Curve twice = flatCurve.painted(Curve.Preset.RAMP_UP.curve(), 0, 0.5, 2, 0, 1);
        check(Math.abs(twice.valueAt(0.2) - 0.8) < 1e-9 && Math.abs(twice.valueAt(0.45) - 0.8) < 1e-9
                && twice.valueAt(0.6) == 0, "two cycles of a preset between the heights dragged");
        Curve flipped = flatCurve.painted(Curve.Preset.EXPONENTIAL.curve(), 0.5, 1, 1, 1, -1);
        check(flipped.valueAt(0.75) > 0.3 && !flipped.loop(), "a downward drag flips the preset (and its bend)");
        check(flatCurve.painted(Curve.Preset.SINE.curve(), 0, 1, 1000, -1, 1) == null, "painting past the point limit is refused");

        // Painting a shape into part of a frame.
        float[] painted = new float[1024];
        FrameOps.paintShape(painted, Waveform.SINE, 0.25, 0.5, 1, -1, 1);
        check(painted[255] == 0 && Math.abs(painted[256 + 64] - 1) < 1e-6 && Math.abs(painted[256 + 192] + 1) < 1e-6
                && painted[512] == 0, "a shape painted into one cell leaves the rest");
        float[] two = new float[1024];
        FrameOps.paintShape(two, Waveform.SAW_UP, 0, 0.5, 2, 0, 0.5);
        boolean inBox = true;
        for (int i = 0; i < 512; i++) inBox &= two[i] >= -1e-6 && two[i] <= 0.5 + 1e-6;
        check(inBox && two[600] == 0, "two cycles between the heights dragged");

        float[] sine = FrameOps.shape(FrameOps.Shape.SINE, 2048);
        Curve fromSine = Curve.fromFrame(sine, 8);
        check(fromSine.count() == 9 && fromSine.loop() && fromSine.y(2) == sine[512], "a frame becomes points along it");

        EditorModel m = new EditorModel();
        m.newTable(FrameOps.Shape.SINE, 2048, 3);
        m.setTableMode(EditorModel.TableMode.LFO);
        m.beginEdit();
        m.setDrawn(Curve.Preset.SINE.curve());
        check(Curve.Preset.SINE.curve().equals(m.selectedCurve()) && m.selectedSteps() == null, "the frame is now a curve");
        m.beginEdit();
        m.setDrawn(Steps.flat(4, 0, 0, 0, 0));
        check(m.selectedCurve() == null && m.selectedSteps() != null, "steps replace the curve");
        m.undo();
        check(m.selectedCurve() != null, "Undo brings the curve back");
        m.select(1);
        m.beginEdit();
        m.setDrawn(Curve.Preset.S_CURVE.curve().withHold(1, true));
        m.select(2);
        m.beginEdit();
        m.setDrawn(new Curve(new double[] {0, 0.1, 0.1, 0.7, 1}, new double[] {-1, 0.6, -0.2, 0.9, -1},
                new double[] {0.3, 0, -0.8, 0.5}, new boolean[] {false, false, false, true}, true));
        Path f = out.resolve("curves.wt");
        m.saveTo(f.toFile());
        EditorModel back = new EditorModel();
        back.open(f.toFile(), false);
        check(back.validDrawn().size() == 3 && m.curve(2).equals(back.curve(2)) && m.curve(1).equals(back.curve(1)),
                "curves reopen from the sidecar, still editable");
        Sidecar.Data d = Sidecar.fromJson(Sidecar.toJson(new Sidecar.Data(new java.util.TreeSet<>(), Morph.Mode.SPECTRAL,
                true, new java.util.TreeMap<>(java.util.Map.of(0, Steps.flat(3, 0.5, 0.2, 0, 0), 1, tri)))));
        check(d.drawn().get(0) instanceof Steps && tri.equals(d.drawn().get(1)), "steps and curves share a sidecar");
    }

    /** A table of {@code count} flat frames, frame i at level i / 10. */
    private static EditorModel flatTable(int size, int count) {
        List<float[]> frames = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            float[] f = new float[size];
            Arrays.fill(f, i / 10f);
            frames.add(f);
        }
        EditorModel m = new EditorModel();
        m.newTable(new Wavetable(size, frames), "flat");
        return m;
    }

    private static void editorOptions() {
        // Draw modes: each stroke combines with the frame as it was when the stroke began.
        EditorModel m = flatTable(256, 4);
        m.select(3); // level 0.3
        double[][] cases = {{0, 0.5, 0.5}, {1, 0.5, 0.8}, {2, 0.5, 0.15}, {3, 0.1, 0.3}, {3, 0.6, 0.6}, {4, 0.1, 0.1},
                {4, 0.6, 0.3}};
        boolean modes = true;
        for (double[] c : cases) {
            m.setDrawMode(EditorModel.DrawMode.values()[(int) c[0]]);
            m.beginEdit();
            m.drawSegment(0.5, c[1], 0.5, c[1]);
            m.drawSegment(0.5, c[1], 0.5, c[1]); // the same spot again doesn't stack
            modes &= Math.abs(m.selectedFrame()[128] - c[2]) < 1e-6 && Math.abs(m.selectedFrame()[0] - 0.3) < 1e-6;
            m.undo();
        }
        check(modes, "draw modes: replace, add, multiply, lift only, lower only (no stacking within a stroke)");
        m.setDrawMode(EditorModel.DrawMode.REPLACE);
        m.setBrush(4 / 256.0);
        m.beginEdit();
        m.drawSegment(0.5, 1, 0.5, 1);
        float[] soft = m.selectedFrame();
        check(soft[128] == 1 && Math.abs(soft[126] - (0.3 + 0.7 * 0.6)) < 1e-6 && Math.abs(soft[123] - 0.3) < 1e-6,
                "the brush's soft edge fades the stroke in");
        m.undo();
        m.setBrush(0);

        // A range of frames, for processing and sweeps.
        m = flatTable(64, 6);
        m.select(1);
        m.selectRange(3);
        check(m.hasRange() && m.rangeStart() == 1 && m.rangeEnd() == 3, "Shift-click selects a range");
        m.process(EditorModel.Process.INVERT, false);
        check(m.table().frame(2)[0] == -0.2f && m.table().frame(0)[0] == 0f && m.table().frame(4)[0] == 0.4f,
                "processing works on the range");
        m.undo();
        m.setTableMode(EditorModel.TableMode.LFO); // exact shapes
        m.select(1);
        m.selectRange(3);
        m.preview(Waveform.SQUARE, new double[] {0}, new double[] {1}, EditorModel.Scope.SWEEP, false);
        m.applyPreview();
        check(m.table().frame(1)[40] == 0.1f && m.table().frame(3)[40] == -1f
                && Math.abs(m.table().frame(2)[40] - (0.2 - 1.2 * 0.5)) < 1e-6 && m.table().frame(4)[40] == 0.4f,
                "a sweep runs across the range only");
        m.undo();

        check(KeyName.of("Left", "next", true).equals("left") && KeyName.of("Right", "previous", true).equals("right")
                && KeyName.of(null, "next", true).equals("left") && KeyName.of("next", "next", false).equals("next")
                && KeyName.of("w", "Z", true).equals("z") && KeyName.of("d", null, true).equals("d")
                && KeyName.of(null, null, false).isEmpty(), "arrow keys are arrows on macOS too");

        // Dragging frames to another place.
        m = flatTable(64, 6);
        m.select(1);
        m.toggleKeyframe();
        check(m.moveFramesTo(5) && levels(m).equals("1 3 4 5 2 6") && m.selected() == 4 && m.isKeyframe(4)
                && !m.isKeyframe(1), "a frame is dropped further right, its key with it");
        m.undo();
        check(levels(m).equals("1 2 3 4 5 6") && m.isKeyframe(1), "one Undo step");
        m.select(4);
        check(m.moveFramesTo(0) && levels(m).equals("5 1 2 3 4 6") && m.selected() == 0, "a frame is dropped at the start");
        m.undo();
        m.select(1);
        m.selectRange(2);
        check(!m.moveFramesTo(1) && !m.moveFramesTo(2) && !m.moveFramesTo(3), "dropping a range on itself changes nothing");
        check(m.moveFramesTo(6) && levels(m).equals("1 4 5 6 2 3") && m.rangeStart() == 4 && m.rangeEnd() == 5,
                "a range is dropped at the end, still selected");
        check(m.duplicateFrame() && levels(m).equals("1 4 5 6 2 3 2 3") && m.rangeStart() == 6 && m.rangeEnd() == 7,
                "a range is duplicated whole");

        // A louder table zooms the view out; every level must stay on its row.
        check(Grid.levelY(0, 10, 200, 1.75) == 110 && Grid.levelY(1.75, 10, 200, 1.75) == 10
                && Grid.levelY(-1.75, 10, 200, 1.75) == 210 && Grid.levelY(1, 10, 200, 1) == 10,
                "zero stays in the middle of a zoomed-out view");

        // Moving, inserting, copying, deleting.
        m = flatTable(64, 6);
        m.select(1);
        m.toggleKeyframe();
        m.selectRange(2);
        check(m.moveFrames(1) && m.table().frame(1)[0] == 0.3f && m.table().frame(2)[0] == 0.1f
                && m.table().frame(3)[0] == 0.2f && m.rangeStart() == 2 && m.rangeEnd() == 3 && m.isKeyframe(2),
                "a range moves right, key frames with it");
        check(m.moveFrames(-1) && m.table().frame(1)[0] == 0.1f && m.isKeyframe(1), "and back");
        m.select(0);
        check(!m.moveFrames(-1), "nothing moves past the edge");
        m.select(2);
        m.insertFrame(true);
        check(m.table().frameCount() == 7 && m.selected() == 3 && Math.abs(m.table().frame(3)[0] - 0.25) < 1e-6,
                "insert between: the blend of the neighbours");
        m.insertFrame(false);
        check(m.table().frameCount() == 8 && m.selectedFrame()[5] == 0f, "insert blank: silence");
        m.undo();
        m.undo();
        m.select(4);
        m.selectRange(5);
        check(m.copyFrames() == 2, "copy takes the range");
        m.select(0);
        check(m.pasteFrames() == 2 && m.table().frameCount() == 8 && m.table().frame(1)[0] == 0.4f
                && m.table().frame(2)[0] == 0.5f && m.rangeStart() == 1 && m.rangeEnd() == 2,
                "paste inserts after the selection and selects what it pasted");
        EditorModel other = flatTable(128, 2);
        other.select(1);
        check(other.pasteFrames() == 2 && other.table().frame(2).length == 128, "pasting into another frame size resamples");
        m.select(1);
        m.selectRange(2);
        check(m.deleteFrame() && m.table().frameCount() == 6 && m.table().frame(1)[0] == 0.1f && !m.hasRange(),
                "delete removes the range");
    }

    private static void fileNames() {
        check(EditorModel.safeFileName("CON").equals("CON_") && EditorModel.safeFileName("nul.backup").equals("nul.backup_")
                && EditorModel.safeFileName("Console").equals("Console"), "Windows' reserved names get a suffix");
        check(EditorModel.safeFileName("x".repeat(300)).length() == 100, "long names are cut to 100 characters");
        check(EditorModel.safeFileName("a/b\\c:d*e?").equals("a-b-c-d-e-") && EditorModel.safeFileName(" . ").equals("Untitled"),
                "path and wildcard characters never reach a file name");
    }

    private static void appliedCopies(Path out) throws IOException {
        File lib = out.resolve("applied-test").toFile();
        File folder = new File(lib, AppliedCopies.SUBFOLDER);
        if (folder.isDirectory()) for (File f : folder.listFiles()) f.delete();
        lib.mkdirs();
        File wt = new File(lib, "Steps.wt");
        java.nio.file.Files.write(wt.toPath(), new byte[] {1, 2, 3});
        Sidecar.write(wt, new Sidecar.Data(new java.util.TreeSet<>(List.of(0, 3)), Morph.Mode.CROSSFADE, true));
        File c1 = AppliedCopies.copy(wt, folder);
        check(AppliedCopies.copy(wt, folder).equals(c1) && folder.list((d, n) -> n.endsWith(".wt")).length == 1,
                "applying an unchanged table uses its copy again");
        java.nio.file.Files.write(wt.toPath(), new byte[] {1, 2, 5});
        File c2 = AppliedCopies.copy(wt, folder);
        check(c1.getName().equals("Steps #1.wt") && c2.getName().equals("Steps #2.wt"), "changed tables get new names");
        check(wt.equals(AppliedCopies.original(new File(new File(lib, "LFO Applies"), "Steps #3.wt"))),
                "copies in build 5.4.2's LFO Applies folder still lead back to their table");
        check(Sidecar.read(c2) != null && Sidecar.read(c2).lfo() && Sidecar.read(c2).keyframes().contains(3),
                "an applied copy carries the sidecar");
        check(wt.equals(AppliedCopies.original(c2)) && AppliedCopies.original(wt) == null,
                "a copy leads back to its table; the table itself is no copy");
        check(!AppliedCopies.differs(c2, wt) && AppliedCopies.differs(c1, wt), "a fresh copy matches its table, an older one doesn't");
        check(!AppliedCopies.differs(c1, new File(lib, "Gone.wt")), "a missing original has nothing to lose");
        Sidecar.write(wt, new Sidecar.Data(new java.util.TreeSet<>(List.of(0, 5)), Morph.Mode.CROSSFADE, true));
        check(AppliedCopies.differs(c2, wt), "changed keyframes count as a change");
        File c3 = AppliedCopies.copy(wt, folder);
        check(c3.getName().equals("Steps #3.wt") && Sidecar.read(c3).keyframes().contains(5), "changed keyframes make a new copy");
        java.nio.file.Files.write(wt.toPath(), new byte[] {1, 2, 4});
        check(AppliedCopies.differs(c1, wt), "a changed original is noticed");
        check(AppliedCopies.copy(c1, folder).equals(c1), "applying an old copy again uses that copy");
        for (int i = 0; i < 20; i++) {
            java.nio.file.Files.write(wt.toPath(), new byte[] {9, (byte) i, 0});
            AppliedCopies.copy(wt, folder);
        }
        check(folder.list((d, n) -> n.endsWith(".wt")).length == 23 && c1.isFile() && Sidecar.fileFor(c1).isFile()
                && new File(folder, "Steps #23.wt").isFile(), "older copies are never deleted");
    }

    /** Undo steps share unchanged frames, and editing never reaches into a step. */
    private static void undoSharing() {
        EditorModel m = new EditorModel();
        m.setFrameCount(256, false);
        for (int i = 0; i < 40; i++) {
            m.select(i);
            m.beginEdit();
            m.drawSegment(0.2, i / 40.0, 0.4, -i / 40.0);
        }
        check(m.stepTables().size() == 41 && storedFrames(m) <= 256 + 41, "40 strokes keep about 40 more frames, not 40 tables");

        // Every step as it was, through Undo, Redo and edits in between.
        java.util.Random r = new java.util.Random(7);
        EditorModel e = new EditorModel();
        e.setFrameCount(16, false);
        java.util.ArrayList<List<float[]>> was = new java.util.ArrayList<>();
        was.add(frames(e));
        int at = 0;
        boolean ok = true;
        for (int i = 0; i < 3000 && ok; i++) {
            int what = r.nextInt(6);
            if (what == 0 && at > 0 && e.canUndo()) {
                e.undo();
                at--;
            } else if (what == 1 && e.canRedo()) {
                e.redo();
                at++;
            } else {
                if (what == 2) {
                    int n = 8 + r.nextInt(16);
                    if (n == e.table().frameCount() || !e.setFrameCount(n, r.nextBoolean())) continue;
                } else {
                    e.select(r.nextInt(e.table().frameCount()));
                    e.beginEdit();
                    e.drawSegment(r.nextDouble(), r.nextDouble() * 2 - 1, r.nextDouble(), r.nextDouble() * 2 - 1);
                }
                while (was.size() > at + 1) was.remove(was.size() - 1); // an edit ends Redo
                was.add(frames(e));
                at++;
            }
            ok = same(was.get(at), e.table().frames());
        }
        check(ok, "3000 random edits, Undos and Redos: every step is as it was");
    }

    private static int storedFrames(EditorModel m) {
        java.util.Set<float[]> arrays = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (Wavetable w : m.stepTables()) arrays.addAll(w.frames());
        return arrays.size();
    }

    private static List<float[]> frames(EditorModel m) {
        return m.table().copy().frames();
    }

    private static boolean same(List<float[]> a, List<float[]> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) if (!Arrays.equals(a.get(i), b.get(i))) return false;
        return true;
    }

    /** Files written as a stream give the data's length as 0xFFFFFFFF or another number far past the end. */
    private static void unknownWavLength() throws IOException {
        byte[] bytes = wav(new float[][] {FrameOps.shape(FrameOps.Shape.SINE, 2048)}, 32, true, null);
        int at = new String(bytes, java.nio.charset.StandardCharsets.ISO_8859_1).indexOf("data") + 4;
        int whole = WavImport.decode(bytes).samples().length;
        for (int len : new int[] {-1, Integer.MAX_VALUE, Integer.MAX_VALUE - 1, 0x7FFFF000}) {
            java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(at, len);
            check(WavImport.decode(bytes).samples().length == whole, "a WAV that gives " + Integer.toHexString(len) + " as its length");
        }
    }

    /** A FLAC's metadata blocks (no audio): stream information, then {@code extra} blocks (type, then data). */
    private static byte[] flac(int channels, long samples, byte[] before, byte[]... extra) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        java.io.DataOutputStream d = new java.io.DataOutputStream(out);
        d.write(before);
        d.writeBytes("fLaC");
        d.writeInt((extra.length == 0 ? 0x80000000 : 0) | 34);
        d.write(new byte[10]);
        d.writeLong(44100L << 44 | (long) (channels - 1) << 41 | 23L << 36 | samples);
        d.write(new byte[16]);
        for (int i = 0; i < extra.length; i++) {
            d.writeInt((i == extra.length - 1 ? 0x80000000 : 0) | extra[i][0] << 24 | extra[i].length - 1);
            d.write(extra[i], 1, extra[i].length - 1);
        }
        d.writeInt(0xFFF8C900); // where the audio starts
        return out.toByteArray();
    }

    private static FlacInfo flacInfo(byte[] bytes) throws IOException {
        return FlacInfo.read(new java.io.ByteArrayInputStream(bytes));
    }

    private static boolean noTable(byte[] bytes, int size) {
        try {
            flacInfo(bytes).tableFrames(size);
            return false;
        } catch (IOException e) {
            return true;
        }
    }

    private static void flacHeaders() throws IOException {
        byte[] none = {};
        FlacInfo i = flacInfo(flac(1, 2048 * 256, none));
        check(i.equals(new FlacInfo(44100, 1, 24, 2048 * 256, 0)) && i.tableFrames(2048) == 256, "FLAC header: " + i);
        check(flacInfo(flac(2, 0xFFFFFFFFFL, none)).samples() == 0xFFFFFFFFFL, "FLAC header: the longest length");
        byte[] clm = "\2riffclm 0000<!>1024 01000000 wavetable".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        byte[] picture = new byte[70_001];
        picture[0] = 6;
        check(flacInfo(flac(1, 4096, none, picture, clm)).declaredFrameSize() == 1024, "FLAC: frame size kept from a WAV");
        byte[] id3 = new byte[10 + 200];
        System.arraycopy(new byte[] {'I', 'D', '3', 4, 0, 0, 0, 0, 1, 72}, 0, id3, 0, 10); // 1 * 128 + 72 = 200 bytes
        check(flacInfo(flac(1, 4096, id3)).samples() == 4096, "FLAC behind an ID3 tag");
        check(noTable(flac(2, 4096, none), 2048), "a stereo FLAC is no device table");
        check(noTable(flac(1, 5000, none), 2048), "a FLAC of an uneven length is no table");
        check(noTable(flac(1, 0, none), 2048), "a FLAC of unknown length is no table");
        check(noTable(flac(1, 2048 * 257, none), 2048), "a FLAC of 257 frames is no table");
        check(noTable("RIFF0000WAVE".getBytes(), 2048) && noTable(none, 2048), "not a FLAC");
        check(noTable(java.util.Arrays.copyOf(flac(1, 4096, none), 20), 2048), "a FLAC cut off in its header");
        check(FlacInfo.folderFrameSize("Wavetables 1024") == 1024 && FlacInfo.folderFrameSize("Wavetables") == 0
                && FlacInfo.folderFrameSize("Wavetables 1000") == 0 && FlacInfo.folderFrameSize("FLAC Wavetables") == 0
                && FlacInfo.folderFrameSize(null) == 0, "the frame size a folder's name gives");
    }

    /** Harmonic h's level relative to the loudest of harmonics 1..top. */
    private static double[] levels(float[] f, int top) {
        double[] amp = Harmonics.analyze(f).amp();
        double m = 0;
        for (int h = 1; h <= top; h++) m = Math.max(m, amp[h]);
        double[] r = new double[top + 1];
        for (int h = 1; h <= top; h++) r[h] = amp[h] / m;
        return r;
    }

    private static double db(double v) {
        return 20 * Math.log10(Math.max(v, 1e-12));
    }

    private static void filterShapes(Path out) throws IOException {
        int n = 2048; // EB WaveFilter reads 2048-point frames
        int top = n / 2 - 1;
        float[] x = testFrame(n);
        boolean finite = true;
        boolean level = true;
        boolean noDc = true;
        boolean matches = true;
        StringBuilder bad = new StringBuilder();
        for (FilterShape fs : FilterShape.values()) {
            Transform.Param[] ps = fs.params();
            boolean noSource = true;
            for (Transform.Param q : ps) noSource &= !q.name().equals("Source");
            check(noSource, fs + ": no Source amount (every frame is saw-relative)");
            for (int k = 0; k < ps.length; k++) {
                for (double v : new double[] {ps[k].min(), ps[k].reset(), ps[k].max()}) {
                    double[] a = fs.defaults();
                    a[k] = v;
                    float[] f = fs.apply(x, a);
                    for (float s : f) finite &= Float.isFinite(s);
                    if (Math.abs(FrameOps.peak(f) - 0.98) > 1e-5) {
                        level = false;
                        bad.append(fs).append(' ').append(k).append('=').append(v).append(' ');
                    }
                    double mean = 0;
                    for (float s : f) mean += s;
                    noDc &= Math.abs(mean / n) < 1e-5;
                    // WaveFilter reads |X_h| · h: that is the response (the frame is a saw through it).
                    double[] g = fs.response(top, a);
                    double[] got = FilterGuides.curve(levels(f, top), top);
                    double gm = FilterGuides.loudest(got, top);
                    for (int h = 1; h <= top; h++) {
                        if (Math.abs(got[h] / gm - g[h]) > 1e-4) {
                            matches = false;
                            bad.append(fs).append(" h").append(h).append(' ');
                            break;
                        }
                    }
                }
            }
        }
        check(finite, "filter shapes: finite at every amount's ends");
        check(level, "filter shapes peak at 0.98 (" + bad + ")");
        check(noDc, "filter shapes have no DC");
        check(matches, "filter frames' harmonic levels are their responses (" + bad + ")");

        // Cutoff amounts: 1024^a, so 0.5 is h 32 (1.6 kHz at WaveFilter's default Cutoff, h/20 × 1 kHz).
        check(Math.abs(FilterShape.harmonicOf(0.5) - 32) < 1e-9 && FilterShape.harmonic(0.5).equals("h 32 · 1.6 kHz"),
                "filter cutoff 0.5 is h 32 at 1.6 kHz: " + FilterShape.harmonic(0.5));
        // Low-pass at h 16, 24 dB/oct, no resonance: flat below, -3 dB at the cutoff, about -48 dB two octaves up.
        double c = Math.log(16) / Math.log(1024);
        double[] lp = FilterShape.LOW_PASS.response(top, c, 0, 2);
        check(db(lp[2]) > -0.1 && Math.abs(db(lp[16]) + 3.01) < 0.05 && Math.abs(db(lp[64]) + 48.2) < 0.5,
                String.format("low-pass h16 24 dB/oct: h2 %.2f, h16 %.2f, h64 %.2f dB", db(lp[2]), db(lp[16]), db(lp[64])));
        double[] res = FilterShape.LOW_PASS.response(top, c, 0.8, 2);
        int peak = 1;
        for (int h = 1; h <= 64; h++) if (res[h] > res[peak]) peak = h;
        check(peak >= 14 && peak <= 16 && db(res[2]) < -12, "resonant low-pass peaks at the cutoff (h" + peak
                + "), the passband " + String.format("%.1f", db(res[2])) + " dB below it");
        double[] hp = FilterShape.HIGH_PASS.response(top, c, 0, 2);
        check(Math.abs(db(hp[16]) + 3.01) < 0.05 && db(hp[4]) < -47 && db(hp[256]) > -0.1, "high-pass mirrors it");
        double[] bp = FilterShape.BAND_PASS.response(top, 0.5, 1, 1);
        check(bp[32] == 1 && Math.abs(db(bp[(int) Math.round(32 * Math.sqrt(2))]) + 3) < 1.5,
                "band-pass: 0 dB at its centre, about -3 dB half an octave out (1 octave wide)");
        double[] nt = FilterShape.NOTCH.response(top, Math.log(20) / Math.log(1024), 1, 1);
        check(nt[20] < 1e-9 && nt[1] > 0.99 && nt[200] > 0.99, "notch: silent at its centre, open far from it");
        double[] cb = FilterShape.COMB.response(top, 4, 0, 1, 1);
        check(cb[4] == 1 && cb[8] == 1 && cb[2] < 1e-6 && cb[6] < 1e-6, "comb every 4: peaks on 4, 8, nulls between");
        double[] cbo = FilterShape.COMB.response(top, 4, 0.5, 1, 1);
        check(cbo[2] == 1 && cbo[6] == 1 && cbo[4] < 1e-6, "comb offset 50%: the peaks move half a spacing");
        double[] fa = FilterShape.FORMANT.response(top, 0, 0, 1, 1000);
        int fpeak = 1;
        for (int h = 2; h <= 16; h++) if (fa[h] > fa[fpeak]) fpeak = h;
        check(fpeak == 12, "formant A at Cutoff 1 kHz: its first formant (600 Hz) is on harmonic 12 (h" + fpeak + ")");
        double[] tl = FilterShape.TILT.response(top, -6);
        check(Math.abs(db(tl[2]) - db(tl[1]) + 6) < 0.01 && Math.abs(db(tl[64]) - db(tl[32]) + 6) < 0.01,
                "tilt -6 dB/oct: each octave 6 dB lower");
        float[] silent = FilterShape.NOTCH.render(n, 0, 0.1, 1); // h 1: only a harmonic-1 notch, the rest passes
        check(FrameOps.peak(silent) > 0.97, "a notch on harmonic 1 still leaves a frame");

        // Sweep ends: a low-pass closing across the table.
        double[] end = FilterShape.LOW_PASS.sweepEnd();
        check(end[0] < FilterShape.LOW_PASS.defaults()[0], "low-pass sweep closes the filter");

        // Fixed cases for the NumPy model: frame k is case k (listed in the .txt), float32.
        Object[][] cases = {
                {FilterShape.LOW_PASS, 0.5, 0.0, 2.0}, {FilterShape.LOW_PASS, 0.4, 0.7, 3.0},
                {FilterShape.HIGH_PASS, 0.45, 0.3, 1.0}, {FilterShape.BAND_PASS, 0.55, 0.8, 2.0},
                {FilterShape.NOTCH, 0.5, 1.2, 0.9}, {FilterShape.COMB, 3.5, 0.25, 0.4, 0.8},
                {FilterShape.FORMANT, 1.4, 0.3, 1.5, 1300.0}, {FilterShape.FORMANT, 3.0, -0.4, 0.8, 900.0},
                {FilterShape.TILT, -4.5}, {FilterShape.TILT, 3.0},
        };
        writeCases(out, "filters-2048", n, cases);
    }

    private static void writeCases(Path out, String name, int n, Object[][] cases) throws IOException {
        List<float[]> frames = new ArrayList<>();
        StringBuilder list = new StringBuilder();
        float[] x = testFrame(n);
        for (Object[] c : cases) {
            Transform m = (Transform) c[0];
            double[] a = new double[c.length - 1];
            for (int i = 1; i < c.length; i++) a[i - 1] = (Double) c[i];
            frames.add(m.apply(x, a));
            list.append(((Enum<?>) m).name());
            for (double v : m.resolve(a)) list.append(' ').append(v);
            list.append('\n');
        }
        Wavetable w = new Wavetable(n, frames);
        w.format = Wavetable.SampleFormat.FLOAT32;
        Files.write(out.resolve(name + ".wt"), WtCodec.encode(w));
        Files.writeString(out.resolve(name + ".txt"), list.toString());
    }

    private static void shaperShapes(Path out) throws IOException {
        int n = 512;
        float[] x = testFrame(n);
        float[] line = ShaperShape.LINEAR.render(n);
        check(line[0] == -1f && line[n - 1] == 1f && ShaperGuides.atZero(line) == 0, "shaper inputs run -1 (first sample) to +1 (last)");
        boolean finite = true;
        boolean inRange = true;
        StringBuilder notClean = new StringBuilder();
        for (ShaperShape sh : ShaperShape.values()) {
            Transform.Param[] ps = sh.params();
            check(ps[ps.length - 1].name().equals("Mix") && ps[ps.length - 1].reset() == 1, sh + ": last amount is Mix, at full");
            for (int k = 0; k < ps.length; k++) {
                for (double v : new double[] {ps[k].min(), ps[k].reset(), ps[k].max()}) {
                    double[] a = sh.defaults();
                    a[k] = v;
                    for (float s : sh.apply(x, a)) {
                        finite &= Float.isFinite(s);
                    }
                    for (float s : sh.render(n, a)) inRange &= s >= -1 && s <= 1;
                }
            }
            if (sh != ShaperShape.SINE_FOLD && maxDiff(sh.render(n, sh.sweepStart()), line) > (sh == ShaperShape.QUANTIZE ? 1 / 128.0 : 1e-6)) {
                notClean.append(sh).append(' ');
            }
        }
        check(finite, "shaper shapes: finite at every amount's ends");
        check(inRange, "shaper curves stay in -1..1");
        check(notClean.length() == 0, "every shaper sweep starts from the clean line (" + notClean + ")");
        for (ShaperShape sh : new ShaperShape[] {ShaperShape.SOFT_CLIP, ShaperShape.HARD_CLIP, ShaperShape.FOLD,
                ShaperShape.SINE_FOLD, ShaperShape.QUANTIZE, ShaperShape.DEAD_ZONE, ShaperShape.CURVE}) {
            check(ShaperGuides.asymmetry(sh.render(n, sh.sweepEnd())) < 1e-6, sh + " is symmetric (odd harmonics only)");
        }
        float[] rect = ShaperShape.RECTIFY.render(n, 1, 1);
        check(ShaperGuides.asymmetry(rect) > 0.5 && rect[0] == 1f, "full-wave rectify: -1 gives +1, not symmetric");
        float[] asym = ShaperShape.ASYM_SATURATE.render(n, 0.5, 0.4, 1);
        check(Math.abs(ShaperGuides.atZero(asym)) < 1e-6 && ShaperGuides.asymmetry(asym) > 0.05
                        && Math.max(Math.abs(asym[0]), Math.abs(asym[n - 1])) > 0.9999,
                "asym saturate: 0 stays 0, lopsided, its larger end full scale");
        float[] q = ShaperShape.QUANTIZE.render(n, 4, 1);
        java.util.TreeSet<Float> levels = new java.util.TreeSet<>();
        for (float v : q) levels.add(v);
        check(levels.equals(new java.util.TreeSet<>(List.of(-1f, -0.5f, 0f, 0.5f, 1f))), "quantize 4 steps: 5 levels, 0 among them");
        float[] t3 = ShaperShape.CHEBYSHEV.render(n, 3, 1);
        double dev = 0;
        for (int i = 0; i < n; i++) {
            double in = ShaperShape.input(i, n);
            dev = Math.max(dev, Math.abs(t3[i] - (4 * in * in * in - 3 * in)));
        }
        check(dev < 1e-6, "Chebyshev 3 is 4x^3 - 3x");
        float[] half = ShaperShape.SOFT_CLIP.apply(line, 0.5, 0.5);
        float[] full = ShaperShape.SOFT_CLIP.render(n, 0.5, 1);
        check(Math.abs(half[100] - (line[100] + full[100]) / 2) < 1e-6, "Mix blends the frame and the curve");

        // Guides on known curves.
        check(Math.abs(ShaperGuides.gainAtZero(line) - 1) < 1e-6 && ShaperGuides.atZero(line) == 0
                && ShaperGuides.asymmetry(line) == 0 && ShaperGuides.readout(line).startsWith("in 0 → out 0"),
                "guides: the clean line has gain 1 at 0, no offset, symmetric");
        float[] soft = ShaperShape.SOFT_CLIP.render(2048, 0.2, 1);
        double g = 4 / Math.tanh(4);
        check(Math.abs(ShaperGuides.gainAtZero(soft) - g) < 0.02 * g, String.format(
                "guides: soft clip drive 20%% has gain %.3f at 0 (tanh slope %.3f)", ShaperGuides.gainAtZero(soft), g));
        float[] off = ShaperShape.RECTIFY.render(n, 1, 1);
        check(ShaperGuides.readout(off).startsWith("!") == false, "guides: full-wave rectify still gives 0 for 0");
        float[] dc = ShaperShape.LINEAR.render(n);
        for (int i = 0; i < n; i++) dc[i] = dc[i] * 0.5f + 0.25f;
        check(ShaperGuides.readout(dc).startsWith("! in 0 → out +0.25"), "guides: an offset curve is flagged");

        // Filter guides: what EB WaveFilter 0.9.0 reads (docs/contracts.md): |X_h| · h over h 1..1023, h20 at Cutoff.
        check(FilterGuides.height(0.5, 0.5) == 1 && FilterGuides.height(0.5e-4, 0.5) == 0
                && Math.abs(FilterGuides.height(0.25, 0.5) - (1 - 6.0206 / 72)) < 1e-4, "filter guides: dB heights");
        check(FilterGuides.top(2048) == 1023 && FilterGuides.top(4096) == 1023 && FilterGuides.top(1024) == 511,
                "filter guides: harmonics 1-1023 (n/2 - 1 for shorter frames)");
        check(FilterGuides.hz(20) == 1000 && FilterGuides.hz(1) == 50 && FilterGuides.hz(400) == 20000
                && FilterGuides.hz(40, 500) == 1000, "filter guides: harmonic h plays at h/20 × Cutoff");
        float[] flat = FilterShape.TILT.render(2048, 0);
        double[] fa = Harmonics.analyze(flat).amp();
        double[] fc = FilterGuides.curve(fa, 1023);
        double fmin = 1e9, fmax = 0;
        for (int h = 1; h <= 1023; h++) {
            fmin = Math.min(fmin, fc[h]);
            fmax = Math.max(fmax, fc[h]);
        }
        check(fmax / fmin < 1.0001 && Math.abs(fa[1] / fa[2] - 2) < 1e-4,
                "filter guides: a new filter frame is a saw (levels 1/h), and its response is flat to h1023");
        java.util.List<String> fr = FilterGuides.readout(fa, 2048);
        check(fr.size() == 1 && fr.get(0).startsWith("Flat (a plain saw)"), "filter guides: a saw reads as flat " + fr);
        float[] closed = FilterShape.LOW_PASS.render(2048, Math.log(8) / Math.log(1024), 0, 3);
        fr = FilterGuides.readout(Harmonics.analyze(closed).amp(), 2048);
        check(fr.size() == 1 && fr.get(0).startsWith("Low-pass: h1-8 within 6 dB (50 Hz-400 Hz at Cutoff 1 kHz)"),
                "filter guides: a low-pass at h8 reads as one " + fr);
        fr = FilterGuides.readout(Harmonics.analyze(FilterShape.HIGH_PASS.render(2048, 0.5, 0, 2)).amp(), 2048);
        check(fr.size() == 1 && fr.get(0).startsWith("High-pass: h") && fr.get(0).contains("-1023 within 6 dB"),
                "filter guides: a high-pass keeps going to h1023, with no warning " + fr);
        fr = FilterGuides.readout(Harmonics.analyze(FilterShape.TILT.render(1024, 0)).amp(), 1024);
        check(fr.size() == 2 && fr.get(1).startsWith("! 1024-point frames stop at h511"),
                "filter guides: a short frame is flagged " + fr);
        check(FilterGuides.readout(new double[1100], 2048).get(0).startsWith("! Silent"), "filter guides: a silent frame is flagged");
        double[] spiky = new double[1100];
        for (int h = 1; h <= 1023; h++) spiky[h] = (h == 20 ? 1 : 0.1) / h; // a saw, harmonic 20 lifted 20 dB
        boolean[] sp = FilterGuides.spikes(FilterGuides.curve(spiky, 1023), 1023);
        int count = 0;
        for (boolean b : sp) if (b) count++;
        check(sp[20] && count == 1 && FilterGuides.readout(spiky, 2048).get(1).startsWith("1 harmonic marked"),
                "filter guides: a lone harmonic 20 dB up is the one spike");
        double[] edge = new double[1100];
        for (int h = 1; h <= 1023; h++) edge[h] = (h == 1 ? 0.001 : 1) / h;
        boolean none = true;
        for (boolean b : FilterGuides.spikes(FilterGuides.curve(edge, 1023), 1023)) none &= !b;
        check(none, "filter guides: a cut harmonic 1 (a high-pass edge) isn't marked");
        boolean axis = Math.abs(FilterGuides.x(FilterGuides.lowEdge(1), 1023)) < 1e-12
                && Math.abs(FilterGuides.x(FilterGuides.highEdge(1023), 1023) - 1) < 1e-12
                && Math.abs(FilterGuides.highEdge(1) / FilterGuides.lowEdge(1) - 2) < 1e-12; // harmonic 1: one octave
        for (int h = 1; h <= 1023; h++) {
            axis &= FilterGuides.harmonicAt(FilterGuides.x(h, 1023), 1023) == h
                    && (h == 1023 || FilterGuides.highEdge(h) == FilterGuides.lowEdge(h + 1));
        }
        check(axis, "filter guides: the octave axis maps every harmonic's centre back to it");
        // A pixel's stretch of the axis: every harmonic is under some pixel of a 400-pixel view.
        int next = 1;
        boolean cover = true;
        for (int px = 0; px < 400; px++) {
            int[] r = FilterGuides.harmonicsIn(px / 400.0, (px + 1) / 400.0, 1023);
            cover &= r[0] <= next && r[1] >= r[0];
            next = Math.max(next, r[1] + 1);
        }
        check(cover && next == 1024, "filter guides: the view's pixels cover harmonics 1-1023 without gaps (to h" + (next - 1) + ")");
        // Setting several harmonics at once matches setting them one by one.
        float[] one = FilterShape.TILT.render(2048, 0);
        float[] many = one.clone();
        double[] set = {0.2, 0.0, 0.05};
        for (int i = 0; i < set.length; i++) Harmonics.setHarmonic(one, 100 + i, set[i]);
        Harmonics.setHarmonics(many, 100, set);
        double mdev = 0;
        for (int i = 0; i < one.length; i++) mdev = Math.max(mdev, Math.abs(one[i] - many[i]));
        check(mdev < 1e-5, "harmonics: setting several at once matches one by one (" + mdev + ")");
        // Smooth: a jagged response becomes smooth, a smooth one stays close, and silent harmonics stay silent.
        double[] jag = new double[33];
        double[] jph = new double[33];
        for (int h = 1; h <= 32; h++) jag[h] = h % 2 == 0 ? 1 : 0.05;
        float[] jagged = Harmonics.synthesize(new Harmonics.Spectrum(jag, jph), 256);
        double[] sm = Harmonics.analyze(Modifier.SMOOTH.apply(jagged, 1)).amp();
        double spread = 0;
        for (int h = 8; h < 30; h++) spread = Math.max(spread, Math.abs(20 * Math.log10(sm[h] / sm[h + 1])));
        check(spread < 3 && sm[40] < 1e-6, "smooth: alternating 26 dB steps come out within 3 dB of their neighbours ("
                + String.format("%.2f", spread) + "), nothing above the last harmonic");
        check(Arrays.equals(Modifier.SMOOTH.apply(jagged, 0), jagged), "smooth at 0 leaves the frame");

        Object[][] cases = {
                {ShaperShape.LINEAR, 1.0}, {ShaperShape.SOFT_CLIP, 0.35, 1.0}, {ShaperShape.HARD_CLIP, 0.6, 0.8},
                {ShaperShape.ASYM_SATURATE, 0.4, -0.35, 1.0}, {ShaperShape.FOLD, 0.45, 1.0},
                {ShaperShape.SINE_FOLD, 0.3, 1.0}, {ShaperShape.WRAP, 0.5, 1.0}, {ShaperShape.QUANTIZE, 6.0, 1.0},
                {ShaperShape.RECTIFY, 0.7, 1.0}, {ShaperShape.DEAD_ZONE, 0.4, 1.0}, {ShaperShape.CURVE, -0.6, 1.0},
                {ShaperShape.CHEBYSHEV, 5.0, 1.0},
        };
        writeCases(out, "shapers-512", n, cases);
    }

    private static void tableModes(Path out) throws IOException {
        for (EditorModel.TableMode m : EditorModel.TableMode.values()) {
            java.util.TreeSet<Integer> keys = new java.util.TreeSet<>(List.of(1));
            Sidecar.Data d = Sidecar.fromJson(Sidecar.toJson(new Sidecar.Data(keys, Morph.Mode.SPECTRAL, m,
                    new java.util.TreeMap<>())));
            check(d.table() == m && d.lfo() == (m == EditorModel.TableMode.LFO), "sidecar keeps the " + m + " mode");
        }
        check(Sidecar.fromJson("{\"table\": \"lfo\"}").table() == EditorModel.TableMode.LFO
                && Sidecar.fromJson("{\"table\": \"wobble\"}").table() == EditorModel.TableMode.AUDIO,
                "older sidecars read as before; an unknown mode is an audio table");

        EditorModel model = new EditorModel();
        model.newTable(FrameOps.Shape.SINE, 256, 4);
        System.arraycopy(ShaperShape.LINEAR.render(256), 0, model.table().frame(0), 0, 256);
        model.setTableMode(EditorModel.TableMode.SHAPER);
        check(model.exact() && model.morphMode() == Morph.Mode.CROSSFADE
                && model.table().format == Wavetable.SampleFormat.FLOAT32, "Shaper tables: exact, crossfade, 32-bit float");
        model.setFrameSize(1024);
        check(maxDiff(model.table().frame(0), ShaperShape.LINEAR.render(1024)) < 1e-6,
                "a Shaper table's clean line stays exactly straight when resized");
        model.normalizeTable();
        check(Math.abs(FrameOps.peak(model.table().frame(0)) - 1) < 1e-6, "Normalize brings a Shaper table to full scale");
        model.setTableMode(EditorModel.TableMode.FILTER);
        check(!model.exact() && model.morphMode() == Morph.Mode.SPECTRAL
                && model.table().format == Wavetable.SampleFormat.FLOAT32, "Filter tables: band-limited, spectral morph, float");

        EditorModel fresh = new EditorModel();
        fresh.newTable(FrameOps.Shape.SINE, 256, 2);
        boolean wasDirty = fresh.dirty();
        fresh.suggestTableMode(EditorModel.TableMode.FILTER);
        check(fresh.tableMode() == EditorModel.TableMode.FILTER && fresh.dirty() == wasDirty,
                "a device's suggested mode is taken without marking the table changed");
        File wt = out.resolve("mode-test.wt").toFile();
        fresh.setTableMode(EditorModel.TableMode.SHAPER);
        fresh.saveTo(wt);
        EditorModel reopened = new EditorModel();
        reopened.open(wt, false);
        reopened.suggestTableMode(EditorModel.TableMode.FILTER);
        check(reopened.tableMode() == EditorModel.TableMode.SHAPER, "a table saved as Shaper keeps its mode over a suggestion");

        // Sweep: a low-pass closing across 8 frames, each darker than the last.
        EditorModel sweep = new EditorModel();
        sweep.newTable(FrameOps.Shape.SINE, 1024, 8);
        sweep.setTableMode(EditorModel.TableMode.FILTER);
        sweep.preview(FilterShape.LOW_PASS, FilterShape.LOW_PASS.defaults(), FilterShape.LOW_PASS.sweepEnd(),
                EditorModel.Scope.SWEEP, false);
        sweep.applyPreview();
        boolean darker = true;
        double last = Double.MAX_VALUE;
        for (int i = 0; i < 8; i++) {
            double[] lv = levels(sweep.table().frame(i), 64);
            double sum = 0;
            for (int h = 8; h <= 64; h++) sum += lv[h];
            darker &= sum < last;
            last = sum;
        }
        check(darker, "a swept low-pass gets darker frame by frame");
    }

    /** Bitwig's curve as decompiled from its evaluator, independent of {@link BwCurve}: the level at a phase. */
    private static double bitwigLevel(double[] ph, double[] v, double[] c, boolean cycle, double t) {
        int i = ph.length - 1;
        while (i > 0 && ph[i] > t) i--;
        boolean last = i == ph.length - 1;
        if (last && !cycle) return v[i];
        double x1 = last ? 1 + ph[0] : ph[i + 1];
        double y1 = last ? v[0] : v[i + 1];
        if (x1 <= ph[i]) return v[i];
        double u = (t - ph[i]) / (x1 - ph[i]);
        double a = u * (1 + c[i]) - c[i] * u * u;
        return v[i] + (y1 - v[i]) * (a * (1 + c[i]) - c[i] * a * a);
    }

    private static BwCurve bw(BwCurve.Kind kind, double[] ph, double[] v, double[] c, int hold) {
        return new BwCurve(kind, ph, v, c, "Kick \"1\" [a]{b}\\ \u00e9", "Me", "Line\nbreak", "Envelope", "x y", 12, 5,
                true, hold, -1, -1);
    }

    private static void bitwigCurves(Path out) throws IOException {
        double[] ph = {0, 0.1, 0.1, 0.45, 0.8};
        double[] v = {0.2, 1, 0, 0.75, 0.3};
        double[] c = {0.6, -0.4, -1, 0.35, 0.9};
        for (BwCurve.Kind kind : BwCurve.Kind.values()) {
            Curve k = bw(kind, ph, v, c, 3).toCurve();
            double end = kind == BwCurve.Kind.ENVELOPE ? 0.8 : 1;
            double worst = 0;
            float[] f = k.render(2048);
            for (int i = 0; i < 2048; i++) {
                double want = bitwigLevel(ph, v, c, kind == BwCurve.Kind.CYCLE, i / 2048.0 * end) * 2 - 1;
                worst = Math.max(worst, Math.abs(f[i] - want));
            }
            check(worst < 1e-6, "a Bitwig " + kind.label() + " renders as Bitwig draws it (off by " + worst + ")");
        }
        Curve k = bw(BwCurve.Kind.ENVELOPE, ph, v, c, 3).toCurve();
        check(k.count() == 5 && Math.abs(k.info().hold() - 0.45 / 0.8) < 1e-12 && k.info().loopStart() == -1
                && k.info().gridX() == 12 && k.info().gridOn(), "every point and property comes along, no extra points");
        double mid = k.valueAt(0.3);
        Curve edited = k.withPoint(3, k.x(3), 0).inserted(0.9, 0.1).removed(java.util.Set.of(4));
        check(k.info().equals(edited.info()) && edited.bitwig(0) && Math.abs(mid - k.valueAt(0.3)) < 1e-15,
                "edits keep the segments' kind and the properties");
        int many = 3010;
        double[] mp = new double[many];
        double[] mv = new double[many];
        for (int i = 0; i < many; i++) {
            mp[i] = (double) i / many;
            mv[i] = (i % 7) / 6.0;
        }
        check(bw(BwCurve.Kind.CYCLE, mp, mv, new double[many], -1).toCurve().count() == many + 1, "a curve of 3,010 points fits");
        boolean refused = false;
        try {
            bw(BwCurve.Kind.CYCLE, new double[0], new double[0], new double[0], -1).toCurve();
        } catch (IllegalArgumentException e) {
            refused = true;
        }
        check(refused, "a curve without points is refused");

        EditorModel m = new EditorModel();
        m.newTable(FrameOps.Shape.SINE, 1024, 3);
        m.select(1);
        check(m.addCurves(List.of(k, edited)) && m.table().frameCount() == 5 && k.equals(m.curve(2))
                && edited.equals(m.curve(3)) && m.rangeStart() == 2 && m.rangeEnd() == 3,
                "curves go in after the selected frame, selected");
        File file = out.resolve("bitwig-curves.wt").toFile();
        m.saveTo(file);
        EditorModel back = new EditorModel();
        back.open(file, false);
        check(k.equals(back.curve(2)) && edited.equals(back.curve(3)), "points, bends and properties reopen from the sidecar");
        m.undo();
        check(m.table().frameCount() == 3, "adding curves is one Undo step");
        m.select(1);
        m.toggleKeyframe();
        float[] old = m.selectedFrame().clone();
        m.changeDrawn(null, k);
        check(m.table().frameCount() == 3 && k.equals(m.selectedCurve()) && m.isKeyframe(1), "a curve replaces the current frame");
        m.undo();
        check(m.table().frameCount() == 3 && java.util.Arrays.equals(old, m.selectedFrame()), "and Undo brings it back");
        EditorModel full = new EditorModel();
        full.newTable(FrameOps.Shape.SINE, 256, EditorModel.MAX_FRAMES);
        check(!full.addCurves(List.of(k)) && full.table().frameCount() == EditorModel.MAX_FRAMES, "a full table takes no curve");
    }

    /** Which of {@link #flatTable}'s frames are where: "1 2 3" as made. */
    private static String levels(EditorModel m) {
        StringBuilder s = new StringBuilder();
        for (float[] f : m.table().frames()) s.append(s.isEmpty() ? "" : " ").append(Math.round(f[0] * 10) + 1);
        return s.toString();
    }

    private static void saveNames(Path out) throws IOException {
        Path dir = Files.createTempDirectory(out, "names");
        File folder = dir.toFile();
        EditorModel m = new EditorModel();
        m.newTable(FrameOps.Shape.SINE, 256, 1);
        check(m.unnamed() && m.suggestedName(folder).equals("Untitled"), "a new table has no name yet");
        Files.createFile(dir.resolve("Untitled.wt"));
        check(m.suggestedName(folder).equals("Untitled 2"), "a taken name is offered with the next free number");
        double[] two = {0, 1};
        m.addCurves(List.of(new BwCurve(BwCurve.Kind.CYCLE, two, two, new double[2], "Wild: Rhythm", "", "", "", "", 4, 4,
                false, -1, -1, -1).toCurve()));
        check(m.suggestedName(folder).equals("Wild- Rhythm"), "an untitled table is offered its curve's name, made safe");
        m.setName("Bass");
        check(!m.unnamed() && m.suggestedName(folder).equals("Bass"), "a typed name is kept");
        m.saveTo(EditorModel.fileNamed(folder, "Bass"));
        check(!m.unnamed() && m.suggestedName(folder).equals("Bass 2") && m.saveTarget(folder).getName().equals("Bass.wt"),
                "Save As offers a free name; Save stays with the file");
    }

    private static void wavFrameSizes(Path out) throws IOException {
        WavImport.Wav plain = new WavImport.Wav(new float[16 * 2048], 44100, 0);
        WavImport.Wav says = new WavImport.Wav(new float[16 * 2048], 44100, 1024);
        check(WavImport.frameSize(says, 2048, 512, false) == 1024, "a WAV's own frame size comes first");
        check(WavImport.frameSize(plain, 512, 2048, false) == 512, "then the size Bitwig's reader found");
        check(WavImport.frameSize(plain, 256, 2048, false) == 2048, "Bitwig's 256 is a guess for a file from the browser");
        check(WavImport.frameSize(plain, 256, 2048, true) == 256, "but what a device plays is opened as it plays");
        check(WavImport.frameSize(new WavImport.Wav(new float[256 * 2048], 44100, 0), 256, 2048, true) == 2048,
                "unless that makes more frames than fit");
        check(WavImport.frameSize(plain, 0, 2048, true) == 2048, "a file Bitwig can't read uses the setting");
    }

    private static void sidecar(Path out) throws IOException {
        java.util.TreeSet<Integer> keys = new java.util.TreeSet<>(List.of(0, 7, 63));
        String json = Sidecar.toJson(new Sidecar.Data(keys, Morph.Mode.CROSSFADE));
        Sidecar.Data d = Sidecar.fromJson(json);
        check(d.keyframes().equals(keys) && d.mode() == Morph.Mode.CROSSFADE, "sidecar JSON round trip");
        check(Sidecar.fromJson("{}").keyframes().isEmpty() && Sidecar.fromJson("garbage").mode() == Morph.Mode.SPECTRAL,
                "an unreadable sidecar gives the defaults");
        File wt = out.resolve("sidecar-test.wt").toFile();
        Sidecar.write(wt, new Sidecar.Data(keys, Morph.Mode.SPECTRAL));
        check(Sidecar.fileFor(wt).getName().equals("sidecar-test.wt.json") && Sidecar.read(wt).keyframes().equals(keys),
                "the sidecar sits beside the table as <name>.wt.json");
        Sidecar.write(wt, new Sidecar.Data(new java.util.TreeSet<>(), Morph.Mode.SPECTRAL));
        check(!Sidecar.fileFor(wt).exists(), "no keyframes: no sidecar");
    }

    /** A WAV file: 16-bit PCM or 32-bit float, any channels, with an optional clm chunk. */
    static byte[] wav(float[][] channels, int bits, boolean flt, String clm) {
        int ch = channels.length;
        int frames = channels[0].length;
        int dataLen = frames * ch * bits / 8;
        byte[] clmBytes = clm == null ? new byte[0] : clm.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        int clmChunk = clm == null ? 0 : 8 + clmBytes.length + (clmBytes.length & 1);
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(12 + 24 + clmChunk + 8 + dataLen)
                .order(java.nio.ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(b.capacity() - 8).put("WAVE".getBytes());
        b.put("fmt ".getBytes()).putInt(16).putShort((short) (flt ? 3 : 1)).putShort((short) ch).putInt(44100)
                .putInt(44100 * ch * bits / 8).putShort((short) (ch * bits / 8)).putShort((short) bits);
        if (clm != null) {
            b.put("clm ".getBytes()).putInt(clmBytes.length).put(clmBytes);
            if ((clmBytes.length & 1) == 1) b.put((byte) 0);
        }
        b.put("data".getBytes()).putInt(dataLen);
        for (int i = 0; i < frames; i++) {
            for (float[] c : channels) {
                if (flt) b.putFloat(c[i]);
                else b.putShort((short) Math.max(-32768, Math.min(32767, Math.round(c[i] * 32768))));
            }
        }
        return b.array();
    }

    private static void wavImport(Path out) throws IOException {
        // Serum-style: 4 frames of 2048 declared in clm, 16-bit stereo (left and right equal).
        Wavetable src = FrameOps.sineToSaw(2048, 4);
        float[] all = new float[2048 * 4];
        for (int i = 0; i < 4; i++) System.arraycopy(src.frame(i), 0, all, i * 2048, 2048);
        byte[] bytes = wav(new float[][] {all, all}, 16, false, "<!>2048 10000000 wavetable (test)");
        Files.write(out.resolve("import-test.wav"), bytes);
        WavImport.Result r = WavImport.toWavetable(WavImport.decode(bytes), 1024);
        float d = 0;
        for (int i = 0; i < 4; i++) for (int j = 0; j < 2048; j++) d = Math.max(d, Math.abs(r.table().frame(i)[j] - src.frame(i)[j]));
        check(r.declared() && r.frameSize() == 2048 && r.table().frameCount() == 4 && d <= 0.5f / 32768 + 1e-7f,
                "WAV with clm 2048: four frames of 2048, within 16-bit precision (" + d + ")");
        WtCodec.write(r.table(), out.resolve("import-test.wt"));

        // No clm: the caller's size; float data; a short single cycle is stretched to one frame.
        float[] cycle = new float[600];
        for (int i = 0; i < 600; i++) cycle[i] = (float) Math.sin(2 * Math.PI * i / 600);
        WavImport.Result one = WavImport.toWavetable(WavImport.decode(wav(new float[][] {cycle}, 32, true, null)), 2048);
        check(!one.declared() && one.table().frameCount() == 1 && one.frameSize() == 2048
                && Math.abs(one.table().frame(0)[512] - 1f) < 1e-3f, "a short single cycle becomes one 2048 frame");
        float[] longAudio = new float[64 * 300];
        WavImport.Result many = WavImport.toWavetable(WavImport.decode(wav(new float[][] {longAudio}, 32, true, "<!>64 x")), 2048);
        check(many.table().frameCount() == EditorModel.MAX_FRAMES && many.droppedFrames() == 300 - EditorModel.MAX_FRAMES,
                "frames past the limit are dropped and counted");
        boolean threw = false;
        try {
            WavImport.decode("RIFF....WAVEjunk".getBytes());
        } catch (IOException e) {
            threw = true;
        }
        check(threw, "a WAV without fmt/data is refused");
    }

    private static void saveFormats(Path out) throws IOException {
        Wavetable quiet = new Wavetable(256, List.of(FrameOps.shape(FrameOps.Shape.SINE, 256)));
        Wavetable loud = new Wavetable(256, List.of(FrameOps.shape(FrameOps.Shape.SINE, 256)));
        for (int i = 0; i < 256; i++) loud.frame(0)[i] *= 1.5f;
        check(EditorModel.formatFor(quiet, EditorModel.SaveFormat.INT16) == Wavetable.SampleFormat.INT16_FULL
                        && EditorModel.formatFor(loud, EditorModel.SaveFormat.INT16) == Wavetable.SampleFormat.INT16_15BIT
                        && EditorModel.formatFor(quiet, EditorModel.SaveFormat.FLOAT32) == Wavetable.SampleFormat.FLOAT32,
                "16-bit saves full range, or 15-bit when the table peaks above 1; float stays float");
        quiet.format = Wavetable.SampleFormat.INT16_15BIT;
        Wavetable f = new Wavetable(256, List.of(new float[256]));
        f.format = Wavetable.SampleFormat.FLOAT32;
        check(EditorModel.formatFor(quiet, EditorModel.SaveFormat.AS_OPENED) == Wavetable.SampleFormat.INT16_15BIT
                        && EditorModel.formatFor(f, EditorModel.SaveFormat.AS_OPENED) == Wavetable.SampleFormat.FLOAT32
                        && EditorModel.formatFor(loud, EditorModel.SaveFormat.AS_OPENED) == Wavetable.SampleFormat.INT16_15BIT,
                "'as opened' keeps 15-bit and float tables, and moves a loud full-range table to 15-bit");
        Path dir = out.resolve("formats");
        Files.createDirectories(dir);
        float want = (float) EditorModel.peak(loud); // shapes peak at 0.98, so 1.47
        EditorModel m = new EditorModel();
        m.newTable(loud, "Loud");
        File file = dir.resolve("Loud.wt").toFile();
        m.saveTo(file, EditorModel.SaveFormat.INT16);
        Wavetable back = WtCodec.read(file.toPath());
        float max = 0;
        for (float v : back.frame(0)) max = Math.max(max, Math.abs(v));
        check(back.format == Wavetable.SampleFormat.INT16_15BIT && want > 1.2f && Math.abs(max - want) < 1e-3f,
                "a loud table saved as 16-bit keeps its peak above 1 (" + want + " -> " + max + ")");
    }

    private static void keyframeModel(Path out) throws IOException {
        EditorModel m = new EditorModel();
        m.newTable(FrameOps.Shape.SINE, 512, 8);
        check(!m.morph(), "morph needs a keyframe");
        m.select(0);
        m.toggleKeyframe();
        m.select(7);
        m.setShape(FrameOps.Shape.SAW);
        m.toggleKeyframe();
        check(m.keyframes().equals(new java.util.TreeSet<>(List.of(0, 7))), "keyframes 0 and 7");
        m.select(3);
        m.duplicateFrame();
        check(m.keyframes().equals(new java.util.TreeSet<>(List.of(0, 8))), "inserting a frame moves later keyframes");
        m.select(8);
        m.deleteFrame();
        check(m.keyframes().equals(new java.util.TreeSet<>(List.of(0))), "deleting a keyframe removes it");
        m.undo();
        check(m.keyframes().equals(new java.util.TreeSet<>(List.of(0, 8))), "Undo brings keyframes back with the frames");
        check(m.morph(), "morph runs");
        float[] mid = m.table().frame(4);
        Harmonics.Spectrum s = Harmonics.analyze(mid);
        check(s.amp()[2] > 0.05 && s.amp()[1] > s.amp()[2], "a middle frame is part way from sine to saw");
        m.setMorphMode(Morph.Mode.CROSSFADE);
        File folder = out.resolve("model-keys").toFile();
        File[] old = folder.listFiles();
        if (old != null) for (File o : old) o.delete();
        File f = new File(folder, "Keys.wt");
        m.saveTo(f);
        EditorModel back = new EditorModel();
        back.open(f, false);
        check(back.keyframes().equals(m.keyframes()) && back.morphMode() == Morph.Mode.CROSSFADE,
                "keyframes and morph mode come back from the sidecar");
        m.process(EditorModel.Process.INVERT, false);
        m.undo();
        check(Math.abs(m.table().frame(0)[128] - 0.98f) < 1e-4f, "processing is one Undo step");
    }

    private static void frameOps() {
        float[] f = new float[64];
        for (int i = 0; i < 64; i++) f[i] = (float) Math.sin(2 * Math.PI * i / 64) + 0.25f;
        FrameOps.removeDc(f);
        double sum = 0;
        for (float v : f) sum += v;
        check(Math.abs(sum / 64) < 1e-6, "removeDc leaves zero mean");
        FrameOps.normalize(f, 0.5f);
        check(Math.abs(FrameOps.peak(f) - 0.5f) < 1e-6f, "normalize hits target peak");
        float[] silent = new float[64];
        FrameOps.normalize(silent, 1f);
        check(FrameOps.peak(silent) == 0f, "normalize leaves silence silent (no NaN)");
        check(WtCodec.toInt16(2f, 32768f) == Short.MAX_VALUE && WtCodec.toInt16(-2f, 32768f) == Short.MIN_VALUE
                && WtCodec.toInt16(Float.NaN, 32768f) == 0, "int16 conversion clamps and maps NaN to 0");
    }
}
