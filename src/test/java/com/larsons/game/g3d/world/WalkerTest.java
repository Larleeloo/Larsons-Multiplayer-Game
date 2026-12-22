package com.larsons.game.g3d.world;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Walking: up steps, along walls, over grass, not into holes. */
class WalkerTest {

    /** A floor with a hole in it, a wall across at x = 3, a low step at z = 4, a high one at z = -4, and grass at x = -3. */
    private static Walker walker(float[] within) {
        SmallRoom r = new SmallRoom();
        r.flat("stone", -10, 0, -2, 0, 0, 12, 20, 0, 0, 8).flat("stone", -10, 0, -10, 0, 0, 8, 8, 0, 0, 8).flat("stone", 0, 0, -10, 0, 0, 8, 10, 0, 0, 8);
        r.flat("stone", -2, -1.5, -10, 0, 0, 8, 2, 0, 0, 2);                    // (the hole's floor: x -2 to 0, z -10 to -2)
        r.box("stone", 3, 0, -1.9, 3.4, 3, 9, false, 6);
        r.box("stone", -10, -0.5, 4, 2.4, 0.35, 9, false, 6);
        r.box("stone", -10, -0.5, -9, -5, 0.9, -4, false, 6);
        int solid = r.triangles().length / 3;
        r.flat("grass", -3, 0, -3, 0, 0, 5, 0, 0.6, 0, 1);
        float[] p = r.places();
        int[] t = r.triangles();
        return new Walker(Bvh.of(p, t), p, t, i -> i >= solid, within);
    }

    private static void go(Walker w, double dx, double dz) {
        for (int i = 0; i < 60; i++) {
            w.walk(dx / 60, dz / 60);
            w.update(1 / 60.0);
        }
    }

    @Test
    void anOpenFloorIsWalkedAsAsked() {
        Walker w = walker(null);
        assertTrue(w.stand(0, 0, 1));
        go(w, 1.5, -1);
        assertEquals(1.5, w.x, 1e-6);
        assertEquals(-1, w.z, 1e-6);
        assertEquals(0, w.y, 1e-3);
    }

    @Test
    void aWallStopsAndIsSlidAlong() {
        Walker w = walker(null);
        w.stand(0, 0, 1);
        go(w, 6, 0);
        assertEquals(3 - Walker.WIDE, w.x, 0.02);
        assertEquals(0, w.z, 0.02);
        go(w, 4, 2);
        assertEquals(3 - Walker.WIDE, w.x, 0.02);
        assertEquals(2, w.z, 0.05);
        // (in one great leap as well)
        w.walk(40, 0);
        assertEquals(3 - Walker.WIDE, w.x, 0.02);
    }

    @Test
    void aLowStepIsClimbedAHighOneIsNot() {
        Walker w = walker(null);
        w.stand(0, 1, 1);
        go(w, 0, 5);
        assertEquals(6, w.z, 1e-6);
        assertEquals(0.35, w.y, 1e-3);
        assertEquals(0.35, w.ride, 0.05);
        go(w, 0, -5);
        assertEquals(0, w.y, 1e-3);
        w.stand(-7, 0, 1);
        go(w, 0, -8);
        assertEquals(-4 + Walker.WIDE, w.z, 0.03);
        assertEquals(0, w.y, 1e-3);
    }

    @Test
    void aHoleIsWalkedRound() {
        Walker w = walker(null);
        w.stand(-1, 0, 1);
        go(w, 0, -6);
        assertTrue(w.z > -2.3 && w.y > -0.01, "fell in: " + w.y + " at " + w.z);
        go(w, 3, -3);
        assertEquals(0, w.y, 1e-3);
        assertTrue(w.x > 1.5, "along its edge");
    }

    @Test
    void grassGivesWay() {
        Walker w = walker(null);
        w.stand(-1.5, 0, 1);
        go(w, -3, 0);
        assertEquals(-4.5, w.x, 1e-6);
        w.stand(-3, 0, 1);
        assertEquals(0, w.y, 1e-3);
    }

    @Test
    void theBoundsHold() {
        Walker w = walker(new float[]{-2, -1, 1, 2});
        w.stand(0, 0, 1);
        go(w, -9, 9);
        assertEquals(-2, w.x, 1e-6);
        assertEquals(2, w.z, 1e-6);
    }

    @Test
    void theNearestPointOfATriangleIsNearest() {
        Random r = new Random(9);
        double[] q = new double[3];
        for (int i = 0; i < 300; i++) {
            double[] v = r.doubles(12, -1, 1).toArray();
            Walker.closest(v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8], v[9], v[10], v[11], q);
            double least = Double.MAX_VALUE;
            for (int a = 0; a <= 60; a++) {
                for (int b = 0; a + b <= 60; b++) {
                    double s = a / 60.0, t = b / 60.0, d = 0;
                    for (int k = 0; k < 3; k++) d += sq(v[k] + (v[3 + k] - v[k]) * s + (v[6 + k] - v[k]) * t - v[9 + k]);
                    least = Math.min(least, d);
                }
            }
            double is = sq(q[0] - v[9]) + sq(q[1] - v[10]) + sq(q[2] - v[11]);
            assertTrue(is <= least + 1e-9 && Math.sqrt(least) - Math.sqrt(is) < 0.03, "triangle " + i);
        }
    }

    private static double sq(double v) {
        return v * v;
    }
}
