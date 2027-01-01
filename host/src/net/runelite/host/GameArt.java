package net.runelite.host;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.util.Log;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What the game's own interfaces are drawn with, read at run time from the cache the app holds: sprites by id and the glyphs of its
 * fonts. Every pixel of them is drawn as a square of `k` screen pixels, so the menu keeps the game's look at a size for fingers.
 */
final class GameArt {
    private GameArt() {}

    // names as in the game's own table (gamevals "sprites")
    static final int BACKING = 297, FRAME_TOP = 820, FRAME_LEFT = 821, FRAME_BOTTOM = 822, FRAME_RIGHT = 823, FRAME_CORNERS = 824,
        STONE = 1726, STONE_PRESSED = 1727, SLAB = 1141, SLAB_PRESSED = 1150, CLOSE = 1731, BACK = 2246, SEARCH = 1043, WRENCH = 785, PLUS = 2518,
        OFF = 1215, ON = 1217, BAR_UP = 773, BAR_DOWN = 788, GRIP_TOP = 789, GRIP = 790, GRIP_END = 791, BAR = 792;
    private static final int[] NEEDED = {BACKING, FRAME_TOP, FRAME_LEFT, FRAME_BOTTOM, FRAME_RIGHT, 824, 825, 826, 827, STONE, STONE_PRESSED,
        1141, 1142, 1143, 1144, 1145, 1146, 1147, 1148, 1149, 1150, 1151, 1152, 1153, 1154, 1155, 1156, 1157, 1158,
        CLOSE, BACK, SEARCH, WRENCH, PLUS, OFF, ON, BAR_UP, BAR_DOWN, GRIP_TOP, GRIP, GRIP_END, BAR};
    private static final int PLAIN = 495, BOLD = 496;

    private static final Map<Integer, Bitmap> sprites = new ConcurrentHashMap<>();
    static volatile Font plain, bold;
    private static volatile boolean ready;

    /** Game thread, each cycle: true once all of it is loaded, which the game's cache does as it is asked. */
    static boolean load() {
        if (ready) return true;
        boolean all = true;
        for (int id : NEEDED) {
            if (sprites.containsKey(id)) continue;
            Bitmap b = trimmed(id);
            if (b != null) sprites.put(id, b);
            else all = false;
        }
        if (plain == null) plain = Font.read(PLAIN);
        if (bold == null) bold = Font.read(BOLD);
        if (all && plain != null && bold != null) {
            ready = true;
            Log.i(Host.TAG, "game art: " + sprites.size() + " sprites, fonts of " + plain.height + " and " + bold.height + " px");
        }
        return ready;
    }

    static boolean ready() { return ready; }

    private static Bitmap trimmed(int id) {
        java.awt.image.BufferedImage b = HostSprites.load(id);
        if (b == null) return null;
        int w = b.getWidth(), h = b.getHeight(), x0 = w, y0 = h, x1 = 0, y1 = 0;
        int[] px = b.getRGB(0, 0, w, h, null, 0, w);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) if (px[y * w + x] >>> 24 != 0) {
            x0 = Math.min(x0, x); x1 = Math.max(x1, x + 1); y0 = Math.min(y0, y); y1 = Math.max(y1, y + 1);
        }
        return x1 <= x0 ? null : Bitmap.createBitmap(px, y0 * w + x0, w, x1 - x0, y1 - y0, Bitmap.Config.ARGB_8888);
    }

    static Bitmap sprite(int id) { return sprites.get(id); }

    private static final Paint PIXELS = new Paint();
    static { PIXELS.setFilterBitmap(false); PIXELS.setAntiAlias(false); }

    /** Main thread: a sprite filling that rectangle. */
    static void stretch(Canvas c, int id, int x0, int y0, int x1, int y1) {
        Bitmap b = sprites.get(id);
        if (b != null && x1 > x0 && y1 > y0) c.drawBitmap(b, null, new Rect(x0, y0, x1, y1), PIXELS);
    }

    /** A sprite repeated over that rectangle from its top left, k screen pixels to one of its own. */
    static void tile(Canvas c, int id, int x0, int y0, int x1, int y1, int k) {
        Bitmap b = sprites.get(id);
        if (b == null || x1 <= x0 || y1 <= y0) return;
        Paint p = tiles.computeIfAbsent(id, i -> {
            Paint n = new Paint();
            n.setShader(new BitmapShader(b, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
            n.setFilterBitmap(false);
            return n;
        });
        Matrix m = new Matrix();
        m.setScale(k, k);
        m.postTranslate(x0, y0);
        p.getShader().setLocalMatrix(m);
        c.drawRect(x0, y0, x1, y1, p);
    }
    private static final Map<Integer, Paint> tiles = new java.util.HashMap<>();

    /** The game's stone button: nine sprites from `first`, its corners 6 px. */
    static final class Slab extends Art {
        final int first, k;
        Slab(int first, int k) { this.first = first; this.k = k; }
        @Override public void draw(Canvas c) {
            Rect r = getBounds();
            int e = 6 * k, l = r.left, t = r.top, rt = r.right, b = r.bottom;
            tile(c, first + 4, l + e, t + e, rt - e, b - e, k);
            tile(c, first + 1, l + e, t, rt - e, t + e, k);
            tile(c, first + 7, l + e, b - e, rt - e, b, k);
            tile(c, first + 3, l, t + e, l + e, b - e, k);
            tile(c, first + 5, rt - e, t + e, rt, b - e, k);
            stretch(c, first, l, t, l + e, t + e);
            stretch(c, first + 2, rt - e, t, rt, t + e);
            stretch(c, first + 6, l, b - e, l + e, b);
            stretch(c, first + 8, rt - e, b - e, rt, b);
        }
    }

    /** An interface's backing within its stone frame, whose border is FRAME px wide. */
    static final int FRAME = 7;
    static final class Panel extends Art {
        final int k;
        Panel(int k) { this.k = k; }
        @Override public void draw(Canvas c) {
            Rect r = getBounds();
            int e = FRAME * k, at = 32 * k, l = r.left, t = r.top, rt = r.right, b = r.bottom;
            tile(c, BACKING, l, t, rt, b, k);
            tile(c, FRAME_TOP, l, t, rt, t + e, k);
            tile(c, FRAME_BOTTOM, l, b - e, rt, b, k);
            tile(c, FRAME_LEFT, l, t, l + e, b, k);
            tile(c, FRAME_RIGHT, rt - e, t, rt, b, k);
            stretch(c, FRAME_CORNERS, l, t, l + at, t + at);
            stretch(c, FRAME_CORNERS + 1, rt - at, t, rt, t + at);
            stretch(c, FRAME_CORNERS + 2, l, b - at, l + at, b);
            stretch(c, FRAME_CORNERS + 3, rt - at, b - at, rt, b);
        }
    }

    abstract static class Art extends Drawable {
        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter f) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /**
     * One of the game's fonts: a glyph per character of its own 8-bit set (windows-1252). Sizes in its own pixels. A character it lacks,
     * such as the arrows and ticks plugins put on their buttons, is Android's, as desktop takes it from another font.
     */
    static final class Font {
        private static final java.util.Map<Character, Integer> SET = new java.util.HashMap<>();
        static {
            byte[] all = new byte[256];
            for (int i = 0; i < 256; i++) all[i] = (byte) i;
            String set = new String(all, Charset.forName("windows-1252"));
            for (int i = 32; i < 256; i++) if (set.charAt(i) != '\ufffd') SET.put(set.charAt(i), i);
            SET.put('\u00a0', 32);   // a space all the same
        }
        private final Paint other = new Paint(Paint.ANTI_ALIAS_FLAG);
        final int height;
        private final int[] advance = new int[256], w = new int[256], h = new int[256], left = new int[256], top = new int[256];
        private final Bitmap glyphs;   // 16 by 16 cells
        private final int cell, up;
        private final Paint paint = new Paint();

        /** Native.fontGlyphs: for each character {advance, width, height, left, top}, then each one's pixels in turn. */
        private Font(int[] v) {
            int size = 1, first = Integer.MAX_VALUE, last = 0;
            for (int i = 0; i < 256; i++) {
                int o = i * 5;
                advance[i] = v[o]; w[i] = v[o + 1]; h[i] = v[o + 2]; left[i] = v[o + 3]; top[i] = v[o + 4];
                size = Math.max(size, Math.max(w[i], h[i]));
                if (i > 32 && i < 127 && h[i] > 0) { first = Math.min(first, top[i]); last = Math.max(last, top[i] + h[i]); }
            }
            up = first; height = last - first; cell = size;
            byte[] a = new byte[16 * size * 16 * size];
            int at = 256 * 5;
            for (int i = 0; i < 256; i++) for (int y = 0; y < h[i]; y++) for (int x = 0; x < w[i]; x++)
                if (v[at++] != 0) a[(i / 16 * size + y) * 16 * size + i % 16 * size + x] = -1;
            glyphs = Bitmap.createBitmap(16 * size, 16 * size, Bitmap.Config.ALPHA_8);
            glyphs.copyPixelsFromBuffer(ByteBuffer.wrap(a));
            paint.setFilterBitmap(false);
            other.setTextSize(height);
        }

        static Font read(int id) {
            int[] v = Native.fontGlyphs(id);
            return v == null ? null : new Font(v);
        }

        /** The glyph of a character, or -1: the game's font has none. */
        private int glyph(int ch) {
            Integer i = ch > 0xffff ? null : SET.get((char) ch);
            return i == null || i > 32 && w[i] == 0 ? -1 : i;
        }

        private int advance(int ch) {
            int i = glyph(ch);
            return i >= 0 ? advance[i] : ch < 32 ? 0 : (int) Math.ceil(other.measureText(new String(Character.toChars(ch))));
        }

        int width(CharSequence s) {
            int n = 0;
            for (int at = 0, ch; at < s.length(); at += Character.charCount(ch)) n += advance(ch = Character.codePointAt(s, at));
            return n;
        }

        /** With the game's shadow: one of its pixels to the right and below, in black. */
        void draw(Canvas c, CharSequence s, int x, int y, int k, int rgb) {
            for (int pass = 1; pass >= 0; pass--) {
                int colour = pass == 1 ? 0xff000000 : rgb | 0xff000000;
                paint.setColor(colour);
                int at = x + pass * k;
                for (int n = 0, ch; n < s.length(); n += Character.charCount(ch)) {
                    int i = glyph(ch = Character.codePointAt(s, n));
                    if (i < 0 && ch >= 32) {
                        Paint p = new Paint(other);
                        p.setTextSize(height * k);
                        p.setColor(colour);
                        c.drawText(new String(Character.toChars(ch)), at, y + (top['A'] + h['A'] - up + pass) * k, p);
                    } else if (i >= 0 && w[i] > 0 && h[i] > 0) {
                        int sx = i % 16 * cell, sy = i / 16 * cell, dx = at + left[i] * k, dy = y + (top[i] - up + pass) * k;
                        c.drawBitmap(glyphs, new Rect(sx, sy, sx + w[i], sy + h[i]), new Rect(dx, dy, dx + w[i] * k, dy + h[i] * k), paint);
                    }
                    at += advance(ch) * k;
                }
            }
        }

        /** Where each line of the text starts and ends, {start, end}, when none is to be wider; a word too long for one is cut. */
        List<int[]> lines(CharSequence s, int width) {
            List<int[]> out = new ArrayList<>();
            int start = 0, n = 0, space = -1;
            for (int i = 0; i < s.length(); ) {
                int ch = Character.codePointAt(s, i), next = i + Character.charCount(ch);
                if (ch == '\n') { out.add(new int[] {start, i}); i = start = next; n = 0; space = -1; continue; }
                n += advance(ch);
                if (ch == ' ') space = i;
                if (n > width && i > start) {
                    int end = space > start ? space : i;
                    out.add(new int[] {start, end});
                    i = start = space > start ? space + 1 : i;
                    n = 0; space = -1;
                    continue;
                }
                i = next;
            }
            out.add(new int[] {start, s.length()});
            return out;
        }
    }
}
