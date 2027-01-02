package hubtest;

import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;

/** Runs, and names a class of the desktop's that no phone has: its page says so. */
@PluginDescriptor(name = "Hub Test Lacking", description = "Would move the mouse")
public class HubTestLacking extends Plugin {
    void never() throws Exception { new java.awt.Robot().mouseMove(1, 1); }
}
