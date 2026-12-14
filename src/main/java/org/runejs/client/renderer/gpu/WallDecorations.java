package org.runejs.client.renderer.gpu;

import org.runejs.client.media.renderable.Model;
import org.runejs.client.media.renderable.Renderable;
import org.runejs.client.scene.Scene;
import org.runejs.client.scene.tile.SceneTile;
import org.runejs.client.scene.tile.Wall;

/**
 * Where a wall decoration has to be drawn to show in front of its wall.
 *
 * The software renderer paints a decoration after its wall whatever their depths, and the cache places some of them
 * inside the wall: Camelot's are pushed 16 units off the tile edge, onto walls 32 thick, so their fronts sit 4 units
 * behind the wall's face and their backs 16. The depth test hides them. Such a decoration is moved out along its
 * outward direction until its back rests on the wall's face; one already in front of its wall stays where it is.
 */
final class WallDecorations {
    /**
     * The decal level of a wall decoration: one above the wall it lies on, as it is painted after it.
     */
    static final int DECAL = 1;
    /**
     * How far behind a decoration's back a wall face is looked for. Further than that, the face found would belong
     * to something else (the far side of the tile, a corner post), not to the wall the decoration hangs on.
     */
    private static final int MAX_DEPTH_INSIDE = 32;

    private WallDecorations() {
    }

    /**
     * How far to move a decoration on {@code tile} along its outward direction, which is the model's +x axis turned
     * by {@code rotation}, so that it lies on the face of its wall instead of inside it. The wall is the tile's own or
     * the one on the tile behind the decoration, whose edge it may hang on.
     *
     * @param decorationX world east coordinate of the decoration's origin
     * @param decorationY world north coordinate of the decoration's origin
     */
    static int outset(Scene scene, SceneTile tile, Model decoration, int rotation, int decorationX, int decorationY) {
        if ((rotation & 0x1ff) != 0) {
            return 0;
        }
        Wall own = tile.wall;
        Wall behind = null;
        int behindX = tile.anInt2061 - outsetX(rotation, 1);
        int behindY = tile.anInt2078 - outsetY(rotation, 1);
        if (behindX >= 0 && behindY >= 0 && behindX < scene.mapSizeX && behindY < scene.mapSizeY) {
            SceneTile neighbour = scene.tileArray[tile.anInt2066][behindX][behindY];
            behind = neighbour == null ? null : neighbour.wall;
        }
        if (own == null && behind == null) {
            return 0;
        }
        int back = Integer.MAX_VALUE;
        for (int v = 0; v < decoration.vertexCount; v++) {
            back = Math.min(back, decoration.verticesX[v]);
        }
        if (back == Integer.MAX_VALUE) {
            return 0;
        }
        int face = Math.min(nearestFace(own, rotation, decorationX, decorationY, back),
                nearestFace(behind, rotation, decorationX, decorationY, back));
        return face == Integer.MAX_VALUE ? 0 : face - back;
    }

    private static int nearestFace(Wall wall, int rotation, int decorationX, int decorationY, int back) {
        if (wall == null) {
            return Integer.MAX_VALUE;
        }
        return Math.min(nearestFace(wall.primary, wall, rotation, decorationX, decorationY, back),
                nearestFace(wall.secondary, wall, rotation, decorationX, decorationY, back));
    }

    /**
     * The nearest wall vertex in front of the decoration's back, measured along the decoration's outward direction
     * from its origin, or {@link Integer#MAX_VALUE} if none lies within {@link #MAX_DEPTH_INSIDE}.
     */
    private static int nearestFace(Renderable renderable, Wall wall, int rotation, int decorationX, int decorationY, int back) {
        if (!(renderable instanceof Model)) {
            return Integer.MAX_VALUE;
        }
        Model model = (Model) renderable;
        int outwardX = outsetX(rotation, 1);
        int outwardY = outsetY(rotation, 1);
        int nearest = Integer.MAX_VALUE;
        for (int v = 0; v < model.vertexCount; v++) {
            int along = (wall.x + model.verticesX[v] - decorationX) * outwardX + (wall.y + model.verticesZ[v] - decorationY) * outwardY;
            if (along > back && along <= back + MAX_DEPTH_INSIDE) {
                nearest = Math.min(nearest, along);
            }
        }
        return nearest;
    }

    /**
     * The east component of moving {@code outset} along the outward direction of a decoration turned by a
     * multiple of a quarter turn. The client's tables hold 65535 for a sine of one, so they are rounded, not shifted.
     */
    static int outsetX(int rotation, int outset) {
        return Math.round(Model.COSINE[rotation] / 65536f) * outset;
    }

    static int outsetY(int rotation, int outset) {
        return -Math.round(Model.SINE[rotation] / 65536f) * outset;
    }
}
