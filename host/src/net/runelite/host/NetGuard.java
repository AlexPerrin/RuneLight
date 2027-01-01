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
 * A plugin sees a refused request fail as one without a network does. The log names the method and the host alone: a path, a
 * query or a header may hold a player's name.
 * `setprop debug.osrsrl.netwrite 1` (read per request) lets everything through;
 * `setprop debug.osrsrl.netlog 1` logs every request that passes (tag osrsrl-net).
 */
public final class NetGuard implements okhttp3.Interceptor {
    static final String TAG = "osrsrl-net";

    private static final java.util.List<String> HOSTS = java.util.Arrays.asList("api.runelite.net", "static.runelite.net");

    /** The interceptor of the host's own client: the same check, and the log of what was asked. */
    @Override
    public okhttp3.Response intercept(Chain chain) throws java.io.IOException {
        okhttp3.Request req = chain.request();
        check(req);
        if ("1".equals(prop("debug.osrsrl.netlog"))) {
            Log.i(TAG, req.method() + " " + req.url().host() + req.url().encodedPath() + " headers " + req.headers().names());
        }
        return chain.proceed(req);
    }

    /** Returns if the request may go on its way. */
    public static void check(okhttp3.Request req) throws java.io.IOException {
        refuse(blockReason(req), req.method() + " " + req.url().host());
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

    private static String blockReason(okhttp3.Request req) {
        String m = req.method();
        if (!"GET".equals(m) && !"HEAD".equals(m)) return "upload " + m;
        if (req.header("Upgrade") != null) return "upload web socket";   // opened by a GET, and then it sends what it likes
        if (!req.isHttps() || !HOSTS.contains(req.url().host())) return "host";
        // the name a server answers by; OkHttp writes the address's own, a plugin may have written another
        for (String h : req.headers("Host")) if (!h.equals(okhttp3.internal.Util.hostHeader(req.url(), false))) return "host";
        return req.url().query() != null ? "query" : null;
    }

    private static String prop(String name) {
        try {
            return Native.property(name);
        } catch (Throwable t) {
            return "";
        }
    }
}
