import java.lang.classfile.*;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.constant.ClassDesc;
import java.util.*;
import java.util.zip.*;

/** Reads bitwig.jar in place (no extraction) and reports widget repaint candidates. */
public class Scan {
    public static void main(String[] a) throws Exception {
        String jar = a[0];
        Map<String, String> sup = new HashMap<>();
        Map<String, ClassModel> models = new HashMap<>();
        try (ZipFile zf = new ZipFile(jar)) {
            for (Enumeration<? extends ZipEntry> en = zf.entries(); en.hasMoreElements();) {
                ZipEntry e = en.nextElement();
                if (!e.getName().endsWith(".class")) continue;
                byte[] b = zf.getInputStream(e).readAllBytes();
                try {
                    ClassModel cm = ClassFile.of().parse(b);
                    String n = cm.thisClass().asInternalName();
                    models.put(n, cm);
                    sup.put(n, cm.superclass().map(c -> c.asInternalName()).orElse(null));
                } catch (Throwable t) { }
            }
        }
        // dwF declared no-arg void methods
        ClassModel dwF = models.get("dwF");
        Set<String> dwfVoid = new TreeSet<>();
        for (MethodModel m : dwF.methods())
            if (m.methodType().stringValue().equals("()V")) dwfVoid.add(m.methodName().stringValue());
        Map<String, Integer> counts = new TreeMap<>();
        String mode = a.length > 1 ? a[1] : "counts";
        for (ClassModel cm : models.values()) {
            String cn = cm.thisClass().asInternalName();
            boolean isPainter = isSub(cn, "dXM", sup) && cm.methods().stream().anyMatch(m ->
                    m.methodName().stringValue().equals("beI") && m.methodType().stringValue().equals("(Lcom/bitwig/graphics/ijY;)V"));
            for (MethodModel m : cm.methods()) {
                m.code().ifPresent(code -> {
                    for (CodeElement ce : code) {
                        if (ce instanceof InvokeInstruction ii && ii.type().stringValue().equals("()V")
                                && dwfVoid.contains(ii.name().stringValue())
                                && isSub(ii.owner().asInternalName(), "dwF", sup)) {
                            counts.merge(ii.name().stringValue(), 1, Integer::sum);
                            if (isPainter && mode.equals("painters"))
                                System.out.println(cn + "." + m.methodName() + m.methodType() + " -> " + ii.owner().asInternalName() + "." + ii.name());
                        }
                    }
                });
            }
        }
        if (mode.equals("counts")) {
            counts.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).limit(25)
                    .forEach(en -> System.out.println(en.getValue() + "\t" + en.getKey()));
        }
    }

    static boolean isSub(String c, String target, Map<String, String> sup) {
        for (int i = 0; c != null && i < 40; i++, c = sup.get(c)) if (c.equals(target)) return true;
        return false;
    }
}
