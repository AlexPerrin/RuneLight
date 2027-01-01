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
 * What the developer tools ask of the mobile's own screen. screen_shape gives the game's window the insets of a phone of another shape, by Android's own dispatch, and says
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
        WindowInsets in = main(() -> {
            WindowInsets now = window.getRootWindowInsets();
            if (corner + cutoutLeft + cutoutRight + gesture > 0) {
                WindowInsets.Builder b = new WindowInsets.Builder(now);
                int far = w - corner, low = h - corner;
                if (corner > 0) b.setRoundedCorner(RoundedCorner.POSITION_TOP_LEFT, new RoundedCorner(RoundedCorner.POSITION_TOP_LEFT, corner, corner, corner))
                    .setRoundedCorner(RoundedCorner.POSITION_TOP_RIGHT, new RoundedCorner(RoundedCorner.POSITION_TOP_RIGHT, corner, far, corner))
                    .setRoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT, new RoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT, corner, far, low))
                    .setRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT, new RoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT, corner, corner, low));
                if (cutoutLeft + cutoutRight > 0) b.setDisplayCutout(new DisplayCutout(Insets.of(cutoutLeft, 0, cutoutRight, 0),
                    cutoutLeft > 0 ? new Rect(0, h / 3, cutoutLeft, h * 2 / 3) : null, null, cutoutRight > 0 ? new Rect(w - cutoutRight, h / 3, w, h * 2 / 3) : null, null));
                if (gesture > 0) b.setSystemGestureInsets(Insets.of(gesture, gesture, gesture, gesture));
                now = b.build();
            }
            window.dispatchApplyWindowInsets(now);
            return now;
        });

        Map<String, double[]> placed = new LinkedHashMap<>();
        List<Panel> panels = new ArrayList<>();
        for (OverlayPosition at : ANCHORED) panels.add(new Panel(at));
        Dimension canvas = OverlayRenderer.canvasSize();
        try {
            for (Panel p : panels) overlays.add(p);
            if (Sidebar.isOpen() != menu) Sidebar.toggle();
            Sidebar.strip(new String[] {"Mark Tile", "Walk here"}, new Rectangle(canvas.width - 60, canvas.height - 20, 120, 20));
            settled();
            until("the overlays are drawn", () -> panels.stream().allMatch(p -> p.drawn >= 3));   // one at the right stands by its size of the frame before
            final MenuView m = Sidebar.view();
            main(() -> {
                for (View v : new View[] {m.stones, m.panel, m.strip}) if (v.getVisibility() == View.VISIBLE)
                    placed.put(v == m.stones ? "RL and Shift" : v == m.panel ? "menu" : "plugin entries", new double[] {v.getLeft(), v.getTop(), v.getRight(), v.getBottom()});
                return null;
            });
            for (Panel p : panels) {
                Rectangle b = p.getBounds();
                placed.put(p.getPosition().name(), scaled(b.x, b.y, b.x + b.width, b.y + b.height, w / (double) canvas.width, h / (double) canvas.height));
            }
        } finally {
            for (Panel p : panels) overlays.remove(p);
            Sidebar.strip(null, null);
        }

        JSONObject said = new JSONObject(), rects = new JSONObject(), safe = new JSONObject();
        JSONArray under = new JSONArray();
        for (Map.Entry<String, double[]> e : placed.entrySet()) {
            double[] b = e.getValue();
            rects.put(e.getKey(), Math.round(b[0]) + "," + Math.round(b[1]) + " to " + Math.round(b[2]) + "," + Math.round(b[3]));
            String what = covers(in, b, w, h);
            if (!what.isEmpty()) under.put(e.getKey() + " under " + what);
        }
        FutureTask<List<double[]>> read = new FutureTask<>(() -> {
            List<double[]> out = new ArrayList<>();
            double x = w / (double) canvas.width, y = h / (double) canvas.height;
            for (AndroidWidget b : GameHud.buttons(canvas)) {
                Rect r = GameHud.rect(b);
                out.add(new double[] {r.left * x, r.top * y, r.right * x, r.bottom * y, b.getId() >> 16, b.getId() & 0xffff});
            }
            return out;
        });
        Host.invoke(read);
        List<double[]> buttons = read.get();
        if (buttons.isEmpty()) throw new IllegalStateException("the game shows no button: is it in the game?");
        JSONArray over = new JSONArray();
        for (String ours : new String[] {"RL and Shift", "menu"}) for (double[] b : buttons) {
            double[] o = placed.get(ours);
            if (o != null && Math.min(o[2], b[2]) - Math.max(o[0], b[0]) > 1 && Math.min(o[3], b[3]) - Math.max(o[1], b[1]) > 1) over.put(ours + " over " + (int) b[4] + ":" + (int) b[5]);
        }
        Rectangle s = SafeArea.of(new Dimension(w, h));
        safe.put("left", s.x).put("top", s.y).put("right", w - s.x - s.width).put("bottom", h - s.y - s.height);
        return said.put("window", w + "x" + h).put("safe", safe).put("menu", Sidebar.isOpen()).put("placed", placed.size())
            .put("covered", under.length()).put("under", under).put("gameButtons", buttons.size()).put("overButtons", over.length()).put("over", over).put("rects", rects).toString();
    }

    /** One colour over the whole canvas, in the layer asked for. */
    private static final class Fill extends Overlay {
        volatile int drawn;

        Fill(OverlayLayer in) {
            setPosition(OverlayPosition.DYNAMIC);
            setLayer(in);
        }

        @Override public Dimension render(Graphics2D g) {
            Dimension c = OverlayRenderer.canvasSize();
            g.setColor(Color.MAGENTA);
            g.fillRect(0, 0, c.width, c.height);
            drawn++;
            return null;
        }
    }

    /** The colour itself or what a see-through interface leaves of it, in an ARGB pixel. */
    private static boolean filled(int p, int least) {
        int r = p >> 16 & 255, g = p >> 8 & 255, b = p & 255;
        return g <= 40 && Math.abs(r - b) <= 30 && r >= least;
    }

    /**
     * The developer tools' scene_layer: that layer filled with one colour, and what the finished frame then shows over it. covered: the lines of
     * the chat and the panels of the play screen of which nothing is seen. Any thread but the game's and the main one.
     */
    static String layer(String name) throws Exception {
        OverlayLayer in = OverlayLayer.valueOf(name);
        FutureTask<Map<String, Rect>> read = new FutureTask<>(() -> {
            Map<String, Rect> out = new LinkedHashMap<>();
            for (int child : GameHud.PANELS) {
                AndroidWidget w = new AndroidWidget(GameHud.ROOT << 16 | child);
                if (w.rawGeo() != null && !w.isHidden() && w.getWidth() > 0) out.put(GameHud.ROOT + ":" + child, GameHud.rect(w));
            }
            for (int child = 0; child < 1024 && Native.widgetExists(162 << 16 | child); child++) {
                AndroidWidget layer = new AndroidWidget(162 << 16 | child);
                net.runelite.api.widgets.Widget[] lines = layer.isHidden() ? null : layer.getDynamicChildren();
                Rectangle seen = layer.getBounds();
                if (lines != null) for (net.runelite.api.widgets.Widget l : lines) {
                    if (l == null || l.getType() != 4 || l.isSelfHidden() || l.getText().trim().isEmpty()) continue;
                    Rectangle b = new Rectangle(seen.x + l.getRelativeX() - layer.getScrollX(), seen.y + l.getRelativeY() - layer.getScrollY(), l.getWidth(), l.getHeight());
                    if (b.width > 0 && b.height > 0 && b.y >= seen.y && b.y + b.height <= seen.y + seen.height) out.put("chat " + child + ":" + l.getIndex(), new Rect(b.x, b.y, b.x + b.width, b.y + b.height));
                }
            }
            return out;
        });
        Host.invoke(read);
        Map<String, Rect> shown = read.get();
        Fill fill = new Fill(in);
        java.util.concurrent.CompletableFuture<java.awt.Image> frame = new java.util.concurrent.CompletableFuture<>();
        Host.overlayManager().add(fill);
        java.awt.image.BufferedImage f;
        try {
            until("the layer is drawn", () -> fill.drawn >= 3);
            Host.drawManager().requestNextFrameListener(frame::complete);
            f = (java.awt.image.BufferedImage) frame.get(20, java.util.concurrent.TimeUnit.SECONDS);
        } finally {
            Host.overlayManager().remove(fill);
        }
        JSONArray covered = new JSONArray();
        int lines = 0, behind = 0;
        for (Map.Entry<String, Rect> e : shown.entrySet()) {
            Rect r = e.getValue();
            boolean chat = e.getKey().startsWith("chat"), over = false;
            for (int y = Math.max(0, r.top); y < Math.min(f.getHeight(), r.bottom); y++) for (int x = Math.max(0, r.left); x < Math.min(f.getWidth(), r.right); x++) {
                int p = f.getRGB(x, y);
                over |= !filled(p, 0);
                if (chat && filled(p, 60)) behind++;
            }
            if (chat) lines++;
            if (!over) covered.put(e.getKey());
        }
        int w = f.getWidth(), h = f.getHeight(), all = 0, fills = 0, yellow = 0;
        for (int y = h * 31 / 100; y < h * 8 / 10; y++) for (int x = w / 4; x < w * 3 / 4; x++, all++) {   // the scene round the player, clear of the chat
            int p = f.getRGB(x, y);
            if (filled(p, 250)) fills++;
            if ((p >> 16 & 255) > 200 && (p >> 8 & 255) > 200 && (p & 255) < 80) yellow++;
        }
        return new JSONObject().put("layer", name).put("chat", lines > 0).put("lines", lines).put("covered", covered.length()).put("under", covered)
            .put("behindChat", behind > 0).put("scene", fills > all * 0.8).put("overhead", yellow > 0).toString();
    }

    /** The settings whose change restarts an activity that does not take it itself: android:configChanges' names and ActivityInfo's bits. */
    private static final Object[][] RESTARTING = {{"mcc", 0x1}, {"mnc", 0x2}, {"locale", 0x4}, {"touchscreen", 0x8}, {"keyboard", 0x10},
        {"keyboardHidden", 0x20}, {"navigation", 0x40}, {"orientation", 0x80}, {"screenLayout", 0x100}, {"uiMode", 0x200}, {"screenSize", 0x400},
        {"smallestScreenSize", 0x800}, {"density", 0x1000}, {"layoutDirection", 0x2000}, {"colorMode", 0x4000}, {"grammaticalGender", 0x8000},
        {"fontWeightAdjustment", 0x10000000}, {"fontScale", 0x40000000}, {"assetsPaths", 0x80000000}};

    /** The developer tools' restart_screen: Android ends the game's activity and makes it again, as it does for a setting the app does not take. */
    static String restart() throws Exception {
        final android.app.Activity was = Sidebar.currentActivity();
        int takes = was.getPackageManager().getActivityInfo(was.getComponentName(), 0).configChanges;
        JSONArray on = new JSONArray();
        for (Object[] s : RESTARTING) if ((takes & (Integer) s[1]) == 0) on.put(s[0]);
        main(() -> { was.recreate(); return null; });
        until("the screen is another", () -> main(() -> { android.app.Activity now = Sidebar.currentActivity(); return now != null && now != was; }));
        return new JSONObject().put("restarted", true).put("restartsOn", on).toString();
    }

    private static <T> T main(java.util.concurrent.Callable<T> c) throws Exception {
        FutureTask<T> t = new FutureTask<>(c);
        new Handler(Looper.getMainLooper()).post(t);
        return t.get();
    }

    private interface Holds { boolean now() throws Exception; }

    private static void until(String what, Holds h) throws Exception {
        for (long end = SystemClock.uptimeMillis() + 20000; !h.now(); SystemClock.sleep(20))
            if (SystemClock.uptimeMillis() > end) throw new IllegalStateException("never happened: " + what + "; is it in the game?");
    }

    /** What was asked of the menu is done on the event thread, and shown: twice, as a build may have begun before it. */
    private static void settled() throws Exception {
        for (int i = 0; i < 2; i++) {
            int was = Sidebar.view() == null ? 0 : Sidebar.view().shows;
            Sidebar.refresh();
            until("the menu is shown", () -> Sidebar.view() != null && Sidebar.view().shows > was);
        }
        main(() -> null);   // laid out after it
    }

    /**
     * The developer tools' rl_menu: a finger on the menu, by the window's own touch and key events, and what it then shows. tap: what a stone, a
     * button or a line says; part: what of that line, "switch", "field", "+" or "-"; type: in place of what the field holds; drag: pixels down.
     */
    static String menu(String tap, String part, String type, int drag) throws Exception {
        if (Sidebar.view() == null) settled();
        final MenuView m = Sidebar.view();
        final int before = Sidebar.toGame;
        if (!tap.isEmpty()) {
            float[] at = main(() -> {
                View v = find(m, tap, part);
                if (v == null) throw new IllegalArgumentException("the menu shows no " + tap + (part.isEmpty() ? "" : " with a " + part));
                v.requestRectangleOnScreen(new Rect(0, 0, v.getWidth(), v.getHeight()), true);
                int[] p = new int[2];
                v.getLocationInWindow(p);
                return new float[] {p[0] + v.getWidth() / 2f, p[1] + v.getHeight() / 2f};
            });
            finger(at[0], at[1], at[1]);
        }
        if (!type.isEmpty()) main(() -> {
            View f = m.findFocus();
            if (!(f instanceof android.widget.EditText)) throw new IllegalStateException("no field has the keyboard");
            ((android.widget.EditText) f).selectAll();
            for (android.view.KeyEvent k : android.view.KeyCharacterMap.load(android.view.KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(type.toCharArray()))
                window().dispatchKeyEvent(k);
            return null;
        });
        if (drag != 0) {
            View of = part.equals("tabs") ? m.tabScroll : m.scroll;
            int[] r = main(() -> { int[] p = new int[2]; of.getLocationInWindow(p); return new int[] {p[0] + of.getWidth() / 2, p[1], of.getHeight()}; });
            float from = drag < 0 ? r[1] + r[2] - 10 : r[1] + 10;
            finger(r[0], from, from + drag);
        }
        main(() -> null);   // the tap is a message after the touch
        settled();
        until("the keyboard is as the field asks", () -> main(() -> m.typing() == m.keyboard > 0));
        main(() -> null);   // its place is a message after the keyboard's, and its layout comes with a frame
        until("the menu is laid out", () -> main(() -> !m.isLayoutRequested()));
        settled();
        return main(() -> {
            JSONObject said = new JSONObject();
            JSONArray rows = new JSONArray();
            for (android.widget.LinearLayout l : new android.widget.LinearLayout[] {m.pinned, m.rows}) for (int i = 0; i < l.getChildCount(); i++) {
                JSONObject o = new JSONObject();
                for (Row.Cell c : ((MenuView.Line) l.getChildAt(i)).row.cells) switch (c.kind) {
                    case TEXT: o.put("text", c.text); break;
                    case CHECK: o.put("on", c.on); break;
                    case FIELD: o.put("field", c.text); break;
                    case BUTTON: o.put("button", c.text); break;
                    default: break;
                }
                rows.put(o);
            }
            View f = m.findFocus();
            Rect seen = new Rect();
            said.put("open", Sidebar.isOpen()).put("title", m.title.text).put("keyboard", m.keyboard > 0).put("toGame", Sidebar.toGame - before)
                .put("atTop", m.scroll.getScrollY() == 0).put("small", small(m, m)).put("count", m.rows.getChildCount()).put("rows", rows);
            android.view.ViewGroup tabs = (android.view.ViewGroup) m.tabScroll.getChildAt(0);
            View last = tabs.getChildAt(tabs.getChildCount() - 1);
            if (last != null) said.put("lastTab", last.getContentDescription()).put("lastTabWhole", last.getGlobalVisibleRect(seen) && seen.height() == last.getHeight());
            if (f instanceof android.widget.EditText) said.put("typed", ((android.widget.EditText) f).getText().toString())
                .put("fieldCovered", !f.getGlobalVisibleRect(seen) || seen.height() < f.getHeight() || seen.bottom > m.getHeight() - m.keyboard);
            return said.toString();
        });
    }

    private static android.view.Window.Callback window() throws Exception { return Sidebar.currentActivity().getWindow().getCallback(); }

    private static void finger(float x, float from, float to) throws Exception {
        final long down = SystemClock.uptimeMillis();
        for (int i = 0; i <= 11; i++) {
            final int action = i == 0 ? android.view.MotionEvent.ACTION_DOWN : i == 11 ? android.view.MotionEvent.ACTION_UP : android.view.MotionEvent.ACTION_MOVE;
            final float y = from + (to - from) * Math.min(i, 10) / 10;
            if (from != to || i == 0 || i == 11) main(() -> {
                android.view.MotionEvent e = android.view.MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
                e.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
                window().dispatchTouchEvent(e);
                e.recycle();
                return null;
            });
            SystemClock.sleep(16);
        }
    }

    private static View find(android.view.ViewGroup in, String tap, String part) {
        for (int i = 0; i < in.getChildCount(); i++) {
            View v = in.getChildAt(i);
            if (v.getVisibility() != View.VISIBLE) continue;
            if (v instanceof MenuView.Line) {
                MenuView.Line l = (MenuView.Line) v;
                boolean said = false;
                for (Row.Cell c : l.row.cells) said |= tap.equals(c.text) || c.kind == Row.Kind.FIELD && tap.equals(c.hint);
                if (!said) continue;
                if (part.isEmpty()) {
                    for (int n = 0; n < l.getChildCount(); n++) if (l.row.cells.get(n).kind == Row.Kind.FIELD || l.row.tap == null && l.row.cells.get(n).tap != null && tap.equals(l.row.cells.get(n).text)) return l.getChildAt(n);
                    return l;
                }
                for (View at : new View[] {l, in.getChildAt(i + 1)}) for (int n = 0; at instanceof MenuView.Line && n < ((MenuView.Line) at).getChildCount(); n++) {
                    Row.Cell c = ((MenuView.Line) at).row.cells.get(n);
                    if (part.equals("switch") ? c.kind == Row.Kind.CHECK : part.equals("field") ? c.kind == Row.Kind.FIELD : part.equals(c.text)) return ((MenuView.Line) at).getChildAt(n);
                }
            } else if (tap.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription()) && v.isClickable()) {
                return v;
            } else if (v instanceof android.view.ViewGroup) {
                View got = find((android.view.ViewGroup) v, tap, part);
                if (got != null) return got;
            }
        }
        return null;
    }

    /** How many of what can be tapped are less than 48 dp one way; what scrolls is measured as it is, not as it is cut off. */
    private static int small(MenuView m, android.view.ViewGroup in) {
        int n = 0;
        for (int i = 0; i < in.getChildCount(); i++) {
            View v = in.getChildAt(i);
            if (v.getVisibility() != View.VISIBLE) continue;
            if (v != m.panel && (v.isClickable() || v instanceof android.widget.EditText) && Math.min(v.getWidth(), v.getHeight()) < m.target) n++;
            if (v instanceof android.view.ViewGroup) n += small(m, (android.view.ViewGroup) v);
        }
        return n;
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
