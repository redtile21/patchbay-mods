package dev.redtile21.wavetableeditor.core;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads and writes Bitwig's native wavetable files ({@code .wt}): the "vawt" format Bitwig's own reader checks for
 * ("Invalid header, expected 'vawt'"), the same layout Surge uses.
 *
 * <pre>
 * offset 0  char[4] "vawt"
 *        4  u32 LE  frame size (samples per frame, power of two)
 *        8  u16 LE  frame count
 *       10  u16 LE  flags: 0x01 is-sample, 0x02 loop, 0x04 int16 data (else float32),
 *                          0x08 int16 uses full range (else 15-bit: 16384 = 1.0), 0x10 metadata follows
 *       12  samples, frame after frame, little endian
 *  [after]  metadata bytes (flag 0x10), kept verbatim
 * </pre>
 */
public final class WtCodec {

    public static final int FLAG_IS_SAMPLE = 0x01;
    public static final int FLAG_LOOP = 0x02;
    public static final int FLAG_INT16 = 0x04;
    public static final int FLAG_INT16_FULL = 0x08;
    public static final int FLAG_METADATA = 0x10;
    private static final int KNOWN_FORMAT_FLAGS = FLAG_INT16 | FLAG_INT16_FULL | FLAG_METADATA;
    private static final int HEADER = 12;

    private WtCodec() {
    }

    public static Wavetable read(Path file) throws IOException {
        return decode(Files.readAllBytes(file));
    }

    public static Wavetable decode(byte[] bytes) throws IOException {
        if (bytes.length < HEADER || bytes[0] != 'v' || bytes[1] != 'a' || bytes[2] != 'w' || bytes[3] != 't') {
            throw new IOException("not a .wt file (expected 'vawt' header)");
        }
        ByteBuffer b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        long frameSize = Integer.toUnsignedLong(b.getInt(4));
        int count = Short.toUnsignedInt(b.getShort(8));
        int flags = Short.toUnsignedInt(b.getShort(10));
        if (frameSize > Wavetable.MAX_FRAME_SIZE || !Wavetable.isValidFrameSize((int) frameSize)) {
            throw new IOException("unsupported frame size " + frameSize);
        }
        if (count == 0) throw new IOException("table has no frames");
        boolean int16 = (flags & FLAG_INT16) != 0;
        int bps = int16 ? 2 : 4;
        long dataLen = frameSize * count * bps;
        if (HEADER + dataLen > bytes.length) {
            throw new IOException("file is truncated: " + bytes.length + " bytes, header says " + (HEADER + dataLen));
        }
        float scale = (flags & FLAG_INT16_FULL) != 0 ? 32768f : 16384f;
        int n = (int) frameSize;
        List<float[]> frames = new ArrayList<>(count);
        int p = HEADER;
        for (int f = 0; f < count; f++) {
            float[] fr = new float[n];
            for (int i = 0; i < n; i++) {
                if (int16) {
                    fr[i] = b.getShort(p) / scale;
                    p += 2;
                } else {
                    fr[i] = b.getFloat(p);
                    p += 4;
                }
            }
            frames.add(fr);
        }
        Wavetable w = new Wavetable(n, frames);
        w.format = !int16 ? Wavetable.SampleFormat.FLOAT32
                : (flags & FLAG_INT16_FULL) != 0 ? Wavetable.SampleFormat.INT16_FULL : Wavetable.SampleFormat.INT16_15BIT;
        w.extraFlags = flags & ~KNOWN_FORMAT_FLAGS;
        w.metadataFlag = (flags & FLAG_METADATA) != 0;
        if (w.metadataFlag || p < bytes.length) {
            byte[] tail = new byte[bytes.length - p];
            System.arraycopy(bytes, p, tail, 0, tail.length);
            w.metadata = tail;
        }
        return w;
    }

    public static byte[] encode(Wavetable w) {
        int n = w.frameSize();
        int count = w.frameCount();
        boolean int16 = w.format != Wavetable.SampleFormat.FLOAT32;
        int bps = int16 ? 2 : 4;
        byte[] meta = w.metadata == null ? new byte[0] : w.metadata;
        int flags = w.extraFlags & ~KNOWN_FORMAT_FLAGS;
        if (int16) flags |= FLAG_INT16;
        if (w.format == Wavetable.SampleFormat.INT16_FULL) flags |= FLAG_INT16_FULL;
        if (w.metadataFlag) flags |= FLAG_METADATA;

        ByteBuffer b = ByteBuffer.allocate(HEADER + n * count * bps + meta.length).order(ByteOrder.LITTLE_ENDIAN);
        b.put((byte) 'v').put((byte) 'a').put((byte) 'w').put((byte) 't');
        b.putInt(n);
        b.putShort((short) count);
        b.putShort((short) flags);
        float scale = w.format == Wavetable.SampleFormat.INT16_FULL ? 32768f : 16384f;
        for (int f = 0; f < count; f++) {
            float[] fr = w.frame(f);
            for (int i = 0; i < n; i++) {
                if (int16) {
                    b.putShort(toInt16(fr[i], scale));
                } else {
                    b.putFloat(fr[i]);
                }
            }
        }
        b.put(meta);
        return b.array();
    }

    /**
     * Writes atomically (temp file, then rename) so Bitwig never sees a half-written table. Overwrite confirmation is
     * the caller's job.
     */
    public static void write(Wavetable w, Path file) throws IOException {
        byte[] bytes = encode(w);
        Path dir = file.toAbsolutePath().getParent();
        if (dir != null) Files.createDirectories(dir);
        Path tmp = Files.createTempFile(dir, ".wt-", ".tmp");
        try {
            try (OutputStream out = Files.newOutputStream(tmp)) {
                out.write(bytes);
            }
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicUnsupported) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    /** Round to nearest, clamp to int16. Exact inverse of the reader for any value it produced. */
    static short toInt16(float x, float scale) {
        float v = x * scale;
        if (Float.isNaN(v)) return 0;
        long r = Math.round((double) v);
        if (r > Short.MAX_VALUE) r = Short.MAX_VALUE;
        if (r < Short.MIN_VALUE) r = Short.MIN_VALUE;
        return (short) r;
    }
}
