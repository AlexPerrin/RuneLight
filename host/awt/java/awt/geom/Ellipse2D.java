package java.awt.geom;

import java.awt.Rectangle;
import java.awt.Shape;

/** Android shim of java.awt.geom.Ellipse2D. */
public abstract class Ellipse2D implements Shape {
    public static class Float extends Ellipse2D {
        public float x, y, width, height;
        public Float() {}
        public Float(float x, float y, float w, float h) { this.x = x; this.y = y; width = w; height = h; }
        @Override public double getX() { return x; }
        @Override public double getY() { return y; }
        @Override public double getWidth() { return width; }
        @Override public double getHeight() { return height; }
    }
    public static class Double extends Ellipse2D {
        public double x, y, width, height;
        public Double() {}
        public Double(double x, double y, double w, double h) { this.x = x; this.y = y; width = w; height = h; }
        @Override public double getX() { return x; }
        @Override public double getY() { return y; }
        @Override public double getWidth() { return width; }
        @Override public double getHeight() { return height; }
    }
    public abstract double getX();
    public abstract double getY();
    public abstract double getWidth();
    public abstract double getHeight();
    @Override public boolean contains(double px, double py) {
        double w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return false;
        double nx = (px - getX()) / w - 0.5, ny = (py - getY()) / h - 0.5;
        return nx * nx + ny * ny < 0.25;
    }
    @Override public boolean contains(double x, double y, double w, double h) {
        return contains(x, y) && contains(x + w, y) && contains(x, y + h) && contains(x + w, y + h);
    }
    @Override public boolean intersects(double x, double y, double w, double h) {
        if (w <= 0 || h <= 0) return false;
        double ew = getWidth(), eh = getHeight();
        if (ew <= 0 || eh <= 0) return false;
        double x1 = (x - getX()) / ew - 0.5, y1 = (y - getY()) / eh - 0.5;
        double nx = Math.max(x1, Math.min(0, x1 + w / ew)), ny = Math.max(y1, Math.min(0, y1 + h / eh));   // its point nearest the centre
        return nx * nx + ny * ny < 0.25;
    }
    @Override public Rectangle getBounds() { return getBounds2D().getBounds(); }
    @Override public Rectangle2D getBounds2D() { return new Rectangle2D.Double(getX(), getY(), getWidth(), getHeight()); }
    @Override public PathIterator getPathIterator(AffineTransform at) {
        GeneralPath p = new GeneralPath();
        double cx = getX() + getWidth() / 2, cy = getY() + getHeight() / 2, rx = getWidth() / 2, ry = getHeight() / 2;
        for (int i = 0; i <= 32; i++) {
            double t = Math.PI * 2 * i / 32;
            if (i == 0) p.moveTo(cx + rx, cy); else p.lineTo(cx + rx * Math.cos(t), cy + ry * Math.sin(t));
        }
        p.closePath();
        return p.getPathIterator(at);
    }
}
