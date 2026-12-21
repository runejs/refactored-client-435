package org.runejs.client.scene.camera;

import org.runejs.client.media.renderable.Model;

public class CameraRotation {
    public final int yaw;
    public final int yawSine;
    public final int yawCosine;
    public final int pitch;
    public final int pitchSine;
    public final int pitchCosine;

    /**
     * @param yaw   any angle, in the client's 2048 steps a turn; a shake's offset goes negative, and it is wrapped
     * @param pitch the camera's pitch, or, for a shake's offset, how far it moves the pitch (which may be negative);
     *              its sine is the wrapped angle's, and a camera clamps the pitch it ends up with
     */
    public CameraRotation(int yaw, int pitch) {
        this.yaw = yaw & 0x7ff;
        this.pitch = pitch;

        pitchSine = Model.SINE[pitch & 0x7ff];
        pitchCosine = Model.COSINE[pitch & 0x7ff];
        yawSine = Model.SINE[this.yaw];
        yawCosine = Model.COSINE[this.yaw];
    }

    public CameraRotation add(CameraRotation other) {
        return new CameraRotation(yaw + other.yaw, pitch + other.pitch);
    }

    public CameraRotation addPitch(int pitch) {
        return new CameraRotation(this.yaw, this.pitch + pitch);
    }

    public CameraRotation addYaw(int yaw) {
        return new CameraRotation(this.yaw + yaw, this.pitch);
    }
}
