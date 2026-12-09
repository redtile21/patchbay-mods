package dev.local.savenewversion;

import bitwig.obf.aCy; // an open project (document)
import bitwig.obf.aDi; // the project window: the widget a shortcut runs in; it knows its current project
import bitwig.obf.dws; // a window or widget Bitwig uses as the parent of dialogs
import bml.api.Bml;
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
            app.sxw(project, next, false, false, null); // Bitwig's save to a file; the project continues under it
        } catch (Throwable t) {
            MOD.log("save new version failed", t);
        }
    }
}
