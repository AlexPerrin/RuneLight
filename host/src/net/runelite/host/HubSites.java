package net.runelite.host;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** The websites a plugin reads, as its jar names them: every address in a class of it that works with OkHttp. */
final class HubSites {
    private HubSites() {}

    private static final String HOST = "(?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\\.)+[a-z]{2,}";
    private static final Pattern ADDRESS = Pattern.compile("https://(" + HOST + ")(?![a-z0-9.-]*[\\x01@])", Pattern.CASE_INSENSITIVE), NAME = Pattern.compile(HOST, Pattern.CASE_INSENSITIVE);

    /** Without those every plugin may read, and without Jagex's, which none may. An address put together as the plugin runs is not found, and stays refused. */
    static Set<String> of(byte[] jar) throws IOException {
        Set<String> out = new TreeSet<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(jar))) {
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                if (!e.getName().endsWith(".class") || e.getName().startsWith("META-INF/")) continue;
                List<String> names = new ArrayList<>(), said = new ArrayList<>();
                constants(NetScan.readAll(zip), names, said);
                boolean asks = false;
                for (String s : names) asks |= s.contains("okhttp3/");
                if (!asks) continue;
                boolean parts = names.contains("okhttp3/HttpUrl$Builder") && names.contains("host");   // HttpUrl.Builder.host: a host by itself
                for (String s : said) {
                    for (Matcher m = ADDRESS.matcher(s); m.find(); ) out.add(m.group(1).toLowerCase(java.util.Locale.ROOT));
                    if (parts && NAME.matcher(s).matches() && !s.matches(".*\\.(png|gif|jpe?g|json|js|txt|csv|html?|php|wav|mp3|ogg|zip|properties)")) out.add(s.toLowerCase(java.util.Locale.ROOT));
                }
            }
        }
        out.removeIf(h -> NetGuard.HOSTS.contains(h) || NetGuard.jagex(h));
        return out;
    }

    /** What may be read once those are accepted: GitHub sends who downloads from it on to hosts of its own. */
    static Set<String> reached(Collection<String> accepted) {
        Set<String> out = new TreeSet<>(accepted);
        if (out.contains("github.com")) java.util.Collections.addAll(out, "codeload.github.com", "raw.githubusercontent.com", "objects.githubusercontent.com", "release-assets.githubusercontent.com");
        return out;
    }

    /** Of a class file, every name and text in it, and those that its code has as a text. */
    private static void constants(byte[] cls, List<String> all, List<String> texts) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(cls));
        in.readInt(); in.readInt();
        int n = in.readUnsignedShort();
        String[] at = new String[n];
        List<Integer> text = new ArrayList<>();
        for (int i = 1; i < n; i++) {
            int tag = in.readUnsignedByte();
            switch (tag) {
                case 1: all.add(at[i] = in.readUTF()); break;
                case 8: text.add(in.readUnsignedShort()); break;
                case 5: case 6: in.readLong(); i++; break;   // a long or a double is two entries
                case 7: case 16: case 19: case 20: in.readUnsignedShort(); break;
                case 15: in.readUnsignedByte(); in.readUnsignedShort(); break;
                case 3: case 4: case 9: case 10: case 11: case 12: case 17: case 18: in.readInt(); break;
                default: throw new IOException("class file constant " + tag);
            }
        }
        for (int i : text) texts.add(at[i]);
    }
}
