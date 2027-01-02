import java.nio.file.*;
import java.util.*;
import java.util.stream.*;
import org.objectweb.asm.*;

/**
 * Grand Exchange keeps its trade history in the app: the one call of Client.getEnvironment() in
 * GrandExchangePlugin.updateTradeHistory, which keeps no trade unless the answer is 0, becomes 0. The host's own
 * answer stays 1 for every other reader, so Loot Tracker uploads nothing (docs/app-telemetry.md).
 * It refuses a RuneLite whose readers of the environment are not the three this was decided on, one that asks
 * elsewhere than there, and one whose Grand Exchange names a way to the network (1.13.1's uploaded each trade).
 * usage: java -cp <the ASM jar> OfferHistory.java <the directory of RuneLite's client classes>
 */
public class OfferHistory {
    static final String CLIENT = "net/runelite/client/", PACKAGE = CLIENT + "plugins/grandexchange/", PLUGIN = PACKAGE + "GrandExchangePlugin";
    static final Set<String> READERS = Set.of(PLUGIN, CLIENT + "plugins/loottracker/LootTrackerPlugin", CLIENT + "RuneLiteModule");
    static final List<String> NETWORK = List.of("okhttp3/", "java/net/", "javax/net/", "java/nio/channels/", "net/runelite/http/", CLIENT + "RuneLiteAPI");
    static final String PRICES = "net/runelite/http/api/item/";   // the items' prices it is handed, from ItemManager

    public static void main(String[] a) throws Exception {
        Path root = Paths.get(a[0]);
        Set<String> readers = new TreeSet<>();
        List<String> refused = new ArrayList<>();
        List<Path> files;
        try (Stream<Path> all = Files.walk(root)) {
            files = all.filter(f -> f.toString().endsWith(".class")).collect(Collectors.toList());
        }
        for (Path f : files) {
            ClassReader r = new ClassReader(Files.readAllBytes(f));
            Set<String> names = constants(r);
            if (names.contains("getEnvironment")) readers.add(r.getClassName());
            if (r.getClassName().startsWith(PACKAGE))
                for (String n : names)
                    for (String w : NETWORK)
                        if (n.replace(PRICES, "").contains(w)) refused.add(r.getClassName() + " names " + n);
        }
        if (!readers.equals(READERS)) refused.add("the environment is read by " + readers);
        int[] calls = {0, 0};
        Path plugin = root.resolve(PLUGIN + ".class");
        byte[] out = refused.isEmpty() ? rewrite(Files.readAllBytes(plugin), calls) : null;
        if (out != null && (calls[0] != 1 || calls[1] != 0))
            refused.add("the plugin reads the environment " + calls[0] + " times in updateTradeHistory, " + calls[1] + " elsewhere");
        if (!refused.isEmpty()) {
            refused.forEach(l -> System.out.println("offer history: " + l));
            System.out.println("offer history: refused -> read what this RuneLite's Grand Exchange and its readers of getEnvironment do, then host/gen/OfferHistory.java");
            System.exit(1);
        }
        Files.write(plugin, out);
        System.out.println("offer history: kept");
    }

    /** All the text of a class's constant pool: the types, members and strings it names. */
    static Set<String> constants(ClassReader r) {
        Set<String> out = new HashSet<>();
        char[] buf = new char[r.getMaxStringLength()];
        for (int i = 1; i < r.getItemCount(); i++) {
            int at = r.getItem(i);
            if (at == 0) continue;
            switch (r.readByte(at - 1)) {
                case 7: case 8: case 16: out.add(r.readUTF8(at, buf)); break;                            // class, string, method type
                case 12: out.add(r.readUTF8(at, buf)); out.add(r.readUTF8(at + 2, buf)); break;          // name and type
                default:
            }
        }
        // the types of its own fields and methods, which no reference need name
        r.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override public FieldVisitor visitField(int acc, String n, String d, String s, Object v) { out.add(d); return null; }
            @Override public MethodVisitor visitMethod(int acc, String n, String d, String s, String[] e) { out.add(d); return null; }
        }, ClassReader.SKIP_CODE);
        return out;
    }

    /** calls: of getEnvironment, in updateTradeHistory (each made 0) and elsewhere. */
    static byte[] rewrite(byte[] cls, int[] calls) {
        ClassReader r = new ClassReader(cls);
        ClassWriter w = new ClassWriter(0);
        r.accept(new ClassVisitor(Opcodes.ASM9, w) {
            @Override
            public MethodVisitor visitMethod(int acc, String name, String desc, String sig, String[] ex) {
                return new MethodVisitor(Opcodes.ASM9, super.visitMethod(acc, name, desc, sig, ex)) {
                    @Override
                    public void visitMethodInsn(int op, String owner, String n, String d, boolean itf) {
                        if (!n.equals("getEnvironment")) { super.visitMethodInsn(op, owner, n, d, itf); return; }
                        boolean here = name.equals("updateTradeHistory");
                        calls[here ? 0 : 1]++;
                        if (!here) { super.visitMethodInsn(op, owner, n, d, itf); return; }
                        super.visitInsn(Opcodes.POP);
                        super.visitInsn(Opcodes.ICONST_0);
                    }
                };
            }
        }, 0);
        return w.toByteArray();
    }
}
