package dev.local.arrangements;

import bitwig.obf.aCy; // an open project
import bitwig.obf.dqY; // Bitwig's UI thread
import com.bitwig.flt.document.core.master.nB3;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Export Arrangements as Projects: one copy of the project file per arrangement, next to the project
 * ({@code Song – Chorus.bwproject}), each saved with that arrangement on the timeline. They sit in the project's
 * folder, so their samples are where they expect them, and they open in any Bitwig, with or without the mod (with
 * it, the other arrangements are still in them).
 *
 * Bitwig's save to a file makes the project continue under that file (Save As), so the copies aren't saved
 * directly. For each arrangement the mod switches to it, saves the project through Bitwig's own save (the one the
 * Save command uses, with its completion callback) and copies the saved file. Then it switches back to the
 * arrangement that was showing and saves once more, so the project's own file ends as it started, with any edits
 * made before the export saved too. Each step runs after the previous save has finished.
 */
final class Export {
    private Export() {}

    private static final String EXTENSION = ".bwproject";
    private static boolean running;

    static void run(aCy open) {
        if (running) { Engine.toast("an export is already running"); return; }
        nB3 project = Owners.projectOf(open);
        File file = Owners.file(open);
        if (project == null) { Engine.toast("no open project"); return; }
        if (Engine.recording(project, "exporting")) return; // (recording started mid-export stops it: switchTo refuses)
        if (file == null || !file.getName().endsWith(EXTENSION)) { Engine.toast("save the project first, then export"); return; }
        Index index = Engine.index(project);
        running = true;
        Fields.MOD.log("export: " + index.arrangements.size() + " arrangement(s) of " + file);
        Engine.toast("exporting " + index.arrangements.size() + " arrangement(s)…");
        step(open, project, file, new ArrayList<>(index.arrangements), 0, index.active, new ArrayList<>());
    }

    private static void step(aCy open, nB3 project, File file, List<Index.Arrangement> list, int i, String startId,
                             List<String> written) {
        try {
            if (i == list.size()) {
                showArrangement(project, startId);
                save(open, file, () -> finish(written, file, null), error -> finish(written, file,
                        "the final save failed (" + error + "); save the project yourself"));
                return;
            }
            Index.Arrangement a = list.get(i);
            if (!showArrangement(project, a.id())) {
                stop(open, project, file, startId, written, "couldn't switch to " + a.name());
                return;
            }
            save(open, file, () -> {
                try {
                    File target = target(file, a.name());
                    for (int n = 2; written.contains(target.getName()); n++) target = target(file, a.name() + " " + n);
                    Files.copy(file.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    written.add(target.getName());
                    Fields.MOD.log("export: " + a.name() + " -> " + target);
                } catch (Throwable t) {
                    Fields.MOD.log("export: copying " + a.name() + " failed", t);
                    stop(open, project, file, startId, written, "copying " + a.name() + " failed");
                    return;
                }
                step(open, project, file, list, i + 1, startId, written);
            }, error -> stop(open, project, file, startId, written, "saving " + a.name() + " failed (" + error + ")"));
        } catch (Throwable t) {
            Fields.MOD.log("export failed", t);
            stop(open, project, file, startId, written, "export failed");
        }
    }

    /** Stops after a failure: shows the starting arrangement again (not saved, so the user decides). */
    private static void stop(aCy open, nB3 project, File file, String startId, List<String> written, String why) {
        try { showArrangement(project, startId); } catch (Throwable t) { Fields.MOD.log("export: switching back failed", t); }
        finish(written, file, why);
    }

    private static void finish(List<String> written, File file, String problem) {
        running = false;
        Fields.MOD.log("export: " + written.size() + " written " + written + (problem == null ? "" : "; " + problem));
        if (problem != null) Engine.toast("Export stopped: " + problem + "; " + written.size() + " written (see the log)");
        else Engine.toast(written.size() + " arrangement(s) exported to " + file.getParentFile().getName());
    }

    /** Shows the arrangement with this ID. True when it's the active one afterwards. */
    private static boolean showArrangement(nB3 project, String id) {
        Index index = Engine.index(project);
        if (!id.equals(index.active)) Engine.switchTo(project, index.position(id));
        return id.equals(Engine.index(project).active);
    }

    /** Bitwig's own save of the project to its file; the callback runs on the UI thread once it has finished. */
    private static void save(aCy open, File file, Runnable done, java.util.function.Consumer<String> failed) {
        com.bitwig.flt.app.OMF.WQ().sxw(open, file, false, false, new com.bitwig.base.async.jQN() {
            @Override public void taskCompleted() { dqY.qXe().asyncExec(done); }
            @Override public void sxw(Exception e) { dqY.qXe().asyncExec(() -> failed.accept(String.valueOf(e))); }
            @Override public void sxw(String message) { dqY.qXe().asyncExec(() -> failed.accept(message)); }
            @Override public void sxw(Object error) { dqY.qXe().asyncExec(() -> failed.accept(String.valueOf(error))); }
        });
    }

    /** {@code <folder>/<project> – <arrangement>.bwproject}, with characters that can't be in a file name replaced. */
    static File target(File file, String arrangement) {
        String base = file.getName().substring(0, file.getName().length() - EXTENSION.length());
        String name = arrangement.replaceAll("[/\\\\:*?\"<>|\\p{Cntrl}]", "-").trim();
        if (name.isEmpty() || name.startsWith(".")) name = "Arrangement" + name;
        return new File(file.getParentFile(), base + " – " + name + EXTENSION);
    }
}
