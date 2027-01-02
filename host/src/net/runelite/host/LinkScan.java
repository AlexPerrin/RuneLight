package net.runelite.host;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * What a converted plugin jar asks for that this app does not have, read from the dex without running any of it: a class it extends or uses
 * the members of, a method or a field, each looked up as Android does when the code comes to it; and the methods of RuneLite's API and of
 * java.awt and javax.swing that the host has but does not do (api-missing.txt in host.jar, made by host/build.sh). What a plugin asks for by reflection
 * is not seen, nor whether it would ever come to ask. host/plugins/hub/stubcheck.sh runs it on the PC.
 */
final class LinkScan {
    private static final String OBJECT = "Ljava/lang/Object;";

    private final ClassLoader host;
    private final Set<String> undone;
    private final Map<String, Own> own = new HashMap<>();             // the jar's classes, by descriptor
    private final Map<String, Class<?>> classes = new HashMap<>();    // the host's; null: it has none
    private final Map<Class<?>, Set<String>> members = new HashMap<>();
    private final Set<String> missing = new TreeSet<>();

    private static final class Own {
        final List<String> above = new ArrayList<>();
        final Set<String> members = new HashSet<>();
    }

    private LinkScan(ClassLoader host, Set<String> undone) { this.host = host; this.undone = undone; }

    /** In order, a class as `Ljava/awt/Robot;`, a method as `Ljava/awt/Robot;.mouseMove(II)V`, a field as `Ljava/awt/Robot;.x:I`; those of a missing class are not listed. */
    static List<String> missing(File jar, ClassLoader host, Collection<String> undone) throws IOException {
        LinkScan s = new LinkScan(host, new HashSet<>(undone));
        List<Dex> all = new ArrayList<>();
        try (ZipFile zip = new ZipFile(jar)) {
            for (Enumeration<? extends ZipEntry> en = zip.entries(); en.hasMoreElements(); ) {
                ZipEntry e = en.nextElement();
                if (e.getName().matches("classes\\d*\\.dex")) all.add(new Dex(NetScan.readAll(zip.getInputStream(e))));
            }
        }
        for (Dex d : all) d.classes(s.own);
        for (Own o : s.own.values()) for (String up : o.above) s.has(up);
        for (Dex d : all) d.references(s);
        return new ArrayList<>(s.missing);
    }

    /** One of those in the words of the page: java.awt.Robot, java.awt.Robot.mouseMove. */
    static String said(String missing) {
        int end = missing.indexOf(';');
        String type = missing.substring(1, end).replace('/', '.').replace('$', '.');
        if (end + 1 == missing.length()) return type;
        String member = missing.substring(end + 2).replaceFirst("[(:].*", "");
        return member.equals("<init>") ? "new " + type : type + "." + member;
    }

    private boolean has(String type) {
        if (own.containsKey(type) || host(type) != null) return true;
        missing.add(type);
        return false;
    }

    private Class<?> host(String type) {
        if (!classes.containsKey(type)) {
            Class<?> c = null;
            try {
                c = Class.forName(type.substring(1, type.length() - 1).replace('/', '.'), false, host);
            } catch (ClassNotFoundException | LinkageError e) {
                // it has none, or one that lacks what it is made of
            }
            classes.put(type, c);
        }
        return classes.get(type);
    }

    /** Each method or field the code names, once. member: `name(II)V` or `name:I`. */
    private void asks(String type, String member) {
        if (!type.startsWith("L") || type.equals("Ljava/lang/invoke/MethodHandle;") || type.equals("Ljava/lang/invoke/VarHandle;")) return;   // an array's are Object's; these take any arguments
        String of = hosts(type);
        if (of == null || !has(of)) return;
        String in = found(type, member);
        if (in == null || undone.contains(of + "." + member) || undone.contains(in + "." + member)) missing.add(of + "." + member);
    }

    /** The host's class that a class of the jar extends, itself for one of the host's; null: none but Object, so what it lacks is not the app's. */
    private String hosts(String type) {
        while (own.containsKey(type)) type = own.get(type).above.isEmpty() ? OBJECT : own.get(type).above.get(0);
        return type.equals(OBJECT) ? null : type;
    }

    /** The class that has it, null when none has. */
    private String found(String type, String member) {
        Own o = own.get(type);
        if (o == null) {
            Class<?> c = host(type);
            if (c == null) return null;
            String in = found(c, member);
            return in == null && c.isInterface() ? found(Object.class, member) : in;
        }
        if (o.members.contains(member)) return type;
        for (String up : o.above) {
            String in = found(up, member);
            if (in != null) return in;
        }
        return null;
    }

    private String found(Class<?> c, String member) {
        if (declares(c, member)) return descriptor(c);
        if (member.startsWith("<init>")) return null;
        if (c.getSuperclass() != null) {
            String in = found(c.getSuperclass(), member);
            if (in != null) return in;
        }
        for (Class<?> i : c.getInterfaces()) {
            String in = found(i, member);
            if (in != null) return in;
        }
        return null;
    }

    private boolean declares(Class<?> c, String member) {
        if (!members.containsKey(c)) {
            Set<String> all = new HashSet<>();
            try {
                for (Method m : c.getDeclaredMethods()) all.add(m.getName() + descriptor(m.getParameterTypes(), m.getReturnType()));
                for (Constructor<?> m : c.getDeclaredConstructors()) all.add("<init>" + descriptor(m.getParameterTypes(), void.class));
                for (Field f : c.getDeclaredFields()) all.add(f.getName() + ":" + descriptor(f.getType()));
            } catch (LinkageError e) {
                all = null;   // another member of it names a class the host lacks: they cannot be listed
            }
            members.put(c, all);
        }
        Set<String> all = members.get(c);
        return all != null ? all.contains(member) : declaresThat(c, member);
    }

    /** One looked up by itself. */
    private boolean declaresThat(Class<?> c, String member) {
        try {
            int open = member.indexOf('(');
            if (open < 0) {
                c.getDeclaredField(member.substring(0, member.indexOf(':')));
                return true;
            }
            Class<?>[] of = parameters(member.substring(open + 1, member.indexOf(')')));
            if (member.startsWith("<init>")) c.getDeclaredConstructor(of);
            else c.getDeclaredMethod(member.substring(0, open), of);
            return true;
        } catch (ReflectiveOperationException | LinkageError e) {
            return false;
        }
    }

    private Class<?>[] parameters(String descriptors) throws ClassNotFoundException {
        List<Class<?>> out = new ArrayList<>();
        for (int i = 0, from = 0; i < descriptors.length(); from = i) {
            while (descriptors.charAt(i) == '[') i++;
            i = descriptors.charAt(i) == 'L' ? descriptors.indexOf(';', i) + 1 : i + 1;
            String d = descriptors.substring(from, i);
            Class<?> plain = null;
            for (Class<?> p : PLAIN) if (d.equals(descriptor(p))) plain = p;
            out.add(plain != null ? plain : Class.forName(d.startsWith("[") ? d.replace('/', '.') : d.substring(1, d.length() - 1).replace('/', '.'), false, host));
        }
        return out.toArray(new Class<?>[0]);
    }

    private static final Class<?>[] PLAIN = {int.class, boolean.class, long.class, float.class, double.class, byte.class, short.class, char.class, void.class};

    private static String descriptor(Class<?> c) {
        if (c.isArray()) return "[" + descriptor(c.getComponentType());
        if (!c.isPrimitive()) return "L" + c.getName().replace('.', '/') + ";";
        return c == boolean.class ? "Z" : c == long.class ? "J" : c.getName().substring(0, 1).toUpperCase(java.util.Locale.ROOT);
    }

    private static String descriptor(Class<?>[] parameters, Class<?> result) {
        StringBuilder b = new StringBuilder("(");
        for (Class<?> p : parameters) b.append(descriptor(p));
        return b.append(')').append(descriptor(result)).toString();
    }

    /** The tables of one dex file (source.android.com, "Dalvik executable format"). */
    private static final class Dex {
        private final byte[] file;
        private final ByteBuffer b;
        private final String[] types, members;   // members: the methods, then the fields, each `name(II)V` or `name:I`
        private final int methods, fields;

        Dex(byte[] file) {
            this.file = file;
            b = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
            int strings = b.getInt(0x3c), at = b.getInt(0x44);
            types = new String[b.getInt(0x40)];
            for (int i = 0; i < types.length; i++) types[i] = NetScan.string(file, b, strings, b.getInt(at + 4 * i));
            String[] protos = new String[b.getInt(0x48)];
            at = b.getInt(0x4c);
            for (int i = 0; i < protos.length; i++, at += 12) protos[i] = "(" + String.join("", list(b.getInt(at + 8))) + ")" + types[b.getInt(at + 4)];
            fields = b.getInt(0x50);
            methods = b.getInt(0x58);
            members = new String[methods + fields];
            at = b.getInt(0x5c);
            for (int i = 0; i < methods; i++, at += 8) members[i] = NetScan.string(file, b, strings, b.getInt(at + 4)) + protos[b.getShort(at + 2) & 0xffff];
            at = b.getInt(0x54);
            for (int i = 0; i < fields; i++, at += 8) members[methods + i] = NetScan.string(file, b, strings, b.getInt(at + 4)) + ":" + types[b.getShort(at + 2) & 0xffff];
        }

        private List<String> list(int at) {
            List<String> out = new ArrayList<>();
            if (at != 0) for (int i = 0; i < b.getInt(at); i++) out.add(types[b.getShort(at + 4 + 2 * i) & 0xffff]);
            return out;
        }

        void classes(Map<String, Own> to) {
            int at = b.getInt(0x64);
            for (int i = 0; i < b.getInt(0x60); i++, at += 32) {
                Own o = new Own();
                to.put(types[b.getInt(at)], o);
                if (b.getInt(at + 8) != -1) o.above.add(types[b.getInt(at + 8)]);
                o.above.addAll(list(b.getInt(at + 12)));
                if (b.getInt(at + 24) == 0) continue;
                b.position(b.getInt(at + 24));
                int[] n = {number(), number(), number(), number()};   // static and other fields, direct and virtual methods
                for (int k = 0; k < 4; k++) for (int j = 0, index = 0; j < n[k]; j++) {
                    index += number();
                    number();   // its access
                    if (k > 1) number();   // its code
                    o.members.add(members[k > 1 ? index : methods + index]);
                }
            }
        }

        /** A uleb128. */
        private int number() {
            int out = 0, shift = 0, x;
            do {
                x = b.get();
                out |= (x & 0x7f) << shift;
                shift += 7;
            } while (x < 0);
            return out;
        }

        void references(LinkScan to) {
            int at = b.getInt(0x5c);
            for (int i = 0; i < methods; i++, at += 8) to.asks(types[b.getShort(at) & 0xffff], members[i]);
            at = b.getInt(0x54);
            for (int i = 0; i < fields; i++, at += 8) to.asks(types[b.getShort(at) & 0xffff], members[methods + i]);
        }
    }
}
