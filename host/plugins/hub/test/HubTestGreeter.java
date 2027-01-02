package hubtest;

import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;

/** Does nothing but run: to be installed, updated and removed. */
@PluginDescriptor(name = "Hub Test Greeter", description = "Says hello in the log")
public class HubTestGreeter extends Plugin {
    @Override protected void startUp() { org.slf4j.LoggerFactory.getLogger(getClass()).info("hello from version VERSION"); }
}
