package dev.redtile21.wavetableeditor.bitwig;

// Bitwig names are Windows 6.1.7 (compile jar); retarget.py translates them to Windows 6.1.4 for release.
import bitwig.obf.eqo; // a key (sCA: its name)
import bitwig.obf.eqr; // a key-down event (scr()/BBg(): the key, byf(): the modifiers)
import bitwig.obf.eqv; // modifier keys (ymo(): bits)
import dev.redtile21.wavetableeditor.core.EditorModel;

import java.util.Locale;

/**
 * Keys while the waveform or the frame strip has keyboard focus (a click on either gives it): the editor's own Undo
 * and Redo, so Ctrl+Z there undoes a stroke rather than Bitwig's last action, and Left/Right to step through frames.
 * Every other key is left to Bitwig.
 */
final class EditorKeys {

    // Bitwig's modifier bits.
    private static final int SHIFT = 1;
    private static final int CTRL = 2;
    private static final int CMD = 4;
    private static final int ALT = 8;
    private static boolean logged;

    private EditorKeys() {
    }

    /** True when the key was used (Bitwig then does nothing else with it). */
    static boolean keyDown(eqr e, EditorModel model) {
        try {
            eqo key = e.scr() != null ? e.scr() : e.BBg(); // the key as typed, else the physical key
            String name = key == null || key.sCA == null ? "" : key.sCA.toLowerCase(Locale.ROOT);
            eqv mods = e.byf();
            int bits = mods == null ? 0 : mods.ymo();
            if (!logged) {
                logged = true;
                WavetableEditorMod.log("first key in the editor: '" + name + "' modifiers " + bits);
            }
            boolean command = (bits & (CTRL | CMD)) != 0;
            boolean shift = (bits & SHIFT) != 0;
            if ((bits & ALT) != 0) return false;
            if (command && name.equals("z")) {
                if (shift) model.redo();
                else model.undo();
                return true;
            }
            if (command && name.equals("y")) {
                model.redo();
                return true;
            }
            if (!command && !shift && name.equals("left")) {
                model.select(model.selected() - 1);
                return true;
            }
            if (!command && !shift && name.equals("right")) {
                model.select(model.selected() + 1);
                return true;
            }
            return false;
        } catch (Throwable t) {
            WavetableEditorMod.log("handling a key failed", t);
            return false;
        }
    }
}
