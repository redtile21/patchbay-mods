package dev.redtile21.wigtable.core;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * WAV wavetables: PCM (8, 16, 24, 32 bit) and float (32, 64 bit), plain or extensible, any channel count (mixed to
 * mono). The frame size comes from the {@code clm } chunk that Serum and Vital write ({@code "<!>2048 ..."}); without
 * one the caller's frame size is used. A file shorter than one frame is taken as a single cycle.
 */
public final class WavImport {

    private static final Pattern CLM = Pattern.compile("<!>\\s*(\\d+)");

    private WavImport() {
    }

    /** The decoded audio, mono, and the frame size the file declares (0 if none). */
    public record Wav(float[] samples, int sampleRate, int declaredFrameSize) {
    }

    /** The table, and how many frames were left out beyond {@link EditorModel#MAX_FRAMES}. */
    public record Result(Wavetable table, int droppedFrames, int frameSize, boolean declared) {
    }

    public static Wav read(Path file) throws IOException {
        return decode(Files.readAllBytes(file));
    }

    public static Wav decode(byte[] bytes) throws IOException {
        ByteBuffer b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (bytes.length < 12 || !tag(bytes, 0, "RIFF") || !tag(bytes, 8, "WAVE")) {
            throw new IOException("not a WAV file (expected RIFF/WAVE)");
        }
        int format = -1;
        int channels = 0;
        int rate = 0;
        int bits = 0;
        int dataAt = -1;
        int dataLen = 0;
        int declared = 0;
        long next = 12; // long: a file written as a stream can say any length up to 0xFFFFFFFF
        while (next + 8 <= bytes.length) {
            int p = (int) next;
            String id = new String(bytes, p, 4, StandardCharsets.US_ASCII);
            long len = b.getInt(p + 4) & 0xFFFFFFFFL;
            int body = p + 8;
            long end = Math.min(bytes.length, body + len);
            switch (id) {
                case "fmt " -> {
                    if (len < 16) throw new IOException("short fmt chunk");
                    format = b.getShort(body) & 0xFFFF;
                    channels = b.getShort(body + 2) & 0xFFFF;
                    rate = b.getInt(body + 4);
                    bits = b.getShort(body + 14) & 0xFFFF;
                    if (format == 0xFFFE && len >= 26) format = b.getShort(body + 24) & 0xFFFF; // extensible: sub-format
                }
                case "data" -> {
                    dataAt = body;
                    dataLen = (int) (end - body);
                }
                case "clm " -> {
                    Matcher m = CLM.matcher(new String(bytes, body, (int) (end - body), StandardCharsets.US_ASCII));
                    if (m.find()) declared = Integer.parseInt(m.group(1));
                }
                default -> {
                    // other chunks (LIST, smpl, cue, uhWT, ...) are not needed
                }
            }
            next = body + len + (len & 1); // chunks are word aligned
        }
        if (format < 0 || dataAt < 0) throw new IOException("WAV file without fmt or data chunk");
        if (channels < 1) throw new IOException("WAV file with no channels");
        boolean pcm = format == 1;
        boolean flt = format == 3;
        if (!(pcm && (bits == 8 || bits == 16 || bits == 24 || bits == 32)) && !(flt && (bits == 32 || bits == 64))) {
            throw new IOException("unsupported WAV sample format " + format + " / " + bits + " bit");
        }
        int bytesPer = bits / 8;
        int frames = dataLen / (bytesPer * channels);
        float[] out = new float[frames];
        for (int i = 0; i < frames; i++) {
            double sum = 0;
            for (int c = 0; c < channels; c++) {
                int at = dataAt + (i * channels + c) * bytesPer;
                sum += sample(b, at, bits, flt);
            }
            out[i] = (float) (sum / channels);
        }
        return new Wav(out, rate, declared);
    }

    private static double sample(ByteBuffer b, int at, int bits, boolean flt) {
        if (flt) return bits == 32 ? b.getFloat(at) : b.getDouble(at);
        return switch (bits) {
            case 8 -> ((b.get(at) & 0xFF) - 128) / 128.0;
            case 16 -> b.getShort(at) / 32768.0;
            case 24 -> ((b.get(at) & 0xFF) | ((b.get(at + 1) & 0xFF) << 8) | (b.get(at + 2) << 16)) / 8388608.0;
            default -> b.getInt(at) / 2147483648.0;
        };
    }

    private static boolean tag(byte[] bytes, int at, String t) {
        for (int i = 0; i < 4; i++) if (bytes[at + i] != t.charAt(i)) return false;
        return true;
    }

    /**
     * Cuts the audio into frames: the declared frame size if it is one we support, else {@code fallbackSize}. Audio
     * shorter than a frame is one cycle, stretched to {@code fallbackSize}. Frames past {@link EditorModel#MAX_FRAMES}
     * are dropped (and counted).
     */
    public static Result toWavetable(Wav wav, int fallbackSize) {
        boolean declared = Wavetable.isValidFrameSize(wav.declaredFrameSize());
        int size = declared ? wav.declaredFrameSize() : fallbackSize;
        float[] s = wav.samples();
        List<float[]> frames = new ArrayList<>();
        int dropped = 0;
        if (s.length < size) {
            frames.add(stretch(s, fallbackSize));
            size = fallbackSize;
        } else {
            int count = s.length / size;
            dropped = Math.max(0, count - EditorModel.MAX_FRAMES);
            for (int i = 0; i < count - dropped; i++) {
                float[] f = new float[size];
                System.arraycopy(s, i * size, f, 0, size);
                frames.add(f);
            }
        }
        return new Result(new Wavetable(size, frames), dropped, size, declared);
    }

    /**
     * The frame size to cut {@code wav} at: what the file says; else what Bitwig's own reader takes ({@code bitwig}, 0
     * when it can't read the file), so the frames are the ones that play; else {@code setting}. Bitwig answers 256 when
     * nothing tells it the size, so for a file from the browser 256 counts as not knowing. For the table a device is
     * playing ({@code playing}) it is what is heard, unless that makes more frames than a table here holds.
     */
    public static int frameSize(Wav wav, int bitwig, int setting, boolean playing) {
        if (Wavetable.isValidFrameSize(wav.declaredFrameSize())) return wav.declaredFrameSize();
        if (!Wavetable.isValidFrameSize(bitwig)) return setting;
        if (bitwig != BITWIG_DEFAULT) return bitwig;
        return playing && wav.samples().length / bitwig <= EditorModel.MAX_FRAMES ? bitwig : setting;
    }

    /** The frame size Bitwig takes for a WAV that doesn't say. */
    public static final int BITWIG_DEFAULT = 256;

    /** One cycle of any length to {@code size} samples (linear interpolation, the cycle wrapping round). */
    static float[] stretch(float[] cycle, int size) {
        float[] out = new float[size];
        int n = cycle.length;
        if (n == 0) return out;
        for (int i = 0; i < size; i++) {
            double x = (double) i * n / size;
            int i0 = (int) x;
            double t = x - i0;
            out[i] = (float) ((1 - t) * cycle[i0 % n] + t * cycle[(i0 + 1) % n]);
        }
        return out;
    }
}
