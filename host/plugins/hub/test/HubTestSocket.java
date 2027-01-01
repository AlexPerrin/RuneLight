package hubtest;

import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;

/** Names a connection of its own, which is never opened: to be refused. */
@PluginDescriptor(name = "Hub Test Socket", description = "Connects by itself")
public class HubTestSocket extends Plugin {
    Object never() throws Exception { return new java.net.Socket("example.org", 443); }
}
