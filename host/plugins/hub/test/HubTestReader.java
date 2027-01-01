package hubtest;

import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import okhttp3.Request;

/**
 * Names a website, to be asked about, and one of Jagex's, which the player is not to be asked about. It asks for neither: a mobile of the
 * test stack asks for no host but RuneLite's. What passes once a website is accepted is NetCheck's, on loopback.
 */
@PluginDescriptor(name = "Hub Test Reader", description = "Reads a page of example.org")
public class HubTestReader extends Plugin {
    Request never(boolean jagexs) { return new Request.Builder().url(jagexs ? "https://secure.runescape.com/" : "https://example.org/").build(); }
}
