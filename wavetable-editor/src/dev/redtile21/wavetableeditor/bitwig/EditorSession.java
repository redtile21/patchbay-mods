package dev.redtile21.wavetableeditor.bitwig;

import bitwig.obf.VPK; // the wavetable atom (see DeviceWavetables)
import bml.notifications.Notifications;
import dev.redtile21.wavetableeditor.core.EditorModel;
import dev.redtile21.wavetableeditor.core.FrameOps;
import dev.redtile21.wavetableeditor.core.WavImport;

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
    static final int NEW_FRAME_SIZE = 2048;
    static final int NEW_FRAMES = 16;

    /** A question shown in the view's prompt row until one of its answers is clicked. */
    public record Prompt(String text, List<String> labels, List<Runnable> answers) {
    }

    private final EditorModel model = new EditorModel();
    private List<VPK> targets = List.of();
    private int targetIndex;
    private Prompt prompt;
    private String status = "Right-click a Wavetable oscillator, module or LFO and choose Edit Wavetable.";
    /** A file the user already agreed to overwrite (or saved), so later saves to it don't ask again. */
    private File confirmed;
    private final Set<EditorView> views = Collections.newSetFromMap(new WeakHashMap<>());

    private EditorSession() {
        model.addListener(this::refreshViews);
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
    }

    void refreshViews() {
        for (EditorView v : new ArrayList<>(views)) {
            try {
                v.refresh();
            } catch (Throwable t) {
                WavetableEditorMod.log("refreshing an editor view failed", t);
            }
        }
    }

    private boolean anyViewShown() {
        for (EditorView v : new ArrayList<>(views)) {
            if (v.shown()) return true;
        }
        return false;
    }

    private static final java.util.concurrent.ScheduledExecutorService LATER =
            java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "wavetable-editor-later");
                t.setDaemon(true);
                return t;
            });

    /** Refreshes the views on Bitwig's UI thread after the current event and again a little later. */
    private void refreshSoon() {
        for (long ms : new long[] {50, 400}) {
            LATER.schedule(() -> {
                try {
                    bitwig.obf.drf.EO().asyncExec(this::refreshViews); // drf: Bitwig's UI event loop
                } catch (Throwable t) {
                    WavetableEditorMod.log("scheduling a refresh failed", t);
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
            WavetableEditorMod.log(what + " failed", t);
            INSTANCE.setStatus("Something went wrong (" + what + "); see the Patchbay log.");
        }
    }

    // ----- targets -----

    public String targetText() {
        if (targets.isEmpty()) return "Not linked to a device";
        String t = "Applies to wavetable " + (targetIndex + 1) + " of " + targets.size();
        try {
            File f = DeviceWavetables.currentFile(targets.get(targetIndex));
            if (f != null) t += " (now " + f.getName() + ")";
        } catch (Throwable ignored) {
            // a removed device: the text stays without its file
        }
        return t;
    }

    public boolean hasSeveralTargets() {
        return targets.size() > 1;
    }

    public void nextTarget() {
        if (targets.isEmpty()) return;
        targetIndex = (targetIndex + 1) % targets.size();
        refreshViews();
    }

    // ----- opening (from the menu actions) -----

    /** Edit Wavetable: opens the first atom's current table. */
    public void edit(List<VPK> atoms) {
        whenDiscardAllowed(atoms, () -> openCurrent(atoms));
    }

    /** New Wavetable: a fresh table that will apply to these atoms. */
    public void newTable(List<VPK> atoms) {
        whenDiscardAllowed(atoms, () -> {
            setTargets(atoms);
            model.newTable(FrameOps.sineToSaw(NEW_FRAME_SIZE, NEW_FRAMES), "Untitled");
            confirmed = null;
            setStatus("New table: " + NEW_FRAMES + " frames of " + NEW_FRAME_SIZE + " samples, sine to saw.");
        });
    }

    /** Open in Wavetable Editor (browser): a .wt file opens, a .wav file is imported; Apply keeps its target. */
    public void openFile(File f) {
        List<VPK> keep = targets;
        whenDiscardAllowed(keep, () -> {
            confirmed = null;
            String n = f.getName().toLowerCase(java.util.Locale.ROOT);
            try {
                if (n.endsWith(".wav")) {
                    WavImport.Result r = model.importWav(f, NEW_FRAME_SIZE);
                    String s = "Imported " + f.getName() + ": " + r.table().frames().size() + " frames of "
                            + r.frameSize() + (r.declared() ? "" : " (no frame size in the file; assumed "
                            + r.frameSize() + ")");
                    if (r.droppedFrames() > 0) s += "; dropped " + r.droppedFrames() + " frames past "
                            + EditorModel.MAX_FRAMES;
                    setStatus(s + ".");
                } else {
                    boolean readOnly = EditorModel.isBitwigContent(f);
                    model.open(f, readOnly);
                    setStatus("Opened " + f.getName() + (readOnly ? " (Bitwig's own table: saving makes a copy)" : "."));
                }
            } catch (Throwable t) {
                WavetableEditorMod.log("opening " + f + " failed", t);
                setStatus("Couldn't open " + f.getName() + ": " + t.getMessage());
            }
        });
    }

    private void whenDiscardAllowed(List<VPK> atoms, Runnable then) {
        if (!model.dirty()) {
            then.run();
            announce();
            return;
        }
        ask("'" + model.name() + "' has unsaved changes.",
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

    private void setTargets(List<VPK> atoms) {
        targets = List.copyOf(atoms);
        targetIndex = 0;
    }

    private void openCurrent(List<VPK> atoms) {
        setTargets(atoms);
        confirmed = null;
        File f = atoms.isEmpty() ? null : DeviceWavetables.currentFile(atoms.get(0));
        if (f == null || !f.isFile()) {
            model.newTable(FrameOps.sineToSaw(NEW_FRAME_SIZE, NEW_FRAMES), "Untitled");
            setStatus("This wavetable has no file to open; started a new table instead.");
            return;
        }
        if (!f.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".wt")) {
            model.newTable(FrameOps.sineToSaw(NEW_FRAME_SIZE, NEW_FRAMES), "Untitled");
            setStatus("'" + f.getName() + "' isn't a .wt file (WAV import comes later); started a new table.");
            return;
        }
        try {
            boolean readOnly = EditorModel.isBitwigContent(f);
            model.open(f, readOnly);
            setStatus("Opened " + f.getName() + (readOnly ? " (Bitwig's own table: saving makes a copy)" : "."));
        } catch (Throwable t) {
            WavetableEditorMod.log("opening " + f + " failed", t);
            model.newTable(FrameOps.sineToSaw(NEW_FRAME_SIZE, NEW_FRAMES), "Untitled");
            setStatus("Couldn't open " + f.getName() + " (" + t.getMessage() + "); started a new table.");
        }
    }

    /** Opens the panel; when the window has no place for it, says where it is. */
    private void announce() {
        if (PanelShow.show()) return;
        if (!anyViewShown()) {
            Notifications.toast("Wavetable Editor: open the Wavetable Editor panel (its button is in the bottom bar).");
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
        File src = model.source();
        if (!model.dirty() && src != null && src.isFile()) {
            load(src); // unchanged: load the file as it is, even Bitwig's own
            return;
        }
        save(false, true);
    }

    private void save(boolean newName, boolean thenApply) {
        File folder = WavetableEditorMod.tableFolder();
        if (folder == null) {
            setStatus("Bitwig has no user library folder to save into.");
            return;
        }
        File target = newName ? model.newNameTarget(folder) : model.saveTarget(folder);
        if (target.exists() && !target.equals(confirmed)) {
            ask("'" + target.getName() + "' already exists.",
                    "Overwrite", () -> write(target, thenApply),
                    "Save as New Name", () -> write(model.newNameTarget(folder), thenApply),
                    "Cancel", () -> setStatus("Not saved."));
            return;
        }
        write(target, thenApply);
    }

    private void write(File file, boolean thenApply) {
        try {
            File dir = file.getParentFile();
            if (dir != null && !dir.isDirectory() && !dir.mkdirs()) {
                setStatus("Couldn't create " + dir);
                return;
            }
            model.saveTo(file);
            confirmed = file;
            WavetableEditorMod.log("saved " + file);
            if (thenApply) {
                load(file);
            } else {
                setStatus("Saved " + file.getName() + " in Wavetables/" + WavetableEditorMod.FOLDER + ".");
            }
        } catch (Throwable t) {
            WavetableEditorMod.log("saving " + file + " failed", t);
            setStatus("Couldn't save " + file.getName() + ": " + t.getMessage());
        }
    }

    private void load(File file) {
        VPK atom = targets.get(targetIndex);
        try {
            DeviceWavetables.load(atom, file);
            WavetableEditorMod.log("applied " + file + " to " + DeviceWavetables.describe(atom));
            setStatus("Applied " + file.getName() + " to the device (Ctrl+Z in Bitwig undoes it).");
            refreshSoon(); // the device takes its new table a moment later: show it in the target line
        } catch (Throwable t) {
            WavetableEditorMod.log("applying " + file + " failed", t);
            setStatus("Couldn't apply " + file.getName() + " (was the device removed?): " + t.getMessage());
        }
    }
}
