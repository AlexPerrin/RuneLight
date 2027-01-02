package net.runelite.host;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Java mirror of client_thread's player snapshot, refreshed once per client cycle. */
final class PlayerCache {
    private final Map<Integer, AndroidPlayer> byIndex = new HashMap<>();
    private volatile List<AndroidPlayer> list = Collections.emptyList();
    private volatile AndroidPlayer local;
    private int refreshedCycle = Integer.MIN_VALUE;

    /** {actor, CHANGED_* bits} since the last drain, for Host's AnimationChanged etc. */
    final List<Object[]> changes = new ArrayList<>();

    synchronized List<Object[]> drainChanges() {
        refreshedCycle = Integer.MIN_VALUE;  // a handler earlier in the cycle may have read the old snapshot
        refresh();
        List<Object[]> out = new ArrayList<>(changes);
        changes.clear();
        return out;
    }

    /** Every actor from its spawn to its despawn, by serial (Native.npcs()): the one object plugins know it by. */
    private final Map<Integer, AndroidPlayer> bySerial = new HashMap<>();

    /** The actor of a spawn event; the snapshot may have been read earlier in this cycle, before the native diff that posted it. */
    synchronized AndroidPlayer spawned(int serial) {
        if (!bySerial.containsKey(serial)) refreshedCycle = Integer.MIN_VALUE;
        refresh();
        return bySerial.get(serial);
    }

    /** The actor of a despawn event, gone from here on; null when no snapshot had it. */
    synchronized AndroidPlayer despawned(int serial) {
        refreshedCycle = Integer.MIN_VALUE;  // a handler that reads the list finds it gone, as on desktop
        return bySerial.remove(serial);
    }

    /** What the draw of the scene made of the actors (Native.drawnActors); where they are is the cycle's. */
    synchronized void drawn(int[] as) {
        for (int i = 0; i < as.length; i += 4) {
            AndroidPlayer a = bySerial.get(as[i]);
            if (a == null) continue;
            a.height = as[i + 1];
            a.lift = as[i + 2];
            a.footprint = as[i + 3];
        }
    }

    synchronized void refresh() {
        int cycle = Native.gameCycle();
        if (cycle == refreshedCycle) return;
        refreshedCycle = cycle;
        Object[] snap = Native.players();
        int[] packed = (int[]) snap[0];
        String[] names = (String[]) snap[1];
        String[] overheads = (String[]) snap[2];
        final int S = 41;  // see Native.npcs()/players()
        byIndex.clear();
        List<AndroidPlayer> next = new ArrayList<>(names.length);
        AndroidPlayer me = null;
        for (int i = 0; i < names.length; i++) {
            int index = packed[i * S];
            AndroidPlayer p = bySerial.get(packed[i * S + 39]);
            boolean known = p != null;
            if (!known) bySerial.put(packed[i * S + 39], p = new AndroidPlayer(index));
            p.name = names[i];
            p.view = packed[i * S + 40];
            p.localX = packed[i * S + 2];
            p.localY = packed[i * S + 3];
            p.worldX = packed[i * S + 4];
            p.worldY = packed[i * S + 5];
            if (packed[i * S + 1] != 0) me = p;
            int changed = p.actor(packed, i * S + 6, overheads[i]);
            if (snap.length > 3) p.appearance((int[]) snap[3], i * AndroidPlayer.APPEARANCE_STRIDE);
            if (known && changed != 0) changes.add(new Object[] {p, changed});
            // An actor that arrives already interacting (a random event NPC on its target) gets its
            // InteractingChanged, as on desktop, where the spawn and the target come in separately.
            else if (!known && (changed & AndroidNPC.CHANGED_INTERACTING) != 0) changes.add(new Object[] {p, AndroidNPC.CHANGED_INTERACTING});
            byIndex.put(index, p);
            next.add(p);
        }
        list = Collections.unmodifiableList(next);
        // The game's player list is empty while a region loads and for the first cycles after
        // (QH's NpcStep reads getLocalPlayer().getWorldView() on GameStateChanged(LOGGED_IN)).
        // RuneLite keeps the local player meanwhile, so keep the last one until logout.
        int st = Native.gameState();
        if (me != null || (st != net.runelite.api.GameState.LOADING.getState()
                && st != net.runelite.api.GameState.LOGGED_IN.getState())) local = me;
    }

    synchronized AndroidPlayer get(int index) { refresh(); return byIndex.get(index); }
    List<AndroidPlayer> all() { refresh(); return list; }
    AndroidPlayer local() { refresh(); return local; }
}
