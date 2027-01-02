package java.awt.geom;

import java.awt.Rectangle;
import java.awt.Shape;
import java.util.Arrays;

/** Android shim of java.awt.geom.Path2D. Curves are kept as segments, and a Float path's numbers as doubles of the floats they were given as. */
public abstract class Path2D implements Shape, Cloneable {
    private byte[] types = new byte[16];
    private double[] coords = new double[32];
    private int ntypes, ncoords;
    private int windingRule = PathIterator.WIND_NON_ZERO;

    public static class Float extends Path2D {
        public Float() {}
        public Float(int rule) { setWindingRule(rule); }
        public Float(int rule, int room) { this(rule); }
        public Float(Shape s) { this(s, null); }
        public Float(Shape s, AffineTransform at) { from(s, at); }
        public final void moveTo(float x, float y) { moveTo((double) x, (double) y); }
        public final void lineTo(float x, float y) { lineTo((double) x, (double) y); }
        public final void quadTo(float x1, float y1, float x2, float y2) { quadTo((double) x1, (double) y1, (double) x2, (double) y2); }
        public final void curveTo(float x1, float y1, float x2, float y2, float x3, float y3) {
            curveTo((double) x1, (double) y1, (double) x2, (double) y2, (double) x3, (double) y3);
        }
        @Override double kept(double v) { return (float) v; }
        @Override Point2D point(double x, double y) { return new Point2D.Float((float) x, (float) y); }
    }
    public static class Double extends Path2D {
        public Double() {}
        public Double(int rule) { setWindingRule(rule); }
        public Double(int rule, int room) { this(rule); }
        public Double(Shape s) { this(s, null); }
        public Double(Shape s, AffineTransform at) { from(s, at); }
    }

    Path2D() {}

    double kept(double v) { return v; }
    Point2D point(double x, double y) { return new Point2D.Double(x, y); }
    void from(Shape s, AffineTransform at) {
        PathIterator it = s.getPathIterator(at);
        windingRule = it.getWindingRule();
        append(it, false);
    }

    private void add(int type, double... c) {
        for (int i = 0; i < c.length; i++) c[i] = kept(c[i]);
        if (ntypes == types.length) types = Arrays.copyOf(types, ntypes * 2);
        if (ncoords + c.length > coords.length) coords = Arrays.copyOf(coords, Math.max(coords.length * 2, ncoords + c.length));
        types[ntypes++] = (byte) type;
        System.arraycopy(c, 0, coords, ncoords, c.length);
        ncoords += c.length;
    }

    public void moveTo(double x, double y) { add(PathIterator.SEG_MOVETO, x, y); }
    public void lineTo(double x, double y) { add(PathIterator.SEG_LINETO, x, y); }
    public void quadTo(double x1, double y1, double x2, double y2) { add(PathIterator.SEG_QUADTO, x1, y1, x2, y2); }
    public void curveTo(double x1, double y1, double x2, double y2, double x3, double y3) {
        add(PathIterator.SEG_CUBICTO, x1, y1, x2, y2, x3, y3);
    }
    public void closePath() { if (ntypes == 0 || types[ntypes - 1] != PathIterator.SEG_CLOSE) add(PathIterator.SEG_CLOSE); }
    public Point2D getCurrentPoint() {
        if (ntypes == 0) return null;
        int c = ncoords;
        if (types[ntypes - 1] == PathIterator.SEG_CLOSE) {   // back at where that part began
            int t = ntypes - 1;
            while (t > 0 && types[t] != PathIterator.SEG_MOVETO) c -= size(types[t--]);
        }
        return point(coords[c - 2], coords[c - 1]);
    }
    public void transform(AffineTransform at) {
        at.transform(coords, 0, coords, 0, ncoords / 2);
        for (int i = 0; i < ncoords; i++) coords[i] = kept(coords[i]);
    }
    private static int size(int type) { return type == PathIterator.SEG_CLOSE ? 0 : type == PathIterator.SEG_QUADTO ? 4 : type == PathIterator.SEG_CUBICTO ? 6 : 2; }
    public void reset() { ntypes = ncoords = 0; }
    public int getWindingRule() { return windingRule; }
    public void setWindingRule(int rule) { windingRule = rule; }

    public void append(Shape s, boolean connect) { append(s.getPathIterator(null), connect); }
    public void append(PathIterator it, boolean connect) {
        double[] c = new double[6];
        for (; !it.isDone(); it.next()) {
            int t = it.currentSegment(c);
            int n = t == PathIterator.SEG_CLOSE ? 0 : t == PathIterator.SEG_QUADTO ? 4 : t == PathIterator.SEG_CUBICTO ? 6 : 2;
            if (t == PathIterator.SEG_MOVETO && connect && ntypes > 0) t = PathIterator.SEG_LINETO;
            connect = false;
            add(t, Arrays.copyOf(c, n));
        }
    }

    @Override public Rectangle2D getBounds2D() {
        if (ncoords == 0) return new Rectangle2D.Double();
        double x1 = coords[0], y1 = coords[1], x2 = x1, y2 = y1;
        for (int i = 2; i < ncoords; i += 2) {
            x1 = Math.min(x1, coords[i]); x2 = Math.max(x2, coords[i]);
            y1 = Math.min(y1, coords[i + 1]); y2 = Math.max(y2, coords[i + 1]);
        }
        return new Rectangle2D.Double(x1, y1, x2 - x1, y2 - y1);
    }
    @Override public Rectangle getBounds() { return getBounds2D().getBounds(); }

    @Override public boolean contains(double x, double y) { return contains(getPathIterator(null), x, y); }

    /**
     * The turns of the outline about the point, its curves as they bend, by the path's rule. Every edge here and in a rectangle is asked,
     * compared and halved in desktop's order, so that what rounding leaves of a point or a side that an edge goes through is desktop's too.
     */
    public static boolean contains(PathIterator it, double px, double py) {
        if (!(px * 0 + py * 0 == 0)) return false;   // a number that is none, or has no end
        int winding = 0;
        double[] c = new double[8];   // the edge's start, then what the iterator gives of it
        double sx = 0, sy = 0;
        for (; !it.isDone(); it.next()) {
            int n = next(it, c);
            if (n == 0) {
                winding += turn(c[0], c[1], sx, sy, px, py);
                if (it.currentSegment(c) == PathIterator.SEG_MOVETO) { sx = c[0]; sy = c[1]; } else { c[0] = sx; c[1] = sy; }
                continue;
            }
            winding += turn(c, n, px, py, 0);
            c[0] = c[n]; c[1] = c[n + 1];
        }
        winding += turn(c[0], c[1], sx, sy, px, py);
        return it.getWindingRule() == PathIterator.WIND_EVEN_ODD ? (winding & 1) != 0 : winding != 0;
    }
    public static boolean contains(PathIterator it, double x, double y, double w, double h) {
        int sides = sides(it, x, y, w, h);
        return sides != INSIDE && sides != 0;
    }
    public static boolean intersects(PathIterator it, double x, double y, double w, double h) { return sides(it, x, y, w, h) != 0; }

    /** Puts an edge that the path draws after its start in c, and says how many numbers follow the start: none for a move or a close. */
    private static int next(PathIterator it, double[] c) {
        double x = c[0], y = c[1];
        int t = it.currentSegment(c);
        int n = t == PathIterator.SEG_MOVETO ? 0 : size(t);
        if (n > 0) System.arraycopy(c, 0, c, 2, n);
        c[0] = x; c[1] = y;
        return n;
    }

    /** An edge passes inside the rectangle. */
    private static final int INSIDE = Integer.MIN_VALUE;

    /**
     * INSIDE, or how often the outline goes up past the top and the bottom of the rectangle on its right, by the path's rule: 0 where the
     * rectangle lies outside. A line drawn to where it starts is an edge, and INSIDE when that point is; the line that closes a part is one
     * only where the part does not end at its start.
     */
    private static int sides(PathIterator it, double x, double y, double w, double h) {
        if (!(w > 0 && h > 0) || x + w != x + w || y + h != y + h) return 0;
        int sides = 0;
        double[] c = new double[8], r = {x, y, x + w, y + h};
        double sx = 0, sy = 0;
        for (; sides != INSIDE && !it.isDone(); it.next()) {
            int n = next(it, c);
            if (n == 0) {
                if (c[0] != sx || c[1] != sy) sides = side(c[0], c[1], sx, sy, r, sides);
                if (it.currentSegment(c) == PathIterator.SEG_MOVETO) { sx = c[0]; sy = c[1]; } else { c[0] = sx; c[1] = sy; }
                continue;
            }
            sides = side(c, n, r, sides, 0);
            c[0] = c[n]; c[1] = c[n + 1];
        }
        if (sides != INSIDE && (c[0] != sx || c[1] != sy)) sides = side(c[0], c[1], sx, sy, r, sides);
        return sides == INSIDE || it.getWindingRule() == PathIterator.WIND_NON_ZERO ? sides : sides & 2;
    }

    /** 1 or -1 where the edge of n numbers after its start passes the point's level on its right, up or down. A curve is halved until its points say. */
    private static int turn(double[] c, int n, double px, double py, int halved) {
        if (n == 2 || halved > 52) return turn(c[0], c[1], c[n], c[n + 1], px, py);
        boolean above = true, below = true, left = true, right = true;
        for (int i = 0; i <= n; i += 2) {
            above &= c[i + 1] > py; below &= c[i + 1] <= py;
            left &= c[i] <= px; right &= c[i] > px;
        }
        if (above || below || left) return 0;
        if (right) return (c[1] <= py ? 1 : 0) - (c[n + 1] <= py ? 1 : 0);
        double[] end = halve(c = c.clone(), n);
        return end == null ? 0 : turn(c, n, px, py, halved + 1) + turn(end, n, px, py, halved + 1);
    }
    private static int turn(double ax, double ay, double bx, double by, double px, double py) {
        if (ay <= py == by <= py || ax <= px && bx <= px) return 0;
        if (!(ax > px && bx > px) && px >= ax + (py - ay) * (bx - ax) / (by - ay)) return 0;
        return ay <= py ? 1 : -1;
    }

    /** What sides says after this edge too. */
    private static int side(double[] c, int n, double[] r, int sides, int halved) {
        if (n == 2 || halved > 52) return side(c[0], c[1], c[n], c[n + 1], r, sides);
        boolean above = true, below = true, left = true, right = true;
        for (int i = 0; i <= n; i += 2) {
            above &= c[i + 1] >= r[3]; below &= c[i + 1] <= r[1];
            left &= c[i] <= r[0]; right &= c[i] >= r[2];
        }
        if (above || below || left) return sides;
        if (right) return sides + passed(c[1], c[n + 1], r);
        if (inside(c[0], c[1], r) || inside(c[n], c[n + 1], r)) return INSIDE;
        double[] end = halve(c = c.clone(), n);
        if (end == null) return 0;
        sides = side(c, n, r, sides, halved + 1);
        return sides == INSIDE ? INSIDE : side(end, n, r, sides, halved + 1);
    }
    private static int side(double ax, double ay, double bx, double by, double[] r, int sides) {
        if (ay >= r[3] && by >= r[3] || ay <= r[1] && by <= r[1] || ax <= r[0] && bx <= r[0]) return sides;
        if (ax >= r[2] && bx >= r[2]) return sides + passed(ay, by, r);
        if (inside(ax, ay, r) || inside(bx, by, r)) return INSIDE;
        double from = level(ax, ay, bx, by, ax, ay, r), to = level(ax, ay, bx, by, bx, by, r);
        if (from <= r[0] && to <= r[0]) return sides;
        return from >= r[2] && to >= r[2] ? sides + passed(ay, by, r) : INSIDE;
    }
    private static boolean inside(double x, double y, double[] r) { return x > r[0] && x < r[2] && y > r[1] && y < r[3]; }
    private static int passed(double from, double to, double[] r) {
        return (to > r[1] ? 1 : 0) - (from > r[1] ? 1 : 0) + (to >= r[3] ? 1 : 0) - (from >= r[3] ? 1 : 0);
    }
    /** Where the line from a to b is when it comes level with the rectangle from its end x, y. */
    private static double level(double ax, double ay, double bx, double by, double x, double y, double[] r) {
        double side = y < r[1] ? r[1] : y > r[3] ? r[3] : y;
        return side == y ? x : x + (side - y) * (bx - ax) / (by - ay);
    }

    /** Leaves the curve's first half in c and returns its second; null where its numbers are too large to halve. */
    private static double[] halve(double[] c, int n) {
        double[] end = new double[n + 2];
        for (int left = n; left >= 0; left -= 2) {
            end[left] = c[n]; end[left + 1] = c[n + 1];
            for (int i = n + 1; i > n + 1 - left; i--) c[i] = (c[i - 2] + c[i]) / 2;
        }
        return c[n] != c[n] || c[n + 1] != c[n + 1] ? null : end;
    }

    @Override public PathIterator getPathIterator(AffineTransform at) {
        return new PathIterator() {
            int ti, ci;
            @Override public int getWindingRule() { return windingRule; }
            @Override public boolean isDone() { return ti >= ntypes; }
            @Override public void next() {
                int t = types[ti++];
                ci += t == SEG_CLOSE ? 0 : t == SEG_QUADTO ? 4 : t == SEG_CUBICTO ? 6 : 2;
            }
            @Override public int currentSegment(double[] out) {
                int t = types[ti];
                int n = t == SEG_CLOSE ? 0 : t == SEG_QUADTO ? 4 : t == SEG_CUBICTO ? 6 : 2;
                if (at != null) at.transform(coords, ci, out, 0, n / 2);
                else System.arraycopy(coords, ci, out, 0, n);
                return t;
            }
            @Override public int currentSegment(float[] out) {
                double[] d = new double[6];
                int t = currentSegment(d);
                // Only the segment's coordinates: callers may pass a float[2] for line paths (Geometry.clipPath).
                int n = t == SEG_CLOSE ? 0 : t == SEG_QUADTO ? 4 : t == SEG_CUBICTO ? 6 : 2;
                for (int i = 0; i < n; i++) out[i] = (float) d[i];
                return t;
            }
        };
    }
    @Override public Object clone() {
        try {
            Path2D p = (Path2D) super.clone();
            p.types = types.clone();
            p.coords = coords.clone();
            return p;
        } catch (CloneNotSupportedException e) {
            throw new InternalError(e);
        }
    }
}
