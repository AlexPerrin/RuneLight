package net.runelite.host;

import com.google.inject.Guice;
import com.google.inject.Injector;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.util.Collections;
import java.util.Properties;
import net.runelite.client.plugins.Plugin;

/** The test hub-check.sh runs, on the app's own code: args[0] a directory to work in, args[1] the developer tools' little Hub (host/plugins/hub/test/build.sh). */
public final class HubCheck {
    private static int failed;

    private static void check(String what, boolean holds) {
        if (holds) return;
        failed++;
        System.out.println("  FAIL " + what);
    }

    public static void main(String[] args) throws Exception {
        list(new File(args[1]));
        removed(new File(args[1]));
        startThatDidNotEnd(new File(args[0]));   // last: what is thrown after it goes to the Hub's own handler, which says nothing here
        System.out.println(failed == 0 ? "hub ok" : "hub FAILED: " + failed);
        System.exit(failed == 0 ? 0 : 1);
    }

    private static void list(File hub) throws Exception {
        byte[] file = Files.readAllBytes(new File(hub, "list-1.0.js").toPath());
        Certificate ours = certificate(new FileInputStream(new File(hub, "signer.crt")));
        Certificate runelites = certificate(net.runelite.client.externalplugins.ExternalPluginClient.class.getResourceAsStream("externalplugins.crt"));
        HubList l = HubList.read(file, ours);
        check("a signed list is read: " + l.all.size(), l.all.size() == 3);
        HubList.Entry e = l.byName.get("hub-test-greeter");
        byte[] jar = Files.readAllBytes(new File(hub, e.name() + "_" + e.jar.getJarHash() + ".jar").toPath());
        check("the jar it names is the one", HubList.is(jar, e));
        jar[jar.length / 2] ^= 1;
        check("a changed jar is not", !HubList.is(jar, e));
        refused("a list signed by another, by RuneLite's certificate", file, runelites);
        int text = 4 + java.nio.ByteBuffer.wrap(file).getInt();
        for (int at : new int[] {3, 10, text, text + 40, file.length - 1}) {
            byte[] b = file.clone();
            b[at] ^= 1;
            refused("a list changed at byte " + at, b, ours);
        }
        refused("a list with more after it", java.util.Arrays.copyOf(file, file.length + 1), ours);
        refused("an empty answer", new byte[0], ours);
        refused("no list", "<html>".getBytes(StandardCharsets.US_ASCII), ours);
        refused("a list without its signature", java.util.Arrays.copyOfRange(file, text, file.length), ours);
    }

    /** A plugin that was removed is gone from the host's injector and its Gson, what they share stays, and the other plugin goes on. */
    private static void removed(File hub) throws Exception {
        com.google.gson.Gson gson = net.runelite.http.api.RuneLiteAPI.GSON;
        Injector host = Guice.createInjector(b -> b.bind(com.google.gson.Gson.class).toInstance(gson));
        Shared shared = host.getInstance(Shared.class);
        File jar = null;
        for (File f : hub.listFiles()) if (f.getName().startsWith("hub-test-greeter_")) jar = f;
        Injector[] stays = new Injector[1];
        WeakReference<ClassLoader> other = started(jar, host, stays, false);
        for (int round = 1; round <= 3; round++) check("a removed plugin is gone, round " + round, gone(started(jar, host, null, true)));
        check("one that nobody forgot is not: this test sees it", !gone(started(jar, host, null, false)));
        check("the other is there", other.get() != null);
        Class<?> words = Class.forName("hubtest.HubTestGreeter$Words", false, other.get());
        check("and has its objects", stays[0].getInstance(words) == stays[0].getInstance(words));
        check("what the host made is the same", host.getInstance(Shared.class) == shared && stays[0].getInstance(Shared.class) == shared);
    }

    @javax.inject.Singleton static class Shared {}

    /** The Greeter of that jar, with the injector PluginManager makes, started; then, if it is to be forgotten, as Hub.stop leaves it. */
    private static WeakReference<ClassLoader> started(File jar, Injector host, Injector[] to, boolean forget) throws Exception {
        ClassLoader loader = new java.net.URLClassLoader(new java.net.URL[] {jar.toURI().toURL()}, HubCheck.class.getClassLoader());
        @SuppressWarnings("unchecked")
        Class<Plugin> type = (Class<Plugin>) loader.loadClass("hubtest.HubTestGreeter");
        Constructor<Plugin> make = type.getDeclaredConstructor();
        make.setAccessible(true);
        Plugin plugin = make.newInstance();
        Injector own = host.createChildInjector(plugin, b -> b.bind(type).toInstance(plugin));
        Field injector = Plugin.class.getDeclaredField("injector");
        injector.setAccessible(true);
        injector.set(plugin, own);
        Method start = type.getDeclaredMethod("startUp");
        start.setAccessible(true);
        start.invoke(plugin);
        if (to != null) to[0] = own;
        if (forget) {
            com.google.inject.internal.Forget.jar(loader, Collections.singleton(own), host);
            com.google.inject.internal.Forget.jar(loader, net.runelite.http.api.RuneLiteAPI.GSON);
        }
        return new WeakReference<>(loader);
    }

    private static boolean gone(WeakReference<ClassLoader> of) throws InterruptedException {
        for (int i = 0; i < 10 && of.get() != null; i++) {
            System.gc();
            Thread.sleep(50);
        }
        return of.get() == null;
    }

    private static Certificate certificate(InputStream in) throws Exception { return CertificateFactory.getInstance("X.509").generateCertificate(in); }

    private static void refused(String what, byte[] file, Certificate signer) {
        try {
            HubList.read(file, signer);
            check(what + " is refused", false);
        } catch (java.security.GeneralSecurityException | java.io.IOException e) {
            // as it should be
        }
    }

    /** The app ended while it was starting one of two plugins: at the next start that one is off, with the reason, and the other is started. */
    private static void startThatDidNotEnd(File work) throws Exception {
        File hub = new File(work, "hub");
        hub.mkdirs();
        for (String name : new String[] {"crashes", "fine"}) {
            Properties p = new Properties();
            p.setProperty("title", name);
            p.setProperty("hash", "h");
            try (java.io.OutputStream out = Files.newOutputStream(new File(hub, name + ".properties").toPath())) { p.store(out, null); }
        }
        Files.write(new File(hub, "starting").toPath(), Collections.singleton("crashes"));
        Hub.client(new okhttp3.OkHttpClient.Builder());
        Hub.start(work, null);   // no jar is there to load: the one that is tried says it does not run
        Hub.Installed bad = Hub.installed("crashes"), good = Hub.installed("fine");
        check("the one that was starting is off: " + bad.off(), bad.off() != null && bad.why == null);
        check("it is off after the next start too", Files.readAllLines(new File(hub, "crashes.properties").toPath()).stream().anyMatch(l -> l.startsWith("off=")));
        check("the other is not, and is started", good.off() == null && good.why != null);
        check("nothing is starting any more", !new File(hub, "starting").exists());
    }
}
