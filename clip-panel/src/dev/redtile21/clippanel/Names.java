package dev.redtile21.clippanel;

/**
 * Class and method names for logging without Class.getName()/getSimpleName()/Method.getName(),
 * which Patchbay's remapper routes through a runtime reflection bridge.
 */
final class Names {
    private Names() {
    }

    static String of(Class<?> c) {
        if (c == null) return "null";
        String s = c.toString();
        int space = s.lastIndexOf(' ');
        return space < 0 ? s : s.substring(space + 1);
    }

    static String of(Object o) {
        return o == null ? "null" : of(o.getClass());
    }

    static String simple(Class<?> c) {
        String n = of(c);
        return n.substring(n.lastIndexOf('.') + 1);
    }
}
