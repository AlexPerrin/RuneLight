package java.awt.geom;

import java.awt.Rectangle;
import java.awt.Shape;

/** Android shim of java.awt.geom.QuadCurve2D. */
public abstract class QuadCurve2D implements Shape {
    public static class Float extends QuadCurve2D {
        public float x1, y1, ctrlx, ctrly, x2, y2;
        public Float() {}
        public Float(float x1, float y1, float ctrlx, float ctrly, float x2, float y2) { setCurve(x1, y1, ctrlx, ctrly, x2, y2); }
        public void setCurve(float x1, float y1, float ctrlx, float ctrly, float x2, float y2) {
            this.x1 = x1; this.y1 = y1; this.ctrlx = ctrlx; this.ctrly = ctrly; this.x2 = x2; this.y2 = y2;
        }
        @Override public void setCurve(double x1, double y1, double ctrlx, double ctrly, double x2, double y2) {
            setCurve((float) x1, (float) y1, (float) ctrlx, (float) ctrly, (float) x2, (float) y2);
        }
        @Override public double getX1() { return x1; }
        @Override public double getY1() { return y1; }
        @Override public double getCtrlX() { return ctrlx; }
        @Override public double getCtrlY() { return ctrly; }
        @Override public double getX2() { return x2; }
        @Override public double getY2() { return y2; }
    }
    public static class Double extends QuadCurve2D {
        public double x1, y1, ctrlx, ctrly, x2, y2;
        public Double() {}
        public Double(double x1, double y1, double ctrlx, double ctrly, double x2, double y2) { setCurve(x1, y1, ctrlx, ctrly, x2, y2); }
        @Override public void setCurve(double x1, double y1, double ctrlx, double ctrly, double x2, double y2) {
            this.x1 = x1; this.y1 = y1; this.ctrlx = ctrlx; this.ctrly = ctrly; this.x2 = x2; this.y2 = y2;
        }
        @Override public double getX1() { return x1; }
        @Override public double getY1() { return y1; }
        @Override public double getCtrlX() { return ctrlx; }
        @Override public double getCtrlY() { return ctrly; }
        @Override public double getX2() { return x2; }
        @Override public double getY2() { return y2; }
    }
    protected QuadCurve2D() {}
    public abstract double getX1();
    public abstract double getY1();
    public abstract double getCtrlX();
    public abstract double getCtrlY();
    public abstract double getX2();
    public abstract double getY2();
    public abstract void setCurve(double x1, double y1, double ctrlx, double ctrly, double x2, double y2);
    private Path2D path() {
        Path2D p = new Path2D.Double();
        p.moveTo(getX1(), getY1());
        p.quadTo(getCtrlX(), getCtrlY(), getX2(), getY2());
        return p;
    }
    /** Whether the point lies between the curve and its chord, both at the same t. */
    @Override public boolean contains(double x, double y) {
        double ax = getX1(), ay = getY1(), kx = ax - 2 * getCtrlX() + getX2(), ky = ay - 2 * getCtrlY() + getY2(), dx = getX2() - ax, dy = getY2() - ay;
        double t = ((x - ax) * ky - (y - ay) * kx) / (dx * ky - dy * kx);
        if (!(t >= 0 && t <= 1)) return false;
        double cx = kx * t * t + 2 * (getCtrlX() - ax) * t + ax, cy = ky * t * t + 2 * (getCtrlY() - ay) * t + ay, lx = dx * t + ax, ly = dy * t + ay;
        return x >= cx != x >= lx || y >= cy != y >= ly;
    }
    @Override public boolean contains(double x, double y, double w, double h) {
        return w > 0 && h > 0 && contains(x, y) && contains(x + w, y) && contains(x + w, y + h) && contains(x, y + h);
    }

    /**
     * Desktop's own test of this shape, by where its three points lie about the rectangle and where the curve meets one side. It is not the
     * exact answer: a curve that meets the top's level twice beside the rectangle and then enters by a side is said to miss it.
     */
    @Override public boolean intersects(double x, double y, double w, double h) {
        if (w <= 0 || h <= 0) return false;
        double ax = getX1(), ay = getY1(), cx = getCtrlX(), cy = getCtrlY(), bx = getX2(), by = getY2(), right = x + w, bottom = y + h;
        int axs = place(ax, x, right), ays = place(ay, y, bottom), bxs = place(bx, x, right), bys = place(by, y, bottom);
        int cxs = place(cx, x, right), cys = place(cy, y, bottom);
        if (axs == 0 && ays == 0 || bxs == 0 && bys == 0) return true;
        if (Math.max(Math.max(axs, bxs), cxs) < 0 || Math.max(Math.max(ays, bys), cys) < 0) return false;
        if (Math.min(Math.min(axs, bxs), cxs) > 0 || Math.min(Math.min(ays, bys), cys) > 0) return false;
        if (inwards(axs, bxs, cxs) && inwards(ays, bys, cys) || inwards(bxs, axs, cxs) && inwards(bys, ays, cys)) return true;
        boolean across = axs * bxs <= 0, down = ays * bys <= 0;
        if (axs == 0 && bxs == 0 && down || ays == 0 && bys == 0 && across) return true;
        if (!down) {
            double[] at = where(ays < 0 ? y : bottom, ay, cy, by, ax, cx, bx);
            return at.length == 2 && place(at[0], x, right) * place(at[1], x, right) <= 0;
        }
        if (!across) {
            double[] at = where(axs < 0 ? x : right, ax, cx, bx, ay, cy, by);
            return at.length == 2 && place(at[0], y, bottom) * place(at[1], y, bottom) <= 0;
        }
        double dx = bx - ax, dy = by - ay, k = by * ax - bx * ay;   // the chord, where it is level with the rectangle
        int from = ays == 0 ? axs : place((k + dx * (ays < 0 ? y : bottom)) / dy, x, right);
        int to = bys == 0 ? bxs : place((k + dx * (bys < 0 ? y : bottom)) / dy, x, right);
        if (from * to <= 0) return true;
        double[] at = where(to < 0 ? x : right, ax, cx, bx, ay, cy, by);
        return at.length > 0 && (from * axs <= 0 ? ays : bys) * place(at[0], y, bottom) <= 0;
    }
    /** -2 before the span, -1 at its start, 0 inside, 1 at its end, 2 after it. */
    private static int place(double v, double low, double high) { return v <= low ? v < low ? -2 : -1 : v >= high ? v > high ? 2 : 1 : 0; }
    /** Whether an end in this place is inside, or on a side with one of the other points towards the inside. */
    private static boolean inwards(int end, int a, int b) { return end == 0 || end == -1 && (a >= 0 || b >= 0) || end == 1 && (a <= 0 || b <= 0); }
    /** The curve's other coordinate (q) at each place its one coordinate (p) is v. */
    private static double[] where(double v, double p1, double pc, double p2, double q1, double qc, double q2) {
        double a = p1 - pc - pc + p2, b = pc + pc - p1 - p1, c = p1 - v, root = Math.sqrt(b * b - 4 * a * c), q = (b + (b < 0 ? -root : root)) / -2;
        double[] t = a == 0 ? new double[] {-c / b} : q == 0 ? new double[] {q / a} : new double[] {q / a, c / q}, out = new double[2];
        int n = 0;
        for (double s : t) if (s >= 0 && s <= 1) out[n++] = q1 * (1 - s) * (1 - s) + 2 * qc * s * (1 - s) + q2 * s * s;
        return java.util.Arrays.copyOf(out, n);
    }
    @Override public Rectangle2D getBounds2D() { return path().getBounds2D(); }
    @Override public Rectangle getBounds() { return getBounds2D().getBounds(); }
    @Override public PathIterator getPathIterator(AffineTransform at) { return path().getPathIterator(at); }
}
