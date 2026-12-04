import java.lang.classfile.*;
import java.util.zip.*;
public class Ret {
  public static void main(String[] a) throws Exception {
    try (ZipFile z = new ZipFile(a[0])) {
      var en = z.entries();
      while (en.hasMoreElements()) {
        var e = en.nextElement();
        if (!e.getName().endsWith(".class")) continue;
        ClassModel cm = ClassFile.of().parse(z.getInputStream(e).readAllBytes());
        for (var m : cm.methods()) {
          String d = m.methodType().stringValue();
          if (d.endsWith(")" + a[1]) && (m.flags().has(java.lang.reflect.AccessFlag.PUBLIC)))
            System.out.println(cm.thisClass().asInternalName() + "." + m.methodName().stringValue() + d
              + (m.flags().has(java.lang.reflect.AccessFlag.STATIC) ? " static" : ""));
        }
      }
    }
  }
}
