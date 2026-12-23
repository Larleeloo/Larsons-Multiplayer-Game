package com.larsons.game.g3d.world;

import com.larsons.game.g3d.Camera;
import com.larsons.game.g3d.M4;
import org.junit.jupiter.api.Test;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** The world renderer's sums: what it can be asked without a graphics card. */
class WorldPartsTest {

    @Test
    void theTourPassesItsStops() {
        Tour t = new Tour(List.of(new float[]{0, 1, 0, 0, 1, -5}, new float[]{2, 1, -4, 5, 1, -4}, new float[]{2, 2, -8, 2, 2, 0}));
        Camera c = new Camera();
        t.at(0, c);
        assertEquals(0, c.x, 1e-6);
        assertEquals(Math.PI, Math.abs(c.yaw), 1e-6, "looking toward -z");
        t.at(0.5, c);
        assertEquals(2, c.x, 1e-6);
        assertEquals(-4, c.z, 1e-6);
        assertEquals(Math.PI / 2, c.yaw, 1e-6, "looking toward +x");
        t.at(1, c);
        assertEquals(-8, c.z, 1e-6);
        assertEquals(0, c.yaw, 1e-6);
        t.at(7, c);
        assertEquals(-8, c.z, 1e-6);
        // no leaps on the way
        double x = 0, z = 0;
        for (int i = 0; i <= 200; i++) {
            t.at(i / 200.0, c);
            if (i > 0) assertTrue(Math.hypot(c.x - x, c.z - z) < 0.12, "at " + i);
            x = c.x;
            z = c.z;
        }
        Tour one = new Tour(List.of(new float[]{3, 1, 3, 3, 1, 9}));
        one.at(0.4, c);
        assertEquals(3, c.x, 1e-6);
    }

    @Test
    void eachFrameIsPushedAsideByPartOfAPixel() {
        Camera c = new Camera();
        c.x = 1;
        c.y = 1.6;
        c.z = 2;
        c.yaw = 2.5;
        c.pitch = -0.1;
        c.update(16 / 9.0);
        int w = 1280, h = 720;
        float[] out = new float[16], grain = new float[4];
        double sx = 0, sy = 0;
        for (int n = 0; n < 8; n++) {
            Settle.aside(c.viewProj(), n, w, h, out, grain);
            assertTrue(Math.abs(grain[0]) <= 0.5 && Math.abs(grain[1]) <= 0.5);
            sx += grain[0];
            sy += grain[1];
            for (float[] p : new float[][]{{0, 1, 0}, {3, 0, -8}, {-1, 2, -30}}) {
                float[] a = M4.transform(c.viewProj(), p[0], p[1], p[2]), b = M4.transform(out, p[0], p[1], p[2]);
                assertEquals(grain[0], (b[0] / b[3] - a[0] / a[3]) * w / 2, 2e-3);
                assertEquals(grain[1], (b[1] / b[3] - a[1] / a[3]) * h / 2, 2e-3);
                assertEquals(a[2] / a[3], b[2] / b[3], 1e-6, "as far off as before");
            }
        }
        assertEquals(0, sx / 8, 0.08, "together they stand still");
        assertEquals(0, sy / 8, 0.08);
    }

    @Test
    void simplerCopiesAreSimplerAndCloseBy() {
        // a rolling field, 40 by 40
        int n = 40;
        ByteBuffer b = MemoryUtil.memCalloc((n + 1) * (n + 1) * Shapes.CORNER);
        try {
            for (int j = 0; j <= n; j++) {
                for (int i = 0; i <= n; i++) {
                    int v = (j * (n + 1) + i) * Shapes.CORNER;
                    b.putFloat(v, i * 0.1f).putFloat(v + 4, (float) (0.05 * Math.sin(i * 0.4) * Math.cos(j * 0.3))).putFloat(v + 8, j * 0.1f);
                    b.putInt(v + 12, Shapes.way(-0.2f * (float) (Math.cos(i * 0.4) * Math.cos(j * 0.3)), 1, 0.15f * (float) (Math.sin(i * 0.4) * Math.sin(j * 0.3))));
                }
            }
            int[] t = new int[n * n * 6];
            int o = 0;
            for (int j = 0; j < n; j++) {
                for (int i = 0; i < n; i++) {
                    int a = j * (n + 1) + i, c = a + n + 1;
                    for (int v : new int[]{a, c, a + 1, a + 1, c, c + 1}) t[o++] = v;
                }
            }
            Simpler.Level[] all = Simpler.of(b, t, new Surface("field", Map.of()));
            assertTrue(all.length >= 3 && all.length <= Simpler.MOST, all.length + " copies");
            assertEquals(t.length, all[0].triangles().length);
            assertEquals(0, all[0].off());
            for (int k = 1; k < all.length; k++) {
                assertTrue(all[k].triangles().length <= all[k - 1].triangles().length * 0.7f);
                assertTrue(all[k].off() >= all[k - 1].off());
                for (int v : all[k].triangles()) assertTrue(v >= -all[k].own().size() && v < (n + 1) * (n + 1));
            }
            // grass is thinned out, blade by blade
            Simpler.Level[] grass = Simpler.of(b, java.util.Arrays.copyOf(t, 90), new Surface("grass", Map.of("sways", true)));
            assertEquals(3, grass.length);
            assertEquals(45, grass[1].triangles().length);
        } finally {
            MemoryUtil.memFree(b);
        }
    }

    @Test
    void aSimplerColumnIsLitLikeTheColumnItself() {
        // six drums one above the other, their edges struck off, so that there is a dark joint between each two
        int round = 20, drums = 6;
        float[][] profile = {{0.27f, 0}, {0.30f, 0.015f}, {0.30f, 0.485f}, {0.27f, 0.5f}};
        ByteBuffer b = MemoryUtil.memCalloc(drums * (round * 6 + 2) * Shapes.CORNER);
        List<Integer> t = new java.util.ArrayList<>();
        try {
            int v = 0;
            for (int d = 0; d < drums; d++) {
                int first = v;
                for (int k = 0; k < 6; k++) {
                    // the four rings of its side, then the rims of its two ends, which look down and up
                    float[] p = profile[k < 4 ? k : k == 4 ? 0 : 3];
                    float up = k == 0 || k == 4 ? -1 : k == 3 || k == 5 ? 1 : 0;
                    for (int i = 0; i < round; i++, v++) {
                        double a = i * 2 * Math.PI / round + d * 0.1;
                        float x = (float) Math.cos(a), z = (float) Math.sin(a), out = k < 4 ? k == 1 || k == 2 ? 1 : 0.5f : 0;
                        corner(b, v, x * p[0], d * 0.5f + p[1], z * p[0], x * out, up, z * out, k == 1 || k == 2 ? 255 : 0);
                    }
                }
                corner(b, v++, 0, d * 0.5f, 0, 0, -1, 0, 0);
                corner(b, v++, 0, d * 0.5f + 0.5f, 0, 0, 1, 0, 0);
                for (int i = 0; i < round; i++) {
                    int j = (i + 1) % round;
                    for (int k = 0; k < 3; k++) {
                        int one = first + k * round;
                        t.addAll(List.of(one + i, one + round + i, one + j, one + j, one + round + i, one + round + j));
                    }
                    t.addAll(List.of(v - 2, first + 4 * round + i, first + 4 * round + j, v - 1, first + 5 * round + j, first + 5 * round + i));
                }
            }
            Simpler.Level[] all = Simpler.of(b, t.stream().mapToInt(i -> i).toArray(), new Surface("stone", Map.of()));
            assertTrue(all.length >= 3, all.length + " copies");
            for (Simpler.Level l : all) {
                int wide = 0;
                for (int i = 0; i < l.triangles().length; i += 3) {
                    double[] p = new double[9], way = new double[3];
                    for (int k = 0; k < 9; k++) p[k] = b.getFloat(place(l, i + k / 3) * Shapes.CORNER + k % 3 * 4);
                    for (int k = 0; k < 3; k++) {
                        int m = (k + 1) % 3, n = (k + 2) % 3;
                        way[k] = (p[3 + m] - p[m]) * (p[6 + n] - p[n]) - (p[3 + n] - p[n]) * (p[6 + m] - p[m]);
                    }
                    double size = Math.sqrt(way[0] * way[0] + way[1] * way[1] + way[2] * way[2]);
                    // the wide faces of its side, upright
                    if (size < 0.01 || Math.abs(way[1]) > 0.3 * size) continue;
                    wide++;
                    for (int k = 0; k < 3; k++) {
                        int c = l.triangles()[i + k], w = c < 0 ? l.own().get(-1 - c).way() : b.getInt(c * Shapes.CORNER + 12), like = c < 0 ? l.own().get(-1 - c).like() : c;
                        double along = ((w << 22 >> 22) * way[0] + (w << 12 >> 22) * way[1] + (w << 2 >> 22) * way[2]) / 511 / size;
                        assertTrue(along > 0.75, "off " + l.off() + ": a face's corner looks " + along + " its way");
                        assertEquals(255, b.get(like * Shapes.CORNER + 28) & 255, "off " + l.off() + ": it is as dark as the joint");
                    }
                }
                assertTrue(wide >= 6, wide + " faces round about");
            }
        } finally {
            MemoryUtil.memFree(b);
        }
    }

    private static int place(Simpler.Level l, int i) {
        int c = l.triangles()[i];
        return c < 0 ? l.own().get(-1 - c).corner() : c;
    }

    private static void corner(ByteBuffer b, int v, float x, float y, float z, float wx, float wy, float wz, int open) {
        int at = v * Shapes.CORNER;
        b.putFloat(at, x).putFloat(at + 4, y).putFloat(at + 8, z).putInt(at + 12, Shapes.way(wx, wy, wz)).put(at + 28, (byte) open).put(at + 29, (byte) open);
    }

    @Test
    void theNoiseRepeatsAndIsEven() {
        int[] p = new int[512];
        Random r = new Random(2);
        for (int i = 0; i < 256; i++) p[i] = p[i + 256] = r.nextInt(256);
        for (int i = 0; i < 200; i++) {
            double x = r.nextDouble() * 8, y = r.nextDouble() * 8, z = r.nextDouble() * 8, v = Noise.perlin(p, x, y, z, 8);
            assertEquals(v, Noise.perlin(p, x + 8, y, z, 8), 1e-9);
            assertEquals(v, Noise.perlin(p, x, y + 8, z + 8, 8), 1e-9);
            assertTrue(Math.abs(v) <= 1.05);
        }
        byte[] all = Noise.make();
        assertEquals(Noise.SIZE * Noise.SIZE * Noise.SIZE * 2, all.length);
        long sum = 0;
        for (int i = 0; i < all.length; i += 2) sum += all[i] & 255;
        assertEquals(127.5, sum / (all.length / 2.0), 3);
    }

    @Test
    void qualitiesGoUp() {
        Quality[] all = Quality.values();
        for (int i = 1; i < all.length; i++) {
            Quality a = all[i - 1], b = all[i];
            assertTrue(a.scale <= b.scale && a.samples <= b.samples && a.halvings >= b.halvings && a.slant <= b.slant && a.shadowMap <= b.shadowMap
                    && a.lampShadow <= b.lampShadow && a.moonShadow <= b.moonShadow && a.moving <= b.moving && a.shade <= b.shade && a.fogAcross <= b.fogAcross
                    && a.fogDeep <= b.fogDeep && a.contact <= b.contact && a.mirror <= b.mirror && a.lamps <= b.lamps && a.particles <= b.particles
                    && a.detail <= b.detail && a.far <= b.far, a.label + " to " + b.label);
        }
        assertEquals(Quality.ULTRA, Quality.of("ultra", Quality.LOW));
        assertEquals(Quality.MEDIUM, Quality.of("Medium", Quality.LOW));
        assertEquals(Quality.LOW, Quality.of("", Quality.LOW));
        assertEquals(Quality.LOW, Quality.of(null, Quality.LOW));
    }

    @Test
    void aCardIsGuessedAt() {
        assertEquals(Quality.HIGH, Quality.suits("NVIDIA GeForce GTX 1060 6GB/PCIe/SSE2", false));
        assertEquals(Quality.HIGH, Quality.suits("NVIDIA GeForce RTX 4070 Laptop GPU/PCIe/SSE2", false));
        assertEquals(Quality.MEDIUM, Quality.suits("NVIDIA GeForce GT 1030/PCIe/SSE2", false));
        assertEquals(Quality.MEDIUM, Quality.suits("NVIDIA GeForce MX450/PCIe/SSE2", false));
        assertEquals(Quality.MEDIUM, Quality.suits("GeForce 940M/PCIe/SSE2", false));
        assertEquals(Quality.HIGH, Quality.suits("AMD Radeon RX 6600 XT", false));
        assertEquals(Quality.HIGH, Quality.suits("Radeon (TM) RX 580 Series", false));
        assertEquals(Quality.LOW, Quality.suits("AMD Radeon(TM) Graphics", false));
        assertEquals(Quality.LOW, Quality.suits("Intel(R) UHD Graphics 620", false));
        assertEquals(Quality.LOW, Quality.suits("Mesa Intel(R) Iris(R) Xe Graphics (TGL GT2)", false));
        assertEquals(Quality.MEDIUM, Quality.suits("Intel(R) Arc(TM) Graphics", false));
        assertEquals(Quality.HIGH, Quality.suits("Intel(R) Arc(TM) A750 Graphics", false));
        assertEquals(Quality.MEDIUM, Quality.suits("Apple M2", false));
        assertEquals(Quality.LOW, Quality.suits("llvmpipe (LLVM 15.0.7, 256 bits)", true));
        assertEquals(Quality.MEDIUM, Quality.suits(null, false));
    }
}
