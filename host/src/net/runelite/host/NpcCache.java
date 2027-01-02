package net.runelite.host;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Java mirror of client_thread's NPC snapshot, refreshed once per client cycle. */
final class NpcCache {
    private final Map<Integer, AndroidNPC> byIndex = new HashMap<>();
    private volatile List<AndroidNPC> list = Collections.emptyList();
    private int refreshedCycle = Integer.MIN_VALUE;

    /** {actor, CHANGED_* bits, the id before} since the last drain, for Host's AnimationChanged etc. */
    final List<Object[]> changes = new ArrayList<>();

    synchronized List<Object[]> drainChanges() {
        refreshedCycle = Integer.MIN_VALUE;  // a handler earlier in the cycle may have read the old snapshot
        refresh();
        List<Object[]> out = new ArrayList<>(changes);
        changes.clear();
        return out;
    }

    /** Every actor from its spawn to its despawn, by serial (Native.npcs()): the one object plugins know it by. */
    private final Map<Integer, AndroidNPC> bySerial = new HashMap<>();

    /** The actor of a spawn event; the snapshot may have been read earlier in this cycle, before the native diff that posted it. */
    synchronized AndroidNPC spawned(int serial) {
        if (!bySerial.containsKey(serial)) refreshedCycle = Integer.MIN_VALUE;
        refresh();
        return bySerial.get(serial);
    }

    /** The actor of a despawn event, gone from here on; null when no snapshot had it. */
    synchronized AndroidNPC despawned(int serial) {
        refreshedCycle = Integer.MIN_VALUE;  // a handler that reads the list finds it gone, as on desktop
        return bySerial.remove(serial);
    }

    /** What the draw of the scene made of the actors (Native.drawnActors); where they are is the cycle's. */
    synchronized void drawn(int[] as) {
        for (int i = 0; i < as.length; i += 4) {
            AndroidNPC a = bySerial.get(as[i]);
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
        Object[] snap = Native.npcs();
        int[] packed = (int[]) snap[0];
        String[] names = (String[]) snap[1];
        String[] overheads = (String[]) snap[2];
        final int S = 41;  // see Native.npcs()/players()
        byIndex.clear();
        List<AndroidNPC> next = new ArrayList<>(names.length);
        for (int i = 0; i < names.length; i++) {
            int index = packed[i * S];
            AndroidNPC npc = bySerial.get(packed[i * S + 39]);
            boolean known = npc != null;
            if (!known) bySerial.put(packed[i * S + 39], npc = new AndroidNPC(index));
            int oldId = npc.id;
            npc.id = packed[i * S + 1];
            npc.name = names[i];
            npc.view = packed[i * S + 40];
            npc.localX = packed[i * S + 2];
            npc.localY = packed[i * S + 3];
            npc.worldX = packed[i * S + 4];
            npc.worldY = packed[i * S + 5];
            int changed = npc.actor(packed, i * S + 6, overheads[i]);
            if (known && oldId != npc.id) changed |= AndroidNPC.CHANGED_ID;
            if (known && changed != 0) changes.add(new Object[] {npc, changed, oldId});
            // An actor that arrives already interacting (a random event NPC on its target) gets its
            // InteractingChanged, as on desktop, where the spawn and the target come in separately.
            else if (!known && (changed & AndroidNPC.CHANGED_INTERACTING) != 0) changes.add(new Object[] {npc, AndroidNPC.CHANGED_INTERACTING});
            byIndex.put(index, npc);
            next.add(npc);
        }
        list = Collections.unmodifiableList(next);
    }

    synchronized AndroidNPC get(int index) {
        refresh();
        return byIndex.get(index);
    }

    List<AndroidNPC> all() {
        refresh();
        return list;
    }
}
