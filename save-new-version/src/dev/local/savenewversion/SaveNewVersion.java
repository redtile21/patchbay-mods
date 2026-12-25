package dev.local.savenewversion;

import bitwig.obf.aCy; // an open project (document)
import bitwig.obf.aDi; // the project window: the widget a shortcut runs in; it knows its current project
import bitwig.obf.dqY; // the application: runs code on the UI thread
import bitwig.obf.dws; // a window or widget Bitwig uses as the parent of dialogs
import bml.api.Bml;
import bml.notifications.Notifications;
import com.bitwig.flt.app.ZCd; // the application's file handling: Save, Save As, Open
import com.bitwig.flt.app.OMF; // its implementation, which has the save to a given file
import com.bitwig.flt.document.core.iface.esF; // a project's document model

import java.io.File;

/** Project: Save New Version. The code behind the "Save New Version" action. */
public final class SaveNewVersion {
    private static final Bml.Mod MOD = Bml.mod("save-new-version");

    private SaveNewVersion() {}

    static int naming() { return MOD.settings().getInt("naming", 0); } // 0 number, 1 date and time
    static void setNaming(int n) { MOD.settings().putInt("naming", n); }

    /** Saves the active project as the next version of its file; a never-saved project gets Bitwig's Save As. */
    static void saveNewVersion(Object widget) {
        try {
            ZCd hvv = ZCd.z31(); // the application's file handling
            // The project of the window the action ran in, as Bitwig's own Save takes it; else the active one.
            aCy project = widget instanceof aDi window ? window.MEj() : hvv.zGS();
            if (project == null || !(hvv instanceof OMF app)) {
                MOD.log("no project to save (widget " + (Names.of(widget)) + ")");
                toast("no open project to save");
                return;
            }
            esF document = project.t3(); // the project's document
            String path = document.Vll(); // its file path; empty until first saved
            if (path == null || path.isEmpty()) {
                // Never saved: Bitwig's normal save asks where to put it.
                app.sxw(project, false, false, widget instanceof dws parent ? parent : null, null);
                return;
            }
            File next = VersionName.next(new File(path), naming() == 1);
            // Bitwig's save to a file; the project continues under it. The callback tells how it ended.
            app.sxw(project, next, false, false, new com.bitwig.base.async.jQN() {
                @Override public void taskCompleted() { later(() -> toast("saved as " + next.getName())); }
                @Override public void sxw(Exception e) { failed(next, e == null ? null : e.getMessage(), e); }
                @Override public void sxw(String message) { failed(next, message, null); }
                @Override public void sxw(Object error) { failed(next, String.valueOf(error), null); }
            });
        } catch (Throwable t) {
            MOD.log("save new version failed", t);
            toast("could not save a new version (see the log)");
        }
    }

    private static void failed(File next, String why, Throwable cause) {
        String line = "saving " + next + " failed: " + why;
        if (cause == null) MOD.log(line); else MOD.log(line, cause); // Patchbay's log(text, null) throws
        later(() -> toast(next.getName() + " was not saved" + (why == null || why.isBlank() ? " (see the log)" : ": " + why)));
    }

    /** Bitwig may report a save's end from its saving thread. */
    private static void later(Runnable r) { dqY.qXe().asyncExec(r); }

    private static void toast(String text) { Notifications.toast("Save New Version: " + text); }
}
