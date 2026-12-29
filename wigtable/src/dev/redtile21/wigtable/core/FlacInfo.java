package dev.redtile21.wigtable.core;

import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a FLAC file's header says, without decoding it: so asking whether a file is a wavetable costs a few bytes. The
 * frame size is there when the file was made with {@code flac --keep-foreign-metadata} from a WAV that had one (its
 * {@code clm } chunk is then kept in an APPLICATION block).
 *
 * @param samples samples per channel, 0 when the file doesn't say
 * @param declaredFrameSize 0 when the file doesn't say
 */
public record FlacInfo(int sampleRate, int channels, int bits, long samples, int declaredFrameSize) {

    /** The frame size taken when neither the file nor its folder gives one: what Serum, Vital and Surge tables use. */
    public static final int DEFAULT_FRAME_SIZE = 2048;

    private static final Pattern CLM = Pattern.compile("<!>\\s*(\\d+)");
    private static final Pattern FOLDER = Pattern.compile("Wavetables\\s+(\\d{1,5})");
    private static final int STREAMINFO = 0;
    private static final int APPLICATION = 2;

    /** Reads the metadata blocks from the start of a file. The caller closes {@code in}. */
    public static FlacInfo read(InputStream in) throws IOException {
        DataInputStream d = new DataInputStream(in);
        try {
            byte[] tag = d.readNBytes(4);
            if (tag.length == 4 && tag[0] == 'I' && tag[1] == 'D' && tag[2] == '3') { // an ID3 tag some programs put first
                byte[] rest = new byte[6];
                d.readFully(rest);
                d.skipNBytes((rest[2] & 0x7F) << 21 | (rest[3] & 0x7F) << 14 | (rest[4] & 0x7F) << 7 | (rest[5] & 0x7F));
                tag = d.readNBytes(4);
            }
            if (!"fLaC".equals(new String(tag, StandardCharsets.US_ASCII))) throw new IOException("not a FLAC file");
            FlacInfo info = null;
            int declared = 0;
            boolean last = false;
            while (!last) {
                int head = d.readInt();
                last = head < 0; // the top bit
                int type = head >>> 24 & 0x7F;
                int length = head & 0xFFFFFF;
                if (type == STREAMINFO && length >= 18) {
                    d.skipNBytes(10); // block and frame sizes
                    long v = d.readLong(); // 20 bits rate, 3 channels - 1, 5 bits - 1, 36 samples
                    info = new FlacInfo((int) (v >>> 44), (int) (v >>> 41 & 7) + 1, (int) (v >>> 36 & 31) + 1,
                            v & 0xFFFFFFFFFL, 0);
                    d.skipNBytes(length - 18);
                } else if (type == APPLICATION && length <= 4096) {
                    byte[] block = new byte[length];
                    d.readFully(block);
                    String s = new String(block, StandardCharsets.ISO_8859_1);
                    if (s.startsWith("riffclm ")) {
                        Matcher m = CLM.matcher(s);
                        if (m.find()) declared = size(m.group(1));
                    }
                } else {
                    d.skipNBytes(length);
                }
            }
            if (info == null) throw new IOException("FLAC file without its stream information");
            return new FlacInfo(info.sampleRate, info.channels, info.bits, info.samples, declared);
        } catch (EOFException e) {
            throw new IOException("the FLAC file ends in its header", e);
        }
    }

    /** The size a folder's name gives, as Bitwig reads it for WAVs ("Wavetables 1024"); 0 for any other name. */
    public static int folderFrameSize(String folder) {
        Matcher m = FOLDER.matcher(folder == null ? "" : folder.strip());
        return m.matches() ? size(m.group(1)) : 0;
    }

    private static int size(String digits) {
        int n = digits.length() > 5 ? 0 : Integer.parseInt(digits);
        return Wavetable.isValidFrameSize(n) ? n : 0;
    }

    /**
     * How many frames of {@code frameSize} the file holds as a wavetable for a device. As with WAVs, only a mono file
     * that divides evenly is one; every other FLAC is an ordinary sample.
     *
     * @throws IOException says why it isn't a wavetable
     */
    public int tableFrames(int frameSize) throws IOException {
        if (channels != 1) throw new IOException("Channel count needs to be 1 for a wavetable");
        if (samples == 0) throw new IOException("The FLAC file doesn't say how long it is");
        if (samples % frameSize != 0) {
            throw new IOException("Not a wavetable: its length isn't a whole number of " + frameSize + "-sample frames");
        }
        long frames = samples / frameSize;
        if (frames > EditorModel.MAX_FRAMES) {
            throw new IOException("Not a wavetable: " + frames + " frames of " + frameSize + " samples (at most "
                    + EditorModel.MAX_FRAMES + ")");
        }
        return (int) frames;
    }
}
