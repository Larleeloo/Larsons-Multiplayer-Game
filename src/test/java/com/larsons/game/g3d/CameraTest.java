package com.larsons.game.g3d;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** The camera: what it points at lands where it says. */
class CameraTest {

    @Test
    void aRayThroughAPlaceOnTheScreenLandsThereAgainHoweverTheHeadIsTilted() {
        Random r = new Random(3);
        for (int n = 0; n < 200; n++) {
            Camera c = new Camera();
            c.x = r.nextDouble() * 20 - 10;
            c.y = r.nextDouble() * 4;
            c.z = r.nextDouble() * 20 - 10;
            c.yaw = r.nextDouble() * 6 - 3;
            c.pitch = r.nextDouble() * 2.4 - 1.2;
            c.roll = n % 2 == 0 ? 0 : r.nextDouble() - 0.5;
            c.horizontalFov(60 + r.nextDouble() * 50, 16 / 9.0);
            c.update(16 / 9.0);
            double px = r.nextDouble() * 1280, py = r.nextDouble() * 720;
            double[] d = c.ray(px, py, 1280, 720);
            float[] at = c.project(c.x + d[0] * 5, c.y + d[1] * 5, c.z + d[2] * 5, 1280, 720);
            assertNotNull(at);
            assertEquals(px, at[0], 0.05, "turn " + n);
            assertEquals(py, at[1], 0.05, "turn " + n);
        }
    }

    @Test
    void aHeadTiltedToTheRightSeesItsRightGoUp() {
        Camera c = new Camera();
        c.roll = 0.2;
        c.update(16 / 9.0);
        // (looking toward +z, -x is to the right)
        float[] right = c.project(-1, 0, 5, 1280, 720), left = c.project(1, 0, 5, 1280, 720);
        assertTrue(right[0] > 640 && left[0] < 640);
        assertTrue(right[1] < 360 && left[1] > 360, "the right end of a level line is higher on the screen");
    }
}
