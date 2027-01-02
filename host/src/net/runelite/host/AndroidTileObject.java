package net.runelite.host;

import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.Shape;

import net.runelite.api.Perspective;
import net.runelite.api.Point;
import net.runelite.api.Renderable;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;

/**
 * A scene object read from the game's scene (game::scene_objects). Positions are kept in world
 * coordinates so an object survives scene base changes; scene/local positions are derived from
 * the current base. Hulls and click boxes come from the object's model (Native.objectModel),
 * else boxes over the footprint. Renderables are given only for animated locs (AndroidDynamicObject); a static
 * model's slot reads null.
 */
abstract class AndroidTileObject implements net.runelite.api.TileObject {
    final AndroidWorldView view;
    final int worldX, worldY, plane, id, sizeX, sizeY;
    final long tag;

    AndroidTileObject(AndroidWorldView view, int worldX, int worldY, int plane, int id, long tag, int sizeX, int sizeY) {
        this.view = view;
        this.worldX = worldX;
        this.worldY = worldY;
        this.plane = plane;
        this.id = id;
        this.tag = tag;
        this.sizeX = sizeX;
        this.sizeY = sizeY;
    }

    /** Box height in local units used for the click box / hull. */
    abstract int boxHeight();

    int sceneX() { return worldX - view.getBaseX(); }
    int sceneY() { return worldY - view.getBaseY(); }

    @Override public long getHash() { return tag; }
    @Override public int getX() { return sceneX() * 128 + sizeX * 64; }
    @Override public int getY() { return sceneY() * 128 + sizeY * 64; }
    @Override public int getZ() {
        return net.runelite.api.Perspective.getTileHeight(Host.client(), new net.runelite.api.coords.LocalPoint(getX(), getY(), view.getId()), plane);
    }
    @Override public int getPlane() { return plane; }
    @Override public WorldView getWorldView() { return view; }
    @Override public int getId() { return id; }
    @Override public WorldPoint getWorldLocation() { return new WorldPoint(worldX, worldY, plane); }
    @Override public LocalPoint getLocalLocation() { return new LocalPoint(getX(), getY(), view.getId()); }

    @Override public Point getCanvasLocation() { return getCanvasLocation(0); }
    @Override public Point getCanvasLocation(int zOffset) {
        return Host.client() == null ? null : Perspective.localToCanvas(Host.client(), getLocalLocation(), plane, zOffset);
    }
    @Override public Polygon getCanvasTilePoly() {
        return Host.client() == null ? null
                : Perspective.getCanvasTileAreaPoly(Host.client(), getLocalLocation(), sizeX, sizeY, plane, 0);
    }
    @Override public Point getCanvasTextLocation(Graphics2D g, String text, int zOffset) {
        return Host.client() == null ? null : Perspective.getCanvasTextLocation(Host.client(), g, getLocalLocation(), text, zOffset);
    }
    /** Minimap geometry isn't mapped yet. */
    @Override public Point getMinimapLocation() {
        net.runelite.api.Client c = Host.client();
        return c == null ? null : net.runelite.api.Perspective.localToMinimap(c, getLocalLocation());
    }
    @Override public Shape getClickbox() {
        if (layer() <= 3 && Hulls.modelHulls()) {
            Shape s = Hulls.objectModel(view, Native.objectModel(view.getId(), plane, sceneX(), sceneY(), layer(), tag));
            if (s != null) return s;
        }
        int h = boxHeight();
        if (h <= 0) return getCanvasTilePoly();
        return Hulls.box(view, getX(), getY(), sizeX * 64 - 8, sizeY * 64 - 8, plane, 0, h);
    }
    @Override public String getOpOverride(int op) { return null; }
    @Override public boolean isOpShown(int op) { return true; }

    public Shape getConvexHull() { return getClickbox(); }
    public Shape getConvexHull2() { return null; }
    public int getConfig() { return (int) (tag >>> 14 & 0x3f); }

    /** Same object (by world position, plane, id and layer). */
    long key() {
        return (long) plane << 62 | (long) layer() << 60 | (long) worldX << 44 | (long) worldY << 28 | (id & 0xfffffff);
    }

    abstract int layer();

    /** Game thread: the animated loc in renderable slot `slot` (Native.dynamicObject), fields or model; else null. */
    int[] read(int slot, boolean mesh) {
        return Native.isClientThread() ? Native.dynamicObject(view.getId(), plane, sceneX(), sceneY(), layer(), tag, slot, mesh) : null;
    }

    @Override public String toString() {
        return getClass().getSimpleName() + "[" + id + " at " + worldX + "," + worldY + "," + plane + "]";
    }

    static AndroidTileObject create(AndroidWorldView view, int layer, int worldX, int worldY, int plane, int id, long tag, int sx, int sy) {
        switch (layer) {
            case 0: return new Wall(view, worldX, worldY, plane, id, tag);
            case 1: return new Decorative(view, worldX, worldY, plane, id, tag);
            case 2: return new Game(view, worldX, worldY, plane, id, tag, sx, sy);
            case 3: return new Ground(view, worldX, worldY, plane, id, tag);
            default: return null;
        }
    }

    static final class Game extends AndroidTileObject implements net.runelite.api.GameObject {
        Game(AndroidWorldView view, int wx, int wy, int plane, int id, long tag, int sx, int sy) { super(view, wx, wy, plane, id, tag, sx, sy); }
        @Override int layer() { return 2; }
        @Override int boxHeight() { return 160; }
        @Override public int sizeX() { return sizeX; }
        @Override public int sizeY() { return sizeY; }
        @Override public Point getSceneMinLocation() { return new Point(sceneX(), sceneY()); }
        @Override public Point getSceneMaxLocation() { return new Point(sceneX() + sizeX - 1, sceneY() + sizeY - 1); }
        @Override public int getOrientation() { return 0; }
        @Override public Renderable getRenderable() { return AndroidDynamicObject.of(this, 0); }
        @Override public int getModelOrientation() { return 0; }
    }

    static final class Wall extends AndroidTileObject implements net.runelite.api.WallObject {
        Wall(AndroidWorldView view, int wx, int wy, int plane, int id, long tag) { super(view, wx, wy, plane, id, tag, 1, 1); }
        @Override int layer() { return 0; }
        @Override int boxHeight() { return 240; }
        @Override public int getOrientationA() { return 0; }
        @Override public int getOrientationB() { return 0; }
        @Override public Renderable getRenderable1() { return AndroidDynamicObject.of(this, 0); }
        @Override public Renderable getRenderable2() { return AndroidDynamicObject.of(this, 1); }
    }

    static final class Decorative extends AndroidTileObject implements net.runelite.api.DecorativeObject {
        Decorative(AndroidWorldView view, int wx, int wy, int plane, int id, long tag) { super(view, wx, wy, plane, id, tag, 1, 1); }
        @Override int layer() { return 1; }
        @Override int boxHeight() { return 120; }
        @Override public Renderable getRenderable() { return AndroidDynamicObject.of(this, 0); }
        @Override public Renderable getRenderable2() { return AndroidDynamicObject.of(this, 1); }
        @Override public int getXOffset() { return 0; }
        @Override public int getYOffset() { return 0; }
        @Override public int getXOffset2() { return 0; }
        @Override public int getYOffset2() { return 0; }
    }

    /** The item pile on a tile (one per tile with ground items); renderables aren't read. */
    static final class Items extends AndroidTileObject implements net.runelite.api.ItemLayer {
        Items(AndroidWorldView view, int wx, int wy, int plane) { super(view, wx, wy, plane, -1, 0, 1, 1); }
        @Override int layer() { return 4; }
        @Override int boxHeight() { return 0; }
        private int[] model() { return Native.objectModel(view.getId(), plane, sceneX(), sceneY(), layer(), 0); }
        /** How far above the ground the pile is drawn (on a table), as RuneLite's ItemLayer height. */
        @Override public int getHeight() {
            int[] m = model();
            return m != null ? m[4] : 0;
        }
        /** Hull of the pile's models where they are drawn; null when none projects. */
        Shape hull() { return Hulls.objectModel(view, model()); }
        @Override public Renderable getBottom() { return null; }
        @Override public Renderable getMiddle() { return null; }
        @Override public Renderable getTop() { return null; }
    }

    static final class Ground extends AndroidTileObject implements net.runelite.api.GroundObject {
        Ground(AndroidWorldView view, int wx, int wy, int plane, int id, long tag) { super(view, wx, wy, plane, id, tag, 1, 1); }
        @Override int layer() { return 3; }
        @Override int boxHeight() { return 0; }
        @Override public Renderable getRenderable() { return AndroidDynamicObject.of(this, 0); }
    }
}
