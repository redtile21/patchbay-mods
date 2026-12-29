package dev.redtile21.wigtable.bitwig;

import bitwig.obf.cZl; // the wavetable atom (see DeviceWavetables)
import bml.notifications.Notifications;
import dev.redtile21.wigtable.core.AppliedCopies;
import dev.redtile21.wigtable.core.BwCurve;
import dev.redtile21.wigtable.core.Curve;
import dev.redtile21.wigtable.core.CurveInfo;
import dev.redtile21.wigtable.core.EditorModel;
import dev.redtile21.wigtable.core.FilterShape;
import dev.redtile21.wigtable.core.ShaperShape;
import dev.redtile21.wigtable.core.FrameOps;
import dev.redtile21.wigtable.core.WavImport;
import dev.redtile21.wigtable.core.Wavetable;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * The one editing session every editor view shows: the table ({@link EditorModel}), the wavetables it applies to, a
 * pending question (overwrite, discard) and a status line. All calls come on Bitwig's UI thread (menus, buttons).
 */
public final class EditorSession {

    public static final EditorSession INSTANCE = new EditorSession();

    /** A question shown in the view's prompt row until one of its answers is clicked. */
    public record Prompt(String text, List<String> labels, List<Runnable> answers, NameField name) {
    }

    /** The name typed into a question that asks for one (Save As), and the folder the file goes in. */
    public static final class NameField {
        private final File folder;
        private String text;

        private NameField(File folder, String text) {
            this.folder = folder;
            this.text = text;
        }

        public String text() {
            return text;
        }

        public void set(String typed) {
            text = typed == null ? "" : typed.trim();
        }

        private File file() {
            return EditorModel.fileNamed(folder, text);
        }

        /** What Save will do with the name as it stands. */
        public String hint() {
            if (text.isEmpty()) return "Type a name.";
            File f = file();
            String n = EditorView.cut(f.getName(), 40);
            return f.exists() ? "'" + n + "' exists: you'll be asked before it's replaced." : "New file: " + n;
        }
    }

    private final EditorModel model = new EditorModel();
    private List<cZl> targets = List.of();
    /**
     * Per target, where it was: its owner-chain top (the project's document) and its child-index path from there, and
     * the file it last held. A deleted device is detached (its chain ends elsewhere); Bitwig's Undo puts back a copy,
     * not the same objects, so the copy is found again by path, class and file.
     */
    private List<Object> targetRoots = List.of();
    private List<int[]> targetPaths = List.of();
    private List<File> targetFiles = new ArrayList<>();
    private boolean shownAlive = true;
    private boolean watching;
    private int targetIndex;
    private Prompt prompt;
    private String status = "Right-click a Wavetable oscillator, module or LFO and choose Edit Wavetable.";
    /** A file the user already agreed to overwrite (or saved), so later saves to it don't ask again. */
    private File confirmed;
    /** The applied copy that is open, when its original has changed since: Apply loads this copy, and Save asks. */
    private File olderCopy;
    private final Set<EditorView> views = Collections.newSetFromMap(new WeakHashMap<>());

    private EditorSession() {
        model.addListener(this::refreshViews);
    }

    /** Once a second: when the target device goes away (or comes back with Undo), update the views. */
    private void watch() {
        if (targets.isEmpty()) return;
        try {
            bitwig.obf.dqY.qXe().asyncExec(() -> run("checking the device", this::check));
        } catch (Throwable t) {
            WigTableMod.log("scheduling the device check failed", t);
        }
    }

    private void check() {
        if (targets.isEmpty()) return;
        boolean alive = targetAlive();
        if (alive) {
            rememberFile(targetIndex);
        } else if (relink()) {
            alive = true;
        }
        if (alive == shownAlive) return;
        shownAlive = alive;
        cZl atom = targets.get(targetIndex);
        WigTableMod.log("target " + (alive ? "back" : "gone") + ": owner-chain top now "
                + Names.of(DeviceWavetables.root(atom)) + ", was " + Names.of(targetRoots.get(targetIndex)));
        if (alive) setStatus("The device is back; Apply goes to " + DeviceWavetables.place(atom) + " again.");
        else setStatus("The device this table applies to was removed. Undo in Bitwig brings it back.");
    }

    private void rememberFile(int i) {
        try {
            targetFiles.set(i, DeviceWavetables.currentFile(targets.get(i)));
        } catch (Throwable ignored) {
            // keeps the last file it had
        }
    }

    /** After Undo of a delete: the restored copy, at the same place, of the same kind, holding the same file. */
    private boolean relink() {
        try {
            int i = targetIndex;
            cZl old = targets.get(i);
            cZl found = DeviceWavetables.resolve(targetRoots.get(i), targetPaths.get(i));
            if (found == null || found == old || found.getClass() != old.getClass()) return false;
            if (DeviceWavetables.root(found) != targetRoots.get(i)) return false;
            if (!java.util.Objects.equals(DeviceWavetables.currentFile(found), targetFiles.get(i))) return false;
            List<cZl> next = new ArrayList<>(targets);
            next.set(i, found);
            targets = next;
            WigTableMod.log("relinked target " + (i + 1) + " to the restored device");
            return true;
        } catch (Throwable t) {
            WigTableMod.log("relinking failed", t);
            return false;
        }
    }

    /** Whether the current target is still where it was targeted (false once its device is deleted). */
    private boolean targetAlive() {
        if (targets.isEmpty()) return false;
        try {
            return DeviceWavetables.root(targets.get(targetIndex)) == targetRoots.get(targetIndex);
        } catch (Throwable t) {
            return false;
        }
    }

    public EditorModel model() {
        return model;
    }

    public Prompt prompt() {
        return prompt;
    }

    public String status() {
        return status;
    }

    void addView(EditorView v) {
        views.add(v);
        if (!watchingShown) {
            watchingShown = true;
            LATER.scheduleWithFixedDelay(this::watchShown, 250, 250, java.util.concurrent.TimeUnit.MILLISECONDS);
        }
    }

    private boolean watchingShown;

    /** A view that has just been shown opens at a usable height ({@link PanelHeight}). */
    private void watchShown() {
        try {
            bitwig.obf.dqY.qXe().asyncExec(() -> {
                for (EditorView v : new ArrayList<>(views)) {
                    boolean now = v.shown();
                    if (now && !v.wasShown) PanelHeight.ensure(v.window());
                    v.wasShown = now;
                }
            });
        } catch (Throwable t) {
            WigTableMod.log("watching the panel failed", t);
        }
    }

    /** Number keys: the tool tab (0 Draw, 1 Steps, 2 Curve, 3 Harmonics) in every view. */
    void pickTab(int i) {
        for (EditorView v : new ArrayList<>(views)) v.pickTab(i);
    }

    void refreshViews() {
        for (EditorView v : new ArrayList<>(views)) {
            try {
                v.refresh();
            } catch (Throwable t) {
                WigTableMod.log("refreshing an editor view failed", t);
            }
        }
    }

    private boolean anyViewShown() {
        for (EditorView v : new ArrayList<>(views)) {
            if (v.shown()) return true;
        }
        return false;
    }

    static final java.util.concurrent.ScheduledExecutorService LATER =
            java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "wigtable-later");
                t.setDaemon(true);
                return t;
            });

    /** Refreshes the views on Bitwig's UI thread after the current event and again a little later. */
    private void refreshSoon() {
        for (long ms : new long[] {50, 400}) {
            LATER.schedule(() -> {
                try {
                    bitwig.obf.dqY.qXe().asyncExec(this::refreshViews); // drf: Bitwig's UI event loop
                } catch (Throwable t) {
                    WigTableMod.log("scheduling a refresh failed", t);
                }
            }, ms, java.util.concurrent.TimeUnit.MILLISECONDS);
        }
    }

    void setStatus(String s) {
        status = s;
        refreshViews();
    }

    private void ask(String text, String l1, Runnable a1, String l2, Runnable a2, String l3, Runnable a3) {
        prompt = new Prompt(text, List.of(l1, l2, l3), List.of(a1, a2, a3), null);
        refreshViews();
    }

    /** Runs one of the prompt's answers (the view's buttons call this). */
    public void answer(int i) {
        Prompt p = prompt;
        prompt = null;
        refreshViews();
        if (p != null && i >= 0 && i < p.answers().size()) run("answer", p.answers().get(i));
    }

    /** Runs an action from a button, logging instead of throwing into Bitwig's event loop. */
    static void run(String what, Runnable r) {
        try {
            r.run();
        } catch (Throwable t) {
            WigTableMod.log(what + " failed", t);
            INSTANCE.setStatus("Something went wrong (" + what + "); see the Patchbay log.");
        }
    }

    // ----- targets -----

    /** How the target line looks. */
    public enum Link { NONE, LINKED, REMOVED }

    public Link link() {
        if (targets.isEmpty()) return Link.NONE;
        return targetAlive() ? Link.LINKED : Link.REMOVED;
    }

    /** "Apply goes to: Track › Device › module (wavetable 1 of 2), now holding saw.wt". */
    public String targetText() {
        if (targets.isEmpty()) return "Not linked: Apply needs a device. Right-click a wavetable device → Edit or New Wavetable.";
        String where = DeviceWavetables.place(targets.get(targetIndex));
        String which = targets.size() > 1 ? " (wavetable " + (targetIndex + 1) + " of " + targets.size() + ")" : "";
        if (!targetAlive()) return "REMOVED: " + where + which + " was deleted. Undo in Bitwig brings it back.";
        String t = "Apply goes to:  " + where + which;
        try {
            File f = DeviceWavetables.currentFile(targets.get(targetIndex));
            if (f != null) t += ",  now holding " + f.getName();
        } catch (Throwable ignored) {
            // the text stays without its file
        }
        return t;
    }

    /** The header's link pill: "LINKED TO: Track › Polymer (wavetable 1 of 2)", "REMOVED: …" or "NOT LINKED". */
    public String pillText() {
        if (targets.isEmpty()) return "NOT LINKED: right-click a wavetable device → Edit or New Wavetable";
        String which = targets.size() > 1 ? " (wavetable " + (targetIndex + 1) + " of " + targets.size() + ")" : "";
        String where = DeviceWavetables.place(targets.get(targetIndex)) + which;
        return targetAlive() ? "LINKED TO:  " + where : "REMOVED:  " + where + " (Undo in Bitwig brings it back)";
    }

    /** Under Apply: where it goes, or nothing when there is no live device. */
    public String applySubtitle() {
        if (targets.isEmpty() || !targetAlive()) return "";
        return DeviceWavetables.place(targets.get(targetIndex));
    }

    public boolean hasSeveralTargets() {
        return targets.size() > 1;
    }

    public void nextTarget() {
        if (targets.isEmpty()) return;
        targetIndex = (targetIndex + 1) % targets.size();
        shownAlive = targetAlive();
        refreshViews();
    }

    // ----- opening (from the menu actions) -----

    /** Edit Wavetable: opens the first atom's current table. */
    public void edit(List<cZl> atoms) {
        whenDiscardAllowed(atoms, () -> openCurrent(atoms));
    }

    /** New Wavetable: a fresh table that will apply to these atoms. */
    public void newTable(List<cZl> atoms) {
        whenDiscardAllowed(atoms, () -> {
            setTargets(atoms);
            EditorModel.TableMode kind = startNew(modeFor(atoms));
            confirmed = null;
            olderCopy = null;
            setStatus("New " + kind.label + " table: " + model.table().frameCount() + " frames of "
                    + model.table().frameSize() + " samples, " + (kind == EditorModel.TableMode.FILTER
                    ? "every frame flat (all bands pass)" : kind == EditorModel.TableMode.SHAPER
                    ? "every frame the clean line" : EditorSettings.newStartLabel()) + ".");
        });
    }

    /** Open in WigTable (browser): a .wt file opens, a .wav or .flac file is imported; Apply keeps its target. */
    public void openFile(File f) {
        List<cZl> keep = targets;
        whenDiscardAllowed(keep, () -> {
            confirmed = null;
            olderCopy = null;
            String n = f.getName().toLowerCase(java.util.Locale.ROOT);
            try {
                if (!n.endsWith(".wt")) {
                    setStatus(importAudio(f, false));
                } else {
                    boolean readOnly = EditorModel.isBitwigContent(f);
                    model.open(f, readOnly);
                    setStatus(opened(f, readOnly));
                }
            } catch (Throwable t) {
                WigTableMod.log("opening " + f + " failed", t);
                setStatus("Couldn't open " + f.getName() + ": " + t.getMessage());
            }
        });
    }

    /**
     * Imports a .wav or .flac, cut into frames as Bitwig cuts it when it can say. {@code playing}: it is the target device's own
     * table. What was imported, for the status line.
     */
    private String importAudio(File f, boolean playing) throws java.io.IOException {
        int bitwig = DeviceWavetables.frameSize(f);
        int setting = EditorSettings.importFrameSize();
        WavImport.Result r = FlacTables.is(f)
                ? model.importAudio(FlacTables.read(f, bitwig), f.getName(), bitwig, setting, playing)
                : model.importWav(f, bitwig, setting, playing);
        boolean known = r.declared() || r.frameSize() == bitwig;
        String s = (playing ? "Opened " : "Imported ") + f.getName() + ": " + r.table().frames().size() + " frames of "
                + r.frameSize() + (known ? "" : " (no frame size in the file; assumed " + r.frameSize() + ")");
        if (r.droppedFrames() > 0) s += "; dropped " + r.droppedFrames() + " frames past " + EditorModel.MAX_FRAMES;
        return s + (playing ? ". Save and Apply write it as a .wt; the " + (FlacTables.is(f) ? ".flac" : ".wav") + " stays as it is." : ".");
    }

    // ----- curves as frames -----

    /**
     * Brings Bitwig curve files into the table, as one Undo step: one curve replaces the selected frame, several become
     * new frames after it.
     */
    public void addCurves(List<File> files) {
        readCurves(files, files.size() == 1);
    }

    /** Asks for a curve file, over {@code anchor}'s window, then makes the selected frame that curve. */
    void importCurve(bitwig.obf.dws anchor) {
        File lib = com.bitwig.flt.app.ZCd.z31().MdY(); // the user library
        CurveFiles.choose(anchor, lib == null ? null : new File(lib, "Curves"), f -> addCurves(List.of(f)));
    }

    private void readCurves(List<File> files, boolean asCurrent) {
        List<BwCurve> curves = new ArrayList<>();
        List<String> failed = new ArrayList<>();
        for (File f : files) {
            try {
                curves.add(CurveFiles.read(f));
            } catch (Throwable t) {
                WigTableMod.log("reading " + f + " failed", t);
                failed.add(f.getName());
            }
        }
        addCurves(curves, failed, asCurrent);
    }

    /** As above, for curves dragged inside Bitwig. */
    void addBitwigCurves(List<BwCurve> curves) {
        addCurves(curves, new ArrayList<>(), curves.size() == 1);
    }

    private void addCurves(List<BwCurve> from, List<String> failed, boolean asCurrent) {
        List<Curve> curves = new ArrayList<>();
        BwCurve one = null;
        for (BwCurve c : from) {
            try {
                curves.add(c.toCurve());
                one = c;
            } catch (IllegalArgumentException e) {
                WigTableMod.log("the curve " + c.name() + " can't be a frame", e);
                failed.add(c.name());
            }
        }
        String left = failed.isEmpty() ? "" : " Couldn't read " + String.join(", ", failed) + ".";
        int room = EditorModel.MAX_FRAMES - model.table().frameCount();
        if (curves.isEmpty()) {
            setStatus("No curve added." + left);
        } else if (asCurrent) {
            Curve c = curves.get(0);
            model.changeDrawn(null, c);
            for (EditorView v : new ArrayList<>(views)) v.showCurves(c.info());
            setStatus("Frame " + (model.selected() + 1) + " is now " + describe(one) + " (Undo brings the old one back).");
        } else if (!model.addCurves(curves)) {
            setStatus("Not added: " + curves.size() + " curve" + (curves.size() == 1 ? "" : "s") + ", but the table has "
                    + "room for " + room + " more frame" + (room == 1 ? "" : "s") + " (" + EditorModel.MAX_FRAMES
                    + " at most).");
        } else {
            CurveInfo info = curves.get(curves.size() - 1).info();
            for (EditorView v : new ArrayList<>(views)) v.showCurves(curves.size() == 1 ? info : null);
            setStatus((curves.size() == 1 ? "Added " + describe(one) + " as frame " + (model.selected() + 1) + "."
                    : "Added " + curves.size() + " curves as frames " + (model.rangeStart() + 1) + "-"
                    + (model.rangeEnd() + 1) + ".") + left);
        }
        announce();
    }

    /** "'Kick Sine' (envelope, 6 points)", and what a frame can't play of it. */
    private static String describe(BwCurve c) {
        int n = c.phase().length;
        return "'" + EditorView.cut(c.name(), 40) + "' (" + c.kind().label() + ", " + n + " point" + (n == 1 ? "" : "s")
                + (c.hold() >= 0 || c.loopStart() >= 0 ? "; its hold and loop marks are kept but a frame has none" : "")
                + ")";
    }

    /**
     * A new table as Settings say, for {@code device}'s kind when given (EB WaveFilter: Filter). Filter tables start
     * flat (a saw: every harmonic passes) and Shaper tables as the clean line; the others from Settings' start shape.
     */
    private EditorModel.TableMode startNew(EditorModel.TableMode device) {
        int size = EditorSettings.newFrameSize();
        int frames = EditorSettings.newFrames();
        EditorModel.TableMode kind = device != null ? device : EditorSettings.newKind();
        if (kind == EditorModel.TableMode.FILTER || kind == EditorModel.TableMode.SHAPER) {
            float[] f = kind == EditorModel.TableMode.FILTER ? FilterShape.TILT.render(size, 0, 0)
                    : ShaperShape.LINEAR.render(size);
            List<float[]> all = new ArrayList<>();
            for (int i = 0; i < frames; i++) all.add(f.clone());
            model.newTable(new Wavetable(size, all), EditorModel.UNTITLED);
        } else {
            FrameOps.Shape shape = EditorSettings.newStart();
            if (shape == null) model.newTable(FrameOps.sineToSaw(size, frames), EditorModel.UNTITLED);
            else model.newTable(shape, size, frames);
        }
        model.setTableMode(kind);
        return kind;
    }

    private void whenDiscardAllowed(List<cZl> atoms, Runnable then) {
        if (!model.dirty()) {
            then.run();
            announce();
            return;
        }
        // Asked from a menu, the browser or the Commander: the panel may be hidden or out of view, so say so too.
        Notifications.toast("WigTable: '" + model.name() + "' has unsaved changes. Answer in the editor "
                + "panel: Save First, Discard Them or Keep Editing.");
        ask("'" + model.name() + "' has unsaved changes. Save them before opening the other table?",
                "Save First", () -> save(new Job(false, EditorSettings.saveFormat(), then)),
                "Discard Them", then,
                "Keep Editing", () -> {
                    if (atoms == targets) {
                        setStatus("Kept your table.");
                        return;
                    }
                    setTargets(atoms);
                    setStatus("Kept your table; Apply now goes to the wavetable you just right-clicked.");
                });
        announce();
    }

    private void setTargets(List<cZl> atoms) {
        targets = List.copyOf(atoms);
        targetIndex = 0;
        List<Object> roots = new ArrayList<>();
        List<int[]> paths = new ArrayList<>();
        List<File> files = new ArrayList<>();
        for (cZl a : targets) {
            roots.add(DeviceWavetables.root(a));
            int[] path = null;
            File file = null;
            try {
                path = DeviceWavetables.path(a);
                file = DeviceWavetables.currentFile(a);
            } catch (Throwable t) {
                WigTableMod.log("recording where a wavetable is failed", t);
            }
            paths.add(path);
            files.add(file);
        }
        targetRoots = roots;
        targetPaths = paths;
        targetFiles = files;
        shownAlive = true;
        if (!watching) {
            // Started here, not in the constructor: INSTANCE is built before the static LATER exists.
            watching = true;
            LATER.scheduleWithFixedDelay(this::watch, 1, 1, java.util.concurrent.TimeUnit.SECONDS);
        }
        if (!targets.isEmpty()) {
            WigTableMod.log("target: " + DeviceWavetables.place(targets.get(0)) + ", owner-chain top "
                    + Names.of(roots.get(0)) + ", path " + java.util.Arrays.toString(paths.get(0)));
        }
    }

    private void openCurrent(List<cZl> atoms) {
        openCurrentTable(atoms);
        model.suggestTableMode(modeFor(atoms)); // a table with a sidecar keeps the mode it was saved in
    }

    /**
     * The table mode the device suggests, by its name: Filter for EB WaveFilter, Shaper for a device named as a shaper
     * (WigTableShaper); null for any other.
     */
    static EditorModel.TableMode modeFor(List<cZl> atoms) {
        if (atoms == null || atoms.isEmpty()) return null;
        String place = DeviceWavetables.place(atoms.get(0)).toLowerCase(java.util.Locale.ROOT);
        if (place.contains("wavefilter")) return EditorModel.TableMode.FILTER;
        if (place.contains("shaper")) return EditorModel.TableMode.SHAPER;
        return null;
    }

    private void openCurrentTable(List<cZl> atoms) {
        setTargets(atoms);
        confirmed = null;
        olderCopy = null;
        File f = atoms.isEmpty() ? null : DeviceWavetables.currentFile(atoms.get(0));
        if (f == null || !f.isFile()) {
            startNew(modeFor(atoms));
            setStatus("This wavetable has no file to open; started a new table instead.");
            return;
        }
        try {
            if (!f.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".wt")) {
                setStatus(importAudio(f, true)); // Bitwig plays .wt and .wav tables, and .flac with FlacTables
                return;
            }
            boolean readOnly = EditorModel.isBitwigContent(f);
            model.open(f, readOnly);
            setStatus(opened(f, readOnly));
        } catch (Throwable t) {
            WigTableMod.log("opening " + f + " failed", t);
            startNew(modeFor(atoms));
            setStatus("Couldn't open " + f.getName() + " (" + t.getMessage() + "); started a new table.");
        }
    }

    /** Opens the panel; when the window has no place for it, says where it is. */
    private void announce() {
        if (PanelShow.show()) return;
        if (!anyViewShown()) {
            Notifications.toast("WigTable: open the WigTable panel (its button is in the bottom bar).");
        }
    }

    // ----- saving and applying -----

    /** One save: whether to load the file into the device afterwards, its format, and what to do once it is written. */
    private record Job(boolean thenApply, EditorModel.SaveFormat format, Runnable after) {
    }

    /** Save: over the open file; a table without a name asks for one. */
    public void save() {
        save(new Job(false, EditorSettings.saveFormat(), null));
    }

    /** Save As: asks for a name, offering a free one. */
    public void saveAs() {
        askName(new Job(false, EditorSettings.saveFormat(), null), null);
    }

    public void apply() {
        if (targets.isEmpty()) {
            setStatus("Nothing to apply to: right-click a wavetable device and choose Edit or New Wavetable.");
            return;
        }
        if (!targetAlive()) {
            setStatus("Not applied: the device was removed. Undo the removal in Bitwig, or right-click another "
                    + "wavetable and choose Edit Wavetable (Keep Editing keeps this table).");
            return;
        }
        File src = model.source();
        if (!model.dirty() && src != null && olderCopy != null && olderCopy.isFile()) {
            load(olderCopy); // unchanged, but not what its original holds now: load the table that shows
            return;
        }
        if (!model.dirty() && src != null && src.isFile()) {
            load(src); // unchanged: load the file as it is, even Bitwig's own
            return;
        }
        save(new Job(true, EditorSettings.saveFormat(), null));
    }

    private void save(Job job) {
        File folder = folder();
        if (folder == null) return;
        if (model.unnamed()) {
            // Apply is for listening: it takes a free name instead of asking. Save asks.
            if (job.thenApply()) write(EditorModel.fileNamed(folder, model.suggestedName(folder)), job);
            else askName(job, null);
            return;
        }
        put(model.saveTarget(folder), job);
    }

    private static File folder() {
        File folder = WigTableMod.tableFolder();
        if (folder == null) INSTANCE.setStatus("Bitwig has no user library folder to save into.");
        return folder;
    }

    /** Asks what to call the table ({@code offer}, or a free name), then saves it under that name. */
    private void askName(Job job, String offer) {
        File folder = folder();
        if (folder == null) return;
        NameField name = new NameField(folder, offer != null ? offer : model.suggestedName(folder));
        List<String> labels = new ArrayList<>(List.of(job.thenApply() ? "Save and Apply" : "Save"));
        List<Runnable> answers = new ArrayList<>(List.of(() -> putNamed(name, job)));
        if (!job.thenApply() && job.after() == null && link() == Link.LINKED) {
            labels.add("Save and Apply");
            answers.add(() -> putNamed(name, new Job(true, job.format(), null)));
        }
        labels.add("Cancel");
        answers.add(() -> setStatus("Not saved."));
        prompt = new Prompt("Save as:", labels, answers, name);
        refreshViews();
    }

    private void putNamed(NameField name, Job job) {
        if (name.text().isEmpty()) {
            askName(job, null);
            setStatus("Type a name for the table first.");
            return;
        }
        File target = name.file();
        if (target.exists()) askReplace(target, job, "'" + target.getName() + "' already exists.");
        else write(target, job);
    }

    /** Writes {@code target}, asking first when it is a file this table wasn't opened from or saved to. */
    private void put(File target, Job job) {
        if (target.exists() && !target.equals(confirmed)) {
            askReplace(target, job, olderCopy != null && target.equals(model.source())
                    ? "'" + target.getName() + "' has changed since this copy was applied."
                    : "'" + target.getName() + "' already exists.");
            return;
        }
        write(target, job);
    }

    private void askReplace(File target, Job job, String why) {
        ask(why,
                "Overwrite", () -> write(target, job),
                "Choose Another Name", () -> askName(job, null),
                "Cancel", () -> setStatus("Not saved."));
    }

    /** Writes the file; a table too loud for its format is asked about first. */
    private void write(File file, Job job) {
        double peak = model.peak();
        if (peak > EditorModel.INT16_LIMIT
                && EditorModel.formatFor(model.table(), job.format()) != Wavetable.SampleFormat.FLOAT32) {
            ask(String.format(java.util.Locale.ROOT, "'%s' peaks at %.2f; 16-bit holds up to 2.0, so saving would clip it.",
                            EditorModel.baseName(file), peak),
                    "Normalize and Save", () -> {
                        model.normalizeTable();
                        writeNow(file, job);
                    },
                    "Save as 32-bit Float", () -> writeNow(file,
                            new Job(job.thenApply(), EditorModel.SaveFormat.FLOAT32, job.after())),
                    "Cancel", () -> setStatus("Not saved."));
            return;
        }
        writeNow(file, job);
    }

    private void writeNow(File file, Job job) {
        try {
            File dir = file.getParentFile();
            if (dir != null && !dir.isDirectory() && !dir.mkdirs()) {
                setStatus("Couldn't create " + dir);
                return;
            }
            model.saveTo(file, job.format());
            confirmed = file;
            olderCopy = null;
            WigTableMod.log("saved " + file);
        } catch (Throwable t) {
            WigTableMod.log("saving " + file + " failed", t);
            setStatus("Couldn't save " + file.getName() + ": " + t.getMessage());
            return;
        }
        if (job.after() != null) job.after().run();
        else if (job.thenApply()) load(file);
        else setStatus("Saved " + file.getName() + where(file) + "." + deviceNote(file));
    }

    private static String where(File file) {
        File folder = WigTableMod.tableFolder();
        return folder != null && folder.equals(file.getParentFile()) ? " in Wavetables/" + WigTableMod.FOLDER : "";
    }

    /** After a save without Apply: says so when the device still plays an earlier version of this table. */
    private String deviceNote(File saved) {
        try {
            if (targets.isEmpty() || !targetAlive()) return "";
            File playing = DeviceWavetables.currentFile(targets.get(targetIndex));
            File original = playing == null ? null : AppliedCopies.original(playing);
            if (!saved.equals(original) || !AppliedCopies.differs(playing, saved)) return "";
            return " The device still plays the version you last applied; Apply loads this one.";
        } catch (Throwable t) {
            return "";
        }
    }

    /** The Name field: a new name means a new file at the next save. */
    void rename(String typed) {
        File was = model.source();
        model.setName(typed);
        if (was != null && model.source() == null) {
            setStatus("Renamed: Save writes a new file and leaves " + was.getName() + " as it is.");
        }
    }

    /** After opening: an applied copy edits (and saves to) the table it was copied from. */
    private String opened(File f, boolean readOnly) {
        File original = AppliedCopies.original(f);
        if (original != null) {
            boolean differs = AppliedCopies.differs(f, original);
            model.treatAsCopyOf(original);
            if (differs) {
                confirmed = null;
                olderCopy = f;
                return "Opened " + f.getName() + ", an older copy: " + original.getName()
                        + " has changed since. Save asks before replacing it.";
            }
            confirmed = original;
            return "Opened " + f.getName() + ", the applied copy of " + original.getName() + "; Save writes "
                    + original.getName() + ".";
        }
        return "Opened " + f.getName() + (readOnly ? " (Bitwig's own table: saving makes a copy)" : ".");
    }

    private void load(File file) {
        cZl atom = targets.get(targetIndex);
        try {
            File loaded = file;
            File folder = WigTableMod.tableFolder();
            // Bitwig's engine keeps a table by file name (oscillators and the Wavetable LFO alike): a changed file
            // under the same name changes the display but not the sound. So every Apply loads a copy under a name it
            // hasn't seen. Bitwig's own tables never change, so they load as they are.
            if (folder != null && !EditorModel.isBitwigContent(file)) {
                loaded = AppliedCopies.copy(file, new File(folder, AppliedCopies.SUBFOLDER));
                if (file.equals(olderCopy)) olderCopy = loaded; // the same table
            }
            DeviceWavetables.load(atom, loaded);
            WigTableMod.log("applied " + loaded + " to " + DeviceWavetables.describe(atom));
            rememberFile(targetIndex);
            setStatus("Applied " + file.getName() + " to " + DeviceWavetables.place(atom)
                    + (loaded == file ? "" : " as " + loaded.getName() + " (Bitwig only picks up a changed "
                    + "table under a new name)") + ". " + Platform.cmd() + "+Z in Bitwig undoes it.");
            refreshSoon(); // the device takes its new table a moment later: show it in the target line
        } catch (Throwable t) {
            WigTableMod.log("applying " + file + " failed", t);
            setStatus("Couldn't apply " + file.getName() + " (was the device removed?): " + t.getMessage());
        }
    }
}
