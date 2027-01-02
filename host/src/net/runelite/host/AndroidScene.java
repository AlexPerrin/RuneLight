package net.runelite.host;

import java.util.Collections;
import java.util.List;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;

/**
 * A world view's scene: tiles with locations, ground heights, scene objects and ground items
 * (SceneObjects, re-read once per server tick).
 */
final class AndroidScene extends SceneStub {
    private static final int SIZE = net.runelite.api.Constants.SCENE_SIZE, EXT = net.runelite.api.Constants.EXTENDED_SCENE_SIZE, MARGIN = (EXT - SIZE) / 2;   // the top level's
    final AndroidWorldView view;
    private Tile[][][] tiles;
    private int tilesBase = Integer.MIN_VALUE;

    final SceneObjects objects;

    AndroidScene(AndroidWorldView view) {
        this.view = view;
        objects = new SceneObjects(this);
    }

    @Override
    public synchronized net.runelite.api.Tile[][][] getTiles() {
        int base = view.getBaseX() << 16 | view.getBaseY();
        if (tiles == null || base != tilesBase) {
            int sx = view.getSizeX(), sy = view.getSizeY();
            Tile[][][] t = new Tile[4][sx][sy];
            for (int z = 0; z < 4; z++)
                for (int x = 0; x < sx; x++)
                    for (int y = 0; y < sy; y++) t[z][x][y] = new Tile(x, y, z);
            tiles = t;
            tilesBase = base;
            removedTiles.clear();
        } else if (!removedTiles.isEmpty() && Native.isClientThread()) {
            // A removed tile is null until the game builds it again (the scene's reload).
            for (java.util.Iterator<int[]> it = removedTiles.iterator(); it.hasNext(); ) {
                int[] r = it.next();
                if (!Native.sceneRemoveTile(view.getId(), r[0], r[1], r[2], false)) continue;
                tiles[r[0]][r[1]][r[2]] = new Tile(r[1], r[2], r[0]);
                it.remove();
            }
        }
        return tiles;
    }

    private final List<int[]> removedTiles = new java.util.ArrayList<>();  // {plane, x, y}

    /** As desktop: the game's tile leaves the scene (its slot emptied) and getTiles() has null there. */
    @Override public void removeTile(net.runelite.api.Tile tile) {
        if (tile == null) return;
        if (!Native.isClientThread()) { Host.invoke(() -> removeTile(tile)); return; }
        int z = tile.getPlane(), x = tile.getSceneLocation().getX(), y = tile.getSceneLocation().getY();
        synchronized (this) {
            getTiles();
            if (!Native.sceneRemoveTile(view.getId(), z, x, y, true)) return;
            tiles[z][x][y] = null;
            removedTiles.add(new int[] {z, x, y});
        }
    }

    /** As desktop: the scenery object leaves every tile it covers (scene only; collision stays). */
    @Override public void removeGameObject(net.runelite.api.GameObject o) {
        if (!(o instanceof AndroidTileObject.Game)) return;
        if (Native.isClientThread()) objects.removeGame((AndroidTileObject.Game) o);
        else Host.invoke(() -> objects.removeGame((AndroidTileObject.Game) o));
    }

    /** As the settings below: null in the margin. */
    @Override public net.runelite.api.Tile[][][] getExtendedTiles() {
        if (!view.isTopLevel()) return getTiles();
        net.runelite.api.Tile[][][] src = getTiles(), e = new net.runelite.api.Tile[4][EXT][EXT];
        for (int z = 0; z < 4; z++)
            for (int x = 0; x < SIZE; x++) System.arraycopy(src[z][x], 0, e[z][x + MARGIN], MARGIN, SIZE);
        return e;
    }
    @Override public int[][][] getTileHeights() { return view.getTileHeights(); }
    private byte[][][] extSettings, extSource;

    /**
     * RuneLite's extended scene: 184 x 184 with the 104-tile scene at offset 40 (Perspective indexes
     * it with that margin for the top-level view; a world entity's has no margin). Only the inner scene is known; the margin is 0.
     */
    @Override public synchronized byte[][][] getExtendedTileSettings() {
        byte[][][] src = view.getTileSettings();
        if (!view.isTopLevel()) return src;
        if (src != extSource || extSettings == null) {
            byte[][][] e = new byte[src.length][EXT][EXT];
            for (int z = 0; z < src.length; z++)
                for (int x = 0; x < src[z].length && x < SIZE; x++)
                    System.arraycopy(src[z][x], 0, e[z][x + MARGIN], MARGIN, Math.min(SIZE, src[z][x].length));
            extSettings = e;
            extSource = src;
        }
        return extSettings;
    }
    @Override public int[] getMapRegions() { return view.getMapRegions(); }

    // Roof removal: desktop's roofs, each a run of tiles the map marks as roofed with the ring around it, and the game's draw leaves out those
    // the mode asks for (native/src/roofs.cpp). The top level's alone: a world entity's scene keeps the mode and has no roofs. A scene has none until buildRoofs, which the plugin calls on PreMapLoad.
    private static final int ROOF = 4;
    private volatile int roofRemovalMode;
    private volatile int[][][] roofs = new int[4][EXT][EXT];
    @Override public void setRoofRemovalMode(int mode) {
        roofRemovalMode = mode;
        if (view.isTopLevel()) Native.setRoofRemovalMode(mode);
    }
    @Override public int getRoofRemovalMode() { return roofRemovalMode; }
    @Override public int[][][] getRoofs() { return roofs; }

    @Override public void buildRoofs() {
        if (!view.isTopLevel()) return;
        net.runelite.api.Tile[][][] tiles = getExtendedTiles();
        byte[][][] settings = getExtendedTileSettings();
        int[][][] out = new int[4][EXT][EXT];
        java.util.ArrayDeque<int[]> next = new java.util.ArrayDeque<>();
        int id = 0;
        for (int z = 3; z >= 0; z--)
            for (int y = 0; y < EXT; y++)
                for (int x = 0; x < EXT; x++) {
                    if (tiles[z][x][y] == null || out[z][x][y] != 0 || (settings[z][x][y] & ROOF) == 0) continue;
                    id++;
                    next.add(new int[] {x, y});
                    for (int[] at; (at = next.poll()) != null; ) {
                        int ax = at[0], ay = at[1];
                        if (out[z][ax][ay] != 0) continue;
                        if ((settings[z][ax][ay] & ROOF) != 0)
                            for (int nx = Math.max(0, ax - 1); nx <= Math.min(EXT - 1, ax + 1); nx++)
                                for (int ny = Math.max(0, ay - 1); ny <= Math.min(EXT - 1, ay + 1); ny++)
                                    if (out[z][nx][ny] == 0 && tiles[z][nx][ny] != null) next.add(new int[] {nx, ny});
                        out[z][ax][ay] = id;
                        for (int up = z + 1; up < 4 && out[up][ax][ay] == 0; up++) out[up][ax][ay] = id | up - z << 28;
                    }
                }
        roofs = out;
        int[] cells = new int[4 * SIZE * SIZE];
        int i = 0;
        for (int z = 0; z < 4; z++)
            for (int x = MARGIN; x < MARGIN + SIZE; x++)
                for (int y = MARGIN; y < MARGIN + SIZE; y++) {
                    int of = out[z][x][y];
                    // one of a plane below is hidden from there, by its number on that plane
                    cells[i++] = (of >> 28 == 0 ? of : 0) | ((settings[z][x][y] & ROOF) != 0 ? 1 << 30 : 0);
                }
        Native.setRoofs(cells);
    }
    @Override public int getBaseX() { return view.getBaseX(); }
    @Override public int getBaseY() { return view.getBaseY(); }
    @Override public int getWorldViewId() { return view.getId(); }
    @Override public boolean isInstance() { return view.isInstance(); }
    @Override public int[][][] getInstanceTemplateChunks() { return view.getInstanceTemplateChunks(); }

    // Terrain (game::scene_terrain): read on the client thread, the last value elsewhere; setters
    // write only on the client thread, as the host's other game writes.
    private int[] fields = new int[3];
    private int[] fields() {
        int[] f = Native.isClientThread() ? Native.sceneTerrain(view.getId(), 0, 0, 0, 0) : null;
        if (f != null) fields = f;
        return fields;
    }
    @Override public int getDrawDistance() { return fields()[0]; }
    @Override public void setDrawDistance(int d) { if (Native.isClientThread()) Native.sceneSet(view.getId(), 0, 0, 0, 0, 0, 0, d); }
    @Override public int getMinLevel() { return fields()[1]; }
    @Override public void setMinLevel(int l) { if (Native.isClientThread()) Native.sceneSet(view.getId(), 0, 0, 0, 0, 0, 1, l); }
    @Override public byte getOverrideHue() { return (byte) fields()[2]; }
    @Override public byte getOverrideSaturation() { return (byte) (fields()[2] >> 8); }
    @Override public byte getOverrideLuminance() { return (byte) (fields()[2] >> 16); }
    @Override public byte getOverrideAmount() { return (byte) (fields()[2] >> 24); }
    @Override public net.runelite.api.Model getSkybox() {
        return Native.isClientThread() ? AndroidModel.parse(Native.sceneTerrain(view.getId(), 6, 0, 0, 0)) : null;
    }

    // The loader's map arrays, [plane][x][y], re-read when the scene base changes: the top level's, as a world entity's are gone with its loader (null).
    private final Object[] terrain = new Object[3];
    private final int[] terrainBase = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
    private synchronized Object terrain(int which) {
        int base = view.getBaseX() << 16 | view.getBaseY();
        if (terrain[which] != null && terrainBase[which] == base || !Native.isClientThread()) return terrain[which];
        int[] a = Native.sceneTerrain(view.getId(), 3 + which, 0, 0, 0);
        if (a == null) return terrain[which];
        int planes = a[0], sx = a[1], sy = a[2], i = 3;
        Object out;
        if (which == 2) {
            byte[][][] b = new byte[planes][sx][sy];
            for (byte[][] p : b) for (byte[] col : p) for (int y = 0; y < sy; y++) col[y] = (byte) a[i++];
            out = b;
        } else {
            short[][][] s = new short[planes][sx][sy];
            for (short[][] p : s) for (short[] col : p) for (int y = 0; y < sy; y++) col[y] = (short) a[i++];
            out = s;
        }
        terrain[which] = out;
        terrainBase[which] = base;
        return out;
    }
    @Override public short[][][] getUnderlayIds() { return (short[][][]) terrain(0); }
    @Override public short[][][] getOverlayIds() { return (short[][][]) terrain(1); }
    @Override public byte[][][] getTileShapes() { return (byte[][][]) terrain(2); }

    /**
     * A tile's paint: a copy of the game's (re-read when the tile's paint changes); colour and
     * texture setters also write the game's. Buffer fields are the caller's (GPU uploaders).
     * Detached (ptr 0) when made by Client.createSceneTilePaint.
     */
    static final class TilePaint implements net.runelite.api.SceneTilePaint {
        final long ptr;
        private final int view, plane, x, y;
        final int[] c;  // sw, se, ne, nw, texture, rgb
        private final boolean flat;
        private int bufferOffset, uvBufferOffset, bufferLen;

        TilePaint(int view, long ptr, int plane, int x, int y, int sw, int se, int ne, int nw, int texture, int rgb, boolean flat) {
            this.view = view;
            this.ptr = ptr;
            this.plane = plane;
            this.x = x;
            this.y = y;
            this.c = new int[] {sw, se, ne, nw, texture, rgb};
            this.flat = flat;
        }

        private void set(int field, int v) {
            c[field] = v;
            if (ptr != 0 && Native.isClientThread()) Native.sceneSet(view, 1, plane, x, y, ptr, field, v);
        }
        @Override public int getSwColor() { return c[0]; }
        @Override public void setSwColor(int v) { set(0, v); }
        @Override public int getSeColor() { return c[1]; }
        @Override public void setSeColor(int v) { set(1, v); }
        @Override public int getNeColor() { return c[2]; }
        @Override public void setNeColor(int v) { set(2, v); }
        @Override public int getNwColor() { return c[3]; }
        @Override public void setNwColor(int v) { set(3, v); }
        @Override public int getTexture() { return c[4]; }
        @Override public void setTexture(int v) { set(4, v); }
        @Override public int getRBG() { return c[5]; }
        @Override public boolean isFlat() { return flat; }
        @Override public int getBufferOffset() { return bufferOffset; }
        @Override public void setBufferOffset(int v) { bufferOffset = v; }
        @Override public int getUvBufferOffset() { return uvBufferOffset; }
        @Override public void setUvBufferOffset(int v) { uvBufferOffset = v; }
        @Override public int getBufferLen() { return bufferLen; }
        @Override public void setBufferLen(int v) { bufferLen = v; }
    }

    /** A shaped tile's model, copied from the game's; buffer fields are the caller's. */
    static final class TileModel implements net.runelite.api.SceneTileModel {
        final long ptr;
        private final int shape, rotation, underlay, overlay;
        private final int[] vx, vy, vz, fa, fb, fc, ca, cb, cc, tex;
        private final boolean flat;
        private int bufferOffset, uvBufferOffset, bufferLen;

        TileModel(int[] m) {
            ptr = (m[0] & 0xffffffffL) | (long) m[1] << 32;
            shape = m[2];
            rotation = m[3];
            underlay = m[4] & 0xffffff;  // the game keeps ARGB; desktop's minimap colours are RGB
            overlay = m[5] & 0xffffff;
            int texture = m[6], mask = m[7], nv = m[8], nf = m[9], i = 10;
            vx = new int[nv]; vy = new int[nv]; vz = new int[nv];
            for (int v = 0; v < nv; v++) { vx[v] = m[i++]; vy[v] = m[i++]; vz[v] = m[i++]; }
            fa = new int[nf]; fb = new int[nf]; fc = new int[nf];
            for (int f = 0; f < nf; f++) { fa[f] = m[i++]; fb[f] = m[i++]; fc[f] = m[i++]; }
            ca = new int[nf]; cb = new int[nf]; cc = new int[nf];
            for (int f = 0; f < nf; f++) { ca[f] = m[i++]; cb[f] = m[i++]; cc[f] = m[i++]; }
            // As the desktop client: only overlay triangles carry the overlay's texture, none without one.
            tex = texture == -1 ? null : new int[nf];
            if (tex != null) for (int f = 0; f < nf; f++) tex[f] = (mask >>> f & 1) != 0 ? texture : -1;
            boolean level = true;
            for (int v = 1; v < nv; v++) level &= vy[v] == vy[0];
            flat = level;
        }

        @Override public int getModelUnderlay() { return underlay; }
        @Override public int getModelOverlay() { return overlay; }
        @Override public int getShape() { return shape; }
        @Override public int getRotation() { return rotation; }
        @Override public int[] getFaceX() { return fa; }
        @Override public int[] getFaceY() { return fb; }
        @Override public int[] getFaceZ() { return fc; }
        @Override public int[] getVertexX() { return vx; }
        @Override public int[] getVertexY() { return vy; }
        @Override public int[] getVertexZ() { return vz; }
        @Override public int[] getTriangleColorA() { return ca; }
        @Override public int[] getTriangleColorB() { return cb; }
        @Override public int[] getTriangleColorC() { return cc; }
        @Override public int[] getTriangleTextureId() { return tex; }
        @Override public boolean isFlat() { return flat; }
        @Override public int getBufferOffset() { return bufferOffset; }
        @Override public void setBufferOffset(int v) { bufferOffset = v; }
        @Override public int getUvBufferOffset() { return uvBufferOffset; }
        @Override public void setUvBufferOffset(int v) { uvBufferOffset = v; }
        @Override public int getBufferLen() { return bufferLen; }
        @Override public void setBufferLen(int v) { bufferLen = v; }
    }

    final class Tile extends TileStub {
        private final int x, y, z;

        Tile(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        @Override public WorldPoint getWorldLocation() { return new WorldPoint(view.getBaseX() + x, view.getBaseY() + y, z); }
        @Override public net.runelite.api.Point getSceneLocation() { return new net.runelite.api.Point(x, y); }
        @Override public LocalPoint getLocalLocation() { return LocalPoint.fromScene(x, y, view); }
        @Override public int getPlane() { return z; }
        @Override public int getRenderLevel() { return z; }
        private SceneObjects.Contents contents() { return objects.at(z, x, y); }
        @Override public List<net.runelite.api.TileItem> getGroundItems() {
            SceneObjects.Contents c = contents();
            return c != null && c.items != null ? Collections.unmodifiableList(c.items) : null;
        }
        @Override public net.runelite.api.GameObject[] getGameObjects() {
            SceneObjects.Contents c = contents();
            return c == null ? new net.runelite.api.GameObject[0] : c.games.toArray(new net.runelite.api.GameObject[0]);
        }
        @Override public net.runelite.api.WallObject getWallObject() {
            SceneObjects.Contents c = contents();
            return c != null ? c.wall : null;
        }
        @Override public net.runelite.api.GroundObject getGroundObject() {
            SceneObjects.Contents c = contents();
            return c != null ? c.ground : null;
        }
        /** Only null (remove) is supported: the game's scene can't take a host-made object. */
        @Override public void setGroundObject(net.runelite.api.GroundObject g) {
            if (g == null) {
                objects.removeGround(z, x, y);
                return;
            }
            if (g != getGroundObject()) throw new UnsupportedOperationException("Tile.setGroundObject(non-null)");
        }
        @Override public net.runelite.api.DecorativeObject getDecorativeObject() {
            SceneObjects.Contents c = contents();
            return c != null ? c.decorative : null;
        }
        @Override public net.runelite.api.ItemLayer getItemLayer() {
            SceneObjects.Contents c = contents();
            return c != null ? c.itemLayer : null;
        }
        @Override public net.runelite.api.Tile getBridge() { return null; }

        // The same wrapper while the game's paint/model stays; off the client thread the last one.
        private TilePaint paint;
        private TileModel model;
        @Override public net.runelite.api.SceneTilePaint getSceneTilePaint() {
            if (!Native.isClientThread()) return paint;
            int[] p = Native.sceneTerrain(view.getId(), 1, z, x, y);
            long ptr = p == null ? 0 : (p[0] & 0xffffffffL) | (long) p[1] << 32;
            if (ptr == 0) paint = null;
            else if (paint == null || paint.ptr != ptr) paint = new TilePaint(view.getId(), ptr, z, x, y, p[2], p[3], p[4], p[5], p[6], p[7] & 0xffffff, p[8] != 0);
            else { System.arraycopy(p, 2, paint.c, 0, 6); paint.c[5] &= 0xffffff; }  // same address after a same-base rebuild: fresh values
            return paint;
        }
        @Override public net.runelite.api.SceneTileModel getSceneTileModel() {
            if (!Native.isClientThread()) return model;
            int[] m = Native.sceneTerrain(view.getId(), 2, z, x, y);
            long ptr = m == null ? 0 : (m[0] & 0xffffffffL) | (long) m[1] << 32;
            if (ptr == 0) model = null;
            else if (model == null || model.ptr != ptr) model = new TileModel(m);
            return model;
        }
        /** Only the tile's own paint/model (a no-op): the game's tile owns and frees them. */
        @Override public void setSceneTilePaint(net.runelite.api.SceneTilePaint p) {
            if (p != getSceneTilePaint()) throw new UnsupportedOperationException("Tile.setSceneTilePaint(another paint)");
        }
        @Override public void setSceneTileModel(net.runelite.api.SceneTileModel m) {
            if (m != getSceneTileModel()) throw new UnsupportedOperationException("Tile.setSceneTileModel(another model)");
        }
    }
}
