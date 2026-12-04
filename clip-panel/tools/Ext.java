import java.lang.classfile.*;
import java.nio.file.*;
import java.util.zip.*;
public class Ext {
  public static void main(String[] a) throws Exception {
    try (ZipFile z = new ZipFile(a[0])) {
      var en = z.entries();
      while (en.hasMoreElements()) {
        var e = en.nextElement();
        if (!e.getName().endsWith(".class")) continue;
        ClassModel cm = ClassFile.of().parse(z.getInputStream(e).readAllBytes());
        String sup = cm.superclass().map(c -> c.asInternalName()).orElse("");
        if (sup.equals(a[1])) {
          System.out.print(cm.thisClass().asInternalName() + " extends " + sup + " :");
          for (var m : cm.methods()) System.out.print(" " + m.methodName().stringValue() + m.methodType().stringValue());
          System.out.println();
        }
      }
    }
  }
}
