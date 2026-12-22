package com.larsons.game.g3d.world;

import org.lwjgl.system.MemoryUtil;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.Arrays;
import java.util.List;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Which lamps light what. What the camera sees is cut into cells - {@link #ACROSS} by {@link #DOWN} on the screen,
 * {@link #DEEP} in depth, longer the farther off - and each cell keeps the numbers of the lamps that reach into it. A
 * pixel then looks only at its own cell's, so a room can have hundreds of lamps for the price of the few near each
 * thing. The cells are filled here, once a frame, in a fraction of a millisecond.
 */
final class Lamps implements AutoCloseable {

    static final int ACROSS = 16, DOWN = 9, DEEP = 24, CELLS = ACROSS * DOWN * DEEP;
    /** The most lamps a frame, and the most cell entries. */
    static final int MOST = 512, ENTRIES = 1 << 16;
    /** What the shader reads of a lamp: five times four numbers. */
    private static final int TEXELS = 5;
    private static final float[] NONE = new float[4];
    /** Nearer than this everything is in the first cell. */
    private static final float NEAR = 0.6f;

    private final int lampBuffer, lampTexture, cellBuffer, cellTexture;
    private final FloatBuffer lampData = MemoryUtil.memAllocFloat(MOST * TEXELS * 4);
    private final IntBuffer cellData = MemoryUtil.memAllocInt(CELLS + ENTRIES);
    // (cell, lamp) pairs as they are found, then sorted by cell
    private int[] pairCell = new int[1 << 14], pairLamp = new int[1 << 14];
    private int pairs;
    private final int[] start = new int[CELLS + 1];
    private int[] sorted = new int[1 << 14];

    Lamps() {
        lampBuffer = glGenBuffers();
        cellBuffer = glGenBuffers();
        lampTexture = texture(lampBuffer, MOST * TEXELS * 16L, GL_RGBA32F);
        cellTexture = texture(cellBuffer, (CELLS + ENTRIES) * 4L, GL_R32UI);
    }

    private static int texture(int buffer, long bytes, int format) {
        glBindBuffer(GL_TEXTURE_BUFFER, buffer);
        glBufferData(GL_TEXTURE_BUFFER, bytes, GL_STREAM_DRAW);
        int t = glGenTextures();
        glBindTexture(GL_TEXTURE_BUFFER, t);
        glTexBuffer(GL_TEXTURE_BUFFER, format, buffer);
        glBindTexture(GL_TEXTURE_BUFFER, 0);
        glBindBuffer(GL_TEXTURE_BUFFER, 0);
        return t;
    }

    /** How a depth becomes a slice: slice = log(depth) * [0] + [1]. */
    static float[] slices(float far) {
        float k = (float) ((DEEP - 1) / Math.log(far / NEAR));
        return new float[]{k, (float) (1 - Math.log(NEAR) * k)};
    }

    /**
     * Sort {@code lamps} into the cells of a camera: {@code view} its matrix, {@code tanX}, {@code tanY} half its picture's
     * width and height a metre off, {@code far} how far it sees; at most {@code most} lamps a cell. {@code shadows}: where
     * the lamps' shadows are, or null for none.
     */
    void sort(List<Lamp> lamps, float[] view, float tanX, float tanY, float far, int most, Shadows shadows) {
        int n = Math.min(MOST, lamps.size());
        float[] k = slices(far);
        float[] edge = new float[DEEP + 1];
        for (int i = 1; i <= DEEP; i++) edge[i] = (float) Math.exp((i - k[1]) / k[0]);
        pairs = 0;
        lampData.clear();
        for (int i = 0; i < n; i++) {
            Lamp l = lamps.get(i);
            float x = view[0] * l.x + view[4] * l.y + view[8] * l.z + view[12];
            float y = view[1] * l.x + view[5] * l.y + view[9] * l.z + view[13];
            float z = -(view[2] * l.x + view[6] * l.y + view[10] * l.z + view[14]);
            find(i, x, y, z, l.reach, tanX, tanY, k, edge);
            float w = l.watts * l.now * Lamp.WATTS;
            lampData.put(l.x).put(l.y).put(l.z).put(l.reach);
            lampData.put(l.r * w).put(l.g * w).put(l.b * w).put(l.size);
            lampData.put(l.wayX).put(l.wayY).put(l.wayZ).put(l.cone);
            lampData.put(shadows == null || l.tile < 0 ? NONE : shadows.box(l.tile, l.aimed()));
            lampData.put(shadows == null || l.moving < 0 ? NONE : shadows.box(l.moving, l.aimed()));
        }
        lampData.flip();
        gather(most);
        glBindBuffer(GL_TEXTURE_BUFFER, lampBuffer);
        glBufferData(GL_TEXTURE_BUFFER, MOST * TEXELS * 16L, GL_STREAM_DRAW);
        glBufferSubData(GL_TEXTURE_BUFFER, 0, lampData);
        glBindBuffer(GL_TEXTURE_BUFFER, cellBuffer);
        glBufferData(GL_TEXTURE_BUFFER, (CELLS + ENTRIES) * 4L, GL_STREAM_DRAW);
        glBufferSubData(GL_TEXTURE_BUFFER, 0, cellData);
        glBindBuffer(GL_TEXTURE_BUFFER, 0);
    }

    /** The cells lamp {@code i} reaches into: slice by slice, the part of its sphere there, as it falls on the screen. */
    private void find(int i, float x, float y, float z, float reach, float tanX, float tanY, float[] k, float[] edge) {
        if (z + reach <= 0) return;
        int s0 = slice(z - reach, k), s1 = slice(z + reach, k);
        for (int s = s0; s <= s1; s++) {
            float z0 = s == 0 ? 0.02f : edge[s], z1 = s == DEEP - 1 ? Math.max(edge[s + 1], z + reach) : edge[s + 1];
            float off = z < z0 ? z0 - z : z > z1 ? z - z1 : 0;
            float r2 = reach * reach - off * off;
            if (r2 <= 0) continue;
            float r = (float) Math.sqrt(r2);
            int x0 = tile(lowest(x - r, z0, z1) / tanX, ACROSS), x1 = tile(highest(x + r, z0, z1) / tanX, ACROSS);
            // (rows from the bottom of the picture up, as the shader counts them)
            int y0 = tile(lowest(y - r, z0, z1) / tanY, DOWN), y1 = tile(highest(y + r, z0, z1) / tanY, DOWN);
            if (x1 < 0 || x0 >= ACROSS || y1 < 0 || y0 >= DOWN) continue;
            x0 = Math.max(0, x0);
            y0 = Math.max(0, y0);
            x1 = Math.min(ACROSS - 1, x1);
            y1 = Math.min(DOWN - 1, y1);
            for (int b = y0; b <= y1; b++) for (int a = x0; a <= x1; a++) pair((s * DOWN + b) * ACROSS + a, i);
        }
    }

    private static int slice(float z, float[] k) {
        return z <= NEAR ? 0 : Math.max(0, Math.min(DEEP - 1, (int) (Math.log(z) * k[0] + k[1])));
    }

    private static float lowest(float v, float z0, float z1) {
        return v < 0 ? v / z0 : v / z1;
    }

    private static float highest(float v, float z0, float z1) {
        return v > 0 ? v / z0 : v / z1;
    }

    private static int tile(float ndc, int n) {
        return (int) Math.floor(Math.max(-2, Math.min(2, ndc)) * 0.5f * n + 0.5f * n);
    }

    private void pair(int cell, int lamp) {
        if (pairs >= ENTRIES) return;
        if (pairs == pairCell.length) {
            pairCell = Arrays.copyOf(pairCell, pairs * 2);
            pairLamp = Arrays.copyOf(pairLamp, pairs * 2);
        }
        pairCell[pairs] = cell;
        pairLamp[pairs++] = lamp;
    }

    /** The pairs sorted by cell, and each cell's first and how many ({@code most} at most: a frame's first lamps matter most). */
    private void gather(int most) {
        Arrays.fill(start, 0);
        for (int i = 0; i < pairs; i++) start[pairCell[i] + 1]++;
        for (int c = 0; c < CELLS; c++) start[c + 1] += start[c];
        if (sorted.length < pairs) sorted = new int[pairCell.length];
        int[] at = Arrays.copyOf(start, CELLS);
        for (int i = 0; i < pairs; i++) sorted[at[pairCell[i]]++] = pairLamp[i];
        cellData.clear();
        int cap = Math.min(255, most);
        for (int c = 0; c < CELLS; c++) {
            cellData.put(CELLS + start[c] << 8 | Math.min(cap, start[c + 1] - start[c]));
        }
        cellData.put(sorted, 0, pairs).flip();
    }

    void bind() {
        Glsl.bind(Glsl.LAMPS, GL_TEXTURE_BUFFER, lampTexture);
        Glsl.bind(Glsl.CELLS, GL_TEXTURE_BUFFER, cellTexture);
    }

    /** How many lamps the fullest cell has (for the numbers on screen, and tests). */
    int fullest() {
        int m = 0;
        for (int c = 0; c < CELLS; c++) m = Math.max(m, start[c + 1] - start[c]);
        return m;
    }

    @Override
    public void close() {
        glDeleteTextures(lampTexture);
        glDeleteTextures(cellTexture);
        glDeleteBuffers(lampBuffer);
        glDeleteBuffers(cellBuffer);
        MemoryUtil.memFree(lampData);
        MemoryUtil.memFree(cellData);
    }
}
