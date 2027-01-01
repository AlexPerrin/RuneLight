package net.runelite.host;

import android.util.Log;

/**
 * OkHttp interceptor on the host's shared client (plugins get it by injection; clients derived
 * with newBuilder() keep it). The host plays on a private test server, so a request passes only if it
 * - goes to one of HOSTS over https: RuneLite's prices, worlds and game data. RuneLite's hiscore lookups ask
 *   services.runescape.com, which is Jagex's;
 * - is a GET or HEAD (loot tracker, GE, chat command and crowdsourcing submissions are POSTs);
 * - has no query: that is where RuneLite's calls carry a player's name (`chat/kc?name=...`, for the sender of any
 *   "!kc" in the chat, and `xp/update?username=...`), and none of what it serves to all has one.
 * A plugin sees a refused request fail as one without a network does.
 * `setprop debug.osrsrl.netwrite 1` (read per request) lets everything through;
 * `setprop debug.osrsrl.netlog 1` logs every request (tag osrsrl-net).
 */
final class NetGuard implements okhttp3.Interceptor {
    static final String TAG = "osrsrl-net";

    @Override
    public okhttp3.Response intercept(Chain chain) throws java.io.IOException {
        okhttp3.Request req = chain.request();
        String why = blockReason(req);
        boolean allowAll = "1".equals(prop("debug.osrsrl.netwrite"));
        if ("1".equals(prop("debug.osrsrl.netlog")) || (why != null && !allowAll)) {
            Log.i(TAG, (why != null && !allowAll ? "blocked (" + why + "): " : "") + req.method() + " " + req.url().host() + req.url().encodedPath()
                    + " headers " + req.headers().names());
        }
        if (why == null || allowAll) return chain.proceed(req);
        throw new java.io.IOException("blocked by the plugin host: " + why + " (setprop debug.osrsrl.netwrite 1 to allow)");
    }

    private static final java.util.List<String> HOSTS = java.util.Arrays.asList("api.runelite.net", "static.runelite.net");

    static String blockReason(okhttp3.Request req) {
        String m = req.method();
        if (!"GET".equals(m) && !"HEAD".equals(m)) return "upload " + m;
        if (!req.isHttps() || !HOSTS.contains(req.url().host())) return "host";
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
