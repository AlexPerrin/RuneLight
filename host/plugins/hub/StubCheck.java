import java.io.File;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.Handle;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

/**
 * The methods of RuneLite's API that a plugin can call and nothing of the host does: every class of it that has one leaves it to a generated
 * *Stub (which throws) or *Bag (which does nothing), or no class has it. host/build.sh puts them in host.jar as api-missing.txt, which
 * LinkScan reads: `Lnet/runelite/api/Client;.setCameraSpeed(F)V`, under each interface that has it.
 *   java -cp <the host's classes>:<RuneLite's jars>:<the ASM jar>:<android.jar> StubCheck.java <the host's classes> <RuneLite's API jar>
 */
public class StubCheck {
    public static void main(String[] a) throws Exception {
        ClassLoader loader = StubCheck.class.getClassLoader();
        List<Class<?>> host = new ArrayList<>();
        Set<String> lambdas = new HashSet<>();   // the interfaces that code of the host makes a lambda of
        Path root = Paths.get(a[0]);
        List<Path> files;
        try (Stream<Path> s = Files.walk(root.resolve("net/runelite"))) {
            files = s.filter(f -> f.toString().endsWith(".class")).collect(Collectors.toList());
        }
        for (Path f : files) {
            host.add(Class.forName(name(root.relativize(f).toString()), false, loader));
            new ClassReader(Files.readAllBytes(f)).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override public MethodVisitor visitMethod(int acc, String name, String desc, String sig, String[] ex) {
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override public void visitInvokeDynamicInsn(String n, String d, Handle with, Object... args) { lambdas.add(Type.getReturnType(d).getClassName()); }
                    };
                }
            }, ClassReader.SKIP_DEBUG);
        }
        List<Class<?>> api = new ArrayList<>();
        try (ZipFile zip = new ZipFile(new File(a[1]))) {
            for (String n : zip.stream().map(e -> e.getName()).filter(n -> n.endsWith(".class")).collect(Collectors.toList())) api.add(Class.forName(name(n), false, loader));
        }
        for (Class<?> c : api) if (!c.isInterface()) host.add(c);   // some are classes of RuneLite's own
        Set<String> out = new TreeSet<>();
        for (Class<?> face : api) {
            if (!face.isInterface() || face.isAnnotation() || lambdas.contains(face.getName())) continue;
            List<Class<?>> have = host.stream().filter(h -> face.isAssignableFrom(h) && !h.isInterface() && !Modifier.isAbstract(h.getModifiers())
                && !stub(h)).collect(Collectors.toList());
            for (Method m : face.getMethods()) {
                if (!Modifier.isAbstract(m.getModifiers())) continue;
                boolean done = false;
                for (Class<?> h : have) done |= !stub(h.getMethod(m.getName(), m.getParameterTypes()).getDeclaringClass());
                if (!done) out.add(Type.getDescriptor(face) + "." + m.getName() + Type.getMethodDescriptor(m));
            }
        }
        out.forEach(System.out::println);
    }

    private static String name(String file) { return file.substring(0, file.length() - ".class".length()).replace('/', '.'); }
    private static boolean stub(Class<?> c) { return c.getSimpleName().endsWith("Stub") || c.getSimpleName().endsWith("Bag"); }
}
