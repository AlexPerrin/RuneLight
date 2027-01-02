package hubtest;

import com.google.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.WorldEntity;
import net.runelite.api.WorldEntityConfig;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.events.WorldEntityDespawned;
import net.runelite.api.events.WorldEntitySpawned;
import net.runelite.api.events.WorldViewLoaded;
import net.runelite.api.events.WorldViewUnloaded;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;

/** Asks for every method there is of a world entity and of the world view it has: its page says that the app has them all. */
@PluginDescriptor(name = "Hub Test Boats", description = "Looks at the boats")
public class HubTestBoats extends Plugin {
    @Inject private Client client;

    @Subscribe public void onWorldEntitySpawned(WorldEntitySpawned e) { look(e.getWorldEntity()); }
    @Subscribe public void onWorldEntityDespawned(WorldEntityDespawned e) { look(e.getWorldEntity()); }
    @Subscribe public void onWorldViewLoaded(WorldViewLoaded e) { look(e.getWorldView()); }
    @Subscribe public void onWorldViewUnloaded(WorldViewUnloaded e) { look(e.getWorldView()); }

    private void look(WorldEntity e) {
        WorldEntityConfig c = e.getConfig();
        LocalPoint at = e.transformToMainWorld(new LocalPoint(64, 64, e.getWorldView()));
        say(e.getLocalLocation(), e.getOrientation(), e.getTargetLocation(), e.getTargetOrientation(), e.getCameraFocus(), e.getOwnerType(), e.isHiddenForOverlap(), at,
            c.getId(), c.getCategory(), c.getBoundsX(), c.getBoundsY(), c.getBoundsWidth(), c.getBoundsHeight());
        look(e.getWorldView());
    }

    private void look(WorldView v) {
        say(v.getId(), v.isTopLevel(), v.getScene(), v.players(), v.npcs(), v.worldEntities(), v.worldViews(), v.getPlane(), v.getTileHeights(), v.getTileSettings(),
            v.getSizeX(), v.getSizeY(), v.getBaseX(), v.getBaseY(), v.isInstance(), v.getInstanceTemplateChunks(), v.getMapRegions(), v.getMainWorldProjection(),
            v.getCanvasProjection(), v.getYellowClickAction(), client.getWorldView(v.getId()));
    }

    private static void say(Object... all) { org.slf4j.LoggerFactory.getLogger(HubTestBoats.class).info("{}", java.util.Arrays.toString(all)); }
}
