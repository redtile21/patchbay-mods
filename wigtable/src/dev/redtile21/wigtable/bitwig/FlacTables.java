package dev.redtile21.wigtable.bitwig;

// Bitwig names are macOS 6.1.10 (compile jar); retarget-mod.py translates them to Windows 6.1.4 for release.
import bitwig.obf.OVJ; // a file type
import bitwig.obf.dmA; // a wavetable file reader (one per format), and Bitwig's list of them
import bitwig.obf.dmB; // a wavetable file writer
import bitwig.obf.dmw; // a wavetable read from a file: frame size, frame count, name, samples
import bitwig.obf.eCN; // the FLAC file type
import bitwig.obf.siX; // a path (in the file system or inside a package)

import bml.api.Arg;
import bml.api.At;
import bml.api.Hook;
import bml.api.This;

import com.bitwig.base.io.TBX; // a stream of samples
import com.bitwig.samplefile.NativeAudioDecoderMethod; // Bitwig's own audio decoders (cyM(): FLAC)
import com.bitwig.samplefile.NativeAudioFrameReader;

import dev.redtile21.wigtable.core.FlacInfo;
import dev.redtile21.wigtable.core.WavImport;
import dev.redtile21.wigtable.core.Wavetable;
import dev.redtile21.wigtable.core.WtCodec;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * FLAC wavetables, for every Bitwig device that takes a wavetable and for Bitwig's Import Wavetables. Bitwig keeps a
 * list of readers, one per format (.wt and WAV); this adds one for FLAC, decoded by Bitwig's own decoder. The audio
 * engine only takes .wt, so Bitwig converts other formats through its writer, which stores 16 bits: enough for an
 * oscillator, but a curve table (EB WaveFilter) loses its deep cuts. So tables read here are written as 32-bit float.
 */
public final class FlacTables {

    /** More than this many samples isn't a wavetable, whatever the frame size. */
    private static final long LONGEST = 1L << 26;
    private static boolean added;

    private FlacTables() {
    }

    // ---------- Bitwig's list of readers ----------

    /** Bitwig registering its file types and readers at its start, before any project or preset opens. */
    @Hook(target = com.bitwig.flt.app.OMF.class, method = "Cwy()V", at = At.ENTRY, id = "add-flac-wavetable-reader")
    public static void addReader() {
        try {
            if (added) return;
            added = true;
            dmA.sxw(new Reader());
            WigTableMod.log("FLAC wavetables: reader added");
        } catch (Throwable t) {
            WigTableMod.log("adding the FLAC wavetable reader failed; FLAC tables won't load in devices", t);
        }
    }

    /** The one place Bitwig writes a table it has read: for the engine, and for Import Wavetables. */
    @Hook(target = dmB.class, method = "sxw(Ldmw;Ljava/io/OutputStream;)V", at = At.REPLACE_CALL,
            callOwner = dmB.class, call = "sxw(IILcom/bitwig/base/io/TBX;Ljava/io/OutputStream;)V",
            id = "write-flac-tables-as-float")
    public static void write(dmB writer, int frameSize, int frames, TBX samples, OutputStream out) {
        if (!(samples instanceof Samples flac)) {
            writer.sxw(frameSize, frames, samples, out);
            return;
        }
        try {
            out.write(WtCodec.encode(flac.table(frameSize, frames)));
        } catch (IOException e) {
            throw FlacTables.<RuntimeException>unchecked(e); // Bitwig catches IOException here and reports it
        }
    }

    private static final class Reader extends dmA {
        @Override
        public boolean PDZ(OVJ type) { // reads this file type
            return type instanceof eCN;
        }

        @Override
        public dmw PDZ(siX path) { // reads the header; the samples only when asked for
            try {
                FlacInfo info = info(path);
                int size = frameSize(path, info);
                return new Table(path, size, info.tableFrames(size));
            } catch (IOException e) {
                throw FlacTables.<RuntimeException>unchecked(e); // what Bitwig's own readers throw
            }
        }
    }

    private record Table(siX path, int size, int frames) implements dmw {
        @Override
        public int sxw() { // samples in one frame
            return size;
        }

        @Override
        public int PDZ() { // frames
            return frames;
        }

        @Override
        public String oUy() { // its name
            return path.KvU();
        }

        @Override
        public String upb() { // a subfolder for Import Wavetables: none
            return "";
        }

        @Override
        public TBX FUU() { // its samples, from the start
            try {
                float[] all = decode(path);
                if (all.length != size * frames) throw new IOException(path.VWV() + " is shorter than its header says");
                return new Samples(all);
            } catch (IOException e) {
                throw FlacTables.<RuntimeException>unchecked(e);
            }
        }
    }

    private static final class Samples implements TBX {
        private final float[] all;
        private int next;

        Samples(float[] all) {
            this.all = all;
        }

        @Override
        public float hHo() {
            return all[next++];
        }

        @Override
        public void close() {
            // nothing is open
        }

        Wavetable table(int size, int count) {
            List<float[]> frames = new ArrayList<>(count);
            for (int i = 0; i < count; i++) frames.add(java.util.Arrays.copyOfRange(all, i * size, (i + 1) * size));
            Wavetable w = new Wavetable(size, frames);
            w.format = Wavetable.SampleFormat.FLOAT32;
            return w;
        }
    }

    // ---------- Reading ----------

    static boolean is(File f) {
        return f.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".flac");
    }

    /**
     * The whole file for the editor, mixed to mono. {@code frameSize}: what a device cuts it at, 0 when it isn't a
     * table to Bitwig; unlike with WAVs that is never a guess of 256, so it counts as the file's own.
     */
    static WavImport.Wav read(File f, int frameSize) throws IOException {
        siX path = siX.oUy(f);
        FlacInfo info = info(path);
        return new WavImport.Wav(decode(path), info.sampleRate(), frameSize > 0 ? frameSize : info.declaredFrameSize());
    }

    private static FlacInfo info(siX path) throws IOException {
        try (InputStream in = new java.io.BufferedInputStream(path.sxw())) {
            return FlacInfo.read(in);
        }
    }

    /** The file's own frame size, else its folder's ("Wavetables 1024", Bitwig's rule for WAVs), else 2048. */
    private static int frameSize(siX path, FlacInfo info) {
        if (info.declaredFrameSize() > 0) return info.declaredFrameSize();
        for (siX folder = path.Nr(); folder != null; folder = folder.Nr()) { // Nr(): the folder it is in
            int size = FlacInfo.folderFrameSize(folder.VWV()); // VWV(): its name
            if (size > 0) return size;
        }
        return FlacInfo.DEFAULT_FRAME_SIZE;
    }

    /** All samples, mixed to mono, by Bitwig's FLAC decoder. It only opens files, so one in a package is copied out. */
    private static float[] decode(siX path) throws IOException {
        File f = path.TYk(); // the file, when it is one
        if (f != null) return decode(f);
        Path copy = Files.createTempFile("wigtable-", ".flac");
        try (InputStream in = path.sxw()) {
            Files.copy(in, copy, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            return decode(copy.toFile());
        } finally {
            Files.deleteIfExists(copy);
        }
    }

    private static float[] decode(File f) throws IOException {
        NativeAudioFrameReader in = NativeAudioDecoderMethod.cyM().PDZ(f, 0L);
        if (in == null) throw new IOException("Bitwig couldn't open " + f.getName());
        try {
            int channels = in.upb();
            long length = in.oUy(); // samples per channel
            if (length < 1 || channels < 1) throw new IOException(f.getName() + " doesn't say how long it is");
            if (length * channels > LONGEST) throw new IOException(f.getName() + " is too long for a wavetable");
            float[] all = new float[(int) length * channels];
            in.sxw(all, 0, (int) length); // interleaved
            if (channels == 1) return all;
            float[] mono = new float[(int) length];
            for (int i = 0; i < mono.length; i++) {
                double sum = 0;
                for (int c = 0; c < channels; c++) sum += all[i * channels + c];
                mono[i] = (float) (sum / channels);
            }
            return mono;
        } finally {
            in.close();
        }
    }

    /** Throws {@code t} as it is: Bitwig's methods throw IOException without saying so in the compile jar. */
    @SuppressWarnings("unchecked")
    private static <T extends Throwable> RuntimeException unchecked(Throwable t) throws T {
        throw (T) t;
    }
}
