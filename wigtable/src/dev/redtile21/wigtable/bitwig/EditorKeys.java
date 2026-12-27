package dev.redtile21.wigtable.bitwig;

// Bitwig names are macOS 6.1.10 (compile jar); retarget-mod.py translates them to Windows 6.1.4 for release.
import bitwig.obf.eqD; // a key (sCA: its name)
import bitwig.obf.eqG; // a key-down event (scr()/BBg(): the key, byf(): the modifiers)
import bitwig.obf.eqJ; // modifier keys (ymo(): bits)
import dev.redtile21.wigtable.core.EditorModel;
import dev.redtile21.wigtable.core.KeyName;

/**
 * Keys while the waveform or the frame strip has keyboard focus (a click on either gives it): the editor's own Undo
 * and Redo, so Ctrl+Z there undoes a stroke rather than Bitwig's last action; Left/Right step through frames,
 * Shift+Left/Right extend a range, Ctrl+Left/Right move the frame (or range); Ctrl+C / Ctrl+V copy and paste frames,
 * Ctrl+D duplicates, Delete removes the frame (or range); 1-4 pick the Draw, Steps, Curve and Harmonics tabs. Every
 * other key is left to Bitwig. The frame buttons run the same {@link #frameCommand}s.
 */
final class EditorKeys {

    // Bitwig's modifier bits.
    private static final int SHIFT = 1;
    private static final int ALT = 8;
    private static boolean logged;

    private EditorKeys() {
    }

    /** The frame commands, shared by the keys and the panel's buttons. */
    enum Command { DUPLICATE, DELETE, MOVE_LEFT, MOVE_RIGHT, INSERT_BLANK, INSERT_BETWEEN, COPY, PASTE }

    /** Runs a frame command and says what it did in the status line. */
    static void frameCommand(Command c, EditorModel model) {
        EditorSession session = EditorSession.INSTANCE;
        String what = model.hasRange() ? "frames " + (model.rangeStart() + 1) + "-" + (model.rangeEnd() + 1)
                : "frame " + (model.selected() + 1);
        int full = EditorModel.MAX_FRAMES;
        switch (c) {
            case DUPLICATE -> session.setStatus(model.duplicateFrame() ? "Duplicated " + what + "."
                    : "A table holds at most " + full + " frames.");
            case DELETE -> session.setStatus(model.deleteFrame() ? "Deleted " + what + " (Undo brings it back)."
                    : "A table needs at least one frame.");
            case MOVE_LEFT -> session.setStatus(model.moveFrames(-1) ? "Moved " + what + " left."
                    : "Already at the start.");
            case MOVE_RIGHT -> session.setStatus(model.moveFrames(1) ? "Moved " + what + " right."
                    : "Already at the end.");
            case INSERT_BLANK -> session.setStatus(model.insertFrame(false) ? "Inserted a silent frame after " + what
                    + "." : "A table holds at most " + full + " frames.");
            case INSERT_BETWEEN -> session.setStatus(model.insertFrame(true) ? "Inserted the blend of " + what
                    + " and the next frame after it." : "A table holds at most " + full + " frames.");
            case COPY -> {
                int k = model.copyFrames();
                session.setStatus("Copied " + what + " (" + k + " frame" + (k == 1 ? "" : "s") + "); Paste inserts "
                        + (k == 1 ? "it" : "them") + " after the selected frame, in this table or another.");
            }
            case PASTE -> {
                int k = model.pasteFrames();
                session.setStatus(k > 0 ? "Pasted " + k + " frame" + (k == 1 ? "" : "s") + "."
                        : model.clipboardSize() == 0 ? "Nothing copied yet: select frames and Copy (" + Platform.cmd() + "+C)."
                        : "That would take the table past " + full + " frames.");
            }
        }
    }

    /** The key's name in lower case, or "". */
    static String name(eqG e) {
        eqD layout = e.FUU(); // the key by the keyboard's layout
        eqD us = e.Nr(); // the key by its place on a US keyboard
        return KeyName.of(layout == null ? null : layout.oUy, us == null ? null : us.oUy, Platform.mac());
    }

    /** True when the key was used (Bitwig then does nothing else with it). */
    static boolean keyDown(eqG e, EditorModel model) {
        try {
            String name = name(e);
            eqJ mods = e.VWV();
            int bits = mods == null ? 0 : mods.byo();
            if (!logged) {
                logged = true;
                WigTableMod.log("first key in the editor: '" + name + "' modifiers " + bits);
            }
            boolean command = Platform.shortcutHeld(bits);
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
            if (!command && (name.equals("left") || name.equals("right"))) {
                int to = model.selected() + (name.equals("left") ? -1 : 1);
                if (shift) model.selectRange(to);
                else model.select(to);
                return true;
            }
            if (command && !shift && (name.equals("left") || name.equals("right"))) {
                frameCommand(name.equals("left") ? Command.MOVE_LEFT : Command.MOVE_RIGHT, model);
                return true;
            }
            if (command && !shift && name.equals("c")) {
                frameCommand(Command.COPY, model);
                return true;
            }
            if (command && !shift && name.equals("v")) {
                frameCommand(Command.PASTE, model);
                return true;
            }
            if (command && !shift && name.equals("d")) {
                frameCommand(Command.DUPLICATE, model);
                return true;
            }
            if (!command && !shift && (name.equals("delete") || name.equals("del") || name.equals("backspace"))) {
                frameCommand(Command.DELETE, model);
                return true;
            }
            if (!command && !shift && name.length() == 1 && name.charAt(0) >= '1' && name.charAt(0) <= '4') {
                EditorSession.INSTANCE.pickTab(name.charAt(0) - '1');
                return true;
            }
            return false;
        } catch (Throwable t) {
            WigTableMod.log("handling a key failed", t);
            return false;
        }
    }
}
