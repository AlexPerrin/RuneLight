package net.runelite.host;

import android.util.Log;

/**
 * What the plugins may ask the network for (docs/app-telemetry.md). The host plays on a private test server, so a request passes only if it
 * - goes to one of HOSTS over https: RuneLite's prices, worlds and game data. RuneLite's hiscore lookups ask
 *   services.runescape.com, which is Jagex's;
 * - is a GET or HEAD (loot tracker, GE, chat command and crowdsourcing submissions are POSTs), and opens no web socket;
 * - has no query: that is where RuneLite's calls carry a player's name (`chat/kc?name=...`, for the sender of any
 *   "!kc" in the chat, and `xp/update?username=...`), and none of what it serves to all has one.
 * `check` decides, and is asked from inside the OkHttp the host ships (okhttp3.internal.http.RealInterceptorChain) for every
 * step of every request of every client, so neither a redirect nor a client without this interceptor goes round it.
 * A Hub plugin may also read the websites its player accepted when it was installed (Hub): the client it is given carries a NetGuard
 * that holds them, and a request passes by what its own client carries, so the other plugins do not get them. The same rules
 * hold there, a host of Jagex is refused whatever was accepted, and so is an address or a header with the name of a player the client knows.
 * A plugin sees a refused request fail as one without a network does. The log names the method and the host alone: a path, a
 * query or a header may hold a player's name.
 * `setprop debug.osrsrl.netwrite 1` (read per request) lets everything through;
 * `setprop debug.osrsrl.netlog 1` logs every request that passes (tag osrsrl-net).
 */
public final class NetGuard implements okhttp3.Interceptor {
    static final String TAG = "osrsrl-net";

    private final java.util.Set<String> sites;

    /** Of a plugin that may read no more than RuneLite's public data. */
    public NetGuard() { this(java.util.Collections.emptySet()); }

    /** sites: the further hosts it may read, read anew at each request, so that what is taken from it holds at once. */
    NetGuard(java.util.Set<String> sites) { this.sites = sites; }

    /** The names of the characters played on this phone, and those of the other players the client has met since its start (Hub). */
    static final java.util.Set<String> own = java.util.concurrent.ConcurrentHashMap.newKeySet(), others = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** A host of Jagex's, which no plugin reaches. The wiki, runescape.wiki, is not Jagex's. */
    static boolean jagex(String host) { return host.matches("(?i)(.*\\.)?(runescape|jagex|jagexlauncher|jagexaccounts)\\.(com|co\\.uk|net|org)\\.?"); }

    static final java.util.List<String> HOSTS = java.util.Arrays.asList("api.runelite.net", "static.runelite.net");

    /** The interceptor of the host's own client: the same check, and the log of what was asked. */
    @Override
    public okhttp3.Response intercept(Chain chain) throws java.io.IOException {
        okhttp3.Request req = chain.request();
        check(req, java.util.Collections.singletonList(this));
        if ("1".equals(prop("debug.osrsrl.netlog"))) {
            Log.i(TAG, req.method() + " " + req.url().host() + req.url().encodedPath() + " headers " + req.headers().names());
        }
        return chain.proceed(req);
    }

    /** Returns if the request may go on its way. carried: the interceptors of the client it is made with. */
    public static void check(okhttp3.Request req, java.util.List<?> carried) throws java.io.IOException {
        java.util.Set<String> sites = java.util.Collections.emptySet();
        for (Object i : carried) if (i instanceof NetGuard) sites = ((NetGuard) i).sites;
        refuse(blockReason(req, sites), req.method() + " " + req.url().host());
    }

    /** The same for an address a class of the host would open for a plugin (javax.imageio.ImageIO): only a file of the phone. */
    public static void check(java.net.URL url) throws java.io.IOException {
        // file://host/ is a host's: java.net asks it by ftp
        if (!url.toString().matches("(?s)(jar:)?file:/(?!/[^/]).*")) refuse("host", "java.net.URL " + url.getProtocol() + " " + url.getHost());
    }

    private static void refuse(String why, String what) throws java.io.IOException {
        if (why == null || "1".equals(prop("debug.osrsrl.netwrite"))) return;
        Log.i(TAG, "blocked (" + why + "): " + what);
        // a ProtocolException: the kind of failure OkHttp does not try again
        throw new java.net.ProtocolException("blocked by the plugin host: " + why + " (setprop debug.osrsrl.netwrite 1 to allow)");
    }

    private static String blockReason(okhttp3.Request req, java.util.Set<String> sites) {
        String m = req.method();
        if (!"GET".equals(m) && !"HEAD".equals(m)) return "upload " + m;
        if (req.header("Upgrade") != null) return "upload web socket";   // opened by a GET, and then it sends what it likes
        String host = req.url().host();
        boolean site = sites.contains(host) && !jagex(host);
        if (!req.isHttps() || !HOSTS.contains(host) && !site) return "host";
        // the name a server answers by; OkHttp writes the address's own, a plugin may have written another
        for (String h : req.headers("Host")) if (!h.equals(okhttp3.internal.Util.hostHeader(req.url(), false))) return "host";
        if (req.url().query() != null) return "query";
        return site && named(req) ? "player's name" : null;
    }

    /** Whether the address or a header says the name of a player, in whatever way a space of it is written. */
    private static boolean named(okhttp3.Request req) {
        StringBuilder said = new StringBuilder(" ").append(String.join("/", req.url().pathSegments()));
        for (int i = 0; i < req.headers().size(); i++) said.append('\n').append(req.headers().name(i)).append(": ").append(req.headers().value(i));
        if (req.url().fragment() != null) said.append('\n').append(req.url().fragment());
        String words = words(said.toString()), run = words.replace(" ", "");
        for (String name : own) {
            String n = words(name).replace(" ", "");
            if (words.contains(words(name)) || n.length() > 2 && run.contains(n)) return true;   // within a longer word too
        }
        for (String name : others) if (words.contains(words(name))) return true;
        return false;
    }

    /** In small letters, one space between words and at both ends. */
    private static String words(String s) { return s.isEmpty() ? " " : " " + s.toLowerCase(java.util.Locale.ROOT).replace("%20", " ").replaceAll("[^a-z0-9]+", " ").trim() + " "; }

    private static String prop(String name) {
        try {
            return Native.property(name);
        } catch (Throwable t) {
            return "";
        }
    }
}
