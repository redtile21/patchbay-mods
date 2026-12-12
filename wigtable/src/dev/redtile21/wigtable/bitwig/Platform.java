package dev.redtile21.wigtable.bitwig;

// Bitwig names are macOS 6.1.10 (compile jar); retarget-mod.py translates them to Windows 6.1.4 for release.
import bitwig.obf.oYM; // Bitwig's platform facts (Gef(): running on macOS)
import bitwig.obf.eqJ; // modifier keys (beI: the platform's shortcut bit, Cmd on macOS, Ctrl elsewhere)

/**
 * The platform's keys, as Bitwig itself decides them: the shortcut modifier (Cmd on macOS, Ctrl on Windows and
 * Linux) and the names to show for keys in the panel's messages. Modifier bits are Bitwig's: Shift 1, Ctrl 2,
 * Cmd/Super 4, Alt (Option) 8.
 */
final class Platform {

    static final int SHIFT = 1;
    static final int ALT = 8;

    private Platform() {
    }

    /** The shortcut modifier's bit: Cmd (4) on macOS, Ctrl (2) elsewhere. */
    static int shortcut() {
        try {
            return eqJ.sxw;
        } catch (Throwable t) {
            return 2;
        }
    }

    static boolean mac() {
        try {
            return oYM.PDZ();
        } catch (Throwable t) {
            return false;
        }
    }

    /** Whether {@code bits} hold the shortcut modifier (and only Shift besides it, if anything). */
    static boolean shortcutHeld(int bits) {
        return (bits & shortcut()) != 0;
    }

    /** "Cmd" or "Ctrl", for messages. */
    static String cmd() {
        return mac() ? "Cmd" : "Ctrl";
    }

    /** "Option" or "Alt", for messages. */
    static String alt() {
        return mac() ? "Option" : "Alt";
    }
}
