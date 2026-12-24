package dev.redtile21.wigtable.bitwig;

import bitwig.obf.cZl; // the wavetable atom (see DeviceWavetables)
import bml.notifications.Notifications;
import dev.redtile21.wigtable.core.AppliedCopies;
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
    public record Prompt(String text, List<String> labels, List<Runnable> answers) {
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
        List<String> labels = new ArrayList<>();
        List<Runnable> answers = new ArrayList<>();
        labels.add(l1);
        answers.add(a1);
        labels.add(l2);
        answers.add(a2);
        if (l3 != null) {
            labels.add(l3);
            answers.add(a3);
        }
        prompt = new Prompt(text, labels, answers);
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

    /** Open in WigTable (browser): a .wt file opens, a .wav file is imported; Apply keeps its target. */
    public void openFile(File f) {
        List<cZl> keep = targets;
        whenDiscardAllowed(keep, () -> {
            confirmed = null;
            olderCopy = null;
            String n = f.getName().toLowerCase(java.util.Locale.ROOT);
            try {
                if (n.endsWith(".wav")) {
                    WavImport.Result r = model.importWav(f, EditorSettings.importFrameSize());
                    String s = "Imported " + f.getName() + ": " + r.table().frames().size() + " frames of "
                            + r.frameSize() + (r.declared() ? "" : " (no frame size in the file; assumed "
                            + r.frameSize() + ")");
                    if (r.droppedFrames() > 0) s += "; dropped " + r.droppedFrames() + " frames past "
                            + EditorModel.MAX_FRAMES;
                    setStatus(s + ".");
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
            model.newTable(new Wavetable(size, all), "Untitled");
        } else {
            FrameOps.Shape shape = EditorSettings.newStart();
            if (shape == null) model.newTable(FrameOps.sineToSaw(size, frames), "Untitled");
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
                + "panel: Discard Them or Keep Editing.");
        ask("'" + model.name() + "' has unsaved changes. Discard them to open the other table?",
                "Discard Them", then,
                "Keep Editing", () -> {
                    if (atoms == targets) {
                        setStatus("Kept your table.");
                        return;
                    }
                    setTargets(atoms);
                    setStatus("Kept your table; Apply now goes to the wavetable you just right-clicked.");
                },
                null, null);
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
        if (!f.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".wt")) {
            startNew(modeFor(atoms));
            setStatus("'" + f.getName() + "' isn't a .wt file; started a new table (WAV files open from the browser: right-click, Open in WigTable).");
            return;
        }
        try {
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

    public void save() {
        save(false, false);
    }

    public void saveAsNewName() {
        save(true, false);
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
        save(false, true);
    }

    private void save(boolean newName, boolean thenApply) {
        save(newName, thenApply, EditorSettings.saveFormat(), false);
    }

    private void save(boolean newName, boolean thenApply, EditorModel.SaveFormat format, boolean loudOk) {
        double peak = model.peak();
        if (!loudOk && EditorModel.formatFor(model.table(), format) != Wavetable.SampleFormat.FLOAT32
                && peak > EditorModel.INT16_LIMIT) {
            ask(String.format(java.util.Locale.ROOT, "'%s' peaks at %.2f; 16-bit holds up to 2.0, so saving would clip it.",
                            model.name(), peak),
                    "Normalize and Save", () -> {
                        model.normalizeTable();
                        save(newName, thenApply, format, true);
                    },
                    "Save as 32-bit Float", () -> save(newName, thenApply, EditorModel.SaveFormat.FLOAT32, true),
                    "Cancel", () -> setStatus("Not saved."));
            return;
        }
        File folder = WigTableMod.tableFolder();
        if (folder == null) {
            setStatus("Bitwig has no user library folder to save into.");
            return;
        }
        File target = newName ? model.newNameTarget(folder) : model.saveTarget(folder);
        if (target.exists() && !target.equals(confirmed)) {
            ask(olderCopy != null && target.equals(model.source())
                            ? "'" + target.getName() + "' has changed since this copy was applied."
                            : "'" + target.getName() + "' already exists.",
                    "Overwrite", () -> write(target, thenApply, format),
                    "Save as New Name", () -> write(model.newNameTarget(folder), thenApply, format),
                    "Cancel", () -> setStatus("Not saved."));
            return;
        }
        write(target, thenApply, format);
    }

    private void write(File file, boolean thenApply, EditorModel.SaveFormat format) {
        try {
            File dir = file.getParentFile();
            if (dir != null && !dir.isDirectory() && !dir.mkdirs()) {
                setStatus("Couldn't create " + dir);
                return;
            }
            model.saveTo(file, format);
            confirmed = file;
            olderCopy = null;
            WigTableMod.log("saved " + file);
            if (thenApply) {
                load(file);
            } else {
                setStatus("Saved " + file.getName() + " in Wavetables/" + WigTableMod.FOLDER + ".");
            }
        } catch (Throwable t) {
            WigTableMod.log("saving " + file + " failed", t);
            setStatus("Couldn't save " + file.getName() + ": " + t.getMessage());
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
                if (file.equals(olderCopy)) olderCopy = loaded; // the same table; the older file may be pruned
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
