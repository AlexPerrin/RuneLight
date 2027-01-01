package java.awt;

import java.awt.geom.Rectangle2D;

/** Android shim of java.awt.Rectangle. */
public class Rectangle extends Rectangle2D {
    public int x, y, width, height;

    public Rectangle() {}
    public Rectangle(int x, int y, int width, int height) { this.x = x; this.y = y; this.width = width; this.height = height; }
    public Rectangle(int width, int height) { this(0, 0, width, height); }
    public Rectangle(Point p, Dimension d) { this(p.x, p.y, d.width, d.height); }
    public Rectangle(Rectangle r) { this(r.x, r.y, r.width, r.height); }
    public Rectangle(Dimension d) { this(0, 0, d.width, d.height); }
    public Rectangle(Point p) { this(p.x, p.y, 0, 0); }
    public void add(Point p) { add(p.x, p.y); }
    public boolean contains(Rectangle r) { return contains(r.x, r.y, r.width, r.height); }
    public boolean contains(int x, int y, int w, int h) { return contains((double) x, (double) y, (double) w, (double) h); }

    @Override public double getX() { return x; }
    @Override public double getY() { return y; }
    @Override public double getWidth() { return width; }
    @Override public double getHeight() { return height; }
    @Override public void setRect(double x, double y, double w, double h) {
        int[] across = span(x, w), down = span(y, h);
        setBounds(across[0], down[0], across[1], down[1]);
    }
    /** The whole pixels from `from` over `size`: start and length. A start past what an int holds leaves a length of -1. */
    private static int[] span(double from, double size) {
        if (from > 2.0 * Integer.MAX_VALUE) return new int[] {Integer.MAX_VALUE, -1};
        int start = (int) Math.floor(from);
        double left = size >= 0 ? size + (from - start) : size;
        return new int[] {start, (int) (left >= 0 ? Math.ceil(left) : Math.floor(left))};
    }
    public void setBounds(int x, int y, int w, int h) { this.x = x; this.y = y; width = w; height = h; }
    public void setLocation(int x, int y) { this.x = x; this.y = y; }
    public void setLocation(Point p) { setLocation(p.x, p.y); }
    public void setBounds(Rectangle r) { setBounds(r.x, r.y, r.width, r.height); }
    public void setSize(Dimension d) { setSize(d.width, d.height); }
    public void setSize(int w, int h) { width = w; height = h; }
    public void translate(int dx, int dy) { x += dx; y += dy; }
    public void grow(int h, int v) { x -= h; y -= v; width += 2 * h; height += 2 * v; }
    public Point getLocation() { return new Point(x, y); }
    public Dimension getSize() { return new Dimension(width, height); }
    public boolean contains(int px, int py) { return contains((double) px, (double) py); }
    public boolean contains(Point p) { return contains(p.x, p.y); }
    public boolean intersects(Rectangle r) { return intersects(r.x, r.y, r.width, r.height); }
    /** One with a negative side is not there at all, and a side stops at what an int holds. */
    public Rectangle union(Rectangle r) {
        if (width < 0 || height < 0) return new Rectangle(r);
        if (r.width < 0 || r.height < 0) return new Rectangle(this);
        return between(Math.min(x, r.x), Math.min(y, r.y),
                Math.max((long) x + width, (long) r.x + r.width), Math.max((long) y + height, (long) r.y + r.height));
    }
    public Rectangle intersection(Rectangle r) {
        return between(Math.max(x, r.x), Math.max(y, r.y),
                Math.min((long) x + width, (long) r.x + r.width), Math.min((long) y + height, (long) r.y + r.height));
    }
    public void add(int px, int py) {
        if (width < 0 || height < 0) setBounds(px, py, 0, 0);
        else setBounds(between(Math.min(x, px), Math.min(y, py), Math.max((long) x + width, px), Math.max((long) y + height, py)));
    }
    /** A double becomes the nearest int there is; a long would wrap. */
    private static Rectangle between(int x1, int y1, long x2, long y2) { return new Rectangle(x1, y1, (int) (double) (x2 - x1), (int) (double) (y2 - y1)); }
    @Override public Rectangle getBounds() { return new Rectangle(this); }
    @Override public boolean equals(Object o) {
        if (!(o instanceof Rectangle)) return super.equals(o);
        Rectangle r = (Rectangle) o;
        return x == r.x && y == r.y && width == r.width && height == r.height;
    }
    @Override public String toString() { return getClass().getName() + "[x=" + x + ",y=" + y + ",width=" + width + ",height=" + height + "]"; }
}
