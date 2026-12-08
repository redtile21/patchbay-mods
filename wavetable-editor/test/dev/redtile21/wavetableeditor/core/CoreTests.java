package dev.redtile21.wavetableeditor.core;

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
