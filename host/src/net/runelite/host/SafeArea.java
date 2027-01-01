package net.runelite.host;

import android.app.Activity;
import android.content.res.Resources;
import android.graphics.Insets;
import android.os.Build;
import android.util.Log;
import android.view.DisplayCutout;
import android.view.RoundedCorner;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import java.awt.Dimension;
import java.awt.Rectangle;

/**
 * The part of the game's window where ours may lie: the largest rectangle clear of the camera cutout, the edges the system takes its
 * gestures from, and the rounded corners (a rectangle whose corner is on the arc lies under none of it). All of it is Android's own word,
 * taken at each dispatch of its insets (a rotation, a fold, the navigation mode) and at each new size of the window.
 * Before Android 12 it does not tell the window its corners: the radius is then the system's own resource, 0 where the maker set none.
 */
final class SafeArea {
    private SafeArea() {}

    private static final double ON_ARC = Math.sqrt(0.5);
    /** What is taken off at the left, top, right and bottom, as shares of the window's width and height. */
    private static volatile float[] off = new float[4];
    private static WindowInsets insets;

    /** Main thread: a view of no size in the window, whose one task is to be told the insets. */
    static void watch(Activity a) {
        final ViewGroup window = (ViewGroup) a.getWindow().getDecorView();
        insets = window.getRootWindowInsets();
        View told = new View(a) {
            @Override public WindowInsets onApplyWindowInsets(WindowInsets in) {
                insets = in;
                read(window);
                return in;
            }
        };
        window.addView(told, new ViewGroup.LayoutParams(0, 0));
        window.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> read(window));
        read(window);
        told.requestApplyInsets();
    }

    private static void read(View window) {
        int w = window.getWidth(), h = window.getHeight();
        if (w <= 0 || h <= 0) return;
        double[] e = new double[4];
        if (insets != null && Build.VERSION.SDK_INT >= 28) {
            DisplayCutout c = insets.getDisplayCutout();
            if (c != null) take(e, c.getSafeInsetLeft(), c.getSafeInsetTop(), c.getSafeInsetRight(), c.getSafeInsetBottom());
        }
        if (insets != null && Build.VERSION.SDK_INT >= 29) {
            Insets g = insets.getSystemGestureInsets();
            take(e, g.left, g.top, g.right, g.bottom);
        }
        if (Build.VERSION.SDK_INT >= 31) {
            for (int at = RoundedCorner.POSITION_TOP_LEFT; insets != null && at <= RoundedCorner.POSITION_BOTTOM_LEFT; at++) {
                RoundedCorner c = insets.getRoundedCorner(at);
                if (c == null) continue;
                double in = c.getRadius() * ON_ARC;
                int x = c.getCenter().x, y = c.getCenter().y;
                boolean left = at == RoundedCorner.POSITION_TOP_LEFT || at == RoundedCorner.POSITION_BOTTOM_LEFT;
                boolean top = at == RoundedCorner.POSITION_TOP_LEFT || at == RoundedCorner.POSITION_TOP_RIGHT;
                take(e, left ? x - in : 0, top ? y - in : 0, left ? 0 : w - x - in, top ? 0 : h - y - in);
            }
        } else {
            double in = systemRadius() * (1 - ON_ARC);
            take(e, in, in, in, in);
        }
        float[] now = {(float) (Math.ceil(e[0]) / w), (float) (Math.ceil(e[1]) / h), (float) (Math.ceil(e[2]) / w), (float) (Math.ceil(e[3]) / h)};
        if (!java.util.Arrays.equals(now, off)) Log.i(Host.TAG, "safe area: " + java.util.Arrays.toString(e) + " px off a window of " + w + "x" + h);
        off = now;
        MenuView menu = Sidebar.view();
        if (menu != null) menu.place();
    }

    private static void take(double[] e, double left, double top, double right, double bottom) {
        double[] by = {left, top, right, bottom};
        for (int i = 0; i < 4; i++) e[i] = Math.max(e[i], by[i]);
    }

    /** The larger of the display's radii as the system's resources hold them, in pixels. */
    private static int systemRadius() {
        Resources r = Resources.getSystem();
        int px = 0;
        for (String name : new String[] {"rounded_corner_radius", "rounded_corner_radius_top", "rounded_corner_radius_bottom"}) {
            int id = r.getIdentifier(name, "dimen", "android");
            if (id != 0) px = Math.max(px, r.getDimensionPixelSize(id));
        }
        return px;
    }

    /** The safe rectangle of a surface of that size which fills the window. */
    static Rectangle of(Dimension size) {
        float[] o = off;
        int x = ceil(o[0] * size.width), y = ceil(o[1] * size.height);
        return new Rectangle(x, y, size.width - ceil(o[2] * size.width) - x, size.height - ceil(o[3] * size.height) - y);
    }

    private static int ceil(float v) { return (int) Math.ceil(v - 1e-3); }
}
