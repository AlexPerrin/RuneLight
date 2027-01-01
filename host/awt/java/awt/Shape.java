package java.awt;

import java.awt.geom.AffineTransform;
import java.awt.geom.GeneralPath;
import java.awt.geom.PathIterator;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;

/** Android shim of java.awt.Shape (subset). */
public interface Shape {
    Rectangle getBounds();
    Rectangle2D getBounds2D();
    boolean contains(double x, double y);
    default boolean contains(Point2D p) { return contains(p.getX(), p.getY()); }
    /** Whether the outline crosses the inside of the rectangle; where it does not, one point of the inside answers for all of it. */
    default boolean intersects(double x, double y, double w, double h) {
        return w > 0 && h > 0 && (GeneralPath.crosses(this, x, y, w, h) || contains(x + w / 2, y + h / 2));
    }
    default boolean contains(double x, double y, double w, double h) {
        return w > 0 && h > 0 && !GeneralPath.crosses(this, x, y, w, h) && contains(x + w / 2, y + h / 2);
    }
    default boolean contains(Rectangle2D r) { return contains(r.getX(), r.getY(), r.getWidth(), r.getHeight()); }
    default boolean intersects(Rectangle2D r) { return intersects(r.getX(), r.getY(), r.getWidth(), r.getHeight()); }
    PathIterator getPathIterator(AffineTransform at);
    default PathIterator getPathIterator(AffineTransform at, double flatness) { return getPathIterator(at); }
}
