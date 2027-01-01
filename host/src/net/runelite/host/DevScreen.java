package net.runelite.host;

import android.graphics.Insets;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.DisplayCutout;
import android.view.RoundedCorner;
import android.view.View;
import android.view.WindowInsets;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.FutureTask;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.OverlayPosition;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The developer tools' screen_shape: gives the game's window the insets of a phone of another shape, by Android's own dispatch, and says
 * what of ours then lies under a corner, a cutout or a gesture edge. Measured against the insets themselves, not against SafeArea.
 */
final class DevScreen {
    private DevScreen() {}

    private static final OverlayPosition[] ANCHORED = {OverlayPosition.TOP_LEFT, OverlayPosition.TOP_CENTER, OverlayPosition.TOP_RIGHT,
        OverlayPosition.CANVAS_TOP_RIGHT, OverlayPosition.ABOVE_CHATBOX_RIGHT, OverlayPosition.BOTTOM_LEFT, OverlayPosition.BOTTOM_RIGHT,
        OverlayPosition.DETACHED};

    /** A panel such as a plugin's, in the place RuneLite anchors it at. */
    private static final class Panel extends Overlay {
        volatile int drawn;

        Panel(OverlayPosition at) {
            setPosition(at);
            setLayer(OverlayLayer.ABOVE_WIDGETS);
        }

        @Override public Dimension render(Graphics2D g) {
            g.setColor(new Color(70, 61, 50, 156));
            g.fillRect(0, 0, 90, 40);
            drawn++;
            return new Dimension(90, 40);
        }
    }

    /** Pixels of the window; 0: as the phone itself has it. Any thread but the game's and the main one. */
    static String shape(int corner, int cutoutLeft, int cutoutRight, int gesture, boolean menu) throws Exception {
        OverlayManager overlays = Host.overlayManager();
        final View window = Sidebar.currentActivity().getWindow().getDecorView();
        final int w = window.getWidth(), h = window.getHeight();
        FutureTask<WindowInsets> dispatch = new FutureTask<>(() -> {
            WindowInsets in = window.getRootWindowInsets();
            if (corner + cutoutLeft + cutoutRight + gesture > 0) {
                WindowInsets.Builder b = new WindowInsets.Builder(in);
                int far = w - corner, low = h - corner;
                if (corner > 0) b.setRoundedCorner(RoundedCorner.POSITION_TOP_LEFT, new RoundedCorner(RoundedCorner.POSITION_TOP_LEFT, corner, corner, corner))
                    .setRoundedCorner(RoundedCorner.POSITION_TOP_RIGHT, new RoundedCorner(RoundedCorner.POSITION_TOP_RIGHT, corner, far, corner))
                    .setRoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT, new RoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT, corner, far, low))
                    .setRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT, new RoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT, corner, corner, low));
                if (cutoutLeft + cutoutRight > 0) b.setDisplayCutout(new DisplayCutout(Insets.of(cutoutLeft, 0, cutoutRight, 0),
                    cutoutLeft > 0 ? new Rect(0, h / 3, cutoutLeft, h * 2 / 3) : null, null, cutoutRight > 0 ? new Rect(w - cutoutRight, h / 3, w, h * 2 / 3) : null, null));
                if (gesture > 0) b.setSystemGestureInsets(Insets.of(gesture, gesture, gesture, gesture));
                in = b.build();
            }
            window.dispatchApplyWindowInsets(in);
            return in;
        });
        new Handler(Looper.getMainLooper()).post(dispatch);
        WindowInsets in = dispatch.get();

        Map<String, double[]> placed = new LinkedHashMap<>();
        List<Panel> panels = new ArrayList<>();
        for (OverlayPosition at : ANCHORED) panels.add(new Panel(at));
        Dimension canvas = OverlayRenderer.canvasSize();
        try {
            for (Panel p : panels) overlays.add(p);
            Native.sidebarSetOpen(menu);
            Native.pluginMenu(new String[] {"Mark Tile", "Walk here"}, canvas.width - 60, canvas.height - 20, 120, canvas.height);
            // the second frame drawn from here on: one may have begun before; a panel at the right stands by its size of the frame before
            float from = Native.overlayRects()[12];
            long end = SystemClock.uptimeMillis() + 20000;
            while (Native.overlayRects()[12] < from + 3 || panels.stream().anyMatch(p -> p.drawn < 3)) {
                if (SystemClock.uptimeMillis() > end) throw new IllegalStateException("nothing is drawn: not in the game?");
                SystemClock.sleep(20);
            }
            float[] r = Native.overlayRects();
            int[] surface = Native.screenSize();
            String[] ours = {"RL and Shift", "menu", "plugin entries"};
            for (int i = 0; i < 3; i++) if (r[i * 4 + 2] > r[i * 4])
                placed.put(ours[i], scaled(r[i * 4], r[i * 4 + 1], r[i * 4 + 2], r[i * 4 + 3], w / (double) surface[0], h / (double) surface[1]));
            for (Panel p : panels) {
                Rectangle b = p.getBounds();
                placed.put(p.getPosition().name(), scaled(b.x, b.y, b.x + b.width, b.y + b.height, w / (double) canvas.width, h / (double) canvas.height));
            }
        } finally {
            for (Panel p : panels) overlays.remove(p);
            Native.pluginMenu(null, 0, 0, 0, 0);
        }

        JSONObject said = new JSONObject(), rects = new JSONObject(), safe = new JSONObject();
        JSONArray under = new JSONArray();
        for (Map.Entry<String, double[]> e : placed.entrySet()) {
            double[] b = e.getValue();
            rects.put(e.getKey(), Math.round(b[0]) + "," + Math.round(b[1]) + " to " + Math.round(b[2]) + "," + Math.round(b[3]));
            String what = covers(in, b, w, h);
            if (!what.isEmpty()) under.put(e.getKey() + " under " + what);
        }
        Rectangle s = SafeArea.of(new Dimension(w, h));
        safe.put("left", s.x).put("top", s.y).put("right", w - s.x - s.width).put("bottom", h - s.y - s.height);
        return said.put("window", w + "x" + h).put("safe", safe).put("menu", Native.sidebarOpen()).put("placed", placed.size())
            .put("covered", under.length()).put("under", under).put("rects", rects).toString();
    }

    private static double[] scaled(double x0, double y0, double x1, double y1, double sx, double sy) {
        return new double[] {x0 * sx, y0 * sy, x1 * sx, y1 * sy};
    }

    /** What of the screen's shape lies over that rectangle, '' when nothing does; half a pixel is the rounding of the surface's scale. */
    private static String covers(WindowInsets in, double[] b, int w, int h) {
        DisplayCutout c = in.getDisplayCutout();
        if (c != null && outside(b, c.getSafeInsetLeft(), c.getSafeInsetTop(), w - c.getSafeInsetRight(), h - c.getSafeInsetBottom())) return "the cutout";
        Insets g = in.getSystemGestureInsets();
        if (outside(b, g.left, g.top, w - g.right, h - g.bottom)) return "a gesture edge";
        for (int at = RoundedCorner.POSITION_TOP_LEFT; at <= RoundedCorner.POSITION_BOTTOM_LEFT; at++) {
            RoundedCorner r = in.getRoundedCorner(at);
            if (r == null) continue;
            boolean left = at == RoundedCorner.POSITION_TOP_LEFT || at == RoundedCorner.POSITION_BOTTOM_LEFT;
            boolean top = at == RoundedCorner.POSITION_TOP_LEFT || at == RoundedCorner.POSITION_TOP_RIGHT;
            double dx = left ? r.getCenter().x - b[0] : b[2] - r.getCenter().x, dy = top ? r.getCenter().y - b[1] : b[3] - r.getCenter().y;
            if (dx > 0 && dy > 0 && Math.hypot(dx, dy) > r.getRadius() + 0.5) return "the corner at the " + (top ? "top " : "bottom ") + (left ? "left" : "right");
        }
        return "";
    }

    private static boolean outside(double[] b, int left, int top, int right, int bottom) {
        return b[0] < left - 0.5 || b[1] < top - 0.5 || b[2] > right + 0.5 || b[3] > bottom + 0.5;
    }
}
