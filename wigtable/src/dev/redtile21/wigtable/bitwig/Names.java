// Copied from shared/java/Names.java by tools/shared-code.py: edit that, then run it with --write.
package dev.redtile21.wigtable.bitwig;

/**
 * Class names for the log, without Class.getName(). Patchbay translates a mod built for another Bitwig build by
 * rewriting its Bitwig names, and it routes Class.getName(), getSimpleName() and Method.getName() through a shim
 * of its own. retarget-mod.py (which makes the release work on every platform) must not add that shim, so the
 * mod reads names from toString() instead. They're only logged.
 */
final class Names {
    private Names() {}

    /** "aCG", "com.bitwig.x.Y", "int". */
    static String of(Class<?> c) {
        if (c == null) return "null";
        String s = c.toString(); // "class X", "interface X", "int"
        int space = s.lastIndexOf(' ');
        return space < 0 ? s : s.substring(space + 1);
    }

    static String of(Object o) { return o == null ? "null" : of(o.getClass()); }

    static String simple(Class<?> c) {
        String n = of(c);
        return n.substring(n.lastIndexOf('.') + 1);
    }

    /** A method's name, from "public int a.b.C.name(…)". */
    static String of(java.lang.reflect.Method m) {
        String s = m.toString();
        int paren = s.indexOf('(');
        String head = s.substring(0, paren);
        return head.substring(head.lastIndexOf('.') + 1);
    }

    /** A field's name, from "private int a.b.C.name". */
    static String of(java.lang.reflect.Field f) {
        String s = f.toString();
        return s.substring(s.lastIndexOf('.') + 1);
    }
}
