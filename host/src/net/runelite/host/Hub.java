package net.runelite.host;

import android.util.Log;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.GeneralSecurityException;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.runelite.client.RuneLiteProperties;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginManager;
import okhttp3.OkHttpClient;

/**
 * RuneLite's Plugin Hub on the phone: the list RuneLite signs, and the plugins the player installed from it. An install downloads the jar
 * the list names by its checksum, asks the player about the websites the plugin reads, converts it in a process of its own (Convert),
 * puts the result through NetScan and starts it. What is installed is in the app's own files, which an update of the app keeps:
 * per plugin <name>-<checksum>.jar, converted, and <name>.properties. Nothing is asked of the network but by openList and install, which
 * the Hub's page calls (HubPage), and what is asked says nothing of who asks.
 */
final class Hub {
    private Hub() {}

    private static final String TAG = Host.TAG;
    private static final String CONVERTER = "converter.jar";

    // --- where it comes from ---

    /** RuneLite's server, or the developer tools' own little Hub (DevScreen.hub). */
    interface Source {
        byte[] list() throws IOException;
        byte[] jar(HubList.Entry e) throws IOException;
        Certificate signer() throws IOException, GeneralSecurityException;
    }

    static final Source RUNELITE = new Source() {
        private byte[] get(String... path) throws IOException {
            okhttp3.HttpUrl.Builder url = okhttp3.HttpUrl.get("https://repo.runelite.net/plugins").newBuilder();
            for (String p : path) url.addPathSegment(p);
            try (okhttp3.Response r = own.newCall(new okhttp3.Request.Builder().url(url.build()).build()).execute()) {
                if (r.code() != 200) throw new IOException("answered " + r.code());
                return r.body().bytes();
            }
        }
        @Override public byte[] list() throws IOException { return get("manifest", RuneLiteProperties.getPluginHubVersion() + "_full.js"); }
        @Override public byte[] jar(HubList.Entry e) throws IOException { return get("jar", e.name() + "_" + e.jar.getJarHash() + ".jar"); }
        @Override public Certificate signer() throws IOException, GeneralSecurityException {
            try (InputStream in = net.runelite.client.externalplugins.ExternalPluginClient.class.getResourceAsStream("externalplugins.crt")) {
                return CertificateFactory.getInstance("X.509").generateCertificate(in);
            }
        }
    };
    private static volatile Source source = RUNELITE;

    // --- the clients ---

    private static OkHttpClient base, own;   // own: the Hub's, which alone may ask its server

    /** The client every plugin is given: to each installed plugin one of its own, which reads the websites accepted for it. */
    static OkHttpClient client(OkHttpClient.Builder b) {
        base = b.build();
        own = reading(Collections.singleton("repo.runelite.net"));
        return new okhttp3.CallersClient(b, () -> {
            Installed p = running.isEmpty() ? null : who(new Throwable().getStackTrace());
            return p == null ? null : p.client;
        });
    }

    private static OkHttpClient reading(Set<String> sites) {
        OkHttpClient.Builder b = base.newBuilder();
        b.interceptors().removeIf(i -> i instanceof NetGuard);
        return b.addInterceptor(new NetGuard(sites)).build();
    }

    /** The installed plugin whose code that is: the innermost that has a class of the stack. null: none. */
    private static Installed who(StackTraceElement[] stack) {
        for (StackTraceElement f : stack) for (Installed p : running.values()) if (p.loader.has(f.getClassName())) return p;
        return null;
    }

    // --- what is installed ---

    static final class Installed {
        final String name;
        final Properties kept;
        private final Set<String> reached = ConcurrentHashMap.newKeySet();
        private final OkHttpClient client = reading(reached);
        private Host.JarLoader loader;
        private List<Plugin> plugins = Collections.emptyList();
        volatile String why;   // it does not run although it is on: why, in a player's words
        private volatile List<String> lacks;

        Installed(String name, Properties kept) { this.name = name; this.kept = kept; }
        String title() { return kept.getProperty("title", name); }
        String version() { return kept.getProperty("version", ""); }
        String hash() { return kept.getProperty("hash", ""); }
        /** Why the app itself turned it off; null: it did not. */
        String off() { return kept.getProperty("off"); }
        List<String> sites() {
            String s = kept.getProperty("sites", "");
            return s.isEmpty() ? Collections.emptyList() : Arrays.asList(s.split(" "));
        }
        boolean on() {
            for (Plugin p : plugins) if (manager.isPluginActive(p)) return true;
            return false;
        }
        /** What it asks for that this app does not have, in the page's words (LinkScan); read once, when it is first asked for. */
        List<String> lacks() {
            if (lacks == null) try {
                List<String> missing = LinkScan.missing(jar(), Hub.class.getClassLoader(), Arrays.asList(new String(resource("api-missing.txt"), StandardCharsets.UTF_8).split("\n")));
                if (!missing.isEmpty()) Log.w(TAG, "hub: " + name + " asks for what the app lacks: " + missing);
                Set<String> said = new java.util.LinkedHashSet<>();
                for (String m : missing) said.add(LinkScan.said(m));
                lacks = new ArrayList<>(said);
            } catch (IOException | RuntimeException e) {
                Log.e(TAG, "hub: " + name + " was not read", e);
                return null;
            }
            return lacks;
        }
        private File jar() { return new File(dir, name + "-" + hash() + ".jar"); }
    }

    private static final Map<String, Installed> installed = new ConcurrentSkipListMap<>(), running = new ConcurrentHashMap<>();
    /** Of every plugin that ran and is still in memory: of the running ones, and of a removed one that something holds. */
    private static final Set<Host.JarLoader> loaders = Collections.synchronizedSet(Collections.newSetFromMap(new java.util.WeakHashMap<>()));
    private static File dir;
    private static PluginManager manager;
    private static String converter = "";   // its checksum: what it made before it changed is made again at the next update

    static Installed installed(String name) { return installed.get(name); }
    static Collection<Installed> installed() { return installed.values(); }
    /** DevScreen: how many of the running plugins are in memory, and how many that were removed or updated. */
    static int[] inMemory() {
        Set<Host.JarLoader> all = new java.util.HashSet<>(Arrays.asList(loaders.toArray(new Host.JarLoader[0])));
        int had = all.size();
        for (Installed p : running.values()) all.remove(p.loader);
        return new int[] {had - all.size(), all.size()};
    }

    /** Host, as it starts and after the app's own plugins: those installed, one after the other. files: the app's own directory. */
    static void start(File files, PluginManager plugins) {
        manager = plugins;
        dir = new File(files, "hub");
        dir.mkdirs();
        readTried();
        keepThreads();
        try {
            byte[] c = resource(CONVERTER);
            converter = NetScan.sha256(c);
            for (String n : lines(new File(dir, "characters"))) NetGuard.own.add(n);
        } catch (IOException e) {
            Log.e(TAG, "hub", e);
        }
        File[] kept = dir.listFiles((d, n) -> n.endsWith(".properties"));
        if (kept != null) for (File f : kept) {
            String name = f.getName().substring(0, f.getName().length() - ".properties".length());
            try {
                installed.put(name, new Installed(name, load(f)));
            } catch (IOException e) {
                Log.e(TAG, "hub: " + name, e);
            }
        }
        try {
            for (String name : lines(starting())) {
                Installed p = installed.get(name);
                if (p != null) turnOff(p, "the app closed while it was starting");
            }
            Files.deleteIfExists(starting().toPath());
        } catch (IOException e) {
            Log.e(TAG, "hub: what was starting", e);
        }
        for (Installed p : installed.values()) if (p.off() == null) run(p);
    }

    /** Names the plugin that is being started: what is still named as the app starts is what it ended with. */
    private static File starting() { return new File(dir, "starting"); }

    private static void turnOff(Installed p, String why) throws IOException {
        Log.w(TAG, "hub: " + p.name + " is turned off: " + why);
        p.kept.setProperty("off", why);
        save(p);
    }

    /** Loads and starts it. Whatever it throws is its own; what ends the app leaves its name in `starting`. */
    private static void run(Installed p) {
        p.why = null;
        p.reached.addAll(HubSites.reached(p.sites()));
        try {
            Files.write(starting().toPath(), p.name.getBytes(StandardCharsets.UTF_8));
            String refused = NetScan.refusal(p.jar());
            if (refused != null) {
                Log.w(TAG, "netscan: refused " + p.name + ": " + refused);
                p.why = CONNECTS;
                return;
            }
            p.loader = new Host.JarLoader(p.jar(), dir.getPath());
            loaders.add(p.loader);
            running.put(p.name, p);
            p.plugins = Host.pluginsOf(p.loader, p.jar(), manager);
            if (p.plugins.isEmpty()) p.why = "a plugin of the same kind is there already";
            for (Plugin one : p.plugins) Host.runAsEdtAtStartup(() -> { manager.startPlugin(one); return null; });
        } catch (Throwable t) {
            Log.e(TAG, "hub: " + p.name + " did not start", t);
            p.why = lacking(t) ? "it asks for something that this app does not have" : "it failed as it started";
        } finally {
            starting().delete();
        }
    }

    /** Whether that came of code or a class that the app lacks, or of a method the host has and does not do. */
    private static boolean lacking(Throwable t) {
        for (; t != null; t = t.getCause()) if (t instanceof LinkageError || t instanceof ClassNotFoundException || t instanceof UnsupportedOperationException) return true;
        return false;
    }

    private static void stop(Installed p) {
        for (Plugin one : p.plugins) {
            try {
                manager.stopPlugin(one);
            } catch (Throwable t) {
                Log.e(TAG, "hub: " + p.name + " did not stop", t);
            }
            manager.remove(one);
        }
        p.plugins = Collections.emptyList();
        if (p.loader != null) try {
            forget(p.loader, net.runelite.client.RuneLite.getInjector());
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.e(TAG, "hub: " + p.name + " stays in memory", e);
        }
        p.reached.clear();
        running.remove(p.name);
    }

    /** Nothing of the host's holds that jar any more; its plugins are stopped. */
    static void forget(ClassLoader jar, com.google.inject.Injector host) throws ReflectiveOperationException {
        host.getInstance(net.runelite.client.eventbus.EventBus.class).unregisterAll(jar);
        com.google.inject.internal.Forget.jar(jar, host);
        com.google.inject.internal.Forget.jar(jar, net.runelite.http.api.RuneLiteAPI.GSON);
    }

    /**
     * An exception nobody caught ends the thread it is in on desktop, and the whole app on Android. A thread of an installed plugin
     * ends as on desktop; on the app's main thread, which cannot, the plugin is off when the app is back.
     */
    private static void keepThreads() {
        Thread.UncaughtExceptionHandler others = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, t) -> {
            Installed p = null;
            for (Throwable c = t; c != null && p == null; c = c.getCause()) p = who(c.getStackTrace());
            if (p != null && thread != android.os.Looper.getMainLooper().getThread()) {
                Log.e(TAG, "hub: a thread of " + p.name + " ended", t);
                return;
            }
            try {
                if (p != null) turnOff(p, "the app closed because of it");
            } catch (IOException e) {
                Log.e(TAG, "hub", e);
            }
            if (others != null) others.uncaughtException(thread, t);
        });
    }

    // --- the characters ---

    /** Game thread, each game tick: no request to an accepted website may say the name of one of them (NetGuard). */
    static void onGameTick(String own, Iterable<String> others) {
        for (String n : others) met(n);
        if (own == null || own.isEmpty() || !NetGuard.own.add(own)) return;
        WORK.execute(() -> {   // known at the next start too, when a plugin asks before anyone has logged in
            try {
                Files.write(new File(dir, "characters").toPath(), String.join("\n", NetGuard.own).getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                Log.e(TAG, "hub: characters", e);
            }
        });
    }

    /** Another character, or who wrote in the chat. */
    static void met(String name) { if (name != null && !name.isEmpty()) NetGuard.others.add(net.runelite.client.util.Text.removeTags(name)); }

    // --- what the page shows and does ---

    enum State { IDLE, BUSY, ASKS }

    static final String CONNECTS = "it connects to the internet in a way this app does not allow";

    private static final ExecutorService WORK = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "osrsrl-hub"); t.setDaemon(true); return t; });
    private static final Map<String, String> tried = new TreeMap<>();
    static volatile HubList list;
    static volatile String listWhy;             // no list, or not the newest: why
    private static volatile boolean asked;      // for the list, since the app's start
    private static volatile int works;          // jobs not done yet
    private static volatile String doing = "";  // "<name> <what>"
    static volatile Ask ask;
    private static final Map<String, String> said = new ConcurrentHashMap<>();   // what came of the last install of each

    /** An install that waits for the player's word on its websites. */
    static final class Ask {
        final HubList.Entry entry;
        final Collection<String> sites;
        private final byte[] jar;
        Ask(HubList.Entry e, Collection<String> sites, byte[] jar) { entry = e; this.sites = sites; this.jar = jar; }
    }

    static State state() { return ask != null ? State.ASKS : works > 0 ? State.BUSY : State.IDLE; }
    /** What is being done with that plugin, null when nothing. */
    static String doing(String name) { return doing.startsWith(name + " ") ? doing.substring(name.length() + 1) : null; }
    static String said(String name) { return said.get(name); }
    private static void notDone(String name, String why) { said.put(name, (installed.containsKey(name) ? "Not updated: " : "Not installed: ") + why); }
    /** "works", "starts" or null: what host/plugins/hub/tried.txt says. */
    static String tried(String name) { return tried.get(name); }

    static boolean newer(Installed p) {
        HubList l = list;
        HubList.Entry e = l == null ? null : l.byName.get(p.name);
        return e != null && (!e.jar.getJarHash().equals(p.hash()) || !converter.equals(p.kept.getProperty("converter")));
    }

    private interface Job { void run() throws Exception; }

    private static void work(Job j) {
        synchronized (WORK) { works++; }
        WORK.execute(() -> {
            try {
                j.run();
            } catch (Throwable t) {
                Log.e(TAG, "hub", t);
            } finally {
                synchronized (WORK) { works--; }
                doing = "";
                Sidebar.refresh();
            }
        });
    }

    private static void doing(String name, String what) { doing = name + " " + what; Sidebar.refresh(); }

    /** The list is asked for when the Hub's page is first opened, and when the player looks for updates. */
    static void openList(boolean again) {
        if (asked && !again) return;
        asked = true;
        work(() -> {
            Source from = source;
            byte[] got;
            try {
                got = from.list();
            } catch (IOException e) {
                Log.w(TAG, "hub: no list: " + e);
                listWhy = "The list could not be read: is the phone online?";
                return;
            }
            try {
                list = HubList.read(got, from.signer());
                listWhy = null;
            } catch (GeneralSecurityException | IOException | RuntimeException e) {
                Log.w(TAG, "hub: the list is refused: " + e);
                listWhy = "The list is not signed by RuneLite, so it is not used.";
            }
        });
    }

    /** Or updates it. */
    static void install(HubList.Entry e) {
        said.remove(e.name());
        work(() -> {
            doing(e.name(), "Downloading...");
            byte[] jar;
            try {
                jar = source.jar(e);
            } catch (IOException ex) {
                Log.w(TAG, "hub: " + e.name() + ": " + ex);
                notDone(e.name(), "the download failed. Is the phone online?");
                return;
            }
            if (!HubList.is(jar, e)) {
                notDone(e.name(), "the download is not the file RuneLite listed.");
                return;
            }
            Set<String> sites = HubSites.of(jar);
            Installed before = installed.get(e.name());
            if (sites.isEmpty() || before != null && before.sites().containsAll(sites)) finish(e, jar, sites);
            else ask = new Ask(e, sites, jar);
        });
    }

    static void answer(boolean accepted) {
        Ask a = ask;
        ask = null;
        if (a != null && accepted) work(() -> finish(a.entry, a.jar, a.sites));
    }

    private static void finish(HubList.Entry e, byte[] jar, Collection<String> sites) throws Exception {
        String name = e.name();
        doing(name, "Making it ready for this phone...");
        File in = new File(dir, "in.jar"), out = new File(dir, "out.jar");
        try {
            Files.write(in.toPath(), jar);
            if (!convert(in, out)) {
                notDone(name, "it could not be made ready for this phone.");
                return;
            }
            String refused = NetScan.refusal(out);
            if (refused != null) {
                Log.w(TAG, "netscan: refused " + name + ": " + refused);
                notDone(name, CONNECTS + ".");
                return;
            }
            Properties kept = new Properties();
            kept.setProperty("title", e.title());
            kept.setProperty("version", String.valueOf(e.about.getVersion()));
            kept.setProperty("hash", e.jar.getJarHash());
            kept.setProperty("sites", String.join(" ", sites));
            kept.setProperty("converter", converter);
            Installed before = installed.get(name), now = new Installed(name, kept);
            out.setReadOnly();   // Android 14 loads no dex that can be written
            onEdt(() -> {
                if (before != null) stop(before);
                // one made by another converter has the same name: gone before its place is taken
                if (before != null) before.jar().delete();
                Files.move(out.toPath(), now.jar().toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                save(now);
                installed.put(name, now);
                run(now);
                return null;
            });
            now.lacks();   // here, and not by the page on the event thread
        } finally {
            in.delete();
            out.delete();
        }
    }

    static void remove(Installed p) {
        said.remove(p.name);
        work(() -> onEdt(() -> {
            stop(p);
            installed.remove(p.name);
            new File(dir, p.name + ".properties").delete();
            p.jar().delete();
            return null;
        }));
    }

    /** One the app turned off. */
    static void turnOn(Installed p) {
        work(() -> onEdt(() -> {
            p.kept.remove("off");
            save(p);
            run(p);
            return null;
        }));
    }

    /** Plugins start and stop on the event thread, as on desktop. */
    private static void onEdt(java.util.concurrent.Callable<Void> c) throws Exception {
        java.util.concurrent.FutureTask<Void> t = new java.util.concurrent.FutureTask<>(c);
        javax.swing.SwingUtilities.invokeLater(t);
        t.get();
    }

    /** Convert, as a process of its own, started as the app's user: its memory and its end are not the game's. */
    private static boolean convert(File in, File out) throws IOException, InterruptedException {
        File code = new File(dir, "converter-" + converter + ".jar");
        if (!code.exists()) {
            File[] old = dir.listFiles((d, n) -> n.startsWith("converter-"));
            if (old != null) for (File f : old) f.delete();
            File part = new File(dir, "converter.part");
            Files.write(part.toPath(), resource(CONVERTER));
            part.setReadOnly();
            if (!part.renameTo(code)) throw new IOException("no converter");
        }
        long t0 = android.os.SystemClock.elapsedRealtime();
        ProcessBuilder b = new ProcessBuilder("/system/bin/app_process", "/", "net.runelite.host.convert.Convert", in.getPath(), out.getPath()).redirectErrorStream(true);
        b.environment().put("CLASSPATH", code.getPath());
        Process p = b.start();
        p.getOutputStream().close();
        String said = new String(NetScan.readAll(p.getInputStream()), StandardCharsets.UTF_8);
        int exit = p.waitFor();
        Log.i(TAG, "hub: converted " + in.length() + " bytes in " + (android.os.SystemClock.elapsedRealtime() - t0) + " ms, exit " + exit);
        if (exit != 0) Log.e(TAG, "hub: the converter: " + said);
        return exit == 0;
    }

    /** DevScreen: another source, and nothing of the one before. null: RuneLite's. */
    static void source(Source s) {
        source = s == null ? RUNELITE : s;
        list = null; listWhy = null; asked = false; ask = null;
        said.clear();
        Sidebar.refresh();
    }

    // --- files ---

    private static void readTried() {
        try {
            for (String row : new String(resource("tried.txt"), StandardCharsets.UTF_8).split("\n")) {
                String[] f = row.trim().split("\\s+");
                if (f.length == 2 && !f[0].startsWith("#")) tried.put(f[0], f[1]);
            }
        } catch (IOException e) {
            Log.e(TAG, "hub: tried.txt", e);
        }
    }

    private static byte[] resource(String name) throws IOException {
        try (InputStream in = Hub.class.getClassLoader().getResourceAsStream(name)) {
            if (in == null) throw new IOException("no " + name);
            return NetScan.readAll(in);
        }
    }

    private static List<String> lines(File f) throws IOException { return f.exists() ? new ArrayList<>(Files.readAllLines(f.toPath())) : Collections.emptyList(); }

    private static Properties load(File f) throws IOException {
        Properties p = new Properties();
        try (InputStream in = new FileInputStream(f)) { p.load(in); }
        return p;
    }

    /** Whole or not at all: the app may end at any time. */
    private static void save(Installed p) throws IOException {
        File part = new File(dir, p.name + ".part"), to = new File(dir, p.name + ".properties");
        try (FileOutputStream out = new FileOutputStream(part)) {
            p.kept.store(out, null);
            out.getFD().sync();
        }
        if (!part.renameTo(to)) throw new IOException("could not keep " + to);
    }
}
