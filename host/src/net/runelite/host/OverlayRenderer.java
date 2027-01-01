package net.runelite.host;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.util.Log;
import java.awt.Dimension;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.OverlayPosition;

/**
 * Draws registered overlays into a Bitmap on the game thread and hands the pixels to
 * libosrsrl, which composites them over the game in its eglSwapBuffers hook.
 *
 * Plugins see the game's UI canvas (canvasSize()); the bitmap is that size and the GPU scales
 * it up to the screen.
 */
final class OverlayRenderer {
    private static final float FALLBACK_HEIGHT = 503f;
    private static final int BORDER = 5, PADDING = 2;
    private static final OverlayLayer[] LAYERS = {
        OverlayLayer.UNDER_WIDGETS, OverlayLayer.ABOVE_SCENE, OverlayLayer.ABOVE_WIDGETS, OverlayLayer.ALWAYS_ON_TOP};

    private final OverlayManager overlays;
    private Bitmap bitmap;
    private Canvas canvas;
    private boolean published;
    private int frame;

    OverlayRenderer(OverlayManager overlays) {
        this.overlays = overlays;
    }

    /**
     * Canvas size plugins draw on: the game's UI canvas (size of the root interface, 894x503 on a
     * 1920x1080 screen), so widget coordinates, overlays and Perspective share one space as on
     * desktop. Falls back to a 503-unit-high canvas before the root interface exists.
     */
    private static int canvasStamp = -1;
    private static Dimension canvasCache;

    static Dimension canvasSize() {
        int stamp = Host.cycleStamp;
        if (stamp != canvasStamp || canvasCache == null) {
            canvasCache = readCanvasSize();
            canvasStamp = stamp;
        }
        return new Dimension(canvasCache);
    }

    private static Dimension readCanvasSize() {
        int root = Native.rootInterface();
        if (root >= 0) {
            int[] g = Native.widgetGeometry(root << 16);
            if (g != null && g[2] > 0 && g[3] > 0) return new Dimension(g[2], g[3]);
        }
        int[] s = Native.screenSize();
        if (s[0] <= 0 || s[1] <= 0) return new Dimension(0, 0);
        float scale = s[1] / FALLBACK_HEIGHT;
        return new Dimension(Math.round(s[0] / scale), Math.round(s[1] / scale));
    }

    // Item containers whose slots RuneLite reports as WidgetItems (WidgetItemOverlay): the
    // inventory (149:0), bank items (12:12 = InterfaceID.Bankmain.ITEMS, as on desktop; gen 8-22 used
    // 12:13, so no bank WidgetItems existed), the inventory beside the bank (15:3). Equipment slots
    // are not mapped yet.
    private static final int[] ITEM_CONTAINERS = {149 << 16, 12 << 16 | 12, 15 << 16 | 3};

    /**
     * The WidgetItems a WidgetItemOverlay sees, as desktop: only items under one of its draw hooks
     * (showOnInventory = whole groups, `group << 16 | 0xffff`; showOnBank = the 12:12 layer).
     */
    private static List<net.runelite.api.widgets.WidgetItem> forHooks(
            List<net.runelite.api.widgets.WidgetItem> all, List<Integer> hooks) {
        List<net.runelite.api.widgets.WidgetItem> out = new ArrayList<>();
        for (net.runelite.api.widgets.WidgetItem wi : all) {
            int parent = wi.getWidget().getParentId();
            for (int h : hooks) {
                boolean match = (h & 0xffff) == 0xffff ? (parent >>> 16) == (h >>> 16) : parent == h;
                if (match) { out.add(wi); break; }
            }
        }
        return out;
    }

    private static List<net.runelite.api.widgets.WidgetItem> widgetItems() {
        List<net.runelite.api.widgets.WidgetItem> out = new ArrayList<>();
        net.runelite.api.Client client = Host.client();
        for (int id : ITEM_CONTAINERS) {
            net.runelite.api.widgets.Widget w = client.getWidget(id);
            if (w == null || w.isHidden()) continue;
            net.runelite.api.widgets.Widget[] children = w.getDynamicChildren();
            if (children == null) continue;
            for (net.runelite.api.widgets.Widget c : children) {
                if (c == null || c.isSelfHidden()) continue;
                int item = c.getItemId();
                if (item < 0 || item == 6512) continue;
                java.awt.Rectangle b = c.getBounds();
                out.add(new net.runelite.api.widgets.WidgetItem(item, c.getItemQuantity(), b, c, null));
            }
        }
        return out;
    }

    private List<net.runelite.api.widgets.WidgetItem> widgetItemsAll;

    /** Whether the last render() call skipped the frame (overlays draw every other cycle). */
    boolean skipped;

    void render() {
        // 25 Hz is plenty for overlays and halves the copy cost.
        skipped = (frame++ & 1) != 0;
        if (skipped) return;
        // As on desktop, overlays are only drawn while logged in (plugins assume a local player).
        net.runelite.api.Client client = Host.client();
        boolean loggedIn = client != null && client.getGameState() == net.runelite.api.GameState.LOGGED_IN
            && client.getLocalPlayer() != null;
        if ((overlays.isEmpty() && CustomSpriteWidgets.isEmpty()) || !loggedIn) {
            if (published) Native.overlayPublish(0, 0);
            published = false;
            return;
        }
        Dimension size = canvasSize();
        if (size.width <= 0) return;
        if (bitmap == null || bitmap.getWidth() != size.width || bitmap.getHeight() != size.height) {
            bitmap = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888);
            canvas = new Canvas(bitmap);
        }
        bitmap.eraseColor(0);
        AndroidWidget.beginFrame();
        try {
            renderFrame(size);
        } finally {
            AndroidWidget.endFrame();
        }
        ByteBuffer buf = Native.overlayBuffer(size.width, size.height);
        if (buf == null) return;
        bitmap.copyPixelsToBuffer(buf);
        Native.overlayPublish(size.width, size.height);
        published = true;
    }

    private void renderFrame(Dimension size) {
        widgetItemsAll = overlays.hasWidgetItemOverlays() ? widgetItems() : null;
        List<Rect> under = uiExclusions();
        // The game draws its long-press menu natively on top of everything; no overlay may cover it.
        java.awt.Rectangle menu = AndroidMenu.bounds();
        Rect menuRect = menu == null ? null : new Rect(menu.x, menu.y, menu.x + menu.width, menu.y + menu.height);
        try {
            for (OverlayLayer layer : LAYERS) {
                // Scene layers go under the game's opaque UI panels, as RuneLite draws them before
                // widgets. The layer's root Graphics is created inside the clip: CanvasGraphics
                // restores the canvas to its own save count, which would otherwise drop the clip.
                boolean scene = layer == OverlayLayer.UNDER_WIDGETS || layer == OverlayLayer.ABOVE_SCENE;
                int save = canvas.save();
                if (scene) for (Rect r : under) canvas.clipOutRect(r);
                if (menuRect != null) canvas.clipOutRect(menuRect);
                CanvasGraphics root = new CanvasGraphics(canvas);
                root.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                if (layer == OverlayLayer.ABOVE_WIDGETS) CustomSpriteWidgets.draw(root);
                net.runelite.client.ui.overlay.outline.ModelOutlineRenderer.target = root;
                try {
                    renderLayer(root, layer, size);
                } finally {
                    root.dispose();
                    canvas.restoreToCount(save);
                }
            }
        } finally {
            net.runelite.client.ui.overlay.outline.ModelOutlineRenderer.target = null;
        }
    }

    /**
     * Android root (601) children that are opaque panels: side tab stones, minimap block, side
     * panel (inventory etc.), and the left button column (41: logout / chat toggle / chat buttons,
     * 40: the button below them).
     */
    private static final int[] OPAQUE_ROOT_CHILDREN = {50, 36, 111, 41, 40};
    private int exclusionsCycle = Integer.MIN_VALUE;
    private List<Rect> exclusions = new ArrayList<>();
    private static volatile List<Rect> lastExclusions = new ArrayList<>();

    /** Whether a canvas point lies on the game's opaque UI (as of the last overlay frame). */
    static boolean overUi(int x, int y) {
        for (Rect r : lastExclusions) if (r.contains(x, y)) return true;
        return false;
    }

    /** UI-canvas rectangles scene overlays must not cover; refreshed every 25 cycles. */
    private List<Rect> uiExclusions() {
        int cycle = Native.gameCycle();
        // (exclusionsCycle starts at MIN_VALUE: cycle - MIN_VALUE overflows, so test it first.)
        if (exclusionsCycle != Integer.MIN_VALUE && cycle >= exclusionsCycle && cycle - exclusionsCycle < 25) return exclusions;
        exclusionsCycle = cycle;
        List<Rect> out = new ArrayList<>();
        int root = Native.rootInterface();
        if (root == 601) {
            List<Integer> ids = new ArrayList<>();
            for (int i : OPAQUE_ROOT_CHILDREN) ids.add(i);
            for (String t : Native.property("debug.osrsrl.clipui").split(",")) {  // experiments
                try { ids.add(Integer.parseInt(t.trim())); } catch (NumberFormatException ignored) { }
            }
            for (int child : ids) {
                AndroidWidget w = new AndroidWidget(root << 16 | child);
                if (w.rawGeo() == null || w.isHidden() || w.getWidth() <= 0) continue;
                java.awt.Rectangle b = w.getBounds();
                out.add(new Rect(b.x, b.y, b.x + b.width, b.y + b.height));
            }
        }
        // Small opaque graphics anywhere in the root or its overlay sub-interfaces (the mobile button
        // columns, orbs, minimap frame are sprite components): RuneLite draws scene overlays under
        // every widget. Large sprites are skipped: some interfaces lay translucent full-screen ones.
        if (root >= 0) {
            Dimension c = canvasSize();
            int maxArea = c.width * c.height / 12;
            List<Integer> groups = new ArrayList<>();
            groups.add(root);
            int[] subsAll = Native.subInterfaces();
            for (int i = 0; i + 2 < subsAll.length; i += 3) if (subsAll[i + 2] != 0) groups.add(subsAll[i + 1]);
            for (int group : groups) {
                for (int child = 0; child < 1024; child++) {
                    int id = group << 16 | child;
                    if (!Native.widgetExists(id)) break;
                    AndroidWidget w = new AndroidWidget(id);
                    if (w.getType() != 5 || w.getSpriteId() < 0 || w.getWidth() <= 0 || w.getWidth() * w.getHeight() > maxArea) continue;
                    if (w.isHidden()) continue;
                    java.awt.Rectangle b = w.getBounds();
                    out.add(new Rect(b.x, b.y, b.x + b.width, b.y + b.height));
                }
            }
        }
        // Modal interfaces (IF_OPENSUB mode 0, e.g. the quest-complete scroll): their root layer and
        // the graphics and filled rectangles they draw, as RuneLite's widgets would paint over scene overlays.
        int[] subs = Native.subInterfaces();
        for (int i = 0; i + 2 < subs.length; i += 3) {
            if (subs[i + 2] != 0) continue;
            int group = subs[i + 1];
            for (int child = 0; child < 1024; child++) {
                int id = group << 16 | child;
                if (!Native.widgetExists(id)) break;
                AndroidWidget w = new AndroidWidget(id);
                int t = w.getType();
                // The root layer (child 0) carries the panel's own extent (the quest scroll's
                // background is CC_CREATE content inside 153:0's 512x334); then graphics and fills.
                if ((child != 0 && t != 5 && !(t == 3 && w.isFilled())) || w.getWidth() <= 0 || w.isHidden()) continue;
                java.awt.Rectangle b = w.getBounds();
                out.add(new Rect(b.x, b.y, b.x + b.width, b.y + b.height));
            }
        }
        if ("1".equals(Native.property("debug.osrsrl.cliplog"))) {
            StringBuilder sb = new StringBuilder("clip exclusions:");
            for (Rect r : out) sb.append(' ').append(r.toShortString());
            Log.i(Host.TAG, sb.toString());
        }
        exclusions = out;
        lastExclusions = out;
        return out;
    }

    private void renderLayer(CanvasGraphics root, OverlayLayer layer, Dimension size) {
        Map<OverlayPosition, Point> cursor = new EnumMap<>(OverlayPosition.class);
        for (Overlay overlay : overlays.getLayer(layer)) {
            OverlayPosition pos = overlay.getPreferredPosition() != null ? overlay.getPreferredPosition() : overlay.getPosition();
            Rectangle bounds = overlay.getBounds();
            Point at;
            // As RuneLite: a preferred location (Screen Markers, moved overlays) wins for any
            // position (origins aren't kept: taken as absolute); a preferred size is applied first.
            Point preferred = overlay.getPreferredLocation();
            if (preferred != null) {
                at = new Point(preferred);
            } else {
                switch (pos) {
                    case DYNAMIC:
                    case TOOLTIP:
                        at = new Point(0, 0);
                        break;
                    default:
                        at = snap(cursor, pos, bounds, size);
                        break;
                }
            }
            if (overlay.getPreferredSize() != null) bounds.setSize(overlay.getPreferredSize());
            bounds.setLocation(at);
            if (widgetItemsAll != null && overlay instanceof net.runelite.client.ui.overlay.WidgetItemOverlay)
                overlays.setWidgetItems(forHooks(widgetItemsAll, overlay.getDrawHooks()));
            CanvasGraphics g = (CanvasGraphics) root.create();
            try {
                g.translate(at.x, at.y);
                g.setFont(net.runelite.client.ui.FontManager.getRunescapeFont());
                Dimension d = overlay.render(g);
                if (d != null) {
                    overlay.setBounds(new Rectangle(at.x, at.y, d.width, d.height));
                    advance(cursor, pos, d);
                }
            } catch (Throwable t) {
                Log.e(Host.TAG, "overlay " + overlay.getName() + " threw", t);
            } finally {
                g.dispose();
            }
        }
    }

    // Snap corners stack overlays away from the corner. Right/bottom anchored positions use
    // last frame's size, as RuneLite does.
    private static Point snap(Map<OverlayPosition, Point> cursor, OverlayPosition pos, Rectangle last, Dimension size) {
        Point c = cursor.get(pos);
        Rectangle safe = SafeArea.of(size);
        if (c == null) {
            switch (pos) {
                case TOP_RIGHT: {
                    // As desktop resizable: below the minimap block (root child 36, orbs included), which
                    // is opaque UI that clips UNDER_WIDGETS overlays (Customizable XP Drops' drops).
                    Rectangle mm = rootChildBounds(36);
                    c = new Point(size.width - BORDER, mm != null ? mm.y + mm.height + BORDER : BORDER);
                    break;
                }
                case CANVAS_TOP_RIGHT: c = new Point(size.width - BORDER, BORDER); break;
                case TOP_CENTER: c = new Point(size.width / 2, BORDER); break;
                // The mobile HUD's bottom-left button (the chat/pop-out toggle, screen x 28..152 of
                // 1920) covers the desktop corner: start right of it. // unverified: proportion from one 1920x1080 screenshot
                case BOTTOM_LEFT: c = new Point(BORDER + Math.round(size.width * 0.085f), size.height - BORDER); break;
                case BOTTOM_RIGHT: {
                    // Left of the mobile tab stones (root child 50) and, when open, the side panel (111):
                    // both are opaque UI in the desktop corner (Inventory Viewer was half under the stones).
                    int right = size.width;
                    Rectangle tabs = rootChildBounds(50), panel = rootChildBounds(111);
                    if (tabs != null) right = Math.min(right, tabs.x);
                    if (panel != null) right = Math.min(right, panel.x);
                    c = new Point(right - BORDER, size.height - BORDER);
                    break;
                }
                case ABOVE_CHATBOX_RIGHT: {
                    // The mobile chatbox is at the top left: stack these down from its bottom-right
                    // corner (the desktop spot, above the chatbox at the bottom, is under the tab stones).
                    Rectangle chat = chatBounds();
                    c = chat != null ? new Point(chat.x + chat.width - BORDER, chat.y + chat.height + BORDER)
                        : new Point(size.width / 2, size.height / 2);
                    break;
                }
                case TOP_LEFT: {
                    // The mobile chatbox and the left button column fill the desktop top-left
                    // corner: stack these down from the chatbox's bottom-left corner instead.
                    // Start right of the host's RL/Shift toggle (native overlay.cpp: buttons 56/720
                    // of the screen height wide plus window padding, from the safe area's left), which the stack reaches lower down
                    // (Barrows' brothers panel was under it, gen 22).
                    Rectangle chat = chatBounds();
                    int toggleRight = safe.x + Math.round(size.height * 56f / 720f) + 8;
                    c = chat != null ? new Point(Math.max(chat.x, toggleRight) + BORDER, chat.y + chat.height + BORDER)
                        : new Point(LEFT_COLUMN + BORDER, BORDER);
                    break;
                }
                default: c = new Point(BORDER, BORDER); break;
            }
            c.x = Math.max(safe.x + BORDER, Math.min(c.x, safe.x + safe.width - BORDER));
            c.y = Math.max(safe.y + BORDER, Math.min(c.y, safe.y + safe.height - BORDER));
            cursor.put(pos, c);
        }
        int w = last != null ? last.width : 0, h = last != null ? last.height : 0, x = c.x, y = c.y;
        switch (pos) {
            case TOP_RIGHT:
            case CANVAS_TOP_RIGHT:
            case ABOVE_CHATBOX_RIGHT: x -= w; break;
            case TOP_CENTER: x -= w / 2; break;
            case BOTTOM_LEFT: y -= h; break;
            case BOTTOM_RIGHT: x -= w; y -= h; break;
            default: break;
        }
        // one that reaches past the safe area from its anchor moves into it
        return new Point(Math.max(safe.x, Math.min(x, safe.x + safe.width - w)), Math.max(safe.y, Math.min(y, safe.y + safe.height - h)));
    }

    /** Width of the mobile UI's left button column in UI-canvas units (measured on screenshots). */
    private static final int LEFT_COLUMN = 75;

    /** The chatbox (162:0) in UI-canvas coordinates, or null when it isn't open. */
    private static Rectangle rootChildBounds(int child) {
        int root = Native.rootInterface();
        if (root < 0) return null;
        AndroidWidget w = new AndroidWidget(root << 16 | child);
        if (w.rawGeo() == null || w.isHidden() || w.getWidth() <= 0) return null;
        java.awt.Rectangle b = w.getBounds();
        return new Rectangle(b.x, b.y, b.width, b.height);
    }

    private static Rectangle chatBounds() {
        net.runelite.api.Client client = Host.client();
        net.runelite.api.widgets.Widget w = client != null ? client.getWidget(162, 0) : null;
        if (w == null || w.isHidden() || w.getWidth() <= 0) return null;
        java.awt.Rectangle b = w.getBounds();
        return new Rectangle(b.x, b.y, b.width, b.height);
    }

    private static void advance(Map<OverlayPosition, Point> cursor, OverlayPosition pos, Dimension d) {
        Point c = cursor.get(pos);
        if (c == null) return;
        switch (pos) {
            case BOTTOM_LEFT:
            case BOTTOM_RIGHT: c.y -= d.height + PADDING; break;
            default: c.y += d.height + PADDING; break;
        }
    }
}
