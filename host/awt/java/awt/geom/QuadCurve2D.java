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
    @Override public boolean contains(double x, double y) { return path().contains(x, y); }
    @Override public Rectangle2D getBounds2D() { return path().getBounds2D(); }
    @Override public Rectangle getBounds() { return getBounds2D().getBounds(); }
    @Override public PathIterator getPathIterator(AffineTransform at) { return path().getPathIterator(at); }
}
