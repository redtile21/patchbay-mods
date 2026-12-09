package dev.redtile21.wavetableeditor.core;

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

        System.out.println(failures == 0 ? "CORE_TESTS_OK" : "CORE_TESTS_FAILED " + failures);
        System.exit(failures == 0 ? 0 : 1);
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
