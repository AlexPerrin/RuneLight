package net.runelite.host;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.runelite.api.GameState;
import net.runelite.api.events.WorldEntityDespawned;
import net.runelite.api.events.WorldEntitySpawned;
import net.runelite.api.events.WorldViewLoaded;
import net.runelite.api.events.WorldViewUnloaded;
import net.runelite.client.eventbus.EventBus;

/**
 * The world entities (boats) of the top level, read once per client cycle; one object each while it stays, with the world view it owns.
 * poll posts their coming and going and that of their views, whose scene the game builds some cycles after the entity has come.
 */
final class WorldEntities {
    private final NpcCache npcs;
    private final PlayerCache players;
    private volatile Map<Integer, AndroidWorldEntity> byIndex = Collections.emptyMap();
    private final List<AndroidWorldEntity> gone = new ArrayList<>(), come = new ArrayList<>();   // not posted yet
    private int stamp = -1;

    WorldEntities(NpcCache npcs, PlayerCache players) {
        this.npcs = npcs;
        this.players = players;
    }

    AndroidWorldEntity get(int index) { refresh(); return byIndex.get(index); }
    List<AndroidWorldEntity> all() { refresh(); return new ArrayList<>(byIndex.values()); }

    private synchronized void refresh() {
        if (stamp == Host.cycleStamp || !Native.isClientThread()) return;
        stamp = Host.cycleStamp;
        if (Native.gameState() == GameState.LOADING.getState()) return;   // the game keeps them over a scene it loads
        int[] all = Native.worldEntities();
        Map<Integer, AndroidWorldEntity> next = new LinkedHashMap<>(), before = byIndex;
        for (int o = 0; all != null && o + AndroidWorldEntity.INTS <= all.length; o += AndroidWorldEntity.INTS) {
            int[] row = java.util.Arrays.copyOfRange(all, o, o + AndroidWorldEntity.INTS);
            AndroidWorldEntity e = before.get(AndroidWorldEntity.index(row));
            if (e != null && e.address == AndroidWorldEntity.address(row)) e.update(row);
            else come.add(e = new AndroidWorldEntity(row, npcs, players));
            next.put(e.index(), e);
        }
        for (AndroidWorldEntity e : before.values()) if (next.get(e.index()) != e && !come.remove(e)) gone.add(e);
        byIndex = next;
    }

    /** Client thread, each cycle. */
    void poll(EventBus bus) {
        refresh();
        List<AndroidWorldEntity> left, came;
        synchronized (this) {
            left = new ArrayList<>(gone);
            came = new ArrayList<>(come);
            gone.clear();
            come.clear();
        }
        for (AndroidWorldEntity e : left) {
            android.util.Log.i(Host.TAG, "world entity gone: " + e);
            bus.post(new WorldViewUnloaded(e.view));   // before its entity's, as on desktop
            bus.post(new WorldEntityDespawned(e));
        }
        for (AndroidWorldEntity e : came) {
            e.view.androidScene().objects.bus = bus;
            android.util.Log.i(Host.TAG, "world entity: " + e);
            bus.post(new WorldEntitySpawned(e));
        }
        for (AndroidWorldEntity e : byIndex.values()) {
            long scene = e.built();
            if (scene != 0 && scene != e.loaded) {
                e.loaded = scene;
                bus.post(new WorldViewLoaded(e.view));
            }
            if (scene == 0) continue;
            e.view.ambientSounds.poll(bus);
            e.view.graphicsObjects.poll(bus);
        }
    }
}
