package net.runelite.host;

import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/** The test net-check.sh runs: every name is looked up by the test itself and stands for loopback, so nothing leaves the machine. */
public final class NetCheck {
    private static int failed;
    private static final List<String> lookups = new CopyOnWriteArrayList<>();
    private static final List<String> served = new CopyOnWriteArrayList<>();

    public static void main(String[] args) throws Exception {
        File dir = new File(args[0]);
        guard(dir);
        scan(dir);
        sites(dir);
        System.out.println(failed == 0 ? "network gates ok" : "network gates FAILED: " + failed);
        if (failed != 0) System.exit(1);
        int refused = 0;
        for (String a : Arrays.copyOfRange(args, 1, args.length)) {
            String r = NetScan.refusal(new File(a), "");
            if (r != null) refused++;
            System.out.println((r == null ? "load   " : "REFUSE ") + a + (r == null ? "" : "  " + r));
        }
        System.exit(refused == 0 ? 0 : 2);
    }

    private static void check(String what, boolean holds) {
        if (holds) return;
        failed++;
        System.out.println("  FAIL " + what);
    }

    // --- NetGuard ---

    private static void guard(File dir) throws Exception {
        char[] pass = "loopback".toCharArray();
        KeyStore keys = KeyStore.getInstance(new File(dir, "keys"), pass);
        KeyManagerFactory km = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        km.init(keys, pass);
        KeyStore trusted = KeyStore.getInstance("PKCS12");
        trusted.load(null, null);
        trusted.setCertificateEntry("t", keys.getCertificate("t"));
        TrustManagerFactory tm = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tm.init(trusted);
        SSLContext tls = SSLContext.getInstance("TLS");
        tls.init(km.getKeyManagers(), tm.getTrustManagers(), null);

        HttpsServer server = HttpsServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setHttpsConfigurator(new HttpsConfigurator(tls));
        int port = server.getAddress().getPort();
        String passed = "https://api.runelite.net:" + port, other = "https://elsewhere.test:" + port;
        server.createContext("/", x -> {
            String path = x.getRequestURI().toString();
            served.add(x.getRequestMethod() + " " + path);
            String to = path.equals("/away") ? other + "/wiki/Zezima" : path.equals("/plain") ? "http://api.runelite.net:" + port + "/ok"
                    : path.equals("/name") ? "/kc?name=Zezima" : path.equals("/here") ? "/ok" : null;
            if (to != null) x.getResponseHeaders().add("Location", to);
            x.sendResponseHeaders(to == null ? 200 : 302, -1);
            x.close();
        });
        server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool(t -> { Thread d = new Thread(t); d.setDaemon(true); return d; }));
        server.start();

        // as Host binds it, with the test's names and certificate
        OkHttpClient host = new OkHttpClient.Builder().addInterceptor(new NetGuard())
                .dns(name -> {
                    lookups.add(name);
                    return Collections.singletonList(InetAddress.getLoopbackAddress());
                })
                .sslSocketFactory(tls.getSocketFactory(), (X509TrustManager) tm.getTrustManagers()[0]).build();
        OkHttpClient.Builder bare = host.newBuilder();
        bare.interceptors().clear();
        OkHttpClient stripped = bare.build();
        Request ok = new Request.Builder().url(passed + "/ok").build();

        for (OkHttpClient c : new OkHttpClient[] {host, stripped}) {
            String who = c == host ? "the host's client: " : "a client a plugin took the interceptor out of: ";
            passes(who + "a read", c, ok, "GET /ok");
            passes(who + "a redirect within the host", c, get(passed + "/here"), "GET /here", "GET /ok");
            refused(who + "a redirect to another host", c, get(passed + "/away"), "host", "GET /away");
            refused(who + "a redirect to http", c, get(passed + "/plain"), "host", "GET /plain");
            refused(who + "a redirect to a query", c, get(passed + "/name"), "query", "GET /name");
            refused(who + "another host", c, get(other + "/wiki/Zezima"), "host");
            refused(who + "a query", c, get(passed + "/kc?name=Zezima"), "query");
            refused(who + "an upload", c, ok.newBuilder().post(okhttp3.RequestBody.create(null, "Zezima")).build(), "upload POST");
            refused(who + "another host behind a passed one's address", c, ok.newBuilder().header("Host", "elsewhere.test").build(), "host");
            CountDownLatch done = new CountDownLatch(1);
            clear();
            c.newWebSocket(ok, new okhttp3.WebSocketListener() {
                @Override public void onOpen(okhttp3.WebSocket s, Response r) { done.countDown(); }
                @Override public void onFailure(okhttp3.WebSocket s, Throwable t, Response r) { done.countDown(); }
            });
            done.await();
            check(who + "a web socket is not asked for: " + served + lookups, served.isEmpty() && lookups.isEmpty());
            logged(who + "a web socket", "upload web socket");
        }
        // what a plugin's own interceptor makes of a request that passed
        refused("an interceptor that changes the host", host.newBuilder().addInterceptor(x -> x.proceed(get(other + "/"))).build(), ok, "host");
        refused("a network interceptor that adds a query", host.newBuilder().addNetworkInterceptor(
                x -> x.proceed(x.request().newBuilder().url(passed + "/ok?name=Zezima").build())).build(), ok, "query");

        // a plugin of the Hub whose player accepted elsewhere.test, and one of Jagex's by mistake
        java.util.Set<String> accepted = java.util.concurrent.ConcurrentHashMap.newKeySet();
        Collections.addAll(accepted, "elsewhere.test", "secure.runescape.com");
        OkHttpClient.Builder its = host.newBuilder();
        its.interceptors().clear();
        OkHttpClient reader = its.addInterceptor(new NetGuard(accepted)).build();
        Request site = get(other + "/wiki/Goblin");
        NetGuard.own.add("Iron Zezima");
        NetGuard.others.add("Some_Body");
        passes("an accepted website", reader, site, "GET /wiki/Goblin");
        passes("an accepted website, by a client made of the plugin's", reader.newBuilder().build(), site, "GET /wiki/Goblin");
        passes("a redirect to an accepted website without a name", reader, get(passed + "/here"), "GET /here", "GET /ok");
        refused("another plugin's request to that website", host, site, "host");
        refused("Jagex's, although it is in the list", reader, get("https://secure.runescape.com:" + port + "/"), "host");
        refused("a website that was not accepted", reader, get("https://third.test:" + port + "/"), "host");
        refused("a query to an accepted website", reader, get(other + "/w?search=x"), "query");
        refused("an upload to an accepted website", reader, site.newBuilder().post(okhttp3.RequestBody.create(null, "x")).build(), "upload POST");
        for (String n : new String[] {"iron_zezima", "Iron%20Zezima", "IronZezima", "iron-zezima.json", "xironzezimax"})
            refused("the character's name in the address as " + n, reader, get(other + "/players/" + n), "player's name");
        refused("another player's name in the address", reader, get(other + "/players/some%20body"), "player's name");
        refused("the character's name in a header", reader, site.newBuilder().header("X-Who", "iron zezima").build(), "player's name");
        accepted.remove("elsewhere.test");
        refused("a website of a plugin that was removed", reader, site, "host");
        for (String h : new String[] {"runescape.com", "services.runescape.com", "www.jagex.com", "SECURE.RUNESCAPE.COM", "account.jagex.com."}) check(h + " is Jagex's", NetGuard.jagex(h));
        for (String h : new String[] {"oldschool.runescape.wiki", "myrunescape.com", "runescape.com.example.org"}) check(h + " is not Jagex's", !NetGuard.jagex(h));

        for (String u : new String[] {"https://elsewhere.test/a.png", "ftp://elsewhere.test/a", "file://elsewhere.test/a", "jar:file://elsewhere.test/a.jar!/b",
                "jar:https://elsewhere.test/a.jar!/b"}) check("java.net.URL " + u + " is refused", thrown(u) != null);
        for (String u : new String[] {"file:/data/a.png", "file:///data/a.png", "jar:file:/data/a.jar!/b.png"}) check("java.net.URL " + u + " is read", thrown(u) == null);
        server.stop(0);
        for (OkHttpClient c : new OkHttpClient[] {host, stripped, reader}) c.dispatcher().executorService().shutdown();
    }

    private static String thrown(String url) throws IOException {
        java.net.URL u = new java.net.URL(url);
        try {
            NetGuard.check(u);
            return null;
        } catch (IOException e) {
            return e.getMessage();
        }
    }

    private static Request get(String url) { return new Request.Builder().url(url).build(); }

    private static void clear() {
        lookups.clear();
        served.clear();
        android.util.Log.LINES.clear();
    }

    private static void passes(String what, OkHttpClient c, Request r, String... serves) {
        clear();
        try (Response a = c.newCall(r).execute()) {
            check(what + " answers 200: " + a.code(), a.code() == 200);
        } catch (IOException e) {
            check(what + " passes: " + e, false);
        }
        check(what + ": served " + served, served.equals(Arrays.asList(serves)));
        check(what + ": logged " + android.util.Log.LINES, android.util.Log.LINES.isEmpty());
    }

    private static void refused(String what, OkHttpClient c, Request r, String why, String... serves) {
        c.connectionPool().evictAll();   // so that a host asked is a host looked up
        clear();
        try (Response a = c.newCall(r).execute()) {
            check(what + " is refused: " + a.code(), false);
        } catch (IOException e) {
            check(what + " is refused by the gate: " + e, e.getMessage() != null && e.getMessage().startsWith("blocked by the plugin host: " + why));
        }
        check(what + ": served " + served, served.equals(Arrays.asList(serves)));
        check(what + ": looked up " + lookups, !lookups.contains("elsewhere.test"));
        logged(what, why);
    }

    private static void logged(String what, String why) {
        List<String> l = android.util.Log.LINES;
        check(what + " is logged once, with its reason and no name: " + l,
                l.size() == 1 && l.get(0).startsWith("osrsrl-net: blocked (" + why + "): ") && !l.get(0).toLowerCase().contains("zezima"));
    }

    // --- NetScan ---

    private static void scan(File dir) throws Exception {
        loads(dir, "clean", "okhttp3.OkHttpClient c; java.net.URI u; Object f() throws Exception {"
                + " c.newBuilder().callTimeout(1, java.util.concurrent.TimeUnit.SECONDS).build().newCall(new okhttp3.Request.Builder().url(\"https://a.test\").build());"
                + " return getClass().getResource(\"a\").toString() + \"openStream\"; }");
        refuses(dir, "client", "Object f() { return new okhttp3.OkHttpClient(); }", "new okhttp3.OkHttpClient");
        refuses(dir, "builder", "Object f() { return new okhttp3.OkHttpClient.Builder().build(); }", "new okhttp3.OkHttpClient$Builder");
        refuses(dir, "subclass", "static class C extends okhttp3.OkHttpClient {}", "new okhttp3.OkHttpClient");
        refuses(dir, "reference", "java.util.function.Supplier<?> f() { return okhttp3.OkHttpClient::new; }", "new okhttp3.OkHttpClient");
        refuses(dir, "dns", "Object f(okhttp3.OkHttpClient c) { return c.newBuilder().dns(n -> okhttp3.Dns.SYSTEM.lookup(\"a.test\")); }", "okhttp3.Dns");
        refuses(dir, "internals", "Object f() { return okhttp3.internal.platform.Platform.get(); }", "okhttp3.internal.");
        refuses(dir, "proxy", "Object f(okhttp3.OkHttpClient c) { return c.newBuilder().proxy(null); }", "java.net.Proxy");
        refuses(dir, "sockets", "Object f(okhttp3.OkHttpClient c) { return c.newBuilder().socketFactory(null); }", "javax.net.");
        refuses(dir, "socket", "Object f() { return new java.net.Socket(); }", "java.net.Socket");
        refuses(dir, "http", "Object f() { return java.net.http.HttpClient.newHttpClient(); }", "java.net.http.");
        refuses(dir, "open", "Object f(java.net.URL u) throws Exception { return u.openStream(); }", "java.net.URL.openStream");
        refuses(dir, "content", "Object f(java.net.URL u) throws Exception { return u.getContent(); }", "java.net.URL.getContent");
        refuses(dir, "guava", "Object f(java.net.URL u) throws Exception { return com.google.common.io.Resources.toByteArray(u); }", "com.google.common.io.Resources");
        refuses(dir, "program", "Object f() throws Exception { return Runtime.getRuntime().exec(\"id\"); }", "java.lang.Runtime.exec");
        refuses(dir, "library", "void f() { System.load(\"/a.so\"); }", "java.lang.System.load");
        refuses(dir, "reflection", "Object f() throws Exception { return Class.forName(\"java.net.Socket\").newInstance(); }", "java.net.Socket");
        refuses(dir, "host", "Object f() throws Exception { return Class.forName(\"net.runelite.host.Hub\"); }", "net.runelite.host.Hub");
        loads(dir, "words", "String f() { return \"no java.net.Socket here\"; }");
        refuses(dir, "loader", "Object f() { return new java.net.URLClassLoader(new java.net.URL[0]); }", "java.net.URLClassLoader");

        File socket = new File(dir, "socket.jar");
        check("the allow-list names a jar", NetScan.refusal(socket, "x, socket ,y") == null);
        check("a part of a name is not the name", NetScan.refusal(socket, "sock") != null);
        // the reference only in a second dex
        File second = new File(dir, "second.jar");
        try (java.util.zip.ZipFile clean = new java.util.zip.ZipFile(new File(dir, "clean.jar")); java.util.zip.ZipFile bad = new java.util.zip.ZipFile(new File(dir, "client.jar"));
                java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(new java.io.FileOutputStream(second))) {
            z.putNextEntry(new java.util.zip.ZipEntry("classes.dex"));
            clean.getInputStream(clean.getEntry("classes.dex")).transferTo(z);
            z.putNextEntry(new java.util.zip.ZipEntry("classes2.dex"));
            bad.getInputStream(bad.getEntry("classes.dex")).transferTo(z);
        }
        check("a second dex is read", NetScan.refusal(second, "") != null);
        // vetted: the file that was looked at, whatever its name, and no other file of that name
        java.util.Set<String> vetted = NetScan.vetted(NetScan.sha256(Files.readAllBytes(socket.toPath())) + "  some-plugin  why\n");
        check("the vetted file loads", NetScan.refusal(socket, "", vetted) == null);
        for (String name : new String[] {"some-plugin", "hub-loot-lookup", "devtools"}) {
            File f = new File(dir, name + ".jar");
            Files.copy(new File(dir, "client.jar").toPath(), f.toPath());
            check("another file named " + name + " is refused", NetScan.refusal(f, "", vetted) != null && NetScan.refusal(f, "") != null);
        }
        Files.write(new File(dir, "broken.jar").toPath(), "no zip".getBytes(StandardCharsets.US_ASCII));
        check("what is no jar is refused", NetScan.refusal(new File(dir, "broken.jar"), "") != null);
    }

    // --- HubSites ---

    private static void sites(File dir) throws Exception {
        String ask = "okhttp3.Request f(String p) { return new okhttp3.Request.Builder().url(";
        names(dir, "site", ask + "\"https://raw.githubusercontent.com/a/b/\" + p).build(); }", "raw.githubusercontent.com");
        names(dir, "sites", ask + "\"https://oldschool.runescape.wiki/w/\" + p + \" https://A.example.org:8080/ http://plain.example.org/\").build(); }", "a.example.org", "oldschool.runescape.wiki");
        names(dir, "jagexs", ask + "\"https://secure.runescape.com/m=hiscore\" + p).build(); }");
        names(dir, "runelites", ask + "\"https://static.runelite.net/\" + p).build(); }");
        names(dir, "madeup", ask + "\"https://\" + p + \".example.org/\").build(); }");
        names(dir, "parts", "Object f() { return new okhttp3.HttpUrl.Builder().scheme(\"https\").host(\"api.example.org\").build(); }", "api.example.org");
        names(dir, "link", "String f() { return \"https://discord.gg/abc\"; }");   // for the browser: nothing in that class asks
        check("GitHub sends a download on", HubSites.reached(Collections.singleton("github.com")).contains("codeload.github.com"));
    }

    private static void names(File dir, String name, String body, String... sites) throws Exception {
        jar(dir, name, body);
        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(b)) {
            z.putNextEntry(new java.util.zip.ZipEntry("P.class"));
            z.write(Files.readAllBytes(new File(dir, "jar-" + name + "/P.class").toPath()));
        }
        java.util.Collection<String> got = HubSites.of(b.toByteArray());
        check(name + ": the websites found are " + got, new ArrayList<>(got).equals(Arrays.asList(sites)));
    }

    private static void loads(File dir, String name, String body) throws Exception {
        String r = NetScan.refusal(jar(dir, name, body), "");
        check(name + ".jar loads: " + r, r == null);
    }

    private static void refuses(File dir, String name, String body, String names) throws Exception {
        String r = NetScan.refusal(jar(dir, name, body), "");
        check(name + ".jar is refused, naming " + names + ": " + r, r != null && r.contains(names));
    }

    /** A jar of one class with that body, compiled and dexed as tools/dex-plugin.sh does a plugin. */
    private static File jar(File dir, String name, String body) throws Exception {
        File work = new File(dir, "jar-" + name);
        work.mkdir();
        File src = new File(work, "P.java"), out = new File(dir, name + ".jar");
        Files.write(src.toPath(), ("class P { " + body + " }").getBytes(StandardCharsets.UTF_8));
        String cp = System.getProperty("java.class.path");
        if (javax.tools.ToolProvider.getSystemJavaCompiler().run(null, null, null, "--release", "11", "-cp", cp, "-d", work.getPath(), src.getPath()) != 0)
            throw new IllegalStateException(name + " does not compile");
        List<String> d8 = new ArrayList<>(Arrays.asList("--release", "--min-api", "26", "--lib", System.getProperty("java.home"), "--output", out.getPath()));
        for (File f : work.listFiles()) if (f.getName().endsWith(".class")) d8.add(f.getPath());
        com.android.tools.r8.D8.run(com.android.tools.r8.D8Command.parse(d8.toArray(new String[0]), com.android.tools.r8.origin.Origin.root()).build());
        return out;
    }
}
