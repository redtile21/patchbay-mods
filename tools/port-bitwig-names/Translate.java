import com.sun.source.tree.*;
import com.sun.source.util.*;

import javax.lang.model.element.*;
import javax.lang.model.type.*;
import javax.lang.model.util.*;
import javax.tools.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/**
 * Rewrites a mod's Java sources from one Bitwig build's obfuscated names to another's, using a Patchbay remap
 * `<old>__<new>.tsv.gz`. javac compiles the sources against a compile jar in the OLD names (StubRenamer.java makes
 * one), so every name is resolved by its real symbol: `x.beI(...)` is renamed by what `x` is, not by text.
 *
 * Rewritten: class names (imports, qualified names, simple names), method and field names at every use, method
 * references, declarations that override a Bitwig method, and the strings of `@Hook(method = ..., call = ...)`.
 * Not rewritten: comments (they keep the old names). Any name the remap doesn't know is reported and fails the run.
 *
 *   java Translate.java <old__new.tsv.gz> <classpath with the old-named compile jar> <src folder>
 */
public class Translate {
    static Remap remap;
    static final List<String> problems = new ArrayList<>();

    public static void main(String[] a) throws Exception {
        remap = Remap.load(Path.of(a[0]));
        Path src = Path.of(a[2]);
        List<Path> files;
        try (var s = Files.walk(src)) { files = s.filter(p -> p.toString().endsWith(".java")).sorted().toList(); }
        JavaCompiler jc = ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> diags = new DiagnosticCollector<>();
        StandardJavaFileManager fm = jc.getStandardFileManager(diags, null, StandardCharsets.UTF_8);
        JavacTask task = (JavacTask) jc.getTask(null, fm, diags,
                List.of("--release", "21", "-proc:none", "-implicit:none", "-cp", a[1], "-sourcepath", src.toString()),
                null, fm.getJavaFileObjectsFromPaths(files));
        Iterable<? extends CompilationUnitTree> units = task.parse();
        task.analyze();
        for (Diagnostic<?> d : diags.getDiagnostics()) {
            if (d.getKind() == Diagnostic.Kind.ERROR) problems.add("javac: " + d);
        }
        if (!problems.isEmpty()) { problems.forEach(System.out::println); System.out.println("TRANSLATE_FAILED"); System.exit(1); }
        Trees trees = Trees.instance(task);
        int changed = 0, edits = 0;
        Map<Path, String> out = new LinkedHashMap<>();
        for (CompilationUnitTree cu : units) {
            String text = cu.getSourceFile().getCharContent(true).toString();
            Scanner sc = new Scanner(cu, trees, task.getTypes(), task.getElements(), text);
            sc.scan(cu, null);
            if (sc.edits.isEmpty()) continue;
            sc.edits.sort(Comparator.comparingInt((int[] e) -> e[0]).reversed());
            StringBuilder b = new StringBuilder(text);
            int last = Integer.MAX_VALUE;
            for (int i = 0; i < sc.edits.size(); i++) {
                int[] e = sc.edits.get(i);
                if (e[1] > last) { problems.add(cu.getSourceFile().getName() + ": overlapping edits at " + e[0]); continue; }
                b.replace(e[0], e[1], sc.texts.get(e));
                last = e[0];
            }
            edits += sc.edits.size();
            out.put(Path.of(cu.getSourceFile().toUri()), b.toString());
            changed++;
        }
        if (!problems.isEmpty()) { problems.forEach(System.out::println); System.out.println("TRANSLATE_FAILED"); System.exit(1); }
        for (Map.Entry<Path, String> e : out.entrySet()) Files.writeString(e.getKey(), e.getValue(), StandardCharsets.UTF_8);
        System.out.println("TRANSLATE_OK " + changed + " file(s), " + edits + " edit(s) in " + src);
    }

    // ---------- Names ----------

    /** Bitwig's raw internal name of a class (package-less classes without bitwig/obf), or null if not Bitwig's. */
    static String rawClass(Elements el, TypeElement t) {
        String raw = Remap.raw(el.getBinaryName(t).toString().replace('.', '/'));
        return remap.classes.containsKey(raw) ? raw : null;
    }

    static String newClass(String raw) { return remap.classes.get(raw); }

    /** How source names a raw class: bitwig.obf.X for package-less ones, nested classes with dots. */
    static String sourceName(String raw) { return Remap.jar(raw).replace('/', '.').replace('$', '.'); }

    static String simpleName(String raw) {
        String s = raw.substring(raw.lastIndexOf('/') + 1);
        return s.substring(s.lastIndexOf('$') + 1);
    }

    static String desc(Types types, Elements el, TypeMirror t) {
        t = types.erasure(t);
        switch (t.getKind()) {
            case BOOLEAN: return "Z"; case BYTE: return "B"; case CHAR: return "C"; case SHORT: return "S";
            case INT: return "I"; case LONG: return "J"; case FLOAT: return "F"; case DOUBLE: return "D";
            case VOID: return "V";
            case ARRAY: return "[" + desc(types, el, ((ArrayType) t).getComponentType());
            case DECLARED: {
                TypeElement te = (TypeElement) ((DeclaredType) t).asElement();
                return "L" + Remap.raw(el.getBinaryName(te).toString().replace('.', '/')) + ";";
            }
            default: throw new IllegalStateException("no descriptor for " + t + " (" + t.getKind() + ")");
        }
    }

    static String methodDesc(Types types, Elements el, ExecutableElement m) {
        StringBuilder b = new StringBuilder("(");
        for (VariableElement p : m.getParameters()) b.append(desc(types, el, p.asType()));
        return b.append(')').append(desc(types, el, m.getReturnType())).toString();
    }

    // ---------- The scan ----------

    static final class Scanner extends TreePathScanner<Void, Void> {
        final CompilationUnitTree cu; final Trees trees; final Types types; final Elements el; final String text;
        final SourcePositions pos;
        final List<int[]> edits = new ArrayList<>();
        final Map<int[], String> texts = new IdentityHashMap<>();

        Scanner(CompilationUnitTree cu, Trees trees, Types types, Elements el, String text) {
            this.cu = cu; this.trees = trees; this.types = types; this.el = el; this.text = text;
            this.pos = trees.getSourcePositions();
        }

        String where(Tree t) {
            long p = pos.getStartPosition(cu, t);
            return cu.getSourceFile().getName() + ":" + cu.getLineMap().getLineNumber(p);
        }

        void edit(Tree at, int start, int end, String expected, String replacement) {
            if (start < 0 || end < start || end > text.length() || !text.substring(start, end).equals(expected)) {
                problems.add(where(at) + ": expected '" + expected + "' at " + start + ", found '"
                        + (start < 0 || end < start || end > text.length() ? "?" : text.substring(start, end)) + "'");
                return;
            }
            if (expected.equals(replacement)) return;
            for (int[] x : edits) {
                // The same tree reached twice (an anonymous class's supertype): keep one edit.
                if (x[0] == start && x[1] == end && texts.get(x).equals(replacement)) return;
            }
            int[] e = {start, end};
            edits.add(e);
            texts.put(e, replacement);
        }

        /** The new name of a Bitwig method or field, or null if the element isn't a Bitwig member. */
        String memberName(Tree at, Element e) {
            if (!(e.getEnclosingElement() instanceof TypeElement owner)) return null;
            String rawOwner = rawClass(el, owner);
            if (rawOwner == null) return null;
            String key;
            if (e instanceof ExecutableElement m) {
                if (m.getKind() == ElementKind.CONSTRUCTOR || m.getKind() == ElementKind.STATIC_INIT) return null;
                key = "M\t" + rawOwner + "\t" + m.getSimpleName() + "\t" + methodDesc(types, el, m);
            } else if (e instanceof VariableElement v && (v.getKind() == ElementKind.FIELD || v.getKind() == ElementKind.ENUM_CONSTANT)) {
                key = "F\t" + rawOwner + "\t" + v.getSimpleName() + "\t" + desc(types, el, v.asType());
            } else return null;
            String mapped = remap.members.get(key);
            if (mapped == null) {
                // Members of java.lang.Object / Enum seen through a Bitwig type (values(), name(), ordinal()) aren't mapped.
                if (e.getModifiers().contains(Modifier.PUBLIC) && isJdkInherited(owner, e)) return null;
                problems.add(where(at) + ": no mapping for " + key.replace('\t', ' '));
                return null;
            }
            return mapped.split("\t")[2];
        }

        boolean isJdkInherited(TypeElement owner, Element e) {
            String n = e.getSimpleName().toString();
            return owner.getKind() == ElementKind.ENUM && (n.equals("values") || n.equals("valueOf"));
        }

        int start(Tree t) { return (int) pos.getStartPosition(cu, t); }
        int end(Tree t) { return (int) pos.getEndPosition(cu, t); }

        /** Trees javac made up (an implicit constructor's super() call) have no source text. */
        boolean synthetic(Tree t) { return start(t) < 0 || end(t) < 0 || end(t) <= start(t); }

        @Override public Void visitIdentifier(IdentifierTree t, Void v) {
            if (synthetic(t)) return null;
            Element e = trees.getElement(getCurrentPath());
            if (e == null) return null;
            String name = t.getName().toString();
            if (e instanceof TypeElement te) {
                String raw = rawClass(el, te);
                if (raw != null) edit(t, start(t), start(t) + name.length(), name, simpleName(newClass(raw)));
            } else if (!name.equals("this") && !name.equals("super")) {
                String n = memberName(t, e);
                if (n != null) edit(t, start(t), start(t) + name.length(), name, n);
            }
            return null;
        }

        @Override public Void visitMemberSelect(MemberSelectTree t, Void v) {
            if (synthetic(t)) return super.visitMemberSelect(t, v);
            String name = t.getIdentifier().toString();
            if (name.equals("class") || name.equals("this") || name.equals("*")) return super.visitMemberSelect(t, v);
            Element e = trees.getElement(getCurrentPath());
            if (e instanceof TypeElement te) {
                String raw = rawClass(el, te);
                if (raw != null) {
                    Element q = trees.getElement(new TreePath(getCurrentPath(), t.getExpression()));
                    if (q instanceof PackageElement) { // com.bitwig.x.ytz, bitwig.obf.CmH: the whole name
                        String old = text.substring(start(t), end(t));
                        if (old.replaceAll("\\s", "").equals(sourceName(raw))) {
                            edit(t, start(t), end(t), old, sourceName(newClass(raw)));
                        } else problems.add(where(t) + ": can't rewrite " + old);
                        return null;
                    }
                    edit(t, end(t) - name.length(), end(t), name, simpleName(newClass(raw)));
                }
                return super.visitMemberSelect(t, v);
            }
            if (e != null) {
                String n = memberName(t, e);
                if (n != null) edit(t, end(t) - name.length(), end(t), name, n);
            }
            return super.visitMemberSelect(t, v);
        }

        @Override public Void visitMemberReference(MemberReferenceTree t, Void v) {
            String name = t.getName().toString();
            if (!name.equals("<init>") && !synthetic(t)) {
                Element e = trees.getElement(getCurrentPath());
                if (e != null) {
                    String n = memberName(t, e);
                    if (n != null) edit(t, end(t) - name.length(), end(t), name, n);
                }
            }
            return super.visitMemberReference(t, v);
        }

        /** A mod's method that overrides a Bitwig method must take the new name too. */
        @Override public Void visitMethod(MethodTree t, Void v) {
            Element e = trees.getElement(getCurrentPath());
            if (!synthetic(t) && e instanceof ExecutableElement m && m.getKind() == ElementKind.METHOD
                    && m.getEnclosingElement() instanceof TypeElement owner && rawClass(el, owner) == null) {
                String renamed = null;
                for (TypeMirror sup : allSupertypes(owner.asType())) {
                    TypeElement ste = (TypeElement) ((DeclaredType) sup).asElement();
                    if (rawClass(el, ste) == null) continue;
                    for (Element member : ste.getEnclosedElements()) {
                        if (member instanceof ExecutableElement sm && el.overrides(m, sm, owner)) {
                            String n = memberName(t, sm);
                            if (n != null) renamed = n;
                        }
                    }
                }
                if (renamed != null) {
                    String name = t.getName().toString();
                    int from = t.getReturnType() != null ? end(t.getReturnType()) : start(t);
                    Matcher mt = Pattern.compile("\\b" + Pattern.quote(name) + "\\s*\\(").matcher(text);
                    if (mt.find(from)) edit(t, mt.start(), mt.start() + name.length(), name, renamed);
                    else problems.add(where(t) + ": can't find the name of " + name);
                }
            }
            return super.visitMethod(t, v);
        }

        List<TypeMirror> allSupertypes(TypeMirror t) {
            List<TypeMirror> out = new ArrayList<>();
            Deque<TypeMirror> todo = new ArrayDeque<>(types.directSupertypes(t));
            Set<String> seen = new HashSet<>();
            while (!todo.isEmpty()) {
                TypeMirror s = todo.pop();
                if (s.getKind() != TypeKind.DECLARED || !seen.add(types.erasure(s).toString())) continue;
                out.add(s);
                todo.addAll(types.directSupertypes(s));
            }
            return out;
        }

        /** @Hook(target = X.class, method = "name(desc)", callOwner = Y.class, call = "name(desc)") */
        @Override public Void visitAnnotation(AnnotationTree t, Void v) {
            Element type = trees.getElement(new TreePath(getCurrentPath(), t.getAnnotationType()));
            if (type instanceof TypeElement te && te.getQualifiedName().contentEquals("bml.api.Hook")) {
                Map<String, ExpressionTree> args = new HashMap<>();
                for (ExpressionTree arg : t.getArguments()) {
                    if (arg instanceof AssignmentTree as && as.getVariable() instanceof IdentifierTree id) {
                        args.put(id.getName().toString(), as.getExpression());
                    }
                }
                hookString(args.get("target"), args.get("method"));
                hookString(args.get("callOwner"), args.get("call"));
            }
            return super.visitAnnotation(t, v);
        }

        void hookString(ExpressionTree ownerTree, ExpressionTree stringTree) {
            if (ownerTree == null || stringTree == null) return;
            if (!(stringTree instanceof LiteralTree lit) || !(lit.getValue() instanceof String value)) {
                problems.add(where(stringTree) + ": @Hook string isn't a literal");
                return;
            }
            if (!(ownerTree instanceof MemberSelectTree ms) || !ms.getIdentifier().contentEquals("class")) {
                problems.add(where(ownerTree) + ": @Hook class isn't X.class");
                return;
            }
            Element oe = trees.getElement(new TreePath(new TreePath(getCurrentPath(), ownerTree), ms.getExpression()));
            if (!(oe instanceof TypeElement owner) || rawClass(el, owner) == null) return;
            String rawOwner = rawClass(el, owner);
            int paren = value.indexOf('(');
            String translated;
            if (paren < 0) { // a name alone matches every overload: all of them must get the same new name
                Set<String> names = new TreeSet<>();
                String prefix = "M\t" + rawOwner + "\t" + value + "\t";
                remap.members.forEach((k, nv) -> { if (k.startsWith(prefix)) names.add(nv.split("\t")[2]); });
                if (names.size() != 1) { problems.add(where(stringTree) + ": " + rawOwner + "." + value + " maps to " + names); return; }
                translated = names.iterator().next();
                String quoted = "\"" + value + "\"";
                int s0 = start(stringTree);
                edit(stringTree, s0, s0 + quoted.length(), quoted, "\"" + translated + "\"");
                return;
            }
            String name = value.substring(0, paren), d = value.substring(paren);
            if (name.equals("<init>") || name.equals("<clinit>")) {
                translated = name + Remap.map(d, c -> remap.classes.getOrDefault(c, c));
            } else {
                String mapped = remap.members.get("M\t" + rawOwner + "\t" + name + "\t" + d);
                if (mapped == null) { problems.add(where(stringTree) + ": no mapping for " + rawOwner + "." + value); return; }
                String[] p = mapped.split("\t");
                translated = p[2] + p[3];
            }
            String quoted = "\"" + value + "\"";
            int s = start(stringTree);
            edit(stringTree, s, s + quoted.length(), quoted, "\"" + translated + "\"");
        }
    }
}
