package com.larsons.game.g3d.world;

import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.Random;
import java.util.stream.IntStream;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Smooth uneven noise in a block of pixels that repeats every way, for dirt, damp, drifting fog, clouds and flames.
 * Perlin's, as Blender makes it and as evenly spread around a half, so that what the rooms' kit says of patches ("wet:
 * 0.62") covers as much of a floor here as in its pictures.
 *
 * <p>Red: three octaves, each 0.62 as strong as the last; green: the same at 0.6, a little flatter, for fine grain.
 */
final class Noise {

    private Noise() {}

    /** Pixels a side, and how many of the noise's own cells they span. */
    static final int SIZE = 128, CELLS = 16;

    /** The block's pixels, two bytes each. */
    static byte[] make() {
        byte[] out = new byte[SIZE * SIZE * SIZE * 2];
        int[][] hash = new int[6][];
        Random r = new Random(7);
        for (int i = 0; i < hash.length; i++) {
            int[] p = new int[512];
            for (int k = 0; k < 256; k++) p[k] = k;
            for (int k = 255; k > 0; k--) {
                int j = r.nextInt(k + 1), t = p[k];
                p[k] = p[j];
                p[j] = t;
            }
            for (int k = 0; k < 256; k++) p[k + 256] = p[k];
            hash[i] = p;
        }
        IntStream.range(0, SIZE).parallel().forEach(z -> {
            int o = z * SIZE * SIZE * 2;
            for (int y = 0; y < SIZE; y++) {
                for (int x = 0; x < SIZE; x++) {
                    double a = 0, b = 0, ka = 1, kb = 1, sa = 0, sb = 0;
                    for (int i = 0; i < 3; i++) {
                        int n = CELLS << i;
                        double s = n / (double) SIZE;
                        a += ka * perlin(hash[i], x * s, y * s, z * s, n);
                        b += kb * perlin(hash[3 + i], x * s, y * s, z * s, n);
                        sa += ka;
                        sb += kb;
                        ka *= 0.62;
                        kb *= 0.6;
                    }
                    out[o++] = to(a / sa * 0.5 + 0.5);
                    // (the two finer octaves it has in Blender and not here would even it out by so much)
                    out[o++] = to(b / sb * 0.5 * 0.868 + 0.5);
                }
            }
        });
        return out;
    }

    private static byte to(double v) {
        return (byte) Math.max(0, Math.min(255, Math.round(v * 255)));
    }

    /** Perlin's improved noise at (x, y, z), repeating every {@code n} cells: about -1 to 1. */
    static double perlin(int[] p, double x, double y, double z, int n) {
        int xi = (int) Math.floor(x), yi = (int) Math.floor(y), zi = (int) Math.floor(z);
        double fx = x - xi, fy = y - yi, fz = z - zi, u = ease(fx), v = ease(fy), w = ease(fz);
        double sum = 0;
        for (int c = 0; c < 8; c++) {
            int cx = c & 1, cy = c >> 1 & 1, cz = c >> 2;
            int h = p[p[p[Math.floorMod(xi + cx, n) & 255] + (Math.floorMod(yi + cy, n) & 255)] + (Math.floorMod(zi + cz, n) & 255)] & 15;
            double dx = fx - cx, dy = fy - cy, dz = fz - cz;
            double a = h < 8 ? dx : dy, b = h < 4 ? dy : h == 12 || h == 14 ? dx : dz;
            double g = ((h & 1) != 0 ? -a : a) + ((h & 2) != 0 ? -b : b);
            sum += g * (cx == 1 ? u : 1 - u) * (cy == 1 ? v : 1 - v) * (cz == 1 ? w : 1 - w);
        }
        return sum * 0.982;
    }

    private static double ease(double t) {
        return t * t * t * (t * (t * 6 - 15) + 10);
    }

    /** On the card. */
    static int texture() {
        byte[] px = make();
        ByteBuffer b = MemoryUtil.memAlloc(px.length);
        b.put(px).flip();
        int id = glGenTextures();
        glBindTexture(GL_TEXTURE_3D, id);
        glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
        glTexImage3D(GL_TEXTURE_3D, 0, GL_RG8, SIZE, SIZE, SIZE, 0, GL_RG, GL_UNSIGNED_BYTE, b);
        glPixelStorei(GL_UNPACK_ALIGNMENT, 4);
        MemoryUtil.memFree(b);
        glGenerateMipmap(GL_TEXTURE_3D);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_S, GL_REPEAT);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_T, GL_REPEAT);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_R, GL_REPEAT);
        glBindTexture(GL_TEXTURE_3D, 0);
        return id;
    }
}
