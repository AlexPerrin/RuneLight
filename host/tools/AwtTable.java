import java.awt.Point;
import java.awt.Polygon;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.GeneralPath;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.awt.geom.Point2D;
import java.awt.geom.QuadCurve2D;
import java.awt.geom.Rectangle2D;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;

/** Prints what java.awt's shapes answer about a table of rectangles, a line each: awt-table.sh runs it on the JDK's and on host/awt's. */
public class AwtTable {
    private static final int MAX = Integer.MAX_VALUE, MIN = Integer.MIN_VALUE;
    private static final int[][] WHOLE = {
        // the first, and what touches each of its edges from inside, crosses it or lies beside it
        {77, 10, 441, 20}, {80, 10, 438, 20}, {77, 10, 10, 20}, {77, 20, 441, 10}, {100, 15, 5, 5}, {77, 10, 442, 20}, {77, 10, 441, 21},
        {76, 10, 10, 10}, {518, 10, 5, 5}, {77, 30, 5, 5}, {517, 29, 1, 1}, {517, 29, 2, 1},
        // no size, and less than none
        {0, 0, 0, 0}, {77, 10, 0, 0}, {100, 15, 0, 5}, {100, 15, 5, 0}, {77, 10, -5, -5}, {100, 15, -1, 5}, {100, 15, 500, -5}, {0, 0, -1, -1},
        {-10, -10, 20, 20}, {-10, -10, 10, 10},
        // sides whose sum no int holds
        {MAX - 10, MAX - 10, 10, 10}, {MAX - 10, MAX - 10, 20, 20}, {MAX - 10, 0, 20, 20}, {MAX - 5, MAX - 5, 5, 5}, {MAX, MAX, MAX, MAX},
        {MIN, MIN, MAX, MAX}, {MIN, MIN, 20, 20}, {MIN, 0, -5, 5}, {-5, -5, MAX, MAX}, {0, 0, MAX, MAX}};
    private static final double[][] BROKEN = {{.5, .5, 10, 10}, {.5, .5, 9.5, 9.5}, {1.25, 1.25, 9.25, 9.25}, {0, 0, 10.5, 10.5}, {.1, .2, .3, .4},
        {-.5, -.5, 1, 1}, {1e10, 1e10, 5, 5}, {-1e10, 0, 2e10, 1}, {.5, .5, Double.NaN, 1}};
    private static final int[][] POINTS = {{77, 10}, {518, 30}, {517, 29}, {518, 20}, {100, 30}, {0, 0}, {-5, -5}, {MAX, MAX}, {MIN, MIN}, {MAX - 10, MAX - 10}};

    /** Level, upright and slanted, through corners (the last of whole numbers by sums that round), of no length, and of broken numbers. */
    private static final double[][] LINES = {{0, 0, 10, 0}, {10, 5, 0, 5}, {4, 0, 4, 10}, {0, 0, 5, 5}, {10, 0, 0, 10}, {-5, 3, 20, 8}, {6, 0, 0, 4},
        {1, 6, 11, 8}, {3, 3, 3, 3}, {77, 10, 518, 30}, {.5, .5, 9.5, 3.25}, {.1, .2, .7, 9.9}, {1.5, 1.5, 1.5, 1.5}, {0, 0, MAX, MAX}, {0, 0, Double.NaN, 1}};

    private static void row(String what, Object answer) { System.out.println(what + " = " + answer); }
    private static Object held(Rectangle a, Rectangle b) {
        try { return a.contains(b.x, b.y, b.width, b.height); } catch (NoSuchMethodError e) { return "no such method"; }
    }
    private static String of(Rectangle2D r) { return "(" + r.getX() + " " + r.getY() + " " + r.getWidth() + " " + r.getHeight() + ")"; }

    public static void main(String[] args) {
        Rectangle[] whole = new Rectangle[WHOLE.length];
        for (int i = 0; i < whole.length; i++) whole[i] = new Rectangle(WHOLE[i][0], WHOLE[i][1], WHOLE[i][2], WHOLE[i][3]);
        for (Rectangle a : whole) {
            String n = "Rectangle" + of(a);
            alone(n, a);
            for (int[] p : POINTS) {
                row(n + ".contains(int " + p[0] + ", " + p[1] + ")", a.contains(p[0], p[1]) + " " + a.contains(new Point(p[0], p[1])));
                Rectangle grown = new Rectangle(a);
                grown.add(p[0], p[1]);
                row(n + ".add(" + p[0] + ", " + p[1] + ")", of(grown));
            }
            for (Rectangle b : whole) {
                both(n, a, b);
                row(n + ".contains(Rectangle " + of(b) + ")", a.contains(b));
                row(n + ".contains(ints of " + of(b) + ")", held(a, b));
                row(n + ".intersects(Rectangle " + of(b) + ")", a.intersects(b));
                row(n + ".union" + of(b), of(a.union(b)));
                row(n + ".intersection" + of(b), of(a.intersection(b)));
                row(n + ".equals" + of(b), a.equals(b) + " " + a.equals(new Rectangle2D.Double(b.x, b.y, b.width, b.height)));
            }
        }
        double[][] all = new double[WHOLE.length + BROKEN.length][];
        for (int i = 0; i < all.length; i++)
            all[i] = i < WHOLE.length ? new double[] {WHOLE[i][0], WHOLE[i][1], WHOLE[i][2], WHOLE[i][3]} : BROKEN[i - WHOLE.length];
        for (double[] r : all) {
            Rectangle2D[] two = {new Rectangle2D.Float((float) r[0], (float) r[1], (float) r[2], (float) r[3]), new Rectangle2D.Double(r[0], r[1], r[2], r[3])};
            Rectangle set = new Rectangle();
            set.setRect(r[0], r[1], r[2], r[3]);
            row("Rectangle.setRect" + of(two[1]), of(set));
            for (Rectangle2D a : two) {
                String n = a.getClass().getSimpleName() + of(a);
                alone(n, a);
                for (double[] o : all) {
                    Rectangle2D b = new Rectangle2D.Double(o[0], o[1], o[2], o[3]);
                    both(n, a, b);
                    row(n + ".equals" + of(b), a.equals(b));
                }
            }
        }
        Map<String, Shape> paths = paths();
        for (double[] l : LINES) {
            Line2D[] two = {new Line2D.Float((float) l[0], (float) l[1], (float) l[2], (float) l[3]), new Line2D.Double(l[0], l[1], l[2], l[3])};
            for (Line2D a : two) {
                String n = "Line2D." + a.getClass().getSimpleName() + "(" + a.getX1() + " " + a.getY1() + " " + a.getX2() + " " + a.getY2() + ")";
                for (double[] r : all) both(n, a, new Rectangle2D.Double(r[0], r[1], r[2], r[3]));
                if (a == two[1]) paths.put(n, a);
            }
        }
        Map<String, Shape> curves = curves();
        for (Map.Entry<String, Shape> s : curves.entrySet()) {
            for (double x = -2; x <= 12; x += .5) for (double y = -2; y <= 12; y += .5)
                row(s.getKey() + ".contains(" + x + ", " + y + ")", s.getValue().contains(x, y));
            for (double[] r : all) both(s.getKey(), s.getValue(), new Rectangle2D.Double(r[0], r[1], r[2], r[3]));
        }
        paths.putAll(curves);
        for (Map.Entry<String, Shape> s : paths.entrySet())
            for (int x = -2; x <= 12; x++) for (int y = -2; y <= 12; y++) for (int w = -1; w <= 12; w++) for (int h = -1; h <= 12; h++)
                both(s.getKey(), s.getValue(), new Rectangle(x, y, w, h));
        GeneralPath still = new GeneralPath();
        still.moveTo(14, 3); still.lineTo(14, 3);
        both("GeneralPath of no length", still, new Rectangle(8, 2, 14, 2));
        for (int seed = 0; seed < 20000; seed++) random(seed);
    }

    /** A number a path and the rectangles asked of it share: whole, half or tenth, so that sides and points fall on edges and ends, or any. */
    private static double number(Random r, int seed) {
        int parts = new int[] {1, 2, 10, 0}[seed % 4];
        return parts == 0 ? r.nextDouble() * 16 - 3 : (double) (r.nextInt(16 * parts + 1) - 3 * parts) / parts;
    }

    /** A shape made by the seed, one line in three or so of no length, and what it answers of points and rectangles. */
    private static void random(int seed) {
        Random r = new Random(seed);
        StringBuilder n = new StringBuilder("random ");
        Shape s;
        double x = number(r, seed), y = number(r, seed), sx = x, sy = y;
        int kind = r.nextInt(5), edges = r.nextInt(7);
        if (kind == 0) {
            Polygon p = new Polygon();
            n.append("Polygon(").append(seed).append(":");
            for (int i = 0; i < edges; i++) {
                if (r.nextInt(3) > 0) { x = r.nextInt(17) - 3; y = r.nextInt(17) - 3; }
                p.addPoint((int) x, (int) y);
                n.append(' ').append((int) x).append(' ').append((int) y);
            }
            s = p;
        } else if (kind == 1) {
            double a = number(r, seed), b = number(r, seed), c = r.nextInt(3) == 0 ? x : number(r, seed), d = r.nextInt(3) == 0 ? y : number(r, seed);
            s = r.nextBoolean() ? new QuadCurve2D.Double(x, y, a, b, c, d) : new Line2D.Double(x, y, c, d);
            n.append(s.getClass().getSuperclass().getSimpleName()).append('(').append(seed).append(": ").append(x + " " + y + " " + a + " " + b + " " + c + " " + d);
        } else {
            int rule = r.nextInt(2);
            Path2D p = kind == 2 ? new Path2D.Double(rule) : new GeneralPath(rule);
            p.moveTo(x, y);
            n.append(p.getClass().getSimpleName()).append(" by rule ").append(rule).append('(').append(seed).append(": M ").append(x + " " + y);
            for (int i = 0; i < edges; i++) {
                int t = r.nextInt(seed % 8 < 4 ? 8 : 12);   // half of the paths are of lines alone
                if (t == 0) { p.closePath(); x = sx; y = sy; n.append(" Z"); continue; }
                double a = number(r, seed), b = number(r, seed), c = number(r, seed), d = number(r, seed), e = x, f = y;
                int back = r.nextInt(8);
                if (t != 2 && t != 3) { x = back == 0 ? sx : back == 1 ? x : number(r, seed); y = back == 0 ? sy : back == 2 ? y : number(r, seed); }
                if (back == 3) { a = e; b = f; } else if (back == 4) { a = c = x = e; b = d = y = f; }
                if (t == 1) { p.moveTo(x, y); sx = x; sy = y; n.append(" M ").append(x + " " + y); }
                else if (t < 8) { p.lineTo(x, y); n.append(" L ").append(x + " " + y); }
                else if (t < 10) { p.quadTo(a, b, x, y); n.append(" Q ").append(a + " " + b + " " + x + " " + y); }
                else { p.curveTo(a, b, c, d, x, y); n.append(" C ").append(a + " " + b + " " + c + " " + d + " " + x + " " + y); }
            }
            s = p;
        }
        n.append(')');
        for (int i = 0; i < 20; i++) {
            double a = number(r, seed), b = number(r, seed);
            row(n + ".contains(" + a + ", " + b + ")", s.contains(a, b));
            both(n.toString(), s, new Rectangle2D.Double(a, b, number(r, seed), i == 0 ? number(r, seed) : number(r, seed) + 3));
        }
    }

    private static void alone(String n, Rectangle2D a) {
        row(n + ".isEmpty", a.isEmpty());
        row(n + ".getBounds", of(a.getBounds()) + " " + of(a.getBounds2D()));
        row(n + ".hashCode", a.hashCode());
        for (int[] p : POINTS)
            row(n + ".contains(" + p[0] + ", " + p[1] + ")", a.contains((double) p[0], (double) p[1]) + " " + a.contains((Point2D) new Point(p[0], p[1])) + " " + a.outcode(p[0], p[1]));
    }

    private static void both(String n, Shape a, Rectangle2D b) {
        row(n + ".contains" + of(b), a.contains(b) + " " + a.contains(b.getX(), b.getY(), b.getWidth(), b.getHeight()));
        row(n + ".intersects" + of(b), a.intersects(b) + " " + a.intersects(b.getX(), b.getY(), b.getWidth(), b.getHeight()));
    }

    private static String at(Path2D p) { return p.getCurrentPoint().getX() + " " + p.getCurrentPoint().getY() + " "; }

    private static Map<String, Shape> paths() {
        Map<String, Shape> out = new LinkedHashMap<>();
        int[][] square = {{0, 10, 10, 0}, {0, 0, 10, 10}}, diamond = {{5, 10, 5, 0}, {0, 5, 10, 5}}, corner = {{0, 10, 10, 4, 4, 0}, {0, 0, 4, 4, 10, 10}},
            notch = {{0, 10, 10, 0, 0, 4, 4, 0}, {0, 0, 10, 10, 6, 6, 3, 3}},
            slant = {{0, 10, 3}, {0, 2, 9}}, line = {{0, 10}, {0, 10}}, none = {{}, {}};
        int[][][] each = {square, diamond, corner, notch, slant, line, none};
        String[] names = {"square", "diamond", "corner", "notch", "slant", "line", "none"};
        for (int i = 0; i < each.length; i++) {
            Polygon p = new Polygon(each[i][0], each[i][1], each[i][0].length);
            out.put("Polygon " + names[i], p);
            out.put("GeneralPath " + names[i], new GeneralPath(p));
            out.put("Path2D.Double " + names[i], new Path2D.Double(p));
        }
        for (int rule : new int[] {PathIterator.WIND_EVEN_ODD, PathIterator.WIND_NON_ZERO}) {
            GeneralPath ring = new GeneralPath(rule);
            ring.append(new Rectangle(0, 0, 10, 10), false);
            ring.append(new Rectangle(3, 3, 4, 4), false);
            out.put("GeneralPath ring by rule " + rule, ring);
        }
        GeneralPath open = new GeneralPath();
        open.moveTo(0f, 0f); open.lineTo(10f, 0f); open.lineTo(10f, 10f);
        out.put("GeneralPath left open", open);
        out.put("Ellipse2D", new Ellipse2D.Double(0, 0, 10, 8));
        out.put("Ellipse2D of no size", new Ellipse2D.Double(3, 3, 0, 0));
        return out;
    }

    /** Paths with quadTo and curveTo. */
    private static Map<String, Shape> curves() {
        Map<String, Shape> out = new LinkedHashMap<>();
        for (int rule : new int[] {PathIterator.WIND_EVEN_ODD, PathIterator.WIND_NON_ZERO}) {
            GeneralPath hill = new GeneralPath(rule), circle = new GeneralPath(rule), snake = new GeneralPath(rule), loop = new GeneralPath(rule), mixed = new GeneralPath(rule);
            hill.moveTo(.3, 9.7); hill.quadTo(5.2, -8.9, 9.8, 9.6); hill.closePath();
            double c = 5.1, r = 4.3, k = r * .5523;
            circle.moveTo(c + r, c);
            circle.curveTo(c + r, c + k, c + k, c + r, c, c + r);
            circle.curveTo(c - k, c + r, c - r, c + k, c - r, c);
            circle.curveTo(c - r, c - k, c - k, c - r, c, c - r);
            circle.curveTo(c + k, c - r, c + r, c - k, c + r, c);
            snake.moveTo(.2, 4.9); snake.curveTo(3.3, -11.7, 6.4, 22.3, 9.9, 5.3);   // left open
            loop.moveTo(1.1, 9.3); loop.curveTo(19.7, -6.1, -9.9, -5.7, 9.2, 9.1); loop.closePath();
            mixed.moveTo(.4, .3); mixed.quadTo(12.6, 1.7, 8.3, 8.9); mixed.lineTo(5.3, 5.7); mixed.curveTo(-3.7, 14.2, 4.6, 3.1, -.7, 6.2); mixed.closePath();
            mixed.moveTo(2.6, 2.3); mixed.quadTo(7.1, 2.9, 4.7, 4.6);   // a second part, inside the first
            String by = " by rule " + rule;
            out.put("GeneralPath quadTo hill" + by, hill);
            Path2D moved = (Path2D) hill.clone();
            moved.transform(AffineTransform.getTranslateInstance(1.7, -.6));
            row("Path2D.getCurrentPoint" + by, at(hill) + at(moved) + at(snake));
            out.put("Path2D cloned and moved" + by, moved);
            out.put("GeneralPath curveTo circle" + by, circle);
            out.put("GeneralPath curveTo snake" + by, snake);
            out.put("GeneralPath curveTo loop" + by, loop);
            out.put("GeneralPath quadTo and curveTo" + by, mixed);
        }
        out.put("QuadCurve2D.Float", new QuadCurve2D.Float(.3f, 1.7f, 12.2f, 4.9f, 1.8f, 9.6f));
        out.put("QuadCurve2D.Double", new QuadCurve2D.Double(.3, 1.7, 12.2, 4.9, 1.8, 9.6));
        row("Point2D.distance", Point2D.distance(1, 2, 4, 6) + " " + Point2D.distanceSq(1, 2, 4, 6));
        return out;
    }
}
