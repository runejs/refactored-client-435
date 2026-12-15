package org.runejs.harness;

import org.runejs.client.Game;
import org.runejs.client.MovedStatics;
import org.runejs.client.media.renderable.actor.Player;
import org.runejs.client.scene.Point3d;
import org.runejs.client.scene.SceneCamera;
import org.runejs.client.scene.camera.CameraRotation;
import org.runejs.client.scene.camera.CutsceneCamera;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Where the cutscene camera is, in the terms a cutscene script is written in, so that a scene can assert it.
 *
 * The server places the camera with region-local tiles (bytes relative to the client's region base) and a height
 * above the floor of the player's level; the client centres each target on its tile and eases towards it every loop.
 * This reports the camera's position both ways (absolute world tile and region-local tile, plus the offset within
 * the tile) with the same height convention, its yaw and pitch, where it is moving and looking to, and any shake.
 * Positions and angles are where the camera was put; a shake moves the picture, not the camera.
 */
final class CutsceneCameraView {
    /**
     * The loaded region is 104 tiles across; region-local coordinates are 0 to 103.
     */
    static final int REGION_SIZE = 104;
    private static final int TILE = 128;
    private static final String[] SHAKE_CHANNELS = {"eastWest", "upDown", "northSouth", "yaw", "pitch"};

    private CutsceneCameraView() {
    }

    static Map<String, Object> describe() {
        CutsceneCamera camera = Game.cutsceneCamera;
        Map<String, Object> json = Json.object();
        json.put("active", Player.cutsceneActive);

        Point3d at = camera.getUnshakenPosition();
        Map<String, Object> position = tile(at.x, at.y);
        position.put("fineX", at.x & (TILE - 1));
        position.put("fineY", at.y & (TILE - 1));
        position.put("heightAboveFloor", Game.currentScene.getFloorDrawHeight(Player.worldLevel, at.x, at.y) - at.z);
        json.put("position", position);

        CameraRotation rotation = camera.getUnshakenRotation();
        json.put("yaw", rotation.yaw);
        json.put("pitch", rotation.pitch);
        json.put("moveTo", target(camera.getMoveTo()));
        json.put("lookAt", target(camera.getLookAt()));

        List<Object> shakes = new ArrayList<Object>();
        for (int channel = 0; channel < SHAKE_CHANNELS.length; channel++) {
            if (SceneCamera.customCameraActive[channel]) {
                Map<String, Object> shake = Json.object();
                shake.put("channel", SHAKE_CHANNELS[channel]);
                shake.put("jitter", SceneCamera.customCameraJitter[channel]);
                shake.put("amplitude", SceneCamera.customCameraAmplitude[channel]);
                shake.put("frequency", SceneCamera.customCameraFrequency[channel]);
                shakes.add(shake);
            }
        }
        json.put("shake", shakes);
        json.put("region", region());
        return json;
    }

    /**
     * The region-local tile the server has to send to put the camera over an absolute world tile, and whether that
     * tile is in the loaded region at all.
     */
    static Map<String, Object> localTile(int worldX, int worldY) {
        int localX = worldX - MovedStatics.baseX;
        int localY = worldY - MovedStatics.baseY;
        Map<String, Object> json = Json.object();
        json.put("x", worldX);
        json.put("y", worldY);
        json.put("localX", localX);
        json.put("localY", localY);
        json.put("inRegion", localX >= 0 && localY >= 0 && localX < REGION_SIZE && localY < REGION_SIZE);
        json.put("region", region());
        return json;
    }

    /**
     * A target as the server sent it: the client stores it as the centre of a region-local tile and the height above
     * the floor unchanged.
     */
    private static Map<String, Object> target(Point3d point) {
        Map<String, Object> json = tile(point.x, point.y);
        json.put("heightAboveFloor", point.z);
        return json;
    }

    private static Map<String, Object> tile(int sceneX, int sceneY) {
        int localX = sceneX >> 7;
        int localY = sceneY >> 7;
        Map<String, Object> json = Json.object();
        json.put("x", MovedStatics.baseX + localX);
        json.put("y", MovedStatics.baseY + localY);
        json.put("level", Player.worldLevel);
        json.put("localX", localX);
        json.put("localY", localY);
        return json;
    }

    private static Map<String, Object> region() {
        Map<String, Object> json = Json.object();
        json.put("baseX", MovedStatics.baseX);
        json.put("baseY", MovedStatics.baseY);
        json.put("size", REGION_SIZE);
        return json;
    }
}
