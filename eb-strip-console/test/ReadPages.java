import java.io.File;
import java.lang.reflect.Method;

/**
 * Reads remote-control page files and presets with Bitwig 6.1.10's own reader (macOS), as Bitwig does for a new device
 * or a loaded preset; run by gen_remote_pages.py and channel-strip/presets/make_unit_presets.py. Arguments: file=slots ... Names are the obfuscated ones of 6.1.10, so a new Bitwig needs new ones.
 *   java -DinstallationRoot="/Applications/Bitwig Studio.app" -cp "test:<bitwig.jar>:<libs.jar>" test/ReadPages.java ...
 */
public class ReadPages {
    public static void main(String[] args) throws Exception {
        Class.forName("com.bitwig.ramona.protocol.jQN").getMethod("oUy").invoke(null);
        Object schema = Class.forName("com.bitwig.flt.document.core.master.alb").getMethod("sxw").invoke(null);
        Class.forName("com.bitwig.flt.document.file.jkG").getMethod("sxw", Class.forName("dfV")).invoke(null, schema);
        int bad = 0;
        for (String arg : args) {
            int eq = arg.lastIndexOf('=');
            File file = new File(arg.substring(0, eq));
            try {
                if (file.getName().endsWith(".bwpreset")) {     // a preset: its name, and the paths in its remote-control pages
                    Object preset = Class.forName("SQp").getMethod("sxw", File.class).invoke(null, file);
                    java.util.Set<String> texts = new java.util.HashSet<>();
                    int found = count(preset, 0, java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>()), texts);
                    String name = file.getName().substring(0, file.getName().length() - ".bwpreset".length());
                    if (!texts.contains(name) || found != Integer.parseInt(arg.substring(eq + 1))) {
                        bad++;
                        System.out.println("WRONG " + file + " slots=" + found + " named: " + texts.contains(name));
                    }
                    continue;
                }
                Object doc = Class.forName("nao").getMethod("sxw", File.class).invoke(null, file);
                Method id = doc.getClass().getMethod("cyM"), pages = doc.getClass().getMethod("VWV");
                id.setAccessible(true);
                pages.setAccessible(true);
                int slots = count(pages.invoke(doc), 0, java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>()), new java.util.HashSet<>());
                boolean ok = file.getParentFile().getName().equals(id.invoke(doc)) && slots == Integer.parseInt(arg.substring(eq + 1));
                if (!ok) { bad++; System.out.println("WRONG " + id.invoke(doc) + " slots=" + slots + " " + arg); }
            } catch (Throwable t) {
                Throwable c = t;
                while (c.getCause() != null) c = c.getCause();
                bad++;
                System.out.println("UNREADABLE " + file + ": " + c);
            }
        }
        System.out.println(bad == 0 ? "READ_PAGES_OK " + args.length : "READ_PAGES_FAILED " + bad);
        System.exit(bad == 0 ? 0 : 1);
    }

    /** Parameter paths found in the object. */
    private static int count(Object o, int depth, java.util.Set<Object> seen, java.util.Set<String> texts) throws Exception {
        if (o instanceof String s) {
            texts.add(s);
            return s.startsWith("CONTENTS/") ? 1 : 0;
        }
        if (o == null || o instanceof Number || o instanceof Boolean || o instanceof Enum || depth > 14 || !seen.add(o)) return 0;
        int n = 0;
        if (o instanceof Iterable<?> list) {
            for (Object x : list) n += count(x, depth + 1, seen, texts);
            return n;
        }
        for (Class<?> c = o.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (java.lang.reflect.Field f : c.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                try { f.setAccessible(true); } catch (RuntimeException hidden) { continue; }
                n += count(f.get(o), depth + 1, seen, texts);
            }
        }
        return n;
    }
}
