import java.lang.classfile.*;
import java.lang.classfile.instruction.InvokeInstruction;
import java.util.*;
import java.util.zip.*;
/** Lists methods in bitwig.jar (read in place) that invoke name+descriptor. */
public class Callers {
    public static void main(String[] a) throws Exception {
        try (ZipFile zf = new ZipFile(a[0])) {
            for (Enumeration<? extends ZipEntry> en = zf.entries(); en.hasMoreElements();) {
                ZipEntry e = en.nextElement();
                if (!e.getName().endsWith(".class")) continue;
                ClassModel cm;
                try { cm = ClassFile.of().parse(zf.getInputStream(e).readAllBytes()); } catch (Throwable t) { continue; }
                for (MethodModel m : cm.methods()) m.code().ifPresent(code -> {
                    for (CodeElement ce : code)
                        if (ce instanceof InvokeInstruction ii && ii.name().stringValue().equals(a[1]) && (a[2].equals("*") || ii.type().stringValue().equals(a[2])) && (a.length < 4 || ii.owner().asInternalName().equals(a[3])))
                            System.out.println(cm.thisClass().asInternalName() + "." + m.methodName() + m.methodType().stringValue() + " -> " + ii.owner().asInternalName());
                });
            }
        }
    }
}
