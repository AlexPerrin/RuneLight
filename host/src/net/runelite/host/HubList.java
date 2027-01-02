package net.runelite.host;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.Signature;
import java.security.cert.Certificate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.runelite.client.externalplugins.PluginHubManifest;

/** RuneLite's list of the Plugin Hub's plugins, read only once its signature is verified, as RuneLite's own ExternalPluginClient does. */
final class HubList {
    /** One plugin of it. */
    static final class Entry {
        PluginHubManifest.JarData jar;
        PluginHubManifest.DisplayData about;
        String name() { return jar.getInternalName(); }
        String title() { return about.getDisplayName(); }

        /** Whether each of those words is in what it says of itself. */
        boolean found(String[] words) {
            if (said == null) said = (title() + " " + about.getDescription() + " " + about.getAuthor() + " "
                + (about.getTags() == null ? "" : String.join(" ", about.getTags()))).toLowerCase(Locale.ROOT);
            for (String w : words) if (!said.contains(w)) return false;
            return true;
        }
        /** Whether they are in its name. */
        boolean called(String[] words) {
            String title = title().toLowerCase(Locale.ROOT);
            for (String w : words) if (!title.contains(w)) return false;
            return true;
        }
        private String said;
    }

    /** By title. */
    final List<Entry> all = new ArrayList<>();
    final Map<String, Entry> byName = new HashMap<>();

    private HubList() {}

    /** file: the length of the signature, the signature, and the list it is of. */
    static HubList read(byte[] file, Certificate signer) throws IOException, GeneralSecurityException {
        ByteBuffer b = ByteBuffer.wrap(file);
        int n = file.length < 4 ? -1 : b.getInt();
        if (n < 0 || n > b.remaining()) throw new GeneralSecurityException("no signature");
        Signature s = Signature.getInstance("SHA256withRSA");
        s.initVerify(signer);
        s.update(file, 4 + n, file.length - 4 - n);
        if (!s.verify(file, 4, n)) throw new GeneralSecurityException("not the signature of this list");
        PluginHubManifest.ManifestFull full = new Gson().fromJson(new String(file, 4 + n, file.length - 4 - n, StandardCharsets.UTF_8), PluginHubManifest.ManifestFull.class);
        HubList out = new HubList();
        Map<String, PluginHubManifest.DisplayData> about = new HashMap<>();
        for (PluginHubManifest.DisplayData d : full.getDisplay()) about.put(d.getInternalName(), d);
        for (PluginHubManifest.JarData j : full.getJars()) {
            Entry e = new Entry();
            e.jar = j;
            e.about = about.get(j.getInternalName());
            // the name is part of a file's here
            if (e.about == null || e.about.getUnavailableReason() != null || !e.name().matches("[A-Za-z0-9_-][A-Za-z0-9._-]*")) continue;
            out.all.add(e);
            out.byName.put(e.name(), e);
        }
        out.all.sort(java.util.Comparator.comparing(e -> e.title().toLowerCase(Locale.ROOT)));
        return out;
    }

    /** Whether that is the file the list names for the plugin. */
    static boolean is(byte[] jar, Entry e) throws GeneralSecurityException {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(jar)).equals(e.jar.getJarHash());
    }
}
