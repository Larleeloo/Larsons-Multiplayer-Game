package com.larsons.game.g3d.world;

import org.lwjgl.system.MemoryUtil;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.List;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Which lamps light what. What the camera sees is cut into cells - {@link #ACROSS} by {@link #DOWN} on the screen,
 * {@link #DEEP} in depth, longer the farther off - and each cell keeps the numbers of the lamps that reach into it. A
 * pixel then looks only at its own cell's, so a room can have hundreds of lamps for the price of the few near each
 * thing. The cells are filled here, once a frame, in a fraction of a millisecond. Where there are more than it has room for
 * the last ones are left out, so whoever hands them over puts those first that count most.
 */
final class Lamps implements AutoCloseable {

    static final int ACROSS = 16, DOWN = 9, DEEP = 24, CELLS = ACROSS * DOWN * DEEP;
    /** The most lamps a frame, and the most cell entries (fewer on a card that has no room for so many). */
    static final int MOST = 1024, ENTRIES = 1 << 18;
    /** What the shader reads of a lamp: five times four numbers. */
    private static final int TEXELS = 5;
    private static final float[] NONE = new float[4];
    /** Nearer than this everything is in the first cell. */
    static final float NEAR = 0.6f;

    private final int lampBuffer, lampTexture, cellBuffer, cellTexture;
    private final FloatBuffer lampData = MemoryUtil.memAllocFloat(MOST * TEXELS * 4);
    private final IntBuffer cellData;
    private final LampCells cells;
    private final long cellBytes;

    Lamps() {
        cells = new LampCells(Math.min(ENTRIES, glGetInteger(GL_MAX_TEXTURE_BUFFER_SIZE) - CELLS));
        cellData = MemoryUtil.memAllocInt(CELLS + cells.most);
        cellBytes = (CELLS + cells.most) * 4L;
        lampBuffer = glGenBuffers();
        cellBuffer = glGenBuffers();
        lampTexture = texture(lampBuffer, MOST * TEXELS * 16L, GL_RGBA32F);
        cellTexture = texture(cellBuffer, cellBytes, GL_R32UI);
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
     * width and height a metre off, {@code far} how far off cells are still told apart; at most {@code most} lamps a cell, the
     * first ones. {@code shadows}: where the lamps' shadows are, or null for none.
     */
    void sort(List<Lamp> lamps, float[] view, float tanX, float tanY, float far, int most, Shadows shadows) {
        int n = Math.min(MOST, lamps.size());
        cells.begin(tanX, tanY, far);
        lampData.clear();
        for (int i = 0; i < n; i++) {
            Lamp l = lamps.get(i);
            float x = view[0] * l.x + view[4] * l.y + view[8] * l.z + view[12];
            float y = view[1] * l.x + view[5] * l.y + view[9] * l.z + view[13];
            float z = -(view[2] * l.x + view[6] * l.y + view[10] * l.z + view[14]);
            cells.add(i, x, y, z, l.reach);
            float w = l.watts * l.now * Lamp.WATTS;
            lampData.put(l.x).put(l.y).put(l.z).put(l.reach);
            lampData.put(l.r * w).put(l.g * w).put(l.b * w).put(l.size);
            lampData.put(l.wayX).put(l.wayY).put(l.wayZ).put(l.cone);
            // (one that throws none says there how much of its light the air takes on)
            if (shadows == null || l.tile < 0) lampData.put(l.airy).put(0).put(0).put(0);
            else lampData.put(shadows.box(l.tile, l.aimed()));
            lampData.put(shadows == null || l.moving < 0 ? NONE : shadows.box(l.moving, l.aimed()));
        }
        lampData.flip();
        cells.end();
        cellData.clear();
        int cap = Math.min(255, most);
        // (each cell's first entry and how many there are: at most so many, for a frame's first lamps matter most)
        for (int c = 0; c < CELLS; c++) cellData.put(CELLS + cells.first(c) << 8 | Math.min(cap, cells.count(c)));
        cellData.put(cells.sorted, 0, cells.first(CELLS)).flip();
        glBindBuffer(GL_TEXTURE_BUFFER, lampBuffer);
        glBufferData(GL_TEXTURE_BUFFER, MOST * TEXELS * 16L, GL_STREAM_DRAW);
        glBufferSubData(GL_TEXTURE_BUFFER, 0, lampData);
        glBindBuffer(GL_TEXTURE_BUFFER, cellBuffer);
        glBufferData(GL_TEXTURE_BUFFER, cellBytes, GL_STREAM_DRAW);
        glBufferSubData(GL_TEXTURE_BUFFER, 0, cellData);
        glBindBuffer(GL_TEXTURE_BUFFER, 0);
    }

    void bind() {
        Glsl.bind(Glsl.LAMPS, GL_TEXTURE_BUFFER, lampTexture);
        Glsl.bind(Glsl.CELLS, GL_TEXTURE_BUFFER, cellTexture);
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
