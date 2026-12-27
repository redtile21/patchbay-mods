package dev.redtile21.wigtable.core;

import java.util.Locale;

/**
 * Which key was pressed. A Bitwig key event names it twice: by the keyboard's own layout, and by where the key sits on a
 * US keyboard (so shortcuts work on layouts without Latin letters). We go by the US name, but on macOS Bitwig 6.1.10
 * gets the arrows wrong there: Left is "next" and Right "previous", the media keys (its table from Mac key codes 123 and
 * 124, read 2026-12-26).
 */
public final class KeyName {

    private KeyName() {
    }

    /** The key's name in lower case, "" when there is none. Either name may be null. */
    public static String of(String layout, String us, boolean mac) {
        String a = layout == null ? "" : layout.toLowerCase(Locale.ROOT);
        String b = us == null ? "" : us.toLowerCase(Locale.ROOT);
        if (a.equals("left") || a.equals("right")) return a;
        if (mac && b.equals("next")) return "left";
        if (mac && b.equals("previous")) return "right";
        return b.isEmpty() ? a : b;
    }
}
