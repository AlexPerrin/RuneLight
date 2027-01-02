package java.awt.font;

import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.awt.geom.Rectangle2D;

/** Android shim of java.awt.font.TextLayout for one line in one font: the outline of its letters is Android's. */
public final class TextLayout implements Cloneable {
    private final String text;
    private final Font font;
    private final Paint paint = new Paint();

    public TextLayout(String text, Font font, FontRenderContext context) {
        if (text.isEmpty()) throw new IllegalArgumentException("Zero length string passed to TextLayout constructor.");
        this.text = text;
        this.font = font;
        paint.setTypeface(font.getTypeface());
        paint.setTextSize(font.getSize2D());
    }

    public float getAdvance() { return paint.measureText(text); }
    public float getAscent() { return -paint.ascent(); }
    public float getDescent() { return paint.descent(); }
    public float getLeading() { return paint.getFontMetrics().leading; }
    public Rectangle2D getBounds() { return getOutline(null).getBounds2D(); }
    public void draw(Graphics2D g, float x, float y) {
        Font before = g.getFont();
        g.setFont(font);
        g.drawString(text, x, y);
        g.setFont(before);
    }

    public Shape getOutline(AffineTransform at) {
        Path p = new Path();
        paint.getTextPath(text, 0, text.length(), 0, 0, p);
        if (at != null) {
            Matrix m = new Matrix();
            m.setValues(new float[] {(float) at.getScaleX(), (float) at.getShearX(), (float) at.getTranslateX(),
                (float) at.getShearY(), (float) at.getScaleY(), (float) at.getTranslateY(), 0, 0, 1});
            p.transform(m);
        }
        return new Outline(p);
    }

    /** Drawn as Android has it (CanvasGraphics); who reads it gets its curves as short lines. */
    public static final class Outline implements Shape {
        public final Path path;
        private Path2D lines;

        Outline(Path path) { this.path = path; }

        private Path2D lines() {
            if (lines != null) return lines;
            Path2D out = new Path2D.Float();
            android.graphics.PathMeasure m = new android.graphics.PathMeasure(path, false);
            float[] at = new float[2];
            do {
                float length = m.getLength();
                int parts = (int) Math.ceil(length * 2);   // half a pixel each
                for (int i = 0; i < parts; i++) {
                    m.getPosTan(length * i / parts, at, null);
                    if (i == 0) out.moveTo(at[0], at[1]); else out.lineTo(at[0], at[1]);
                }
                if (parts > 0) out.closePath();
            } while (m.nextContour());
            return lines = out;
        }
        @Override public boolean contains(double x, double y) { return lines().contains(x, y); }
        @Override public Rectangle2D getBounds2D() {
            RectF r = new RectF();
            path.computeBounds(r, true);
            return new Rectangle2D.Float(r.left, r.top, r.width(), r.height());
        }
        @Override public Rectangle getBounds() { return getBounds2D().getBounds(); }
        @Override public PathIterator getPathIterator(AffineTransform at) { return lines().getPathIterator(at); }
    }
}
