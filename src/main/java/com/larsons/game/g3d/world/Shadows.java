package com.larsons.game.g3d.world;

import com.larsons.game.g3d.M4;

import java.util.ArrayList;
import java.util.List;

import static org.lwjgl.opengl.GL33C.*;

/**
 * The shadows of every lamp in a room, in one big picture of distances cut into tiles. A lamp has six, one for each way
 * it can shine; one that is aimed has a single larger one, and so has the moon. What does not move - the room - is drawn into them once, as the player walks in, and
 * stays; what moves is drawn every frame into tiles of its own for the few lamps where it shows most, and a surface is
 * in shadow when either says so. So a room may have dozens of lamps with shadows for the price of the moving few.
 */
final class Shadows implements AutoCloseable {

    /** Who draws what stands in the light: everything that can be seen through {@code matrix} and is near {@code at}. */
    interface Casters {
        void draw(float[] matrix, float[] at, float reach);
    }

    /** Which way is right, up and ahead in each of a lamp's six tiles ({@link Glsl#LIGHT} reads them the same way). */
    private static final float[][] FACES = {
            {0, 0, -1, 0, 1, 0, 1, 0, 0}, {0, 0, 1, 0, 1, 0, -1, 0, 0}, {1, 0, 0, 0, 0, -1, 0, 1, 0},
            {1, 0, 0, 0, 0, 1, 0, -1, 0}, {1, 0, 0, 0, 1, 0, 0, 0, 1}, {-1, 0, 0, 0, 1, 0, 0, 0, -1}};

    final int size;
    final int texture;
    private final int fbo;
    /** What is still free: x, y, width, height. */
    private final List<int[]> free = new ArrayList<>();
    /** Each block given out: x, y of its first tile and a tile's width, in texture units; how many texels that is (below 0: it is one tile). */
    private final List<float[]> boxes = new ArrayList<>();
    /** The blocks given back. */
    private final List<Integer> spare = new ArrayList<>();

    Shadows(int size) {
        this.size = size;
        texture = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, texture);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_DEPTH_COMPONENT24, size, size, 0, GL_DEPTH_COMPONENT, GL_FLOAT, 0L);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_COMPARE_MODE, GL_COMPARE_REF_TO_TEXTURE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_COMPARE_FUNC, GL_LEQUAL);
        glBindTexture(GL_TEXTURE_2D, 0);
        fbo = glGenFramebuffers();
        glBindFramebuffer(GL_FRAMEBUFFER, fbo);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, texture, 0);
        glDrawBuffer(GL_NONE);
        glReadBuffer(GL_NONE);
        int ok = glCheckFramebufferStatus(GL_FRAMEBUFFER);
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        if (ok != GL_FRAMEBUFFER_COMPLETE) throw new IllegalStateException("the shadow map is not usable: " + ok);
        clear();
    }

    /** Give everything back: another room. */
    void clear() {
        free.clear();
        free.add(new int[]{0, 0, size, size});
        boxes.clear();
        spare.clear();
    }

    /** A free corner {@code w} by {@code h}: its place, or null when there is no room left. */
    int[] take(int w, int h) {
        int best = -1;
        long least = Long.MAX_VALUE;
        for (int i = 0; i < free.size(); i++) {
            int[] f = free.get(i);
            if (f[2] < w || f[3] < h) continue;
            long waste = Math.min(f[2] - w, f[3] - h) * 65536L + Math.max(f[2] - w, f[3] - h);
            if (waste < least) {
                least = waste;
                best = i;
            }
        }
        if (best < 0) return null;
        int[] f = free.remove(best);
        // what is left of it, cut so that the larger piece stays whole
        if (f[2] - w > f[3] - h) {
            put(f[0] + w, f[1], f[2] - w, f[3]);
            put(f[0], f[1] + h, w, f[3] - h);
        } else {
            put(f[0], f[1] + h, f[2], f[3] - h);
            put(f[0] + w, f[1], f[2] - w, h);
        }
        return new int[]{f[0], f[1]};
    }

    private void put(int x, int y, int w, int h) {
        if (w > 0 && h > 0) free.add(new int[]{x, y, w, h});
    }

    /** A block of six tiles for a lamp, each {@code tile} texels wide (smaller if that is all there is): its number, or -1. */
    int lamp(int tile) {
        for (int n = tile; n >= 64; n = n * 3 / 4 / 32 * 32) {
            for (int i = 0; i < spare.size(); i++) if (boxes.get(spare.get(i))[3] == n) return spare.remove(i);
            int[] at = take(n * 3, n * 2);
            if (at == null) continue;
            boxes.add(new float[]{at[0] / (float) size, at[1] / (float) size, n / (float) size, n});
            return boxes.size() - 1;
        }
        return -1;
    }

    /** A single tile for an aimed lamp, {@code texels} wide or as wide as there is room for: its number, or -1. */
    int aimed(int texels) {
        for (int n = texels; n >= 128; n = n * 3 / 4 / 32 * 32) {
            for (int i = 0; i < spare.size(); i++) if (boxes.get(spare.get(i))[3] == -n) return spare.remove(i);
            int[] at = take(n, n);
            if (at == null) continue;
            boxes.add(new float[]{at[0] / (float) size, at[1] / (float) size, n / (float) size, -n});
            return boxes.size() - 1;
        }
        return -1;
    }

    /** Give a block back: its lamp has gone out. */
    void free(int number) {
        spare.add(number);
    }

    /** A block's place, as the shader wants it. An aimed lamp in a block of six has a tile twice as wide in it. */
    float[] box(int number, boolean aimed) {
        float[] b = boxes.get(number);
        return aimed && b[3] > 0 ? new float[]{b[0], b[1], b[2] * 2, -b[3] * 2} : b;
    }

    /** Ready to draw distances; {@link #end} when done. */
    void begin() {
        glBindFramebuffer(GL_FRAMEBUFFER, fbo);
        glEnable(GL_DEPTH_TEST);
        glDepthFunc(GL_LEQUAL);
        glDepthMask(true);
        glEnable(GL_SCISSOR_TEST);
        glDisable(GL_CULL_FACE);
        glDisable(GL_BLEND);
        glEnable(GL_POLYGON_OFFSET_FILL);
        glPolygonOffset(1.1f, 4f);
    }

    void end() {
        glDisable(GL_POLYGON_OFFSET_FILL);
        glDisable(GL_SCISSOR_TEST);
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
    }

    /** All that stands round lamp {@code l} into block {@code number}. */
    void draw(int number, Lamp l, Casters casters) {
        float[] b = box(number, l.aimed()), at = {l.x, l.y, l.z};
        float x = l.x, y = l.y, z = l.z, reach = l.reach;
        int n = Math.round(Math.abs(b[3])), x0 = Math.round(b[0] * size), y0 = Math.round(b[1] * size);
        if (l.aimed()) {
            tile(x0, y0, n, n);
            casters.draw(aimed(l, n), at, reach);
            return;
        }
        for (int f = 0; f < 6; f++) {
            tile(x0 + f % 3 * n, y0 + f / 3 * n, n, n);
            casters.draw(face(f, x, y, z, l.near(), reach, n), at, reach);
        }
    }

    void tile(int x, int y, int w, int h) {
        glViewport(x, y, w, h);
        glScissor(x, y, w, h);
        glClear(GL_DEPTH_BUFFER_BIT);
    }

    /** What an aimed lamp sees. */
    static float[] aimed(Lamp l, int texels) {
        boolean steep = Math.abs(l.wayY) >= 0.99f;
        // (right: across the way it shines and level; up: across both)
        float rx = steep ? 0 : -l.wayZ, ry = steep ? l.wayZ : 0, rz = steep ? -l.wayY : l.wayX, d = (float) Math.sqrt(rx * rx + ry * ry + rz * rz);
        rx /= d;
        ry /= d;
        rz /= d;
        float[] a = {rx, ry, rz, ry * l.wayZ - rz * l.wayY, rz * l.wayX - rx * l.wayZ, rx * l.wayY - ry * l.wayX, l.wayX, l.wayY, l.wayZ};
        return face(a, l.spread(), l.x, l.y, l.z, l.near(), l.reach, texels);
    }

    /** What face {@code f} of a lamp sees: a little more than its sixth of the world, for a soft edge to read. */
    static float[] face(int f, float x, float y, float z, float near, float reach, int texels) {
        return face(FACES[f], 1, x, y, z, near, reach, texels);
    }

    private static float[] face(float[] a, float spread, float x, float y, float z, float near, float reach, int texels) {
        float[] m = new float[16];
        float k = 1 / (spread * (1 + 6f / texels)), p = (reach + near) / (reach - near), q = -2 * reach * near / (reach - near);
        for (int c = 0; c < 3; c++) {
            m[c * 4] = a[c] * k;
            m[c * 4 + 1] = a[3 + c] * k;
            m[c * 4 + 2] = a[6 + c] * p;
            m[c * 4 + 3] = a[6 + c];
        }
        for (int r = 0; r < 4; r++) m[12 + r] = -(m[r] * x + m[4 + r] * y + m[8 + r] * z);
        m[14] += q;
        return m;
    }

    /**
     * From the world to the picture of distances and back out as a place in this texture: {@code matrix} (what a tile
     * was drawn with) followed by the tile's own place.
     */
    float[] map(float[] matrix, int x, int y, int w, int h) {
        float s = 1f / size;
        float[] t = {w * s / 2, 0, 0, 0, 0, h * s / 2, 0, 0, 0, 0, 0.5f, 0, (x + w / 2f) * s, (y + h / 2f) * s, 0.5f, 1};
        return M4.mul(t, matrix);
    }

    @Override
    public void close() {
        glDeleteFramebuffers(fbo);
        glDeleteTextures(texture);
    }
}
