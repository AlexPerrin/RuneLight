package net.runelite.host;

import android.graphics.Bitmap;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.util.function.Consumer;
import net.runelite.client.ui.DrawManager;

/**
 * RuneLite's DrawManager fed with real frames: a next-frame listener (screenshots) asks the native
 * side to read the next finished frame (frame_capture.cpp, glReadPixels on the render thread); a
 * later client cycle hands it, scaled to the canvas so it matches canvas coordinates, to the
 * listeners. Every-frame listeners run once for each frame, in the cycle after it: FPS Control sleeps in
 * one to hold the frame rate, and a sleep in each of the 50 cycles a second left no time to draw.
 */
public final class HostDrawManager extends DrawManager {
    private volatile boolean pending;
    private int waitedCycles;
    private int listened;  // game thread: the last frame the listeners were called for

    @Override
    public void requestNextFrameListener(Consumer<Image> listener) {
        synchronized (this) {
            pending = true;
            super.requestNextFrameListener(listener);
        }
        Native.requestFrame();
    }

    /** Game thread, each client cycle. */
    void onCycle() {
        synchronized (this) {
            // Every-frame listeners only: with no next-frame listener queued the supplier isn't used
            // (a null image would drop queued listeners, hence the lock with requestNextFrameListener).
            if (!pending) {
                int[] f = Native.takeFrame();  // one getBufferProvider().getPixels() asked for
                if (f != null) AndroidRender.BUFFER.adopt(f);
                if (listened != Host.frame) {
                    listened = Host.frame;
                    processDrawComplete(() -> null);
                }
                return;
            }
        }
        int[] f = Native.takeFrame();
        if (f != null) AndroidRender.BUFFER.adopt(f);
        if (f == null) {
            if (++waitedCycles % 50 == 0) Native.requestFrame();  // a lost request (no swap happened)
            return;
        }
        waitedCycles = 0;
        pending = false;
        final int w = f[0], h = f[1];
        processDrawComplete(() -> {
            Bitmap b = Bitmap.createBitmap(f, 2, w, w, h, Bitmap.Config.ARGB_8888);
            java.awt.Dimension c = OverlayRenderer.canvasSize();
            if (c.width > 0 && c.height > 0 && (c.width != w || c.height != h)) b = Bitmap.createScaledBitmap(b, c.width, c.height, true);
            return BufferedImage.fromBitmap(b);
        });
    }
}
