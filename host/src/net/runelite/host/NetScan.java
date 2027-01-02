package net.runelite.host;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Load-time network gate for plugin jars (docs/app-telemetry.md, "What a plugin may reach"). NetGuard holds what goes by the
 * host's OkHttp; a jar whose dex names another way to the network is not loaded: java.net / javax.net, a client, a DNS or the
 * internals of OkHttp, Android's own classes. Such a jar loads only if it is, byte for byte, one that was looked at
 * (vetted-jars.txt in host.jar: host/plugins/vetted-jars.txt and the devtools of the same build), or for a test if
 * `debug.osrsrl.netallow` lists its file name without .jar (comma-separated). Nothing process-wide changes: the app's own Java
 * SDKs and the game's native sockets are untouched.
 */
public final class NetScan {
    private NetScan() {}

    /** Types, or the start of their names, that no plugin may name. */
    private static final String[] TYPES = {
        "Ljava/net/URLConnection;", "Ljava/net/HttpURLConnection;", "Ljava/net/JarURLConnection;", "Ljava/net/URLClassLoader;",
        "Ljava/net/Socket;", "Ljava/net/ServerSocket;", "Ljava/net/DatagramSocket;", "Ljava/net/MulticastSocket;",
        "Ljava/net/InetAddress;", "Ljava/net/Inet4Address;", "Ljava/net/Inet6Address;", "Ljava/net/InetSocketAddress;",
        "Ljava/net/Proxy;", "Ljava/net/ProxySelector;", "Ljava/net/CookieHandler;", "Ljava/net/Authenticator;",
        "Ljava/net/URLStreamHandler;", "Ljava/net/SocketImpl;", "Ljava/net/http/", "Ljavax/net/",
        "Lokhttp3/Dns;", "Lokhttp3/internal/",
        "Lcom/google/common/io/Resources;",   // Guava's, which opens any java.net.URL
        "Landroid/", "Ldalvik/system/", "Ljava/lang/ProcessBuilder;",
        "Lnet/runelite/host/",   // the gates themselves; JdkCompat, which the converter puts in a plugin, is the one that is fine
    };
    private static final String COMPAT = "Lnet/runelite/host/compat/JdkCompat;";

    /** Methods no plugin may call. The types themselves are fine: the injected client, and a java.net.URL as a value. */
    private static final List<String> METHODS = java.util.Arrays.asList(
        "Lokhttp3/OkHttpClient;.<init>", "Lokhttp3/OkHttpClient$Builder;.<init>",
        "Ljava/net/URL;.openConnection", "Ljava/net/URL;.openStream", "Ljava/net/URL;.getContent",
        "Ljava/lang/Runtime;.exec", "Ljava/lang/Runtime;.load", "Ljava/lang/Runtime;.loadLibrary", "Ljava/lang/System;.load", "Ljava/lang/System;.loadLibrary");

    /** Whether that type descriptor is one no plugin may name. */
    public static boolean names(String descriptor) {
        for (String t : TYPES) if (descriptor.contains(t) && !descriptor.contains(COMPAT)) return true;
        return false;
    }

    /** Whether `<class descriptor>.<name>` is a method no plugin may call. */
    public static boolean calls(String method) { return METHODS.contains(method); }

    /** null if the jar may load, else the reason it may not. */
    static String refusal(java.io.File jar) {
        return refusal(jar, Native.property("debug.osrsrl.netallow"));
    }

    /** Same, with the allow-list given (comma-separated jar names without .jar); used by host/plugins/hub/net-check.sh. */
    static String refusal(java.io.File jar, String allow) {
        try (java.io.InputStream in = NetScan.class.getClassLoader().getResourceAsStream("vetted-jars.txt")) {
            return refusal(jar, allow, in == null ? Collections.<String>emptySet() : vetted(new String(readAll(in), StandardCharsets.UTF_8)));
        } catch (java.io.IOException e) {
            return "unreadable list of vetted jars (" + e.getMessage() + ")";
        }
    }

    static String refusal(java.io.File jar, String allow, Set<String> vetted) {
        String name = jar.getName().replaceFirst("\\.jar$", "");
        for (String a : (allow == null ? "" : allow).split(","))
            if (!a.trim().isEmpty() && a.trim().equals(name)) return null;
        Set<String> hits = new java.util.LinkedHashSet<>();
        try (ZipFile zip = new ZipFile(jar)) {
            java.util.Enumeration<? extends ZipEntry> en = zip.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                if (!e.getName().matches("classes\\d*\\.dex")) continue;
                byte[] dex = readAll(zip.getInputStream(e));
                for (String d : strings(dex)) {
                    for (String t : TYPES) if (d.contains(t) && !d.contains(COMPAT)) hits.add(readable(t));
                    // the same as a name to look up at run time
                    String said = d.startsWith("java") || d.startsWith("okhttp3") || d.startsWith("android") || d.startsWith("dalvik") || d.startsWith("net") ? "L" + d.replace('.', '/') + ";" : "";
                    if (!said.isEmpty() && names(said)) hits.add("\"" + d + "\"");
                }
                for (String m : methods(dex)) if (METHODS.contains(m)) hits.add(m.endsWith("<init>") ? "new " + readable(m.substring(0, m.indexOf('.'))) : readable(m));
            }
            if (hits.isEmpty() || vetted.contains(sha256(java.nio.file.Files.readAllBytes(jar.toPath())))) return null;
        } catch (java.io.IOException | RuntimeException ex) {
            return "unreadable (" + ex + ")";
        }
        return "reaches the network outside NetGuard: " + hits;
    }

    /** The checksums of a list of `<sha256> <name> <why>` rows. */
    static Set<String> vetted(String list) {
        Set<String> sums = new HashSet<>();
        for (String row : list.split("\n")) {
            String sum = row.trim().split("\\s+", 2)[0];
            if (sum.matches("[0-9a-f]{64}")) sums.add(sum);
        }
        return sums;
    }

    static String sha256(byte[] file) {
        try {
            return String.format("%064x", new java.math.BigInteger(1, java.security.MessageDigest.getInstance("SHA-256").digest(file)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** `Lokhttp3/Dns;` as okhttp3.Dns. */
    private static String readable(String descriptor) {
        return descriptor.substring(1).replace(";", "").replace('/', '.');
    }

    /** Each method the dex calls or defines, as `<class descriptor>.<name>` (its method_ids table). */
    private static List<String> methods(byte[] dex) {
        ByteBuffer b = ByteBuffer.wrap(dex).order(ByteOrder.LITTLE_ENDIAN);
        int strings = b.getInt(0x3c), types = b.getInt(0x44), n = b.getInt(0x58), at = b.getInt(0x5c);
        List<String> out = new ArrayList<>();
        for (int i = 0; i < n; i++, at += 8) {
            int cls = b.getInt(types + 4 * (b.getShort(at) & 0xffff));
            out.add(string(dex, b, strings, cls) + "." + string(dex, b, strings, b.getInt(at + 4)));
        }
        return out;
    }

    private static String string(byte[] dex, ByteBuffer b, int strings, int index) {
        int from = b.getInt(strings + 4 * index);
        while (dex[from++] < 0) { }   // its length, a uleb128
        int to = from;
        while (dex[to] != 0) to++;
        return new String(dex, from, to - from, StandardCharsets.UTF_8);
    }

    /** Every string of the dex: names of types and what the code says alike. */
    private static List<String> strings(byte[] dex) {
        ByteBuffer b = ByteBuffer.wrap(dex).order(ByteOrder.LITTLE_ENDIAN);
        int n = b.getInt(0x38), strings = b.getInt(0x3c);
        List<String> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(string(dex, b, strings, i));
        return out;
    }

    /** Does not close it: it may be a zip with more to come. */
    static byte[] readAll(java.io.InputStream in) throws java.io.IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        for (int r; (r = in.read(buf)) > 0; ) out.write(buf, 0, r);
        return out.toByteArray();
    }
}
