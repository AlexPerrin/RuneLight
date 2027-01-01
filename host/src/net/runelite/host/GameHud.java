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
    /** The canvas they were read for, and Native.interfacePrint of what was read. */
    private static Dimension readFor;
    private static long readOf;

    /** What Native.shownComponents gives of each component. */
    private static final int CHILD = 0, TYPE = 1, IS = 2, X = 3, Y = 4, WIDTH = 5, HEIGHT = 6, INTS = 7;
    private static final int SPRITE = 1, FILLED = 2, ACTS = 4;

    /** Game thread, each cycle: reads it again when the game's interface changed, and has the menu placed anew if it then stands elsewhere. */
    static void onCycle() {
        Dimension c = OverlayRenderer.canvasSize();
        if (c.width <= 0) return;
        long print = Native.interfacePrint();
        if (print == readOf && c.equals(readFor)) return;
        readFor = c;
        readOf = print;
        List<Rect> now = new ArrayList<>();
        if (Native.rootInterface() == ROOT && Native.gameState() == 30) for (int group : groups()) {
            int[] s = Native.shownComponents(group);
            for (int at = 0; at < s.length; at += INTS)   // a button takes touches beyond the graphic it shows
                if (group == ROOT && panel(s[at + CHILD]) || graphic(s, at, c) || button(s, at, c)) now.add(rect(s, at));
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

    private static boolean panel(int child) {
        for (int p : PANELS) if (p == child) return true;
        return false;
    }

    /** The stones, orbs and frames are sprite components. Large ones are left out: some interfaces lay translucent sprites over the whole screen. */
    private static boolean graphic(int[] s, int at, Dimension canvas) { return s[at + TYPE] == 5 && (s[at + IS] & SPRITE) != 0 && small(s, at, canvas); }

    /** What does something when tapped, but for the game's lines of text. */
    private static boolean button(int[] s, int at, Dimension canvas) { return s[at + TYPE] != 4 && (s[at + IS] & ACTS) != 0 && small(s, at, canvas); }

    private static boolean small(int[] s, int at, Dimension canvas) { return s[at + WIDTH] * s[at + HEIGHT] <= canvas.width * canvas.height / 12; }

    private static Rect rect(int[] s, int at) { return new Rect(s[at + X], s[at + Y], s[at + X] + s[at + WIDTH], s[at + Y] + s[at + HEIGHT]); }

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

    private static int readAt = Integer.MIN_VALUE;
    private static List<Rect> read = new ArrayList<>();

    /** Game thread: whether that point of the canvas lies on it, or on a window opened over it (IF_OPENSUB mode 0), as of half a second ago at most. */
    static boolean covers(int x, int y) {
        int cycle = Native.gameCycle();
        if (readAt == Integer.MIN_VALUE || cycle < readAt || cycle - readAt >= 25) {
            readAt = cycle;
            read = new ArrayList<>();
            Dimension canvas = OverlayRenderer.canvasSize();
            for (int group : groups()) {
                int[] s = Native.shownComponents(group);
                for (int at = 0; at < s.length; at += INTS) if (group == ROOT && panel(s[at + CHILD]) || graphic(s, at, canvas)) read.add(rect(s, at));
            }
            int[] subs = Native.subInterfaces();
            for (int i = 0; i + 2 < subs.length; i += 3) if (subs[i + 2] == 0) {
                int[] s = Native.shownComponents(subs[i + 1]);
                // its root has the window's extent (the quest scroll's background is a child made by script); then graphics and fills
                for (int at = 0; at < s.length; at += INTS) if (s[at + CHILD] == 0 || s[at + TYPE] == 5 || s[at + TYPE] == 3 && (s[at + IS] & FILLED) != 0) read.add(rect(s, at));
            }
        }
        for (Rect r : read) if (r.contains(x, y)) return true;
        return false;
    }

    /** Game thread: the game's buttons. */
    static List<AndroidWidget> buttons(Dimension canvas) {
        List<AndroidWidget> out = new ArrayList<>();
        for (int group : groups()) {
            int[] s = Native.shownComponents(group);
            for (int at = 0; at < s.length; at += INTS) if (button(s, at, canvas)) out.add(new AndroidWidget(group << 16 | s[at + CHILD]));
        }
        return out;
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
