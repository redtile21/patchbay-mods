import java.io.*;
import java.lang.classfile.*;
import java.lang.constant.ClassDesc;
import java.nio.file.*;
import java.util.*;
import java.util.function.Function;
import java.util.zip.*;
import jdk.internal.classfile.components.ClassRemapper;

/**
 * Renames a compile jar (from `bml-modkit compile-jar`) from a newer Bitwig build's names back to an older build's,
 * using a Patchbay remap `<old>__<new>.tsv.gz`. The result lets javac resolve sources still written in the old names,
 * which Translate.java needs. It's only for compiling: never ship it.
 *
 *   java --add-exports java.base/jdk.internal.classfile.components=ALL-UNNAMED StubRenamer.java \
 *       <compile jar, new build> <old__new.tsv.gz> <out jar, old names>
 */
public class StubRenamer {
    public static void main(String[] a) throws Exception {
        Remap r = Remap.load(Path.of(a[1]));
        Map<String, String> newToOld = new HashMap<>();
        r.classes.forEach((o, n) -> newToOld.put(Remap.jar(n), Remap.jar(o)));
        Map<String, String> memberNewToOld = new HashMap<>();
        r.members.forEach((oldKey, newKey) -> {
            String[] o = oldKey.split("\t"), n = newKey.split("\t");
            memberNewToOld.put(n[0] + "\t" + Remap.jar(n[1]) + "\t" + n[2] + "\t" + Remap.jarDesc(n[3]), o[2]);
        });
        // Classes only the new build has can't be in sources written for the old one. Their names may be taken by
        // renamed old classes, so they move to a package of their own.
        try (ZipFile in = new ZipFile(a[0])) {
            Set<String> olds = new HashSet<>(newToOld.values());
            for (Enumeration<? extends ZipEntry> en = in.entries(); en.hasMoreElements(); ) {
                String n = en.nextElement().getName();
                if (!n.endsWith(".class")) continue;
                n = n.substring(0, n.length() - 6);
                if (!newToOld.containsKey(n) && olds.contains(n)) newToOld.put(n, "bitwig/onlynew/" + n.replace('/', '_'));
            }
        }
        Function<ClassDesc, ClassDesc> classes = d -> {
            if (!d.isClassOrInterface()) return d;
            String s = d.descriptorString();
            String old = newToOld.get(s.substring(1, s.length() - 1));
            return old == null ? d : ClassDesc.ofDescriptor("L" + old + ";");
        };
        ClassRemapper remapper = ClassRemapper.of(classes);
        ClassFile cf = ClassFile.of();
        int renamedClasses = 0, renamedMembers = 0;
        try (ZipFile in = new ZipFile(a[0]);
             ZipOutputStream out = new ZipOutputStream(new FileOutputStream(a[2]))) {
            Set<String> written = new HashSet<>();
            for (Enumeration<? extends ZipEntry> en = in.entries(); en.hasMoreElements(); ) {
                ZipEntry e = en.nextElement();
                byte[] bytes = in.getInputStream(e).readAllBytes();
                String name = e.getName();
                if (name.endsWith(".class")) {
                    ClassModel model = cf.parse(bytes);
                    String owner = model.thisClass().asInternalName();
                    int[] count = {0};
                    ClassTransform members = (cb, ce) -> {
                        if (ce instanceof MethodModel m) {
                            String old = memberNewToOld.get("M\t" + owner + "\t" + m.methodName().stringValue() + "\t" + m.methodType().stringValue());
                            if (old == null || old.equals(m.methodName().stringValue())) { cb.with(ce); return; }
                            count[0]++;
                            cb.withMethod(old, m.methodTypeSymbol(), m.flags().flagsMask(), mb -> {
                                for (MethodElement me : m) if (!(me instanceof AccessFlags)) mb.with(me);
                            });
                        } else if (ce instanceof FieldModel f) {
                            String old = memberNewToOld.get("F\t" + owner + "\t" + f.fieldName().stringValue() + "\t" + f.fieldType().stringValue());
                            if (old == null || old.equals(f.fieldName().stringValue())) { cb.with(ce); return; }
                            count[0]++;
                            cb.withField(old, f.fieldTypeSymbol(), fb -> {
                                fb.withFlags(f.flags().flagsMask());
                                for (FieldElement fe : f) if (!(fe instanceof AccessFlags)) fb.with(fe);
                            });
                        } else cb.with(ce);
                    };
                    bytes = cf.transformClass(model, members);
                    bytes = remapper.remapClass(cf, cf.parse(bytes));
                    renamedMembers += count[0];
                    String mapped = newToOld.get(owner);
                    if (mapped != null) { name = mapped + ".class"; renamedClasses++; }
                }
                if (!written.add(name)) throw new IllegalStateException("two classes map to " + name);
                out.putNextEntry(new ZipEntry(name));
                out.write(bytes);
                out.closeEntry();
            }
        }
        System.out.println("STUB_OK classes renamed " + renamedClasses + ", members renamed " + renamedMembers);
    }
}
