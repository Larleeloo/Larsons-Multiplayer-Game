package com.larsons.game.g3d.world;

import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/** Rays through a heap of triangles meet what they would if every one of them were looked at. */
class BvhTest {

    private final Random random = new Random(11);
    private final int count = 4000;
    private final float[] places = new float[count * 9];
    private final int[] triangles = new int[count * 3];
    private final Bvh tree;

    BvhTest() {
        for (int t = 0; t < count; t++) {
            // (small ones and a few large, some of them flat along an axis)
            float x = at(), y = at(), z = at(), size = random.nextInt(20) == 0 ? 6 : 0.5f;
            for (int c = 0; c < 3; c++) {
                places[t * 9 + c * 3] = x + size * (random.nextFloat() - 0.5f);
                places[t * 9 + c * 3 + 1] = t % 9 == 0 ? y : y + size * (random.nextFloat() - 0.5f);
                places[t * 9 + c * 3 + 2] = z + size * (random.nextFloat() - 0.5f);
                triangles[t * 3 + c] = t * 3 + c;
            }
        }
        tree = Bvh.of(places, triangles);
    }

    private float at() {
        return random.nextFloat() * 20 - 10;
    }

    @Test
    void theNearestIsMet() {
        assertEquals(count, tree.size());
        Bvh.Hit h = new Bvh.Hit();
        int met = 0;
        for (int i = 0; i < 1500; i++) {
            float ox = at() * 1.3f, oy = at() * 1.3f, oz = at() * 1.3f, dx = at(), dy = at(), dz = at();
            if (i % 5 == 0) dx = 0;
            if (i % 7 == 0) dy = 0;
            float l = (float) Math.sqrt(dx * dx + dy * dy + dz * dz), reach = 3 + random.nextFloat() * 20;
            dx /= l;
            dy /= l;
            dz /= l;
            float best = reach;
            int who = -1;
            for (int t = 0; t < count; t++) {
                float d = meet(t, ox, oy, oz, dx, dy, dz);
                if (d < best) {
                    best = d;
                    who = t;
                }
            }
            boolean hit = tree.hit(ox, oy, oz, dx, dy, dz, reach, h);
            assertEquals(who >= 0, hit, "ray " + i);
            assertEquals(who >= 0, tree.blocked(ox, oy, oz, dx, dy, dz, reach, new Bvh.Hit()), "ray " + i + ", asked only whether");
            if (!hit) continue;
            met++;
            assertEquals(best, h.t, 1e-3);
            assertEquals(who, h.triangle);
            assertEquals(1, h.nx * h.nx + h.ny * h.ny + h.nz * h.nz, 1e-4);
            assertEquals(h.nx * dx + h.ny * dy + h.nz * dz > 0, h.back);
        }
        assertTrue(met > 300, met + " rays met anything");
    }

    private float meet(int t, float ox, float oy, float oz, float dx, float dy, float dz) {
        int o = t * 9;
        double[] a = new double[3], b = new double[3], s = new double[3];
        for (int k = 0; k < 3; k++) {
            a[k] = places[o + 3 + k] - places[o + k];
            b[k] = places[o + 6 + k] - places[o + k];
        }
        s[0] = ox - places[o];
        s[1] = oy - places[o + 1];
        s[2] = oz - places[o + 2];
        double px = dy * b[2] - dz * b[1], py = dz * b[0] - dx * b[2], pz = dx * b[1] - dy * b[0], det = a[0] * px + a[1] * py + a[2] * pz;
        if (Math.abs(det) < 1e-12) return Float.MAX_VALUE;
        double u = (s[0] * px + s[1] * py + s[2] * pz) / det;
        double qx = s[1] * a[2] - s[2] * a[1], qy = s[2] * a[0] - s[0] * a[2], qz = s[0] * a[1] - s[1] * a[0], v = (dx * qx + dy * qy + dz * qz) / det;
        double d = (b[0] * qx + b[1] * qy + b[2] * qz) / det;
        return u < 0 || v < 0 || u + v > 1 || d < 1e-5 ? Float.MAX_VALUE : (float) d;
    }

    @Test
    void everythingInABoxIsFound() {
        for (int i = 0; i < 60; i++) {
            float[] lo = {at(), at(), at()}, hi = {lo[0] + random.nextFloat() * 4, lo[1] + random.nextFloat() * 4, lo[2] + random.nextFloat() * 4};
            TreeSet<Integer> found = new TreeSet<>(), there = new TreeSet<>();
            tree.within(lo, hi, t -> assertTrue(found.add(t), "told once"));
            for (int t = 0; t < count; t++) {
                boolean in = true;
                for (int k = 0; k < 3; k++) {
                    float a = places[t * 9 + k], b = places[t * 9 + 3 + k], c = places[t * 9 + 6 + k];
                    in &= Math.min(a, Math.min(b, c)) <= hi[k] && Math.max(a, Math.max(b, c)) >= lo[k];
                }
                if (in) there.add(t);
            }
            assertEquals(there, found);
        }
    }
}
