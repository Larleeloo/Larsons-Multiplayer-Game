package com.larsons.game.g3d.world;

import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static org.lwjgl.opengl.GL33C.*;

/**
 * The marks shots leave: a crater in stone, a splintered hole in wood, a dent in iron, a little pit in the earth. Each is
 * a piece of the wall itself, cut out round the place that was hit and drawn once more just in front of it
 * ({@link WorldShaders#marks}), so that it goes round a corner and lies in a gravestone's carving. When there are
 * {@link #MOST} of them the oldest make room.
 */
final class Marks implements AutoCloseable {

    static final int MOST = 256;
    /** The most corners one has: three for each triangle it is cut from. */
    static final int CORNERS = 384;
    /** Half as wide as it is, metres, in stone, wood, metal and earth ({@link Surface#hit}); how far it varies. */
    static final float[] SIZE = {0.075f, 0.05f, 0.038f, 0.10f};
    private static final float VARIES = 0.25f;
    /** What a corner has while it is cut: across, along and out of the mark (1: at its edge); place; way; how open it lies. */
    private static final int PARTS = 11;

    private final int vao, buffer;
    private final int[] count = new int[MOST];
    private final ByteBuffer data = MemoryUtil.memAlloc(CORNERS * Shapes.CORNER);
    private final IntBuffer firsts = MemoryUtil.memAllocInt(MOST), counts = MemoryUtil.memAllocInt(MOST);
    private int made;

    Marks() {
        vao = glGenVertexArrays();
        buffer = glGenBuffers();
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, buffer);
        glBufferData(GL_ARRAY_BUFFER, (long) MOST * CORNERS * Shapes.CORNER, GL_DYNAMIC_DRAW);
        Shapes.layout();
        glBindVertexArray(0);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
    }

    /** No marks: another room. */
    void clear() {
        java.util.Arrays.fill(count, 0);
        made = 0;
    }

    /** One where {@code h} met {@code room}, at {@code at}; {@code way}: how the wall faces there. False: it takes no mark (water, grass, glass). */
    boolean add(Room room, Bvh.Hit h, float[] at, float[] way) {
        Surface s = room.surface(h.triangle);
        int kind = s.hit;
        if (kind < 0) return false;
        double own = made * 0.6180339887 % 1;
        List<float[]> cut = cut(room, at, way, SIZE[kind] * (float) (1 + VARIES * (2 * (made * 0.7548776662 % 1) - 1)), own * 2 * Math.PI);
        if (cut.isEmpty()) return false;
        float[] colour = room.colour(h);
        data.clear();
        for (float[] v : cut) {
            data.putFloat(v[3]).putFloat(v[4]).putFloat(v[5]).putInt(Shapes.way(v[6], v[7], v[8])).putFloat(v[0]).putFloat(v[1]);
            data.put((byte) (own * 255)).put((byte) (kind * 85)).put((byte) Math.round(v[9])).put((byte) Math.round(v[10]));
            for (int i = 0; i < 3; i++) data.put((byte) Math.round(255 * Math.sqrt(Math.min(1, colour[i]))));
            data.put((byte) 255);
        }
        data.flip();
        int slot = made++ % MOST;
        count[slot] = cut.size();
        glBindBuffer(GL_ARRAY_BUFFER, buffer);
        glBufferSubData(GL_ARRAY_BUFFER, (long) slot * CORNERS * Shapes.CORNER, data);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        return true;
    }

    /**
     * The room's triangles within {@code size} metres of {@code at} that face as {@code way} does, cut to a square turned
     * by {@code turn} about it: three corners each, those nearest the middle first.
     */
    static List<float[]> cut(Room room, float[] at, float[] way, float size, double turn) {
        float[] a = Math.abs(way[1]) < 0.9f ? new float[]{way[2], 0, -way[0]} : new float[]{0, -way[2], way[1]};
        float l = (float) Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]), c = (float) Math.cos(turn), s = (float) Math.sin(turn);
        for (int i = 0; i < 3; i++) a[i] /= l;
        float[] b = {way[1] * a[2] - way[2] * a[1], way[2] * a[0] - way[0] * a[2], way[0] * a[1] - way[1] * a[0]}, side = new float[3], up = new float[3];
        float[] lo = new float[3], hi = new float[3];
        for (int i = 0; i < 3; i++) {
            side[i] = c * a[i] + s * b[i];
            up[i] = c * b[i] - s * a[i];
            float r = size * (Math.abs(side[i]) + Math.abs(up[i]) + Math.abs(way[i]));
            lo[i] = at[i] - r;
            hi[i] = at[i] + r;
        }
        List<float[][]> pieces = new ArrayList<>();
        room.rays.within(lo, hi, t -> {
            Surface of = room.surface(t);
            if (of.hit < 0) return;
            float[][] p = new float[3][PARTS];
            for (int k = 0; k < 3; k++) {
                int v = room.triangles[t * 3 + k];
                float[] q = p[k];
                for (int i = 0; i < 3; i++) {
                    q[3 + i] = room.places[v * 3 + i];
                    float d = (q[3 + i] - at[i]) / size;
                    q[0] += d * side[i];
                    q[1] += d * up[i];
                    q[2] += d * way[i];
                }
                room.way(t, v, q, 6);
                q[9] = room.light == null ? 255 : room.light.open[v * 2] & 255;
                q[10] = room.light == null ? 255 : room.light.open[v * 2 + 1] & 255;
            }
            // (which way it faces in the mark's own axes: along the third, or it is another side of what was hit)
            float nx = (p[1][1] - p[0][1]) * (p[2][2] - p[0][2]) - (p[1][2] - p[0][2]) * (p[2][1] - p[0][1]);
            float ny = (p[1][2] - p[0][2]) * (p[2][0] - p[0][0]) - (p[1][0] - p[0][0]) * (p[2][2] - p[0][2]);
            float nz = (p[1][0] - p[0][0]) * (p[2][1] - p[0][1]) - (p[1][1] - p[0][1]) * (p[2][0] - p[0][0]);
            if (nz <= 0.2f * Math.sqrt(nx * nx + ny * ny + nz * nz)) return;
            for (int axis = 0; axis < 3 && p.length > 2; axis++) p = clip(clip(p, axis, 1), axis, -1);
            if (p.length > 2) pieces.add(p);
        });
        pieces.sort(Comparator.comparingDouble(Marks::off));
        List<float[]> out = new ArrayList<>();
        for (float[][] p : pieces) {
            if (out.size() + (p.length - 2) * 3 > CORNERS) break;
            for (int i = 2; i < p.length; i++) {
                out.add(p[0]);
                out.add(p[i - 1]);
                out.add(p[i]);
            }
        }
        return out;
    }

    /** How far a piece's middle is from the mark's, squared. */
    private static double off(float[][] p) {
        double x = 0, y = 0;
        for (float[] v : p) {
            x += v[0] / p.length;
            y += v[1] / p.length;
        }
        return x * x + y * y;
    }

    /** What of a flat piece lies on this side of {@code side * axis = 1}. */
    private static float[][] clip(float[][] p, int axis, float side) {
        List<float[]> out = new ArrayList<>();
        for (int i = 0; i < p.length; i++) {
            float[] a = p[i], b = p[(i + 1) % p.length];
            float da = 1 - side * a[axis], db = 1 - side * b[axis];
            if (da >= 0) out.add(a);
            if (da >= 0 != db >= 0) {
                float t = da / (da - db);
                float[] m = new float[PARTS];
                for (int k = 0; k < PARTS; k++) m[k] = a[k] + (b[k] - a[k]) * t;
                out.add(m);
            }
        }
        return out.toArray(new float[0][]);
    }

    /** All of them; the shader and what it needs are in place. */
    void draw() {
        firsts.clear();
        counts.clear();
        for (int i = 0; i < MOST; i++) {
            if (count[i] == 0) continue;
            firsts.put(i * CORNERS);
            counts.put(count[i]);
        }
        firsts.flip();
        counts.flip();
        glBindVertexArray(vao);
        glMultiDrawArrays(GL_TRIANGLES, firsts, counts);
        glBindVertexArray(0);
    }

    boolean any() {
        return made > 0;
    }

    @Override
    public void close() {
        glDeleteVertexArrays(vao);
        glDeleteBuffers(buffer);
        MemoryUtil.memFree(data);
        MemoryUtil.memFree(firsts);
        MemoryUtil.memFree(counts);
    }
}
