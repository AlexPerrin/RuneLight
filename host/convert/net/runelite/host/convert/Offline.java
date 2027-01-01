package net.runelite.host.convert;

import net.runelite.host.NetScan;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import java.util.HashSet;
import java.util.Set;

/**
 * jsoup, which plugins pack to read a page's HTML, can also fetch the page itself, past the host's gate on requests. NetScan would refuse
 * the whole plugin for it, although those seen fetch with RuneLite's client and only parse with jsoup. So its methods and fields
 * that name what NetScan refuses are left out: a plugin that calls one after all gets a NoSuchMethodError. No other package is cut:
 * what a plugin itself connects with is NetScan's to refuse, with the reason said. NetScan reads the result like any other.
 */
final class Offline {
    private Offline() {}

    private static final String PACKAGE = "org/jsoup/";

    static byte[] strip(byte[] cls) {
        ClassReader r = new ClassReader(cls);
        if (!r.getClassName().startsWith(PACKAGE)) return cls;
        Set<String> out = new HashSet<>();
        r.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override public MethodVisitor visitMethod(int acc, String name, String desc, String sig, String[] ex) {
                if (names(desc)) out.add(name + desc);
                return new Finder(() -> out.add(name + desc));
            }
        }, ClassReader.SKIP_DEBUG);
        if (out.isEmpty()) return cls;
        ClassWriter w = new ClassWriter(0);
        r.accept(new ClassVisitor(Opcodes.ASM9, w) {
            @Override public FieldVisitor visitField(int acc, String name, String desc, String sig, Object value) {
                return names(desc) ? null : super.visitField(acc, name, desc, sig, value);
            }
            @Override public MethodVisitor visitMethod(int acc, String name, String desc, String sig, String[] ex) {
                return out.contains(name + desc) ? null : super.visitMethod(acc, name, desc, sig, ex);
            }
        }, ClassReader.SKIP_DEBUG);
        return w.toByteArray();
    }

    private static boolean names(String descriptor) { return NetScan.names(descriptor); }

    /** Says once that the code names something NetScan refuses. */
    private static final class Finder extends MethodVisitor {
        private final Runnable found;
        Finder(Runnable found) { super(Opcodes.ASM9); this.found = found; }

        private void see(String descriptor) { if (names(descriptor)) found.run(); }
        private void see(Object constant) {
            if (constant instanceof Type) see(((Type) constant).getDescriptor());
            if (constant instanceof Handle) { Handle h = (Handle) constant; visitMethodInsn(0, h.getOwner(), h.getName(), h.getDesc(), false); }
        }

        @Override public void visitTypeInsn(int op, String type) { see(Type.getObjectType(type).getDescriptor()); }
        @Override public void visitFieldInsn(int op, String owner, String name, String desc) { see(Type.getObjectType(owner).getDescriptor()); see(desc); }
        @Override public void visitMethodInsn(int op, String owner, String name, String desc, boolean itf) {
            String of = Type.getObjectType(owner).getDescriptor();
            see(of); see(desc);
            if (NetScan.calls(of + "." + name)) found.run();
        }
        @Override public void visitInvokeDynamicInsn(String name, String desc, Handle with, Object... args) {
            see(desc);
            for (Object a : args) see(a);
        }
        @Override public void visitLdcInsn(Object value) { see(value); }
        @Override public void visitMultiANewArrayInsn(String desc, int dims) { see(desc); }
        @Override public void visitTryCatchBlock(Label a, Label b, Label to, String type) { if (type != null) see(Type.getObjectType(type).getDescriptor()); }
    }
}
