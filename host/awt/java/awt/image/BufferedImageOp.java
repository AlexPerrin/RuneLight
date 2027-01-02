package java.awt.image;

/** Android shim of java.awt.image.BufferedImageOp (subset). */
public interface BufferedImageOp {
    BufferedImage filter(BufferedImage src, BufferedImage dst);
}
