package net.runelite.host;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.util.Collections;
import java.util.Properties;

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
        startThatDidNotEnd(new File(args[0]));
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
