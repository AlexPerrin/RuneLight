package java.awt.geom;

import java.awt.Shape;

/** Android shim of java.awt.geom.GeneralPath. */
public final class GeneralPath extends Path2D.Float {
    public GeneralPath() {}
    public GeneralPath(int rule) { super(rule); }
    public GeneralPath(int rule, int room) { super(rule, room); }
    public GeneralPath(Shape s) { super(s); }
}
