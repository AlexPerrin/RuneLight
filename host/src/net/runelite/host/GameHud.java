package net.runelite.host;

import android.graphics.Rect;
import java.awt.Dimension;
import java.util.ArrayList;
import java.util.List;

/**
 * Where the game's own interface on the play screen is, read from its components: its columns of stones, the minimap's block, an open side
 * panel, the chat's tabs. The RL menu with its stones stands beside it, and the developer tools tap the scene clear of it.
 */
final class GameHud {
    private GameHud() {}

    /** Android root (601) children that are opaque panels: side tab stones, minimap block, side panel (inventory etc.), and the left button
     *  column (41: logout / chat toggle / chat buttons, 40: the button below them). */
    static final int ROOT = 601;
    static final int[] PANELS = {50, 36, 111, 41, 40};

    /** As shares of the canvas, which fills the window: x0, y0, x1, y1 each. */
    private static volatile float[][] shares = new float[0][];
    private static int cycles;

    /** Game thread, each cycle: every 25th reads it again and has the menu placed anew if it changed. */
    static void onCycle() {
        if (cycles++ % 25 != 0) return;
        Dimension c = OverlayRenderer.canvasSize();
        if (c.width <= 0) return;
        List<Rect> now = new ArrayList<>();
        if (Native.rootInterface() == ROOT && Native.gameState() == 30) {
            now.addAll(components(c));
            for (AndroidWidget b : buttons(c)) now.add(rect(b));   // one takes touches beyond the graphic it shows
        }
        float[][] to = new float[now.size()][];
        for (int i = 0; i < to.length; i++) {
            Rect r = now.get(i);
            to[i] = new float[] {r.left / (float) c.width, r.top / (float) c.height, r.right / (float) c.width, r.bottom / (float) c.height};
        }
        if (java.util.Arrays.deepEquals(to, shares)) return;
        shares = to;
        Sidebar.refresh();
    }

    /** The groups of the play screen: the root and those laid on it (IF_OPENSUB mode 1), not the windows opened over it. */
    static List<Integer> groups() {
        List<Integer> out = new ArrayList<>();
        int root = Native.rootInterface();
        if (root < 0) return out;
        out.add(root);
        int[] subs = Native.subInterfaces();
        for (int i = 0; i + 2 < subs.length; i += 3) if (subs[i + 2] != 0) out.add(subs[i + 1]);
        return out;
    }

    /** Game thread: the panels above, and every small graphic (the stones, orbs and frames are sprite components). Large ones are left out:
     *  some interfaces lay translucent sprites over the whole screen. */
    static List<Rect> components(Dimension canvas) {
        List<Rect> out = new ArrayList<>();
        if (canvas == null) return out;
        if (Native.rootInterface() == ROOT) for (int child : PANELS) {
            AndroidWidget w = new AndroidWidget(ROOT << 16 | child);
            if (w.rawGeo() != null && !w.isHidden() && w.getWidth() > 0) out.add(rect(w));
        }
        int most = canvas.width * canvas.height / 12;
        for (int group : groups()) for (int child = 0; child < 1024; child++) {
            int id = group << 16 | child;
            if (!Native.widgetExists(id)) break;
            AndroidWidget w = new AndroidWidget(id);
            if (w.getType() != 5 || w.getSpriteId() < 0 || w.getWidth() <= 0 || w.getWidth() * w.getHeight() > most || w.isHidden()) continue;
            out.add(rect(w));
        }
        return out;
    }

    private static int readAt = Integer.MIN_VALUE;
    private static List<Rect> read = new ArrayList<>();

    /** Game thread: whether that point of the canvas lies on it, or on a window opened over it (IF_OPENSUB mode 0), as of half a second ago at most. */
    static boolean covers(int x, int y) {
        int cycle = Native.gameCycle();
        if (readAt == Integer.MIN_VALUE || cycle < readAt || cycle - readAt >= 25) {
            readAt = cycle;
            read = components(OverlayRenderer.canvasSize());
            int[] subs = Native.subInterfaces();
            for (int i = 0; i + 2 < subs.length; i += 3) if (subs[i + 2] == 0) for (int child = 0; child < 1024; child++) {
                int id = subs[i + 1] << 16 | child;
                if (!Native.widgetExists(id)) break;
                AndroidWidget w = new AndroidWidget(id);
                int t = w.getType();
                // its root has the window's extent (the quest scroll's background is a child made by script); then graphics and fills
                if ((child == 0 || t == 5 || t == 3 && w.isFilled()) && w.getWidth() > 0 && !w.isHidden()) read.add(rect(w));
            }
        }
        for (Rect r : read) if (r.contains(x, y)) return true;
        return false;
    }

    /** Game thread: the game's buttons, what of its play screen does something when tapped, but for its lines of text. */
    static List<AndroidWidget> buttons(Dimension canvas) {
        List<AndroidWidget> out = new ArrayList<>();
        for (int group : groups()) for (int child = 0; child < 1024 && Native.widgetExists(group << 16 | child); child++) {
            AndroidWidget b = new AndroidWidget(group << 16 | child);
            if (b.getType() != 4 && !b.isHidden() && b.getWidth() > 0 && b.getWidth() * b.getHeight() <= canvas.width * canvas.height / 12 && acts(b)) out.add(b);
        }
        return out;
    }

    private static boolean acts(AndroidWidget w) {
        String[] ops = w.getActions();
        if (ops != null) for (String op : ops) if (op != null && !op.isEmpty()) return true;
        return false;
    }

    static Rect rect(AndroidWidget w) {
        java.awt.Rectangle b = w.getBounds();
        return new Rect(b.x, b.y, b.x + b.width, b.y + b.height);
    }

    /** What of it lies in a window of that size. */
    private static List<Rect> in(int w, int h) {
        List<Rect> out = new ArrayList<>();
        for (float[] s : shares) {
            Rect r = new Rect((int) Math.floor(s[0] * w), (int) Math.floor(s[1] * h), (int) Math.ceil(s[2] * w), (int) Math.ceil(s[3] * h));
            if (r.intersect(0, 0, w, h)) out.add(r);
        }
        return out;
    }

    /** The place of that size in `room` nearest to (x, y) that is clear of all of it; (x, y) itself where there is none. */
    static Rect nearest(int w, int h, Rect room, int width, int height, int x, int y) {
        List<Rect> held = in(w, h);
        List<Integer> xs = new ArrayList<>(), ys = new ArrayList<>();
        xs.add(x); ys.add(y);
        for (Rect r : held) { xs.add(r.right); xs.add(r.left - width); ys.add(r.bottom); ys.add(r.top - height); }
        Rect best = null;
        for (int a : xs) for (int b : ys) {
            Rect at = new Rect(a, b, a + width, b + height);
            if (!room.contains(at) || best != null && far(at, x, y) >= far(best, x, y)) continue;
            boolean clear = true;
            for (Rect r : held) if (Rect.intersects(r, at)) { clear = false; break; }
            if (clear) best = at;
        }
        return best != null ? best : new Rect(x, y, x + width, y + height);
    }

    private static long far(Rect r, int x, int y) { return Math.abs((long) r.left - x) + Math.abs((long) r.top - y); }

    /** The first column from the left of that width with that height clear of all of it, as high as it goes; null where there is none. */
    static Rect column(int w, int h, Rect room, int width, int height) {
        List<Rect> held = in(w, h);
        java.util.TreeSet<Integer> xs = new java.util.TreeSet<>();
        xs.add(room.left);
        for (Rect r : held) if (r.right > room.left) xs.add(r.right);
        for (int x : xs) {
            if (x + width > room.right) break;
            List<Rect> over = new ArrayList<>();
            for (Rect r : held) if (r.left < x + width && r.right > x) over.add(r);
            over.sort((a, b) -> a.top - b.top);
            over.add(new Rect(x, room.bottom, x + width, room.bottom));
            int from = room.top;
            Rect best = null;
            for (Rect r : over) {
                int to = Math.min(r.top, room.bottom);
                if (to - from >= (best == null ? height : best.height() + 1)) best = new Rect(x, from, x + width, to);
                from = Math.max(from, r.bottom);
            }
            if (best != null) return best;
        }
        return null;
    }
}
