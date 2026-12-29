package dev.redtile21.wigtable.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * An in-memory wavetable: a list of single-cycle frames of equal, power-of-two length, with samples as floats where
 * 1.0 is full scale. No Bitwig types: everything in core/ is testable offline.
 *
 * <p>{@link #format} and {@link #extraFlags}/{@link #metadata} remember how a loaded file was stored so it can be written
 * back byte for byte; new tables use {@link SampleFormat#INT16_FULL}, the format most of Bitwig's factory tables use.
 */
public final class Wavetable {

    /** Bitwig's factory tables use 32..2048; we accept the same range Surge's format allows in practice. */
    public static final int MIN_FRAME_SIZE = 32;
    public static final int MAX_FRAME_SIZE = 4096;
    /** u16 frame count in the header. The editor itself caps new tables lower (see DESIGN.md). */
    public static final int MAX_FRAMES = 0xFFFF;

    public enum SampleFormat {
        /** flags 0x0C: int16, full range (32768 = 1.0). 163 of 225 factory tables. */
        INT16_FULL,
        /** flags 0x04: int16, 15-bit scaling (16384 = 1.0). 51 factory tables; values may exceed 1.0. */
        INT16_15BIT,
        /** flags 0x00: float32. 1 factory table. */
        FLOAT32
    }

    private final int frameSize;
    private final List<float[]> frames;
    public SampleFormat format = SampleFormat.INT16_FULL;
    /** Flag bits we don't interpret (0x01 is-sample, 0x02 loop), kept for round trips. */
    public int extraFlags;
    /** Bytes after the sample data when flag 0x10 is set (Surge's XML metadata), kept verbatim; null if none. */
    public byte[] metadata;
    /** Whether the loaded file set flag 0x10 (metadata follows); written back as loaded. */
    public boolean metadataFlag;

    public Wavetable(int frameSize, List<float[]> frames) {
        if (!isValidFrameSize(frameSize)) {
            throw new IllegalArgumentException("frame size must be a power of two in " + MIN_FRAME_SIZE + ".."
                    + MAX_FRAME_SIZE + ": " + frameSize);
        }
        if (frames.isEmpty() || frames.size() > MAX_FRAMES) {
            throw new IllegalArgumentException("frame count out of range: " + frames.size());
        }
        for (float[] f : frames) {
            if (f.length != frameSize) throw new IllegalArgumentException("frame length " + f.length + " != " + frameSize);
        }
        this.frameSize = frameSize;
        this.frames = new ArrayList<>(frames);
    }

    public static boolean isValidFrameSize(int n) {
        return n >= MIN_FRAME_SIZE && n <= MAX_FRAME_SIZE && Integer.bitCount(n) == 1;
    }

    public int frameSize() {
        return frameSize;
    }

    public int frameCount() {
        return frames.size();
    }

    /** The live frame array: callers may edit it in place. */
    public float[] frame(int i) {
        return frames.get(i);
    }

    public List<float[]> frames() {
        return Collections.unmodifiableList(frames);
    }

    public Wavetable copy() {
        return snapshot(null);
    }

    /**
     * A copy to keep, not to edit: frames equal to those of {@code earlier} (another such copy, or null) are the same
     * arrays, so they take no more memory. Frames that moved because some were added or removed before them count too.
     */
    Wavetable snapshot(Wavetable earlier) {
        int moved = earlier == null ? 0 : earlier.frameCount() - frameCount();
        List<float[]> c = new ArrayList<>(frames.size());
        for (int i = 0; i < frames.size(); i++) {
            float[] f = frames.get(i);
            float[] same = sameFrame(earlier, i, f);
            if (same == null && moved != 0) same = sameFrame(earlier, i + moved, f);
            c.add(same != null ? same : f.clone());
        }
        Wavetable w = new Wavetable(frameSize, c);
        w.format = format;
        w.extraFlags = extraFlags;
        w.metadata = metadata == null ? null : metadata.clone();
        w.metadataFlag = metadataFlag;
        return w;
    }

    private static float[] sameFrame(Wavetable w, int i, float[] f) {
        return w != null && i >= 0 && i < w.frameCount() && Arrays.equals(w.frame(i), f) ? w.frame(i) : null;
    }
}
