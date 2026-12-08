package dev.redtile21.wavetableeditor.bitwig;

/**
 * Class names for the log, without Class.getName(). Patchbay translates a mod built for another Bitwig build by
 * rewriting its Bitwig names and routes Class.getName()/getSimpleName() through a shim of its own; retargeting must
 * not add that shim, so names come from toString() instead. Only ever logged.
 */
final class Names {
    private Names() {
    }

    /** "aCG", "com.bitwig.x.Y", "int". */
    static String of(Class<?> c) {
        if (c == null) return "null";
        String s = c.toString(); // "class X", "interface X", "int"
        int space = s.lastIndexOf(' ');
        return space < 0 ? s : s.substring(space + 1);
    }

    static String of(Object o) {
        return o == null ? "null" : of(o.getClass());
    }
}
