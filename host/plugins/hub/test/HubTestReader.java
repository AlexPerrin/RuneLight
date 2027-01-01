package hubtest;

import javax.inject.Inject;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/** Reads a website, to be asked about, and names one of Jagex's, which the player is not to be asked about. */
@PluginDescriptor(name = "Hub Test Reader", description = "Reads a page of example.org")
public class HubTestReader extends Plugin {
    @Inject private OkHttpClient client;

    @Override protected void startUp() {
        for (String page : new String[] {"https://example.org/", "https://secure.runescape.com/"})
            client.newCall(new Request.Builder().url(page).build()).enqueue(new Callback() {
                @Override public void onFailure(Call call, java.io.IOException e) { say(call, e.toString()); }
                @Override public void onResponse(Call call, Response r) { say(call, String.valueOf(r.code())); r.close(); }
            });
    }

    private void say(Call call, String what) { org.slf4j.LoggerFactory.getLogger(getClass()).info("{}: {}", call.request().url().host(), what); }
}
