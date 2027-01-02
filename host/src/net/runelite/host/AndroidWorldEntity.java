package net.runelite.host;

import net.runelite.api.Client;
import net.runelite.api.FloatProjection;
import net.runelite.api.Perspective;
import net.runelite.api.Point;
import net.runelite.api.Projection;
import net.runelite.api.WorldEntityConfig;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;

/** A world entity (a boat) of the top-level world view, as of the last client cycle (WorldEntities; the fields are game::world_entities'). */
final class AndroidWorldEntity implements net.runelite.api.WorldEntity, WorldEntityConfig {
    static final int INTS = 29;
    final long address;
    final View view;
    private volatile int[] row;
    long loaded;   // the scene WorldViewLoaded was posted for

    AndroidWorldEntity(int[] row, NpcCache npcs, PlayerCache players) {
        address = address(row);
        this.row = row;
        view = new View(npcs, players);
    }

    static long address(int[] row) { return (row[0] & 0xffffffffL) | (long) row[1] << 32; }
    static int index(int[] row) { return row[4]; }

    void update(int[] row) { this.row = row; }
    int index() { return index(row); }
    /** The scene of its view once it has tiles, else 0. */
    long built() {
        int[] r = row;
        return r[28] != 0 ? (r[2] & 0xffffffffL) | (long) r[3] << 32 : 0;
    }

    @Override public WorldView getWorldView() { return view; }
    @Override public LocalPoint getLocalLocation() { return top(row[9], row[10]); }
    @Override public LocalPoint getCameraFocus() { return getLocalLocation(); }
    @Override public int getOrientation() { return row[8]; }
    @Override public LocalPoint getTargetLocation() { return top(row[12], row[13]); }
    @Override public int getTargetOrientation() { return row[11]; }
    @Override public boolean isHiddenForOverlap() { return row[7] != 0; }
    @Override public int getOwnerType() { return row[6]; }
    @Override public WorldEntityConfig getConfig() { return this; }
    private static LocalPoint top(int x, int y) { return new LocalPoint(x, y, WorldView.TOPLEVEL); }

    @Override public int getId() { return row[14]; }
    @Override public int getCategory() { return row[15]; }
    @Override public int getBoundsX() { return row[16]; }
    @Override public int getBoundsY() { return row[17]; }
    @Override public int getBoundsWidth() { return row[18]; }
    @Override public int getBoundsHeight() { return row[19]; }

    /** Of a local x and y of its view to the top level's: {xx, xy, x, yx, yy, y}, in the game's own steps (game::world_entities). */
    private static float[] turn(int[] r) {
        float half = r[8] * 0.0015339808f, s = (float) Math.sin(half), c = (float) Math.cos(half);
        float cos = 1 - 2 * s * s, sin = 2 * s * c;
        return new float[] {cos, sin, r[9] - cos * r[20] - sin * r[21], -sin, cos, r[10] + sin * r[20] - cos * r[21]};
    }

    @Override public LocalPoint transformToMainWorld(LocalPoint p) {
        int[] r = row;
        float[] t = turn(r);
        float dx = p.getX() - r[20], dy = p.getY() - r[21];
        return top((int) (t[0] * dx + t[1] * dy + r[9]), (int) (t[3] * dx + t[4] * dy + r[10]));
    }

    @Override public String toString() { return "WorldEntity[" + index() + " config " + getId() + " at " + getLocalLocation() + "]"; }

    /** Its own world view: a scene of zones copied from elsewhere on the map, drawn where the entity is. */
    final class View extends AndroidWorldView {
        private View(NpcCache npcs, PlayerCache players) { super(npcs, players); }

        @Override public int getId() { return row[5]; }
        @Override public boolean isTopLevel() { return false; }
        @Override public int getBaseX() { return row[22]; }
        @Override public int getBaseY() { return row[23]; }
        @Override public int getSizeX() { return row[24]; }
        @Override public int getSizeY() { return row[25]; }
        @Override public int getPlane() { return row[26]; }
        @Override public int getYellowClickAction() { return row[27]; }

        /** The ground of the top level under the entity: the view's heights count from there, as Perspective has it. */
        private int ground() {
            AndroidWorldView top = Host.worldView();
            return top.getTileHeight(row[9], row[10], top.getPlane());
        }

        @Override Point canvas(Client c, int localX, int localY, int height) {
            float[] t = turn(row);
            return Perspective.localToCanvas(c, Math.round(t[0] * localX + t[1] * localY + t[2]), Math.round(t[3] * localX + t[4] * localY + t[5]), height + ground());
        }

        @Override public Projection getMainWorldProjection() { return toMain; }
        private final FloatProjection toMain = new Matrix() {
            @Override public float[] getProjection() {
                float[] t = turn(row);
                return new float[] {t[0], 0, t[3], 0, 0, 1, 0, 0, t[1], 0, t[4], 0, t[2], 0, t[5], 1};
            }
        };

        @Override public Projection getCanvasProjection() { return toCanvas; }
        private final FloatProjection toCanvas = new Matrix() {
            @Override public float[] getProjection() {
                float[] a = AndroidRender.PROJECTION.getProjection(), b = toMain.getProjection(), m = new float[16];
                for (int col = 0; col < 4; col++)
                    for (int r = 0; r < 4; r++)
                        for (int k = 0; k < 4; k++) m[4 * col + r] += a[4 * k + r] * b[4 * col + k];
                return m;
            }
        };

        /** The game makes projectiles of the top level alone. */
        @Override public net.runelite.api.Projectile createProjectile(int id, int plane, int startX, int startY, int startZ, int startCycle, int endCycle,
                int slope, int startHeight, int endHeight, net.runelite.api.Actor target, int targetX, int targetY) {
            throw new UnsupportedOperationException("WorldView.createProjectile of a world entity's view");
        }
    }

    /** A column-major 4x4 matrix over (local x, height, local y, 1). */
    private abstract static class Matrix implements FloatProjection {
        @Override public float[] project(float x, float y, float z) { return project(x, y, z, new float[3]); }
        @Override public float[] project(float x, float y, float z, float[] out) {
            if (out == null || out.length < 3) out = new float[3];
            float[] m = getProjection();
            for (int r = 0; r < 3; r++) out[r] = m[r] * x + m[4 + r] * y + m[8 + r] * z + m[12 + r];
            return out;
        }
    }
}
