package net.runelite.host.convert;

import com.android.tools.r8.ByteDataView;
import com.android.tools.r8.CompilationMode;
import com.android.tools.r8.D8;
import com.android.tools.r8.D8Command;
import com.android.tools.r8.DexIndexedConsumer;
import com.android.tools.r8.DiagnosticsHandler;
import com.android.tools.r8.origin.Origin;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Makes of a RuneLite plugin's jar one that Android runs: its classes as dex, its resources, and plugin-classes.txt, the classes with
 * a @PluginDescriptor. The same code on the PC (tools/dex-plugin.sh) and on the phone, where the Hub starts it as a process of its own
 * (net.runelite.host.Hub): what it takes of memory, or its end, is not the game's. One jar gives one file, byte for byte, on both.
 * d8 is given no library: it then leaves out small optimisations and says nothing of it, and the APK carries no list of Android's or RuneLite's classes.
 * usage: Convert <plugin.jar> <out.jar>; exit 0, or what it threw on stderr
 */
public final class Convert {
    private Convert() {}

    private static final int THREADS = 2;   // each holds what it works on: more are little faster and take more memory

    public static void main(String[] args) {
        try {
            convert(new File(args[0]), new File(args[1]));
        } catch (Throwable t) {
            t.printStackTrace();
            System.exit(1);
        }
        System.exit(0);
    }

    static void convert(File in, File out) throws Exception {
        final Map<String, byte[]> files = new TreeMap<>();
        List<String> plugins = new ArrayList<>();
        D8Command.Builder d8 = D8Command.builder(new DiagnosticsHandler() {});
        try (ZipFile zip = new ZipFile(in)) {
            for (Enumeration<? extends ZipEntry> all = zip.entries(); all.hasMoreElements(); ) {
                ZipEntry e = all.nextElement();
                String name = e.getName();
                // of META-INF the manifest alone, where plugins read their version: no signatures, no classes of a newer Java
                if (e.isDirectory() || name.startsWith("META-INF/") && !name.equals("META-INF/MANIFEST.MF")) continue;
                byte[] data = read(zip.getInputStream(e));
                if (name.endsWith("module-info.class") || name.matches("classes\\d*\\.dex|plugin-classes\\.txt")) continue;   // these names are ours
                if (!name.endsWith(".class")) {
                    files.put(name, data);
                    continue;
                }
                if (new String(data, StandardCharsets.ISO_8859_1).contains("Lnet/runelite/client/plugins/PluginDescriptor;"))
                    plugins.add(name.substring(0, name.length() - ".class".length()).replace('/', '.'));
                d8.addClassProgramData(Offline.strip(CompatRewrite.rewrite(data)), Origin.unknown());
            }
        }
        d8.setMode(CompilationMode.RELEASE).setMinApiLevel(26).setProgramConsumer(new DexIndexedConsumer.ForwardingConsumer(null) {
            @Override public void accept(int index, ByteDataView dex, Set<String> classes, DiagnosticsHandler handler) {
                byte[] copy = dex.copyByteData();
                synchronized (files) { files.put(index == 0 ? "classes.dex" : "classes" + (index + 1) + ".dex", copy); }
            }
        });
        ExecutorService threads = Executors.newFixedThreadPool(THREADS);
        try {
            D8.run(d8.build(), threads);
        } finally {
            threads.shutdown();
        }
        Collections.sort(plugins);
        files.put("plugin-classes.txt", String.join("\n", plugins).getBytes(StandardCharsets.UTF_8));
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(out))) {
            for (Map.Entry<String, byte[]> f : files.entrySet()) {
                ZipEntry e = new ZipEntry(f.getKey());
                e.setTime(DAY);
                zip.putNextEntry(e);
                zip.write(f.getValue());
            }
        }
    }

    /** One date for every entry, so that the same jar gives the same file; a day into 1980 whatever the time zone. */
    private static final long DAY = 315705600000L;

    static byte[] read(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        return out.toByteArray();
    }
}
