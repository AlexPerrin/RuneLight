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

    /** Even-odd / non-zero test: the turns of the outline, its curves as they bend, about the point. */
    @Override public boolean contains(double px, double py) {
        int winding = 0;
        double sx = 0, sy = 0, lx = 0, ly = 0;
        int ci = 0;
        for (int i = 0; i < ntypes; i++) {
            int t = types[i];
            double x = lx, y = ly;
            switch (t) {
                case PathIterator.SEG_MOVETO:
                    winding += cross(lx, ly, sx, sy, px, py);
                    sx = lx = coords[ci]; sy = ly = coords[ci + 1]; ci += 2; continue;
                case PathIterator.SEG_LINETO: x = coords[ci]; y = coords[ci + 1]; ci += 2; break;
                case PathIterator.SEG_QUADTO: case PathIterator.SEG_CUBICTO:
                    int n = t == PathIterator.SEG_QUADTO ? 4 : 6;
                    winding += curve(lx, ly, coords, ci, n, px, py);
                    ci += n; lx = coords[ci - 2]; ly = coords[ci - 1]; continue;
                case PathIterator.SEG_CLOSE: x = sx; y = sy; break;
            }
            winding += cross(lx, ly, x, y, px, py);
            lx = x; ly = y;
        }
        winding += cross(lx, ly, sx, sy, px, py);
        return windingRule == PathIterator.WIND_EVEN_ODD ? (winding & 1) != 0 : winding != 0;
    }

    private static int cross(double x0, double y0, double x1, double y1, double px, double py) {
        if (y0 <= py) {
            if (y1 > py && (x1 - x0) * (py - y0) - (px - x0) * (y1 - y0) > 0) return 1;
        } else if (y1 <= py && (x1 - x0) * (py - y0) - (px - x0) * (y1 - y0) < 0) {
            return -1;
        }
        return 0;
    }

    /** What cross says of a curve: where each of its rising and falling parts is level with the point, and whether that is beside it. */
    private static int curve(double x0, double y0, double[] c, int at, int n, double px, double py) {
        double[] x = polynomial(x0, c, at, n), y = polynomial(y0, c, at + 1, n), turns = turns(y);
        int winding = 0;
        for (int i = 1; i < turns.length; i++) {
            boolean from = value(y, turns[i - 1]) <= py, to = value(y, turns[i]) <= py;
            if (from != to && value(x, where(y, py, turns[i - 1], turns[i])) > px) winding += from ? 1 : -1;
        }
        return winding;
    }

    /** Whether a curve passes inside the rectangle: cut where it meets the lines of the four sides, 12 times at most, each part is all inside or all outside. */
    private static boolean curveCrosses(double x0, double y0, double[] c, int n, double x1, double y1, double x2, double y2) {
        double[] x = polynomial(x0, c, 0, n), y = polynomial(y0, c, 1, n), cuts = new double[14];   // both ends, and at most three for each side
        cuts[1] = 1;
        int count = cuts(y, y2, cuts, cuts(y, y1, cuts, cuts(x, x2, cuts, cuts(x, x1, cuts, 2))));
        Arrays.sort(cuts, 0, count);
        for (int i = 1; i < count; i++) {
            double t = (cuts[i - 1] + cuts[i]) / 2, px = value(x, t), py = value(y, t);
            if (px > x1 && px < x2 && py > y1 && py < y2) return true;
        }
        return false;
    }

    private static int cuts(double[] p, double v, double[] out, int count) {
        double[] turns = turns(p);
        for (int i = 1; i < turns.length; i++)
            if (value(p, turns[i - 1]) <= v != value(p, turns[i]) <= v) out[count++] = where(p, v, turns[i - 1], turns[i]);
        return count;
    }

    /** One coordinate of a curve of n / 2 points after its start, by powers of t from 0 to 1, and its value at 1. */
    private static double[] polynomial(double a, double[] c, int at, int n) {
        double b = c[at], d = c[at + 2];
        if (n == 4) return new double[] {a, 2 * (b - a), a - 2 * b + d, 0, d};
        double e = c[at + 4];
        return new double[] {a, 3 * (b - a), 3 * (a - 2 * b + d), e - a + 3 * (b - d), e};
    }
    private static double value(double[] p, double t) { return t == 1 ? p[4] : ((p[3] * t + p[2]) * t + p[1]) * t + p[0]; }

    /** 0, where the polynomial turns (its derivative's roots, two at most), and 1: between two of them it only rises or only falls. */
    private static double[] turns(double[] p) {
        double a = 3 * p[3], b = 2 * p[2], root = Math.sqrt(b * b - 4 * a * p[1]), q = -(b + Math.copySign(root, b)) / 2, s = q / a, t = p[1] / q;
        boolean one = s > 0 && s < 1, two = t > 0 && t < 1;
        return one && two ? new double[] {0, Math.min(s, t), Math.max(s, t), 1} : one || two ? new double[] {0, one ? s : t, 1} : new double[] {0, 1};
    }

    /** Where the polynomial passes v between two turns: at one of them, or by sixty halvings, which leave less than a double tells apart near 1. */
    private static double where(double[] p, double v, double from, double to) {
        if (value(p, from) == v) return from;
        if (value(p, to) == v) return to;
        boolean below = value(p, from) <= v;
        for (int i = 0; i < 60; i++) {
            double mid = (from + to) / 2;
            if (value(p, mid) <= v == below) from = mid; else to = mid;
        }
        return to;
    }

    /** Whether an edge of the shape (a line, or a curve as it bends) passes inside the rectangle: touching its edge is not inside. */
    public static boolean crosses(Shape s, double x, double y, double w, double h) {
        double[] c = new double[6];
        double sx = 0, sy = 0, lx = 0, ly = 0;
        for (PathIterator it = s.getPathIterator(null); !it.isDone(); it.next()) {
            int t = it.currentSegment(c);
            if (t == PathIterator.SEG_MOVETO) {
                if (crosses(lx, ly, sx, sy, x, y, x + w, y + h)) return true;
                sx = lx = c[0]; sy = ly = c[1];
                continue;
            }
            if (t == PathIterator.SEG_QUADTO || t == PathIterator.SEG_CUBICTO) {
                int n = t == PathIterator.SEG_QUADTO ? 4 : 6;
                if (curveCrosses(lx, ly, c, n, x, y, x + w, y + h)) return true;
                lx = c[n - 2]; ly = c[n - 1];
                continue;
            }
            double ex = t == PathIterator.SEG_CLOSE ? sx : c[0], ey = t == PathIterator.SEG_CLOSE ? sy : c[1];
            if (crosses(lx, ly, ex, ey, x, y, x + w, y + h)) return true;
            lx = ex; ly = ey;
        }
        return crosses(lx, ly, sx, sy, x, y, x + w, y + h);
    }

    /** The line's box overlaps the rectangle's inside, and corners of the rectangle lie on both sides of the line. */
    private static boolean crosses(double ax, double ay, double bx, double by, double x1, double y1, double x2, double y2) {
        if (Math.max(ax, bx) <= x1 || Math.min(ax, bx) >= x2 || Math.max(ay, by) <= y1 || Math.min(ay, by) >= y2) return false;
        double dx = bx - ax, dy = by - ay;
        double a = dx * (y1 - ay), b = dx * (y2 - ay), c = dy * (x1 - ax), d = dy * (x2 - ax);
        return Math.min(a, b) < Math.max(c, d) && Math.max(a, b) > Math.min(c, d);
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
