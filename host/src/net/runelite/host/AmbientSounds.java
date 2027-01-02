package net.runelite.host;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import net.runelite.api.AmbientSoundComposition;
import net.runelite.api.AmbientSoundEffect;
import net.runelite.api.RandomSound;
import net.runelite.api.WorldView;
import net.runelite.api.events.AmbientSoundChanged;
import net.runelite.api.events.AmbientSoundEffectCreated;
import net.runelite.client.eventbus.EventBus;

/**
 * The ambient sounds of the game: WorldView.getAmbientSoundEffects over the game's live ambient (loc) sound list (game::ambient_sounds,
 * docs/offsets.md "Ambient sounds"). clear() is the game's own clear (the sounds stop next cycle);
 * addLast takes back an effect cleared in the same cycle, which is how plugins drop a few of them
 * (Annoyance Mute, Music: clear, then re-add the ones to keep). AmbientSoundEffectCreated is posted
 * for each entry the list gains (polled every client tick and before LOGGED_IN). Beside them the one ambient sound the
 * server plays (Client.getAmbientSound, docs/offsets.md "The server's ambient sound"), with AmbientSoundChanged at each it starts.
 */
final class AmbientSounds implements net.runelite.api.Deque<AmbientSoundEffect> {
    static final class Effect implements AmbientSoundEffect {
        final long obj;
        final int id, plane;
        final Random random;   // null: none

        Effect(long obj, int id, int plane, int[] random) {
            this.obj = obj;
            this.id = id;
            this.plane = plane;
            this.random = random == null ? null : new Random(obj, 0, random);
        }

        long key() { return obj ^ ((long) id << 48) ^ ((long) plane << 40); }
        @Override public int getSoundEffectId() { return id; }
        @Override public RandomSound getRandomSound() { return random; }
        @Override public int getPlane() { return plane; }
        @Override public String toString() { return "AmbientSound[" + id + " plane " + plane + "]"; }
    }

    /** The random sounds of a loc's ambient sound, or (obj 0) those at an index of the server's. */
    static final class Random implements RandomSound {
        private final long obj;
        private final int index;
        private int[] ids;

        Random(long obj, int index, int[] ids) {
            this.obj = obj;
            this.index = index;
            this.ids = ids;
        }

        @Override public int[] getSoundEffectIds() { return ids; }
        /** Of the game's definition, as on desktop: of every loc of that type. Ids none: it plays nothing. */
        @Override public void setSoundEffectIds(int[] to) {
            if (Native.ambientRandomSet(obj, index, to = to == null ? new int[0] : to.clone())) ids = to;
        }
    }

    /** The server's ambient sound, as it was when read. */
    static final class Area implements AmbientSoundComposition {
        private final int id;
        private final int[] ids;
        private final List<RandomSound> randoms = new ArrayList<>();

        /** Of Native.ambientSound: its id, n and n ids, then of each random sound n and n ids. */
        Area(int[] p) {
            id = p[0];
            int i = 2 + p[1];
            ids = java.util.Arrays.copyOfRange(p, 2, i);
            for (; i < p.length; i += 1 + p[i])
                randoms.add(new Random(0, randoms.size(), java.util.Arrays.copyOfRange(p, i + 1, i + 1 + p[i])));
        }

        @Override public int getId() { return id; }
        @Override public int[] getSoundEffectIds() { return ids; }
        @Override public List<RandomSound> getRandomSounds() { return randoms; }
        @Override public String toString() { return "AmbientSound[" + id + "]"; }
    }

    private final WorldView view;
    private Area area;

    AmbientSounds(WorldView view) { this.view = view; }

    /** The server's ambient sound, null for none; the same object while it plays. Client thread (elsewhere the last read). */
    synchronized Area area() {
        if (!Host.onGameThread()) return area;
        int[] p = Native.ambientSound();
        if (p == null) area = null;
        else if (area == null || area.id != p[0]) area = new Area(p);
        return area;
    }

    /** null: stops it at once; else starts the one of that id. */
    synchronized void setArea(AmbientSoundComposition to) {
        Native.ambientSoundSet(to == null ? -1 : to.getId());
        area();   // what a plugin sets is no news to it
    }

    private Map<Long, Effect> known = new HashMap<>();

    /** The live list (identities kept across reads); empty off the client thread. */
    private synchronized List<Effect> read() {
        List<Effect> out = new ArrayList<>();
        int[] p;
        try {
            p = Native.ambientSounds(view.getId());
        } catch (RuntimeException e) {
            return out;
        }
        if (p == null) return out;
        for (int i = 0; i + 4 < p.length; ) {
            long obj = (p[i] & 0xffffffffL) | (long) p[i + 1] << 32;
            int id = p[i + 2], plane = p[i + 3], n = p[i + 4];
            i += 5;
            if (n < 0 || i + n > p.length) break;
            int[] bg = null;
            if (n > 0) {
                bg = new int[n];
                System.arraycopy(p, i, bg, 0, n);
            }
            i += n;
            Effect e = new Effect(obj, id, plane, bg);
            Effect old = known.get(e.key());
            if (old != null) e = old;
            out.add(e);
        }
        return out;
    }

    /**
     * Entries not announced yet while poll posts AmbientSoundEffectCreated; null otherwise. Desktop
     * posts the event as each sound is added, so a handler sees (and clears) only the sounds added
     * so far: during the batch, iteration and clear() leave the not-yet-announced ones alone.
     */
    private java.util.Set<Long> unannounced;

    /** Posts AmbientSoundEffectCreated for entries not seen before, in list order (client thread, logged in). */
    synchronized void poll(EventBus bus) {
        Area was = area, is = view.isTopLevel() ? area() : null;
        if (is != null && is != was) bus.post(new AmbientSoundChanged(is));
        Map<Long, Effect> before = known;
        List<Effect> now = read();
        Map<Long, Effect> next = new HashMap<>();
        List<Effect> created = new ArrayList<>();
        for (Effect e : now) {
            next.put(e.key(), e);
            if (!before.containsKey(e.key())) created.add(e);
        }
        known = next;
        if (!created.isEmpty() || before.size() != next.size())
            android.util.Log.i(Host.TAG, "ambient sounds: " + next.size() + " (" + created.size() + " new"
                    + (created.isEmpty() ? "" : ", ids " + ids(created)) + ")");
        if (created.isEmpty()) return;
        unannounced = new java.util.HashSet<>();
        for (Effect e : created) unannounced.add(e.key());
        try {
            for (Effect e : created) {
                unannounced.remove(e.key());
                bus.post(new AmbientSoundEffectCreated(view, e));
            }
        } finally {
            unannounced = null;
        }
    }

    private static String ids(List<Effect> l) {
        java.util.TreeMap<Integer, Integer> n = new java.util.TreeMap<>();
        for (Effect e : l) n.put(e.id, n.containsKey(e.id) ? n.get(e.id) + 1 : 1);
        return n.toString();
    }

    synchronized void reset() {
        known = new HashMap<>();
        area = null;
    }

    @Override public void addLast(AmbientSoundEffect e) {
        boolean ok = e instanceof Effect && Native.ambientRestore(view.getId(), ((Effect) e).obj);
        if (ok && "1".equals(Native.property("debug.osrsrl.soundlog"))) android.util.Log.i(Host.TAG, "ambient sound " + e + " restored");
        if (!ok) android.util.Log.w(Host.TAG, "ambient sound " + e + " not restored (not cleared this cycle)");
    }

    @Override public synchronized void clear() {
        if (unannounced == null) Native.ambientClear(view.getId());
        else for (Effect e : read()) if (!unannounced.contains(e.key())) Native.ambientRemove(view.getId(), e.obj);
        if ("1".equals(Native.property("debug.osrsrl.soundlog"))) android.util.Log.i(Host.TAG, "ambient sounds cleared, " + read().size() + " left");
    }

    @Override public synchronized Iterator<AmbientSoundEffect> iterator() {
        List<AmbientSoundEffect> out = new ArrayList<>();
        for (Effect e : read()) if (unannounced == null || !unannounced.contains(e.key())) out.add(e);
        return out.iterator();
    }
}
