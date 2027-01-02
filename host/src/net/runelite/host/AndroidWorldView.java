package net.runelite.host;

import java.util.Iterator;
import net.runelite.api.IndexedObjectSet;
import net.runelite.api.NPC;

/** A world view: the top level's (the main scene), and what a world entity's has in common with it ({@link AndroidWorldEntity.View}). */
public class AndroidWorldView extends WorldViewStub {
    private final NpcCache npcs;
    private final PlayerCache players;

    AndroidWorldView(NpcCache npcs, PlayerCache players) {
        this.npcs = npcs;
        this.players = players;
    }

    @Override
    public IndexedObjectSet<? extends net.runelite.api.Player> players() {
        return new IndexedObjectSet<net.runelite.api.Player>() {
            @Override
            public net.runelite.api.Player byIndex(int index) {
                AndroidPlayer p = players.get(index);
                return p != null && p.view == getId() ? p : null;
            }

            @Override
            public Iterator<net.runelite.api.Player> iterator() {
                return java.util.Collections.<net.runelite.api.Player>unmodifiableList(in(players.all(), p -> p.view)).iterator();
            }
        };
    }

    @Override public int getId() { return net.runelite.api.WorldView.TOPLEVEL; }  // 0 in API 1.13
    @Override public boolean isTopLevel() { return true; }
    /** The game's ambient (loc) sound list. */
    final AmbientSounds ambientSounds = new AmbientSounds(this);
    @Override public net.runelite.api.Deque<net.runelite.api.AmbientSoundEffect> getAmbientSoundEffects() { return ambientSounds; }
    /** The main camera; the top level has no entity transform, so its canvas projection is the same. */
    @Override public net.runelite.api.Projection getMainWorldProjection() { return AndroidRender.PROJECTION; }
    private int click = net.runelite.api.Constants.CLICK_ACTION_WALK;
    /** What the server has a tap on the ground do here; the last read off the client thread. */
    @Override public int getYellowClickAction() { return click = Native.isClientThread() ? Native.viewClick(getId()) : click; }

    /** A point of this view on the canvas, at a height as Perspective.getTileHeight gives it here. */
    net.runelite.api.Point canvas(net.runelite.api.Client c, int localX, int localY, int height) {
        return net.runelite.api.Perspective.localToCanvas(c, localX, localY, height);
    }

    private <T> java.util.List<T> in(java.util.List<T> actors, java.util.function.ToIntFunction<T> view) {
        java.util.List<T> out = new java.util.ArrayList<>(actors.size());
        for (T a : actors) if (view.applyAsInt(a) == getId()) out.add(a);
        return out;
    }

    @Override public net.runelite.api.Projection getCanvasProjection() { return AndroidRender.PROJECTION; }
    // REBUILD_REGION templates (Native.instanceTemplates), read once per cycle.
    private int instStamp = -1;
    private int[] instRaw;

    private int[] instanceRaw() {
        if (instRaw == null || instStamp != Host.cycleStamp && (isTopLevel() || Native.isClientThread())) {
            int[] r = Native.instanceTemplates(getId());
            instRaw = r != null && r.length == 1 + 4 * 13 * 13 ? r : new int[1 + 4 * 13 * 13];
            instStamp = Host.cycleStamp;
        }
        return instRaw;
    }

    /** [level][x][z] packed as desktop (level << 24 | zoneX << 14 | zoneZ << 3 | rotation << 1), -1 = none. */
    @Override public int[][][] getInstanceTemplateChunks() {
        int[] r = instanceRaw();
        int[][][] out = new int[4][13][13];
        int i = 1;
        for (int l = 0; l < 4; l++)
            for (int x = 0; x < 13; x++)
                for (int z = 0; z < 13; z++) out[l][x][z] = r[i++];
        return out;
    }

    /** The distinct mapsquares an instance's templates come from (desktop's region list for REBUILD_REGION). */
    int[] instanceRegions() {
        int[] r = instanceRaw();
        java.util.LinkedHashSet<Integer> ids = new java.util.LinkedHashSet<>();
        for (int i = 1; i < r.length; i++) {
            int v = r[i];
            if (v == -1) continue;
            int zx = v >> 14 & 1023, zz = v >> 3 & 2047;
            ids.add((zx >> 3) << 8 | (zz >> 3));
        }
        int[] out = new int[ids.size()];
        int k = 0;
        for (int id : ids) out[k++] = id;
        return out;
    }

    @Override public boolean isInstance() { return instanceRaw()[0] == 1; }
    @Override public int getSizeX() { return 104; }
    @Override public int getSizeY() { return 104; }

    @Override
    public boolean contains(net.runelite.api.coords.WorldPoint p) {
        int x = p.getX() - getBaseX(), y = p.getY() - getBaseY();
        return p.getPlane() == getPlane() && x >= 0 && y >= 0 && x < getSizeX() && y < getSizeY();
    }

    @Override
    public boolean contains(net.runelite.api.coords.LocalPoint p) {
        return p != null && p.getWorldView() == getId() && p.getX() >= 0 && p.getY() >= 0 && p.getX() < getSizeX() * 128 && p.getY() < getSizeY() * 128;
    }

    @Override
    public int[] getMapRegions() {
        if (isInstance()) return instanceRegions();
        // The 104x104 scene spans up to 4x4 64-tile regions around its base.
        int bx = getBaseX(), by = getBaseY();
        java.util.LinkedHashSet<Integer> ids = new java.util.LinkedHashSet<>();
        for (int x = bx; x < bx + 104; x += 8)
            for (int y = by; y < by + 104; y += 8) ids.add((x >> 6) << 8 | (y >> 6));
        int[] out = new int[ids.size()];
        int i = 0;
        for (int id : ids) out[i++] = id;
        return out;
    }
    @Override
    public int getPlane() {
        int[] p = pos();
        return p == null ? 0 : p[7];
    }

    @Override
    public int getBaseX() {
        int[] p = pos();
        return p == null ? 0 : p[0] - p[2];
    }

    @Override
    public int getBaseY() {
        int[] p = pos();
        return p == null ? 0 : p[1] - p[3];
    }

    // --- ground heights: copied from the game's scene when it is another ---

    private int[][][] tileHeights;
    private byte[][][] tileSettings;
    private int heightsBase = Integer.MIN_VALUE;

    // The player position is read once per client cycle (Perspective asks per vertex).
    private int posStamp = -1, heightsStamp = -1;
    private int[] posCache;
    private synchronized int[] pos() {
        int stamp = Host.cycleStamp;
        if (stamp != posStamp) {
            posCache = Native.playerPosition();
            posStamp = stamp;
        }
        return posCache;
    }

    private synchronized void refreshHeights() {
        if (tileHeights != null && heightsStamp == Host.cycleStamp) return;
        heightsStamp = Host.cycleStamp;
        int base = getBaseX() << 16 | getBaseY();
        if (tileHeights != null && base == heightsBase && isTopLevel()) return;  // a world entity's is built after its base is there
        if (!Native.isClientThread()) return;  // keep the last copy
        int[] r = Native.sceneHeights(getId());
        if (r == null) return;
        int planes = r[0], sx = r[1], sy = r[2], o = 3;
        int[][][] h = new int[4][sx + 1][sy + 1];
        byte[][][] st = new byte[4][sx][sy];
        for (int p = 0; p < planes; p++)
            for (int x = 0; x <= sx; x++) {
                System.arraycopy(r, o, h[p][x], 0, sy + 1);
                o += sy + 1;
            }
        for (int p = 0; p < planes; p++)
            for (int x = 0; x < sx; x++)
                for (int y = 0; y < sy; y++) st[p][x][y] = (byte) r[o++];
        tileHeights = h;
        tileSettings = st;
        heightsBase = base;
    }

    /** The game has built another scene: its heights and settings are read anew. */
    synchronized void sceneLoaded() {
        heightsBase = Integer.MIN_VALUE;
        heightsStamp = -1;
    }

    /**
     * The ground at a local point of that very plane, as the game has it: Perspective.getFootprintTileHeight has gone up a bridge before it
     * asks. Off the game thread, between the tile's corners.
     */
    @Override
    public int getTileHeight(int localX, int localY, int plane) {
        int x = localX >> 7, y = localY >> 7, dx = localX & 127, dy = localY & 127;
        if (x < 0 || y < 0 || x >= getSizeX() || y >= getSizeY()) return 0;
        if (Native.isClientThread()) return Native.tileHeight(getId(), localX, localY, plane > 0 && (getTileSettings()[1][x][y] & 2) != 0 ? plane - 1 : plane);
        int[][] h = getTileHeights()[plane];
        int south = h[x][y] * (128 - dx) + h[x + 1][y] * dx >> 7, north = h[x][y + 1] * (128 - dx) + h[x + 1][y + 1] * dx >> 7;
        return south * (128 - dy) + north * dy >> 7;
    }

    @Override
    public int[][][] getTileHeights() {
        refreshHeights();
        return tileHeights != null ? tileHeights : new int[4][getSizeX() + 1][getSizeY() + 1];
    }

    @Override
    public byte[][][] getTileSettings() {
        refreshHeights();
        return tileSettings != null ? tileSettings : new byte[4][getSizeX()][getSizeY()];
    }

    private AndroidScene scene;   // made when first asked for: it is as large as the view

    private net.runelite.api.CollisionData[] collision;
    private int collisionTick = Integer.MIN_VALUE, collisionBase = Integer.MIN_VALUE;

    /**
     * The game's collision flags per plane (docs/offsets.md "Collision maps"; same flag bits as
     * desktop), re-read at most once per server tick or scene change. Off the client thread the last
     * read is returned; null before the first one (as desktop before a scene loads).
     */
    @Override
    public synchronized net.runelite.api.CollisionData[] getCollisionMaps() {
        int tick = Native.serverTick(), base = getBaseX() << 16 | getBaseY();
        if ((collision == null || tick != collisionTick || base != collisionBase)
                && Host.client() != null && Host.client().isClientThread()) {
            net.runelite.api.CollisionData[] maps = new net.runelite.api.CollisionData[4];
            boolean any = false;
            int size = Math.max(getSizeX(), getSizeY());
            for (int p = 0; p < 4; p++) {
                int[] f = Native.collisionFlags(getId(), p, size);
                final int[][] flags = new int[getSizeX()][getSizeY()];
                if (f != null) {
                    any = true;
                    for (int x = 0; x < flags.length; x++) System.arraycopy(f, x * size, flags[x], 0, flags[x].length);
                }
                maps[p] = () -> flags;
            }
            if (any) {
                collision = maps;
                collisionTick = tick;
                collisionBase = base;
            }
        }
        return collision;
    }

    /** The boats of the top level; they have none of their own. */
    @Override public IndexedObjectSet<? extends net.runelite.api.WorldEntity> worldEntities() { return entities(e -> e); }
    @Override public IndexedObjectSet<? extends net.runelite.api.WorldView> worldViews() { return entities(e -> e.view); }

    private <T> IndexedObjectSet<T> entities(java.util.function.Function<AndroidWorldEntity, T> of) {
        return new IndexedObjectSet<T>() {
            @Override public T byIndex(int index) {
                AndroidWorldEntity e = isTopLevel() ? Host.WORLD_ENTITIES.get(index) : null;
                return e != null ? of.apply(e) : null;
            }

            @Override public Iterator<T> iterator() {
                java.util.List<T> out = new java.util.ArrayList<>();
                if (isTopLevel()) for (AndroidWorldEntity e : Host.WORLD_ENTITIES.all()) out.add(of.apply(e));
                return out.iterator();
            }
        };
    }

    @Override public net.runelite.api.Scene getScene() { return androidScene(); }

    /**
     * The tile the open long-press menu is for (desktop: the tile under the mouse): the tile of the
     * menu's "Walk here" entry, else the tile whose polygon contains the long-press point.
     */
    private net.runelite.api.Tile lastSelected;
    private long lastSelectedAt;

    /**
     * The tile the long-press menu is or was just for. While the menu is open it is computed
     * (selectedTile, also cached when a menu opens); up to 10 s after that the last one is kept, as plugin-strip entries
     * (Shortest Path's "Set Target") run after the game's menu has gone.
     */
    @Override
    public net.runelite.api.Tile getSelectedSceneTile() {
        if (!Native.menuOpen()) {
            return System.currentTimeMillis() - lastSelectedAt < 10_000 ? lastSelected : null;
        }
        net.runelite.api.Tile t = selectedTile();
        if (t != null) {
            lastSelected = t;
            lastSelectedAt = System.currentTimeMillis();
        }
        return t;
    }

    private net.runelite.api.Tile selectedTile() {
        int plane = getPlane();
        net.runelite.api.Tile[][][] tiles = androidScene().getTiles();
        if (tiles == null || plane < 0 || plane >= tiles.length) return null;
        for (AndroidMenuEntry e : AndroidMenuEntry.fromNative(Native.menuEntries())) {
            if (e.getType() != net.runelite.api.MenuAction.WALK || e.worldX() == -1 || e.getWorldViewId() != getId()) continue;
            int x = e.getParam0(), y = e.getParam1();
            if (x >= 0 && y >= 0 && x < tiles[plane].length && y < tiles[plane][x].length) return tiles[plane][x][y];
        }
        if (!isTopLevel()) return null;   // the menu is not for this view
        int[] p = Native.menuPoint();
        net.runelite.api.Player me = Host.localPlayer();
        if (p == null || me == null) return null;
        net.runelite.api.coords.LocalPoint lp = me.getLocalLocation();
        if (lp == null) return null;
        int cx = lp.getSceneX(), cy = lp.getSceneY();
        for (int r = 0; r <= 25; r++) {
            for (int x = cx - r; x <= cx + r; x++) {
                for (int y = cy - r; y <= cy + r; y++) {
                    if (Math.max(Math.abs(x - cx), Math.abs(y - cy)) != r) continue;
                    if (x < 0 || y < 0 || x >= tiles[plane].length || y >= tiles[plane][x].length) continue;
                    java.awt.Polygon poly = net.runelite.api.Perspective.getCanvasTilePoly(Host.client(),
                            net.runelite.api.coords.LocalPoint.fromScene(x, y, this));
                    if (poly != null && poly.contains(p[0], p[1])) return tiles[plane][x][y];
                }
            }
        }
        return null;
    }
    synchronized AndroidScene androidScene() {
        if (scene == null) scene = new AndroidScene(this);
        return scene;
    }

    @Override
    public IndexedObjectSet<? extends NPC> npcs() {
        return new IndexedObjectSet<NPC>() {
            @Override
            public NPC byIndex(int index) {
                AndroidNPC n = npcs.get(index);
                return n != null && n.view == getId() ? n : null;
            }

            @Override
            public Iterator<NPC> iterator() {
                return java.util.Collections.<NPC>unmodifiableList(in(npcs.all(), n -> n.view)).iterator();
            }
        };
    }

    @Override public net.runelite.api.Projectile createProjectile(int id, int plane, int startX, int startY, int startZ, int startCycle, int endCycle,
            int slope, int startHeight, int endHeight, net.runelite.api.Actor target, int targetX, int targetY) {
        return Host.client().createProjectile(id, plane, startX, startY, startZ, startCycle, endCycle, slope, startHeight, endHeight, target, targetX, targetY);
    }

    /** Its map spotanims, refreshed per client tick. */
    final GraphicsObjects graphicsObjects = new GraphicsObjects(this);
    @Override public net.runelite.api.Deque<net.runelite.api.GraphicsObject> getGraphicsObjects() { return graphicsObjects; }
}
