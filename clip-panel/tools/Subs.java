import java.lang.classfile.*;
import java.util.*;
import java.util.zip.*;
/** Lists subclasses of a[1] in bitwig.jar (read in place) with their declared double-returning methods. */
public class Subs {
    public static void main(String[] a) throws Exception {
        Map<String, ClassModel> models = new HashMap<>();
        try (ZipFile zf = new ZipFile(a[0])) {
            for (Enumeration<? extends ZipEntry> en = zf.entries(); en.hasMoreElements();) {
                ZipEntry e = en.nextElement();
                if (!e.getName().endsWith(".class")) continue;
                try { ClassModel cm = ClassFile.of().parse(zf.getInputStream(e).readAllBytes()); models.put(cm.thisClass().asInternalName(), cm); } catch (Throwable t) { }
            }
        }
        for (ClassModel cm : models.values()) {
            String c = cm.thisClass().asInternalName(); boolean sub = false;
            for (String s = c; s != null; ) { ClassModel m = models.get(s); if (m == null) break; String sp = m.superclass().map(x -> x.asInternalName()).orElse(null); if (a[1].equals(sp)) { sub = true; break; } s = sp; }
            if (!sub) continue;
            StringBuilder sb = new StringBuilder(c + " extends " + cm.superclass().get().asInternalName() + ((cm.flags().flagsMask() & 0x400) != 0 ? " (abstract)" : "") + ":");
            for (MethodModel m : cm.methods()) { String d = m.methodType().stringValue(); if (d.endsWith(")D")) sb.append(' ').append(m.methodName()).append(d); }
            System.out.println(sb);
        }
    }
}
