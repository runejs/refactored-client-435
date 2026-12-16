package org.runejs.harness;

import org.runejs.client.MovedStatics;
import org.runejs.client.ProducingGraphicsBuffer;
import org.runejs.client.frame.ScreenController;
import org.runejs.client.frame.ScreenMode;

import java.util.Map;

/**
 * Keeps the fixed frame as the window shows it, blit by blit, and counts the frames in which an open whole-frame menu
 * was not on screen until its own blit, last in the frame, put it there: what a player sees flicker. When the blits
 * before it carry their parts of the menu, the window already shows exactly what the menu's blit puts there.
 */
final class BlitTrace implements ProducingGraphicsBuffer.BlitListener {
    private static final int WIDTH = 765;
    private static final int HEIGHT = 503;
    private static BlitTrace installed;

    private final int[] screen = new int[WIDTH * HEIGHT];
    private int blits;
    private int menuBlits;
    private int menuDrops;
    private int droppedPixels;

    private BlitTrace() {
    }

    /** Starts tracing on the first call; every call reports what happened since the one before and starts again. */
    static Map<String, Object> report() {
        if (installed == null) {
            installed = new BlitTrace();
            ProducingGraphicsBuffer.blitListener = installed;
        }
        Map<String, Object> result = Json.object();
        result.put("blits", installed.blits);
        result.put("menuBlits", installed.menuBlits);
        result.put("menuDrops", installed.menuDrops);
        result.put("droppedPixels", installed.droppedPixels);
        installed.blits = 0;
        installed.menuBlits = 0;
        installed.menuDrops = 0;
        installed.droppedPixels = 0;
        return result;
    }

    @Override
    public void blitted(ProducingGraphicsBuffer buffer, int x, int y) {
        if (ScreenController.frameMode != ScreenMode.FIXED || buffer.pixels == null) {
            return;
        }
        blits++;
        int width = Math.min(buffer.width, WIDTH - x);
        int height = Math.min(buffer.height, HEIGHT - y);
        if (buffer == MovedStatics.frameMenu()) {
            // The menu's own blit, last in the frame: whatever the blits before it left here is what the window
            // showed until now, and should already be this.
            menuBlits++;
            int differing = 0;
            for (int row = 0; row < height; row++) {
                for (int column = 0; column < width; column++) {
                    if ((screen[(y + row) * WIDTH + x + column] & 0xffffff) != (buffer.pixels[row * buffer.width + column] & 0xffffff)) {
                        differing++;
                    }
                }
            }
            if (differing > 0) {
                menuDrops++;
                droppedPixels += differing;
            }
        }
        for (int row = 0; row < height; row++) {
            if (y + row >= 0 && x >= 0 && width > 0) {
                System.arraycopy(buffer.pixels, row * buffer.width, screen, (y + row) * WIDTH + x, width);
            }
        }
    }
}
