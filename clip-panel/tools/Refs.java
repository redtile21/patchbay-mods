import java.lang.classfile.*;
import java.lang.classfile.attribute.*;
import java.lang.classfile.constantpool.*;
import java.lang.classfile.instruction.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.*;

/**
 * Lists every Bitwig reference (class, field, method, override) per source line of a mod's classes, so two builds
 * of the same source can be compared line by line: {@code java Refs.java <classes-dir-or-jar> [package-prefix]}.
 * Used to port the Windows-names source to macOS names: the Patchbay-prepared helper.jar is the reference.
 */
public class Refs {
    static String prefix = "dev/redtile21/clippanel/";

    public static void main(String[] a) throws Exception {
        if (a.length > 1) prefix = a[1];
        Path root = Path.of(a[0]);
        List<byte[]> classes = new ArrayList<>();
        if (Files.isDirectory(root)) {
            try (Stream<Path> s = Files.walk(root)) {
                for (Path p : s.filter(p -> p.toString().endsWith(".class")).sorted().toList()) classes.add(Files.readAllBytes(p));
            }
        } else {
            try (FileSystem fs = FileSystems.newFileSystem(root)) {
                try (Stream<Path> s = Files.walk(fs.getPath("/"))) {
                    for (Path p : s.filter(p -> p.toString().endsWith(".class")).sorted().toList()) classes.add(Files.readAllBytes(p));
                }
            }
        }
        TreeMap<String, List<String>> out = new TreeMap<>();
        for (byte[] b : classes) {
            ClassModel cm = ClassFile.of().parse(b);
            String cn = cm.thisClass().asInternalName();
            if (!cn.startsWith(prefix)) continue;
            String src = cm.findAttribute(Attributes.sourceFile()).map(x -> x.sourceFile().stringValue()).orElse("?");
            List<String> head = new ArrayList<>();
            cm.superclass().ifPresent(s -> head.add("super " + s.asInternalName()));
            for (ClassEntry i : cm.interfaces()) head.add("impl " + i.asInternalName());
            for (FieldModel f : cm.fields()) head.add("field " + f.fieldType().stringValue());
            for (MethodModel m : cm.methods()) {
                String sig = m.methodName().stringValue() + m.methodType().stringValue();
                if (sig.matches(".*L[A-Za-z0-9_$/]*;.*") || !m.methodName().stringValue().startsWith("lambda$"))
                    head.add("method " + sig);
            }
            out.computeIfAbsent(src + " " + cn + " #decl", k -> new ArrayList<>()).addAll(filter(head));
            for (MethodModel m : cm.methods()) {
                Optional<CodeModel> code = m.code();
                if (code.isEmpty()) continue;
                int line = -1;
                for (CodeElement e : code.get()) {
                    if (e instanceof LineNumber ln) { line = ln.line(); continue; }
                    String r = null;
                    if (e instanceof InvokeInstruction ii) r = ii.owner().asInternalName() + "." + ii.name().stringValue() + ii.type().stringValue();
                    else if (e instanceof FieldInstruction fi) r = fi.owner().asInternalName() + "." + fi.name().stringValue() + ":" + fi.type().stringValue();
                    else if (e instanceof TypeCheckInstruction tc) r = "type " + tc.type().asInternalName();
                    else if (e instanceof NewObjectInstruction no) r = "new " + no.className().asInternalName();
                    else if (e instanceof InvokeDynamicInstruction id) r = "indy " + id.name().stringValue() + id.typeSymbol().descriptorString();
                    else if (e instanceof ConstantInstruction.LoadConstantInstruction lc && lc.constantEntry() instanceof ClassEntry ce) r = "ldc " + ce.asInternalName();
                    if (r == null) continue;
                    String key = String.format("%s:%05d", src, line);
                    out.computeIfAbsent(key, k -> new ArrayList<>()).add(r);
                }
            }
        }
        for (var en : out.entrySet()) {
            List<String> v = filter(en.getValue());
            if (v.isEmpty()) continue;
            if (en.getKey().endsWith("#decl")) Collections.sort(v);
            System.out.println(en.getKey() + "\t" + String.join(" | ", v));
        }
    }

    /** Keep only entries that mention a Bitwig (non-JDK, non-mod) name. */
    static List<String> filter(List<String> in) {
        List<String> o = new ArrayList<>();
        o.addAll(in);
        return o;
    }

    static boolean bitwig(String s) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("L?([A-Za-z_$][A-Za-z0-9_$/]*)[.;:(]|^(?:type|new|ldc|super|impl) ([A-Za-z0-9_$/]+)").matcher(s);
        // simple: does any token look like a non-java, non-mod class?
        for (String tok : s.split("[ .;:()|\\[]+")) {
            String t = tok.startsWith("L") && tok.contains("/") ? tok.substring(1) : tok;
            if (t.isEmpty()) continue;
            if (t.startsWith("java/") || t.startsWith("javax/") || t.startsWith("jdk/") || t.startsWith("dev/") || t.startsWith("bml/") || t.startsWith("sun/")) continue;
            if (t.contains("/") || isObfClass(t)) return true;
        }
        return false;
    }

    static boolean isObfClass(String t) {
        return t.matches("L?[A-Za-z][A-Za-z0-9_]{1,4}") && !t.matches("[a-z]+") && Character.isUpperCase(t.charAt(0)) == Character.isUpperCase(t.charAt(0)) && !Set.of("V", "Z", "I", "J", "D", "F").contains(t);
    }
}
