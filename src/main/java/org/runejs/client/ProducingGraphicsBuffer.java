package org.runejs.client;

import org.runejs.client.media.Rasterizer;

import java.awt.*;

public abstract class ProducingGraphicsBuffer {
    public int height;
    public int width;
    public int[] pixels;
    public Image image;

    public abstract void method1041(int i, int i_2_, Component component, int i_3_);

    /**
     * Puts the buffer on screen at {@code (x, y)}: its pixels, with the part of a menu opened over the whole frame that
     * lies over them, so no blit ever shows the frame without the menu on top (see {@link MovedStatics#blitUnderFrameMenu}).
     */
    public final void drawGraphics(int x, int y, Graphics graphics) {
        if(!MovedStatics.blitUnderFrameMenu(this, x, y, graphics)) {
            putOnScreen(x, y, graphics);
        }
    }

    /** Puts the buffer's pixels on screen at {@code (x, y)} as they are, and tells {@link #blitListener}. */
    public final void putOnScreen(int x, int y, Graphics graphics) {
        try {
            blit(x, y, graphics);
        } finally {
            // Heard even when there is no window to blit to (a headless client's canvas has no graphics).
            if(blitListener != null) {
                blitListener.blitted(this, x, y);
            }
        }
    }

    protected abstract void blit(int x, int y, Graphics graphics);

    /** Hears every blit, with the buffer's pixels as they went on screen. The harness's; null in a game. */
    public static BlitListener blitListener;

    public interface BlitListener {
        void blitted(ProducingGraphicsBuffer buffer, int x, int y);
    }
    public abstract void paintComponent(int x, int y, Graphics graphics);

    public void prepareRasterizer() {
        Rasterizer.prepare(pixels, width, height);
    }
}
