package dev.redtile21.wavetableeditor.core;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The editor's state, independent of Bitwig: the table being edited, the selected frame, where it came from and
 * where it will be saved, and a snapshot Undo (one step per stroke or command). Views read it and repaint on
 * {@link #addListener change}; every edit goes through here.
 */
public final class EditorModel {

    /** New tables never get more frames than this (Bitwig's own tables go to 446; 256 is the common editor limit). */
    public static final int MAX_FRAMES = 256;
    public static final int[] FRAME_SIZES = {256, 512, 1024, 2048};
    private static final int UNDO_DEPTH = 64;

    private Wavetable table = new Wavetable(2048, List.of(FrameOps.shape(FrameOps.Shape.SINE, 2048)));
    private int selected;
    /** The file the table was opened from, or null for a new one. */
    private File source;
    /** Opened from Bitwig's own content: never written; saving makes a copy. */
    private boolean sourceReadOnly;
    private String name = "Untitled";
    private boolean dirty;
    /** Frames the morph keeps; the others are filled in between them. Saved in the sidecar. */
    private SortedSet<Integer> keyframes = new TreeSet<>();
    private Morph.Mode morphMode = Morph.Mode.SPECTRAL;
    private TableMode tableMode = TableMode.AUDIO;
    /**
     * Frames drawn as steps or curves, by frame: kept so they stay editable. An entry counts only while its frame still
     * is its render ({@link #drawn(int)}), so drawing on the frame, processing it or moving frames around simply ends
     * it.
     */
    private SortedMap<Integer, Drawn> drawn = new TreeMap<>();
    /** The kind of the last {@link #changeDrawn} (null after any other edit): a run of one kind is one Undo step. */
    private Object drawnRun;

    /**
     * What a table is for. The samples are the same either way; LFO changes how they are shown (0..1: sample
     * = 2·value − 1, as the Wavetable LFO reads them) and edited: exact shapes, resizing in time, Normalize fitting the
     * table to 0..1. Saved in the sidecar.
     */
    public enum TableMode { AUDIO, LFO }

    /** One Undo step: the table, its keyframes and its drawn frames. */
    private record State(Wavetable table, SortedSet<Integer> keyframes, SortedMap<Integer, Drawn> drawn) {
    }

    private State state() {
        return new State(table, keyframes, drawn);
    }

    private void restore(State s) {
        table = s.table();
        keyframes = new TreeSet<>(s.keyframes());
        drawn = new TreeMap<>(s.drawn());
        drawnRun = null;
    }

    private final Deque<State> undo = new ArrayDeque<>();
    private final Deque<State> redo = new ArrayDeque<>();

    /** A modifier being previewed: the table before it is the top of {@link #undo}. */
    private boolean previewing;
    private int previewFrame;
    private Deque<State> previewRedo;
    private boolean previewWasDirty;
    private final List<Runnable> listeners = new ArrayList<>();

    public void addListener(Runnable r) {
        listeners.add(r);
    }

    public void removeListener(Runnable r) {
        listeners.remove(r);
    }

    private void changed() {
        for (Runnable r : new ArrayList<>(listeners)) r.run();
    }

    // ----- reading -----

    public Wavetable table() {
        return table;
    }

    public int selected() {
        return selected;
    }

    public float[] selectedFrame() {
        return table.frame(selected);
    }

    public File source() {
        return source;
    }

    public boolean sourceReadOnly() {
        return sourceReadOnly;
    }

    public String name() {
        return name;
    }

    public boolean dirty() {
        return dirty;
    }

    public SortedSet<Integer> keyframes() {
        return Collections.unmodifiableSortedSet(keyframes);
    }

    public boolean isKeyframe(int frame) {
        return keyframes.contains(frame);
    }

    public Morph.Mode morphMode() {
        return morphMode;
    }

    public boolean canUndo() {
        return !undo.isEmpty();
    }

    public boolean canRedo() {
        return !redo.isEmpty();
    }

    // ----- loading -----

    /** Starts a new table: {@code frames} copies of a basic shape. */
    public void newTable(FrameOps.Shape shape, int frameSize, int frames) {
        List<float[]> list = new ArrayList<>();
        float[] f = FrameOps.shape(shape, frameSize);
        for (int i = 0; i < frames; i++) list.add(f.clone());
        replace(new Wavetable(frameSize, list), null, false, "Untitled");
        dirty = true;
        changed();
    }

    /** Starts a new, unsaved table from a ready-made one. */
    public void newTable(Wavetable w, String newName) {
        replace(w, null, false, newName);
        dirty = true;
        changed();
    }

    /** Opens a file. {@code readOnly}: Bitwig's own content, which is only ever copied. */
    public void open(File file, boolean readOnly) throws IOException {
        Wavetable w = WtCodec.read(file.toPath());
        replace(w, file, readOnly, baseName(file));
        Sidecar.Data d = Sidecar.read(file);
        if (d != null) {
            for (int k : d.keyframes()) if (k < w.frameCount()) keyframes.add(k);
            for (Map.Entry<Integer, Drawn> e : d.drawn().entrySet()) {
                if (e.getKey() < w.frameCount()) drawn.put(e.getKey(), e.getValue());
            }
            morphMode = d.mode();
            tableMode = d.lfo() ? TableMode.LFO : TableMode.AUDIO;
        }
        changed();
    }

    private void replace(Wavetable w, File src, boolean readOnly, String newName) {
        table = w;
        selected = 0;
        source = src;
        sourceReadOnly = readOnly;
        name = newName;
        dirty = false;
        keyframes = new TreeSet<>();
        drawn = new TreeMap<>();
        drawnRun = null;
        tableMode = TableMode.AUDIO;
        previewing = false;
        undo.clear();
        redo.clear();
    }

    // ----- editing (each public edit is one Undo step) -----

    /** Call before a stroke or command: snapshots the table for Undo. */
    public void beginEdit() {
        previewing = false; // another edit applies the preview that was showing
        drawnRun = null;
        undo.push(new State(table.copy(), new TreeSet<>(keyframes), new TreeMap<>(drawn)));
        while (undo.size() > UNDO_DEPTH) undo.removeLast();
        redo.clear();
    }

    /** Draws into the selected frame (part of a stroke started with {@link #beginEdit}). */
    public void drawSegment(double x0, double y0, double x1, double y1) {
        FrameOps.drawSegment(selectedFrame(), x0, y0, x1, y1);
        dirty = true;
        changed();
    }

    /**
     * The line tool: puts the selected frame back as it was when the stroke began ({@link #beginEdit}), then draws one
     * straight segment, so dragging moves the line instead of smearing it.
     */
    public void redrawLine(double x0, double y0, double x1, double y1) {
        Wavetable start = undo.isEmpty() ? null : undo.peek().table();
        if (start != null && start.frameSize() == table.frameSize() && start.frameCount() == table.frameCount()) {
            System.arraycopy(start.frame(selected), 0, selectedFrame(), 0, table.frameSize());
        }
        drawSegment(x0, y0, x1, y1);
    }

    /**
     * The shape tool: puts the selected frame back as it was when the stroke began ({@link #beginEdit}), then paints
     * {@code shape} into it ({@link FrameOps#paintShape}), so dragging resizes the shape instead of stacking it.
     */
    public void repaintShape(Waveform shape, double x0, double x1, int cycles, double yFrom, double yTo) {
        Wavetable start = undo.isEmpty() ? null : undo.peek().table();
        if (start != null && start.frameSize() == table.frameSize() && start.frameCount() == table.frameCount()) {
            System.arraycopy(start.frame(selected), 0, selectedFrame(), 0, table.frameSize());
        }
        FrameOps.paintShape(selectedFrame(), shape, x0, x1, cycles, yFrom, yTo);
        dirty = true;
        changed();
    }

    public void select(int frame) {
        int f = Math.max(0, Math.min(table.frameCount() - 1, frame));
        if (f == selected) return;
        previewing = false; // picking another frame applies the preview
        drawnRun = null;
        selected = f;
        changed();
    }

    /** Inserts a copy of the selected frame after it and selects the copy. */
    public boolean duplicateFrame() {
        if (table.frameCount() >= MAX_FRAMES) return false;
        beginEdit();
        List<float[]> frames = new ArrayList<>(table.frames());
        frames.add(selected + 1, selectedFrame().clone());
        setFrames(table.frameSize(), frames);
        shiftKeyframes(selected + 1, +1);
        Drawn here = drawn.get(selected);
        drawn = shifted(drawn, selected + 1, +1);
        if (here != null) drawn.put(selected + 1, here);
        selected++;
        changed();
        return true;
    }

    /**
     * Sets the number of frames, as one Undo step. Plain: frames are cut from the end, or copies of the last frame
     * added (key frames past the end are dropped). {@code stretch}: the table's evolution is spread over the new count
     * (frame i reads position i·(old − 1)/(count − 1), blended from its neighbours in the morph mode), and each key frame
     * moves to its place in the new count, keeping its exact content. False when nothing changes.
     */
    public boolean setFrameCount(int count, boolean stretch) {
        int old = table.frameCount();
        count = Math.max(1, Math.min(MAX_FRAMES, count));
        if (count == old) return false;
        beginEdit();
        List<float[]> frames = new ArrayList<>(count);
        SortedSet<Integer> keys = new TreeSet<>();
        SortedMap<Integer, Drawn> keptDrawn = new TreeMap<>();
        if (!stretch || old == 1 || count == 1) {
            for (int i = 0; i < count; i++) frames.add(table.frame(Math.min(i, old - 1)).clone());
            for (int k : keyframes) if (k < count) keys.add(k);
            for (int i = 0; i < count; i++) {
                Drawn st = drawn(Math.min(i, old - 1)); // the copies of the last frame are drawn the same way
                if (st != null) keptDrawn.put(i, st);
            }
        } else {
            double scale = (old - 1.0) / (count - 1);
            for (int i = 0; i < count; i++) {
                double p = i * scale;
                int a = (int) Math.floor(p);
                double t = p - a;
                frames.add(t < 1e-9 || a >= old - 1 ? table.frame(Math.min(a, old - 1)).clone()
                        : Morph.between(table.frame(a), table.frame(a + 1), t, morphMode));
            }
            for (int k : keyframes) {
                int to = (int) Math.round(k / scale);
                System.arraycopy(table.frame(k), 0, frames.get(to), 0, table.frameSize());
                keys.add(to);
                Drawn st = drawn(k);
                if (st != null) keptDrawn.put(to, st);
            }
        }
        setFrames(table.frameSize(), frames);
        keyframes = keys;
        drawn = keptDrawn;
        selected = stretch && old > 1 && count > 1 ? (int) Math.round(selected * (count - 1.0) / (old - 1))
                : Math.min(selected, count - 1);
        changed();
        return true;
    }

    public boolean deleteFrame() {
        if (table.frameCount() <= 1) return false;
        beginEdit();
        List<float[]> frames = new ArrayList<>(table.frames());
        frames.remove(selected);
        setFrames(table.frameSize(), frames);
        keyframes.remove(selected);
        shiftKeyframes(selected + 1, -1);
        drawn.remove(selected);
        drawn = shifted(drawn, selected + 1, -1);
        selected = Math.min(selected, frames.size() - 1);
        changed();
        return true;
    }

    /** Resamples every frame to {@code size}: band-limited ({@link FrameOps#resample}), in time for an LFO table. */
    public void setFrameSize(int size) {
        if (size == table.frameSize() || !Wavetable.isValidFrameSize(size)) return;
        beginEdit();
        List<float[]> frames = new ArrayList<>();
        for (int i = 0; i < table.frameCount(); i++) {
            float[] f = table.frame(i);
            Drawn st = drawn(i);
            frames.add(st != null ? st.render(size) // steps and curves are drawn again at the new size, exactly
                    : lfo() ? FrameOps.resampleTime(f, size) : FrameOps.resample(f, size));
        }
        SortedMap<Integer, Drawn> kept = validDrawn();
        setFrames(size, frames);
        drawn = kept;
        changed();
    }

    /** Replaces the selected frame with a basic shape. */
    public void setShape(FrameOps.Shape shape) {
        beginEdit();
        System.arraycopy(FrameOps.shape(shape, table.frameSize()), 0, selectedFrame(), 0, table.frameSize());
        dirty = true;
        changed();
    }

    public void normalizeTable() {
        beginEdit();
        if (lfo()) FrameOps.fitRange(table);
        else FrameOps.normalizeTable(table, 0.98f);
        dirty = true;
        changed();
    }

    public void removeDc() {
        beginEdit();
        for (float[] f : table.frames()) FrameOps.removeDc(f);
        dirty = true;
        changed();
    }

    private static SortedMap<Integer, Drawn> shifted(SortedMap<Integer, Drawn> m, int from, int by) {
        SortedMap<Integer, Drawn> out = new TreeMap<>();
        for (Map.Entry<Integer, Drawn> e : m.entrySet()) out.put(e.getKey() >= from ? e.getKey() + by : e.getKey(), e.getValue());
        return out;
    }

    // ----- steps and curves -----

    /** What frame {@code frame} was drawn from (steps or a curve), or null when it is (by now) plain samples. */
    public Drawn drawn(int frame) {
        Drawn d = drawn.get(frame);
        return d != null && frame >= 0 && frame < table.frameCount() && d.matches(table.frame(frame)) ? d : null;
    }

    /** Frame {@code frame}'s steps, or null when it isn't drawn as steps. */
    public Steps steps(int frame) {
        return drawn(frame) instanceof Steps st ? st : null;
    }

    /** Frame {@code frame}'s curve, or null when it isn't drawn as a curve. */
    public Curve curve(int frame) {
        return drawn(frame) instanceof Curve c ? c : null;
    }

    public Steps selectedSteps() {
        return steps(selected);
    }

    public Curve selectedCurve() {
        return curve(selected);
    }

    /** Every frame still drawn as steps or a curve. */
    public SortedMap<Integer, Drawn> validDrawn() {
        SortedMap<Integer, Drawn> out = new TreeMap<>();
        for (int f : drawn.keySet()) {
            Drawn d = drawn(f);
            if (d != null) out.put(f, d);
        }
        return out;
    }

    /** Draws the selected frame as {@code d} (part of a stroke started with {@link #beginEdit}). */
    public void setDrawn(Drawn d) {
        float[] r = d.render(table.frameSize());
        System.arraycopy(r, 0, selectedFrame(), 0, r.length);
        drawn.put(selected, d);
        dirty = true;
        changed();
    }

    /**
     * Draws the selected frame as {@code d}, as an Undo step; changes of the same {@code kind} in a row (dragging the
     * Glide amount, say) make one Undo step, until another edit or another frame.
     */
    public void changeDrawn(Object kind, Drawn d) {
        if (kind == null || !Objects.equals(kind, drawnRun) || previewing) {
            beginEdit();
            drawnRun = kind;
        }
        setDrawn(d);
    }

    /** Moves every keyframe at or after {@code from} by {@code by} frames. */
    private void shiftKeyframes(int from, int by) {
        SortedSet<Integer> moved = new TreeSet<>();
        for (int k : keyframes) moved.add(k >= from ? k + by : k);
        keyframes = moved;
    }

    // ----- keyframes and morph -----

    /** Marks the selected frame as a keyframe, or unmarks it. */
    public void toggleKeyframe() {
        beginEdit();
        if (!keyframes.remove(selected)) keyframes.add(selected);
        dirty = true;
        changed();
    }

    public TableMode tableMode() {
        return tableMode;
    }

    public boolean lfo() {
        return tableMode == TableMode.LFO;
    }

    /**
     * Makes this an audio or an LFO table (the samples stay as they are; unsaved until saved). An LFO table also
     * morphs by crossfade (a spectral blend of steps rings) and is stored as 32-bit float, so step levels are exact.
     */
    public void setTableMode(TableMode mode) {
        if (mode == null || mode == tableMode) return;
        tableMode = mode;
        if (mode == TableMode.LFO) {
            morphMode = Morph.Mode.CROSSFADE;
            table.format = Wavetable.SampleFormat.FLOAT32;
        }
        dirty = true;
        changed();
    }

    public void setMorphMode(Morph.Mode mode) {
        if (mode == null || mode == morphMode) return;
        morphMode = mode;
        dirty = true;
        changed();
    }

    /** Fills every frame that isn't a keyframe from the keyframes around it. False (nothing done) without keyframes. */
    public boolean morph() {
        if (keyframes.isEmpty()) return false;
        beginEdit();
        Morph.fill(table, keyframes, morphMode);
        dirty = true;
        changed();
        return true;
    }

    // ----- harmonics and processing -----

    /** Sets one harmonic of the selected frame (part of a stroke started with {@link #beginEdit}). */
    public void setHarmonic(int h, double amplitude) {
        Harmonics.setHarmonic(selectedFrame(), h, amplitude);
        dirty = true;
        changed();
    }

    /** Frame processing, one Undo step, on the selected frame or every frame. */
    public enum Process { REVERSE, INVERT, SMOOTH }

    /** Smooth's width in harmonics: harmonic 16 keeps 61 %, 32 keeps 14 %, 48 about 1 %. */
    public static final double SMOOTH_WIDTH = 16;

    public void process(Process p, boolean allFrames) {
        process(p, allFrames, SMOOTH_WIDTH);
    }

    /** As {@link #process(Process, boolean)}; {@code width} is Smooth's width in harmonics (ignored otherwise). */
    public void process(Process p, boolean allFrames, double width) {
        double smoothWidth = Double.isFinite(width) && width > 0 ? width : SMOOTH_WIDTH;
        beginEdit();
        List<float[]> frames = allFrames ? table.frames() : List.of(selectedFrame());
        for (float[] f : frames) {
            switch (p) {
                case REVERSE -> FrameOps.reverse(f);
                case INVERT -> FrameOps.invert(f);
                case SMOOTH -> FrameOps.smooth(f, smoothWidth);
            }
        }
        dirty = true;
        changed();
    }

    // ----- modifiers, previewed -----

    /** Where a modifier goes: the selected frame, every frame, or every frame with its amounts swept start to end. */
    public enum Scope { FRAME, ALL, SWEEP }

    public boolean previewing() {
        return previewing;
    }

    /**
     * Shows {@code m} (a modifier or a shape) applied, from the table as it was before the preview began (so changing an amount replaces the
     * last preview instead of stacking). The first call starts the preview and its Undo step; {@link #applyPreview}
     * keeps it, {@link #cancelPreview} (or Undo) drops it, and any other edit applies it.
     *
     * @param fromSelected for All and Sweep: every frame starts as a copy of the selected frame (one frame becomes an
     *                     evolving table), instead of from its own content
     */
    public void preview(Transform m, double[] start, double[] end, Scope scope, boolean fromSelected) {
        if (!previewing) {
            previewRedo = new ArrayDeque<>(redo);
            previewWasDirty = dirty;
            beginEdit();
            previewing = true;
            previewFrame = selected;
        }
        Wavetable base = undo.peek().table();
        int count = table.frameCount();
        int size = table.frameSize();
        if (base.frameCount() != count || base.frameSize() != size) return;
        float[] source = base.frame(previewFrame);
        for (int i = 0; i < count; i++) {
            float[] from = fromSelected && scope != Scope.FRAME ? source : base.frame(i);
            float[] out = switch (scope) {
                case FRAME -> i == previewFrame ? m.apply(from, lfo(), start) : from;
                case ALL -> m.apply(from, lfo(), start);
                case SWEEP -> m.apply(from, lfo(), m.between(start, end, count == 1 ? 1 : i / (count - 1.0)));
            };
            System.arraycopy(out, 0, table.frame(i), 0, size);
        }
        dirty = true;
        changed();
    }

    /** Keeps the preview (it is already one Undo step). False when there was none. */
    public boolean applyPreview() {
        if (!previewing) return false;
        previewing = false;
        changed();
        return true;
    }

    /** Drops the preview: the table, Redo and the unsaved mark as they were before it. */
    public void cancelPreview() {
        if (!previewing) return;
        previewing = false;
        restore(undo.pop());
        redo.clear();
        redo.addAll(previewRedo);
        dirty = previewWasDirty;
        changed();
    }

    // ----- import -----

    /** Starts a new, unsaved table from a WAV file (frame size from its clm chunk, else {@code fallbackSize}). */
    public WavImport.Result importWav(File wav, int fallbackSize) throws IOException {
        WavImport.Result r = WavImport.toWavetable(WavImport.read(wav.toPath()), fallbackSize);
        replace(r.table(), null, false, baseName(wav).replaceAll("(?i)\\.wav$", ""));
        dirty = true;
        changed();
        return r;
    }

    private void setFrames(int size, List<float[]> frames) {
        Wavetable w = new Wavetable(size, frames);
        w.format = table.format;
        table = w;
        dirty = true;
    }

    public void undo() {
        if (previewing) {
            cancelPreview();
            return;
        }
        if (undo.isEmpty()) return;
        redo.push(state());
        restore(undo.pop());
        selected = Math.min(selected, table.frameCount() - 1);
        dirty = true;
        changed();
    }

    public void redo() {
        previewing = false;
        if (redo.isEmpty()) return;
        undo.push(state());
        restore(redo.pop());
        selected = Math.min(selected, table.frameCount() - 1);
        dirty = true;
        changed();
    }

    // ----- saving -----

    /**
     * Where Save writes: the opened file when it is one of the user's own, else {@code <folder>/<name>.wt}
     * (Bitwig's own tables are never written).
     */
    public File saveTarget(File folder) {
        if (source != null && !sourceReadOnly) return source;
        return new File(folder, safeFileName(name) + ".wt");
    }

    /** {@code <folder>/<name> 2.wt}, {@code <name> 3.wt}, ...: the first name not taken. */
    public File newNameTarget(File folder) {
        String base = safeFileName(name).replaceAll(" \\d+$", "");
        for (int i = 2; i < 10_000; i++) {
            File f = new File(folder, base + " " + i + ".wt");
            if (!f.exists()) return f;
        }
        throw new IllegalStateException("no free name for " + base);
    }

    /** Writes the table; afterwards the file is the table's own source (later saves go there). */
    /** How Save stores samples (a setting). */
    public enum SaveFormat { AS_OPENED, INT16, FLOAT32 }

    /**
     * The sample format a save uses. 16-bit is full range unless the table peaks above 1.0; then it uses Bitwig's
     * 15-bit scaling (16384 = 1.0, room up to 2.0) rather than clipping. "As opened" keeps a float or 15-bit table's
     * format; new tables are 16-bit.
     */
    public static Wavetable.SampleFormat formatFor(Wavetable t, SaveFormat pref) {
        if (pref == SaveFormat.FLOAT32 || pref == SaveFormat.AS_OPENED && t.format == Wavetable.SampleFormat.FLOAT32) {
            return Wavetable.SampleFormat.FLOAT32;
        }
        if (pref == SaveFormat.AS_OPENED && t.format == Wavetable.SampleFormat.INT16_15BIT) {
            return Wavetable.SampleFormat.INT16_15BIT;
        }
        return peak(t) > 1.0 ? Wavetable.SampleFormat.INT16_15BIT : Wavetable.SampleFormat.INT16_FULL;
    }

    /** The loudest a 16-bit table can be: Bitwig's 15-bit scaling, 32767 / 16384. */
    public static final double INT16_LIMIT = 32767.0 / 16384.0;

    /** The table's largest absolute sample (1.0 is full scale). */
    public double peak() {
        return peak(table);
    }

    public static double peak(Wavetable t) {
        double p = 0;
        for (float[] f : t.frames()) for (float v : f) p = Math.max(p, Math.abs(v));
        return p;
    }

    public void saveTo(File file) throws IOException {
        saveTo(file, SaveFormat.AS_OPENED);
    }

    public void saveTo(File file, SaveFormat pref) throws IOException {
        previewing = false; // what is saved is what shows
        table.format = formatFor(table, pref);
        Path p = file.toPath();
        WtCodec.write(table, p);
        Sidecar.write(file, new Sidecar.Data(keyframes, morphMode, lfo(), validDrawn()));
        source = file;
        sourceReadOnly = false;
        name = baseName(file);
        dirty = false;
        changed();
    }

    /** The open file is an LFO Apply copy ({@link AppliedCopies}): saves go to the table it was copied from. */
    public void treatAsCopyOf(File original) {
        source = original;
        sourceReadOnly = false;
        name = baseName(original);
        changed();
    }

    public void setName(String n) {
        String s = n == null ? "" : n.trim();
        if (s.isEmpty() || s.equals(name)) return;
        name = s;
        if (source != null && !sourceReadOnly && !baseName(source).equals(s)) {
            source = null; // a new name means a new file
        }
        changed();
    }

    static String baseName(File f) {
        String n = f.getName();
        return n.toLowerCase(Locale.ROOT).endsWith(".wt") ? n.substring(0, n.length() - 3) : n;
    }

    /** Keeps letters, digits, spaces and a few safe marks; everything else becomes '-'. Never empty. */
    public static String safeFileName(String s) {
        String t = s.replaceAll("[^A-Za-z0-9 _.()&+,'-]", "-").replaceAll("^[ .]+|[ .]+$", "");
        return t.isEmpty() ? "Untitled" : t;
    }

    /**
     * Bitwig's own content: anything inside its installed packages or its program folder. Those files are only ever
     * read; editing one saves a copy.
     */
    public static boolean isBitwigContent(File f) {
        String p = f.getAbsolutePath().replace('\\', '/').toLowerCase(Locale.ROOT);
        return p.contains("/installed-packages/") || p.contains("/program files/bitwig studio/")
                || p.contains("/bitwig studio.app/") || p.contains("/opt/bitwig-studio/") || !f.canWrite();
    }
}
