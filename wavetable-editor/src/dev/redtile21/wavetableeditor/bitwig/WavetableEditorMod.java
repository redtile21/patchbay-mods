package dev.redtile21.wavetableeditor.bitwig;

import bml.api.Bml;

import java.io.File;

/** Mod-wide plumbing: the BML handle, capped logging and the user library location. */
public final class WavetableEditorMod {

    public static final String ID = "wavetable-editor";
    /** Folder for the editor's tables inside the user library's Wavetables folder. */
    public static final String FOLDER = "Wavetable Editor";

    private static final Bml.Mod MOD = Bml.mod(ID);
    private static int errors;

    private WavetableEditorMod() {
    }

    public static Bml.Mod mod() {
        return MOD;
    }

    public static void log(String msg) {
        MOD.log(msg);
    }

    /** Errors are capped so a failure in a menu callback that runs on every menu open can't flood the log. */
    public static void log(String msg, Throwable t) {
        if (errors++ < 40) MOD.log(msg, t);
    }

    /**
     * {@code <user library>/Wavetables/Wavetable Editor}, where Bitwig's own "Import Wavetables" puts user tables
     * ({@code <library>/Wavetables/<folder>}). Null when Bitwig has no valid user library.
     */
    public static File tableFolder() {
        File lib = com.bitwig.flt.app.Hvv.mEL().IKw(); // Bitwig's application: the user library folder
        if (lib == null) return null;
        return new File(new File(lib, "Wavetables"), FOLDER);
    }
}
